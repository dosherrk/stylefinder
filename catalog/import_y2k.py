#!/usr/bin/env python3
"""Safely append the reviewed Y2K ZIP to the StyleSense catalog.

Usage:
  python catalog/import_y2k.py prepare --archive /home/user/google_drive/Y2K.zip
  python catalog/import_y2k.py apply

Prepare validates and stages without changing active project files. Apply is
append-only and atomically synchronizes the canonical, web, site, and Android
source assets. No signing material is read or written by this importer.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import shutil
import stat
import sys
import zipfile
from collections import Counter
from copy import deepcopy
from io import BytesIO
from pathlib import Path, PurePosixPath

from PIL import Image, ImageOps

try:
    from . import build_from_archives as builder
    from . import import_casual as common
except ImportError:  # direct script execution: python catalog/import_y2k.py
    import build_from_archives as builder
    import import_casual as common

ROOT = builder.ROOT
STAGING = ROOT / "catalog" / "import_y2k_staging"
RAW_DIR = STAGING / "raw"
WEBP_DIR = STAGING / "photos"
OUTPUT_DIR = STAGING / "output"
BACKUP_DIR = STAGING / "base_files"
MANIFEST_PATH = STAGING / "manifest.json"
STATE_PATH = STAGING / "state.json"
REPORT_PATH = STAGING / "report.md"

ARCHIVE_NAME = "Y2K.zip"
DRIVE_ID = "1nPDmdp0q_vXFn3exBbW219LYRiaUsior"
STYLE_ID = "y2k"
STYLE_CODE = "y2"
SOURCE_FILE_COUNT = 243
EXPECTED_BASE_ITEM_COUNT = 1305
EXPECTED_NEW_ITEM_COUNT = 243
MAX_IMAGE_BYTES = 10_000_000
MAX_TOTAL_UNPACKED_BYTES = 150_000_000
WEBP_HASH_KEY = "webp_sha256_by_pid"

EXPECTED_FOLDER_COUNTS = {
    "Аксессуары": 40,
    "Верх": 41,
    "Верхняя одежда": 39,
    "Головные уборы": 42,
    "Джинсы": 41,
    "Обувь": 40,
}
EXPECTED_ITEM_CATEGORY_COUNTS = {
    "B": 41, "G": 17, "H": 42, "J": 7, "O": 39,
    "S": 40, "T": 41, "X": 13, "Y": 3,
}
EXPECTED_EXACT_NAME_COLLISIONS = {
    "Кроссовки — Black white chunky skate sneakers",
}

# Same-folder pHash is only a candidate-generation heuristic. Six of the 189
# candidate pairs were visually compared: the five closest and this pair at
# distance 12. The denim prints differ, so preserve both as separate products.
PHASH_CANDIDATE_PAIR_COUNT = 189
PHASH_HAMMING_DISTANCE_MAX = 16
PHASH_VISUALLY_REVIEWED_PAIR_COUNT = 6
PHASH_UNREVIEWED_PAIR_COUNT = PHASH_CANDIDATE_PAIR_COUNT - PHASH_VISUALLY_REVIEWED_PAIR_COUNT
REVIEWED_DISTINCT_CANDIDATE_PAIRS = (
    {
        "paths": frozenset({
            "Джинсы/15 Black wing graphic baggy jeans.jpg",
            "Джинсы/39 Black wing print baggy jeans back view.jpg",
        }),
        "reason": "distinct rear-pocket prints: one has seat lettering plus wings; the other has wings only",
        "phash_distance": 12,
    },
)
MANUAL_NEAR_DUPLICATE_GROUPS: tuple[dict, ...] = ()

# Uncertain attributions use neutral display/search text. Original source names
# and uncertainty markers remain in provenance for audit; no marketplace claim
# is inferred from a guess in the filename.
MANUAL_UNCERTAIN_ITEM_OVERRIDES = {
    "Головные уборы/05 Cream red Cash Only logo beanie.jpg": {
        "reason": "Graphic text reads Cash Only Gear, but archive evidence does not establish a verified brand",
        "display_name": "Шапка — Cream red text-logo beanie",
        "query": "cream red text-logo beanie",
    },
    "Верхняя одежда/15 Lime black hooded puffer.jpg": {
        "reason": "Lime describes the visible color; archive filename does not establish a verified brand",
        "display_name": "Пуховик — Lime black hooded puffer",
        "query": "lime black hooded puffer",
    },
    "Обувь/06 Balenciaga Arena Mid black — возможный вариант.jpg": {
        "reason": "No clear Balenciaga marking or model evidence is visible in the supplied image",
        "display_name": "Кроссовки — Black lace-up high-top shoes",
        "query": "black lace-up high-top shoes",
    },
    "Обувь/18 Raf Simons Adidas Ozweego blue — возможный вариант.jpg": {
        "reason": "No clear Adidas or Raf Simons marking is visible; collaboration/model attribution is uncertain",
        "display_name": "Кроссовки — Blue sculpted-sole running sneakers",
        "query": "blue sculpted-sole running sneakers",
    },
}

PHOTO_DIRS = (
    ROOT / "photos",
    ROOT / "site" / "photos",
    ROOT / "app-native" / "assets" / "photos",
)
OUTPUT_TARGETS = (
    Path("catalog/catalog_items.json"),
    Path("catalog/catalog_estimates.csv"),
    Path("catalog/catalog_js.txt"),
    Path("catalog/catalog_data.py"),
    Path("catalog/export_js.py"),
    Path("catalog/y2k_import_report.md"),
    Path("app-native/assets/catalog.json"),
    Path("photos/meta.json"),
    Path("photos/colors.json"),
    Path("photos/new_items.json"),
    Path("site/photos/meta.json"),
    Path("site/photos/colors.json"),
    Path("site/photos/new_items.json"),
    Path("index.html"),
    Path("site/index.html"),
)


def sha256_file(path: Path) -> str:
    return common.sha256_file(path)


def hash_targets() -> dict[str, str | None]:
    result = {}
    for relative in OUTPUT_TARGETS:
        path = ROOT / relative
        result[relative.as_posix()] = sha256_file(path) if path.is_file() else None
    return result


def safe_zip_listing(archive_path: Path) -> tuple[list[zipfile.ZipInfo], dict[str, int]]:
    if not archive_path.is_file() or not zipfile.is_zipfile(archive_path):
        raise FileNotFoundError(f"Missing or invalid Y2K ZIP archive: {archive_path}")
    files: list[zipfile.ZipInfo] = []
    folder_counts: Counter[str] = Counter()
    total_unpacked = 0
    seen_paths: set[str] = set()
    with zipfile.ZipFile(archive_path) as archive:
        bad = archive.testzip()
        if bad:
            raise ValueError(f"ZIP integrity check failed at {bad!r}.")
        for info in archive.infolist():
            if info.is_dir():
                continue
            name = info.filename
            path = PurePosixPath(name)
            unix_mode = (info.external_attr >> 16) & 0xFFFF
            if ("\\" in name or "\x00" in name or path.is_absolute()
                    or len(path.parts) != 2
                    or any(part in {"", ".", ".."} for part in path.parts)
                    or (len(name) >= 2 and name[1] == ":")
                    or stat.S_ISLNK(unix_mode)):
                raise ValueError(f"Unsafe or unexpected path in Y2K.zip: {name!r}.")
            if name in seen_paths:
                raise ValueError(f"Duplicate ZIP entry path: {name!r}.")
            seen_paths.add(name)
            if path.suffix.casefold() not in {".jpg", ".jpeg"}:
                raise ValueError(f"Unexpected non-JPEG file in Y2K.zip: {name!r}.")
            if info.file_size > MAX_IMAGE_BYTES:
                raise ValueError(f"Image exceeds the per-file size limit: {name!r}.")
            total_unpacked += info.file_size
            if total_unpacked > MAX_TOTAL_UNPACKED_BYTES:
                raise ValueError("Y2K ZIP exceeds the total uncompressed-size limit.")
            files.append(info)
            folder_counts[path.parent.name] += 1
    if len(files) != SOURCE_FILE_COUNT:
        raise ValueError(f"Expected {SOURCE_FILE_COUNT} JPG files; found {len(files)}.")
    if dict(sorted(folder_counts.items())) != EXPECTED_FOLDER_COUNTS:
        raise ValueError(f"Unexpected Y2K category folders: {dict(sorted(folder_counts.items()))}.")
    return files, dict(sorted(folder_counts.items()))


def validate_current_catalog() -> tuple[dict, list[dict], list[list], dict[str, str]]:
    manifest_path = ROOT / "catalog/catalog_items.json"
    native_path = ROOT / "app-native/assets/catalog.json"
    if not manifest_path.is_file() or not native_path.is_file():
        raise FileNotFoundError("Canonical catalog manifest or Android asset is missing.")
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    items = manifest.get("items", [])
    native_rows = json.loads(native_path.read_text(encoding="utf-8"))
    if len(items) != EXPECTED_BASE_ITEM_COUNT or len(native_rows) != EXPECTED_BASE_ITEM_COUNT:
        raise ValueError(
            f"Expected the reviewed {EXPECTED_BASE_ITEM_COUNT}-item base; found "
            f"{len(items)} manifest items and {len(native_rows)} Android rows. Refusing to guess."
        )
    if manifest.get("unique_item_count") != len(items):
        raise ValueError("Canonical unique_item_count does not match the item list.")
    rows = [item.get("row") for item in items]
    if rows != native_rows:
        raise ValueError("Current Android rows differ from the canonical manifest.")
    if [item.get("pid") for item in items] != [row[8] for row in rows]:
        raise ValueError("Canonical photo IDs do not match their Android rows.")
    if any(item.get("styles") == [STYLE_ID] for item in items):
        raise ValueError("Y2K source-tagged cards already exist; refusing a second import.")
    builder.validate_source_membership(items)

    source_names = [source.get("name") for source in manifest.get("source", [])]
    if source_names != list(builder.SOURCE_ARCHIVE_ORDER[:-1]):
        raise ValueError(f"Unexpected base source archives: {source_names}.")
    if manifest.get("source_file_count") != sum(source.get("file_count", 0) for source in manifest["source"]):
        raise ValueError("Current source-file count does not reconcile with manifest sources.")
    if manifest.get("source_file_count") != 1355 or manifest.get("duplicate_image_count") != 48:
        raise ValueError("Current source/duplicate counts differ from the reviewed Casual-updated base.")
    if manifest.get("excluded_source_file_count") != 2:
        raise ValueError("Current excluded-source count differs from the reviewed base.")
    if (manifest["source_file_count"] - manifest["duplicate_image_count"]
            - manifest["excluded_source_file_count"] != len(items)):
        raise ValueError("Current source/duplicate/exclusion counts do not reconcile.")
    provenance_counts = Counter(
        source_file.get("archive")
        for item in items for source_file in item.get("source_files", [])
    )
    expected_provenance_counts = {
        "archive.zip": 268, "indie sleaze.zip": 214, "streetwear.zip": 244,
        "vintage.zip": 230, "old money.rar": 159, "Casual.rar": 238,
    }
    if dict(provenance_counts) != expected_provenance_counts:
        raise ValueError(f"Reviewed base source-file provenance changed: {dict(provenance_counts)}.")

    y2k_style_count = sum(STYLE_ID in item.get("styles", []) for item in items)
    if y2k_style_count:
        raise ValueError("Y2K style membership is not empty before this append-only import.")
    base_tags = Counter(style for item in items for style in item.get("styles", []))
    expected_tags = {"archive": 268, "indie": 214, "streetwear": 244,
                     "vintage": 230, "oldmoney": 157, "casual": 238}
    if dict(base_tags) != expected_tags:
        raise ValueError(f"Reviewed base style counts changed: {dict(base_tags)}.")

    hashes = manifest.get(WEBP_HASH_KEY)
    expected_ids = {item.get("pid") for item in items}
    if not isinstance(hashes, dict) or set(hashes) != expected_ids:
        raise ValueError("Current WebP hash inventory is incomplete.")
    common.validate_webp_hashes(PHOTO_DIRS, hashes, expected_ids)
    for html_path in (ROOT / "index.html", ROOT / "site/index.html"):
        if common.read_json_assignment(html_path, "const CATALOG=") != rows:
            raise ValueError(f"Current embedded catalog differs from the manifest in {html_path}.")
    return manifest, items, rows, hashes


def correct_uncertain_attribution(item: dict, entry: builder.SourceEntry, price_stats: tuple) -> None:
    override = MANUAL_UNCERTAIN_ITEM_OVERRIDES.get(entry.path)
    if not override:
        return
    item["brand"] = ""
    item["brand_basis"] = override["reason"]
    item["brand_confidence"] = "unknown"
    item["price_rub"], item["price_basis"], item["price_confidence"] = builder.estimate_price(
        "", item["category"], item["source_title"], price_stats
    )
    item["name"] = override["display_name"]
    item["query"] = override["query"]
    item["row"] = builder.row_for(item)


def group_y2k_entries(
    entries: list[builder.SourceEntry],
) -> tuple[list[list[builder.SourceEntry]], int]:
    by_path = {entry.path: entry for entry in entries}
    if len(by_path) != len(entries):
        raise ValueError("Y2K source contains duplicate archive paths.")
    consumed: set[str] = set()
    groups: list[list[builder.SourceEntry]] = []
    near_duplicate_extra_images = 0
    for review in MANUAL_NEAR_DUPLICATE_GROUPS:
        paths = set(review["paths"])
        if len(paths) < 2 or review["primary_path"] not in paths or not paths <= set(by_path):
            raise ValueError(f"Manual Y2K near-duplicate review no longer matches the archive: {sorted(paths)}.")
        if consumed & paths:
            raise ValueError("Manual Y2K near-duplicate groups overlap.")
        members = [by_path[path] for path in sorted(paths)]
        if len({member.folder for member in members}) != 1:
            raise ValueError("A manually merged Y2K group crosses source categories.")
        groups.append(members)
        consumed.update(paths)
        near_duplicate_extra_images += len(members) - 1
    for entry in entries:
        if entry.path not in consumed:
            groups.append([entry])
    groups.sort(key=lambda group: min(entry.path.casefold() for entry in group))
    if sum(len(group) for group in groups) != SOURCE_FILE_COUNT:
        raise ValueError("Y2K manual duplicate grouping lost or repeated source entries.")
    source_group_by_path = {
        entry.path: group_index
        for group_index, group in enumerate(groups)
        for entry in group
    }
    for review in REVIEWED_DISTINCT_CANDIDATE_PAIRS:
        paths = review["paths"]
        if not paths <= set(by_path):
            raise ValueError(f"Visually reviewed distinct candidate pair is missing: {sorted(paths)}.")
        if len({source_group_by_path[path] for path in paths}) != len(paths):
            raise ValueError(f"Visually distinct Y2K products must remain separate: {sorted(paths)}.")
    return groups, near_duplicate_extra_images


def make_unique_names(items: list[dict], reserved_names: set[str]) -> None:
    used = set(reserved_names)
    for item in items:
        original = item["name"]
        if original in used:
            candidate = f"{original} · Y2K · {item['pid'][:4]}"
            if candidate in used:
                candidate = f"{original} · Y2K · {item['pid']}"
            if candidate in used:
                raise ValueError(f"Unable to create a unique Y2K display name for {item['pid']}.")
            item["name"] = candidate
            item["row"] = builder.row_for(item)
        if item["name"] in used:
            raise ValueError(f"Duplicate display name remains: {item['name']!r}.")
        used.add(item["name"])


def build_new_items(
    entries: list[builder.SourceEntry],
    current_items: list[dict],
) -> tuple[list[dict], int]:
    digests = [entry.digest for entry in entries]
    digest_counts = Counter(digests)
    exact_duplicates = sum(count - 1 for count in digest_counts.values())
    if exact_duplicates or len(digest_counts) != SOURCE_FILE_COUNT:
        raise ValueError(f"Y2K archive has {exact_duplicates} exact duplicate(s); review before importing.")
    current_hashes = {item["sha256"] for item in current_items}
    exact_matches = set(digest_counts) & current_hashes
    if exact_matches:
        raise ValueError(f"Exact SHA-256 matches with current catalog: {sorted(exact_matches)[:8]}.")

    entry_groups, near_duplicate_extra_images = group_y2k_entries(entries)
    old_brands, extra_brands, price_stats = builder.load_legacy_reference(
        [item["row"] for item in current_items]
    )
    entries_by_path = {entry.path: entry for entry in entries}
    review_by_paths = {review["paths"]: review for review in MANUAL_NEAR_DUPLICATE_GROUPS}
    new_items = []
    for group in entry_groups:
        item = builder.build_item(group, old_brands, extra_brands, price_stats)
        if item is None:
            raise ValueError(f"A Y2K source image was excluded by category rules: {group[0].path}.")
        if len(group) == 1:
            correct_uncertain_attribution(item, group[0], price_stats)
        group_paths = frozenset(entry.path for entry in group)
        review = review_by_paths.get(group_paths)
        if review:
            if item["sha256"] != entries_by_path[review["primary_path"]].digest:
                raise ValueError("Manual Y2K merge did not select its reviewed primary photo.")
            item["manual_near_duplicate_merge"] = {
                "reason": review["reason"],
                "phash_distance": review["phash_distance"],
                "primary_path": review["primary_path"],
                "member_paths": sorted(group_paths),
            }
        styles, labels, tags, archives = builder.source_membership(item)
        if styles != [STYLE_ID] or labels != [builder.STYLE_LABELS[STYLE_ID]] \
                or tags != STYLE_CODE or archives != [ARCHIVE_NAME]:
            raise ValueError(f"Y2K membership is not isolated to Y2K.zip for {group[0].path}.")
        item.update({"styles": styles, "style_labels": labels, "tags": tags,
                     "source_archives": archives, "row": builder.row_for(item)})
        new_items.append(item)

    if len(new_items) != EXPECTED_NEW_ITEM_COUNT:
        raise ValueError(f"Expected {EXPECTED_NEW_ITEM_COUNT} Y2K cards; found {len(new_items)}.")
    if near_duplicate_extra_images != sum(len(review["paths"]) - 1 for review in MANUAL_NEAR_DUPLICATE_GROUPS):
        raise ValueError("Y2K manual near-duplicate accounting is inconsistent.")
    if dict(Counter(item["category"] for item in new_items)) != EXPECTED_ITEM_CATEGORY_COUNTS:
        raise ValueError("Y2K item category counts differ from the reviewed archive.")
    if len({item["pid"] for item in new_items}) != len(new_items):
        raise ValueError("Y2K photo IDs are not unique.")
    if {item["pid"] for item in new_items} & {item["pid"] for item in current_items}:
        raise ValueError("A Y2K photo ID collides with the current catalog.")
    colliding_names = {
        item["name"] for item in new_items
        if item["name"] in {existing["name"] for existing in current_items}
    }
    if colliding_names != EXPECTED_EXACT_NAME_COLLISIONS:
        raise ValueError(f"Unexpected Y2K display-name collisions: {sorted(colliding_names)}.")

    make_unique_names(new_items, {item["name"] for item in current_items})
    new_items.sort(key=lambda item: (
        builder.CAT_ORDER.index(item["category"]) if item["category"] in builder.CAT_ORDER else 99,
        item["name"].casefold(), item["pid"],
    ))
    for item in new_items:
        builder.validate_source_membership([item])
    return new_items, near_duplicate_extra_images


def stage_webps(entries: list[builder.SourceEntry], new_items: list[dict]) -> None:
    WEBP_DIR.mkdir(parents=True, exist_ok=True)
    if any(WEBP_DIR.iterdir()):
        raise ValueError(f"Y2K staging photo directory is not empty: {WEBP_DIR}.")
    entry_by_sha = {entry.digest: entry for entry in entries}
    for item in new_items:
        entry = entry_by_sha[item["sha256"]]
        destination = WEBP_DIR / f"{item['pid']}.webp"
        with Image.open(BytesIO(entry.raw)) as source:
            image = ImageOps.exif_transpose(source).convert("RGB")
            image.thumbnail((1600, 1600), Image.Resampling.LANCZOS)
            image.save(destination, "WEBP", quality=84, method=6)
            item["image_width"], item["image_height"] = image.size
        item["webp_bytes"] = destination.stat().st_size
        with Image.open(destination) as check:
            check.verify()


def duplicate_metrics(items: list[dict]) -> tuple[int, int]:
    within_archive = 0
    cross_archive = 0
    for item in items:
        source_counts = Counter(file["archive"] for file in item.get("source_files", []))
        within_archive += sum(max(0, count - 1) for count in source_counts.values())
        if sum(count > 0 for count in source_counts.values()) > 1:
            cross_archive += 1
    return within_archive, cross_archive


def make_updated_manifest(
    current: dict,
    current_items: list[dict],
    new_items: list[dict],
    current_asset_hashes: dict[str, str],
    archive_sha: str,
    archive_size: int,
    folder_counts: dict[str, int],
    near_duplicate_extra_images: int,
) -> dict:
    items = deepcopy(current_items) + new_items
    source = deepcopy(current["source"])
    source.append({"name": ARCHIVE_NAME, "drive_id": DRIVE_ID, "file_count": SOURCE_FILE_COUNT})
    source_file_count = sum(int(record["file_count"]) for record in source)
    excluded = int(current.get("excluded_source_file_count", 0))
    within, cross = duplicate_metrics(items)
    expected_within = int(current.get("within_archive_duplicate_count", 0)) + near_duplicate_extra_images
    expected_cross = int(current.get("cross_archive_duplicate_hashes", 0))
    if within != expected_within or cross != expected_cross:
        raise ValueError("Y2K duplicate provenance does not match the reviewed manual merge.")
    duplicate_count = source_file_count - len(items) - excluded
    expected_duplicate_count = int(current.get("duplicate_image_count", 0)) + near_duplicate_extra_images
    if duplicate_count != expected_duplicate_count:
        raise ValueError("Y2K source/duplicate/exclusion counts do not reconcile with the reviewed base.")

    manifest = deepcopy(current)
    manifest["source"] = source
    manifest["items"] = items
    manifest["source_file_count"] = source_file_count
    manifest["duplicate_image_count"] = duplicate_count
    manifest["exact_duplicate_image_count"] = int(
        current.get("exact_duplicate_image_count", current.get("duplicate_image_count", 0))
    )
    manifest["near_duplicate_product_image_count"] = (
        int(current.get("near_duplicate_product_image_count", 0)) + near_duplicate_extra_images
    )
    manifest["duplicate_image_count_includes_manual_near_duplicate_merges"] = bool(
        current.get("duplicate_image_count_includes_manual_near_duplicate_merges", False)
        or near_duplicate_extra_images
    )
    manifest["within_archive_duplicate_count"] = within
    manifest["cross_archive_duplicate_hashes"] = cross
    manifest["excluded_source_file_count"] = excluded
    manifest["unique_item_count"] = len(items)
    manifest[WEBP_HASH_KEY] = dict(current_asset_hashes)
    for item in new_items:
        path = WEBP_DIR / f"{item['pid']}.webp"
        manifest[WEBP_HASH_KEY][item["pid"]] = sha256_file(path)
    manifest["style_labels"] = dict(builder.STYLE_LABELS)
    manifest["style_membership_policy"] = (
        "source_archive_only; fit_styles_estimate is descriptive metadata and does not affect filters or outfit selection"
    )
    summary = dict(current.get("incremental_import", {}))
    summary.update({
        "y2k_items_added": len(new_items),
        "y2k_source_files": SOURCE_FILE_COUNT,
        "y2k_exact_duplicates_merged": 0,
        "y2k_cross_catalog_exact_duplicates": 0,
        "y2k_near_duplicate_product_images_merged": near_duplicate_extra_images,
        "y2k_near_duplicate_merge_groups": len(MANUAL_NEAR_DUPLICATE_GROUPS),
        "y2k_excluded_source_files": 0,
        "y2k_excluded_source_paths": [],
        "y2k_existing_items_preserved": len(current_items),
        "y2k_archive_sha256": archive_sha,
        "y2k_archive_size_bytes": archive_size,
        "strategy": "append-only Y2K import; preserve existing items and metadata; source-only style membership",
    })
    manifest["incremental_import"] = summary
    manifest["y2k_archive_import"] = {
        "drive_id": DRIVE_ID,
        "archive_name": ARCHIVE_NAME,
        "archive_sha256": archive_sha,
        "archive_size_bytes": archive_size,
        "source_file_count": SOURCE_FILE_COUNT,
        "sha256_unique_source_images": SOURCE_FILE_COUNT,
        "exact_duplicate_source_images_merged": 0,
        "manual_near_duplicate_product_extra_images_merged": near_duplicate_extra_images,
        "new_unique_items_added": len(new_items),
        "folder_counts": folder_counts,
        "new_items_by_category": dict(sorted(Counter(item["category"] for item in new_items).items())),
    }
    if source_file_count - duplicate_count - excluded != len(items):
        raise ValueError("Final source, duplicate, exclusion, and catalog counts do not reconcile.")
    builder.validate_source_membership(items)
    if any(item["styles"] != [STYLE_ID] or item["tags"] != STYLE_CODE
           or item["row"][4] != STYLE_CODE or item["source_archives"] != [ARCHIVE_NAME]
           for item in new_items):
        raise ValueError("A Y2K card has style membership not backed only by Y2K.zip.")
    return manifest


def make_report(
    manifest: dict,
    new_items: list[dict],
    archive_sha: str,
    archive_size: int,
    folder_counts: dict[str, int],
) -> str:
    brand_items = [item for item in new_items if item["brand"]]
    categories = Counter(item["category"] for item in new_items)
    lines = [
        "# Импорт архива Y2K",
        "",
        f"Источник: Google Drive `{DRIVE_ID}` (`{ARCHIVE_NAME}`, {archive_size:,} байт).",
        f"SHA-256 архива: `{archive_sha}`.",
        "",
        "## Результат и проверки",
        "",
        f"- В архиве **{SOURCE_FILE_COUNT} JPEG** в шести папках; все изображения декодируются.",
        "- SHA-256 всех 243 изображений уникальны внутри архива; точных совпадений с исходным каталогом из 1305 карточек нет.",
        f"- Эвристический pHash-фильтр (одна папка, расстояние Хэмминга ≤{PHASH_HAMMING_DISTANCE_MAX}) сформировал **{PHASH_CANDIDATE_PAIR_COUNT} кандидатных пар**. Попарно вручную просмотрены {PHASH_VISUALLY_REVIEWED_PAIR_COUNT}: пять ближайших (расстояния 2, 2, 4, 6, 8) и пара джинсов (12); остальные {PHASH_UNREVIEWED_PAIR_COUNT} кандидатные пары не проверялись попарно. pHash — способ найти кандидатов, не доказательство дубля.",
        "- В просмотренной паре джинсов принты различаются: на одном изображении есть крупная надпись и крылья, на другом — только крылья. Оба товара сохранены отдельными карточками; подтверждённых ручных near-duplicate объединений нет.",
        f"- Из {SOURCE_FILE_COUNT} исходных JPEG добавлено **{len(new_items)} отдельных карточек**. Все новые карточки имеют только стиль `y2k` и тег `y2`; каталог вырос с 1305 до **{len(manifest['items'])}**.",
        "- Все прежние карточки, изображения, теги и метаданные сохранены append-only; два ранее исключённых носочных файла Casual остаются исключёнными.",
        f"- Категории: {', '.join(f'`{code}` {count}' for code, count in sorted(categories.items()))}.",
        f"- Бренд указан только там, где имя явно распознано ({len(brand_items)}/{len(new_items)}); неопределённые бренды оставлены пустыми.",
        "- Цены, сезон, гендер и цвет — оценочные поля по имени/изображению; архив не подтверждает цены продавцов.",
        "- Маркер `возможный вариант` исключён только из display/search, но остаётся в provenance. Шесть обувных файлов с этим маркером просмотрены отдельно; для двух моделей без достаточного визуального подтверждения бренд/модель заменены нейтральным описанием.",
        "- Оценочная цена и другие выводимые по имени/изображению поля явно помечены как estimates; архив не содержит подтверждённых продавцом цен.",
        "",
        "## Папки архива",
        "",
    ]
    lines.extend(f"- {folder}: {count}" for folder, count in sorted(folder_counts.items()))
    lines += ["", "## Добавленные карточки", ""]
    lines.extend(f"- {item['name']} (`{item['pid']}`), {item['category_name']}, `{item['tags']}`"
                 for item in new_items)
    lines.append("")
    return "\n".join(lines)


def stage_outputs(manifest: dict, report: str, base_target_hashes: dict[str, str | None]) -> dict[str, str]:
    items = manifest["items"]
    rows = [item["row"] for item in items]
    for relative in OUTPUT_TARGETS:
        target = ROOT / relative
        if base_target_hashes[relative.as_posix()] is not None:
            backup = BACKUP_DIR / relative
            backup.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(target, backup)
        (OUTPUT_DIR / relative).parent.mkdir(parents=True, exist_ok=True)

    builder.write_json(OUTPUT_DIR / "catalog/catalog_items.json", manifest)
    builder.write_estimates_csv(items, OUTPUT_DIR / "catalog/catalog_estimates.csv")
    (OUTPUT_DIR / "catalog/catalog_js.txt").write_text(
        "const CATALOG=" + json.dumps(rows, ensure_ascii=False, separators=(",", ":")) + ";",
        encoding="utf-8",
    )
    (OUTPUT_DIR / "catalog/catalog_data.py").write_text(builder.generated_catalog_data_py(), encoding="utf-8")
    (OUTPUT_DIR / "catalog/export_js.py").write_text(builder.generated_export_js_py(), encoding="utf-8")
    (OUTPUT_DIR / "catalog/y2k_import_report.md").write_text(report, encoding="utf-8")
    builder.write_json(OUTPUT_DIR / "app-native/assets/catalog.json", rows, compact=True)
    common.write_full_metadata(items, OUTPUT_DIR)
    for relative in (Path("index.html"), Path("site/index.html")):
        shutil.copyfile(ROOT / relative, OUTPUT_DIR / relative)
        builder.update_html(OUTPUT_DIR / relative, rows, len(rows))

    hashes = {}
    for relative in OUTPUT_TARGETS:
        staged = OUTPUT_DIR / relative
        if not staged.is_file():
            raise FileNotFoundError(f"Missing staged output: {relative}.")
        hashes[relative.as_posix()] = sha256_file(staged)
    if common.read_json_assignment(OUTPUT_DIR / "index.html", "const CATALOG=") != rows \
            or common.read_json_assignment(OUTPUT_DIR / "site/index.html", "const CATALOG=") != rows:
        raise ValueError("Staged embedded web catalogs differ from canonical rows.")
    return hashes


def prepare(archive_path: Path) -> None:
    archive_path = archive_path.expanduser().resolve()
    if STAGING.exists():
        if STAGING.is_symlink():
            raise ValueError(f"Refusing symlink staging path: {STAGING}.")
        shutil.rmtree(STAGING)

    current, current_items, _, current_asset_hashes = validate_current_catalog()
    zip_files, folder_counts = safe_zip_listing(archive_path)
    STAGING.mkdir(parents=True, exist_ok=False)
    RAW_DIR.mkdir(parents=True, exist_ok=True)
    source_record = {
        "name": ARCHIVE_NAME, "drive_id": DRIVE_ID, "style": STYLE_ID,
        "style_code": STYLE_CODE, "file_count": SOURCE_FILE_COUNT,
    }
    entries = builder.source_entries(archive_path, source_record)
    if len(entries) != len(zip_files):
        raise ValueError("Safe ZIP listing and decoded image entry counts differ.")
    folder_counts_from_entries = dict(sorted(Counter(entry.folder for entry in entries).items()))
    if folder_counts_from_entries != folder_counts:
        raise ValueError("Folder counts differ between the ZIP listing and decoded image entries.")
    for entry in entries:
        path = PurePosixPath(entry.path)
        if path.suffix.casefold() not in {".jpg", ".jpeg"} or len(path.parts) != 2:
            raise ValueError(f"Unexpected Y2K archive entry: {entry.path!r}.")

    new_items, near_duplicate_extra_images = build_new_items(entries, current_items)
    stage_webps(entries, new_items)
    archive_sha = sha256_file(archive_path)
    archive_size = archive_path.stat().st_size
    manifest = make_updated_manifest(
        current, current_items, new_items, current_asset_hashes,
        archive_sha, archive_size, folder_counts, near_duplicate_extra_images,
    )
    report = make_report(manifest, new_items, archive_sha, archive_size, folder_counts)
    base_targets = hash_targets()
    staged_hashes = stage_outputs(manifest, report, base_targets)
    state = {
        "schema_version": 1,
        "archive": {"name": ARCHIVE_NAME, "drive_id": DRIVE_ID,
                    "size_bytes": archive_size, "sha256": archive_sha,
                    "file_count": SOURCE_FILE_COUNT},
        "base": {
            "item_count": len(current_items),
            "manifest_sha256": sha256_file(ROOT / "catalog/catalog_items.json"),
            "native_catalog_sha256": sha256_file(ROOT / "app-native/assets/catalog.json"),
            "webp_sha256_by_pid": current_asset_hashes,
            "target_sha256": base_targets,
        },
        "new_photo_ids": sorted(item["pid"] for item in new_items),
        "final_item_count": len(manifest["items"]),
        "staged_output_sha256": staged_hashes,
    }
    builder.write_json(MANIFEST_PATH, manifest)
    builder.write_json(STATE_PATH, state)
    REPORT_PATH.write_text(report, encoding="utf-8")
    print(f"Prepared Y2K: +{len(new_items)} source-isolated cards from {SOURCE_FILE_COUNT} JPGs.")
    print("Category codes:", dict(sorted(Counter(item["category"] for item in new_items).items())))
    print(f"Exact duplicates: 0; manually merged near-duplicate extra images: {near_duplicate_extra_images}; excluded images: 0; final catalog: {len(manifest['items'])}.")
    print(f"Staging report: {REPORT_PATH}")


def validate_staging() -> tuple[dict, dict, list[dict], list[list], set[str]]:
    for path in (MANIFEST_PATH, STATE_PATH, REPORT_PATH):
        if not path.is_file():
            raise FileNotFoundError(f"Missing Y2K staging file: {path}; run prepare first.")
    manifest = json.loads(MANIFEST_PATH.read_text(encoding="utf-8"))
    state = json.loads(STATE_PATH.read_text(encoding="utf-8"))
    current, current_items, current_rows, current_hashes = validate_current_catalog()
    base = state.get("base", {})
    if base.get("item_count") != len(current_items):
        raise ValueError("Current catalog item count changed after prepare.")
    if base.get("manifest_sha256") != sha256_file(ROOT / "catalog/catalog_items.json"):
        raise ValueError("Canonical catalog changed after prepare; refusing stale Y2K staging.")
    if base.get("native_catalog_sha256") != sha256_file(ROOT / "app-native/assets/catalog.json"):
        raise ValueError("Android catalog changed after prepare; refusing stale Y2K staging.")
    if base.get("webp_sha256_by_pid") != current_hashes:
        raise ValueError("Current photo checksum inventory changed after prepare.")
    if base.get("target_sha256") != hash_targets():
        raise ValueError("One or more synchronized targets changed after prepare.")

    items = manifest.get("items", [])
    if len(items) != EXPECTED_BASE_ITEM_COUNT + EXPECTED_NEW_ITEM_COUNT \
            or len(items) != state.get("final_item_count"):
        raise ValueError("Staged catalog size differs from the reviewed Y2K append.")
    if items[:len(current_items)] != current_items:
        raise ValueError("Staged catalog does not preserve every existing item exactly.")
    added = items[len(current_items):]
    new_ids = {item.get("pid") for item in added}
    expected_new_ids = set(state.get("new_photo_ids", []))
    if (len(new_ids) != EXPECTED_NEW_ITEM_COUNT or new_ids != expected_new_ids
            or any(not pid for pid in new_ids)):
        raise ValueError("Staged Y2K IDs are missing, duplicated, or unexpected.")
    for item in added:
        source_files = item.get("source_files", [])
        if (item.get("styles") != [STYLE_ID]
                or item.get("style_labels") != [builder.STYLE_LABELS[STYLE_ID]]
                or item.get("tags") != STYLE_CODE
                or item.get("row", [None] * 5)[4] != STYLE_CODE
                or item.get("source_archives") != [ARCHIVE_NAME]
                or len(source_files) != 1
                or any(source.get("archive") != ARCHIVE_NAME or source.get("style") != STYLE_ID
                       for source in source_files)):
            raise ValueError("A new Y2K item has source membership not isolated to Y2K.zip.")
    y2k_source_path_list = [
        source["path"] for item in added for source in item.get("source_files", [])
    ]
    y2k_source_paths = set(y2k_source_path_list)
    if len(y2k_source_path_list) != SOURCE_FILE_COUNT or len(y2k_source_paths) != SOURCE_FILE_COUNT:
        raise ValueError("Y2K item provenance does not cover all source JPEGs exactly once.")
    item_by_source_path = {
        source["path"]: item
        for item in added for source in item.get("source_files", [])
    }
    for review in REVIEWED_DISTINCT_CANDIDATE_PAIRS:
        pair_items = [item_by_source_path.get(path) for path in review["paths"]]
        if (any(item is None for item in pair_items)
                or len({item["pid"] for item in pair_items if item is not None}) != len(review["paths"])):
            raise ValueError("The visually distinct Y2K candidate products must have separate cards.")
    merged_items = [item for item in added if len(item.get("source_files", [])) > 1]
    expected_merged_groups = {review["paths"] for review in MANUAL_NEAR_DUPLICATE_GROUPS}
    actual_merged_groups = {
        frozenset(source["path"] for source in item["source_files"])
        for item in merged_items
    }
    if (actual_merged_groups != expected_merged_groups
            or any(item.get("manual_near_duplicate_merge", {}).get("member_paths") != sorted(paths)
                   for item, paths in zip(merged_items, expected_merged_groups))):
        raise ValueError("Staged manual near-duplicate groups do not match the reviewed Y2K merge.")
    if dict(Counter(item.get("category") for item in added)) != EXPECTED_ITEM_CATEGORY_COUNTS:
        raise ValueError("Staged Y2K category distribution changed.")
    builder.validate_source_membership(items)

    if (manifest.get("source_file_count") != 1598
            or manifest.get("unique_item_count") != len(items)
            or manifest.get("duplicate_image_count") != 48
            or manifest.get("exact_duplicate_image_count") != 48
            or manifest.get("near_duplicate_product_image_count") != 0
            or manifest.get("excluded_source_file_count") != 2
            or manifest.get("within_archive_duplicate_count") != 2
            or manifest.get("cross_archive_duplicate_hashes") != 46
            or manifest.get("duplicate_image_count_includes_manual_near_duplicate_merges") is not False):
        raise ValueError("Staged aggregate source/duplicate/exclusion counts are inconsistent.")
    if (manifest["source_file_count"] - manifest["duplicate_image_count"]
            - manifest["excluded_source_file_count"] != len(items)):
        raise ValueError("Staged aggregate counts do not reconcile.")
    expected_sources = deepcopy(current.get("source", [])) + [
        {"name": ARCHIVE_NAME, "drive_id": DRIVE_ID, "file_count": SOURCE_FILE_COUNT}
    ]
    if manifest.get("source") != expected_sources:
        raise ValueError("Staged provenance does not append the reviewed Y2K Drive source.")
    summary = manifest.get("incremental_import", {})
    if (summary.get("y2k_items_added") != EXPECTED_NEW_ITEM_COUNT
            or summary.get("y2k_source_files") != SOURCE_FILE_COUNT
            or summary.get("y2k_near_duplicate_product_images_merged") != 0
            or summary.get("y2k_near_duplicate_merge_groups") != len(MANUAL_NEAR_DUPLICATE_GROUPS)
            or summary.get("y2k_existing_items_preserved") != EXPECTED_BASE_ITEM_COUNT
            or summary.get("y2k_archive_sha256") != state.get("archive", {}).get("sha256")):
        raise ValueError("Staged Y2K incremental-import metadata is inconsistent.")
    archive_summary = manifest.get("y2k_archive_import", {})
    if (archive_summary.get("source_file_count") != SOURCE_FILE_COUNT
            or archive_summary.get("sha256_unique_source_images") != SOURCE_FILE_COUNT
            or archive_summary.get("exact_duplicate_source_images_merged") != 0
            or archive_summary.get("manual_near_duplicate_product_extra_images_merged") != 0
            or archive_summary.get("new_unique_items_added") != EXPECTED_NEW_ITEM_COUNT):
        raise ValueError("Staged Y2K archive-review metadata is inconsistent.")

    asset_hashes = manifest.get(WEBP_HASH_KEY)
    all_ids = {item["pid"] for item in items}
    if not isinstance(asset_hashes, dict) or set(asset_hashes) != all_ids:
        raise ValueError("Staged WebP hash inventory does not cover the full catalog.")
    if any(asset_hashes.get(pid) != digest for pid, digest in current_hashes.items()):
        raise ValueError("Staged WebP hash inventory changed an existing catalog image.")
    staged_ids = common.file_ids(WEBP_DIR)
    if staged_ids != new_ids:
        raise ValueError("Staged Y2K WebP IDs do not match the new manifest cards.")
    staged_hashes = {pid: asset_hashes[pid] for pid in new_ids}
    common.validate_webp_hashes([WEBP_DIR], staged_hashes, new_ids)
    for path in WEBP_DIR.glob("*.webp"):
        with Image.open(path) as image:
            image.verify()

    output_hashes = state.get("staged_output_sha256", {})
    if set(output_hashes) != {relative.as_posix() for relative in OUTPUT_TARGETS}:
        raise ValueError("Staged output checksum inventory is incomplete.")
    for relative in OUTPUT_TARGETS:
        staged = OUTPUT_DIR / relative
        if not staged.is_file() or sha256_file(staged) != output_hashes[relative.as_posix()]:
            raise ValueError(f"Staged output missing or changed: {relative}.")
    rows = [item["row"] for item in items]
    if json.loads((OUTPUT_DIR / "catalog/catalog_items.json").read_text(encoding="utf-8")) != manifest \
            or json.loads((OUTPUT_DIR / "app-native/assets/catalog.json").read_text(encoding="utf-8")) != rows:
        raise ValueError("Staged web/native catalog outputs differ from canonical rows.")
    for html_path in (OUTPUT_DIR / "index.html", OUTPUT_DIR / "site/index.html"):
        if common.read_json_assignment(html_path, "const CATALOG=") != rows:
            raise ValueError(f"Embedded staged catalog differs from canonical rows in {html_path}.")
    expected_report = make_report(
        manifest, added, state["archive"]["sha256"], state["archive"]["size_bytes"],
        manifest["y2k_archive_import"]["folder_counts"],
    )
    staged_report = (OUTPUT_DIR / "catalog/y2k_import_report.md").read_text(encoding="utf-8")
    if REPORT_PATH.read_text(encoding="utf-8") != expected_report or staged_report != expected_report:
        raise ValueError("Y2K staging report differs from the verified review history.")
    return manifest, state, items, rows, new_ids


def atomic_copy(source: Path, target: Path) -> None:
    target.parent.mkdir(parents=True, exist_ok=True)
    temp = target.with_name(target.name + ".y2k-tmp")
    if temp.exists():
        temp.unlink()
    shutil.copyfile(source, temp)
    os.replace(temp, target)


def rollback(replaced: list[Path], installed: list[Path]) -> None:
    for target in reversed(replaced):
        backup = BACKUP_DIR / target.relative_to(ROOT)
        if backup.is_file():
            atomic_copy(backup, target)
        else:
            target.unlink(missing_ok=True)
    for image in reversed(installed):
        image.unlink(missing_ok=True)


def apply() -> None:
    manifest, _state, items, rows, new_ids = validate_staging()
    all_ids = {item["pid"] for item in items}
    old_ids = all_ids - new_ids
    installed: list[Path] = []
    replaced: list[Path] = []
    try:
        for directory in PHOTO_DIRS:
            if not directory.is_dir() or common.file_ids(directory) != old_ids:
                raise ValueError(f"Existing photo set changed before apply in {directory}.")
            for pid in sorted(new_ids):
                source = WEBP_DIR / f"{pid}.webp"
                target = directory / source.name
                if target.exists():
                    raise ValueError(f"Refusing to overwrite an existing photo: {target}.")
                atomic_copy(source, target)
                installed.append(target)

        for relative in OUTPUT_TARGETS:
            target = ROOT / relative
            atomic_copy(OUTPUT_DIR / relative, target)
            replaced.append(target)

        final = json.loads((ROOT / "catalog/catalog_items.json").read_text(encoding="utf-8"))
        final_items = final.get("items", [])
        final_rows = [item["row"] for item in final_items]
        if final_rows != rows or len(final_items) != EXPECTED_BASE_ITEM_COUNT + EXPECTED_NEW_ITEM_COUNT:
            raise ValueError("Post-apply catalog count or row mismatch.")
        if json.loads((ROOT / "app-native/assets/catalog.json").read_text(encoding="utf-8")) != final_rows:
            raise ValueError("Post-apply Android catalog differs from canonical rows.")
        if final.get(WEBP_HASH_KEY) != manifest.get(WEBP_HASH_KEY):
            raise ValueError("Post-apply WebP inventory differs from staged manifest.")
        common.validate_webp_hashes(PHOTO_DIRS, final[WEBP_HASH_KEY], all_ids)
        builder.validate_source_membership(final_items)
        for path in (ROOT / "index.html", ROOT / "site/index.html"):
            if common.read_json_assignment(path, "const CATALOG=") != final_rows:
                raise ValueError(f"Post-apply embedded catalog mismatch in {path}.")
        for rel in (Path("photos/meta.json"), Path("photos/colors.json"), Path("photos/new_items.json")):
            data = json.loads((ROOT / rel).read_text(encoding="utf-8"))
            if len(data) != len(final_items):
                raise ValueError(f"Post-apply metadata count mismatch in {rel}.")
        for name in ("meta.json", "colors.json", "new_items.json"):
            if (ROOT / "photos" / name).read_bytes() != (ROOT / "site/photos" / name).read_bytes():
                raise ValueError(f"Post-apply root/site {name} differs.")
    except Exception:
        rollback(replaced, installed)
        raise

    shutil.rmtree(STAGING)
    print(f"Applied Y2K: +{EXPECTED_NEW_ITEM_COUNT} cards; catalog now has {len(items)}.")
    print(f"Y2K source-only cards: {EXPECTED_NEW_ITEM_COUNT}; source images: {SOURCE_FILE_COUNT}; manual near-duplicate merges: 0; excluded items: 0.")
    print("Canonical, web, site and Android source catalogs/assets synchronized.")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    prepare_parser = commands.add_parser("prepare", help="Validate and stage Y2K.zip without modifying active files")
    prepare_parser.add_argument("--archive", type=Path,
                                default=ROOT.parent / "google_drive" / ARCHIVE_NAME)
    commands.add_parser("apply", help="Apply the validated append-only Y2K update")
    args = parser.parse_args()
    if args.command == "prepare":
        prepare(args.archive)
    else:
        apply()


if __name__ == "__main__":
    main()
