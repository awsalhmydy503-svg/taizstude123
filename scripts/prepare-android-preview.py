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
    if not any(p.get(attr("name")) == "android.permission.INTERNET" for p in root.findall("uses-permission")):
        permission = ET.Element("uses-permission", {attr("name"): "android.permission.INTERNET"})
        root.insert(0, permission)
    tree.write(path, encoding="utf-8", xml_declaration=True)
if __name__ == "__main__":
    prepare(Path(sys.argv[1]))
