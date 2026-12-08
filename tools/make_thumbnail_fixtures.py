"""Generate original media with an identifiable embedded JPEG preview for export tests."""
from io import BytesIO
from pathlib import Path
import struct
import subprocess
import tempfile

from PIL import Image, ImageDraw

root = Path(__file__).resolve().parents[1]
assets = root / "app/src/androidTest/assets"
marker = b"BOKASHI_ORIGINAL_PREVIEW"
source = Image.new("RGB", (160, 100), "#253c4a")
drawing = ImageDraw.Draw(source)
for y in range(10, 80, 7):
    drawing.rectangle((16, y, 144, y + 3), fill="#ffa33c")
preview = BytesIO()
source.resize((80, 50)).save(preview, "JPEG", quality=90)
thumb = preview.getvalue()
thumb = thumb[:2] + b"\xff\xfe" + struct.pack(">H", len(marker) + 2) + marker + thumb[2:]

# An Exif TIFF with IFD0 Orientation and IFD1 Compression, JPEG offset and JPEG length.
def entry(tag, kind, number, value):
    return struct.pack("<HHI", tag, kind, number) + value

ifd1 = 26
thumbnail_offset = ifd1 + 2 + 3 * 12 + 4
tiff = b"II" + struct.pack("<HI", 42, 8)
tiff += struct.pack("<H", 1) + entry(0x0112, 3, 1, struct.pack("<HH", 1, 0)) + struct.pack("<I", ifd1)
tiff += struct.pack("<H", 3) + entry(0x0103, 3, 1, struct.pack("<HH", 6, 0))
tiff += entry(0x0201, 4, 1, struct.pack("<I", thumbnail_offset))
tiff += entry(0x0202, 4, 1, struct.pack("<I", len(thumb))) + struct.pack("<I", 0)
assert len(tiff) == thumbnail_offset
exif = b"Exif\x00\x00" + tiff + thumb
base = BytesIO()
source.save(base, "JPEG", quality=92)
raw = base.getvalue()
(assets / "embedded-preview.jpg").write_bytes(raw[:2] + b"\xff\xe1" + struct.pack(">H", len(exif) + 2) + exif + raw[2:])

with tempfile.TemporaryDirectory() as tmp:
    cover = Path(tmp) / "cover.jpg"
    cover.write_bytes(thumb)
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(root / "app/src/main/assets/sample/camera.mp4"),
        "-i", str(cover), "-map", "0:v:0", "-map", "0:a:0", "-map", "1:v:0", "-c", "copy",
        "-disposition:v:1", "attached_pic", str(assets / "embedded-cover.mp4")], check=True)
assert marker in (assets / "embedded-cover.mp4").read_bytes()
