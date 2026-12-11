#!/usr/bin/env python3
"""Download one SNIT/IGN WFS layer with durable, resumable page checkpoints.

Raw data is written only below data/cartography/raw/. A successful download is
exported atomically to GeoJSON EPSG:4326 with a provenance manifest. The SQLite
checkpoint is retained after interruptions and removed only after both final
files have been written successfully.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import shutil
import sqlite3
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

DEFAULT_ENDPOINT = "https://geos.snitcr.go.cr/be/IGN_25/wfs?"
USER_AGENT = "LifeTrack-CartographyResearch/1.1 (+https://github.com/Pipex2110/track-life)"
RAW_DIR = Path("data/cartography/raw")
OUTPUT_CRS = "EPSG:4326"


def local_name(tag: str) -> str:
    return tag.rsplit("}", 1)[-1]


def build_url(endpoint: str, params: dict[str, str]) -> str:
    separator = "" if endpoint.endswith(("?", "&")) else ("&" if "?" in endpoint else "?")
    return endpoint + separator + urllib.parse.urlencode(params)


def request_bytes(
    url: str,
    accept: str,
    timeout: int,
    retry_attempts: int = 4,
    retry_backoff: float = 1.5,
) -> bytes:
    """Fetch with bounded retries for transient network/server failures."""
    for attempt in range(retry_attempts + 1):
        req = urllib.request.Request(
            url, headers={"User-Agent": USER_AGENT, "Accept": accept}
        )
        try:
            with urllib.request.urlopen(req, timeout=timeout) as response:
                return response.read()
        except urllib.error.HTTPError as exc:
            retryable = exc.code == 429 or 500 <= exc.code <= 599
            if not retryable or attempt >= retry_attempts:
                raise
            retry_after = exc.headers.get("Retry-After")
            try:
                delay = min(float(retry_after), 120.0) if retry_after else retry_backoff * (2**attempt)
            except ValueError:
                delay = retry_backoff * (2**attempt)
        except (urllib.error.URLError, TimeoutError, OSError):
            if attempt >= retry_attempts:
                raise
            delay = retry_backoff * (2**attempt)
        print(
            f"Temporary request failure; retry {attempt + 1}/{retry_attempts} "
            f"in {delay:.1f}s",
            file=sys.stderr,
        )
        time.sleep(delay)
    raise RuntimeError("unreachable retry state")


def discover(endpoint: str, timeout: int, retry_attempts: int, retry_backoff: float) -> list[dict[str, str]]:
    url = build_url(endpoint, {
        "service": "WFS", "request": "GetCapabilities", "version": "2.0.0"
    })
    root = ET.fromstring(
        request_bytes(url, "application/xml", timeout, retry_attempts, retry_backoff)
    )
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


def parse_number_matched(document: dict[str, Any]) -> int | None:
    value = document.get("numberMatched")
    if value in (None, "unknown", ""):
        return None
    try:
        parsed = int(value)
    except (TypeError, ValueError):
        return None
    if parsed < 0:
        raise ValueError(f"invalid numberMatched value: {value!r}")
    return parsed


def atomic_write_json(path: Path, document: dict[str, Any]) -> None:
    temp_path: Path | None = None
    try:
        with tempfile.NamedTemporaryFile(
            mode="w", encoding="utf-8", newline="\n",
            dir=path.parent, prefix=path.name + ".", suffix=".tmp", delete=False
        ) as handle:
            temp_path = Path(handle.name)
            json.dump(document, handle, ensure_ascii=False, indent=2)
            handle.write("\n")
            handle.flush()
            os.fsync(handle.fileno())
        os.replace(temp_path, path)
    finally:
        if temp_path and temp_path.exists():
            temp_path.unlink()


def set_meta(db: sqlite3.Connection, key: str, value: Any) -> None:
    db.execute(
        "INSERT INTO metadata(key, value) VALUES(?, ?) "
        "ON CONFLICT(key) DO UPDATE SET value=excluded.value",
        (key, json.dumps(value, ensure_ascii=False)),
    )


def get_meta(db: sqlite3.Connection, key: str, default: Any = None) -> Any:
    row = db.execute("SELECT value FROM metadata WHERE key=?", (key,)).fetchone()
    return json.loads(row[0]) if row else default


def open_checkpoint(path: Path, config: dict[str, Any]) -> sqlite3.Connection:
    db = sqlite3.connect(path, timeout=30)
    db.execute("PRAGMA journal_mode=WAL")
    db.execute("PRAGMA synchronous=FULL")
    db.execute("PRAGMA busy_timeout=30000")
    db.execute(
        "CREATE TABLE IF NOT EXISTS metadata (key TEXT PRIMARY KEY, value TEXT NOT NULL)"
    )
    db.execute(
        "CREATE TABLE IF NOT EXISTS pages ("
        "start_index INTEGER PRIMARY KEY, feature_count INTEGER NOT NULL, "
        "page_sha256 TEXT NOT NULL, payload_json TEXT NOT NULL, fetched_at_utc TEXT NOT NULL)"
    )
    existing = get_meta(db, "config")
    if existing is None:
        set_meta(db, "config", config)
        set_meta(db, "created_at_utc", datetime.now(timezone.utc).isoformat())
        db.commit()
    elif existing != config:
        db.close()
        raise ValueError(
            "checkpoint belongs to a different endpoint/layer/output/page-size. "
            "Do not reuse it; preserve it and choose a new output filename."
        )
    return db


def current_progress(db: sqlite3.Connection) -> tuple[int, str | None]:
    row = db.execute(
        "SELECT COALESCE(SUM(feature_count), 0), "
        "MAX(start_index + feature_count) FROM pages"
    ).fetchone()
    count = int(row[0])
    end = int(row[1]) if row[1] is not None else 0
    if count != end:
        raise ValueError("checkpoint pages are not contiguous; refusing unsafe resume")
    return count, get_meta(db, "number_matched")


def check_disk_space(directory: Path, min_free_gb: float) -> None:
    free_gb = shutil.disk_usage(directory).free / (1024**3)
    if free_gb < min_free_gb:
        raise OSError(
            f"only {free_gb:.2f} GiB free; minimum configured reserve is "
            f"{min_free_gb:.2f} GiB. Checkpoint preserved."
        )


def fetch_pages(
    db: sqlite3.Connection,
    endpoint: str,
    type_name: str,
    page_size: int,
    timeout: int,
    delay: float,
    retry_attempts: int,
    retry_backoff: float,
    min_free_gb: float,
    max_features: int | None,
) -> int:
    total, matched = current_progress(db)
    seen_hashes = {
        row[0] for row in db.execute("SELECT page_sha256 FROM pages")
    }
    start = total
    if matched is not None and total >= int(matched):
        print(f"Checkpoint already contains all {total:,} reported features.")
        return total

    while True:
        check_disk_space(RAW_DIR, min_free_gb)
        params = {
            "service": "WFS",
            "version": "2.0.0",
            "request": "GetFeature",
            "typeNames": type_name,
            "outputFormat": "application/json",
            "srsName": OUTPUT_CRS,
            "count": str(page_size),
            "startIndex": str(start),
        }
        url = build_url(endpoint, params)
        try:
            payload = request_bytes(
                url, "application/geo+json, application/json",
                timeout, retry_attempts, retry_backoff
            )
            document = json.loads(payload)
        except (urllib.error.URLError, TimeoutError, OSError, json.JSONDecodeError) as exc:
            raise RuntimeError(
                f"WFS page at startIndex={start} failed; checkpoint preserved: {exc}"
            ) from exc

        if not isinstance(document, dict) or not isinstance(document.get("features"), list):
            raise RuntimeError(
                f"WFS returned no GeoJSON FeatureCollection at startIndex={start}; "
                "checkpoint preserved"
            )
        page = document["features"]
        if any(not isinstance(feature, dict) or feature.get("type") != "Feature" for feature in page):
            raise RuntimeError(f"invalid GeoJSON feature in page at startIndex={start}")
        if len(page) > page_size:
            raise RuntimeError(
                f"server returned {len(page)} features for count={page_size}; "
                "refusing ambiguous pagination"
            )
        raw_returned = document.get("numberReturned")
        if raw_returned is not None:
            try:
                if int(raw_returned) != len(page):
                    raise RuntimeError(
                        f"numberReturned={raw_returned} but received {len(page)} features"
                    )
            except (TypeError, ValueError):
                raise RuntimeError(f"invalid numberReturned value: {raw_returned!r}")

        reported = parse_number_matched(document)
        if reported is not None:
            if matched is not None and reported != int(matched):
                raise RuntimeError(
                    f"numberMatched changed during download ({matched} -> {reported}); "
                    "checkpoint preserved for investigation"
                )
            matched = reported
            set_meta(db, "number_matched", matched)

        if not page:
            if matched is not None and total < int(matched):
                raise RuntimeError(
                    f"server returned an empty page at {start:,}, but reports "
                    f"{matched:,} total and only {total:,} are saved; checkpoint preserved"
                )
            break

        page_bytes = json.dumps(
            page, ensure_ascii=False, separators=(",", ":")
        ).encode("utf-8")
        page_hash = hashlib.sha256(page_bytes).hexdigest()
        if page_hash in seen_hashes:
            raise RuntimeError(
                f"server repeated a previously downloaded page at startIndex={start}; "
                "stopping to prevent an infinite loop. Checkpoint preserved."
            )
        if matched is not None and total + len(page) > int(matched):
            raise RuntimeError(
                f"received more features than numberMatched ({total + len(page)} > {matched})"
            )
        if max_features is not None and total + len(page) > max_features:
            raise RuntimeError(
                f"--max-features={max_features} reached before completion; "
                "checkpoint preserved. Increase the limit to continue."
            )

        db.execute(
            "INSERT INTO pages(start_index, feature_count, page_sha256, payload_json, fetched_at_utc) "
            "VALUES(?, ?, ?, ?, ?)",
            (
                start, len(page), page_hash, page_bytes.decode("utf-8"),
                datetime.now(timezone.utc).isoformat(),
            ),
        )
        db.commit()
        seen_hashes.add(page_hash)
        total += len(page)
        start += len(page)
        print(
            f"Checkpoint saved: page={len(page):,}; total={total:,}"
            + (f"/{int(matched):,}" if matched is not None else "")
        )

        if matched is not None and total == int(matched):
            break

        # When numberMatched is absent/unknown, keep paging until an empty
        # response. A server may cap responses below the requested page size;
        # treating a short page as EOF could silently truncate the dataset.
        if delay:
            time.sleep(delay)

    if total == 0:
        raise RuntimeError("selected feature type returned zero features")
    if matched is not None and total != int(matched):
        raise RuntimeError(
            f"incomplete download: saved {total:,}, service reports {matched:,}; "
            "checkpoint preserved"
        )
    return total


def export_geojson(db: sqlite3.Connection, output: Path, type_name: str) -> str:
    """Stream one checkpoint page at a time; never load the whole layer in RAM."""
    temp_path: Path | None = None
    digest = hashlib.sha256()
    try:
        with tempfile.NamedTemporaryFile(
            mode="wb", dir=output.parent, prefix=output.name + ".",
            suffix=".tmp", delete=False
        ) as handle:
            temp_path = Path(handle.name)

            def write(chunk: bytes) -> None:
                handle.write(chunk)
                digest.update(chunk)

            write(b'{"type":"FeatureCollection","name":')
            write(json.dumps(type_name, ensure_ascii=False).encode("utf-8"))
            write(
                b',"crs":{"type":"name","properties":{"name":'
                + json.dumps("urn:ogc:def:crs:OGC:1.3:CRS84").encode("ascii")
                + b'}},"features":['
            )
            first = True
            cursor = db.execute(
                "SELECT payload_json FROM pages ORDER BY start_index"
            )
            for (payload_json,) in cursor:
                page = json.loads(payload_json)
                for feature in page:
                    if not first:
                        write(b",")
                    write(
                        json.dumps(
                            feature, ensure_ascii=False, separators=(",", ":")
                        ).encode("utf-8")
                    )
                    first = False
            write(b"]}\n")
            handle.flush()
            os.fsync(handle.fileno())
        os.replace(temp_path, output)
        return digest.hexdigest()
    finally:
        if temp_path and temp_path.exists():
            temp_path.unlink()


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--endpoint", default=DEFAULT_ENDPOINT)
    parser.add_argument("--list", action="store_true", help="List feature types; do not download.")
    parser.add_argument("--type-name", help="Exact feature type name copied from --list.")
    parser.add_argument("--output", help="Output basename inside data/cartography/raw/.")
    parser.add_argument("--page-size", type=int, default=500)
    parser.add_argument("--timeout", type=int, default=60)
    parser.add_argument("--delay", type=float, default=0.5)
    parser.add_argument("--retry-attempts", type=int, default=4)
    parser.add_argument("--retry-backoff", type=float, default=1.5)
    parser.add_argument("--min-free-gb", type=float, default=2.0)
    parser.add_argument("--max-features", type=int, help="Optional safety cap; download remains resumable.")
    parser.add_argument(
        "--allow-noncommercial-personal-use", action="store_true",
        help="Acknowledge SNIT's published restriction against commercial use of direct or derived data.",
    )
    args = parser.parse_args()

    if not 1 <= args.page_size <= 1000:
        parser.error("--page-size must be between 1 and 1000")
    if args.timeout < 1 or args.delay < 0 or args.retry_attempts < 0 or args.retry_backoff < 0:
        parser.error("timeout must be positive; delay/retry settings cannot be negative")
    if args.min_free_gb < 0 or (args.max_features is not None and args.max_features < 1):
        parser.error("min-free-gb cannot be negative and max-features must be positive")

    try:
        layers = discover(args.endpoint, args.timeout, args.retry_attempts, args.retry_backoff)
    except (urllib.error.URLError, TimeoutError, OSError, ET.ParseError, RuntimeError) as exc:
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
    if Path(filename).name != filename or Path(filename).suffix.lower() not in {".geojson", ".json"}:
        parser.error("--output must be a .geojson/.json basename, not a path")
    output = (RAW_DIR / filename).resolve()
    if output.parent != RAW_DIR.resolve():
        parser.error("--output must remain directly inside data/cartography/raw/")
    manifest_path = output.with_suffix(output.suffix + ".manifest.json")
    checkpoint_path = output.with_suffix(output.suffix + ".checkpoint.sqlite3")
    if manifest_path.exists():
        parser.error(f"refusing to overwrite completed dataset: {output}")
    if output.exists() and not checkpoint_path.exists():
        parser.error(f"refusing to overwrite existing file without a checkpoint: {output}")

    config = {
        "endpoint": args.endpoint,
        "feature_type": args.type_name,
        "output": filename,
        "page_size": args.page_size,
        "output_crs": OUTPUT_CRS,
    }
    db: sqlite3.Connection | None = None
    try:
        db = open_checkpoint(checkpoint_path, config)
        count = fetch_pages(
            db, args.endpoint, args.type_name, args.page_size, args.timeout,
            args.delay, args.retry_attempts, args.retry_backoff,
            args.min_free_gb, args.max_features,
        )
        check_disk_space(RAW_DIR, args.min_free_gb)
        digest = export_geojson(db, output, args.type_name)
        matched = get_meta(db, "number_matched")
        manifest = {
            "source": "SNIT / IGN",
            "service": args.endpoint,
            "feature_type": args.type_name,
            "title": selected.get("Title"),
            "published_crs": selected.get("DefaultCRS", selected.get("DefaultSRS")),
            "requested_output_crs": OUTPUT_CRS,
            "downloaded_at_utc": datetime.now(timezone.utc).isoformat(),
            "feature_count": count,
            "number_matched_reported": matched,
            "sha256": digest,
            "checkpointing": "SQLite page transactions; resumable after interruption",
            "usage_scope": "private personal non-commercial evaluation only",
            "commercial_use": "prohibited by SNIT general terms; do not use commercially without written authorization",
            "redistribution": "not approved; do not publish, bundle, or redistribute",
            "attribution": "Source: Instituto Geográfico Nacional (IGN) / Sistema Nacional de Información Territorial (SNIT), Costa Rica",
        }
        atomic_write_json(manifest_path, manifest)
        db.close()
        db = None
        for suffix in ("", "-wal", "-shm"):
            candidate = Path(str(checkpoint_path) + suffix)
            if candidate.exists():
                candidate.unlink()
        print(f"Saved {count:,} features to {output}")
        print(f"SHA-256: {digest}")
        print(f"Manifest: {manifest_path}")
        print("Completed checkpoint removed; GeoJSON and manifest are final.")
        print("Local evaluation only. Do not redistribute or use commercially.")
        return 0
    except (OSError, sqlite3.Error, ValueError, RuntimeError, json.JSONDecodeError) as exc:
        print(f"Download not completed: {exc}", file=sys.stderr)
        print(f"Resume data, if present, is kept at: {checkpoint_path}", file=sys.stderr)
        return 2
    finally:
        if db is not None:
            db.close()


if __name__ == "__main__":
    raise SystemExit(main())
