"""Offline tests for the resumable SNIT WFS downloader.

Run from the repository root:
    python -m unittest discover -s scripts/cartography -p "test_*.py" -v
"""
from __future__ import annotations

import json
import sqlite3
import tempfile
import unittest
import urllib.error
from pathlib import Path
from unittest.mock import patch
from urllib.parse import parse_qs, urlparse

import download_snit_layer as downloader


def feature(feature_id: str) -> dict:
    return {
        "type": "Feature",
        "id": feature_id,
        "geometry": {"type": "Point", "coordinates": [0, 0]},
        "properties": {"id": feature_id},
    }


def page(features: list[dict], matched: int | str = "unknown") -> bytes:
    return json.dumps({
        "type": "FeatureCollection",
        "numberMatched": matched,
        "numberReturned": len(features),
        "features": features,
    }).encode("utf-8")


class ResumableDownloaderTests(unittest.TestCase):
    def setUp(self) -> None:
        self.temp = tempfile.TemporaryDirectory()
        self.raw_dir = Path(self.temp.name)
        self.raw_dir.mkdir(exist_ok=True)
        self.raw_patch = patch.object(downloader, "RAW_DIR", self.raw_dir)
        self.raw_patch.start()
        self.addCleanup(self.raw_patch.stop)
        self.config = {
            "endpoint": "https://example.test/wfs?",
            "feature_type": "test:roads",
            "output": "roads.geojson",
            "page_size": 2,
            "output_crs": "EPSG:4326",
        }
        self.checkpoint = self.raw_dir / "roads.geojson.checkpoint.sqlite3"

    def tearDown(self) -> None:
        self.temp.cleanup()

    def open_db(self) -> sqlite3.Connection:
        return downloader.open_checkpoint(self.checkpoint, self.config)

    def fetch(self, db: sqlite3.Connection, side_effect) -> int:
        with patch.object(downloader, "request_bytes", side_effect=side_effect):
            return downloader.fetch_pages(
                db=db,
                endpoint=self.config["endpoint"],
                type_name=self.config["feature_type"],
                page_size=2,
                timeout=5,
                delay=0,
                retry_attempts=0,
                retry_backoff=0,
                min_free_gb=0,
                max_features=None,
            )

    def test_url_builder_handles_endpoint_query_separator(self) -> None:
        self.assertEqual(
            downloader.build_url("https://example.test/wfs?", {"a": "b c"}),
            "https://example.test/wfs?a=b+c",
        )
        self.assertEqual(
            downloader.build_url("https://example.test/wfs?x=1", {"a": "b"}),
            "https://example.test/wfs?x=1&a=b",
        )

    def test_number_matched_parsing(self) -> None:
        self.assertEqual(downloader.parse_number_matched({"numberMatched": "123"}), 123)
        self.assertIsNone(downloader.parse_number_matched({"numberMatched": "unknown"}))
        with self.assertRaises(ValueError):
            downloader.parse_number_matched({"numberMatched": "-1"})

    def test_checkpoint_saves_each_page_and_completes(self) -> None:
        db = self.open_db()
        responses = iter([
            page([feature("1"), feature("2")], 3),
            page([feature("3")], 3),
        ])
        count = self.fetch(db, lambda *args: next(responses))
        self.assertEqual(count, 3)
        self.assertEqual(downloader.current_progress(db)[0], 3)
        self.assertEqual(
            db.execute("SELECT COUNT(*) FROM pages").fetchone()[0], 2
        )
        db.close()

    def test_interrupted_download_resumes_from_last_committed_offset(self) -> None:
        db = self.open_db()
        first_page = page([feature("1"), feature("2")], 3)

        def interrupted(url, *args):
            start = int(parse_qs(urlparse(url).query)["startIndex"][0])
            if start == 0:
                return first_page
            raise urllib.error.URLError("simulated network interruption")

        with self.assertRaises(RuntimeError):
            self.fetch(db, interrupted)
        self.assertEqual(downloader.current_progress(db)[0], 2)
        db.close()

        db = self.open_db()
        requested_offsets: list[int] = []

        def resumed(url, *args):
            start = int(parse_qs(urlparse(url).query)["startIndex"][0])
            requested_offsets.append(start)
            return page([feature("3")], 3)

        count = self.fetch(db, resumed)
        self.assertEqual(count, 3)
        self.assertEqual(requested_offsets, [2])
        db.close()

    def test_unknown_total_continues_after_short_page_until_empty_page(self) -> None:
        db = self.open_db()
        responses = iter([
            page([feature("1")], "unknown"),
            page([feature("2")], "unknown"),
            page([], "unknown"),
        ])
        count = self.fetch(db, lambda *args: next(responses))
        self.assertEqual(count, 2)
        self.assertEqual(downloader.current_progress(db)[0], 2)
        db.close()

    def test_repeated_page_is_detected_and_checkpoint_is_kept(self) -> None:
        db = self.open_db()
        repeated = page([feature("1"), feature("2")], "unknown")
        with self.assertRaisesRegex(RuntimeError, "repeated a previously downloaded page"):
            self.fetch(db, lambda *args: repeated)
        self.assertEqual(downloader.current_progress(db)[0], 2)
        db.close()

    def test_checkpoint_rejects_different_configuration(self) -> None:
        db = self.open_db()
        db.close()
        changed = dict(self.config, page_size=500)
        with self.assertRaisesRegex(ValueError, "different endpoint/layer/output/page-size"):
            downloader.open_checkpoint(self.checkpoint, changed)

    def test_geojson_export_streams_checkpoint_pages_and_hashes_file(self) -> None:
        db = self.open_db()
        first = [feature("1"), feature("2")]
        second = [feature("3")]
        db.execute(
            "INSERT INTO pages VALUES(?, ?, ?, ?, ?)",
            (0, 2, "hash-1", json.dumps(first), "2026-01-01T00:00:00+00:00"),
        )
        db.execute(
            "INSERT INTO pages VALUES(?, ?, ?, ?, ?)",
            (2, 1, "hash-2", json.dumps(second), "2026-01-01T00:00:00+00:00"),
        )
        db.commit()
        output = self.raw_dir / "roads.geojson"
        digest = downloader.export_geojson(db, output, "test:roads")
        parsed = json.loads(output.read_text(encoding="utf-8"))
        self.assertEqual(len(parsed["features"]), 3)
        self.assertEqual(len(digest), 64)
        db.close()


if __name__ == "__main__":
    unittest.main()
