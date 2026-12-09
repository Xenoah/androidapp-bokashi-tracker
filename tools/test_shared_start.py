"""Exercise cold and running-process Android Sharesheet delivery without instrumentation.

Install the app and its matching synthetic sender test APK on a dedicated emulator first.
With --files-app only the production APK and Android's system Files app are needed.
Run with ANDROID_SERIAL set. Only the public UI, package manager and system chooser are used.
"""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

parser = argparse.ArgumentParser()
parser.add_argument("evidence", type=Path)
parser.add_argument("--files-app", action="store_true",
                    help="share generated files from Android's system Files app")
args = parser.parse_args()
args.evidence.mkdir(parents=True, exist_ok=True)
device = os.environ["ANDROID_SERIAL"]
package = "jp.local.bokashi"
sender = "jp.local.bokashi.test/jp.local.bokashi.ShareSenderActivity"


def adb(*command, check=True):
    result = subprocess.run(["adb", "-s", device, *command], capture_output=True, timeout=40)
    if check:
        result.check_returncode()
    return result.stdout


def shell(*command, check=True):
    return adb("shell", *command, check=check).decode().strip()


def pid():
    return shell("pidof", package, check=False)


def hierarchy():
    name = "/data/local/tmp/bokashi-share-ui.xml"
    shell("rm", "-f", name)
    shell("uiautomator", "dump", name, check=False)
    data = adb("exec-out", "cat", name, check=False)
    try:
        return list(ET.fromstring(data).iter("node"))
    except ET.ParseError:
        return []


def poll(inspect, wait=240):
    end = time.monotonic() + wait
    while time.monotonic() < end:
        value = inspect(hierarchy())
        if value:
            return value
        time.sleep(.5)
    raise AssertionError("Timed out waiting for " + inspect.__name__)


def center(view):
    x0, y0, x1, y1 = map(int, re.findall(r"\d+", view["bounds"]))
    return (str((x0 + x1) // 2), str((y0 + y1) // 2))


def share_from_files(kind, folder):
    document = ("content://com.android.externalstorage.documents/document/primary%3ADownload%2F"
                + folder + "%2F" + kind)
    start = shell("am", "start", "-a", "android.intent.action.VIEW", "-d", document,
                  "-t", "vnd.android.document/directory")
    assert "Error" not in start, start
    filename = "Studio.jpg" if kind == "photo" else "Small-faces.mp4"

    def control(nodes, labels):
        return next((n.attrib for n in nodes if n.get("package", "").endswith("documentsui")
                     and (n.get("text") in labels or n.get("content-desc") in labels)), None)

    row = poll(lambda ns: control(ns, (filename,)), 75)
    # The new per-run directory contains exactly one generated fixture. This menu
    # follows the Files app's own selection and sharing flow in grid or list view.
    assert shell("ls", "-1", "/sdcard/Download/" + folder + "/" + kind) == filename
    menu = poll(lambda ns: control(ns, ("More options", "その他のオプション")), 20)
    shell("input", "tap", *center(menu))
    select = poll(lambda ns: control(ns, ("Select all", "すべて選択")), 20)
    shell("input", "tap", *center(select))
    button = poll(lambda ns: control(ns, ("Share", "共有")), 25)
    png = adb("exec-out", "screencap", "-p")
    assert png.startswith(b"\x89PNG")
    (args.evidence / ("files-" + kind + ".png")).write_bytes(png)
    shell("input", "tap", *center(button))
    return row["package"]


def choose(kind, folder=None):
    if folder:
        sources[kind] = share_from_files(kind, folder)
    else:
        start = shell("am", "start", "-f", "0x10008000", "-n", sender, "--es", "fixture", kind)
        assert "Error" not in start, start

    def target(nodes):
        return next((n.attrib for n in nodes if n.get("text") == "ぼかし手帖"
                     and n.get("package") in ("android", "com.android.intentresolver",
                                              "com.google.android.intentresolver")), None)

    try:
        choice = poll(target, 24)
    except AssertionError:
        size = shell("wm", "size").splitlines()[-1]
        w, h = map(int, re.search(r"(\d+)x(\d+)", size).groups())
        shell("input", "swipe", str(w // 2), str(h * 4 // 5), str(w // 2), str(h // 4), "350")
        choice = poll(target, 40)
    image = adb("exec-out", "screencap", "-p")
    assert image.startswith(b"\x89PNG")
    (args.evidence / ("external-sharesheet-" + kind + ".png")).write_bytes(image)
    shell("input", "tap", *center(choice))
    return choice["package"]


def photo_result(nodes):
    labels = [n.get("text", "") for n in nodes if n.get("package") == package]
    if any("顔 2件・全身 2件" in label for label in labels):
        return True
    if any(label in ("隠す場所を選ぶ", "自動検出") for label in labels):
        # Scroll in the page gutter so the gesture cannot edit a mosaic box.
        size = shell("wm", "size").splitlines()[-1]
        _, height = map(int, re.search(r"(\d+)x(\d+)", size).groups())
        shell("input", "swipe", "8", str(height * 4 // 5), "8", str(height // 3), "360")
    return False


def video_result(nodes):
    return any(n.get("package") == package and n.get("text") == "区間の一覧" for n in nodes)


assert "1" in (shell("getprop", "ro.boot.qemu"), shell("getprop", "ro.kernel.qemu"))
shell("input", "keyevent", "KEYCODE_WAKEUP")
shell("wm", "dismiss-keyguard")
offline = "active default network: none" in shell("dumpsys", "connectivity").lower()
assert offline
folder = "BokashiShareQA-" + str(time.time_ns()) if args.files_app else None
sources = {}
staged_files = []
try:
    if folder:
        fixture_root = Path(__file__).resolve().parents[1] / "app/src"
        remote = "/sdcard/Download/" + folder
        shell("mkdir", remote)
        for kind, source, name in [
            ("photo", fixture_root / "main/assets/sample/studio.jpg", "Studio.jpg"),
            ("video", fixture_root / "androidTest/assets/initial-faces.mp4", "Small-faces.mp4"),
        ]:
            shell("mkdir", remote + "/" + kind)
            staged_files.append(remote + "/" + kind + "/" + name)
            adb("push", str(source), staged_files[-1])
    shell("am", "force-stop", package)
    assert not pid()
    photo_chooser = choose("photo", folder)
    assert poll(photo_result, 360)
    first = pid()
    assert first
    video_chooser = choose("video", folder)
    assert poll(video_result, 420)
    assert first == pid(), "Process changed during warm delivery"
finally:
    if folder:
        for file in staged_files:
            shell("rm", "-f", file, check=False)
            shell("rmdir", file.rsplit("/", 1)[0], check=False)
        shell("rmdir", "/sdcard/Download/" + folder, check=False)
path = shell("pm", "path", package).removeprefix("package:")
sha = shell("sha256sum", path).split()[0]
result = {"installed_apk_sha256": sha, "api": int(shell("getprop", "ro.build.version.sdk")),
          "offline": offline, "cold_photo": {"target_process_absent_before_share": True,
          "chooser_package": photo_chooser, "faces": 2, "people": 2},
          "warm_video": {"same_target_process": True, "chooser_package": video_chooser,
          "review_range_list_visible": True}, "extra_file_pick_or_start_taps": 0}
if sources:
    result["source_apps"] = sources
(args.evidence / "external-share.json").write_text(json.dumps(result, indent=2) + "\n")
print(json.dumps(result))
