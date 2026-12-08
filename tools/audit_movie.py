"""Audit a default-strength export of the 36-frame bundled camera sample with FFmpeg."""
from pathlib import Path
from contextlib import ExitStack
import hashlib
import json
import math
import statistics
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "app/src/main/assets/sample/camera.mp4"
WIDTH, HEIGHT = 480, 320


def probe(path, *options):
    raw = subprocess.check_output(["ffprobe", "-v", "error", *options, "-of", "json", str(path)])
    return json.loads(raw)


def luma(path):
    return subprocess.check_output([
        "ffmpeg", "-v", "error", "-i", str(path), "-map", "0:v:0",
        "-f", "rawvideo", "-pix_fmt", "gray", "pipe:1",
    ])


def audio(path, index=0):
    return probe(
        path, "-select_streams", f"a:{index}", "-show_packets", "-show_data_hash", "sha256",
        "-show_entries", "packet=pts_time,data_hash",
    )["packets"]


def audit_audio(source, output):
    def streams(path):
        return probe(path, "-select_streams", "a", "-show_streams", "-show_format")

    a, b = streams(source), streams(output)
    assert len(a["streams"]) == len(b["streams"]) > 0
    counts, maximum = [], 0.0
    for index, (src, dest) in enumerate(zip(a["streams"], b["streams"])):
        assert src["codec_name"] == dest["codec_name"] and src["sample_rate"] == dest["sample_rate"]
        before, after = audio(source, index), audio(output, index)
        assert len(before) == len(after) > 0, (index, len(before), len(after))
        for x, y in zip(before, after):
            assert x["data_hash"] == y["data_hash"], (index, x["pts_time"])
            maximum = max(maximum, abs(float(x["pts_time"]) - float(y["pts_time"])))
        assert abs(float(src["duration"]) - float(dest["duration"])) <= .0011, (src["duration"], dest["duration"])
        counts.append(len(after))
    assert maximum <= .001, maximum
    duration = float(b["format"]["duration"])
    assert abs(float(a["format"]["duration"]) - duration) <= .0011
    return {"identical_audio_packets_by_track": counts, "max_audio_pts_drift_seconds": maximum,
            "presentation_duration_seconds": duration}


def audit_trim(source, output):
    def physical_packets(path):
        return probe(path, "-ignore_editlist", "1", "-select_streams", "a:0", "-show_packets",
                     "-show_data_hash", "sha256", "-show_entries", "packet=data_hash")["packets"]

    # 48 kHz AAC, 1024 samples per packet, media_time 49024, one audible second.
    original, saved = physical_packets(source), physical_packets(output)
    assert len(original) == 142 and saved == original[47:95], (len(original), len(saved))
    duration = float(probe(output, "-select_streams", "a:0", "-show_streams")["streams"][0]["duration"])
    assert abs(duration - 1) <= .001, duration
    return {"source_packets": len(original), "output_packets": len(saved),
            "first_source_packet": 47, "last_source_packet": 94, "audio_duration_seconds": duration}


def audit_video_edit(source, output):
    def physical_video_count(path):
        data = probe(path, "-ignore_editlist", "1", "-select_streams", "v:0", "-count_packets", "-show_streams")
        return int(data["streams"][0]["nb_read_packets"])

    assert physical_video_count(source) == 36 and physical_video_count(output) == 12
    before, after = luma(SOURCE), luma(output)
    stride = WIDTH * HEIGHT
    assert len(before) == 36 * stride and len(after) == 12 * stride
    # The fixed test mask ends at x=197. Compare the uncovered moving camera to
    # every physical source frame, so merely rewriting timestamps cannot pass.
    pixels = [y * WIDTH + x for y in range(105, 198, 2) for x in range(204, 345, 2)]
    matches, errors = [], []
    for i in range(12):
        error = [
            sum(abs(before[j * stride + pos] - after[i * stride + pos]) for pos in pixels) / len(pixels)
            for j in range(36)
        ]
        best = min(range(36), key=error.__getitem__)
        assert best == i + 12 and error[best] < 4, (i, best, error[best])
        matches.append(best)
        errors.append(error[best])
    pts = times(output)
    assert len(pts) == 12 and all(abs(t - i / 12) < .001 for i, t in enumerate(pts))
    return {"physical_source_frames": 36, "physical_output_frames": 12,
            "matching_source_indices": matches, "max_unmasked_luma_mae": round(max(errors), 4),
            "trimmed_audio": audit_trim(source, output)}


def audit_full_hd(source, output):
    width, height = 1920, 1080
    pts, saved_pts = times(source), times(output)
    assert len(pts) == len(saved_pts) == 72
    assert all(abs(a - b) < .001 for a, b in zip(pts, saved_pts))
    for path in (source, output):
        info = probe(path, "-select_streams", "v:0", "-show_streams")["streams"][0]
        assert (info["width"], info["height"]) == (width, height)

    def decoder(path):
        return subprocess.Popen(["ffmpeg", "-v", "error", "-threads", "2", "-filter_threads", "1",
            "-i", str(path), "-an", "-f", "rawvideo", "-pix_fmt", "gray", "-threads", "1", "pipe:1"],
            stdout=subprocess.PIPE)

    inside, outside, grid = [], [], []
    with ExitStack() as stack:
        readers = [stack.enter_context(decoder(path)) for path in (source, output)]
        try:
            for index in range(len(pts)):
                original, saved = (p.stdout.read(width * height) for p in readers)
                assert len(original) == len(saved) == width * height
                i = index % 36
                x0 = round(150 + (45 + 6 * i) * 3.375)
                y0 = round((115 + round(7 * math.sin(i * math.pi / 18))) * 3.375)
                pixels = [y * width + x for y in range(y0 + 30, y0 + 205, 3)
                          for x in range(x0 + 30, x0 + 365, 3)]
                inside.append(statistics.mean(abs(saved[j] - original[j]) for j in pixels))
                exterior = [y * width + x for y in range(0, height, 12) for x in range(0, width, 12)
                            if x < x0-100 or x > x0+530 or y < y0-130 or y > y0+395]
                outside.append(statistics.mean(abs(saved[j] - original[j]) for j in exterior))

                # Measure the concentration of fine gradients along the 56-pixel mosaic grid.
                step = 56
                def phases(frame):
                    xs, ys = [0] * step, [0] * step
                    for y in range(y0+48, y0+186):
                        for x in range(x0+60, x0+340):
                            j = y * width + x
                            xs[x % step] += abs(frame[j] - frame[j-1])
                            ys[y % step] += abs(frame[j] - frame[j-width])
                    return [max(sum(b[(q+d) % step] for d in (-1, 0, 1)) for q in range(step))
                            / max(1, sum(b)) for b in (xs, ys)]
                assert max(phases(original)) < .60, index
                score = min(phases(saved))
                assert score > .55, (index, score)
                grid.append(score)
            for process in readers:
                assert not process.stdout.read(1) and process.wait() == 0
        finally:
            for process in readers:
                if process.poll() is None: process.kill()

    assert min(inside) > 10 and max(outside) < 7, (min(inside), max(outside))
    return {"visible_frames": len(pts), "dimensions": [width, height],
            "min_mask_luma_mae": round(min(inside), 3), "max_outside_luma_mae": round(max(outside), 3),
            "min_mask_grid_edge_fraction": round(min(grid), 4), "audio": audit_audio(source, output)}


def times(path):
    rows = probe(
        path, "-select_streams", "v:0", "-show_frames",
        "-show_entries", "frame=best_effort_timestamp_time",
    )["frames"]
    return [float(row["best_effort_timestamp_time"]) for row in rows]


def block_edges(frame, left, top):
    # The moving camera has diagonal and circular detail. In its central rectangle,
    # strength five makes 17-pixel tiles. Compression can spread a boundary by a pixel.
    step = 17
    x_edges, y_edges = [0] * step, [0] * step
    for row in range(top + 18, top + 54):
        for col in range(left + 24, left + 96):
            index = row * WIDTH + col
            x_edges[col % step] += abs(frame[index] - frame[index - 1])
            y_edges[row % step] += abs(frame[index] - frame[index - WIDTH])

    def grid_fraction(energy):
        strongest_band = max(
            sum(energy[(phase + offset) % step] for offset in (-1, 0, 1))
            for phase in range(step)
        )
        return strongest_band / max(1, sum(energy))

    return grid_fraction(x_edges), grid_fraction(y_edges)


def compare_pixels(source, output):
    stride = WIDTH * HEIGHT
    assert len(source) == len(output) == 36 * stride
    inside, outside, grid = [], [], []
    for index in range(36):
        left = 45 + 6 * index
        top = 115 + round(7 * math.sin(index * math.pi / 18))
        start = index * stride
        original = memoryview(source)[start:start + stride]
        saved = memoryview(output)[start:start + stride]
        core, border = [], []
        for row in range(0, HEIGHT, 2):
            for col in range(0, WIDTH, 2):
                offset = row * WIDTH + col
                difference = abs(saved[offset] - original[offset])
                if left + 6 <= col < left + 114 and top + 4 <= row < top + 70:
                    core.append(difference)
                elif col < left - 24 or col > left + 144 or row < top - 30 or row > top + 100:
                    border.append(difference)
        inside.append(statistics.mean(core))
        outside.append(statistics.mean(border))
        original_edges = block_edges(original, left, top)
        saved_edges = block_edges(saved, left, top)
        assert max(original_edges) < 0.5, (index, original_edges)
        assert min(saved_edges) > 0.65, (index, saved_edges)
        grid.append(min(saved_edges))
    assert min(inside) > 12, inside
    assert max(outside) < 9, outside
    return {
        "min_mask_luma_mae": round(min(inside), 3),
        "mean_mask_luma_mae": round(statistics.mean(inside), 3),
        "max_outside_luma_mae": round(max(outside), 3),
        "min_mask_grid_edge_fraction": round(min(grid), 4),
    }


def audit_bag(source, output, tracking):
    plan = json.loads(tracking.read_text())
    assert plan["frames_for_review"] == [5, 6, 7]
    width, height, count, cell = 704, 480, 12, 36
    original, saved = luma(source), luma(output)
    stride = width * height
    assert len(original) == len(saved) == count * stride
    assert len(plan["mask_by_frame"]) == count
    residual, texture, outside = [], [], []
    for i, mask in enumerate(plan["mask_by_frame"]):
        if i in plan["frames_for_review"]:
            assert mask is None
            mask = [0, 0, 1, 1]
        x0,y0 = math.floor(mask[0]*width),math.floor(mask[1]*height)
        x1,y1 = math.ceil(mask[2]*width),math.ceil(mask[3]*height)
        base = i * stride
        before_errors, after_errors, outside_errors = [], [], []
        for top in range(y0, y1, cell):
            for left in range(x0, x1, cell):
                bottom,right = min(top+cell,y1),min(left+cell,x1)
                area = (bottom-top)*(right-left)
                total = sum(sum(original[base+y*width+left:base+y*width+right]) for y in range(top,bottom))
                avg = total / area
                for y in range(top+2,bottom-2,3):
                    for x in range(left+2,right-2,3):
                        at = base+y*width+x
                        before_errors.append(abs(original[at]-avg))
                        after_errors.append(abs(saved[at]-avg))
        for y in range(0,height,5):
            for x in range(0,width,5):
                if x<x0-4 or x>=x1+4 or y<y0-4 or y>=y1+4:
                    at=base+y*width+x
                    outside_errors.append(abs(original[at]-saved[at]))
        residual.append(round(statistics.mean(after_errors),3))
        texture.append(round(statistics.mean(before_errors),3))
        outside.append(round(statistics.mean(outside_errors),3) if outside_errors else None)
    assert all(b>5 and a<5 and a/b<.35 for a,b in zip(residual, texture)), (residual,texture)
    assert max(x for x in outside if x is not None)<6, outside
    return {"frames_checked":count, "full_frame_mosaic":plan["frames_for_review"],
            "output_block_mean_error":residual, "source_block_mean_error":texture,
            "outside_mae":outside, **audit_audio(source, output)}


def audit_mirror(source, output):
    # The input supplied by the instrumentation is horizontally reflected and then rotated
    # clockwise. Construct that reference from the original unmodified RGB chart on the host.
    def rgb(path, filters=None):
        args = ["ffmpeg", "-v", "error", "-i", str(path), "-map", "0:v:0"]
        if filters:
            args += ["-vf", filters]
        return subprocess.check_output(args + ["-f", "rawvideo", "-pix_fmt", "rgb24", "pipe:1"])

    width, height, count = 96, 160, 3
    reference = rgb(source, "hflip,transpose=clock")
    observed = rgb(output)
    size = width * height * 3
    assert len(reference) == len(observed) == count * size
    mask = (math.floor(.12 * width), math.floor(.18 * height),
            math.ceil(.42 * width), math.ceil(.46 * height))
    inside, outside = [], []
    for index in range(count):
        changes = [[], []]
        for y in range(height):
            for x in range(width):
                at = index * size + (y * width + x) * 3
                masked = mask[0] <= x < mask[2] and mask[1] <= y < mask[3]
                changes[masked].append(abs(reference[at + 1] - observed[at + 1]))
        inside.append(statistics.mean(changes[1]))
        outside.append(statistics.mean(changes[0]))
    assert min(inside) > 18 and max(outside) < 12, (inside, outside)
    streams = probe(output, "-select_streams", "v:0", "-show_streams")["streams"]
    assert len(streams) == 1 and streams[0]["width"] == 160 and streams[0]["height"] == 96
    return {"frames_checked": count, "display_width": width, "display_height": height,
            "mask_green_mae_by_frame": inside, "outside_green_mae_by_frame": outside,
            **audit_audio(source, output)}


def audit(output):
    source_time, output_time = times(SOURCE), times(output)
    assert len(source_time) == len(output_time) == 36, (len(source_time), len(output_time))
    max_drift = max(abs(a - b) for a, b in zip(source_time, output_time))
    assert max_drift <= 0.001, max_drift
    source_audio, output_audio = audio(SOURCE), audio(output)
    assert len(source_audio) == len(output_audio) > 0
    for a, b in zip(source_audio, output_audio):
        assert a["data_hash"] == b["data_hash"]
        assert abs(float(a["pts_time"]) - float(b["pts_time"])) < 0.001
    meta = probe(output, "-show_format", "-show_streams")
    duration = float(meta["format"]["duration"])
    assert abs(duration - 3) < 0.022
    assert not any("location" in key.lower() for key in meta["format"].get("tags", {}))
    return {
        "frames": 36,
        "duration_seconds": duration,
        "max_pts_drift_seconds": max_drift,
        "identical_audio_packets": len(output_audio),
        **compare_pixels(luma(SOURCE), luma(output)),
        "file_sha256": hashlib.sha256(output.read_bytes()).hexdigest(),
    }


if __name__ == "__main__":
    if len(sys.argv) == 4 and sys.argv[1] == "--audio":
        report = audit_audio(Path(sys.argv[2]), Path(sys.argv[3]))
    elif len(sys.argv) == 4 and sys.argv[1] == "--full-hd":
        report = audit_full_hd(Path(sys.argv[2]), Path(sys.argv[3]))
    elif len(sys.argv) == 5 and sys.argv[1] == "--bag":
        report = audit_bag(*(Path(item) for item in sys.argv[2:]))
    elif len(sys.argv) == 4 and sys.argv[1] == "--mirror":
        report = audit_mirror(Path(sys.argv[2]), Path(sys.argv[3]))
    elif len(sys.argv) == 4 and sys.argv[1] == "--video-edit":
        report = audit_video_edit(Path(sys.argv[2]), Path(sys.argv[3]))
    elif len(sys.argv) == 4 and sys.argv[1] == "--trim":
        report = audit_trim(Path(sys.argv[2]), Path(sys.argv[3]))
    else:
        report = audit(Path(sys.argv[1]))
    print(json.dumps(report, indent=2))
