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
