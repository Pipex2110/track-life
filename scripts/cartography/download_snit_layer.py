#!/usr/bin/env python3
"""Discover and download a selected SNIT/IGN WFS layer for private, non-commercial evaluation.

The script does not grant rights to reuse data. It requires an explicit
non-commercial-use acknowledgement and writes only below data/cartography/raw/.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET
from datetime import datetime, timezone
from pathlib import Path

DEFAULT_ENDPOINT = "https://geos.snitcr.go.cr/be/IGN_25/wfs?"
USER_AGENT = "LifeTrack-CartographyResearch/1.0 (+https://github.com/Pipex2110/track-life)"
RAW_DIR = Path("data/cartography/raw")


def local_name(tag: str) -> str:
    return tag.rsplit("}", 1)[-1]


def request_bytes(url: str, accept: str, timeout: int) -> bytes:
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT, "Accept": accept})
    with urllib.request.urlopen(req, timeout=timeout) as response:
        return response.read()


def build_url(endpoint: str, params: dict[str, str]) -> str:
    separator = "&" if "?" in endpoint and not endpoint.endswith("?") else ""
    return endpoint + separator + urllib.parse.urlencode(params)


def discover(endpoint: str, timeout: int) -> list[dict[str, str]]:
    url = build_url(endpoint, {
        "service": "WFS", "request": "GetCapabilities", "version": "2.0.0"
    })
    root = ET.fromstring(request_bytes(url, "application/xml", timeout))
    if local_name(root.tag) == "ExceptionReport":
        raise RuntimeError(ET.tostring(root, encoding="unicode"))
    layers: list[dict[str, str]] = []
    for node in root.iter():
        if local_name(node.tag) != "FeatureType":
            continue
        values: dict[str, str] = {}
        for child in node:
            key = local_name(child.tag)
            if key in {"Name", "Title", "DefaultCRS", "DefaultSRS"}:
                values[key] = (child.text or "").strip()
        if values.get("Name"):
            layers.append(values)
    return layers


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--endpoint", default=DEFAULT_ENDPOINT)
    parser.add_argument("--list", action="store_true", help="List published feature types; do not download.")
    parser.add_argument("--type-name", help="Exact feature type name copied from --list.")
    parser.add_argument("--output", help="Output filename (must remain inside data/cartography/raw/).")
    parser.add_argument("--page-size", type=int, default=500)
    parser.add_argument("--timeout", type=int, default=60)
    parser.add_argument("--delay", type=float, default=0.2, help="Pause between WFS pages.")
    parser.add_argument(
        "--allow-noncommercial-personal-use", action="store_true",
        help="Acknowledge SNIT's published restriction against commercial use of direct or derived data.",
    )
    args = parser.parse_args()

    if not 1 <= args.page_size <= 1000:
        parser.error("--page-size must be between 1 and 1000")
    if args.timeout < 1 or args.delay < 0:
        parser.error("--timeout must be positive and --delay cannot be negative")

    try:
        layers = discover(args.endpoint, args.timeout)
    except (urllib.error.URLError, TimeoutError, ET.ParseError, OSError, RuntimeError) as exc:
        print(f"SNIT GetCapabilities failed: {exc}", file=sys.stderr)
        return 1

    if args.list:
        for layer in layers:
            print(
                f"name={layer.get('Name','')}\ttitle={layer.get('Title','')}\t"
                f"crs={layer.get('DefaultCRS', layer.get('DefaultSRS',''))}"
            )
        print(f"Discovered {len(layers)} feature types.")
        return 0

    if not args.type_name:
        parser.error("provide --list first, then --type-name with an exact published feature type")
    if not args.allow_noncommercial_personal_use:
        parser.error("download requires --allow-noncommercial-personal-use")
    selected = next((layer for layer in layers if layer.get("Name") == args.type_name), None)
    if selected is None:
        parser.error("--type-name is not present in the current GetCapabilities response")

    RAW_DIR.mkdir(parents=True, exist_ok=True)
    filename = args.output or re.sub(r"[^A-Za-z0-9_.-]+", "_", args.type_name) + ".geojson"
    output = (RAW_DIR / filename).resolve()
    raw_root = RAW_DIR.resolve()
    if output.parent != raw_root or output.suffix.lower() not in {".geojson", ".json"}:
        parser.error("--output must be a .geojson/.json filename directly inside data/cartography/raw/")
    if output.exists():
        parser.error(f"refusing to overwrite existing file: {output}")

    features: list[dict] = []
    start = 0
    matched: int | None = None
    while True:
        params = {
            "service": "WFS",
            "version": "2.0.0",
            "request": "GetFeature",
            "typeNames": args.type_name,
            "outputFormat": "application/json",
            "srsName": "EPSG:4326",
            "count": str(args.page_size),
            "startIndex": str(start),
        }
        url = build_url(args.endpoint, params)
        try:
            payload = request_bytes(url, "application/geo+json, application/json", args.timeout)
            document = json.loads(payload)
        except (urllib.error.URLError, TimeoutError, OSError, json.JSONDecodeError) as exc:
            print(f"WFS page at startIndex={start} failed: {exc}", file=sys.stderr)
            return 2
        if not isinstance(document, dict) or not isinstance(document.get("features"), list):
            print(f"WFS returned no GeoJSON FeatureCollection at startIndex={start}", file=sys.stderr)
            return 2
        page = document["features"]
        features.extend(page)
        raw_matched = document.get("numberMatched")
        if raw_matched not in (None, "unknown"):
            try:
                matched = int(raw_matched)
            except (TypeError, ValueError):
                matched = None
        print(f"Fetched {len(page)} features; total accumulated={len(features)}")
        if not page or len(page) < args.page_size or (matched is not None and len(features) >= matched):
            break
        start += len(page)
        if args.delay:
            time.sleep(args.delay)

    if not features:
        print("The selected feature type returned zero features; no file written.", file=sys.stderr)
        return 3

    collection = {
        "type": "FeatureCollection",
        "name": args.type_name,
        "crs": {"type": "name", "properties": {"name": "urn:ogc:def:crs:OGC:1.3:CRS84"}},
        "features": features,
    }
    encoded = (json.dumps(collection, ensure_ascii=False, separators=(",", ":")) + "\n").encode("utf-8")
    output.write_bytes(encoded)
    digest = hashlib.sha256(encoded).hexdigest()
    manifest = {
        "source": "SNIT / IGN",
        "service": args.endpoint,
        "feature_type": args.type_name,
        "title": selected.get("Title"),
        "published_crs": selected.get("DefaultCRS", selected.get("DefaultSRS")),
        "requested_output_crs": "EPSG:4326",
        "downloaded_at_utc": datetime.now(timezone.utc).isoformat(),
        "feature_count": len(features),
        "number_matched_reported": matched,
        "sha256": digest,
        "usage_scope": "private personal non-commercial evaluation only",
        "commercial_use": "prohibited by SNIT general terms; do not use commercially without written authorization",
        "redistribution": "not approved; do not publish, bundle, or redistribute",
        "attribution": "Source: Instituto Geográfico Nacional (IGN) / Sistema Nacional de Información Territorial (SNIT), Costa Rica",
    }
    manifest_path = output.with_suffix(output.suffix + ".manifest.json")
    manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"Saved {len(features)} features to {output}")
    print(f"SHA-256: {digest}")
    print(f"Manifest: {manifest_path}")
    print("Local evaluation only. Do not redistribute or use commercially.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
