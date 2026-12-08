"""Generate the original moving-camera fixture. Requires Pillow and ffmpeg."""
from pathlib import Path
from subprocess import Popen, PIPE
from PIL import Image, ImageDraw
import math

root = Path(__file__).resolve().parents[1]
output = root / "app/src/main/assets/sample/camera.mp4"
output.parent.mkdir(parents=True, exist_ok=True)
w, h, fps, count = 480, 320, 12, 36
cmd = ["ffmpeg", "-loglevel", "error", "-y", "-f", "rawvideo", "-pixel_format", "rgb24",
       "-video_size", f"{w}x{h}", "-framerate", str(fps), "-i", "pipe:0", "-f", "lavfi",
       "-i", "sine=frequency=440:sample_rate=48000:duration=3", "-c:v", "libx264", "-pix_fmt",
       "yuv420p", "-g", "12", "-bf", "2", "-c:a", "aac", "-b:a", "64k", "-movflags",
       "+faststart", str(output)]
with Popen(cmd, stdin=PIPE) as encoder:
    for i in range(count):
        image = Image.new("RGB", (w, h), "#d1e0d7")
        draw = ImageDraw.Draw(image)
        draw.ellipse((330, -55, 457, 72), fill="#f3be71")
        draw.polygon([(0, 188), (112, 116), (241, 188), (390, 98), (480, 158), (480, 320), (0, 320)], fill="#789e90")
        draw.rectangle((0, 213, 480, 320), fill="#e9b794")
        for a in range(12):
            draw.line((a*49, 272, a*49-38, 320), fill="#dca887", width=2)
        x, y = 45 + 6*i, 115 + round(7*math.sin(i*math.pi/18))
        draw.ellipse((x-5, y+74, x+124, y+85), fill="#c19172")
        draw.rounded_rectangle((x, y, x+120, y+76), radius=9, fill="#273a39")
        draw.rounded_rectangle((x+22, y-8, x+57, y+8), radius=3, fill="#263936")
        draw.rectangle((x+3, y+19, x+117, y+59), fill="#dd9b62")
        for a in range(15):
            draw.line((x+4+a*8, y+19, x+4+a*8, y+59), fill="#a65a41", width=2)
        for r, color in [(33,"#253837"),(27,"#b5c3a8"),(22,"#406164"),(16,"#203439")]:
            draw.ellipse((x+60-r,y+39-r,x+60+r,y+39+r),fill=color)
        draw.ellipse((x+49,y+28,x+58,y+37),fill="#a2c6ac")
        draw.rectangle((x+94,y+5,x+110,y+11),fill="#fff1c7")
        encoder.stdin.write(image.tobytes())
    encoder.stdin.close()
    if encoder.wait():
        raise SystemExit("ffmpeg failed")

# SDR variable-rate, rotated, silent derivative for timing and orientation tests.
test_assets = root / "app/src/androidTest/assets"
test_assets.mkdir(parents=True, exist_ok=True)
from subprocess import run
from tempfile import TemporaryDirectory
with TemporaryDirectory() as tmp:
    intermediate = str(Path(tmp)/"variable.mp4")
    run(["ffmpeg", "-loglevel", "error", "-y", "-i", str(output), "-an", "-vf",
         "select='lt(n,6)+eq(mod(n,3),0)',scale=240:160", "-fps_mode", "vfr", "-c:v",
         "libx264", "-g", "8", "-pix_fmt", "yuv420p", intermediate], check=True)
    run(["ffmpeg", "-loglevel", "error", "-y", "-display_rotation", "-90", "-i", intermediate, "-c", "copy",
         str(test_assets/"rotated-variable.mp4")], check=True)
