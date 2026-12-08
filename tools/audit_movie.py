"""Audit a default-strength export of the 36-frame bundled camera sample with FFmpeg."""
from pathlib import Path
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


def audio(path):
    return probe(
        path, "-select_streams", "a:0", "-show_packets", "-show_data_hash", "sha256",
        "-show_entries", "packet=pts_time,data_hash",
    )["packets"]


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
    print(json.dumps(audit(Path(sys.argv[1])), indent=2))
