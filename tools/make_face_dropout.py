"""Create a six-frame face-occlusion clip from the bundled generated studio photo."""
from pathlib import Path
import subprocess

repo = Path(__file__).resolve().parents[1]
photo = repo/"app/src/main/assets/sample/studio.jpg"
video = repo/"app/src/androidTest/assets/face-dropout.mp4"
filters = ("scale=480:320:out_color_matrix=bt601:out_range=tv,format=yuv420p,"
           "drawbox=x=94:y=15:w=58:h=77:color=0x65818f:t=fill:enable='between(n,2,3)',"
           "drawbox=x=99:y=25:w=48:h=5:color=0xcab894:t=fill:enable='between(n,2,3)'")
subprocess.run(["ffmpeg","-v","error","-y","-loop","1","-framerate","4","-i",str(photo),
                "-f","lavfi","-i","sine=frequency=380:sample_rate=48000:duration=1.5",
                "-vf",filters,"-t","1.5","-threads","1","-c:v","libx264","-g","6",
                "-pix_fmt","yuv420p","-color_range","tv","-colorspace","smpte170m","-color_primaries","smpte170m","-color_trc","bt709","-c:a","aac","-movflags","+faststart",str(video)],check=True)
