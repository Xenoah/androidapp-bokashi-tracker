"""Generate freely reusable rotated/scaled/occluded fixtures from the app's original demo."""
from pathlib import Path
import math
import subprocess
import tempfile
from PIL import Image, ImageDraw

root=Path(__file__).resolve().parents[1]
fixtures=root/"app/src/androidTest/assets"
fixtures.mkdir(parents=True,exist_ok=True)
# The first demo frame contains the camera at x45..165, y107..191.
jpeg=subprocess.check_output(["ffmpeg","-v","error","-i",str(root/"app/src/main/assets/sample/camera.mp4"),
                              "-frames:v","1","-f","rawvideo","-pix_fmt","rgb24","pipe:1"])
src=Image.frombytes("RGB",(480,320),jpeg)
tile=src.crop((42,104,169,194)).convert("RGBA")
with tempfile.TemporaryDirectory() as folder:
    tmp=Path(folder)
    for i in range(24):
        color = "#c7d6cf" if i<20 else "#2b344c"
        frame=Image.new("RGB",(384,256),color)
        draw=ImageDraw.Draw(frame)
        if i<20:
            draw.rectangle((0,165,384,256),fill="#dfac86")
            for j in range(7):
                draw.line((j*61,183,j*61-22,254), fill="#d4a17d",width=2)
        scale=.68+.031*i
        angle=-1.65*i
        rotated=tile.resize((round(tile.width*scale),round(tile.height*scale)),Image.Resampling.BICUBIC).rotate(
            angle,Image.Resampling.BICUBIC,expand=True)
        cx=80+8*i;cy=126
        if not 12<=i<=15 and i<20:
            frame.paste(rotated,(cx-rotated.width//2,cy-rotated.height//2),rotated)
        frame.save(tmp/f"{i:03}.png")
    subprocess.run(["ffmpeg","-v","error","-y","-framerate","8","-i",str(tmp/"%03d.png"),"-c:v","libx264",
                    "-g","8","-pix_fmt","yuv420p",str(fixtures/"occlusion.mp4")],check=True)
# A tiny two-frame video for per-frame person + face inference without an Internet connection.
subprocess.run(["ffmpeg","-v","error","-y","-loop","1","-framerate","2","-i",str(root/"app/src/main/assets/sample/studio.jpg"),
                "-vf","scale=480:320","-frames:v","2","-c:v","libx264","-g","2","-pix_fmt","yuv420p",
                str(fixtures/"people.mp4")],check=True)

# Two moving targets with different templates, followed by one disappearance.
with tempfile.TemporaryDirectory() as folder:
    tmp=Path(folder)
    first=tile.convert("RGB").resize((85,60), Image.Resampling.BICUBIC)
    book=Image.new("RGB",(62,80),"#3b4857")
    pen=ImageDraw.Draw(book)
    pen.rounded_rectangle((2,2,59,78),radius=3,fill="#2e668d",outline="#e4b463",width=3)
    pen.rectangle((8,5,11,73),fill="#5ba4ad")
    pen.ellipse((23,13,49,39),fill="#f2ce67",outline="#322b42",width=3)
    for n in range(3):
        pen.rectangle((18,49+n*7,53-n*5,52+n*7),fill="#e4e6d3")
    for i in range(8):
        frame=Image.new("RGB",(384,256),"#c7d6cf")
        pen=ImageDraw.Draw(frame)
        pen.rectangle((0,170,384,256),fill="#dfa983")
        frame.paste(first,(30+6*i,42))
        if i<6:
            frame.paste(book,(251-4*i,132))
        frame.save(tmp/f"{i:03}.png")
    subprocess.run(["ffmpeg","-v","error","-y","-framerate","6","-i",str(tmp/"%03d.png"),
                    "-c:v","libx264","-g","6","-pix_fmt","yuv420p",str(fixtures/"two-objects.mp4")],check=True)
