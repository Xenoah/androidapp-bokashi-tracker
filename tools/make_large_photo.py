"""Generate a rights-cleared 48 MP chart with a portrait EXIF display orientation."""
from pathlib import Path
from PIL import Image, ImageDraw

dest = Path(__file__).resolve().parents[1] / "app/src/androidTest/assets/large-chart.jpg"
chart = Image.new("RGB", (8000, 6000), "#506b80")
draw = ImageDraw.Draw(chart)
# In a clockwise rotation, the physical bottom-left corner appears at display top-left.
draw.rectangle((0, 5000, 1200, 5999), fill="#e66228")
draw.rectangle((0, 0, 1200, 999), fill="#208cd0")
for x in range(2800, 5200, 48):
    draw.rectangle((x, 2000, x + 23, 3999), fill="#e9ecbf")
    draw.rectangle((x + 24, 2000, x + 47, 3999), fill="#25342b")
exif = Image.Exif()
exif[274] = 6
exif[270] = "BOKASHI_LARGE_TEST_CHART"
chart.save(dest, quality=88, exif=exif)
