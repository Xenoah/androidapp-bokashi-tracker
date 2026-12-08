"""Tiny 720p HEVC and tagged MP4 fixtures using the original camera artwork."""
from pathlib import Path
import subprocess

root = Path(__file__).resolve().parents[1]
source = root / "app/src/main/assets/sample/camera.mp4"
assets = root / "app/src/androidTest/assets"
common = ["ffmpeg", "-v", "error", "-y"]
subprocess.run(common + ["-i", str(source), "-an", "-frames:v", "3", "-vf",
    "scale=1080:720,pad=1280:720:100:0", "-c:v", "libx265",
    "-x265-params", "pools=1:frame-threads=1:log-level=error", "-tag:v", "hvc1",
    str(assets / "hd-hevc.mp4")], check=True)
subprocess.run(common + ["-i", str(source), "-t", "0.5", "-c", "copy",
    "-metadata", "location=+00.0000+000.0000/", "-metadata", "title=BOKASHI_PRIVATE_TITLE",
    "-metadata", "artist=BOKASHI_PRIVATE_ARTIST", str(assets / "tagged.mp4")], check=True)

# Identical PTS and dimensions, different displayed pixels for the source-replacement test.
subprocess.run(common + ["-i", str(source), "-vf", "hflip", "-an", "-c:v", "libx264",
    "-g", "12", "-pix_fmt", "yuv420p", str(assets / "mirrored.mp4")], check=True)

# Android MediaMetadataRetriever reads QuickTime's ©xyz form. ffmpeg also writes
# a 3GPP loci atom. Both contain the same invented coordinates at zero.
import struct
tagged = assets / "tagged.mp4"
movie = bytearray(tagged.read_bytes())
def last_child(start, end, tag):
    while start + 8 <= end:
        length, kind = struct.unpack_from(">I4s", movie, start)
        if kind == tag:
            assert start + length == end
            return start, length
        start += length
    raise ValueError(tag)
moov, moov_len = last_child(0, len(movie), b"moov")
udta, udta_len = last_child(moov + 8, len(movie), b"udta")
position = b"+00.0000+000.0000/"
location = struct.pack(">I4sHH", 12 + len(position), b"\xa9xyz", len(position), 0x15C7) + position
struct.pack_into(">I", movie, moov, moov_len + len(location))
struct.pack_into(">I", movie, udta, udta_len + len(location))
tagged.write_bytes(movie + location)

# Two distinct AAC tracks: one has codec priming and one starts later in the movie.
subprocess.run(common + ["-i", str(source), "-itsoffset", "0.125", "-f", "lavfi", "-i",
    "sine=frequency=730:sample_rate=44100:duration=2.875", "-map", "0:v:0", "-map", "0:a:0",
    "-map", "1:a:0", "-c:v", "copy", "-c:a:0", "copy", "-c:a:1", "aac",
    "-metadata:s:a:0", "language=jpn", "-metadata:s:a:1", "language=eng",
    str(assets / "dual-audio.mp4")], check=True)

# Present only the middle second of the audio while the full video remains visible.
# This reproduces a non-destructive audio edit without personal source material.
movie = bytearray(source.read_bytes())
def children(start, end):
    while start + 8 <= end:
        length, kind = struct.unpack_from(">I4s", movie, start)
        assert length >= 8 and start + length <= end
        yield kind, start + 8, start + length
        start += length

def child(bounds, wanted):
    return next((lo, hi) for code, lo, hi in children(*bounds) if code == wanted)

moov_range = child((0, len(movie)), b"moov")
for kind, lo, hi in children(*moov_range):
    if kind != b"trak":
        continue
    media = child((lo, hi), b"mdia")
    handler, _ = child(media, b"hdlr")
    if movie[handler + 8:handler + 12] != b"soun":
        continue
    tkhd, _ = child((lo, hi), b"tkhd")
    elst, _ = child(child((lo, hi), b"edts"), b"elst")
    assert movie[tkhd] == movie[elst] == 0
    assert struct.unpack_from(">I", movie, elst + 4)[0] == 1
    struct.pack_into(">I", movie, tkhd + 20, 1000)
    struct.pack_into(">Ii", movie, elst + 8, 1000, 49024)
(assets / "trimmed-audio.mp4").write_bytes(movie)

# Both tracks retain three physical seconds, with only the middle second presented.
movie = bytearray(source.read_bytes())
mvhd, _ = child(moov_range, b"mvhd")
movie_scale = struct.unpack_from(">I", movie, mvhd + 12)[0]
struct.pack_into(">I", movie, mvhd + 16, movie_scale)
for kind, lo, hi in children(*moov_range):
    if kind != b"trak":
        continue
    media = child((lo, hi), b"mdia")
    mdhd, _ = child(media, b"mdhd")
    scale = struct.unpack_from(">I", movie, mdhd + 12)[0]
    tkhd, _ = child((lo, hi), b"tkhd")
    elst, _ = child(child((lo, hi), b"edts"), b"elst")
    assert movie[elst] == movie[mdhd] == movie[tkhd] == 0
    assert struct.unpack_from(">I", movie, elst + 4)[0] == 1
    start = struct.unpack_from(">i", movie, elst + 12)[0]
    struct.pack_into(">Ii", movie, elst + 8, movie_scale, start + scale)
    struct.pack_into(">I", movie, tkhd + 20, movie_scale)
(assets / "trimmed-timeline.mp4").write_bytes(movie)

# Six seconds of 1080p with B-frames and a fresh, continuous synthetic audio track.
subprocess.run(common + ["-filter_threads", "1", "-stream_loop", "1", "-i", str(source),
    "-f", "lavfi", "-i", "sine=frequency=660:sample_rate=48000:duration=6",
    "-map", "0:v:0", "-map", "1:a:0", "-vf", "scale=1620:1080,pad=1920:1080:150:0",
    "-frames:v", "72", "-c:v", "libx264", "-threads:v", "2", "-g", "12", "-bf", "2",
    "-pix_fmt", "yuv420p", "-c:a", "aac", str(assets / "camera-1080.mp4")], check=True)
