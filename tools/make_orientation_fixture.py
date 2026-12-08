"""Generate an original asymmetric chart for the eight MP4 display orientations."""
from pathlib import Path
import subprocess

root = Path(__file__).resolve().parents[1]
width, height = 160, 96
colors = [(180, 76, 76), (75, 174, 75), (75, 76, 180), (178, 154, 64)]
frame = bytearray()
for y in range(height):
    for x in range(width):
        color = colors[2 * (y >= height // 2) + (x >= width // 2)]
        delta = 38 if (x // 2 + y // 2) % 2 else -38
        frame.extend(value + delta for value in color)
target = root / "app/src/androidTest/assets/orientation-chart.mp4"
subprocess.run([
    "ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24",
    "-s", f"{width}x{height}", "-r", "12", "-i", "pipe:0", "-f", "lavfi",
    "-i", "sine=frequency=510:sample_rate=48000:duration=0.25", "-c:v", "libx264",
    "-threads:v", "1", "-crf", "12", "-pix_fmt", "yuv420p", "-bf", "0",
    "-c:a", "aac", "-movflags", "+faststart", str(target),
], input=bytes(frame) * 3, check=True)
