"""Create moving front, profile and rear views from an original generated turnaround sheet."""
from pathlib import Path
import subprocess
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
# The actor moves 9 px per presented frame; the centre-front frame is the first clear face.
POSES = (2, 2, 1, 0, 1, 2, 2, 2, 2, 1, 0, 1, 2)
CENTRES = (247, 239, 236)  # x within each 480px-wide panel
START_X = 141
STEP_X = 9

def make(sheet, replacement):
    frames = []
    for i, pose in enumerate(POSES):
        if replacement:
            pose = 0 if i <= 1 or i >= 9 else 2
        centre = CENTRES[pose] + 480 * pose
        panel = sheet.crop((centre - 118, 0, centre + 118, 480)).resize((148, 300), Image.Resampling.LANCZOS)
        if replacement and 2 <= i < 9:
            # Simulated substitution at the same location, with different clothing.
            pixel = panel.load()
            for y in range(35, 175):
                for x in range(panel.width):
                    r, g, b = pixel[x, y]
                    if r > b * 1.55 and g > b * 1.30:
                        pixel[x, y] = (b // 2, b, max(70, g))
        frame = Image.new("RGB", (480, 320), (188, 186, 188))
        frame.paste(panel, (START_X + STEP_X*i - panel.width//2, 10))
        frames.append(frame.tobytes())
    name = "turn-replacement" if replacement else "turnaround"
    subprocess.run(["ffmpeg","-nostdin","-v","error","-y","-f","rawvideo","-pixel_format","rgb24",
        "-video_size","480x320","-framerate","5","-i","pipe:0","-f","lavfi","-i",
        "sine=frequency=520:sample_rate=48000:duration=2.6","-t","2.6","-threads","1","-c:v",
        "libx264","-g","13","-crf","18","-pix_fmt","yuv420p","-colorspace","smpte170m",
        "-color_range","tv","-color_trc","bt709","-color_primaries","smpte170m","-c:a","aac",
        "-movflags","+faststart",str(ROOT / ("app/src/androidTest/assets/"+name+".mp4"))],
        input=b"".join(frames),check=True)

if __name__ == "__main__":
    with Image.open(ROOT / "tools/fixtures/turn-poses.jpg") as image:
        for replacement in (False, True):
            make(image.convert("RGB"), replacement)
