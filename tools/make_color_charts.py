"""Build four original SDR calibration clips and reference RGB samples decoded by FFmpeg."""
import json
import subprocess
from pathlib import Path

root = Path(__file__).resolve().parents[1]
assets = root / "app/src/androidTest/assets"
width, height = 192, 96
patches = [(8,8,8),(34,45,59),(65,185,118),(220,59,45),(242,242,242),(55,90,211),(213,170,59),(122,122,122)]
frame = bytearray()
for y in range(height):
    for x in range(width):
        base = patches[(y // 48) * 4 + x // 48]
        delta = (18 if (x//2+y//2)%2 else -18) if 74 <= x < 118 and 32 <= y < 64 else 0
        frame.extend(max(0,min(c+delta,255)) for c in base)
report = {}
for standard, matrix, primaries in [("601","bt601","smpte170m"),("709","bt709","bt709")]:
    for levels, sample_range, pixfmt in [("full","pc","yuvj420p"),("limited","tv","yuv420p")]:
        name = f"chart-{standard}-{levels}.mp4"
        output = assets / name
        subprocess.run(["ffmpeg","-hide_banner","-loglevel","error","-y","-f","rawvideo","-pixel_format","rgb24",
            "-video_size",f"{width}x{height}","-framerate","3","-i","pipe:0",
            "-vf",f"scale=out_color_matrix={matrix}:out_range={sample_range},format={pixfmt}",
            "-c:v","libx264","-profile:v","baseline","-preset","medium","-crf","10",
            "-color_range",sample_range,"-colorspace",primaries,"-color_primaries",primaries,"-color_trc","bt709",
            "-threads","1","-movflags","+faststart",str(output)],input=bytes(frame)*3,check=True)
        rgb = subprocess.check_output(["ffmpeg","-v","error","-i",str(output),"-frames:v","1","-f","rawvideo","-pix_fmt","rgb24","pipe:1"])
        samples=[]
        for y in [16,80]:
            for x in [24,72,120,168]:
                i = (y*width+x)*3
                samples.append({"x":x,"y":y,"rgb":list(rgb[i:i+3])})
        report[name] = {"samples":samples,"matrix":primaries,"range":sample_range}
(assets/"color-charts.json").write_text(json.dumps(report,indent=2)+"\n")
