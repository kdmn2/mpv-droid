#!/usr/bin/env python3
"""Tests for fixture_server.py using only the Python standard library."""

from __future__ import annotations

import json
import tempfile
import threading
import time
import unittest
import urllib.error
import urllib.request
from pathlib import Path

import fixture_server


class FixtureServerTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.temp_dir = tempfile.TemporaryDirectory(prefix="mpv-droid-fixtures-test-")
        cls.media_dir = Path(cls.temp_dir.name) / "media"
        cls.media_dir.mkdir()
        (cls.media_dir / "index.m3u8").write_bytes(
            b"#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXTINF:1,\nsegment_000.ts\n"
        )
        (cls.media_dir / "segment_000.ts").write_bytes(b"0123456789abcdef")
        (cls.media_dir / "clip.mp4").write_bytes(b"fake-mp4-for-http-tests")
        # A file outside the media root proves traversal protection.
        (Path(cls.temp_dir.name) / "secret.txt").write_text("not served", encoding="utf-8")

        cls.server = fixture_server.create_server(
            "127.0.0.1",
            0,
            media_dir=cls.media_dir,
            stall_seconds=0.2,
            quiet=True,
        )
        cls.thread = threading.Thread(target=cls.server.serve_forever, daemon=True)
        cls.thread.start()
        cls.base = f"http://127.0.0.1:{cls.server.server_port}"

    @classmethod
    def tearDownClass(cls) -> None:
        cls.server.shutdown()
        cls.server.server_close()
        cls.thread.join(timeout=5)
        cls.temp_dir.cleanup()

    def request(self, path: str, headers: dict[str, str] | None = None):
        req = urllib.request.Request(self.base + path, headers=headers or {})
        return urllib.request.urlopen(req, timeout=5)

    def assert_http_error(self, path: str, status: int) -> None:
        with self.assertRaises(urllib.error.HTTPError) as raised:
            self.request(path)
        self.assertEqual(raised.exception.code, status)
        raised.exception.close()

    def test_health_and_media_state(self) -> None:
        with self.request("/health") as response:
            self.assertEqual(response.status, 200)
            payload = json.load(response)
        self.assertTrue(payload["ok"])
        self.assertTrue(payload["media_ready"])
        self.assertEqual(payload["files"]["segment_count"], 1)
        paths = {item["path"] for item in payload["playlists"]}
        self.assertIn("/playlists/relative-crlf.m3u", paths)
        self.assertIn("/playlists/stall.m3u", paths)

    def test_relative_playlist_lf(self) -> None:
        with self.request("/playlists/relative.m3u") as response:
            body = response.read()
        self.assertIn(b"#EXTINF:-1,Channel One (HLS)", body)
        self.assertIn(b"../media/index.m3u8", body)
        self.assertIn(b"\n", body)
        self.assertNotIn(b"\r\n", body)

    def test_relative_playlist_crlf(self) -> None:
        with self.request("/playlists/relative-crlf.m3u") as response:
            body = response.read()
        self.assertIn(b"#EXTINF:-1,Channel Two (MP4)", body)
        self.assertIn(b"\r\n", body)
        self.assertIn(b"../media/clip.mp4\r\n", body)

    def test_empty_and_malformed_playlists(self) -> None:
        with self.request("/playlists/empty.m3u") as response:
            self.assertEqual(response.read(), b"#EXTM3U\n")
        with self.request("/playlists/malformed.m3u") as response:
            body = response.read()
        self.assertFalse(body.startswith(b"#EXTM3U"))
        with self.request("/playlists/empty.m3u8") as response:
            hls = response.read()
        self.assertIn(b"#EXT-X-ENDLIST", hls)

    def test_offline_and_error_playlists_point_only_at_local_endpoints(self) -> None:
        with self.request("/playlists/offline.m3u") as response:
            body = response.read()
        self.assertIn(b"http://127.0.0.1:9/never-there.ts", body)
        with self.request("/playlists/not-found.m3u") as response:
            self.assertIn(b"../missing/stream.ts", response.read())
        self.assert_http_error("/missing/stream.ts", 404)

    def test_media_and_range_requests(self) -> None:
        with self.request("/media/segment_000.ts") as response:
            self.assertEqual(response.status, 200)
            self.assertEqual(response.read(), b"0123456789abcdef")
            self.assertEqual(response.headers["Accept-Ranges"], "bytes")

        with self.request(
            "/media/clip.mp4", headers={"Range": "bytes=0-3"}
        ) as response:
            self.assertEqual(response.status, 206)
            self.assertEqual(response.read(), b"fake")
            self.assertEqual(
                response.headers["Content-Range"],
                "bytes 0-3/23",
            )

        self.assert_http_error("/media/missing.ts", 404)

    def test_missing_media_is_404_when_unavailable(self) -> None:
        self.assert_http_error("/media/absent.ts", 404)

    def test_traversal_is_rejected(self) -> None:
        for path in (
            "/media/../secret.txt",
            "/media/%2e%2e/secret.txt",
            "/media/..%2Fsecret.txt",
        ):
            with self.subTest(path=path):
                self.assert_http_error(path, 403)

    def test_stall_endpoint_delays_response(self) -> None:
        started = time.monotonic()
        with self.request("/stall?seconds=0.2") as response:
            self.assertEqual(response.status, 200)
            self.assertEqual(response.read(), b"stall complete\n")
        elapsed = time.monotonic() - started
        self.assertGreaterEqual(elapsed, 0.18)

    def test_head_has_no_body(self) -> None:
        req = urllib.request.Request(self.base + "/playlists/relative.m3u", method="HEAD")
        with urllib.request.urlopen(req, timeout=5) as response:
            self.assertEqual(response.status, 200)
            self.assertEqual(response.read(), b"")
            self.assertGreater(int(response.headers["Content-Length"]), 0)

    def test_index_lists_fixtures(self) -> None:
        with self.request("/") as response:
            body = response.read().decode("utf-8")
        self.assertIn("playlists/relative.m3u", body)
        self.assertIn("/health", body)


if __name__ == "__main__":
    unittest.main(verbosity=2)