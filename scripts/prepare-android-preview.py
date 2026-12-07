"""Configure the generated Android preview manifest, not a production release."""
import sys
import xml.etree.ElementTree as ET
from pathlib import Path
ANDROID = "http://schemas.android.com/apk/res/android"
ET.register_namespace("android", ANDROID)
def attr(name):
    return "{" + ANDROID + "}" + name
def prepare(path):
    tree = ET.parse(path)
    root = tree.getroot()
    app = root.find("application")
    if app is None:
        raise ValueError("Missing application element")
    app.set(attr("icon"), "@drawable/taiz_mark")
    app.set(attr("label"), "رؤية تعز - نسخة معاينة")
    app.set(attr("allowBackup"), "false")
    app.set(attr("usesCleartextTraffic"), "false")
    for name in ("INTERNET", "CAMERA", "RECORD_AUDIO", "MODIFY_AUDIO_SETTINGS"):
        full_name = "android.permission." + name
        if not any(p.get(attr("name")) == full_name for p in root.findall("uses-permission")):
            root.insert(0, ET.Element("uses-permission", {attr("name"): full_name}))
    for name in ("android.hardware.camera", "android.hardware.microphone"):
        if not any(p.get(attr("name")) == name for p in root.findall("uses-feature")):
            root.insert(0, ET.Element("uses-feature", {attr("name"): name, attr("required"): "false"}))
    tree.write(path, encoding="utf-8", xml_declaration=True)
if __name__ == "__main__":
    prepare(Path(sys.argv[1]))
