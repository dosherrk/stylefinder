from __future__ import annotations

import sys
import unittest
from pathlib import Path
from unittest.mock import patch

CATALOG_DIR = Path(__file__).resolve().parent
if str(CATALOG_DIR) not in sys.path:
    sys.path.insert(0, str(CATALOG_DIR))

import build_from_archives as builder  # noqa: E402
import import_y2k as y2k  # noqa: E402


class Y2KImportRegressionTests(unittest.TestCase):
    def make_entry(self, path: str, digest: str) -> builder.SourceEntry:
        return builder.SourceEntry(
            archive="Y2K.zip",
            style="y2k",
            style_code="y2",
            path=path,
            folder=Path(path).parent.name,
            raw=b"fixture",
            digest=digest,
        )

    def test_visually_reviewed_jeans_pair_is_recorded_as_distinct_products(self):
        self.assertEqual(len(y2k.REVIEWED_DISTINCT_CANDIDATE_PAIRS), 1)
        review = y2k.REVIEWED_DISTINCT_CANDIDATE_PAIRS[0]
        self.assertEqual(review["phash_distance"], 12)
        self.assertEqual(review["paths"], frozenset({
            "Джинсы/15 Black wing graphic baggy jeans.jpg",
            "Джинсы/39 Black wing print baggy jeans back view.jpg",
        }))
        self.assertEqual(y2k.MANUAL_NEAR_DUPLICATE_GROUPS, ())

    def test_grouping_keeps_every_y2k_source_image_in_a_separate_card(self):
        paths = [
            "Джинсы/15 Black wing graphic baggy jeans.jpg",
            "Джинсы/39 Black wing print baggy jeans back view.jpg",
            "Верх/top.jpg",
            "Обувь/shoe.jpg",
        ]
        entries = [self.make_entry(path, f"hash-{index}") for index, path in enumerate(paths)]
        with patch.object(y2k, "SOURCE_FILE_COUNT", len(entries)):
            groups, merged_extras = y2k.group_y2k_entries(entries)
        self.assertEqual(merged_extras, 0)
        self.assertEqual(len(groups), len(entries))
        self.assertTrue(all(len(group) == 1 for group in groups))
        self.assertEqual({entry.path for group in groups for entry in group}, set(paths))

    def test_y2k_style_membership_comes_only_from_the_source_archive(self):
        item = {
            "pid": "fixture",
            "source_files": [{"archive": "Y2K.zip", "path": "Верх/top.jpg", "style": "y2k"}],
            "styles": ["y2k"],
            "style_labels": ["Y2K"],
            "tags": "y2",
            "source_archives": ["Y2K.zip"],
            "row": ["T", "Top", "", 5000, "y2", "u", "all", "top", "fixture", "", ""],
        }
        builder.validate_source_membership([item])
        styles, labels, tags, archives = builder.source_membership(item)
        self.assertEqual((styles, labels, tags, archives), (["y2k"], ["Y2K"], "y2", ["Y2K.zip"]))

    def test_unrelated_source_cannot_claim_y2k_membership(self):
        item = {
            "pid": "fixture",
            "source_files": [{"archive": "archive.zip", "path": "All/top.jpg", "style": "y2k"}],
        }
        with self.assertRaisesRegex(ValueError, "archive/style mismatch"):
            builder.source_membership(item)

    def test_category_mapping_recognizes_the_y2k_outerwear_folder(self):
        self.assertEqual(builder.classify_category("Верхняя одежда", "Black puffer"), ("O", "folder"))

    def test_uncertain_variant_uses_neutral_display_text_and_estimated_price(self):
        item = {
            "brand": "Balenciaga",
            "brand_basis": "matched previous catalog",
            "brand_confidence": "medium; source filename carries an uncertainty marker",
            "source_title": "Balenciaga Arena Mid black",
            "category": "S",
            "specific_type": "Кроссовки",
            "price_rub": 89000,
            "price_basis": "previous-catalog brand/category median (heuristic)",
            "price_confidence": "low",
            "tags": "y2",
            "gender": "u",
            "season": "all",
            "query": "Balenciaga Arena Mid black",
            "pid": "fixture",
            "color": "black",
            "color_accent": "",
            "source_markers": ["возможный вариант"],
        }
        with patch.object(builder, "estimate_price", return_value=(10000, "category median heuristic", "low")):
            y2k.correct_uncertain_attribution(
                item,
                self.make_entry("Обувь/06 Balenciaga Arena Mid black — возможный вариант.jpg", "digest"),
                ({}, {}, {}),
            )
        self.assertEqual(item["brand"], "")
        self.assertEqual(item["brand_confidence"], "unknown")
        self.assertEqual(item["name"], "Кроссовки — Black lace-up high-top shoes")
        self.assertEqual(item["query"], "black lace-up high-top shoes")
        self.assertTrue(item["price_basis"].endswith("heuristic"))
        self.assertEqual(item["source_markers"], ["возможный вариант"])
        self.assertEqual(item["row"][4], "y2")

    def test_distinct_jeans_candidate_pair_does_not_count_as_a_merged_duplicate(self):
        source_names = [
            "Джинсы/15 Black wing graphic baggy jeans.jpg",
            "Джинсы/39 Black wing print baggy jeans back view.jpg",
        ]
        items = [
            {"source_files": [{"archive": "Y2K.zip", "path": path}]}
            for path in source_names
        ]
        self.assertEqual(y2k.duplicate_metrics(items), (0, 0))

    def test_report_discloses_reviewed_and_unreviewed_phash_pairs(self):
        report = y2k.make_report({"items": []}, [], "fixture-sha", 1, {})
        self.assertIn("189 кандидатных пар", report)
        self.assertIn("вручную просмотрены 6", report)
        self.assertIn("183 кандидатные пары не проверялись попарно", report)
        self.assertIn("пять ближайших", report)
        self.assertIn("подтверждённых ручных near-duplicate объединений нет", report)
        self.assertNotIn("визуально проверены все", report.casefold())

    def test_unique_name_collision_keeps_both_cards_and_updates_compact_row(self):
        name = "Кроссовки — Black white chunky skate sneakers"
        item = {
            "category": "S", "name": name, "brand": "", "price_rub": 17500,
            "tags": "y2", "gender": "u", "season": "all", "query": "black white chunky skate sneakers",
            "pid": "c200e11335e7", "color": "black", "color_accent": "white",
        }
        y2k.make_unique_names([item], {name})
        self.assertEqual(item["name"], name + " · Y2K · c200")
        self.assertEqual(item["row"][1], item["name"])
        self.assertEqual(item["row"][8], item["pid"])


if __name__ == "__main__":
    unittest.main()
