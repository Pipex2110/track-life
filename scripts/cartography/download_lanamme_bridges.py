#!/usr/bin/env python3
"""Download LanammeUCR bridge points for LOCAL evaluation only.

The source does not expose a clear redistribution licence in the metadata reviewed.
This tool therefore requires --internal-use-only and writes outside tracked source
data. Do not commit generated GeoJSON until permission/licensing is confirmed.
"""
from __future__ import annotations

import argparse
import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime, timezone
from pathlib import Path

SERVICE = (
    "https://gis.lanamme.ucr.ac.cr/server/rest/services/"
    "Servicios_WMS/LanammeUCR_PUENTES_RVN_1/FeatureServer"
)
LAYER_ID = 0
PAGE_SIZE = 1000
USER_AGENT = "LifeTrack-CartographyResearch/1.0 (+https://github.com/Pipex2110/track-life)"


def get_json(url: str, params: dict[str, object]) -> dict:
    query = urllib.parse.urlencode(params)
    request = urllib.request.Request(
        f"{url}?{query}",
        headers={"User-Agent": USER_AGENT, "Accept": "application/json"},
    )
    with urllib.request.urlopen(request, timeout=60) as response:
        payload = response.read()
    result = json.loads(payload.decode("utf-8"))
    if "error" in result:
        raise RuntimeError(f"ArcGIS service error: {result['error']}")
    return result


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--output",
        type=Path,
        default=Path("data/cartography/raw/lanamme_bridges_epsg4326.geojson"),
        help="Local output path (default is under the Git-ignored raw directory).",
    )
    parser.add_argument(
        "--internal-use-only",
        action="store_true",
        help="Acknowledge that download is for local evaluation, not redistribution.",
    )
    args = parser.parse_args()

    if not args.internal_use_only:
        parser.error(
            "Download is gated: pass --internal-use-only only for local evaluation. "
            "Redistribution is blocked by this project until written licence/permission is confirmed."
        )

    layer_url = f"{SERVICE}/{LAYER_ID}"
    metadata = get_json(layer_url, {"f": "pjson"})
    count_info = get_json(
        f"{layer_url}/query",
        {"where": "1=1", "returnCountOnly": "true", "f": "json"},
    )
    expected = int(count_info.get("count", -1))
    if expected < 0:
        raise RuntimeError(f"Could not obtain feature count: {count_info}")

    features: list[dict] = []
    offset = 0
    while offset < expected:
        page = get_json(
            f"{layer_url}/query",
            {
                "where": "1=1",
                "outFields": "*",
                "returnGeometry": "true",
                "outSR": "4326",
                "f": "geojson",
                "resultOffset": offset,
                "resultRecordCount": PAGE_SIZE,
                "orderByFields": "OBJECTID ASC",
            },
        )
        batch = page.get("features", [])
        if not batch:
            break
        features.extend(batch)
        offset += len(batch)
        print(f"Retrieved {len(features)} / {expected}", file=sys.stderr)
        if len(batch) < PAGE_SIZE:
            break
        time.sleep(0.2)

    if len(features) != expected:
        raise RuntimeError(
            f"Incomplete download: expected {expected}, received {len(features)}. "
            "No output was written."
        )

    output = args.output
    output.parent.mkdir(parents=True, exist_ok=True)
    collection = {
        "type": "FeatureCollection",
        "name": "lanamme_bridges_local_evaluation",
        "crs": {"type": "name", "properties": {"name": "urn:ogc:def:crs:OGC:1.3:CRS84"}},
        "features": features,
    }
    temporary = output.with_suffix(output.suffix + ".tmp")
    temporary.write_text(
        json.dumps(collection, ensure_ascii=False, separators=(",", ":")),
        encoding="utf-8",
    )
    temporary.replace(output)

    manifest = {
        "source": SERVICE,
        "layer_id": LAYER_ID,
        "layer_name": metadata.get("name"),
        "source_spatial_reference": (metadata.get("extent") or {}).get("spatialReference"),
        "requested_output_spatial_reference": "EPSG:4326",
        "feature_count_expected": expected,
        "feature_count_downloaded": len(features),
        "downloaded_at_utc": datetime.now(timezone.utc).isoformat(),
        "copyright_text": metadata.get("copyrightText"),
        "redistribution_license": "UNVERIFIED — local evaluation only; do not redistribute",
        "source_last_edit_date_epoch_ms": (metadata.get("editingInfo") or {}).get("dataLastEditDate"),
        "output_file": str(output),
    }
    manifest_path = output.with_suffix(output.suffix + ".manifest.json")
    manifest_path.write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2) + os.linesep,
        encoding="utf-8",
    )
    print(f"Saved {len(features)} features to {output}")
    print(f"Manifest: {manifest_path}")
    print("WARNING: local evaluation only; redistribution licence is unverified.")
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except (urllib.error.URLError, TimeoutError, json.JSONDecodeError, RuntimeError) as exc:
        print(f"Download failed: {exc}", file=sys.stderr)
        raise SystemExit(1)
