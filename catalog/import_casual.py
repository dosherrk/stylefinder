#!/usr/bin/env python3
"""Safely append the user-provided Casual RAR to the canonical StyleSense catalog.

Usage:
  python catalog/import_casual.py prepare --archive /home/user/google_drive/Casual.rar
  python catalog/import_casual.py apply

Prepare validates and stages the archive without changing active project files.
Apply is append-only: it preserves all existing product records and installs
only the source-isolated Casual additions plus synchronized catalog outputs.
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
except ImportError:  # direct script execution: python catalog/import_casual.py
    import build_from_archives as builder

ROOT = builder.ROOT
STAGING = ROOT / "catalog" / "import_casual_staging"
RAW_DIR = STAGING / "raw"
WEBP_DIR = STAGING / "photos"
OUTPUT_DIR = STAGING / "output"
BACKUP_DIR = STAGING / "base_files"
MANIFEST_PATH = STAGING / "manifest.json"
STATE_PATH = STAGING / "state.json"
REPORT_PATH = STAGING / "report.md"

ARCHIVE_NAME = "Casual.rar"
DRIVE_ID = "1W-GbMfjwfJmPFhJge6ZN_DgwCXeooh6M"
STYLE_ID = "casual"
STYLE_CODE = "ca"
SOURCE_FILE_COUNT = 240
NEW_ITEM_COUNT = 238
EXCLUDED_FILE_COUNT = 2
EXPECTED_BASE_ITEM_COUNT = 1067
MAX_IMAGE_BYTES = 10_000_000
MAX_TOTAL_UNPACKED_BYTES = 150_000_000
WEBP_HASH_KEY = "webp_sha256_by_pid"

EXPECTED_FOLDER_COUNTS = {
    "аксессуары": 40,
    "верх": 40,
    "головные уборы": 40,
    "обувь": 40,
    "самый верх": 40,
    "штаны": 40,
}
EXPECTED_ITEM_CATEGORY_COUNTS = {
    "B": 40, "F": 4, "G": 9, "H": 40, "J": 2, "O": 40,
    "P": 2, "R": 4, "S": 40, "T": 40, "X": 12, "Y": 5,
}
EXPECTED_EXCLUDED_PATHS = {
    "Casual/CASUAL_200/аксессуары/16 - Norse Projects Bykle Neps Wool Rib Sock.jpg",
    "Casual/CASUAL_200/аксессуары/19 - Stan Ray Field Sock (Khaki - Gold).jpg",
}
BASE_SOURCE_COUNTS = {
    "archive.zip": 268,
    "indie sleaze.zip": 214,
    "streetwear.zip": 244,
    "vintage.zip": 230,
    "old money.rar": 159,
}
BASE_STYLE_COUNTS = {
    "archive": 268,
    "indie": 214,
    "streetwear": 244,
    "vintage": 230,
    "oldmoney": 157,
}
BASE_SOURCE_FILE_COUNT = 1115
BASE_DUPLICATE_IMAGE_COUNT = 48
BASE_CROSS_ARCHIVE_DUPLICATES = 46
BASE_WITHIN_ARCHIVE_DUPLICATES = 2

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
    Path("catalog/casual_import_report.md"),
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


def safe_archive_path(raw_path: str) -> PurePosixPath:
    if "\\" in raw_path or "\x00" in raw_path:
        raise ValueError(f"Unsafe path in Casual RAR: {raw_path!r}")
    path = PurePosixPath(raw_path)
    if path.is_absolute() or not path.parts or any(part in {"", ".", ".."} for part in path.parts):
        raise ValueError(f"Unsafe path in Casual RAR: {raw_path!r}")
    if re.match(r"^[A-Za-z]:", raw_path):
        raise ValueError(f"Windows absolute path in Casual RAR: {raw_path!r}")
    return path


def resolve_7zz() -> Path:
    candidates = []
    from_path = shutil.which("7zz")
    if from_path:
        candidates.append(Path(from_path))
    candidates.append(Path.home() / ".cache/tools/7zip/7zz")
    for candidate in candidates:
        if candidate.is_file() and os.access(candidate, os.X_OK):
            return candidate
    raise FileNotFoundError(
        "7zz is required to read the Casual RAR5 archive. Install 7-Zip's console binary "
        "or put it at ~/.cache/tools/7zip/7zz."
    )


def inspect_archive(archive: Path, seven_zip: Path) -> tuple[list[dict[str, str]], dict[str, int]]:
    if not archive.is_file():
        raise FileNotFoundError(f"Missing Casual archive: {archive}")
    result = subprocess.run(
        [str(seven_zip), "l", "-slt", "-bd", str(archive)],
        check=False,
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
    )
    if result.returncode != 0:
        raise RuntimeError(f"7zz could not list Casual.rar: {result.stderr or result.stdout}")
    header, records = parse_slt_listing(result.stdout)
    if header.get("Type") != "Rar5":
        raise ValueError(f"Expected a RAR5 archive; got {header.get('Type')!r}.")
    if header.get("Encrypted") != "-" or header.get("Solid") != "-":
        raise ValueError("Casual.rar must be non-encrypted and non-solid.")
    if header.get("Multivolume") not in {None, "-"} or header.get("Volumes") not in {None, "1"}:
        raise ValueError("Casual.rar must be a single-volume RAR archive.")

    expected_dirs = {
        "Casual", "Casual/CASUAL_200",
        *(f"Casual/CASUAL_200/{name}" for name in EXPECTED_FOLDER_COUNTS),
    }
    seen_dirs: set[str] = set()
    file_records: list[dict[str, str]] = []
    seen_paths: set[str] = set()
    per_folder: Counter[str] = Counter()
    total_size = 0
    for record in records:
        raw_path = record.get("Path")
        if not raw_path:
            raise ValueError("RAR entry has no path.")
        path = safe_archive_path(raw_path)
        normalized = path.as_posix()
        if record.get("Folder") == "+":
            if normalized not in expected_dirs:
                raise ValueError(f"Unexpected directory in Casual.rar: {normalized}")
            seen_dirs.add(normalized)
            continue
        if normalized in seen_paths:
            raise ValueError(f"Duplicate path in Casual.rar: {normalized}")
        seen_paths.add(normalized)
        if len(path.parts) != 4 or path.parts[:2] != ("Casual", "CASUAL_200"):
            raise ValueError(f"Unexpected file location in Casual.rar: {normalized}")
        folder = path.parts[2]
        if folder not in EXPECTED_FOLDER_COUNTS or path.suffix.casefold() != ".jpg":
            raise ValueError(f"Unexpected file type or category in Casual.rar: {normalized}")
        if record.get("Encrypted") not in {None, "-"}:
            raise ValueError(f"Encrypted file is not allowed in Casual.rar: {normalized}")
        for link_key in ("Symbolic Link", "Hard Link", "Copy Link"):
            if record.get(link_key):
                raise ValueError(f"Link entry is not allowed in Casual.rar: {normalized}")
        try:
            size = int(record["Size"])
        except (KeyError, ValueError) as exc:
            raise ValueError(f"Missing/invalid uncompressed size for {normalized}") from exc
        if size <= 0 or size > MAX_IMAGE_BYTES:
            raise ValueError(f"Unexpected image size for {normalized}: {size}")
        total_size += size
        if total_size > MAX_TOTAL_UNPACKED_BYTES:
            raise ValueError("Casual.rar expands beyond the configured safety limit.")
        per_folder[folder] += 1
        file_records.append(record)

    if seen_dirs != expected_dirs:
        raise ValueError(f"Unexpected Casual RAR folder set: {sorted(seen_dirs)}")
    if len(file_records) != SOURCE_FILE_COUNT:
        raise ValueError(f"Expected {SOURCE_FILE_COUNT} JPG files; found {len(file_records)}.")
    actual_folders = dict(sorted(per_folder.items()))
    if actual_folders != dict(sorted(EXPECTED_FOLDER_COUNTS.items())):
        raise ValueError(f"Unexpected Casual folder counts: {actual_folders}")
    return file_records, actual_folders


def read_source_entries(
    raw_dir: Path,
    listed_records: list[dict[str, str]],
) -> tuple[list[builder.SourceEntry], dict[str, int]]:
    expected_paths = {record["Path"] for record in listed_records}
    if len(expected_paths) != len(listed_records):
        raise ValueError("RAR listing contains duplicate file paths.")
    actual_paths: set[str] = set()
    for path in raw_dir.rglob("*"):
        if path.is_symlink():
            raise ValueError(f"Symlink found after RAR extraction: {path.relative_to(raw_dir)}")
        if path.is_file():
            actual_paths.add(path.relative_to(raw_dir).as_posix())
    if actual_paths != expected_paths:
        missing = sorted(expected_paths - actual_paths)
        extra = sorted(actual_paths - expected_paths)
        raise ValueError(f"Extracted files differ from RAR listing; missing={missing[:4]}, extra={extra[:4]}")

    record_by_path = {record["Path"]: record for record in listed_records}
    entries: list[builder.SourceEntry] = []
    actual_formats: Counter[str] = Counter()
    for relative_path in sorted(actual_paths, key=str.casefold):
        path = raw_dir / PurePosixPath(relative_path)
        raw = path.read_bytes()
        record = record_by_path[relative_path]
        if len(raw) != int(record["Size"]):
            raise ValueError(f"Extracted image size differs from the RAR listing: {relative_path}")
        with Image.open(BytesIO(raw)) as image:
            if image.format != "JPEG":
                raise ValueError(f"Expected JPEG image, got {image.format}: {relative_path}")
            image.verify()
        actual_formats["JPEG"] += 1
        relative = PurePosixPath(relative_path)
        entries.append(builder.SourceEntry(
            archive=ARCHIVE_NAME,
            style=STYLE_ID,
            style_code=STYLE_CODE,
            path=relative_path,
            folder=relative.parts[2],
            raw=raw,
            digest=sha256_bytes(raw),
        ))
    if len(entries) != SOURCE_FILE_COUNT:
        raise ValueError(f"Expected {SOURCE_FILE_COUNT} decoded Casual images; found {len(entries)}.")
    return entries, dict(sorted(actual_formats.items()))


def read_json_assignment(path: Path, marker: str):
    text = path.read_text(encoding="utf-8")
    pos = text.find(marker)
    if pos < 0:
        raise ValueError(f"Missing {marker!r} in {path}")
    start = pos + len(marker)
    while start < len(text) and text[start].isspace():
        start += 1
    value, _ = json.JSONDecoder().raw_decode(text[start:])
    return value


def target_hashes() -> dict[str, str | None]:
    out: dict[str, str | None] = {}
    for relative in OUTPUT_TARGETS:
        target = ROOT / relative
        if target.is_file():
            out[relative.as_posix()] = sha256_file(target)
        elif target.exists():
            raise ValueError(f"Output target is not a regular file: {target}")
        else:
            out[relative.as_posix()] = None
    return out


def validate_current_catalog() -> tuple[dict, list[dict], list[list], dict[str, str], dict[str, str | None]]:
    manifest_path = ROOT / "catalog" / builder.MANIFEST_NAME
    native_path = ROOT / "app-native" / "assets" / "catalog.json"
    if not manifest_path.is_file() or not native_path.is_file():
        raise FileNotFoundError("Canonical manifest or Android catalog is missing.")
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    items = manifest.get("items", [])
    native_rows = json.loads(native_path.read_text(encoding="utf-8"))
    if len(items) != EXPECTED_BASE_ITEM_COUNT or len(native_rows) != EXPECTED_BASE_ITEM_COUNT:
        raise ValueError(
            f"Expected the reviewed {EXPECTED_BASE_ITEM_COUNT}-item base catalog; found "
            f"{len(items)} manifest items and {len(native_rows)} native rows. Refusing to guess."
        )
    if manifest.get("unique_item_count") != EXPECTED_BASE_ITEM_COUNT:
        raise ValueError("Manifest unique_item_count does not match the reviewed base catalog.")
    rows = [item.get("row") for item in items]
    if rows != native_rows:
        raise ValueError("Android compact rows differ from the canonical manifest.")
    pids = [item.get("pid") for item in items]
    hashes = [item.get("sha256") for item in items]
    if (any(not isinstance(pid, str) or not pid for pid in pids)
            or len(set(pids)) != len(items)
            or any(not isinstance(digest, str) or len(digest) != 64 for digest in hashes)
            or len(set(hashes)) != len(items)):
        raise ValueError("Current manifest has missing or duplicate photo IDs/SHA-256 hashes.")
    if any(item["pid"] != item["sha256"][:12] for item in items):
        raise ValueError("A current photo ID is not derived from its full SHA-256 hash.")
    builder.validate_source_membership(items)

    sources = manifest.get("source", [])
    source_names = [source.get("name") for source in sources]
    expected_base_names = [name for name in builder.SOURCE_ARCHIVE_ORDER if name != ARCHIVE_NAME]
    if source_names != expected_base_names:
        raise ValueError(f"Unexpected source archive order or set: {source_names}.")
    declared_counts = {source.get("name"): source.get("file_count") for source in sources}
    if declared_counts != BASE_SOURCE_COUNTS:
        raise ValueError(f"Unexpected existing archive file counts: {declared_counts}.")
    if manifest.get("source_file_count") != BASE_SOURCE_FILE_COUNT:
        raise ValueError("Current source_file_count does not match the reviewed archive set.")
    if manifest.get("duplicate_image_count") != BASE_DUPLICATE_IMAGE_COUNT:
        raise ValueError("Current exact-duplicate count differs from the reviewed base.")
    if manifest.get("cross_archive_duplicate_hashes") != BASE_CROSS_ARCHIVE_DUPLICATES:
        raise ValueError("Current cross-archive duplicate count differs from the reviewed base.")
    if manifest.get("within_archive_duplicate_count") != BASE_WITHIN_ARCHIVE_DUPLICATES:
        raise ValueError("Current within-archive duplicate count differs from the reviewed base.")
    if manifest.get("excluded_source_file_count", 0) != 0:
        raise ValueError("Unexpected excluded source files in the base catalog.")
    if sum(item.get("styles") == [STYLE_ID] for item in items) != 0:
        raise ValueError("Casual already has source-tagged catalog items; refusing a second import.")

    source_style_counts = Counter(style for item in items for style in item.get("styles", []))
    if dict(source_style_counts) != BASE_STYLE_COUNTS:
        raise ValueError(f"Existing source-style counts do not match the reviewed base: {dict(source_style_counts)}")
    provenance_counts = Counter(
        source_file.get("archive")
        for item in items for source_file in item.get("source_files", [])
    )
    if dict(provenance_counts) != BASE_SOURCE_COUNTS:
        raise ValueError(f"Existing source-file provenance counts do not reconcile: {dict(provenance_counts)}")

    expected_pids = set(pids)
    asset_hashes = manifest.get(WEBP_HASH_KEY)
    if not isinstance(asset_hashes, dict) or set(asset_hashes) != expected_pids:
        raise ValueError("Current WebP checksum inventory is missing or malformed.")
    validate_webp_hashes(PHOTO_DIRS, asset_hashes, expected_pids)
    for html_path in (ROOT / "index.html", ROOT / "site" / "index.html"):
        if read_json_assignment(html_path, "const CATALOG=") != native_rows:
            raise ValueError(f"Embedded catalog differs from the canonical rows in {html_path}.")

    styles = json.loads((ROOT / "app-native" / "assets" / "styles.json").read_text(encoding="utf-8"))
    style_map = {style.get("id"): style.get("name") for style in styles}
    if style_map != builder.STYLE_LABELS or set(style_map) != set(builder.STYLE_IDS):
        raise ValueError("Android style list differs from the canonical seven-style contract.")
    return manifest, items, native_rows, asset_hashes, target_hashes()


def make_unique_names(items: list[dict], reserved: set[str]) -> None:
    used = set(reserved)
    for item in items:
        original = item["name"]
        if original in used:
            candidate = f"{original} · Casual · {item['pid'][:4]}"
            if candidate in used:
                candidate = f"{original} · Casual · {item['pid']}"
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
) -> tuple[list[dict], list[str]]:
    groups: dict[str, list[builder.SourceEntry]] = defaultdict(list)
    for entry in entries:
        groups[entry.digest].append(entry)
    if len(groups) != SOURCE_FILE_COUNT:
        raise ValueError(
            f"Expected {SOURCE_FILE_COUNT} SHA-256-unique images; found {len(groups)}. "
            "Review duplicate groups before importing."
        )
    if any(len(group) != 1 for group in groups.values()):
        raise ValueError("Casual.rar unexpectedly contains exact duplicate files; review before importing.")
    current_hashes = {item["sha256"] for item in current_items}
    exact_matches = sorted(set(groups) & current_hashes)
    if exact_matches:
        raise ValueError(f"Exact SHA-256 matches with the current catalog: {exact_matches[:8]}")

    old_brands, extras, price_stats = builder.load_legacy_reference(
        [item["row"] for item in current_items]
    )
    added: list[dict] = []
    excluded_paths: list[str] = []
    entry_by_digest = {entry.digest: entry for entry in entries}
    for digest in sorted(groups, key=lambda value: groups[value][0].path.casefold()):
        group = groups[digest]
        item = builder.build_item(group, old_brands, extras, price_stats)
        if item is None:
            excluded_paths.append(group[0].path)
            continue
        styles, labels, tags, archives = builder.source_membership(item)
        if styles != [STYLE_ID] or labels != [builder.STYLE_LABELS[STYLE_ID]] \
                or tags != STYLE_CODE or archives != [ARCHIVE_NAME]:
            raise ValueError(f"Casual item {item['pid']} has non-source style membership.")
        item.update({"styles": styles, "style_labels": labels, "tags": tags, "source_archives": archives})
        item["row"] = builder.row_for(item)
        added.append(item)

    if set(excluded_paths) != EXPECTED_EXCLUDED_PATHS:
        raise ValueError(
            f"Unexpected Casual category exclusions: {sorted(excluded_paths)}. "
            "Review category assignments before importing."
        )
    if len(added) != NEW_ITEM_COUNT:
        raise ValueError(f"Expected {NEW_ITEM_COUNT} catalogable Casual items; found {len(added)}.")
    categories = Counter(item["category"] for item in added)
    if dict(categories) != EXPECTED_ITEM_CATEGORY_COUNTS:
        raise ValueError(f"Unexpected Casual category distribution: {dict(categories)}")

    make_unique_names(added, {item["name"] for item in current_items})
    added.sort(key=lambda item: (
        builder.CAT_ORDER.index(item["category"]) if item["category"] in builder.CAT_ORDER else 99,
        item["styles"], item["name"].casefold(), item["pid"],
    ))
    pids = [item["pid"] for item in added]
    if len(set(pids)) != len(added) or any(pid in {old["pid"] for old in current_items} for pid in pids):
        raise ValueError("Casual photo ID collision with the current catalog.")
    all_names = [item["name"] for item in current_items + added]
    duplicate_names = sorted(name for name, count in Counter(all_names).items() if count > 1)
    if duplicate_names:
        raise ValueError(f"Display names must be unique; conflicts include {duplicate_names[:8]}.")
    for item in added:
        builder.validate_source_membership([item])

    WEBP_DIR.mkdir(parents=True, exist_ok=True)
    if any(WEBP_DIR.iterdir()):
        raise ValueError(f"Casual staging image directory is not empty: {WEBP_DIR}")
    for item in added:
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
    return added, excluded_paths


def make_updated_manifest(
    current: dict,
    current_items: list[dict],
    added_items: list[dict],
    current_asset_hashes: dict[str, str],
    archive_sha: str,
    archive_size: int,
    excluded_paths: list[str],
) -> dict:
    items = deepcopy(current_items) + added_items
    source = deepcopy(current.get("source", []))
    source.append({"name": ARCHIVE_NAME, "drive_id": DRIVE_ID, "file_count": SOURCE_FILE_COUNT})
    manifest = deepcopy(current)
    manifest["source"] = source
    manifest["items"] = items
    manifest["source_file_count"] = int(current["source_file_count"]) + SOURCE_FILE_COUNT
    manifest["duplicate_image_count"] = int(current["duplicate_image_count"])
    manifest["cross_archive_duplicate_hashes"] = int(current.get("cross_archive_duplicate_hashes", 0))
    manifest["within_archive_duplicate_count"] = int(current.get("within_archive_duplicate_count", 0))
    manifest["excluded_source_file_count"] = int(current.get("excluded_source_file_count", 0)) + len(excluded_paths)
    manifest["unique_item_count"] = len(items)
    manifest[WEBP_HASH_KEY] = dict(current_asset_hashes)
    for item in added_items:
        path = WEBP_DIR / f"{item['pid']}.webp"
        manifest[WEBP_HASH_KEY][item["pid"]] = sha256_file(path)
    manifest["style_labels"] = dict(builder.STYLE_LABELS)
    manifest["style_membership_policy"] = (
        "source_archive_only; fit_styles_estimate is descriptive metadata and does not affect filters or outfit selection"
    )
    summary = dict(current.get("incremental_import", {}))
    summary.update({
        "casual_items_added": len(added_items),
        "casual_source_files": SOURCE_FILE_COUNT,
        "casual_exact_duplicates_merged": 0,
        "casual_cross_catalog_exact_duplicates": 0,
        "casual_excluded_source_files": len(excluded_paths),
        "casual_excluded_source_paths": sorted(excluded_paths),
        "casual_existing_items_preserved": len(current_items),
        "casual_archive_sha256": archive_sha,
        "casual_archive_size_bytes": archive_size,
        "strategy": "append-only Casual import; preserve existing cards and metadata; source-only style membership",
    })
    manifest["incremental_import"] = summary
    if manifest["source_file_count"] - manifest["duplicate_image_count"] \
            - manifest["excluded_source_file_count"] != manifest["unique_item_count"]:
        raise ValueError("Source, duplicate, excluded, and catalog item counts do not reconcile.")
    builder.validate_source_membership(items)
    for item in added_items:
        if item["styles"] != [STYLE_ID] or item["tags"] != STYLE_CODE \
                or item["row"][4] != STYLE_CODE or item["source_archives"] != [ARCHIVE_NAME]:
            raise ValueError(f"Casual item {item['pid']} is not isolated to its own archive source.")
    return manifest


def make_report(
    archive_path: Path,
    archive_sha: str,
    current_count: int,
    final_count: int,
    entries: list[builder.SourceEntry],
    formats: dict[str, int],
    folder_counts: dict[str, int],
    added_items: list[dict],
    excluded_paths: list[str],
) -> str:
    categories = Counter(item["category_name"] for item in added_items)
    category_codes = Counter(item["category"] for item in added_items)
    accessory_codes = Counter(item["category"] for item in added_items
                              if item["category"] in builder.ACCESSORY_SUBTYPE_NAMES)
    brands = Counter(item["brand"] or "not identified from filename" for item in added_items)
    known_brands = sum(bool(item["brand"]) for item in added_items)
    prices = sorted(item["price_rub"] for item in added_items)
    lines = [
        "# Добавочный импорт Casual",
        "",
        f"Источник: Google Drive `{DRIVE_ID}` (`{ARCHIVE_NAME}`, {archive_path.stat().st_size:,} байт).",
        f"SHA-256 архива: `{archive_sha}`.",
        "",
        "## Проверки и результат",
        "",
        "- RAR5 проверен 7-Zip; архив не зашифрован, не solid и не разбит на тома; тест целостности прошёл.",
        f"- Извлечено и проверено Pillow: **{len(entries)} JPEG**; декодируются все файлы.",
        f"- Распознано **{len({entry.digest for entry in entries})} уникальных SHA-256**; повторов внутри архива: **0**.",
        f"- Точных SHA-256 совпадений с исходным каталогом из {current_count} карточек: **0**.",
        f"- Визуально просмотрены контакт-листы всех 240 изображений и 71 наиболее близкая пара из той же категории, отобранная эвристическим поиском похожих фото; одинаковой карточки не обнаружено. Это скрининг, а не гарантия отсутствия другого снимка той же модели.",
        f"- Добавлено **{len(added_items)}** новых карточек только с тегом `ca` (`Casual`); итоговый каталог: **{final_count}** карточек.",
        f"- {len(excluded_paths)} носочных товара исключены существующим правилом каталога: носки не относятся к поддерживаемым кодам категорий.",
        "- Остальные карточки, строки, source-теги и изображения сохранены без изменений; `promo/` не затрагивался.",
        "",
        "## Папки архива",
        "",
    ]
    folder_labels = {
        "аксессуары": "Аксессуары",
        "верх": "Верх",
        "головные уборы": "Головные уборы",
        "обувь": "Обувь",
        "самый верх": "Верхняя одежда",
        "штаны": "Низ",
    }
    lines.extend(f"- `{folder}` ({folder_labels.get(folder, folder)}): {count} файлов"
                 for folder, count in sorted(folder_counts.items()))
    lines += ["", "## Распределение новых карточек", ""]
    lines.extend(f"- {name}: {count}" for name, count in sorted(categories.items()))
    lines += ["", "### Коды категорий", ""]
    lines.extend(f"- `{code}` ({builder.CAT_RU.get(code, 'Аксессуары')}): {count}"
                 for code, count in sorted(category_codes.items()))
    if accessory_codes:
        lines += ["", "### Подтипы аксессуаров", ""]
        lines.extend(f"- {builder.ACCESSORY_SUBTYPE_NAMES[code]} (`{code}`): {count}"
                     for code, count in sorted(accessory_codes.items()))
    lines += ["", "## Исключённые носки", ""]
    lines.extend(f"- `{path}`" for path in sorted(excluded_paths))
    lines += [
        "", "## Метаданные и оговорки", "",
        f"- Бренд распознан по явному имени/словарю: {known_brands}/{len(added_items)}; это не независимая проверка продавца.",
        f"- Числовые цены: {prices[0]:,}–{prices[-1]:,}; все цены помечены как оценки на основе предыдущего каталога, шкала ₽ предположительна.",
        "- В исходном RAR нет подтверждённых цен, гендерных или сезонных полей; цвет, пол и сезон также выводятся эвристически из названия/фото.",
        "- Принадлежность к стилю берётся только из `Casual.rar`; эвристические fit-подсказки сохранены отдельно и не используются как стилевые теги.",
        "",
        "## Частые бренды по имени файла",
        "",
    ]
    lines.extend(f"- {brand}: {count}" for brand, count in brands.most_common(20))
    lines.append("")
    return "\n".join(lines)


def write_full_metadata(items: list[dict], output_root: Path) -> None:
    builder.write_json(output_root / "photos" / "meta.json", {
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
    builder.write_json(output_root / "photos" / "colors.json", {
        item["name"]: {
            "c": item["color_name_ru"],
            "accent": item["color_accent_ru"] or None,
            "share": item["color_confidence"],
            "confident": item["color_confidence"] >= 0.55,
            "estimated_from": item["color_basis"],
        }
        for item in items
    })
    builder.write_json(output_root / "photos" / "new_items.json", {
        item["name"]: {
            "pid": item["pid"],
            "source_archives": item["source_archives"],
            "style_labels": item["style_labels"],
            "price_estimated": True,
        }
        for item in items
    })
    for filename in ("meta.json", "colors.json", "new_items.json"):
        source = output_root / "photos" / filename
        dest = output_root / "site" / "photos" / filename
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(source, dest)


def stage_outputs(manifest: dict, report: str, base_targets: dict[str, str | None]) -> dict[str, str]:
    items = manifest["items"]
    rows = [item["row"] for item in items]
    for relative in OUTPUT_TARGETS:
        target = ROOT / relative
        staged = OUTPUT_DIR / relative
        staged.parent.mkdir(parents=True, exist_ok=True)
        if base_targets[relative.as_posix()] is not None:
            backup = BACKUP_DIR / relative
            backup.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(target, backup)

    builder.write_json(OUTPUT_DIR / "catalog/catalog_items.json", manifest)
    builder.write_estimates_csv(items, OUTPUT_DIR / "catalog/catalog_estimates.csv")
    (OUTPUT_DIR / "catalog/catalog_js.txt").write_text(
        "const CATALOG=" + json.dumps(rows, ensure_ascii=False, separators=(",", ":")) + ";",
        encoding="utf-8",
    )
    (OUTPUT_DIR / "catalog/catalog_data.py").write_text(builder.generated_catalog_data_py(), encoding="utf-8")
    (OUTPUT_DIR / "catalog/export_js.py").write_text(builder.generated_export_js_py(), encoding="utf-8")
    (OUTPUT_DIR / "catalog/casual_import_report.md").write_text(report, encoding="utf-8")
    builder.write_json(OUTPUT_DIR / "app-native/assets/catalog.json", rows, compact=True)
    write_full_metadata(items, OUTPUT_DIR)
    for relative in (Path("index.html"), Path("site/index.html")):
        shutil.copyfile(ROOT / relative, OUTPUT_DIR / relative)
        builder.update_html(OUTPUT_DIR / relative, rows, len(rows))

    staged_hashes = {}
    for relative in OUTPUT_TARGETS:
        staged = OUTPUT_DIR / relative
        if not staged.is_file():
            raise FileNotFoundError(f"A synchronized output was not staged: {staged}")
        staged_hashes[relative.as_posix()] = sha256_file(staged)
    if read_json_assignment(OUTPUT_DIR / "index.html", "const CATALOG=") != rows:
        raise ValueError("Staged web catalog differs from canonical rows.")
    if read_json_assignment(OUTPUT_DIR / "site/index.html", "const CATALOG=") != rows:
        raise ValueError("Staged site catalog differs from canonical rows.")
    return staged_hashes


def prepare(archive_path: Path) -> None:
    archive_path = archive_path.expanduser().resolve()
    if STAGING.exists():
        if STAGING.is_symlink():
            raise ValueError(f"Refusing symlink staging path: {STAGING}")
        shutil.rmtree(STAGING)

    current, current_items, _, current_asset_hashes, base_target_hashes = validate_current_catalog()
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
        raise RuntimeError(f"Casual RAR integrity check failed: {test.stderr or test.stdout}")
    extract = subprocess.run(
        [str(seven_zip), "x", "-y", "-bd", f"-o{RAW_DIR}", str(archive_path)],
        check=False,
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
    )
    if extract.returncode != 0:
        raise RuntimeError(f"Casual RAR extraction failed: {extract.stderr or extract.stdout}")

    entries, image_formats = read_source_entries(RAW_DIR, records)
    if image_formats != {"JPEG": SOURCE_FILE_COUNT}:
        raise ValueError(f"Unexpected decoded Casual image formats: {image_formats}")
    archive_sha = sha256_file(archive_path)
    new_items, excluded_paths = build_new_items(entries, current_items)
    final_count = len(current_items) + len(new_items)
    manifest = make_updated_manifest(
        current, current_items, new_items, current_asset_hashes,
        archive_sha, archive_path.stat().st_size, excluded_paths,
    )
    report = make_report(
        archive_path, archive_sha, len(current_items), final_count, entries,
        image_formats, folder_counts, new_items, excluded_paths,
    )
    staged_output_hashes = stage_outputs(manifest, report, base_target_hashes)
    state = {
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
            "manifest_sha256": sha256_file(ROOT / "catalog/catalog_items.json"),
            "native_catalog_sha256": sha256_file(ROOT / "app-native/assets/catalog.json"),
            "webp_sha256_by_pid": current_asset_hashes,
            "target_sha256": base_target_hashes,
        },
        "new_photo_ids": sorted(item["pid"] for item in new_items),
        "excluded_source_paths": sorted(excluded_paths),
        "final_item_count": final_count,
        "staged_output_sha256": staged_output_hashes,
    }
    builder.write_json(MANIFEST_PATH, manifest)
    builder.write_json(STATE_PATH, state)
    REPORT_PATH.write_text(report, encoding="utf-8")
    print(f"Prepared {len(new_items)} new Casual cards from {len(entries)} JPG files.")
    print("New items by category:", dict(sorted(Counter(item["category"] for item in new_items).items())))
    print(f"Excluded hosiery files: {len(excluded_paths)}; exact duplicates: 0; exact matches with current catalog: 0.")
    print(f"Final catalog: {final_count}; staged new WebPs: {len(list(WEBP_DIR.glob('*.webp')))}.")
    print("Staging manifest:", MANIFEST_PATH)


def validate_staging() -> tuple[dict, dict, list[dict], list[list], set[str]]:
    if not MANIFEST_PATH.is_file() or not STATE_PATH.is_file() or not REPORT_PATH.is_file():
        raise FileNotFoundError("Run the non-destructive Casual prepare command first.")
    manifest = json.loads(MANIFEST_PATH.read_text(encoding="utf-8"))
    state = json.loads(STATE_PATH.read_text(encoding="utf-8"))
    archive = state.get("archive", {})
    if (state.get("schema_version") != 1 or archive.get("name") != ARCHIVE_NAME
            or archive.get("drive_id") != DRIVE_ID or archive.get("file_count") != SOURCE_FILE_COUNT):
        raise ValueError("Staged Casual source provenance is malformed.")

    current, current_items, current_rows, current_asset_hashes, current_target_hashes = validate_current_catalog()
    base = state.get("base", {})
    if base.get("item_count") != len(current_items):
        raise ValueError("Current catalog item count differs from the staged base.")
    if base.get("manifest_sha256") != sha256_file(ROOT / "catalog/catalog_items.json"):
        raise ValueError("Canonical manifest changed after prepare; refusing stale Casual staging.")
    if base.get("native_catalog_sha256") != sha256_file(ROOT / "app-native/assets/catalog.json"):
        raise ValueError("Android catalog changed after prepare; refusing stale Casual staging.")
    if base.get("webp_sha256_by_pid") != current_asset_hashes:
        raise ValueError("Current WebP hashes differ from the staged base.")
    if base.get("target_sha256") != current_target_hashes:
        raise ValueError("One or more synchronized target files changed after prepare.")

    items = manifest.get("items", [])
    if len(items) != state.get("final_item_count") or len(items) != EXPECTED_BASE_ITEM_COUNT + NEW_ITEM_COUNT:
        raise ValueError("Staged catalog row count differs from the reviewed Casual import.")
    if manifest.get("unique_item_count") != len(items):
        raise ValueError("Staged unique_item_count differs from the item list.")
    if items[:len(current_items)] != current_items:
        raise ValueError("Staged manifest does not preserve every existing item exactly.")
    added_items = items[len(current_items):]
    new_ids = {item.get("pid") for item in added_items}
    expected_new_ids = set(state.get("new_photo_ids", []))
    if new_ids != expected_new_ids or len(new_ids) != NEW_ITEM_COUNT:
        raise ValueError("Staged Casual photo IDs are missing, duplicated, or unexpected.")
    if state.get("excluded_source_paths") != sorted(EXPECTED_EXCLUDED_PATHS):
        raise ValueError("Staged excluded-file list differs from the reviewed hosiery files.")
    if manifest.get("source_file_count") != BASE_SOURCE_FILE_COUNT + SOURCE_FILE_COUNT:
        raise ValueError("Staged source file count is incorrect.")
    if manifest.get("unique_item_count") != EXPECTED_BASE_ITEM_COUNT + NEW_ITEM_COUNT:
        raise ValueError("Staged unique item count is incorrect.")
    if manifest.get("duplicate_image_count") != BASE_DUPLICATE_IMAGE_COUNT:
        raise ValueError("Casual staging changed the exact-duplicate count unexpectedly.")
    if manifest.get("excluded_source_file_count") != EXCLUDED_FILE_COUNT:
        raise ValueError("Staged excluded-source count is incorrect.")
    if manifest.get("source_file_count") - manifest.get("duplicate_image_count") \
            - manifest.get("excluded_source_file_count") != len(items):
        raise ValueError("Staged source/duplicate/exclusion counts do not reconcile.")
    expected_sources = deepcopy(current.get("source", [])) + [
        {"name": ARCHIVE_NAME, "drive_id": DRIVE_ID, "file_count": SOURCE_FILE_COUNT}
    ]
    if manifest.get("source") != expected_sources:
        raise ValueError("Staged source list does not append the reviewed Casual Drive archive.")
    casual_summary = manifest.get("incremental_import", {})
    if (casual_summary.get("casual_items_added") != NEW_ITEM_COUNT
            or casual_summary.get("casual_source_files") != SOURCE_FILE_COUNT
            or casual_summary.get("casual_existing_items_preserved") != len(current_items)
            or casual_summary.get("casual_archive_sha256") != archive.get("sha256")
            or casual_summary.get("casual_archive_size_bytes") != archive.get("size_bytes")
            or casual_summary.get("casual_excluded_source_paths") != sorted(EXPECTED_EXCLUDED_PATHS)):
        raise ValueError("Staged Casual incremental-import summary is inconsistent.")

    if any(item.get("styles") != [STYLE_ID]
           or item.get("style_labels") != [builder.STYLE_LABELS[STYLE_ID]]
           or item.get("tags") != STYLE_CODE
           or item.get("row", [None] * 5)[4] != STYLE_CODE
           or item.get("source_archives") != [ARCHIVE_NAME]
           or any(source.get("archive") != ARCHIVE_NAME or source.get("style") != STYLE_ID
                  for source in item.get("source_files", []))
           for item in added_items):
        raise ValueError("A new Casual item has style membership not backed only by Casual.rar.")
    if dict(Counter(item["category"] for item in added_items)) != EXPECTED_ITEM_CATEGORY_COUNTS:
        raise ValueError("Staged Casual category distribution differs from the reviewed result.")
    builder.validate_source_membership(items)

    rows = [item["row"] for item in items]
    if rows[:len(current_rows)] != current_rows:
        raise ValueError("Staged Android rows do not preserve current row order/content.")
    asset_hashes = manifest.get(WEBP_HASH_KEY)
    expected_all_ids = {item["pid"] for item in items}
    if not isinstance(asset_hashes, dict) or set(asset_hashes) != expected_all_ids:
        raise ValueError("Staged WebP hash inventory does not exactly match the manifest.")
    staged_ids = {path.stem for path in WEBP_DIR.glob("*.webp")}
    if staged_ids != new_ids:
        raise ValueError("Staged WebP IDs do not exactly match the new Casual items.")
    for path in WEBP_DIR.glob("*.webp"):
        with Image.open(path) as image:
            image.verify()
        if sha256_file(path) != asset_hashes[path.stem]:
            raise ValueError(f"Staged WebP hash mismatch for {path.stem}.")

    staged_hashes = state.get("staged_output_sha256", {})
    if set(staged_hashes) != {relative.as_posix() for relative in OUTPUT_TARGETS}:
        raise ValueError("Staged output checksum inventory is incomplete.")
    for relative in OUTPUT_TARGETS:
        staged = OUTPUT_DIR / relative
        if not staged.is_file() or sha256_file(staged) != staged_hashes[relative.as_posix()]:
            raise ValueError(f"Staged output changed or is missing: {relative}")
    staged_manifest = json.loads((OUTPUT_DIR / "catalog/catalog_items.json").read_text(encoding="utf-8"))
    staged_rows = json.loads((OUTPUT_DIR / "app-native/assets/catalog.json").read_text(encoding="utf-8"))
    if staged_manifest != manifest or staged_rows != rows:
        raise ValueError("Staged synchronized catalog outputs differ from the validated manifest.")
    if read_json_assignment(OUTPUT_DIR / "index.html", "const CATALOG=") != rows \
            or read_json_assignment(OUTPUT_DIR / "site/index.html", "const CATALOG=") != rows:
        raise ValueError("Staged web catalog does not match the canonical rows.")
    return manifest, state, items, rows, new_ids


def atomic_copy(source: Path, target: Path) -> None:
    target.parent.mkdir(parents=True, exist_ok=True)
    temp = target.with_name(target.name + ".casual-tmp")
    if temp.exists():
        temp.unlink()
    shutil.copyfile(source, temp)
    os.replace(temp, target)


def rollback_files(replaced: list[Path], installed_images: list[Path]) -> None:
    for target in reversed(replaced):
        relative = target.relative_to(ROOT)
        backup = BACKUP_DIR / relative
        if backup.is_file():
            atomic_copy(backup, target)
        else:
            target.unlink(missing_ok=True)
    for image in reversed(installed_images):
        image.unlink(missing_ok=True)


def apply() -> None:
    manifest, state, items, rows, new_ids = validate_staging()
    all_ids = {item["pid"] for item in items}
    old_ids = all_ids - new_ids
    asset_hashes = manifest[WEBP_HASH_KEY]
    installed_images: list[Path] = []
    replaced_files: list[Path] = []
    try:
        for directory in PHOTO_DIRS:
            if not directory.is_dir():
                raise FileNotFoundError(f"Active photo directory is missing: {directory}")
            if file_ids(directory) != old_ids:
                raise ValueError(f"Active image set changed after prepare in {directory}.")
            for pid in sorted(new_ids):
                source = WEBP_DIR / f"{pid}.webp"
                target = directory / source.name
                if target.exists():
                    raise ValueError(f"Refusing to overwrite an existing image: {target}")
                atomic_copy(source, target)
                installed_images.append(target)

        for relative in OUTPUT_TARGETS:
            target = ROOT / relative
            staged = OUTPUT_DIR / relative
            atomic_copy(staged, target)
            replaced_files.append(target)

        final_manifest = json.loads((ROOT / "catalog/catalog_items.json").read_text(encoding="utf-8"))
        final_items = final_manifest.get("items", [])
        final_rows = [item["row"] for item in final_items]
        if final_rows != rows or len(final_items) != EXPECTED_BASE_ITEM_COUNT + NEW_ITEM_COUNT:
            raise ValueError("Post-apply canonical catalog count or row mismatch.")
        if json.loads((ROOT / "app-native/assets/catalog.json").read_text(encoding="utf-8")) != final_rows:
            raise ValueError("Android compact catalog differs from the canonical manifest after apply.")
        if final_manifest.get(WEBP_HASH_KEY) != asset_hashes:
            raise ValueError("Post-apply WebP hash inventory differs from validated staging.")
        validate_webp_hashes(PHOTO_DIRS, asset_hashes, all_ids)
        builder.validate_source_membership(final_items)
        for html_path in (ROOT / "index.html", ROOT / "site/index.html"):
            if read_json_assignment(html_path, "const CATALOG=") != final_rows:
                raise ValueError(f"Embedded catalog mismatch in {html_path}.")
        for relative in (Path("photos/meta.json"), Path("photos/colors.json"), Path("photos/new_items.json")):
            if len(json.loads((ROOT / relative).read_text(encoding="utf-8"))) != len(final_items):
                raise ValueError(f"Metadata count mismatch in {relative}.")
        for directory in PHOTO_DIRS:
            if file_ids(directory) != all_ids:
                raise ValueError(f"Post-apply image ID set mismatch in {directory}.")
    except Exception:
        rollback_files(replaced_files, installed_images)
        raise

    shutil.rmtree(STAGING)
    casual_count = sum(item.get("styles") == [STYLE_ID] for item in items)
    print(f"Applied Casual: +{NEW_ITEM_COUNT} cards; catalog now has {len(items)}.")
    print(f"Casual source-only memberships: {casual_count}; excluded hosiery files: {EXCLUDED_FILE_COUNT}.")
    print("Existing cards preserved; web, site, and Android catalogs/assets synchronized.")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    prepare_parser = commands.add_parser("prepare", help="Verify, extract, and stage Casual.rar non-destructively")
    prepare_parser.add_argument(
        "--archive",
        type=Path,
        default=ROOT.parent / "google_drive" / ARCHIVE_NAME,
    )
    commands.add_parser("apply", help="Apply the validated append-only Casual update")
    args = parser.parse_args()
    if args.command == "prepare":
        prepare(args.archive)
    else:
        apply()


if __name__ == "__main__":
    main()
