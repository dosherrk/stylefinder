"""Regression coverage for unified accessory and budget behavior."""
import copy
import json
import sys
import tempfile
import unittest
from collections import Counter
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

    def test_catalog_style_tags_follow_only_archive_provenance(self):
        manifest = json.loads((PROJECT_ROOT / "catalog/catalog_items.json").read_text(encoding="utf-8"))
        archive_style = catalog_builder.SOURCE_STYLE_BY_ARCHIVE
        archive_order = list(catalog_builder.SOURCE_ARCHIVE_ORDER)
        source_style_counts = Counter()
        shared_items = []

        self.assertEqual(
            manifest["style_membership_policy"],
            "source_archive_only; fit_styles_estimate is descriptive metadata and does not affect filters or outfit selection",
        )
        for item in manifest["items"]:
            files = item["source_files"]
            self.assertTrue(files, item["pid"])
            source_styles = {archive_style[source_file["archive"]] for source_file in files}
            source_archives = {source_file["archive"] for source_file in files}
            expected_styles = [style for style in STYLE_IDS if style in source_styles]
            expected_archives = [name for name in archive_order if name in source_archives]
            expected_tags = "".join(STYLE_CONTRACT["tag_codes"][style] for style in expected_styles)

            self.assertEqual(item["styles"], expected_styles, item["pid"])
            self.assertEqual(item["style_labels"], [DISPLAY_NAMES[style] for style in expected_styles], item["pid"])
            self.assertEqual(item["source_archives"], expected_archives, item["pid"])
            self.assertEqual(item["tags"], expected_tags, item["pid"])
            self.assertEqual(item["row"][4], expected_tags, item["pid"])
            for style in item["styles"]:
                source_style_counts[style] += 1
            if len(expected_styles) > 1:
                shared_items.append(item)

        self.assertEqual(source_style_counts, Counter({
            "archive": 268, "indie": 214, "streetwear": 244, "vintage": 230,
            "oldmoney": 157, "casual": 238, "y2k": 243,
        }))
        self.assertEqual(len(shared_items), 46)
        archive_indie = [item for item in shared_items if item["styles"] == ["archive", "indie"]]
        archive_vintage = [item for item in shared_items if item["styles"] == ["archive", "vintage"]]
        self.assertEqual(len(archive_indie), 45)
        self.assertEqual(len(archive_vintage), 1)
        self.assertTrue(all(set(item["source_archives"]) == {"archive.zip", "indie sleaze.zip"}
                            for item in archive_indie))
        self.assertTrue(all(set(item["source_archives"]) == {"archive.zip", "vintage.zip"}
                            for item in archive_vintage))
        old_money = [item for item in manifest["items"] if "oldmoney" in item["styles"]]
        self.assertEqual(len(old_money), 157)
        self.assertTrue(all(item["styles"] == ["oldmoney"] and item["tags"] == "om"
                            and item["source_archives"] == ["old money.rar"] for item in old_money))
        self.assertFalse(any("streetwear" in item["styles"] and len(item["styles"]) > 1
                             for item in manifest["items"]))
        self.assertTrue(any(
            "oldmoney" in item["fit_styles_estimate"] and "oldmoney" not in item["styles"]
            and "om" not in item["tags"] for item in manifest["items"]
        ), "heuristic fit hints must not add style membership or compact filter tags")
        catalog_builder.validate_source_membership(manifest["items"])

        corrupted = dict(manifest["items"][0])
        corrupted["tags"] += "st"
        with self.assertRaisesRegex(ValueError, "non-source style tag"):
            catalog_builder.validate_source_membership([corrupted])

    def test_incremental_merge_normalizes_existing_style_fields_and_keeps_duplicates(self):
        source_manifest = json.loads((PROJECT_ROOT / "catalog/catalog_items.json").read_text(encoding="utf-8"))
        legacy_archives = {"archive.zip", "indie sleaze.zip"}
        def with_source_subset(item, allowed_archives):
            copied = copy.deepcopy(item)
            files = [entry for entry in copied["source_files"] if entry["archive"] in allowed_archives]
            if not files:
                return None
            copied["source_files"] = files
            styles = [style for style in STYLE_IDS if any(entry["style"] == style for entry in files)]
            archives = [name for name in catalog_builder.SOURCE_ARCHIVE_ORDER
                        if any(entry["archive"] == name for entry in files)]
            copied["styles"] = styles
            copied["style_labels"] = [DISPLAY_NAMES[style] for style in styles]
            copied["source_archives"] = archives
            copied["tags"] = "".join(STYLE_CONTRACT["tag_codes"][style] for style in styles)
            copied["row"][4] = copied["tags"]
            return copied

        existing_items = [
            rebuilt for item in source_manifest["items"]
            if (rebuilt := with_source_subset(item, legacy_archives)) is not None
        ]
        self.assertEqual(len(existing_items), 437)
        legacy_by_pid = {item["pid"]: item for item in existing_items}
        corrupt = next(item for item in existing_items if item["styles"] == ["archive"])
        corrupt["styles"].append("streetwear")
        corrupt["style_labels"].append(DISPLAY_NAMES["streetwear"])
        corrupt["tags"] += STYLE_CONTRACT["tag_codes"]["streetwear"]
        corrupt["row"][4] = corrupt["tags"]

        current = {
            "source": [source for source in source_manifest["source"]
                       if source["name"] in {"archive.zip", "indie sleaze.zip"}],
            "items": existing_items,
        }
        staged = copy.deepcopy(source_manifest)
        streetwear_archives = legacy_archives | {"streetwear.zip"}
        staged["items"] = [
            rebuilt for item in source_manifest["items"]
            if (rebuilt := with_source_subset(item, streetwear_archives)) is not None
        ]
        staged["source"] = [
            source for source in source_manifest["source"] if source["name"] in streetwear_archives
        ]
        staged["unique_item_count"] = len(staged["items"])
        staged["source_file_count"] = 726
        staged["duplicate_image_count"] = 45
        staged["cross_archive_duplicate_hashes"] = 45
        staged["within_archive_duplicate_count"] = 0
        with tempfile.TemporaryDirectory() as temp_dir:
            temp_root = Path(temp_dir)
            (temp_root / "catalog").mkdir()
            (temp_root / "catalog/catalog_items.json").write_text(
                json.dumps(current, ensure_ascii=False), encoding="utf-8"
            )
            with patch.object(catalog_builder, "ROOT", temp_root):
                merged = catalog_builder.preserve_and_extend_current_manifest(staged)

        self.assertEqual(len(merged["items"]), 681)
        self.assertEqual(merged["incremental_import"]["existing_items_preserved"], 437)
        self.assertEqual(merged["incremental_import"]["streetwear_items_added"], 244)
        self.assertIn("source-only style membership", merged["incremental_import"]["strategy"])
        normalized = {item["pid"]: item for item in merged["items"]}
        self.assertEqual(normalized[corrupt["pid"]]["styles"], ["archive"])
        self.assertEqual(normalized[corrupt["pid"]]["tags"], "ar")
        for pid, old_item in legacy_by_pid.items():
            new_item = normalized[pid]
            old_row = list(old_item["row"])
            new_row = list(new_item["row"])
            old_row[4] = new_row[4]
            self.assertEqual(new_row, old_row, pid)
        catalog_builder.validate_source_membership(merged["items"])
        shared = [item for item in merged["items"] if len(item["styles"]) > 1]
        self.assertEqual(len(shared), 45)
        self.assertTrue(all(item["styles"] == ["archive", "indie"] for item in shared))

    def test_budget_matrix_respects_limit_and_never_borrows_a_neighbor_style(self):
        budgets = (15_000, 50_000, 60_000)
        source_styles = {style for item in catalog_data._DATA["items"] for style in item["styles"]}
        for style in outfit_engine.STYLE_MAP:
            for gender in ("m", "f"):
                for season in ("summer", "winter"):
                    for budget in budgets:
                        with self.subTest(style=style, gender=gender, season=season, budget=budget):
                            result = outfit_engine.build_outfit(style, gender, season, budget)
                            self.assertFalse(result["adapted"])
                            if style not in source_styles:
                                self.assertEqual(result["items"], [], "neighbor-style fallback must not populate an absent archive")
                                continue
                            self.assertTrue(all(style in item["tags"] for item in result["items"]))
                            accessory_count = sum(
                                item["category"] == "Аксессуары" for item in result["items"]
                            )
                            self.assertGreaterEqual(accessory_count, 1)
                            self.assertLessEqual(accessory_count, 3)
                            if not result["budget_too_low"]:
                                self.assertLessEqual(result["total"], budget)

    def test_low_budget_is_flagged_as_too_low_and_keeps_one_accessory(self):
        result = outfit_engine.build_outfit("archive", "f", "summer", 15_000)
        self.assertTrue(result["budget_too_low"])
        self.assertGreater(result["min_cost"], 15_000)
        self.assertFalse(result["adapted"])
        self.assertTrue(all("archive" in item["tags"] for item in result["items"]))
        accessory_count = sum(item["category"] == "Аксессуары" for item in result["items"])
        self.assertGreaterEqual(accessory_count, 1)
        self.assertLessEqual(accessory_count, 3)

    def test_catalog_marks_obvious_warm_and_cold_weather_items_correctly(self):
        manifest = json.loads((PROJECT_ROOT / "catalog/catalog_items.json").read_text(encoding="utf-8"))
        shorts = [item for item in manifest["items"]
                  if item["category"] == "B"
                  and catalog_builder.SHORTS_RE.search(item.get("source_title", ""))]
        self.assertEqual(len(shorts), 12)
        for item in shorts:
            with self.subTest(pid=item["pid"]):
                self.assertEqual(item["season"], "summer")
                self.assertEqual(item["row"][6], "summer")

        cold_items = {
            "3e2558679fc7": "winter",  # furry sneakers
            "37d5d7c74723": "winter",  # padded boots
            "4717df4f55c7": "winter",  # furry trapper hat
            "a35aa1fb0a5c": "winter",  # Gore-Tex trooper / FW22
            "b88cedacf739": "winter",  # verified 100% wool Vivienne Westwood scarf
            "a705f4e00952": "winter",  # verified 95% wool Acne Studios scarf
        }
        by_pid = {item["pid"]: item for item in manifest["items"]}
        for pid, season in cold_items.items():
            with self.subTest(pid=pid):
                self.assertEqual(by_pid[pid]["season"], season)
                self.assertEqual(by_pid[pid]["row"][6], season)

        self.assertEqual(catalog_builder.infer_season("B", "Denim Jorts"),
                         ("summer", "shorts/jorts are warm-weather bottoms"))
        self.assertEqual(catalog_builder.infer_season("H", "Furry Trapper Hat"),
                         ("winter", "winter/material keywords"))
        self.assertEqual(catalog_builder.infer_season("S", "Black Sandals"),
                         ("summer", "summer footwear type"))
        self.assertEqual(catalog_builder.infer_season("Q", "Black Bikini"),
                         ("summer", "swimwear type"))
        self.assertEqual(catalog_builder.infer_season("F", "Orb Embroidered Scarf", "b88cedacf739"),
                         ("winter", "manual product-material verification: 100% wool scarf"))
        self.assertEqual(catalog_builder.infer_season("F", "Veda Logo Check Scarf", "a705f4e00952"),
                         ("winter", "manual product-material verification: 95% wool, 5% nylon"))

    def test_summer_only_bottoms_are_excluded_from_winter_and_round_year_outfits(self):
        self.assertFalse(outfit_engine.season_ok("summer", "all"))
        self.assertFalse(outfit_engine.season_ok("summer", "winter"))
        self.assertTrue(outfit_engine.season_ok("winter", "all"),
                        "cold-layer compatibility for round-year looks should remain intact")
        probe = [
            ("Верх", "Probe top", "Top brand", 1000, ("casual",), "u", "all", "Probe top"),
            ("Низ", "Probe shorts", "Bottom brand", 1000, ("casual",), "u", "summer", "Probe shorts"),
            ("Низ", "Probe trousers", "Bottom brand", 1000, ("casual",), "u", "all", "Probe trousers"),
            ("Обувь", "Probe shoes", "Shoe brand", 1000, ("casual",), "u", "all", "Probe shoes"),
            ("Аксессуары", "Probe bag", "Bag brand", 100, ("casual",), "u", "all", "Probe bag"),
        ]
        with patch.object(catalog_data, "_ALL", probe):
            for season in ("winter", "all"):
                result = outfit_engine.build_outfit("casual", "any", season)
                self.assertNotIn("Probe shorts", [item["name"] for item in result["items"]])
            summer = outfit_engine.build_outfit("casual", "any", "summer")
            self.assertIn("Probe shorts", [item["name"] for item in summer["items"]])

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

    def test_builder_and_accessory_replacement_never_cross_source_archives(self):
        probe = [
            ("Верх", "Indie-only top", "Indie brand", 1000, ("indie",), "u", "all", "top"),
            ("Низ", "Indie-only bottom", "Indie brand", 1000, ("indie",), "u", "all", "bottom"),
            ("Обувь", "Indie-only shoes", "Indie brand", 1000, ("indie",), "u", "all", "shoes"),
            ("Аксессуары", "Archive-source charm", "Archive brand", 100, ("archive",), "u", "all", "charm"),
            ("Аксессуары", "Indie-only accessory", "Indie brand", 50, ("indie",), "u", "all", "accessory"),
        ]
        with patch.object(catalog_data, "_ALL", probe):
            outfit = outfit_engine.build_outfit("archive", "any", "all")
            self.assertTrue(outfit["items"])
            self.assertTrue(all("archive" in item["tags"] for item in outfit["items"]))
            self.assertFalse(any(item["name"].startswith("Indie-only") for item in outfit["items"]))

            source_accessory = next(item for item in outfit["items"]
                                    if item["category"] == "Аксессуары")
            replacement = outfit_engine.replace_item(
                "archive", "any", "all", None, outfit["items"],
                "Аксессуары", source_accessory["name"],
            )
            self.assertIsNone(replacement, "replacement may not borrow the only Indie Sleaze alternative")

        with patch.object(catalog_data, "_ALL", [row for row in probe if "archive" not in row[4]]):
            self.assertEqual(outfit_engine.build_outfit("archive", "any", "all")["items"], [])

    def test_accessory_subtypes_and_manual_category_reviews_are_preserved(self):
        manifest = json.loads((PROJECT_ROOT / "catalog/catalog_items.json").read_text(encoding="utf-8"))
        by_pid = {item["pid"]: item for item in manifest["items"]}
        expected_counts = {
            "T": 288, "B": 282, "S": 274, "O": 253, "H": 222,
            "G": 79, "J": 32, "R": 24, "F": 9, "X": 54,
            "Y": 14, "K": 5, "P": 12,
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
            "vintage.zip": 230, "old money.rar": 159, "Casual.rar": 240, "Y2K.zip": 243,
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
        self.assertEqual(manifest["source_file_count"], 1598)
        self.assertEqual(manifest["unique_item_count"], 1548)
        self.assertEqual(manifest["duplicate_image_count"], 48)
        self.assertEqual(manifest["exact_duplicate_image_count"], 48)
        self.assertEqual(manifest["near_duplicate_product_image_count"], 0)
        self.assertEqual(manifest["duplicate_image_count_includes_manual_near_duplicate_merges"], False)
        self.assertEqual(manifest["excluded_source_file_count"], 2)
        self.assertEqual(manifest["incremental_import"]["existing_items_preserved"], 1025)
        self.assertEqual(manifest["incremental_import"]["casual_items_added"], 238)
        self.assertEqual(manifest["incremental_import"]["casual_source_files"], 240)
        self.assertEqual(manifest["incremental_import"]["casual_existing_items_preserved"], 1067)
        self.assertEqual(manifest["incremental_import"]["streetwear_items_added"], 244)
        self.assertEqual(manifest["incremental_import"]["oldmoney_items_added"], 157)
        self.assertEqual(manifest["incremental_import"]["vintage_items_added"], 42)
        self.assertEqual(manifest["incremental_import"]["vintage_items_added_total"], 229)
        self.assertEqual(manifest["incremental_import"]["y2k_items_added"], 243)
        self.assertEqual(manifest["incremental_import"]["y2k_source_files"], 243)
        self.assertEqual(manifest["incremental_import"]["y2k_near_duplicate_product_images_merged"], 0)
        self.assertEqual(manifest["incremental_import"]["y2k_near_duplicate_merge_groups"], 0)

    def test_y2k_archive_is_additive_and_keeps_the_reviewed_jeans_pair_separate(self):
        manifest = json.loads((PROJECT_ROOT / "catalog/catalog_items.json").read_text(encoding="utf-8"))
        source = next(source for source in manifest["source"] if source["name"] == "Y2K.zip")
        self.assertEqual(source, {
            "name": "Y2K.zip", "drive_id": "1nPDmdp0q_vXFn3exBbW219LYRiaUsior", "file_count": 243,
        })
        y2k_items = [item for item in manifest["items"] if "y2k" in item["styles"]]
        self.assertEqual(len(y2k_items), 243)
        self.assertEqual(Counter(item["category"] for item in y2k_items), Counter({
            "B": 41, "G": 17, "H": 42, "J": 7, "O": 39, "S": 40, "T": 41, "X": 13, "Y": 3,
        }))
        self.assertTrue(all(item["styles"] == ["y2k"] and item["style_labels"] == ["Y2K"]
                            and item["tags"] == "y2" and item["row"][4] == "y2"
                            and item["source_archives"] == ["Y2K.zip"]
                            and len(item["source_files"]) == 1
                            and item["source_files"][0]["archive"] == "Y2K.zip"
                            and item["source_files"][0]["style"] == "y2k"
                            for item in y2k_items))
        paths = {
            "Джинсы/15 Black wing graphic baggy jeans.jpg",
            "Джинсы/39 Black wing print baggy jeans back view.jpg",
        }
        jeans = [item for item in y2k_items if item["source_files"][0]["path"] in paths]
        self.assertEqual(len(jeans), 2)
        self.assertEqual(len({item["pid"] for item in jeans}), 2)
        self.assertEqual(manifest["y2k_archive_import"]["manual_near_duplicate_product_extra_images_merged"], 0)
        self.assertEqual(manifest["y2k_archive_import"]["new_unique_items_added"], 243)
        outfit = outfit_engine.build_outfit("y2k", "any", "all", 60_000)
        self.assertTrue(outfit["items"])
        self.assertTrue(all("y2k" in item["tags"] for item in outfit["items"]))

    def test_old_money_is_added_only_from_its_own_archive_and_builds_source_isolated_outfits(self):
        manifest = json.loads((PROJECT_ROOT / "catalog/catalog_items.json").read_text(encoding="utf-8"))
        old_money = [item for item in manifest["items"] if "oldmoney" in item["styles"]]
        self.assertEqual(len(old_money), 157)
        self.assertTrue(all(item["styles"] == ["oldmoney"] and item["style_labels"] == ["Old Money"]
                            and item["tags"] == "om" and item["row"][4] == "om"
                            and item["source_archives"] == ["old money.rar"]
                            for item in old_money))
        source = next(source for source in manifest["source"] if source["name"] == "old money.rar")
        self.assertEqual(source, {
            "name": "old money.rar", "drive_id": "18nWlIZ3IwVLM3U-866Ulo7w2lx3TWwyn", "file_count": 159,
        })
        outfit = outfit_engine.build_outfit("oldmoney", "m", "all", 60_000)
        self.assertTrue(outfit["items"])
        self.assertFalse(outfit["adapted"])
        self.assertTrue(all("oldmoney" in item["tags"] for item in outfit["items"]))

    def test_updated_vintage_archive_adds_shoes_and_keeps_source_only_membership(self):
        manifest = json.loads((PROJECT_ROOT / "catalog/catalog_items.json").read_text(encoding="utf-8"))
        vintage_items = [item for item in manifest["items"] if "vintage" in item["styles"]]
        self.assertEqual(len(vintage_items), 230)
        self.assertEqual(sum(item["category"] == "S" for item in vintage_items), 41)
        new_items = [item for item in manifest["items"] if any(
            source["archive"] == "vintage.zip" and "Из папки обувь" in source["path"]
            for source in item["source_files"]
        )]
        self.assertEqual(len(new_items), 42)
        self.assertEqual(Counter(item["category"] for item in new_items), Counter({"S": 41, "B": 1}))
        self.assertTrue(all(item["styles"] == ["vintage"] and item["style_labels"] == ["Vintage"]
                            and item["tags"] == "vi" and item["row"][4] == "vi"
                            and item["source_archives"] == ["vintage.zip"]
                            and "из папки обувь" not in item["name"].casefold()
                            and "из папки обувь" not in item["query"].casefold()
                            for item in new_items))
        source = next(source for source in manifest["source"] if source["name"] == "vintage.zip")
        self.assertEqual(source, {
            "name": "vintage.zip", "drive_id": "12jMyuuxiCMEzlU1eHxVO9-XiZ0N-SqEl", "file_count": 230,
        })
        audit = manifest["vintage_archive_update"]
        self.assertEqual(audit["previous_vintage_hashes_retained"], 188)
        self.assertEqual(audit["new_unique_items_added"], 42)
        outfit = outfit_engine.build_outfit("vintage", "any", "all", 120_000)
        self.assertTrue(outfit["items"])
        self.assertFalse(outfit["adapted"])
        self.assertTrue(all("vintage" in item["tags"] for item in outfit["items"]))

    def test_casual_archive_is_additive_and_source_isolated(self):
        manifest = json.loads((PROJECT_ROOT / "catalog/catalog_items.json").read_text(encoding="utf-8"))
        casual = [item for item in manifest["items"] if "casual" in item["styles"]]
        self.assertEqual(len(casual), 238)
        self.assertTrue(all(item["styles"] == ["casual"]
                            and item["style_labels"] == ["Casual"]
                            and item["tags"] == "ca" and item["row"][4] == "ca"
                            and item["source_archives"] == ["Casual.rar"]
                            and len(item["source_files"]) == 1
                            and item["source_files"][0]["archive"] == "Casual.rar"
                            and item["source_files"][0]["style"] == "casual"
                            for item in casual))
        self.assertEqual(Counter(item["category"] for item in casual), Counter({
            "B": 40, "F": 4, "G": 9, "H": 40, "J": 2, "O": 40,
            "P": 2, "R": 4, "S": 40, "T": 40, "X": 12, "Y": 5,
        }))
        source = next(source for source in manifest["source"] if source["name"] == "Casual.rar")
        self.assertEqual(source, {
            "name": "Casual.rar", "drive_id": "1W-GbMfjwfJmPFhJge6ZN_DgwCXeooh6M", "file_count": 240,
        })
        self.assertEqual(manifest["excluded_source_file_count"], 2)
        self.assertEqual(manifest["incremental_import"]["casual_excluded_source_paths"], [
            "Casual/CASUAL_200/аксессуары/16 - Norse Projects Bykle Neps Wool Rib Sock.jpg",
            "Casual/CASUAL_200/аксессуары/19 - Stan Ray Field Sock (Khaki - Gold).jpg",
        ])
        self.assertEqual(catalog_builder.classify_category("самый верх", "Percival Peacoat")[0], "O")
        outfit = outfit_engine.build_outfit("casual", "any", "all", 60_000)
        self.assertTrue(outfit["items"])
        self.assertFalse(outfit["adapted"])
        self.assertTrue(all("casual" in item["tags"] for item in outfit["items"]))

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
