"""Create a two-tile video call using the bundled, generated studio photo."""
from pathlib import Path
import subprocess

repo = Path(__file__).resolve().parents[1]
assets = repo / "app/src/androidTest/assets"
photo = repo / "app/src/main/assets/sample/studio.jpg"
# One person starts further from the camera and becomes larger. The right tile stays still.
filters = (
    "[0:v]scale=480:320,split=3[far][near][right];"
    "[far]crop=240:320:0:0,scale=60:80,pad=240:320:90:120:color=0xc0c0c0[small];"
    "[near]crop=240:320:0:0,scale=132:176,pad=240:320:54:72:color=0xc0c0c0[large];"
    "[small][large]overlay=enable='gte(n,3)'[left];"
    "[right]crop=240:320:240:0[other];[left][other]hstack,format=yuv420p[out]"
)
subprocess.run(["ffmpeg","-hide_banner","-loglevel","error","-nostdin","-y","-loop","1",
                "-framerate","4","-i",str(photo),"-f","lavfi","-i",
                "sine=frequency=455:sample_rate=48000:duration=1.5","-filter_complex_threads","1",
                "-filter_complex",filters,"-map","[out]","-map","1:a:0","-t","1.5",
                "-threads","1","-c:v","libx264","-crf","18","-g","6","-pix_fmt","yuv420p",
                "-color_range","tv","-colorspace","smpte170m","-color_primaries","smpte170m",
                "-color_trc","bt709","-c:a","aac","-movflags","+faststart",str(assets/"initial-faces.mp4")],
               check=True)
# A genuine later entrance, used to exercise the editor's explicit confirmation.
subprocess.run(["ffmpeg","-v","error","-y","-i",str(assets/"initial-faces.mp4"),"-vf",
                "drawbox=x=0:y=0:w=240:h=320:color=0xc0c0c0:t=fill:enable='lt(n,3)'",
                "-c:v","libx264","-crf","18","-threads","1","-g","6","-c:a","copy",
                "-movflags","+faststart",str(assets/"face-entrance.mp4")], check=True)
# The second face stays small for the entire clip, with no later rise in detections.
subprocess.run(["ffmpeg","-v","error","-y","-i",str(assets/"initial-faces.mp4"),"-vf",
                "trim=end_frame=1,tpad=stop_mode=clone:stop=5","-c:v","libx264","-crf","18",
                "-threads","1","-g","6","-c:a","copy","-movflags","+faststart",
                str(assets/"persistently-small-face.mp4")],check=True)
# During frame 2, a different miniature participant is visible to the right of the
# selected place. The original participant returns on frame 3. Do not reconnect across it.
subprocess.run(["ffmpeg","-v","error","-nostdin","-y","-i",str(assets/"initial-faces.mp4"),
                "-loop","1","-i",str(photo),"-filter_complex_threads","1","-filter_complex",
                "[1:v]scale=480:320,crop=240:320:240:0,scale=48:64[twin];"
                "[0:v]drawbox=x=0:y=0:w=240:h=320:color=0xc0c0c0:t=fill:enable='eq(n,1)'[base];"
                "[base][twin]overlay=x=132:y=122:enable='eq(n,1)':shortest=1[v]",
                "-map","[v]","-map","0:a","-frames:v","6","-c:v","libx264","-threads","1",
                "-crf","18","-g","6","-c:a","copy","-movflags","+faststart",
                str(assets/"interval-occlusion.mp4")],check=True)
