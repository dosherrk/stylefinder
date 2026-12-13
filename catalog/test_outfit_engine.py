"""Regression coverage for unified accessory and budget behavior."""
import json
import sys
import unittest
from pathlib import Path
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parent))

import build_from_archives as catalog_builder
import catalog_data
import outfit_engine

PROJECT_ROOT = Path(__file__).resolve().parent.parent
STYLE_CONTRACT = json.loads((PROJECT_ROOT / "catalog/style_contract.json").read_text(encoding="utf-8"))
STYLE_IDS = tuple(STYLE_CONTRACT["allowed_ids"])
DISPLAY_NAMES = STYLE_CONTRACT["display_names"]


class OutfitEngineRegressionTests(unittest.TestCase):
    def test_contract_is_the_single_style_source_for_catalog_and_engine(self):
        self.assertEqual(tuple(outfit_engine.STYLE_MAP), STYLE_IDS)
        self.assertEqual(tuple(outfit_engine.STYLE_NAMES), STYLE_IDS)
        self.assertEqual(tuple(catalog_data.STYLE_IDS), STYLE_IDS)
        self.assertEqual(tuple(catalog_builder.STYLE_IDS), STYLE_IDS)
        self.assertEqual(set(catalog_builder.FIT_RULES), set(STYLE_IDS))
        self.assertEqual(set(catalog_builder.STYLE_CODE_MAP), set(STYLE_IDS))
        self.assertEqual(catalog_data.STYLE_CODE,
                         {tag: style_id for style_id, tag in STYLE_CONTRACT["tag_codes"].items()})
        self.assertEqual(outfit_engine.STYLE_NAMES, DISPLAY_NAMES)
        for item in catalog_data._DATA["items"]:
            self.assertTrue(set(item["styles"]).issubset(STYLE_IDS))
            self.assertTrue(set(item["fit_styles_estimate"]).issubset(STYLE_IDS))
        native_styles = json.loads((PROJECT_ROOT / "app-native/assets/styles.json").read_text(encoding="utf-8"))
        self.assertEqual([style["id"] for style in native_styles], list(STYLE_IDS))
        self.assertEqual({style["id"]: style["name"] for style in native_styles}, DISPLAY_NAMES)

    def test_retired_style_ids_are_rejected_not_silently_casualized(self):
        with self.assertRaisesRegex(ValueError, "Unsupported style ID"):
            outfit_engine.build_outfit("goth", "any", "all")
        with self.assertRaisesRegex(ValueError, "Unsupported style ID"):
            outfit_engine.replace_item("coquette", "f", "summer", None, [], "Верх", "item")

    def test_budget_matrix_respects_limit_when_minimum_fits(self):
        budgets = (15_000, 50_000, 60_000)
        for style in outfit_engine.STYLE_MAP:
            for gender in ("m", "f"):
                for season in ("summer", "winter"):
                    for budget in budgets:
                        with self.subTest(style=style, gender=gender, season=season, budget=budget):
                            result = outfit_engine.build_outfit(style, gender, season, budget)
                            accessory_count = sum(
                                item["category"] == "Аксессуары" for item in result["items"]
                            )
                            self.assertGreaterEqual(accessory_count, 1)
                            self.assertLessEqual(accessory_count, 3)
                            if not result["budget_too_low"]:
                                self.assertLessEqual(result["total"], budget)

    def test_low_budget_is_flagged_as_too_low_and_keeps_one_accessory(self):
        result = outfit_engine.build_outfit("oldmoney", "f", "summer", 15_000)
        self.assertTrue(result["budget_too_low"])
        self.assertGreater(result["min_cost"], 15_000)
        accessory_count = sum(item["category"] == "Аксессуары" for item in result["items"])
        self.assertGreaterEqual(accessory_count, 1)
        self.assertLessEqual(accessory_count, 3)

    def test_all_season_cold_garment_adds_headwear_but_warm_garment_does_not(self):
        def probe_catalog(top_season):
            return [
                ("Верх", "Probe top", "Top brand", 1000, ("casual",), "u", top_season, "Probe top"),
                ("Низ", "Probe bottom", "Bottom brand", 1000, ("casual",), "u", "all", "Probe bottom"),
                ("Обувь", "Probe shoes", "Shoe brand", 1000, ("casual",), "u", "all", "Probe shoes"),
                ("Аксессуары", "Probe bag", "Bag brand", 100, ("casual",), "u", "all", "Probe bag"),
                ("Головной убор", "Probe hat", "Hat brand", 100, ("casual",), "u", "all", "Probe hat"),
            ]

        for cold_season in ("winter", "demi"):
            with self.subTest(cold_season=cold_season), patch.object(
                catalog_data, "_ALL", probe_catalog(cold_season)
            ):
                result = outfit_engine.build_outfit("casual", "any", "all")
                self.assertTrue(any(item["category"] == "Верх" and item["season"] == cold_season
                                    for item in result["items"]))
                self.assertTrue(any(item["category"] == "Головной убор" for item in result["items"]))

        with patch.object(catalog_data, "_ALL", probe_catalog("all")):
            result = outfit_engine.build_outfit("casual", "any", "all")
            self.assertFalse(any(item["category"] == "Головной убор" for item in result["items"]))

    def test_accessory_replacement_never_ignores_remaining_budget(self):
        current_items = [
            {"name": "current accessory", "brand": "", "price": 1, "category": "Аксессуары"},
            {"name": "other item", "brand": "", "price": 10_000, "category": "Верх"},
        ]
        replacement = outfit_engine.replace_item(
            "casual", "any", "all", 10_000,
            current_items, "Аксессуары", "current accessory",
        )
        self.assertIsNone(replacement)

    def test_accessory_subtypes_and_manual_category_reviews_are_preserved(self):
        manifest = json.loads((PROJECT_ROOT / "catalog/catalog_items.json").read_text(encoding="utf-8"))
        by_pid = {item["pid"]: item for item in manifest["items"]}
        expected_counts = {
            "T": 137, "B": 127, "S": 129, "O": 112, "H": 91,
            "G": 30, "J": 18, "R": 10, "F": 5, "X": 16,
            "Y": 4, "K": 1, "P": 1,
        }
        actual_counts = {}
        for item in manifest["items"]:
            code = item["row"][0]
            actual_counts[code] = actual_counts.get(code, 0) + 1
        self.assertEqual(actual_counts, expected_counts)
        for pid, expected_category in catalog_builder.MANUAL_CATEGORY_OVERRIDES.items():
            self.assertEqual(by_pid[pid]["category"], expected_category, pid)

    def test_streetwear_archive_is_additive_and_each_new_item_is_tagged(self):
        manifest = json.loads((PROJECT_ROOT / "catalog/catalog_items.json").read_text(encoding="utf-8"))
        source_counts = {source["name"]: source["file_count"] for source in manifest["source"]}
        self.assertEqual(source_counts, {
            "archive.zip": 268, "indie sleaze.zip": 214, "streetwear.zip": 244,
        })
        streetwear_items = [item for item in manifest["items"] if "streetwear" in item["styles"]]
        self.assertEqual(len(streetwear_items), 244)
        self.assertTrue(all(item["styles"] == ["streetwear"] for item in streetwear_items))
        self.assertTrue(all("Streetwear" in item["style_labels"] and "st" in item["row"][4]
                            for item in streetwear_items))
        streetwear_names = {item["name"] for item in streetwear_items}
        outfit = outfit_engine.build_outfit("streetwear", "any", "all", 60_000)
        self.assertTrue(any(item["name"] in streetwear_names for item in outfit["items"]),
                        "Streetwear outfit builder should be able to use the newly imported items")
        self.assertEqual(manifest["source_file_count"], 726)
        self.assertEqual(manifest["unique_item_count"], 681)
        self.assertEqual(manifest["duplicate_image_count"], 45)
        self.assertEqual(manifest["incremental_import"]["existing_items_preserved"], 437)
        self.assertEqual(manifest["incremental_import"]["streetwear_items_added"], 244)

    def test_socks_are_removed_from_catalog_and_generator_classification(self):
        self.assertNotIn("C", catalog_data.CAT_NAMES)
        self.assertFalse(any(item[0] == "Носки" for item in catalog_data._ALL))
        self.assertFalse(any(item["category"] == "C" for item in catalog_data._DATA["items"]))
        project_root = PROJECT_ROOT
        native_catalog = json.loads((project_root / "app-native/assets/catalog.json").read_text(encoding="utf-8"))
        self.assertFalse(any(item[0] == "C" for item in native_catalog))
        native_styles = (project_root / "app-native/assets/styles.json").read_text(encoding="utf-8").casefold()
        self.assertNotRegex(native_styles, r"носки|колгот|чулк|гетр|гольф|\bsocks?\b|\btights?\b|leg warmers?")
        for title in ("Ribbed Socks", "Sheer Tights", "Vintage Hosiery", "Nylon Pantyhose", "Knee-Highs"):
            with self.subTest(title=title):
                self.assertIsNone(catalog_builder.classify_category("Аксессуары", title)[0])
        self.assertIsNone(catalog_builder.classify_category("Гетры", "Ballet Warmers")[0])
        self.assertIsNone(catalog_builder.classify_category("Knee-highs", "Knee-High Socks")[0])
        self.assertEqual(
            catalog_builder.classify_category("Аксессуары", "Leather Shoulder Bag")[0], "G"
        )
        self.assertEqual(catalog_builder.classify_category("Аксессуары", "Chain Bracelet")[0], "J")
        self.assertEqual(catalog_builder.classify_category("Аксессуары", "Leather Belt")[0], "R")
        self.assertEqual(catalog_builder.classify_category("Аксессуары", "Black Wool Scarf")[0], "F")
        self.assertEqual(catalog_builder.classify_category("Аксессуары", "X-Ray Gloves")[0], "P")
        self.assertEqual(catalog_builder.classify_category("Аксессуары", "Alabaster Watch")[0], "X")

    def test_legacy_estimate_explanations_are_stripped_from_generated_pages(self):
        legacy_note = catalog_builder.LEGACY_ESTIMATE_NOTES[0]
        page = f'<div data-i18n="{legacy_note}">{legacy_note}</div><p>{legacy_note}</p>'
        cleaned = catalog_builder.strip_user_facing_estimate_notes(page)
        self.assertNotIn(legacy_note, cleaned)


if __name__ == "__main__":
    unittest.main()
