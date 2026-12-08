"""Build a minute of variable-rate motion from the original bundled camera animation."""
from pathlib import Path
import subprocess

root = Path(__file__).resolve().parents[1]
source = root / "app/src/main/assets/sample/camera.mp4"
target = root / "app/src/androidTest/assets/long-camera.mp4"
pixels = subprocess.check_output([
    "ffmpeg", "-v", "error", "-i", str(source), "-map", "0:v:0", "-pix_fmt", "yuv420p",
    "-fps_mode", "passthrough", "-f", "rawvideo", "pipe:1",
])
stride = 480 * 320 * 3 // 2
assert len(pixels) == 36 * stride
# Three successive frames occupy 1, 3 and 2 ticks of a 24 Hz clock.
timing = "settb=1/24000,setpts='floor(N/3)*6000+if(eq(mod(N,3),0),0,if(eq(mod(N,3),1),1000,4000))'"
command = ["ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "yuv420p",
           "-s", "480x320", "-r", "12", "-i", "pipe:0", "-f", "lavfi",
           "-i", "sine=f=523:r=48000:d=60", "-vf", "scale=960:640," + timing,
           "-c:v", "libx264", "-preset", "fast", "-threads", "2", "-bf", "0", "-g", "48",
           "-bsf:v", "setts=duration='if(eq(mod(N,3),0),1000,if(eq(mod(N,3),1),3000,2000))'",
           "-fps_mode", "passthrough", "-enc_time_base:v", "1:24000", "-video_track_timescale", "24000",
           "-c:a", "aac", "-b:a", "64k", "-movflags", "+faststart", str(target)]
with subprocess.Popen(command, stdin=subprocess.PIPE) as process:
    for index in range(720):
        frame = min(index % 70, 70 - index % 70)
        process.stdin.write(pixels[frame * stride:(frame + 1) * stride])
    process.stdin.close()
    if process.wait():
        raise SystemExit("FFmpeg could not encode the fixture")
