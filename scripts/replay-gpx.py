#!/usr/bin/env python3
"""Replay GPX track points into an Android emulator using `adb emu geo fix`."""
import argparse
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

NS = {"gpx": "http://www.topografix.com/GPX/1/1"}

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("gpx", type=Path, help="GPX file with track points")
    parser.add_argument("--serial", default="emulator-5554", help="ADB emulator serial")
    parser.add_argument("--interval", type=float, default=5.0, help="Seconds between points")
    parser.add_argument("--repeat", type=int, default=1, help="Number of passes")
    args = parser.parse_args()
    if args.interval < 0.2 or args.repeat < 1:
        parser.error("--interval must be >= 0.2 and --repeat >= 1")
    root = ET.parse(args.gpx).getroot()
    points = root.findall(".//gpx:trkpt", NS)
    if not points:
        parser.error("GPX contains no trkpt elements")
    check = subprocess.run(["adb", "-s", args.serial, "get-state"], capture_output=True, text=True)
    if check.returncode or check.stdout.strip() != "device":
        print(f"ADB device {args.serial} is not ready: {check.stderr.strip()}", file=sys.stderr)
        return 2
    print(f"Replaying {len(points)} points x {args.repeat} on {args.serial}")
    for lap in range(args.repeat):
        for index, point in enumerate(points, 1):
            lat, lon = point.attrib["lat"], point.attrib["lon"]
            subprocess.run(["adb", "-s", args.serial, "emu", "geo", "fix", lon, lat], check=True)
            print(f"lap {lap + 1}/{args.repeat} point {index}/{len(points)}: {lat},{lon}", flush=True)
            if index < len(points) or lap + 1 < args.repeat:
                time.sleep(args.interval)
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
