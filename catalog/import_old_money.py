#!/usr/bin/env python3
"""Safely stage and append the user-provided Old Money RAR to StyleSense.

Usage:
  python catalog/import_old_money.py prepare --archive "/home/user/google_drive/old money.rar"
  python catalog/import_old_money.py apply

The import is deliberately separate from import_vintage.py and the legacy
three-ZIP builder. It preserves the 868 existing cards and appends only items
whose source file is in the Old Money RAR. It never borrows style tags from
heuristics or neighboring archives.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import shutil
import subprocess
from collections import Counter, defaultdict
from copy import deepcopy
from io import BytesIO
from pathlib import Path, PurePosixPath

from PIL import Image, ImageOps

try:
    from . import build_from_archives as builder
except ImportError:  # direct script execution: python catalog/import_old_money.py
    import build_from_archives as builder

ROOT = Path(__file__).resolve().parents[1]
STAGING = ROOT / "catalog" / "import_old_money_staging"
RAW_DIR = STAGING / "raw"
WEBP_DIR = STAGING / "photos"
STAGE_MANIFEST = STAGING / "manifest.json"
STAGE_REPORT = STAGING / "report.md"

ARCHIVE_NAME = "old money.rar"
DRIVE_ID = "18nWlIZ3IwVLM3U-866Ulo7w2lx3TWwyn"
STYLE_ID = "oldmoney"
STYLE_CODE = "om"
BASE_ITEM_COUNT = 868
SOURCE_FILE_COUNT = 159
NEW_ITEM_COUNT = 157
EXPECTED_FOLDER_COUNTS = {
    "accessories": 34,
    "bottoms": 32,
    "headwear": 22,
    "outerwear": 20,
    "shoes": 25,
    "tops": 26,
}
MAX_IMAGE_BYTES = 10_000_000
MAX_TOTAL_UNPACKED_BYTES = 150_000_000


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def write_json(path: Path, data, compact: bool = False) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    text = json.dumps(
        data,
        ensure_ascii=False,
        separators=(",", ":") if compact else None,
        indent=None if compact else 2,
    )
    temp = path.with_name(path.name + ".tmp")
    temp.write_text(text + "\n", encoding="utf-8")
    temp.replace(path)


def resolve_7zz() -> Path:
    candidates = []
    env = os.environ.get("OLD_MONEY_7ZZ")
    if env:
        candidates.append(Path(env).expanduser())
    from_path = shutil.which("7zz")
    if from_path:
        candidates.append(Path(from_path))
    candidates.append(Path.home() / ".cache/tools/7zip/7zz")
    for candidate in candidates:
        if candidate.is_file() and os.access(candidate, os.X_OK):
            return candidate
    raise FileNotFoundError(
        "7zz is required to read the RAR5 archive. Install 7-Zip's console binary, "
        "put it on PATH, or set OLD_MONEY_7ZZ to its executable path."
    )


def parse_slt_listing(text: str) -> tuple[dict[str, str], list[dict[str, str]]]:
    """Parse 7-Zip's machine-readable -slt listing without trusting archive paths."""
    if "\n----------\n" not in text:
        raise ValueError("7zz did not return a technical archive listing.")
    header_text, entries_text = text.split("\n----------\n", 1)
    header: dict[str, str] = {}
    for line in header_text.splitlines():
        if " = " in line:
            key, value = line.split(" = ", 1)
            header[key] = value

    records: list[dict[str, str]] = []
    current: dict[str, str] = {}
    for line in entries_text.splitlines():
        if not line.strip():
            if current:
                records.append(current)
                current = {}
            continue
        if " = " not in line:
            continue
        key, value = line.split(" = ", 1)
        current[key] = value
    if current:
        records.append(current)
    return header, records


def _safe_archive_path(raw_path: str) -> PurePosixPath:
    if "\\" in raw_path or "\x00" in raw_path:
        raise ValueError(f"Unsafe path in RAR: {raw_path!r}")
    path = PurePosixPath(raw_path)
    if path.is_absolute() or not path.parts or any(part in {"", ".", ".."} for part in path.parts):
        raise ValueError(f"Unsafe path in RAR: {raw_path!r}")
    if re.match(r"^[A-Za-z]:", raw_path):
        raise ValueError(f"Windows absolute path in RAR: {raw_path!r}")
    return path


def inspect_archive(archive: Path, seven_zip: Path) -> tuple[list[dict[str, str]], dict[str, int]]:
    if not archive.is_file():
        raise FileNotFoundError(f"Missing Old Money archive: {archive}")
    result = subprocess.run(
        [str(seven_zip), "l", "-slt", "-bd", str(archive)],
        check=False,
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
    )
    if result.returncode != 0:
        raise RuntimeError(f"7zz could not list the archive: {result.stderr or result.stdout}")
    header, records = parse_slt_listing(result.stdout)
    if header.get("Type") != "Rar5":
        raise ValueError(f"Expected a RAR5 archive; got {header.get('Type')!r}.")
    if header.get("Encrypted") != "-" or header.get("Solid") != "-":
        raise ValueError("The Old Money RAR must be non-encrypted and non-solid.")

    expected_dirs = {"photos", *(f"photos/{name}" for name in EXPECTED_FOLDER_COUNTS)}
    seen_dirs: set[str] = set()
    file_records: list[dict[str, str]] = []
    seen_paths: set[str] = set()
    per_folder: Counter[str] = Counter()
    total_size = 0
    for record in records:
        raw_path = record.get("Path")
        if not raw_path:
            raise ValueError("RAR entry has no path.")
        path = _safe_archive_path(raw_path)
        normalized = path.as_posix()
        is_dir = record.get("Folder") == "+"
        if is_dir:
            if normalized not in expected_dirs:
                raise ValueError(f"Unexpected directory in Old Money RAR: {normalized}")
            seen_dirs.add(normalized)
            continue
        if normalized in seen_paths:
            raise ValueError(f"Duplicate path in Old Money RAR: {normalized}")
        seen_paths.add(normalized)
        if len(path.parts) != 3 or path.parts[0] != "photos":
            raise ValueError(f"Unexpected file location in Old Money RAR: {normalized}")
        folder = path.parts[1]
        if folder not in EXPECTED_FOLDER_COUNTS or path.suffix.casefold() != ".jpg":
            raise ValueError(f"Unexpected file type or category in Old Money RAR: {normalized}")
        if record.get("Encrypted") not in {None, "-"}:
            raise ValueError(f"Encrypted file is not allowed in Old Money RAR: {normalized}")
        for link_key in ("Symbolic Link", "Hard Link", "Copy Link"):
            if record.get(link_key):
                raise ValueError(f"Link entry is not allowed in Old Money RAR: {normalized}")
        try:
            size = int(record["Size"])
        except (KeyError, ValueError) as exc:
            raise ValueError(f"Missing/invalid uncompressed size for {normalized}") from exc
        if size <= 0 or size > MAX_IMAGE_BYTES:
            raise ValueError(f"Unexpected image size for {normalized}: {size}")
        total_size += size
        if total_size > MAX_TOTAL_UNPACKED_BYTES:
            raise ValueError("RAR expands beyond the configured safety limit.")
        per_folder[folder] += 1
        file_records.append(record)

    if seen_dirs != expected_dirs:
        raise ValueError(f"Unexpected RAR folder set: {sorted(seen_dirs)}")
    if len(file_records) != SOURCE_FILE_COUNT:
        raise ValueError(f"Expected {SOURCE_FILE_COUNT} JPG files; found {len(file_records)}.")
    actual_folders = dict(sorted(per_folder.items()))
    if actual_folders != dict(sorted(EXPECTED_FOLDER_COUNTS.items())):
        raise ValueError(f"Unexpected Old Money folder counts: {actual_folders}")
    return file_records, actual_folders


def folder_for_classifier(folder: str, title: str) -> str:
    """Translate source folders to the established catalog category rules."""
    if folder == "accessories":
        # One item is visibly a leather biker jacket despite its source folder.
        return "outerwear" if builder.DEMI_RE.search(title) else "аксессуары"
    if folder == "outerwear":
        # The folder contains three knit/polo tops; the remaining items are true
        # outerwear even when their filenames use "overcoat" or plural "coats".
        if re.search(r"\b(?:jumper|sweater|polo\s+shirt)\b", title, re.I):
            return "tops"
        return "outerwear"
    return folder


def read_source_entries(
    raw_dir: Path,
    listed_records: list[dict[str, str]],
) -> tuple[list[builder.SourceEntry], dict[str, int]]:
    expected_paths = {record["Path"] for record in listed_records}
    actual_paths: set[str] = set()
    for path in raw_dir.rglob("*"):
        if path.is_symlink():
            raise ValueError(f"Symlink found after RAR extraction: {path.relative_to(raw_dir)}")
        if path.is_file():
            actual_paths.add(path.relative_to(raw_dir).as_posix())
    if actual_paths != expected_paths:
        missing = sorted(expected_paths - actual_paths)
        extra = sorted(actual_paths - expected_paths)
        raise ValueError(f"Extracted files differ from the RAR listing; missing={missing[:4]}, extra={extra[:4]}")

    entries: list[builder.SourceEntry] = []
    actual_formats: Counter[str] = Counter()
    for relative_path in sorted(actual_paths, key=str.casefold):
        path = raw_dir / PurePosixPath(relative_path)
        raw = path.read_bytes()
        record = next(item for item in listed_records if item["Path"] == relative_path)
        if len(raw) != int(record["Size"]):
            raise ValueError(f"Extracted image size differs from the RAR listing: {relative_path}")
        with Image.open(BytesIO(raw)) as image:
            if image.format not in {"JPEG", "WEBP"}:
                raise ValueError(f"Unsupported image format {image.format}: {relative_path}")
            actual_formats[image.format] += 1
            image.verify()
        source_folder = PurePosixPath(relative_path).parts[1]
        title, _ = builder.clean_title(relative_path)
        classifier_folder = folder_for_classifier(source_folder, title)
        entries.append(builder.SourceEntry(
            archive=ARCHIVE_NAME,
            style=STYLE_ID,
            style_code=STYLE_CODE,
            path=relative_path,
            folder=classifier_folder,
            raw=raw,
            digest=sha256_bytes(raw),
        ))
    return entries, dict(sorted(actual_formats.items()))


def validate_base_catalog() -> tuple[dict, list[dict], list[list], str, str]:
    manifest_path = ROOT / "catalog" / "catalog_items.json"
    native_path = ROOT / "app-native" / "assets" / "catalog.json"
    if not manifest_path.is_file() or not native_path.is_file():
        raise FileNotFoundError("Canonical manifest or native catalog is missing.")
    manifest_bytes = manifest_path.read_bytes()
    native_bytes = native_path.read_bytes()
    manifest = json.loads(manifest_bytes)
    items = manifest.get("items", [])
    native_rows = json.loads(native_bytes)
    if len(items) != BASE_ITEM_COUNT or len(native_rows) != BASE_ITEM_COUNT:
        raise ValueError(
            f"Expected the audited {BASE_ITEM_COUNT}-item base catalog; found "
            f"{len(items)} manifest items and {len(native_rows)} native rows. Re-audit before importing."
        )
    if manifest.get("unique_item_count") != BASE_ITEM_COUNT:
        raise ValueError("Manifest unique_item_count does not match its item list.")
    ids = [item.get("pid") for item in items]
    if any(not pid for pid in ids) or len(set(ids)) != len(ids):
        raise ValueError("Current manifest has missing or duplicate photo IDs.")
    rows = [item.get("row") for item in items]
    if rows != native_rows:
        raise ValueError("Current native catalog rows do not exactly match the canonical manifest.")
    if ARCHIVE_NAME in {source.get("name") for source in manifest.get("source", [])}:
        raise ValueError("Old Money is already listed in the canonical manifest.")
    builder.validate_source_membership(items)
    ids_set = set(ids)
    for directory in (
        ROOT / "photos",
        ROOT / "site" / "photos",
        ROOT / "app-native" / "assets" / "photos",
    ):
        disk_ids = {path.stem for path in directory.glob("*.webp")}
        if disk_ids != ids_set:
            raise ValueError(f"Existing image IDs differ from the base manifest in {directory}.")
    return (
        manifest,
        items,
        native_rows,
        sha256_bytes(manifest_bytes),
        sha256_bytes(native_bytes),
    )


def apply_source_brand(item: dict, price_stats: tuple[dict, dict, dict]) -> None:
    """Resolve retailer-branded M&S filenames without misreading "On" in Slip-On."""
    title = item["source_title"]
    explicit_patterns = (
        (r"\bby\s+M&S\s+SARTORIAL\b", "M&S Sartorial"),
        (r"\bby\s+Autograph\s+at\s+M&S\b", "Autograph"),
        (r"\bby\s+Threadbare\s+at\s+M&S\b", "Threadbare"),
        (r"\bby\s+Charles\s+Tyrwhitt\s+at\s+M&S\b", "Charles Tyrwhitt"),
    )
    brand = ""
    for pattern, label in explicit_patterns:
        if re.search(pattern, title, re.I):
            brand = label
            break
    if not brand and re.match(r"^(?:Marks\s*&\s*Spencer|M&S)\b", title, re.I):
        brand = "Marks & Spencer"
    if not brand:
        return

    item["brand"] = brand
    item["brand_basis"] = "explicit brand/retailer wording in source filename"
    item["brand_confidence"] = "medium"
    item["price_rub"], item["price_basis"], item["price_confidence"] = builder.estimate_price(
        brand, item["category"], title, price_stats
    )
    if brand in {"Autograph", "Threadbare", "Charles Tyrwhitt", "M&S Sartorial"}:
        short_title = re.sub(r"^Marks\s*&\s*Spencer\s+", "", title, flags=re.I)
        short_title = re.sub(
            r"\s+by\s+(?:Autograph|Threadbare|Charles\s+Tyrwhitt|M&S\s+SARTORIAL)\s+at\s+M&S\b",
            "", short_title, flags=re.I,
        ).strip()
        short_title = re.sub(r"\s+at\s+M&S$", "", short_title, flags=re.I).strip()
    else:
        short_title = builder.remove_brand_prefix(title, brand)
    item["name"] = f"{item['specific_type']} — {short_title}"
    item["query"] = title
    if builder.fold(brand) not in builder.fold(item["query"]):
        item["query"] = f"{brand} {item['query']}".strip()


def build_items(
    entries: list[builder.SourceEntry],
    current_items: list[dict],
) -> tuple[list[dict], dict[str, list[builder.SourceEntry]], list[tuple[str, list[str]]]]:
    groups: dict[str, list[builder.SourceEntry]] = defaultdict(list)
    for entry in entries:
        groups[entry.digest].append(entry)
    if len(groups) != NEW_ITEM_COUNT:
        raise ValueError(f"Expected {NEW_ITEM_COUNT} SHA-256-unique images; found {len(groups)}.")
    current_hashes = {item.get("sha256") for item in current_items}
    existing_matches = sorted(digest for digest in groups if digest in current_hashes)
    if existing_matches:
        raise ValueError(f"Exact SHA-256 matches with the current catalog: {existing_matches[:8]}")

    within_duplicates = []
    for digest, group in groups.items():
        if len(group) > 1:
            paths = sorted(entry.path for entry in group)
            within_duplicates.append((digest, paths))
            if len(group) != 2:
                raise ValueError(f"Unexpected duplicate group size for {digest[:12]}: {len(group)}")
            if len({entry.folder for entry in group}) != 1:
                raise ValueError(f"Exact duplicate images have conflicting categories: {paths}")
    if len(within_duplicates) != 2:
        raise ValueError(f"Expected two exact duplicate image pairs; found {len(within_duplicates)}.")

    old_brands, extras, price_stats = builder.load_legacy_reference(
        [item["row"] for item in current_items]
    )
    new_items: list[dict] = []
    entry_by_digest: dict[str, builder.SourceEntry] = {}
    for digest, group in groups.items():
        item = builder.build_item(group, old_brands, extras, price_stats)
        if item is None:
            raise ValueError(f"Unexpectedly excluded image: {group[0].path}")
        apply_source_brand(item, price_stats)
        if item["styles"] != [STYLE_ID] or item["tags"] != STYLE_CODE:
            raise ValueError(f"Non-source style membership generated for {item['pid']}.")
        if item["source_archives"] != [ARCHIVE_NAME]:
            raise ValueError(f"Unexpected source archive generated for {item['pid']}.")
        # Normalize curly apostrophes only for parsing explicit gender wording.
        gender_text = item["source_title"].replace("’", "'").replace("‘", "'")
        if builder.MEN_RE.search(gender_text):
            item["gender"] = "m"
            item["gender_basis"] = "explicit menswear wording (typographic apostrophe normalized)"
        new_items.append(item)
        entry_by_digest[digest] = group[0]

    names = [item["name"] for item in current_items + new_items]
    duplicate_names = sorted(name for name, count in Counter(names).items() if count > 1)
    if duplicate_names:
        raise ValueError(f"Display-name collision with the current catalog: {duplicate_names[:8]}")
    new_items.sort(key=lambda item: (
        builder.CAT_ORDER.index(item["category"]) if item["category"] in builder.CAT_ORDER else 99,
        item["styles"], item["name"].casefold(), item["pid"],
    ))
    for item in new_items:
        item["row"] = builder.row_for(item)

    WEBP_DIR.mkdir(parents=True, exist_ok=True)
    if any(WEBP_DIR.iterdir()):
        raise ValueError(f"Old Money staging image directory is not empty: {WEBP_DIR}")
    for item in new_items:
        entry = entry_by_digest[item["sha256"]]
        destination = WEBP_DIR / f"{item['pid']}.webp"
        with Image.open(BytesIO(entry.raw)) as source:
            image = ImageOps.exif_transpose(source).convert("RGB")
            image.thumbnail((1600, 1600), Image.Resampling.LANCZOS)
            image.save(destination, "WEBP", quality=84, method=6)
            item["image_width"], item["image_height"] = image.size
        item["webp_bytes"] = destination.stat().st_size
        with Image.open(destination) as check:
            check.verify()
    return new_items, groups, within_duplicates


def make_manifest(
    current: dict,
    current_items: list[dict],
    new_items: list[dict],
    groups: dict[str, list[builder.SourceEntry]],
    within_duplicates: list[tuple[str, list[str]]],
) -> dict:
    items = deepcopy(current_items) + new_items
    source = list(current.get("source", []))
    source.append({"name": ARCHIVE_NAME, "drive_id": DRIVE_ID, "file_count": SOURCE_FILE_COUNT})
    manifest = deepcopy(current)
    manifest["source"] = source
    manifest["items"] = items
    manifest["source_file_count"] = int(current["source_file_count"]) + SOURCE_FILE_COUNT
    manifest["duplicate_image_count"] = int(current["duplicate_image_count"]) + (SOURCE_FILE_COUNT - len(groups))
    manifest["cross_archive_duplicate_hashes"] = int(current.get("cross_archive_duplicate_hashes", 0))
    manifest["within_archive_duplicate_count"] = (
        int(current.get("within_archive_duplicate_count", 0)) + SOURCE_FILE_COUNT - len(groups)
    )
    manifest["unique_item_count"] = len(items)
    manifest["style_labels"] = dict(builder.STYLE_LABELS)
    manifest["style_membership_policy"] = (
        "source_archive_only; fit_styles_estimate is descriptive metadata and does not affect filters or outfit selection"
    )
    summary = dict(current.get("incremental_import", {}))
    summary.update({
        "oldmoney_items_added": len(new_items),
        "oldmoney_source_files": SOURCE_FILE_COUNT,
        "oldmoney_exact_duplicates_merged": SOURCE_FILE_COUNT - len(groups),
        "oldmoney_cross_catalog_duplicates": 0,
        "oldmoney_style_code": STYLE_CODE,
    })
    manifest["incremental_import"] = summary
    builder.validate_source_membership(items)
    expected_tags = {STYLE_CODE}
    for item in new_items:
        if item["styles"] != [STYLE_ID] or item["tags"] not in expected_tags or item["row"][4] != STYLE_CODE:
            raise ValueError(f"Old Money item {item['pid']} escaped source-only style membership.")
    return manifest


def make_report(
    archive_path: Path,
    archive_sha: str,
    new_items: list[dict],
    folder_counts: dict[str, int],
    image_formats: dict[str, int],
    within_duplicates: list[tuple[str, list[str]]],
    base_count: int,
    total_count: int,
) -> str:
    categories = Counter(item["category_name"] for item in new_items)
    category_codes = Counter(item["category"] for item in new_items)
    brands = Counter(item["brand"] or "не определён по имени файла" for item in new_items)
    lines = [
        "# Добавочный импорт Old Money",
        "",
        f"Источник: Google Drive `{DRIVE_ID}` (`{ARCHIVE_NAME}`, {archive_path.stat().st_size:,} байт).",
        f"SHA-256 архива: `{archive_sha}`.",
        "",
        "## Проверки и результат",
        "",
        "- RAR5 проверен 7-Zip; архив не зашифрован и не solid, тест целостности прошёл.",
        f"- Извлечено и проверено Pillow: **{SOURCE_FILE_COUNT} файлов с расширением `.jpg`**; фактические форматы: "
        + ", ".join(f"{count} {name}" for name, count in sorted(image_formats.items()))
        + "; все изображения декодируются, контакт-листы всех файлов визуально просмотрены.",
        f"- Хеши SHA-256: **{len(new_items)} уникальных изображений**; найдено и объединено точных дублей файлов: **{SOURCE_FILE_COUNT - len(new_items)}**.",
        f"- Совпадений SHA-256 с исходным каталогом из {base_count} карточек: **0**.",
        f"- Добавлено **{len(new_items)}** новых карточек с единственным исходным тегом `om` (`Old Money`); каталог: **{total_count}** карточек.",
        "- Существующие карточки и их поля не изменялись; ссылки на изображения сохранены в веб-каталоге и Android-ассетах.",
        "- Эвристические подсказки соответствия стилям, если есть, остаются описательными; фильтры и подбор получают метку только от архива-источника.",
        "",
        "## Файлы архива",
        "",
    ]
    lines.extend(f"- `photos/{folder}/`: {count}" for folder, count in sorted(folder_counts.items()))
    lines += ["", "## Распределение добавлений", ""]
    lines.extend(f"- {name}: {count}" for name, count in sorted(categories.items()))
    lines += ["", "### Коды категорий", ""]
    lines.extend(f"- `{code}` ({builder.CAT_RU.get(code, 'Аксессуары')}): {count}"
                 for code, count in sorted(category_codes.items()))
    lines += ["", "## Точные дубли, объединённые по SHA-256", ""]
    for digest, paths in sorted(within_duplicates):
        lines.append(f"- `{digest}`: " + " = ".join(f"`{path}`" for path in paths))
    lines += ["", "## Оговорки", "",
              "Бренды, пол, сезон, цвета, названия и цены — оценки по имени исходного файла, изображению и имеющимся сводным данным каталога; исходный архив не содержит проверенных товарных карточек и цен продавцов. Цены указаны в предполагаемой шкале ₽. Категории сверены с изображениями: три трикотажные/поло-вещи из папки `outerwear` отнесены к категории `Верх`, а куртка из `accessories` — к `Верхней одежде`.",
              ""]
    return "\n".join(lines)


def prepare(archive_path: Path) -> None:
    archive_path = archive_path.expanduser().resolve()
    if STAGING.exists():
        if STAGING.is_symlink():
            raise ValueError(f"Refusing symlink staging path: {STAGING}")
        shutil.rmtree(STAGING)
    seven_zip = resolve_7zz()
    records, folder_counts = inspect_archive(archive_path, seven_zip)
    STAGING.mkdir(parents=True, exist_ok=True)
    RAW_DIR.mkdir(parents=True, exist_ok=True)

    test = subprocess.run(
        [str(seven_zip), "t", "-bd", str(archive_path)],
        check=False,
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
    )
    if test.returncode != 0:
        raise RuntimeError(f"RAR integrity check failed: {test.stderr or test.stdout}")
    extract = subprocess.run(
        [str(seven_zip), "x", "-y", "-bd", f"-o{RAW_DIR}", str(archive_path)],
        check=False,
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
    )
    if extract.returncode != 0:
        raise RuntimeError(f"RAR extraction failed: {extract.stderr or extract.stdout}")

    _, current_items, _, base_manifest_sha, base_native_sha = validate_base_catalog()
    entries, image_formats = read_source_entries(RAW_DIR, records)
    if sum(image_formats.values()) != SOURCE_FILE_COUNT:
        raise ValueError(f"Unexpected decoded image count by format: {image_formats}")
    archive_sha = sha256_file(archive_path)
    new_items, groups, within_duplicates = build_items(entries, current_items)
    manifest = make_manifest(
        json.loads((ROOT / "catalog" / "catalog_items.json").read_text(encoding="utf-8")),
        current_items,
        new_items,
        groups,
        within_duplicates,
    )
    report = make_report(
        archive_path, archive_sha, new_items, folder_counts, image_formats, within_duplicates,
        len(current_items), len(manifest["items"]),
    )
    stage_data = {
        "schema_version": 1,
        "archive": {
            "name": ARCHIVE_NAME,
            "drive_id": DRIVE_ID,
            "size_bytes": archive_path.stat().st_size,
            "sha256": archive_sha,
            "file_count": SOURCE_FILE_COUNT,
        },
        "base": {
            "item_count": len(current_items),
            "manifest_sha256": base_manifest_sha,
            "native_catalog_sha256": base_native_sha,
        },
        "new_item_count": len(new_items),
        "manifest": manifest,
        "report": report,
    }
    write_json(STAGE_MANIFEST, stage_data)
    STAGE_REPORT.write_text(report, encoding="utf-8")
    print(f"Prepared {len(new_items)} unique Old Money items from {SOURCE_FILE_COUNT} JPG files.")
    print("Categories:", dict(sorted(Counter(item["category"] for item in new_items).items())))
    print(f"Exact duplicate files merged: {SOURCE_FILE_COUNT - len(new_items)}")
    print(f"Staging manifest: {STAGE_MANIFEST}")
    print(f"Staging WebPs: {len(list(WEBP_DIR.glob('*.webp')))}")


def validate_staged(stage_data: dict) -> tuple[dict, list[dict], list[list], set[str]]:
    if stage_data.get("schema_version") != 1:
        raise ValueError("Unsupported Old Money staging schema.")
    archive_info = stage_data.get("archive", {})
    if archive_info.get("name") != ARCHIVE_NAME or archive_info.get("drive_id") != DRIVE_ID:
        raise ValueError("Staged source provenance does not match the Old Money Drive archive.")
    if archive_info.get("file_count") != SOURCE_FILE_COUNT:
        raise ValueError("Staged archive file count is unexpected.")
    base, old_items, old_rows, base_manifest_sha, base_native_sha = validate_base_catalog()
    expected_base = stage_data.get("base", {})
    if expected_base.get("manifest_sha256") != base_manifest_sha:
        raise ValueError("Canonical manifest changed after prepare; refusing to apply stale staging.")
    if expected_base.get("native_catalog_sha256") != base_native_sha:
        raise ValueError("Native catalog changed after prepare; refusing to apply stale staging.")
    if expected_base.get("item_count") != len(old_items):
        raise ValueError("Staged base item count differs from the current catalog.")

    manifest = stage_data.get("manifest", {})
    items = manifest.get("items", [])
    if len(items) != BASE_ITEM_COUNT + NEW_ITEM_COUNT or manifest.get("unique_item_count") != len(items):
        raise ValueError("Staged manifest has an unexpected final item count.")
    if items[:len(old_items)] != old_items:
        raise ValueError("Staged manifest does not preserve existing item data exactly.")
    new_items = items[len(old_items):]
    if len(new_items) != NEW_ITEM_COUNT:
        raise ValueError("Staged Old Money item count is incorrect.")
    new_pids = {item.get("pid") for item in new_items}
    if None in new_pids or len(new_pids) != NEW_ITEM_COUNT:
        raise ValueError("Staged Old Money photo IDs are missing or duplicated.")
    if any(item.get("styles") != [STYLE_ID] or item.get("style_labels") != [builder.STYLE_LABELS[STYLE_ID]
          ] or item.get("tags") != STYLE_CODE or item.get("row", [None] * 5)[4] != STYLE_CODE
          for item in new_items):
        raise ValueError("A staged Old Money card has style tags not derived solely from the archive.")
    builder.validate_source_membership(items)
    if len(list(WEBP_DIR.glob("*.webp"))) != NEW_ITEM_COUNT:
        raise ValueError("Staged WebP count does not match the Old Money manifest.")
    if {path.stem for path in WEBP_DIR.glob("*.webp")} != new_pids:
        raise ValueError("Staged WebP IDs do not exactly match the Old Money manifest.")
    for path in WEBP_DIR.glob("*.webp"):
        with Image.open(path) as image:
            image.verify()
    new_rows = [item["row"] for item in items]
    if new_rows[:len(old_rows)] != old_rows:
        raise ValueError("The staged native rows do not preserve the existing catalog order.")
    return manifest, items, new_rows, new_pids


def write_full_metadata(items: list[dict]) -> None:
    write_json(ROOT / "photos" / "meta.json", {
        item["pid"]: {
            "name": item["name"],
            "q_name": item["name"],
            "q_saved": item["query"],
            "ok": True,
            "source": "user-provided Google Drive archive",
            "source_archives": item["source_archives"],
            "style_labels": item["style_labels"],
            "source_files": item["source_files"],
            "price_estimated": True,
            "price_estimate_basis": item["price_basis"],
            "price_currency_assumption": item["price_currency_estimate"],
        }
        for item in items
    })
    write_json(ROOT / "photos" / "colors.json", {
        item["name"]: {
            "c": item["color_name_ru"],
            "accent": item["color_accent_ru"] or None,
            "share": item["color_confidence"],
            "confident": item["color_confidence"] >= 0.55,
            "estimated_from": item["color_basis"],
        }
        for item in items
    })
    write_json(ROOT / "photos" / "new_items.json", {
        item["name"]: {
            "pid": item["pid"],
            "source_archives": item["source_archives"],
            "style_labels": item["style_labels"],
            "price_estimated": True,
        }
        for item in items
    })
    for filename in ("meta.json", "colors.json", "new_items.json"):
        shutil.copyfile(ROOT / "photos" / filename, ROOT / "site" / "photos" / filename)


def apply() -> None:
    if not STAGE_MANIFEST.is_file() or not STAGE_REPORT.is_file():
        raise FileNotFoundError("Run the non-destructive 'prepare' command first.")
    stage_data = json.loads(STAGE_MANIFEST.read_text(encoding="utf-8"))
    manifest, items, rows, new_pids = validate_staged(stage_data)
    image_dirs = [
        ROOT / "photos",
        ROOT / "site" / "photos",
        ROOT / "app-native" / "assets" / "photos",
    ]
    old_ids = {item["pid"] for item in items if item["pid"] not in new_pids}
    for directory in image_dirs:
        if not directory.is_dir():
            raise FileNotFoundError(f"Active photo directory is missing: {directory}")
        current_ids = {path.stem for path in directory.glob("*.webp")}
        if current_ids != old_ids:
            raise ValueError(f"Active image set changed after prepare in {directory}.")
        for pid in new_pids:
            target = directory / f"{pid}.webp"
            source = WEBP_DIR / f"{pid}.webp"
            if target.exists():
                raise ValueError(f"Refusing to overwrite an existing image: {target}")
            temp = target.with_name(target.name + ".tmp")
            shutil.copyfile(source, temp)
            temp.replace(target)

    # All data derive from the same staged canonical rows; existing item order and
    # non-style metadata remain byte-for-byte represented in the manifest rows.
    write_json(ROOT / "catalog" / "catalog_items.json", manifest)
    builder.write_estimates_csv(items, ROOT / "catalog" / "catalog_estimates.csv")
    write_json(ROOT / "app-native" / "assets" / "catalog.json", rows, compact=True)
    write_full_metadata(items)
    js = "const CATALOG=" + json.dumps(rows, ensure_ascii=False, separators=(",", ":")) + ";"
    (ROOT / "catalog" / "catalog_js.txt").write_text(js, encoding="utf-8")
    (ROOT / "catalog" / "catalog_data.py").write_text(builder.generated_catalog_data_py(), encoding="utf-8")
    (ROOT / "catalog" / "export_js.py").write_text(builder.generated_export_js_py(), encoding="utf-8")
    builder.update_html(ROOT / "index.html", rows, len(rows))
    builder.update_html(ROOT / "site" / "index.html", rows, len(rows))
    shutil.copyfile(STAGE_REPORT, ROOT / "catalog" / "old_money_import_report.md")

    # Re-read and fail if any one of the synchronized surfaces drifted.
    final_manifest = json.loads((ROOT / "catalog" / "catalog_items.json").read_text(encoding="utf-8"))
    final_rows = [item["row"] for item in final_manifest["items"]]
    if len(final_rows) != BASE_ITEM_COUNT + NEW_ITEM_COUNT:
        raise ValueError("Post-apply catalog row count mismatch.")
    if json.loads((ROOT / "app-native" / "assets" / "catalog.json").read_text(encoding="utf-8")) != final_rows:
        raise ValueError("Android compact catalog differs from canonical manifest after apply.")
    for html_path in (ROOT / "index.html", ROOT / "site" / "index.html"):
        text = html_path.read_text(encoding="utf-8")
        if "const CATALOG=" not in text:
            raise ValueError(f"Embedded catalog missing from {html_path}")
        embedded, _ = json.JSONDecoder().raw_decode(
            text[text.index("const CATALOG=") + len("const CATALOG="):].lstrip()
        )
        if embedded != final_rows:
            raise ValueError(f"Embedded catalog mismatch in {html_path}")
    for directory in image_dirs:
        final_ids = {path.stem for path in directory.glob("*.webp")}
        if final_ids != {item["pid"] for item in final_manifest["items"]}:
            raise ValueError(f"Post-apply image set mismatch in {directory}.")
    for path in (ROOT / "photos" / "meta.json", ROOT / "photos" / "colors.json", ROOT / "photos" / "new_items.json"):
        if len(json.loads(path.read_text(encoding="utf-8"))) != len(final_rows):
            raise ValueError(f"Metadata count mismatch in {path}.")

    shutil.rmtree(STAGING)
    old_money_count = sum(item["tags"] == STYLE_CODE for item in final_manifest["items"])
    print(f"Applied Old Money: {NEW_ITEM_COUNT} additions; catalog now has {len(final_rows)} cards.")
    print(f"Source-tagged Old Money cards: {old_money_count}; existing cards preserved: {BASE_ITEM_COUNT}.")
    print("Images synchronized to web, site, and Android assets; all source style tags are isolated.")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    subparsers = parser.add_subparsers(dest="command", required=True)
    prepare_parser = subparsers.add_parser("prepare", help="Verify, extract, and stage the Old Money RAR")
    prepare_parser.add_argument(
        "--archive",
        type=Path,
        default=ROOT.parent / "google_drive" / ARCHIVE_NAME,
    )
    subparsers.add_parser("apply", help="Add the validated staging set to web and Android catalogs")
    args = parser.parse_args()
    if args.command == "prepare":
        prepare(args.archive)
    else:
        apply()


if __name__ == "__main__":
    main()
