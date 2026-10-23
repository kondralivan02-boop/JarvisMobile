#!/usr/bin/env python3
"""Lab packaging contract only; build/install behavior must be checked on Android."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
build = (root / "app/build.gradle.kts").read_text(encoding="utf-8")
manifest = root / "app/src/lab/AndroidManifest.xml"
values = root / "app/src/lab/res/values/strings.xml"

assert 'applicationId = "io.jarvis.mobile"' in build
assert 'create("lab") {' in build
assert 'initWith(getByName("debug"))' in build
assert 'applicationIdSuffix = ".lab"' in build
assert 'versionNameSuffix = "-lab"' in build
lab_versions = re.findall(r'withBuildType\("lab"\).*?\.versionCode\.set\((\d+)\)', build, re.S)
assert len(lab_versions) == 1 and int(lab_versions[0]) >= 13, "Lab requires one unambiguous update version >=13"
assert '"OWNER_DEVICE_SHA256"' in build and '"OWNER_ACCOUNT_SHA256"' in build
assert 'JARVIS_LAB_OWNER_DEVICE_SHA256' not in build
assert 'JARVIS_LAB_OWNER_ACCOUNT_SHA256' not in build
assert '"OWNER_DEVICE_SHA256", "\\"\\""' in build
assert '"OWNER_ACCOUNT_SHA256", "\\"\\""' in build
lab_manifest = ET.parse(manifest).getroot()
assert lab_manifest.find("application") is not None
labels = [v.attrib.get("{http://schemas.android.com/apk/res/android}label") for v in
          lab_manifest.find("application").findall("service")]
assert "Jarvis Lab control" in labels and "Jarvis Lab notifications" in labels
resources = ET.parse(values).getroot()
assert any(x.attrib.get("name") == "app_name" and x.text == "Jarvis Lab"
           for x in resources.findall("string"))
print("LAB VARIANT CONTRACT: PASS (static only; APK not built)")
