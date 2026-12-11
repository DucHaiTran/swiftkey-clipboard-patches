#!/usr/bin/env python3
"""Save a phone's keyboard settings as the defaults of the next build.

Usage: scripts/export-settings.py <adb serial> [package]

The phone must run a build with the "Default settings" patch (default package org.morphe.swiftkey).
"""
import base64
import json
import pathlib
import re
import subprocess
import sys

TARGET = pathlib.Path(__file__).resolve().parent.parent / "patches/src/main/resources/settings/default_settings.json"


def main():
    if len(sys.argv) not in (2, 3):
        raise SystemExit(__doc__)
    serial = sys.argv[1]
    package = sys.argv[2] if len(sys.argv) == 3 else "org.morphe.swiftkey"
    receiver = package + "/app.morphe.extension.swiftkey.SettingsExportReceiver"
    output = subprocess.run(
        ["adb", "-s", serial, "shell", "am", "broadcast", "--user", "0", "--include-stopped-packages", "-n", receiver],
        check=True, capture_output=True, text=True, timeout=60).stdout
    match = re.search(r'result=1, data="([A-Za-z0-9+/=]+)"', output)
    if not match:
        raise SystemExit("No settings came back:\n" + output)
    settings = json.loads(base64.b64decode(match.group(1)))
    unlisted = settings.pop("unlisted", [])
    languages = settings.pop("languages", "")
    if not any(settings.values()):
        raise SystemExit("The phone has no saved settings yet")
    TARGET.parent.mkdir(parents=True, exist_ok=True)
    TARGET.write_text(json.dumps(settings, indent=2, ensure_ascii=False, sort_keys=True) + "\n", encoding="utf-8")
    print(f"{sum(map(len, settings.values()))} settings saved to {TARGET}")
    print("Typing languages on the phone (not saved):", languages or "unknown")
    print("Other stored keys (not saved):", ", ".join(unlisted))


main()
