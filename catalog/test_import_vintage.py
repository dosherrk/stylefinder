from __future__ import annotations

import hashlib
import sys
import tempfile
import unittest
from pathlib import Path

CATALOG_DIR = Path(__file__).resolve().parent
if str(CATALOG_DIR) not in sys.path:
    sys.path.insert(0, str(CATALOG_DIR))

from import_vintage import validate_webp_hashes  # noqa: E402


class WebPAssetIntegrityTests(unittest.TestCase):
    def test_matching_content_hashes_pass_across_all_active_asset_roots(self):
        payload = b"deterministic webp fixture"
        digest = hashlib.sha256(payload).hexdigest()
        with tempfile.TemporaryDirectory() as temp_dir:
            roots = [Path(temp_dir) / name for name in ("web", "site", "android")]
            for root in roots:
                root.mkdir()
                (root / "item-001.webp").write_bytes(payload)

            validate_webp_hashes(roots, {"item-001": digest}, {"item-001"})

    def test_same_id_replacement_is_rejected_even_when_file_size_is_unchanged(self):
        original = b"image-content-A"
        replacement = b"image-content-B"
        self.assertEqual(len(original), len(replacement))
        digest = hashlib.sha256(original).hexdigest()
        with tempfile.TemporaryDirectory() as temp_dir:
            roots = [Path(temp_dir) / name for name in ("web", "site", "android")]
            for root in roots:
                root.mkdir()
                (root / "item-001.webp").write_bytes(original)
            (roots[1] / "item-001.webp").write_bytes(replacement)

            with self.assertRaisesRegex(ValueError, "content hash mismatch"):
                validate_webp_hashes(roots, {"item-001": digest}, {"item-001"})

    def test_id_set_must_match_hash_inventory(self):
        with tempfile.TemporaryDirectory() as temp_dir:
            root = Path(temp_dir)
            (root / "item-001.webp").write_bytes(b"one")
            (root / "unexpected.webp").write_bytes(b"two")
            digest = hashlib.sha256(b"one").hexdigest()

            with self.assertRaisesRegex(ValueError, "IDs"):
                validate_webp_hashes([root], {"item-001": digest}, {"item-001"})


if __name__ == "__main__":
    unittest.main()
