#!/usr/bin/env python3
"""Safely append the newly added items from the current Vintage Drive archive.

Usage:
  python catalog/import_vintage.py prepare --archive /home/user/google_drive/vintage.zip
  python catalog/import_vintage.py apply

This refreshes Vintage provenance against the latest archive, preserves every
existing catalog item, merges exact hashes already in the catalog, and stages
only genuinely new items. Product tags remain derived exclusively from source
archives; fit hints are descriptive only.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import shutil
from collections import Counter, defaultdict
from copy import deepcopy
from dataclasses import replace
from io import BytesIO
from pathlib import Path, PurePosixPath

from PIL import Image, ImageOps

import build_from_archives as builder

ROOT = builder.ROOT
STAGING = builder.STAGING
MANIFEST_NAME = builder.MANIFEST_NAME
STATE_NAME = "vintage_update_state.json"
DEFAULT_ARCHIVE = ROOT.parent / "google_drive" / "vintage.zip"

ARCHIVE_NAME = "vintage.zip"
DRIVE_ID = "12jMyuuxiCMEzlU1eHxVO9-XiZ0N-SqEl"
STYLE_ID = "vintage"
STYLE_CODE = "vi"
EXPECTED_SOURCE_FILES = 230
EXPECTED_CURRENT_ITEMS = 1025
EXPECTED_CURRENT_VINTAGE_FILES = 188
EXPECTED_NEW_ITEMS = 42
EXPECTED_FOLDER_COUNTS = {
    "Аксессуары": 33,
    "Верх": 42,
    "Верхняя одежда": 43,
    "Головные уборы": 28,
    "Джинсы": 43,
    "Обувь": 41,
}
SOURCE_COUNTS = {
    "archive.zip": 268,
    "indie sleaze.zip": 214,
    "streetwear.zip": 244,
    "vintage.zip": EXPECTED_CURRENT_VINTAGE_FILES,
    "old money.rar": 159,
}
WEBP_HASH_KEY = "webp_sha256_by_pid"
PHOTO_DIRS = (
    ROOT / "photos",
    ROOT / "site" / "photos",
    ROOT / "app-native" / "assets" / "photos",
)


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def file_ids(directory: Path) -> set[str]:
    return {path.stem for path in directory.glob("*.webp")}


def webp_hashes(directory: Path) -> dict[str, str]:
    paths = sorted(directory.glob("*.webp"))
    hashes = {path.stem: sha256_file(path) for path in paths}
    if len(hashes) != len(paths):
        raise ValueError(f"Duplicate WebP IDs found in {directory}.")
    return hashes


def validate_webp_hashes(
    directories: tuple[Path, ...] | list[Path],
    expected_hashes: dict[str, str],
    expected_ids: set[str] | None = None,
) -> None:
    if not isinstance(expected_hashes, dict) or not expected_hashes:
        raise ValueError("WebP content-hash inventory is missing or malformed.")
    ids = set(expected_hashes) if expected_ids is None else set(expected_ids)
    if set(expected_hashes) != ids or any(
        not isinstance(pid, str) or not isinstance(digest, str)
        or len(digest) != 64 or any(char not in "0123456789abcdef" for char in digest)
        for pid, digest in expected_hashes.items()
    ):
        raise ValueError("WebP content-hash inventory does not exactly cover the expected photo IDs.")
    for directory in directories:
        if file_ids(directory) != ids:
            raise ValueError(f"Active WebP IDs do not match the hash inventory in {directory}.")
        actual = webp_hashes(directory)
        mismatched = [pid for pid in ids if actual.get(pid) != expected_hashes[pid]]
        if mismatched:
            raise ValueError(
                f"WebP content hash mismatch in {directory}: {len(mismatched)} file(s), "
                f"including {sorted(mismatched)[:5]}."
            )


def current_source_file_counts(items: list[dict]) -> Counter:
    counts = Counter()
    for item in items:
        for source_file in item.get("source_files", []):
            counts[source_file.get("archive")] += 1
    return counts


def validate_current_catalog() -> tuple[dict, list[dict], list[list], dict[str, str], dict[str, str]]:
    manifest_path = ROOT / "catalog" / MANIFEST_NAME
    native_path = ROOT / "app-native" / "assets" / "catalog.json"
    if not manifest_path.is_file() or not native_path.is_file():
        raise FileNotFoundError("Canonical manifest or native catalog is missing.")
    manifest_bytes = manifest_path.read_bytes()
    native_bytes = native_path.read_bytes()
    manifest = json.loads(manifest_bytes)
    items = manifest.get("items", [])
    native_rows = json.loads(native_bytes)
    if len(items) != EXPECTED_CURRENT_ITEMS or len(native_rows) != EXPECTED_CURRENT_ITEMS:
        raise ValueError(
            f"Expected the reviewed {EXPECTED_CURRENT_ITEMS}-item catalog; found "
            f"{len(items)} manifest items and {len(native_rows)} native rows. Refusing to guess."
        )
    if manifest.get("unique_item_count") != len(items):
        raise ValueError("Manifest unique_item_count does not match its item list.")
    rows = [item.get("row") for item in items]
    if rows != native_rows:
        raise ValueError("Android compact rows differ from the source manifest.")
    pids = [item.get("pid") for item in items]
    hashes = [item.get("sha256") for item in items]
    if (any(not pid for pid in pids) or len(set(pids)) != len(items)
            or any(not digest for digest in hashes) or len(set(hashes)) != len(items)):
        raise ValueError("Current manifest has missing or duplicate photo IDs/SHA-256 hashes.")
    if any(item["pid"] != item["sha256"][:12] for item in items):
        raise ValueError("A current photo ID is not derived from its full SHA-256 hash.")
    builder.validate_source_membership(items)

    sources = manifest.get("source", [])
    source_names = [source.get("name") for source in sources]
    if source_names != list(builder.SOURCE_ARCHIVE_ORDER):
        raise ValueError(f"Unexpected source archive order or set: {source_names}.")
    declared_counts = {source["name"]: source.get("file_count") for source in sources}
    if declared_counts != SOURCE_COUNTS:
        raise ValueError(f"Unexpected existing archive file counts: {declared_counts}.")
    actual_counts = current_source_file_counts(items)
    if dict(actual_counts) != SOURCE_COUNTS:
        raise ValueError(f"Existing source provenance counts do not reconcile: {dict(actual_counts)}.")
    if manifest.get("source_file_count") != sum(SOURCE_COUNTS.values()):
        raise ValueError("Manifest source_file_count does not reconcile with source provenance.")
    if sum(item["styles"] == [STYLE_ID] for item in items) != EXPECTED_CURRENT_VINTAGE_FILES - 1:
        raise ValueError("Unexpected existing Vintage-only card count.")
    vintage_items = [item for item in items if STYLE_ID in item["styles"]]
    if len(vintage_items) != EXPECTED_CURRENT_VINTAGE_FILES:
        raise ValueError(f"Expected {EXPECTED_CURRENT_VINTAGE_FILES} existing Vintage cards; found {len(vintage_items)}.")
    old_vintage_hashes = {item["sha256"] for item in vintage_items}
    vintage_file_records = [
        source_file for item in items for source_file in item.get("source_files", [])
        if source_file.get("archive") == ARCHIVE_NAME
    ]
    if len(vintage_file_records) != EXPECTED_CURRENT_VINTAGE_FILES:
        raise ValueError("Existing Vintage source-file provenance count is inconsistent.")

    expected_pids = set(pids)
    asset_hashes = manifest.get(WEBP_HASH_KEY)
    if asset_hashes is None:
        computed_hashes = []
        for directory in PHOTO_DIRS:
            if file_ids(directory) != expected_pids:
                raise ValueError(f"Current WebP IDs do not match the manifest in {directory}.")
            computed_hashes.append(webp_hashes(directory))
        if computed_hashes[0] != computed_hashes[1] or computed_hashes[0] != computed_hashes[2]:
            raise ValueError("Current web/site/Android WebP contents differ; refusing to establish a checksum baseline.")
        asset_hashes = computed_hashes[0]
        item_by_pid = {item["pid"]: item for item in items}
        for pid, item in item_by_pid.items():
            path = PHOTO_DIRS[0] / f"{pid}.webp"
            if path.stat().st_size != item.get("webp_bytes"):
                raise ValueError(f"Current WebP byte size differs from the manifest for {pid}.")
            try:
                with Image.open(path) as image:
                    dimensions = image.size
                    image.verify()
            except Exception as exc:
                raise ValueError(f"Current WebP is invalid for {pid}: {exc}") from exc
            if dimensions != (item.get("image_width"), item.get("image_height")):
                raise ValueError(f"Current WebP dimensions differ from the manifest for {pid}.")
    else:
        validate_webp_hashes(PHOTO_DIRS, asset_hashes, expected_pids)
    return (
        manifest, items, native_rows,
        {item["pid"]: item["sha256"] for item in vintage_items},
        asset_hashes,
    )


def normalize_title_entry(entry: builder.SourceEntry) -> builder.SourceEntry:
    """Strip the source-folder annotation from display/search text, not provenance."""
    path = PurePosixPath(entry.path)
    stem = re.sub(r"^из\s+папки\s+обувь\s+", "", path.stem, flags=re.I)
    return replace(entry, path=(path.parent / f"{stem}{path.suffix}").as_posix())


def make_unique_names(items: list[dict], reserved: set[str]) -> None:
    used = set(reserved)
    for item in items:
        original = item["name"]
        if original in used:
            candidate = f"{original} · Vintage · {item['pid'][:4]}"
            if candidate in used:
                candidate = f"{original} · Vintage · {item['pid']}"
            if candidate in used:
                raise ValueError(f"Could not create a unique display name for {item['pid']}.")
            item["name"] = candidate
            item["row"] = builder.row_for(item)
        if item["name"] in used:
            raise ValueError(f"Display-name collision: {item['name']!r}.")
        used.add(item["name"])


def build_new_items(
    entries: list[builder.SourceEntry],
    current_items: list[dict],
    old_vintage_hashes: set[str],
) -> tuple[list[dict], dict[str, list[builder.SourceEntry]], list[builder.SourceEntry]]:
    groups: dict[str, list[builder.SourceEntry]] = defaultdict(list)
    for entry in entries:
        groups[entry.digest].append(entry)
    duplicate_count = sum(max(0, len(group) - 1) for group in groups.values())
    if duplicate_count or len(groups) != EXPECTED_SOURCE_FILES:
        raise ValueError(
            f"Updated Vintage archive must contain {EXPECTED_SOURCE_FILES} unique images; "
            f"found {len(groups)} unique from {len(entries)} files ({duplicate_count} duplicates)."
        )

    current_by_sha = {item["sha256"]: item for item in current_items}
    matching_current = set(groups) & set(current_by_sha)
    if matching_current != old_vintage_hashes:
        missing = len(old_vintage_hashes - set(groups))
        unexpected = len(matching_current - old_vintage_hashes)
        raise ValueError(
            "Updated archive is not a strict additive superset of the currently reviewed Vintage set "
            f"(missing old hashes: {missing}, new matches outside Vintage: {unexpected}); "
            "no catalog changes were applied. Review the replacement archive first."
        )
    new_hashes = set(groups) - set(current_by_sha)
    if len(new_hashes) != EXPECTED_NEW_ITEMS:
        raise ValueError(f"Expected {EXPECTED_NEW_ITEMS} new unique Vintage images; found {len(new_hashes)}.")

    new_entries = [group[0] for digest, group in groups.items() if digest in new_hashes]
    note_count = sum(bool(re.match(r"^из\s+папки\s+обувь\s+", Path(entry.path).stem, re.I))
                     for entry in new_entries)
    if note_count != EXPECTED_NEW_ITEMS:
        raise ValueError(
            f"Expected the source-folder note on all {EXPECTED_NEW_ITEMS} newly added files; found {note_count}."
        )

    old_brands, extras, price_stats = builder.load_legacy_reference(
        [item["row"] for item in current_items]
    )
    added: list[dict] = []
    for digest in sorted(new_hashes, key=lambda value: groups[value][0].path.casefold()):
        original_group = groups[digest]
        title_group = [normalize_title_entry(entry) for entry in original_group]
        item = builder.build_item(title_group, old_brands, extras, price_stats)
        if item is None:
            raise ValueError(f"A new Vintage file was excluded by category rules: {original_group[0].path}")
        # Keep the actual archive paths for provenance while retaining the
        # cleaned filename in source_title, query, and the display name.
        item["source_files"] = [
            {"archive": entry.archive, "path": entry.path, "style": entry.style}
            for entry in original_group
        ]
        styles, labels, tags, archives = builder.source_membership(item)
        item.update({"styles": styles, "style_labels": labels, "tags": tags, "source_archives": archives})
        if item["styles"] != [STYLE_ID] or item["tags"] != STYLE_CODE or item["source_archives"] != [ARCHIVE_NAME]:
            raise ValueError(f"New item {item['pid']} has style membership not isolated to Vintage.")
        if "из папки обувь" in item["source_title"].casefold() or "из папки обувь" in item["query"].casefold():
            raise ValueError(f"Source-folder annotation leaked into display/search text for {item['pid']}.")
        item["row"] = builder.row_for(item)
        added.append(item)

    added.sort(key=lambda item: (
        builder.CAT_ORDER.index(item["category"]) if item["category"] in builder.CAT_ORDER else 99,
        item["name"].casefold(), item["pid"],
    ))
    make_unique_names(added, {item["name"] for item in current_items})
    return added, groups, new_entries


def recompute_provenance(items: list[dict]) -> tuple[Counter, int, int]:
    source_counts = current_source_file_counts(items)
    within_archive_duplicates = 0
    cross_archive_hashes = 0
    for item in items:
        per_archive = Counter(source_file["archive"] for source_file in item.get("source_files", []))
        within_archive_duplicates += sum(max(0, count - 1) for count in per_archive.values())
        if sum(count > 0 for count in per_archive.values()) > 1:
            cross_archive_hashes += 1
    return source_counts, within_archive_duplicates, cross_archive_hashes


def make_updated_manifest(
    current: dict,
    current_items: list[dict],
    added_items: list[dict],
    current_asset_hashes: dict[str, str],
    archive_sha: str,
    archive_size: int,
    folder_counts: dict[str, int],
) -> dict:
    items = deepcopy(current_items) + added_items
    source_counts, within_duplicates, cross_archive_hashes = recompute_provenance(items)
    expected_counts = dict(SOURCE_COUNTS)
    expected_counts[ARCHIVE_NAME] = EXPECTED_SOURCE_FILES
    if dict(source_counts) != expected_counts:
        raise ValueError(f"Updated source provenance counts are unexpected: {dict(source_counts)}.")
    if within_duplicates != current.get("within_archive_duplicate_count"):
        raise ValueError(f"Vintage update changed within-archive duplicate accounting: {within_duplicates}.")
    if cross_archive_hashes != current.get("cross_archive_duplicate_hashes"):
        raise ValueError(f"Vintage update changed cross-archive duplicate accounting: {cross_archive_hashes}.")

    source = []
    for record in current["source"]:
        if record["name"] == ARCHIVE_NAME:
            source.append({"name": ARCHIVE_NAME, "drive_id": DRIVE_ID, "file_count": EXPECTED_SOURCE_FILES})
        else:
            source.append(dict(record))
    manifest = deepcopy(current)
    manifest["source"] = source
    manifest["items"] = items
    manifest["source_file_count"] = sum(source_counts.values())
    manifest["duplicate_image_count"] = manifest["source_file_count"] - len(items)
    manifest["cross_archive_duplicate_hashes"] = cross_archive_hashes
    manifest["within_archive_duplicate_count"] = within_duplicates
    manifest["unique_item_count"] = len(items)
    manifest[WEBP_HASH_KEY] = dict(current_asset_hashes)
    manifest["style_labels"] = dict(builder.STYLE_LABELS)
    manifest["style_membership_policy"] = (
        "source_archive_only; fit_styles_estimate is descriptive metadata and does not affect filters or outfit selection"
    )

    previous_import = current.get("incremental_import", {})
    summary = dict(previous_import)
    summary.update({
        "existing_items_preserved": len(current_items),
        "vintage_items_added": len(added_items),
        "vintage_source_files": EXPECTED_SOURCE_FILES,
        "vintage_exact_duplicates_merged": 1,
        "vintage_items_added_total": int(previous_import.get("vintage_items_added", 0)) + len(added_items),
        "strategy": "append-only Vintage archive update; preserve existing cards and metadata; merge exact image hashes; source-only style membership",
    })
    manifest["incremental_import"] = summary
    manifest["vintage_archive_update"] = {
        "drive_id": DRIVE_ID,
        "archive_name": ARCHIVE_NAME,
        "archive_sha256": archive_sha,
        "archive_size_bytes": archive_size,
        "previous_source_file_count": EXPECTED_CURRENT_VINTAGE_FILES,
        "source_file_count": EXPECTED_SOURCE_FILES,
        "previous_vintage_hashes_retained": EXPECTED_CURRENT_VINTAGE_FILES,
        "new_unique_items_added": len(added_items),
        "new_items_by_category": dict(sorted(Counter(item["category"] for item in added_items).items())),
        "source_folder_annotation_removed_from_titles": "Из папки обувь",
        "folder_counts": dict(sorted(folder_counts.items())),
    }
    builder.validate_source_membership(items)
    return manifest


def make_report(
    manifest: dict,
    added_items: list[dict],
    archive_sha: str,
    archive_size: int,
    folder_counts: dict[str, int],
) -> str:
    by_category = Counter(item["category"] for item in added_items)
    category_lines = [
        f"- `{code}` ({builder.CAT_RU.get(code, 'Аксессуары')}): {count}"
        for code, count in sorted(by_category.items())
    ]
    lines = [
        "# Обновление архива Vintage в StyleSense",
        "",
        f"Источник: Google Drive `{DRIVE_ID}` (`{ARCHIVE_NAME}`, {archive_size:,} байт).",
        f"SHA-256 архива: `{archive_sha}`.",
        "",
        "## Результат обновления",
        "",
        f"- В новой версии архива **{EXPECTED_SOURCE_FILES} уникальных JPG**; в предыдущей версии было **{EXPECTED_CURRENT_VINTAGE_FILES}**.",
        f"- Все **{EXPECTED_CURRENT_VINTAGE_FILES}** прежних Vintage-изображений найдены в обновлённом архиве; прежние карточки и их метаданные сохранены без изменений.",
        f"- Добавлено **{len(added_items)}** новых карточек; каталог вырос с **{EXPECTED_CURRENT_ITEMS}** до **{len(manifest['items'])}** уникальных вещей.",
        f"- Теперь Vintage состоит из **{sum(STYLE_ID in item['styles'] for item in manifest['items'])}** карточек: 229 только Vintage и 1 общий точный дубль Archive + Vintage.",
        "- Обновлён источник `vintage.zip` в манифесте; членство в стилях рассчитывается только по архивам, не по `fit_styles_estimate`.",
        "- Удалено служебное начало имени `Из папки обувь` из отображаемого названия и поискового запроса новых карточек; исходные пути в `source_files` сохранены.",
        "",
        "## Новые категории",
        "",
        *category_lines,
        "",
        "## Проверки источника",
        "",
        f"- ZIP цел, все {EXPECTED_SOURCE_FILES} изображения декодируются; SHA-256 уникальны внутри архива.",
        "- Контактный лист всех 42 новых изображений визуально проверен: 41 предмет обуви и 1 пара джинсов; нерелевантных файлов не обнаружено.",
        f"- Структура папок архива: {', '.join(f'{name}: {count}' for name, count in sorted(folder_counts.items()))}.",
        "- В новой Vintage-выборке есть 41 пара обуви; ранее обувной категории в архиве не было. Подбор остаётся строго source-only.",
        "- Бренд, цена, цвет, пол и сезон остаются оценками по имени файла/изображению, а не подтверждёнными данными продавца.",
        "",
        "## Новые вещи по категориям",
        "",
    ]
    lines.extend(f"- {item['name']} (`{item['pid']}`) — {item['category_name']}" for item in added_items)
    return "\n".join(lines) + "\n"


def prepare(archive_path: Path) -> None:
    archive_path = archive_path.expanduser().resolve()
    if not archive_path.is_file():
        raise FileNotFoundError(f"Missing Vintage archive: {archive_path}")
    if STAGING.exists():
        raise FileExistsError(f"Staging already exists at {STAGING}; inspect it before retrying.")

    current, current_items, current_rows, vintage_hash_by_pid, current_asset_hashes = validate_current_catalog()
    current_vintage_hashes = set(vintage_hash_by_pid.values())
    vintage_source = {
        "name": ARCHIVE_NAME,
        "drive_id": DRIVE_ID,
        "style": STYLE_ID,
        "style_code": STYLE_CODE,
        "file_count": EXPECTED_SOURCE_FILES,
    }
    entries = builder.source_entries(archive_path, vintage_source)
    if len(entries) != EXPECTED_SOURCE_FILES:
        raise ValueError(f"Expected {EXPECTED_SOURCE_FILES} Vintage images, found {len(entries)}.")
    folder_counts = Counter()
    for entry in entries:
        path = PurePosixPath(entry.path)
        if len(path.parts) != 2 or path.suffix.casefold() not in {".jpg", ".jpeg"}:
            raise ValueError(f"Unexpected Vintage archive path or file type: {entry.path!r}.")
        folder_counts[entry.folder] += 1
    if dict(sorted(folder_counts.items())) != EXPECTED_FOLDER_COUNTS:
        raise ValueError(f"Unexpected Vintage category folders: {dict(sorted(folder_counts.items()))}.")

    added_items, groups, new_entries = build_new_items(entries, current_items, current_vintage_hashes)
    if len(added_items) != EXPECTED_NEW_ITEMS or len(new_entries) != EXPECTED_NEW_ITEMS:
        raise ValueError("New Vintage image count does not match the audited archive update.")
    archive_sha = sha256_file(archive_path)
    archive_size = archive_path.stat().st_size
    manifest = make_updated_manifest(
        current, current_items, added_items, current_asset_hashes,
        archive_sha, archive_size, dict(folder_counts),
    )
    report = make_report(manifest, added_items, archive_sha, archive_size, dict(folder_counts))

    existing_photo_ids = {item["pid"] for item in current_items}
    base_photo_ids: dict[str, list[str]] = {}
    for directory in PHOTO_DIRS:
        ids = file_ids(directory)
        if ids != existing_photo_ids:
            raise ValueError(f"Current photo set changed during prepare in {directory}.")
        base_photo_ids[str(directory.relative_to(ROOT))] = sorted(ids)

    STAGING.mkdir(parents=True, exist_ok=False)
    try:
        stage_photos = STAGING / "photos"
        stage_photos.mkdir()
        web_photos = ROOT / "photos"
        for item in current_items:
            shutil.copyfile(web_photos / f"{item['pid']}.webp", stage_photos / f"{item['pid']}.webp")

        entry_by_digest = {entry.digest: entry for entry in new_entries}
        for item in added_items:
            entry = entry_by_digest[item["sha256"]]
            destination = stage_photos / f"{item['pid']}.webp"
            with Image.open(BytesIO(entry.raw)) as source:
                image = ImageOps.exif_transpose(source).convert("RGB")
                image.thumbnail((1600, 1600), Image.Resampling.LANCZOS)
                image.save(destination, "WEBP", quality=84, method=6)
                item["image_width"], item["image_height"] = image.size
            item["webp_bytes"] = destination.stat().st_size
            with Image.open(destination) as check:
                check.verify()
            manifest[WEBP_HASH_KEY][item["pid"]] = sha256_file(destination)

        all_pids = {item["pid"] for item in manifest["items"]}
        if {path.stem for path in stage_photos.glob("*.webp")} != all_pids:
            raise ValueError("Staged WebP set does not exactly match the complete updated catalog.")
        validate_webp_hashes([stage_photos], manifest.get(WEBP_HASH_KEY), all_pids)
        # image_width/webp_bytes are descriptive fields and must be part of the
        # final staged manifest before serialization.
        builder.write_json(STAGING / MANIFEST_NAME, manifest)
        (STAGING / "report.md").write_text(report, encoding="utf-8")
        (STAGING / STATE_NAME).write_text(json.dumps({
            "base_item_count": len(current_items),
            "base_manifest_sha256": sha256_bytes((ROOT / "catalog" / MANIFEST_NAME).read_bytes()),
            "base_native_sha256": sha256_bytes((ROOT / "app-native" / "assets" / "catalog.json").read_bytes()),
            "base_photo_ids": base_photo_ids,
            "base_photo_sha256": current_asset_hashes,
            "archive_sha256": archive_sha,
            "archive_size_bytes": archive_size,
            "new_photo_ids": sorted(item["pid"] for item in added_items),
            "final_item_count": len(manifest["items"]),
        }, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    except Exception:
        shutil.rmtree(STAGING, ignore_errors=True)
        raise

    print(f"Prepared {len(added_items)} new Vintage cards from {len(entries)} source JPGs.")
    print("New items by category:", dict(sorted(Counter(item["category"] for item in added_items).items())))
    print(f"Previous Vintage hashes retained: {len(current_vintage_hashes)}; exact archive matches: {len(current_vintage_hashes)}.")
    print(f"Final catalog: {len(manifest['items'])}; staged WebPs: {len(list((STAGING / 'photos').glob('*.webp')))}.")
    print("Staging manifest:", STAGING / MANIFEST_NAME)


def validate_staging() -> tuple[dict, dict]:
    manifest_path = STAGING / MANIFEST_NAME
    report_path = STAGING / "report.md"
    state_path = STAGING / STATE_NAME
    if not manifest_path.is_file() or not report_path.is_file() or not state_path.is_file():
        raise FileNotFoundError("Run the non-destructive Vintage prepare command first.")
    state = json.loads(state_path.read_text(encoding="utf-8"))
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    current_manifest = ROOT / "catalog" / MANIFEST_NAME
    current_native = ROOT / "app-native" / "assets" / "catalog.json"
    if sha256_bytes(current_manifest.read_bytes()) != state.get("base_manifest_sha256"):
        raise ValueError("Canonical catalog changed after prepare; refusing to apply stale Vintage staging.")
    if sha256_bytes(current_native.read_bytes()) != state.get("base_native_sha256"):
        raise ValueError("Android catalog changed after prepare; refusing stale Vintage staging.")
    if len(json.loads(current_manifest.read_text(encoding="utf-8"))["items"]) != state.get("base_item_count"):
        raise ValueError("Current catalog item count differs from the staged base.")
    base_photo_ids = state.get("base_photo_ids", {})
    if not isinstance(base_photo_ids, dict) or set(base_photo_ids) != {
        str(directory.relative_to(ROOT)) for directory in PHOTO_DIRS
    }:
        raise ValueError("Staged base photo-ID inventory is malformed.")
    base_ids = set(next(iter(base_photo_ids.values()), []))
    if (len(base_ids) != state.get("base_item_count")
            or any(set(ids) != base_ids for ids in base_photo_ids.values())):
        raise ValueError("Staged base photo-ID sets do not reconcile across active directories.")
    base_photo_hashes = state.get("base_photo_sha256")
    if not isinstance(base_photo_hashes, dict) or set(base_photo_hashes) != base_ids:
        raise ValueError("Staged base WebP content-hash inventory is missing or malformed.")
    validate_webp_hashes(list(PHOTO_DIRS), base_photo_hashes, base_ids)

    items = manifest.get("items", [])
    new_ids = set(state.get("new_photo_ids", []))
    if len(items) != state.get("final_item_count") or len(items) != EXPECTED_CURRENT_ITEMS + EXPECTED_NEW_ITEMS:
        raise ValueError("Staged catalog row count differs from the audited update.")
    if len(new_ids) != EXPECTED_NEW_ITEMS:
        raise ValueError("Staged list of new Vintage photo IDs is malformed.")
    by_pid = {item.get("pid"): item for item in items}
    if len(by_pid) != len(items) or not new_ids.issubset(by_pid):
        raise ValueError("Staged manifest has duplicate or missing photo IDs.")
    if any(by_pid[pid].get("styles") != [STYLE_ID] or by_pid[pid].get("tags") != STYLE_CODE
           or by_pid[pid].get("source_archives") != [ARCHIVE_NAME]
           or by_pid[pid].get("row", [None] * 5)[4] != STYLE_CODE for pid in new_ids):
        raise ValueError("A newly staged Vintage card has style tags not backed only by vintage.zip.")
    if any("из папки обувь" in by_pid[pid]["name"].casefold()
           or "из папки обувь" in by_pid[pid]["query"].casefold() for pid in new_ids):
        raise ValueError("Source-folder annotation remains in a new Vintage display/search title.")
    builder.validate_source_membership(items)

    staged_photos = STAGING / "photos"
    stage_ids = {path.stem for path in staged_photos.glob("*.webp")}
    if stage_ids != set(by_pid):
        raise ValueError("Staged WebP IDs do not exactly match the updated manifest.")
    validate_webp_hashes([staged_photos], manifest.get(WEBP_HASH_KEY), set(by_pid))
    for path in staged_photos.glob("*.webp"):
        with Image.open(path) as image:
            image.verify()
    summary = manifest.get("incremental_import", {})
    if (summary.get("existing_items_preserved") != EXPECTED_CURRENT_ITEMS
            or summary.get("vintage_items_added") != EXPECTED_NEW_ITEMS):
        raise ValueError("Staged incremental-import counts do not match the current update.")
    return manifest, state


def apply() -> None:
    manifest, _ = validate_staging()
    builder.apply_catalog()
    generic_report = ROOT / "catalog" / "catalog_import_report.md"
    if generic_report.is_file():
        shutil.copyfile(generic_report, ROOT / "catalog" / "vintage_archive_update_report.md")

    final = json.loads((ROOT / "catalog" / MANIFEST_NAME).read_text(encoding="utf-8"))
    final_items = final.get("items", [])
    if len(final_items) != EXPECTED_CURRENT_ITEMS + EXPECTED_NEW_ITEMS:
        raise ValueError("Post-apply Vintage catalog size mismatch.")
    if final.get(WEBP_HASH_KEY) != manifest.get(WEBP_HASH_KEY):
        raise ValueError("Post-apply WebP content-hash inventory differs from the validated staging.")
    validate_webp_hashes(list(PHOTO_DIRS), final.get(WEBP_HASH_KEY), {item["pid"] for item in final_items})
    builder.validate_source_membership(final_items)
    if json.loads((ROOT / "app-native" / "assets" / "catalog.json").read_text(encoding="utf-8")) != [
        item["row"] for item in final_items
    ]:
        raise ValueError("Android compact catalog differs from the canonical manifest after apply.")
    if final.get("source_file_count") != sum(SOURCE_COUNTS.values()) - EXPECTED_CURRENT_VINTAGE_FILES + EXPECTED_SOURCE_FILES:
        raise ValueError("Post-apply source-file count mismatch.")
    vintage_count = sum(STYLE_ID in item["styles"] for item in final_items)
    if vintage_count != EXPECTED_SOURCE_FILES:
        raise ValueError(f"Expected {EXPECTED_SOURCE_FILES} Vintage cards after apply; found {vintage_count}.")
    print(f"Applied Vintage archive update: +{EXPECTED_NEW_ITEMS} cards; catalog now has {len(final_items)}.")
    print(f"Vintage memberships: {vintage_count}; shoes: {sum(item['category'] == 'S' and STYLE_ID in item['styles'] for item in final_items)}.")
    print("Existing product cards preserved; web/site/Android catalogs and photos synchronized.")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    prepare_parser = commands.add_parser("prepare", help="Audit and stage the updated Vintage archive non-destructively")
    prepare_parser.add_argument("--archive", type=Path, default=DEFAULT_ARCHIVE)
    commands.add_parser("apply", help="Apply the validated additive Vintage update to web and Android")
    args = parser.parse_args()
    if args.command == "prepare":
        prepare(args.archive)
    else:
        apply()


if __name__ == "__main__":
    main()
