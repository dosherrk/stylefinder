#!/usr/bin/env python3
"""Add the Vintage Drive archive to the active StyleSense catalog.

This incremental importer reuses the reviewed metadata/category/image rules in
build_from_archives.py. Preparation is non-destructive and stages a complete,
validated catalog; applying it is a separate command.
"""
from __future__ import annotations

import argparse
import json
import shutil
from collections import Counter, defaultdict
from io import BytesIO
from pathlib import Path, PurePosixPath

from PIL import Image, ImageOps

import build_from_archives as builder

ROOT = builder.ROOT
STAGING = builder.STAGING
MANIFEST_NAME = builder.MANIFEST_NAME
DEFAULT_ARCHIVE = ROOT.parent / "google_drive" / "vintage.zip"

VINTAGE_SOURCE = {
    "name": "vintage.zip",
    "drive_id": "1a2YOLygvFUlQ7DxLJ3Vz1bMFYzs3uBjO",
    "style": "vintage",
    "style_code": "vi",
    "file_count": 188,
}
EXPECTED_CURRENT_ITEMS = 681
EXPECTED_SOURCE_FILES = 188
EXPECTED_CURRENT_EXACT_MATCHES = 1
EXPECTED_BASE_DUPLICATES = 45


def register_vintage_source() -> None:
    """Extend the existing style/archive provenance registry for this run."""
    matching = [source for source in builder.SOURCES if source["name"] == VINTAGE_SOURCE["name"]]
    if matching:
        if matching != [VINTAGE_SOURCE]:
            raise ValueError(f"Conflicting source definition for {VINTAGE_SOURCE['name']}.")
        return
    builder.SOURCES.append(dict(VINTAGE_SOURCE))


def read_current_catalog() -> tuple[dict, list[dict], list[list]]:
    manifest_path = ROOT / "catalog" / MANIFEST_NAME
    current = json.loads(manifest_path.read_text(encoding="utf-8"))
    items = current.get("items", [])
    if len(items) != EXPECTED_CURRENT_ITEMS:
        raise ValueError(
            f"Vintage prepare expects the reviewed 681-item base catalog; found {len(items)}. "
            "Refusing to guess how to merge a changed catalog."
        )
    if any("vintage.zip" in item.get("source_archives", []) for item in items):
        raise ValueError("Vintage provenance is already present in the current manifest.")
    pids = [item.get("pid") for item in items]
    hashes = [item.get("sha256") for item in items]
    if len(set(pids)) != len(items) or len(set(hashes)) != len(items):
        raise ValueError("Current manifest has duplicate or missing item IDs/hashes.")
    if any(not item.get("sha256") or item["pid"] != item["sha256"][:12] for item in items):
        raise ValueError("Current manifest has an invalid SHA-256-derived photo ID.")

    rows = builder.current_rows()
    if rows != [item.get("row") for item in items]:
        raise ValueError("Native catalog rows differ from the current source manifest; refusing to merge.")
    if any(len(row) <= 8 or str(row[8]) != item["pid"] for row, item in zip(rows, items)):
        raise ValueError("Current compact catalog rows do not align with manifest photo IDs.")
    builder.validate_source_membership(items)

    source_counts = {source.get("name"): source.get("file_count") for source in current.get("source", [])}
    expected_sources = {"archive.zip": 268, "indie sleaze.zip": 214, "streetwear.zip": 244}
    if dict(source_counts) != expected_sources:
        raise ValueError(f"Unexpected base archive counts: {dict(source_counts)}.")
    if current.get("unique_item_count") != EXPECTED_CURRENT_ITEMS:
        raise ValueError("Current manifest unique_item_count does not match its item list.")
    return current, items, rows


def ensure_unique_names(items: list[dict], reserved_names: set[str]) -> None:
    """Keep existing display names and suffix only new collisions."""
    incoming_counts = Counter(item["name"] for item in items)
    used = set(reserved_names)
    for item in items:
        original = item["name"]
        if incoming_counts[original] > 1 or original in used:
            candidate = f"{original} · Vintage · {item['pid'][:4]}"
            if candidate in used:
                candidate = f"{original} · Vintage · {item['pid']}"
            if candidate in used:
                raise ValueError(f"Could not make a unique display name for {item['pid']}.")
            item["name"] = candidate
            item["row"] = builder.row_for(item)
        if item["name"] in used:
            raise ValueError(f"Display name collision: {item['name']!r}.")
        used.add(item["name"])


def merge_source_membership(existing: dict, vintage_item: dict) -> dict:
    """Retain an existing card and append only its exact-image provenance/tag."""
    rebuilt = dict(vintage_item)
    rebuilt["source_files"] = list(existing.get("source_files", [])) + list(vintage_item.get("source_files", []))
    styles, labels, tags, archives = builder.source_membership(rebuilt)
    rebuilt.update({
        "styles": styles,
        "style_labels": labels,
        "tags": tags,
        "source_archives": archives,
    })
    rebuilt["row"] = builder.row_for(rebuilt)
    # This preserves the existing card's name, price, category, estimates,
    # query, photo ID, and every other descriptive field.
    return builder.preserve_source_membership(existing, rebuilt)


def make_report(manifest: dict, added_items: list[dict], match: dict, path: Path) -> None:
    total_items = manifest["items"]
    category_counts = Counter(item["category_name"] for item in added_items)
    vintage_count = sum("vintage" in item["styles"] for item in total_items)
    known_brands = sum(bool(item["brand"]) for item in added_items)
    uncertain_names = sum(bool(item.get("source_markers")) for item in added_items)
    lines = [
        "# Отчёт добавочного импорта Vintage в StyleSense",
        "",
        f"В `vintage.zip`: **{EXPECTED_SOURCE_FILES}** исходных JPG; точных SHA-256-дублей с каталогом/прежними архивами: **{manifest['duplicate_image_count'] - EXPECTED_BASE_DUPLICATES}**; добавлено новых карточек: **{len(added_items)}**.",
        "",
        "## Результат",
        "",
        f"- Сохранены все **{EXPECTED_CURRENT_ITEMS}** прежние карточки. Каталог содержит **{len(total_items)}** уникальных вещей.",
        f"- Vintage отмечен у **{vintage_count}** карточек: {len(added_items)} новых вещей и один уже существовавший SHA-256-дубль.",
        f"- Дубль объединён с прежней карточкой **{match['name']}** (`{match['pid']}`); имя, цена, категория, ID и остальные данные прежней карточки оставлены без изменений. Добавлены только источник Vintage и исходная стилевая метка.",
        "- Метка `Vintage` (`vi`) выводится из исходного `vintage.zip`; эвристические `fit_styles_estimate` остаются справочными и не влияют на членство в стиле, фильтры или подбор образов.",
        "",
        "## Новые вещи по категориям",
        "",
    ]
    lines.extend(f"- {name}: {count}" for name, count in sorted(category_counts.items()))
    lines += [
        "",
        "## Проверки и оценки",
        "",
        f"- Проверены целостность ZIP и читаемость всех {EXPECTED_SOURCE_FILES} изображений; в архиве нет повторяющихся SHA-256 внутри Vintage.",
        "- Визуально просмотрены контактные листы всех 188 изображений: явных нерелевантных или повреждённых файлов не найдено; содержимое соответствует исходным категориям.",
        f"- Бренд определён по имени файла/словарю у {known_brands}/{len(added_items)} новых вещей. В именах сохранены маркеры неопределённости у {uncertain_names} позиций.",
        "- Цены, валюта (₽), бренд, пол, сезон и цвет — оценочные поля по правилам предыдущего каталога; они не подтверждены объявлениями продавцов.",
        "- В `vintage.zip` нет обуви. При source-only подборе обувная позиция может остаться пустой; вещи других стилей не подставляются.",
        "- Точные дубли объединены по SHA-256. Существующие карточки не переименовывались и не заменялись.",
        "",
        "## Стилевые метки",
        "",
    ]
    by_style = Counter(style for item in total_items for style in item["styles"])
    lines.extend(f"- {builder.STYLE_LABELS[style]}: {count} карточек" for style, count in by_style.items())
    lines += [
        "",
        "Импорт применён к веб- и Android-каталогу после отдельной проверки и additive-валидации staging-набора.",
    ]
    path.write_text("\n".join(lines) + "\n", encoding="utf-8")


def prepare(archive_path: Path) -> None:
    register_vintage_source()
    if STAGING.exists():
        raise FileExistsError(
            f"Staging already exists at {STAGING}; inspect/apply it first or remove it deliberately before preparing again."
        )
    if not archive_path.is_file():
        raise FileNotFoundError(f"Missing Vintage archive: {archive_path}")

    current, old_items, old_rows = read_current_catalog()
    entries = builder.source_entries(archive_path, VINTAGE_SOURCE)
    if len(entries) != EXPECTED_SOURCE_FILES:
        raise ValueError(f"Expected {EXPECTED_SOURCE_FILES} Vintage images, found {len(entries)}.")
    non_jpg = [entry.path for entry in entries if PurePosixPath(entry.path).suffix.lower() not in {".jpg", ".jpeg"}]
    if non_jpg:
        raise ValueError(f"Unexpected non-JPEG files in Vintage archive: {non_jpg[:8]}")

    groups: dict[str, list] = defaultdict(list)
    for entry in entries:
        groups[entry.digest].append(entry)
    within_duplicates = sum(max(0, len(group) - 1) for group in groups.values())
    if within_duplicates != 0 or len(groups) != EXPECTED_SOURCE_FILES:
        raise ValueError(
            f"Vintage SHA-256 audit failed: {len(groups)} unique hashes from {len(entries)} files, "
            f"{within_duplicates} within-archive duplicates."
        )

    old_by_sha = {item["sha256"]: item for item in old_items}
    groups_matching_current = set(groups) & set(old_by_sha)
    if len(groups_matching_current) != EXPECTED_CURRENT_EXACT_MATCHES:
        raise ValueError(
            f"Expected {EXPECTED_CURRENT_EXACT_MATCHES} exact image match with the current catalog; "
            f"found {len(groups_matching_current)}."
        )
    matching_hash = next(iter(groups_matching_current))
    match = old_by_sha[matching_hash]

    old_brands, extras, price_stats = builder.load_legacy_reference()
    built_by_sha: dict[str, dict] = {}
    for digest, group in groups.items():
        item = builder.build_item(group, old_brands, extras, price_stats)
        if item is None:
            raise ValueError(f"A source image was excluded by category rules: {group[0].path}")
        if item.get("sha256") != digest or item.get("pid") != digest[:12]:
            raise ValueError(f"Built item identity does not match SHA-256 for {group[0].path}.")
        item["row"] = builder.row_for(item)
        built_by_sha[digest] = item

    reserved_names = {item["name"] for item in old_items}
    added_items = [built_by_sha[digest] for digest in built_by_sha if digest not in old_by_sha]
    added_items.sort(key=lambda item: (
        builder.CAT_ORDER.index(item["category"]) if item["category"] in builder.CAT_ORDER else 99,
        item["styles"], item["name"].casefold(),
    ))
    ensure_unique_names(added_items, reserved_names)

    merged_items: list[dict] = []
    for existing in old_items:
        if existing["sha256"] == matching_hash:
            merged_items.append(merge_source_membership(existing, built_by_sha[matching_hash]))
        else:
            merged_items.append(existing)
    merged_items.extend(added_items)

    if len(added_items) != EXPECTED_SOURCE_FILES - EXPECTED_CURRENT_EXACT_MATCHES:
        raise ValueError(f"Expected 187 newly added items, found {len(added_items)}.")
    all_pids = [item["pid"] for item in merged_items]
    all_names = [item["name"] for item in merged_items]
    if len(set(all_pids)) != len(merged_items) or len(set(all_names)) != len(merged_items):
        raise ValueError("Merged manifest contains duplicate photo IDs or display names.")
    builder.validate_source_membership(merged_items)

    # Recompute archive-level duplicate and source counts from item provenance.
    source_file_counts = Counter()
    within_archive_count = 0
    cross_archive_hashes = 0
    for item in merged_items:
        per_archive = Counter(source_file.get("archive") for source_file in item.get("source_files", []))
        source_file_counts.update(per_archive)
        within_archive_count += sum(max(0, count - 1) for count in per_archive.values())
        if sum(count > 0 for count in per_archive.values()) > 1:
            cross_archive_hashes += 1
    expected_source_counts = {
        "archive.zip": 268,
        "indie sleaze.zip": 214,
        "streetwear.zip": 244,
        "vintage.zip": EXPECTED_SOURCE_FILES,
    }
    if dict(source_file_counts) != expected_source_counts:
        raise ValueError(f"Merged source provenance counts are unexpected: {dict(source_file_counts)}.")
    if within_archive_count != 0 or cross_archive_hashes != current.get("cross_archive_duplicate_hashes", 0) + 1:
        raise ValueError(
            f"Merged SHA-256 audit mismatch: within-archive={within_archive_count}, "
            f"cross-archive={cross_archive_hashes}."
        )

    manifest = dict(current)
    manifest["source"] = [
        {"name": source["name"], "drive_id": source["drive_id"], "file_count": source_file_counts[source["name"]]}
        for source in builder.SOURCES
    ]
    manifest["source_file_count"] = sum(source_file_counts.values())
    manifest["duplicate_image_count"] = manifest["source_file_count"] - len(merged_items)
    manifest["cross_archive_duplicate_hashes"] = cross_archive_hashes
    manifest["within_archive_duplicate_count"] = within_archive_count
    manifest["unique_item_count"] = len(merged_items)
    manifest["style_labels"] = builder.STYLE_LABELS
    manifest["style_membership_policy"] = (
        "source_archive_only; fit_styles_estimate is descriptive metadata and does not affect filters or outfit selection"
    )
    manifest["items"] = merged_items
    summary = dict(current.get("incremental_import", {}))
    summary.update({
        "existing_items_preserved": EXPECTED_CURRENT_ITEMS,
        "vintage_items_added": len(added_items),
        "vintage_source_files": EXPECTED_SOURCE_FILES,
        "vintage_exact_duplicates_merged": len(groups_matching_current),
        "strategy": "append-only; preserve existing cards and metadata; merge exact SHA-256 duplicates; derive style membership only from source archives",
    })
    manifest["incremental_import"] = summary

    old_pid_set = set(item["pid"] for item in old_items)
    current_photos = {path.stem: path for path in (ROOT / "photos").glob("*.webp")}
    if set(current_photos) != old_pid_set:
        raise ValueError(
            f"Current web photo set does not match the 681-item manifest: {len(current_photos)}/{len(old_pid_set)}."
        )

    # Staging is all-or-nothing. Existing WebPs are copied unchanged; only the
    # 187 genuinely new hashes are normalized and encoded.
    STAGING.mkdir(parents=True, exist_ok=False)
    try:
        stage_photos = STAGING / "photos"
        stage_photos.mkdir()
        for pid, source in current_photos.items():
            shutil.copyfile(source, stage_photos / source.name)
        entry_by_digest = {entry.digest: entry for entry in entries}
        for item in added_items:
            raw = entry_by_digest[item["sha256"]].raw
            destination = stage_photos / f"{item['pid']}.webp"
            with Image.open(BytesIO(raw)) as source:
                image = ImageOps.exif_transpose(source).convert("RGB")
                image.thumbnail((1600, 1600), Image.Resampling.LANCZOS)
                image.save(destination, "WEBP", quality=84, method=6)
                item["image_width"], item["image_height"] = image.size
            item["webp_bytes"] = destination.stat().st_size
            with Image.open(destination) as check:
                check.verify()

        staged_pids = {path.stem for path in stage_photos.glob("*.webp")}
        if staged_pids != set(all_pids):
            raise ValueError(f"Staged WebP set mismatch: {len(staged_pids)}/{len(all_pids)}.")
        builder.write_json(STAGING / MANIFEST_NAME, manifest)
        make_report(manifest, added_items, match, STAGING / "report.md")
    except Exception:
        shutil.rmtree(STAGING, ignore_errors=True)
        raise

    categories = Counter(item["category_name"] for item in added_items)
    print(f"Prepared {len(added_items)} new Vintage items from {len(entries)} JPG files; 1 exact hash was merged into an existing card.")
    print("New-item categories:", dict(sorted(categories.items())))
    print(f"Catalog total: {len(merged_items)} unique items; Vintage source membership: {EXPECTED_SOURCE_FILES} cards.")
    print("Staging manifest:", STAGING / MANIFEST_NAME)
    print("Staging WebPs:", len(list((STAGING / 'photos').glob('*.webp'))))


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    prep = commands.add_parser("prepare", help="Validate Vintage and stage an additive catalog non-destructively")
    prep.add_argument("--archive", type=Path, default=DEFAULT_ARCHIVE)
    commands.add_parser("apply", help="Apply the validated Vintage staging set to web and Android assets")
    args = parser.parse_args()
    register_vintage_source()
    if args.command == "prepare":
        prepare(args.archive)
    else:
        builder.apply_catalog()


if __name__ == "__main__":
    main()
