#!/usr/bin/env python3
"""Inspect the public IGN Cartography 1:25k WFS capabilities.

This discovers the exact published feature type names before any layer is
downloaded. It does not download feature data or imply redistribution rights.
"""
from __future__ import annotations

import argparse
import sys
import urllib.error
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET

DEFAULT_ENDPOINT = "https://geos.snitcr.go.cr/be/IGN_25/wfs?"
USER_AGENT = "LifeTrack-CartographyResearch/1.0 (+https://github.com/Pipex2110/track-life)"


def local_name(tag: str) -> str:
    return tag.rsplit("}", 1)[-1]


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--endpoint", default=DEFAULT_ENDPOINT)
    args = parser.parse_args()
    query = urllib.parse.urlencode(
        {"service": "WFS", "request": "GetCapabilities", "version": "2.0.0"}
    )
    separator = "" if args.endpoint.endswith("?") else ("&" if "?" in args.endpoint else "?")
    url = f"{args.endpoint}{separator}{query}"
    request = urllib.request.Request(
        url, headers={"User-Agent": USER_AGENT, "Accept": "application/xml"}
    )
    try:
        with urllib.request.urlopen(request, timeout=60) as response:
            payload = response.read()
    except (urllib.error.URLError, TimeoutError) as exc:
        print(f"WFS capabilities request failed: {exc}", file=sys.stderr)
        return 1

    try:
        root = ET.fromstring(payload)
    except ET.ParseError as exc:
        print(f"Invalid WFS XML response: {exc}", file=sys.stderr)
        return 1

    if local_name(root.tag) == "ExceptionReport":
        print(ET.tostring(root, encoding="unicode"), file=sys.stderr)
        return 1

    found = 0
    for node in root.iter():
        if local_name(node.tag) != "FeatureType":
            continue
        values = {}
        for child in node:
            key = local_name(child.tag)
            if key in {"Name", "Title", "DefaultCRS", "DefaultSRS"}:
                values[key] = (child.text or "").strip()
        print(
            f"name={values.get('Name', '')}\t"
            f"title={values.get('Title', '')}\t"
            f"crs={values.get('DefaultCRS', values.get('DefaultSRS', ''))}"
        )
        found += 1

    if not found:
        print("No FeatureType entries found; inspect the returned capabilities document.")
        return 2
    print(f"Discovered {found} feature types.")
    print("Review each layer's metadata and licence before downloading or redistributing.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
