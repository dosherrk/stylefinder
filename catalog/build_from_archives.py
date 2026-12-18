#!/usr/bin/env python3
"""Build the StyleSense catalog from the three user-provided Drive archives.

The prepare command is non-destructive: it writes a manifest, WebP staging
images, and a report under catalog/import_staging/. The apply command preserves
the existing catalog rows and synchronizes the validated additive set to web/native assets.
"""
from __future__ import annotations

import argparse
import colorsys
import csv
import hashlib
import json
import re
import shutil
import statistics
import unicodedata
import zipfile
from collections import Counter, defaultdict
from dataclasses import dataclass
from io import BytesIO
from pathlib import Path, PurePosixPath

from PIL import Image, ImageOps

ROOT = Path(__file__).resolve().parents[1]
STAGING = ROOT / "catalog" / "import_staging"
MANIFEST_NAME = "catalog_items.json"
LEGACY_REFERENCE_PATH = ROOT / "catalog" / "legacy_price_reference.json"

SOURCES = [
    {
        "name": "archive.zip",
        "drive_id": "1virEeYZdnuqt0rRuiyPFoa6GkyQqDQNQ",
        "style": "archive",
        "style_code": "ar",
        "file_count": 268,
    },
    {
        "name": "indie sleaze.zip",
        "drive_id": "1MPpgovLVfCgfeQ8HsRyYgr3OUou5upZZ",
        "style": "indie",
        "style_code": "in",
        "file_count": 214,
    },
    {
        "name": "streetwear.zip",
        "drive_id": "1r8WQpZsaMghMXoKzNwnJ-tI5du3iQdgZ",
        "style": "streetwear",
        "style_code": "st",
        "file_count": 244,
    },
]
# The active manifest includes earlier/later additive imports that the legacy
# three-ZIP preparation command does not read. Keep their provenance rules here
# so source_membership() can still validate the complete active catalog.
SOURCE_ARCHIVE_ORDER = (
    "archive.zip", "indie sleaze.zip", "streetwear.zip", "vintage.zip", "old money.rar",
    "Casual.rar", "Y2K.zip",
)
SOURCE_STYLE_BY_ARCHIVE = {
    "archive.zip": "archive",
    "indie sleaze.zip": "indie",
    "streetwear.zip": "streetwear",
    "vintage.zip": "vintage",
    "old money.rar": "oldmoney",
    "Casual.rar": "casual",
    "Y2K.zip": "y2k",
}
DEFAULT_ARCHIVE = ROOT.parent / "google_drive" / "archive.zip"
DEFAULT_INDIE = ROOT.parent / "google_drive" / "indie sleaze.zip"
DEFAULT_STREETWEAR = ROOT.parent / "google_drive" / "streetwear.zip"
EXPECTED_CROSS_ARCHIVE_DUPLICATES = 45

CAT_RU = {
    "T": "Верх",
    "B": "Низ",
    "D": "Платья",
    "S": "Обувь",
    "O": "Верхняя одежда",
    "G": "Аксессуары",
    "H": "Головной убор",
    "Y": "Аксессуары",
    "J": "Аксессуары",
    "R": "Аксессуары",
    "F": "Аксессуары",
    "K": "Аксессуары",
    "P": "Аксессуары",
    "W": "Аксессуары",
    "X": "Аксессуары",
    "Q": "Купальники",
}
# Accessory subtypes keep the active catalog's G/Y/J/R/F/K/P/W/X codes;
# the engines group them under the display category "Аксессуары". Headwear stays H.
CAT_ORDER = ["T", "B", "D", "O", "S", "H", "G", "Y", "J", "R", "F", "K", "P", "W", "X", "Q"]
ACCESSORY_SUBTYPE_NAMES = {
    "G": "Сумки", "Y": "Очки", "J": "Украшения", "R": "Ремни",
    "F": "Шарфы", "K": "Галстуки", "P": "Перчатки", "W": "Аксессуары", "X": "Аксессуары",
}
MANUAL_CATEGORY_OVERRIDES = {
    # Visual review on 2026-12-10: retain the previously reviewed coats/parkas
    # as outerwear, but leave these four reviewed blazers in tops.
    "13b96e89cbb6": "O", "41ca41e103b4": "O", "690e848d20ec": "O",
    "4a81ad167255": "O", "24e01e2b45e0": "O", "68b0047bf26b": "O",
    "97c218a80088": "O", "ae94d59a35c2": "O", "69aeffd819e3": "O",
    "3a66b5704e0f": "O",
    "4c3e2d7919fc": "T", "7b56e34bed30": "T",
    "9b9b7908d340": "T", "03082153d032": "T",
}
# Product-material verification on 2026-12-10: both scarf listings specify wool.
MANUAL_SEASON_OVERRIDES = {
    "b88cedacf739": ("winter", "manual product-material verification: 100% wool scarf"),
    "a705f4e00952": ("winter", "manual product-material verification: 95% wool, 5% nylon"),
}
FOLDER_CAT = {
    "штанцы": "B",
    "новые штанцы": "B",
    "джинсы": "B",
    "футболки и кофты": "T",
    "новый верх": "T",
    "обувь": "S",
    "новая обувь": "S",
    "верхняя одежда": "O",
    "самый вверх": "O",
    "самый верх": "O",
    "новый самый верх": "O",
    "головные уборы": "H",
    "новые головные уборы": "H",
    "аксессуары": "X",
    # The second ZIP has a mojibake folder name; its contents are the same
    # accessories as the first ZIP, verified by byte hashes.
    "á¬ßñßπáαδ": "X",
}

COLOR_TERMS = {
    "black": ["black", "noir", "черный", "чёрный", "черная", "чёрная", "черное", "чёрное"],
    "white": ["white", "ivory", "chalk", "белый", "белая", "белое", "серебряный", "silver"],
    "grey": ["grey", "gray", "charcoal", "ash", "серый", "серая", "серое", "графит"],
    "blue": ["blue", "navy", "indigo", "синий", "синяя", "синее", "голубой", "голубая"],
    "brown": ["brown", "chocolate", "cognac", "коричневый", "коричневая", "коричневое", "шоколадный"],
    "beige": ["beige", "cream", "tan", "oat", "stone", "бежевый", "бежевая", "кремовый"],
    "green": ["green", "зеленый", "зелёный", "зеленая", "зелёная", "зеленое", "зелёное"],
    "olive": ["olive", "khaki", "sage", "оливковый", "хаки", "салатовый"],
    "red": ["red", "burgundy", "maroon", "wine", "crimson", "красный", "красная", "бордовый", "винный"],
    "yellow": ["yellow", "mustard", "горчичный", "желтый", "жёлтый", "желтая", "жёлтая"],
    "pink": ["pink", "rose", "magenta", "розовый", "розовая", "фуксия"],
    "orange": ["orange", "rust", "оранжевый", "рыжий", "терракотовый"],
    "violet": ["purple", "violet", "lilac", "лавандовый", "фиолетовый", "сиреневый"],
}
COLOR_RU = {
    "black": "чёрный", "white": "белый", "grey": "серый", "blue": "синий",
    "brown": "коричневый", "beige": "бежевый", "green": "зелёный", "olive": "оливковый",
    "red": "красный", "yellow": "жёлтый", "pink": "розовый", "orange": "оранжевый",
    "violet": "фиолетовый",
}

# Explicit brand spellings present in the source filenames but not always in
# the prior catalog's brand list. These are still marked as inferred metadata.
EXTRA_BRANDS = [
    "7 For All Mankind", "Alexander McQueen", "Bane Industries", "Black Rivet",
    "Born Twins", "BWD Studios", "Charles Jeffrey Loverboy", "Comme des Garcons Homme",
    "Craig Morrison", "Crash00ut Denim", "Christian Dior", "DETWONLINE", "Dior Homme",
    "Dolce Gabbana", "Ethernal ROOT", "Fashion Nova", "If Six Was Nine",
    "Isamu Katayama Backlash", "John Galliano", "KMRii", "no E mosen",
    "Punkman2000", "Racer Worldwide", "Rambo Bags", "READYMADE", "Share Spirit",
    "Shine Luxury Studios", "Society De Nobodies", "SRPHM", "Tornado Mart",
    "Vanson Leathers", "Vavell", "Ve_tements", "Wild Party", "Wildfox", "Xfrm",
    "Yves Saint Laurent",
]
# Explicit brand prefixes verified in the Casual archive filenames. These
# supplement, rather than infer from, the legacy catalog brand dictionary.
EXTRA_BRANDS += [
    "Ally", "AS Colour", "Beechfield", "Beistle", "Blunt", "BOTVELA",
    "Braid & Bow", "Bronté", "Béis", "Conner Hats", "Cotopaxi", "EVSEG",
    "Fracap", "Gårda", "Good News", "Hanami of Rome", "H&M", "House of Peaks",
    "I Love Ugly", "Jaxon & James", "Jaxon Hats", "Karhu", "Kleman",
    "Kula Tactical", "Lack of Color", "Last Resort AB", "Mikia", "Military Kit",
    "Minga", "Palladium", "Paraboot", "Percival", "Rains", "Roark", "Seegers",
    "Soie", "Stepney Workers Club", "Tilley", "Timex", "Topo Designs", "Tula",
    "Universal Works", "Vandre", "Wallaroo",
]
BRAND_CANONICAL = {
    "dolce gabbana": "Dolce & Gabbana",
    "levis": "Levi's",
    "comme des garcons": "Comme des Garçons",
    "comme des garcons homme": "Comme des Garçons Homme",
    "christian dior": "Dior",
    "dior homme": "Dior Homme",
    "yves saint laurent": "Saint Laurent",
    "ve tements": "Vetements",
}
STYLE_CONTRACT = json.loads((ROOT / "catalog" / "style_contract.json").read_text(encoding="utf-8"))
STYLE_IDS = tuple(STYLE_CONTRACT["allowed_ids"])
STYLE_LABELS = dict(STYLE_CONTRACT["display_names"])
STYLE_CODE_MAP = {style_id: STYLE_CONTRACT["tag_codes"][style_id] for style_id in STYLE_IDS}
FIT_STYLE_ORDER = list(STYLE_IDS)

FIT_RULES = {
    "archive": re.compile(r"\b(archive|archival|archive\s+collection|archival\s+collection|designer\s+archive)\b", re.I),
    "indie": re.compile(r"\b(indie\s+sleaze|skinny|leather\s+jacket|graphic\s+tee|band\s+tee|late.?2000s|tumblr)\b", re.I),
    "casual": re.compile(r"\b(t-?shirt|tee|jeans|denim|hoodie|sweatshirt|sweater|sneaker|trainer|jogger|cargo|basic|cotton|everyday)\b", re.I),
    "streetwear": re.compile(r"\b(oversize|oversized|wide\s+leg|baggy|cargo|skate|sneaker|trainer|hoodie|logo|graphic|jersey|track|distressed|ripped|platform|varsity|streetwear|raver)\b", re.I),
    "vintage": re.compile(r"\b(vintage|retro|washed|faded|deadstock|upcycled|patchwork|old\s+school|reworked|pre.?owned)\b", re.I),
    "y2k": re.compile(r"\b(low\s+rise|flare|bootcut|rhinestone|glitter|velour|y2k|2000s|platform|faux\s+fur|star\s+laces|shiny|metallic|baggy|patchwork)\b", re.I),
    "oldmoney": re.compile(r"\b(cashmere|wool|tailored|tweed|oxford|derby|loafer|plain|minimal|suede|coat|blazer|quiet\s+luxury|old\s+money)\b", re.I),
}
FIT_BRANDS = {
    "archive": {"rick owens", "maison margiela", "yohji yamamoto", "raf simons", "junya watanabe", "issey miyake", "helmut lang", "jean paul gaultier", "isamu katayama backlash", "yasuyuki ishii", "koji kuga", "undercover", "comme des garcons"},
    "indie": {"dr. martens", "converse", "vans", "schott nyc", "diesel", "baracuta", "zadig & voltaire"},
    "streetwear": {"balenciaga", "vetements", "supreme", "stussy", "carhartt wip", "racer worldwide", "dickies", "dc shoes", "vans", "adidas", "nike", "osiris", "zoo york"},
    "oldmoney": {"loro piana", "the row", "ralph lauren", "polo ralph lauren", "toteme", "saint laurent", "dior", "dior homme"},
}

def infer_fit_styles(title: str, brand: str) -> list[str]:
    """Unverified descriptive hints only; never a catalog membership or outfit-selection signal."""
    text = f" {title} {brand} "
    found = {style for style, pattern in FIT_RULES.items() if pattern.search(text)}
    brand_key = re.sub(r"[^a-z0-9]+", " ", brand.casefold()).strip()
    if brand_key:
        for style, brands in FIT_BRANDS.items():
            if any(re.sub(r"[^a-z0-9]+", " ", name.casefold()).strip() in brand_key for name in brands):
                found.add(style)
    return sorted(found, key=FIT_STYLE_ORDER.index)


MARKER_PATTERNS = [
    ("предположительно", re.compile(r"предположительно", re.I)),
    ("возможный вариант", re.compile(r"возможн(?:ый|ая|ое)?\s+вариант", re.I)),
    ("похожий вариант", re.compile(r"похож(?:ий|ая|ее)?\s+вариант", re.I)),
    ("возможно", re.compile(r"возможно", re.I)),
    ("possible variant", re.compile(r"possible\s+(?:alternative|variant)", re.I)),
    ("likely/assumed", re.compile(r"\b(?:likely|assumed|presumed|tentative)\b", re.I)),
    ("brand and model unknown", re.compile(r"brand\s+and\s+model\s+unknown", re.I)),
    ("brand unknown", re.compile(r"\bbrand\s+unknown\b", re.I)),
    ("maker unknown", re.compile(r"\bmaker\s+unknown\b", re.I)),
    ("model unknown", re.compile(r"\bmodel\s+unknown\b", re.I)),
    ("brand unverified", re.compile(r"\bbrand\s+unverified\b", re.I)),
    ("maker unverified", re.compile(r"\bmaker\s+unverified\b", re.I)),
    ("model unverified", re.compile(r"\bmodel\s+unverified\b", re.I)),
    ("attribution unverified", re.compile(r"\battribution\s+unverified\b", re.I)),
]

WINTER_RE = re.compile(r"\b(puffer|down\s+(?:jacket|coat|parka)|parka|furry|fur|faux fur|shearling|wool|fleece|thermal|insulated|winter|beanie|gloves|шерст|мех|пухов|парка|зимн|перчатк|шапк)\b", re.I)
SUMMER_RE = re.compile(r"\b(t-?shirt|tee|baby tee|tank top|short sleeve|sleeveless|linen|summer|футболк|майк|лен)\b", re.I)
DEMI_RE = re.compile(r"\b(puffer|down\s+jacket|parka|anorak|jacket|coat|bomber|windbreaker|overshirt|leather jacket|denim jacket|куртк|бомбер|пальто|ветровк|косух|парка|пухов)\b", re.I)
SHORTS_RE = re.compile(r"\b(shorts?|jorts?|bermudas?)\b|шорт|бермуд", re.I)
COLD_HEADWEAR_RE = re.compile(r"\b(trapper|trooper|ushanka)\b|ушанк", re.I)
COLD_SEASON_HEADWEAR_RE = re.compile(r"\b(?:fw|aw)\s?\d{2,4}\b|\bfall[- ]winter\b", re.I)
PADDED_BOOT_RE = re.compile(r"\b(?:padded|insulated)\s+(?:snow\s+)?boots?\b", re.I)
SUMMER_FOOTWEAR_RE = re.compile(r"\b(sandals?|slides?|flip.?flops?|espadrilles?)\b", re.I)
SWIMWEAR_RE = re.compile(r"\b(swimwear|swimsuit|bikini|swimming trunks?)\b|купальник|плават", re.I)
MEN_RE = re.compile(r"\b(men'?s|men|menswear|for men|male|homme|мужск)\b", re.I)
WOMEN_RE = re.compile(r"\b(women'?s|women|womenswear|for women|women only|only women|ladies|female|femme|женск|girls? tee)\b", re.I)

@dataclass
class SourceEntry:
    archive: str
    style: str
    style_code: str
    path: str
    folder: str
    raw: bytes
    digest: str


def fold(text: str) -> str:
    text = unicodedata.normalize("NFKD", str(text)).casefold()
    text = "".join(ch for ch in text if not unicodedata.combining(ch))
    text = text.replace("ё", "е")
    return re.sub(r"[^a-z0-9а-я]+", " ", text).strip()


def median(values):
    return int(round(statistics.median(values))) if values else None


def source_entries(zip_path: Path, source: dict) -> list[SourceEntry]:
    if not zipfile.is_zipfile(zip_path):
        raise ValueError(f"Not a ZIP archive: {zip_path}")
    out = []
    with zipfile.ZipFile(zip_path) as archive:
        bad = archive.testzip()
        if bad:
            raise ValueError(f"ZIP integrity check failed at {bad!r}: {zip_path.name}")
        for info in archive.infolist():
            if info.is_dir():
                continue
            p = PurePosixPath(info.filename)
            if p.is_absolute() or ".." in p.parts:
                raise ValueError(f"Unsafe archive path: {info.filename!r}")
            if info.file_size > 10_000_000:
                raise ValueError(f"Unexpectedly large image {info.filename!r}: {info.file_size} bytes")
            raw = archive.read(info)
            if len(raw) != info.file_size:
                raise ValueError(f"Truncated archive entry: {info.filename!r}")
            with Image.open(BytesIO(raw)) as image:
                image.verify()
            out.append(SourceEntry(
                archive=source["name"], style=source["style"], style_code=source["style_code"],
                path=info.filename, folder=p.parent.name, raw=raw, digest=hashlib.sha256(raw).hexdigest(),
            ))
    return out


def clean_title(filename: str) -> tuple[str, list[str]]:
    original = Path(filename).stem
    title = re.sub(r"^\s*\d+\s*[-–—.)]?\s*", "", original)
    markers = [label for label, pattern in MARKER_PATTERNS if pattern.search(title)]
    # Remove confidence/attribution notes from display and search text. The
    # original ZIP path remains preserved verbatim in source_files.
    title = re.sub(
        r"\s*[—–-]\s*(?:предположительно|возможн(?:ый|ая|ое)?\s+вариант|похож(?:ий|ая|ее)?\s+вариант|возможно|possible\s+(?:alternative|variant)|likely|assumed|presumed|tentative)(?:\s+\d+)?\s*$",
        "", title, flags=re.I,
    )
    title = re.sub(
        r"\s*[—–-]\s*(?:brand\s+and\s+model\s+unknown|brand\s+unknown|maker\s+unknown|model\s+unknown|brand\s+unverified|maker\s+unverified|model\s+unverified|attribution\s+unverified)(?:\s+.*)?$",
        "", title, flags=re.I,
    )
    # Demographic notes are metadata, not part of a product/model name.
    title = re.sub(r"\s*[—–-]?\s*(?:only\s+women|women\s+only|only\s+men|men\s+only)\s*$", "", title, flags=re.I)
    title = re.sub(r"\s+", " ", title).strip(" -–—")
    return title or original, markers


def classify_accessory(title: str) -> str:
    text = fold(title)
    words = set(text.split())
    if words & {"sunglasses", "glasses", "spectacles", "sunglass", "eyeglasses", "очки"}:
        return "Y"
    if words & {"glove", "gloves"} or any(word.startswith("перчат") for word in words):
        return "P"
    if words & {"scarf", "scarves"} or any(word.startswith("шарф") for word in words):
        return "F"
    if words & {"tie", "ties", "cummerbund"} or any(word.startswith("галстук") for word in words):
        return "K"
    if words & {"belt", "belts"} or any(word.startswith(("ремень", "пояс")) for word in words):
        return "R"
    if words & {"bag", "bags", "handbag", "handbags", "clutch", "clutches", "tote", "totes", "wallet", "wallets", "purse", "purses", "messenger", "cardholder", "cardholders"} \
            or "card holder" in text or any(word.startswith(("сумк", "кошел", "портмоне")) for word in words):
        return "G"
    if words & {"ring", "rings", "bracelet", "bracelets", "necklace", "necklaces",
                "earring", "earrings", "jewelry", "jewellery", "cuff", "cuffs", "chain", "chains"} \
            or any(word.startswith(("кольц", "браслет", "цеп", "колье", "серьг", "украш")) for word in words):
        return "J"
    return "X"


def classify_category(folder: str, title: str) -> tuple[str | None, str]:
    f = fold(folder)
    # Hosiery is deliberately excluded rather than folded into accessories (X).
    sock_terms = re.compile(
        r"\b(?:socks?|tights|stockings?|hosiery|pantyhose|leg[\s-]*warmers?|knee[\s-]*highs?)\b"
        r"|(?:^|\s)(?:носк\w*|колготк\w*|чулк\w*|гетр\w*|гольф\w*)(?:\s|$)",
        re.I,
    )
    if sock_terms.search(f) or sock_terms.search(fold(title)):
        return None, "excluded hosiery"
    # The folders are shared, but preserve the reviewed bag/eyewear/jewelry/
    # belt/scarf/tie/glove subtype codes used by the active catalog.
    # Headwear remains H because it comes from a separate source folder.
    if f in {"аксессуары", "a ss n p a"} or f == fold("á¬ßÑßπáαδ"):
        return classify_accessory(title), "folder/filename subtype"
    # Source folders are Unicode-normalized by fold(); normalize mapping keys
    # too so spellings with й/ё (including Casual's "самый верх") resolve.
    folder_categories = {fold(name): code for name, code in FOLDER_CAT.items()}
    if f in folder_categories:
        return folder_categories[f], "folder"
    if f in {"outerwear", "outerwears"}:
        return "O", "folder"
    if "штан" in f or "bottom" in f:
        return "B", "folder"
    if "обув" in f or "shoe" in f:
        return "S", "folder"
    if "голов" in f or "headwear" in f:
        return "H", "folder"
    if "верх" in f or "top" in f:
        return ("O" if DEMI_RE.search(title) else "T"), "folder/filename"
    return "X", "filename fallback"


def specific_type(code: str, title: str) -> str:
    t = fold(title)
    words = set(t.split())
    if code == "T":
        if "hoodie" in words or "hooded" in words or "худи" in words: return "Худи"
        if "sweatshirt" in words or "sweat" in words and "shirt" in words or "свитшот" in words: return "Свитшот"
        if "sweater" in words or "jumper" in words or "knit" in words or "свитер" in words: return "Свитер"
        if "cardigan" in words or "кардиган" in words: return "Кардиган"
        if "longsleeve" in words or "лонгслив" in words or "long" in words and "sleeve" in words: return "Лонгслив"
        if "tee" in words or "tshirt" in words or ("t" in words and "shirt" in words) or "футболка" in words: return "Футболка"
        if "shirt" in words or "рубашка" in words: return "Рубашка"
        return "Верх"
    if code == "B":
        if "jeans" in t or "denim" in t or "джинс" in t: return "Джинсы"
        if "shorts" in t or "шорты" in t: return "Шорты"
        if "skirt" in t or "юбка" in t: return "Юбка"
        if "track pants" in t or "trackpant" in t: return "Спортивные брюки"
        return "Брюки"
    if code == "O":
        if "puffer" in t or "down jacket" in t: return "Пуховик"
        if "parka" in t: return "Парка"
        if "anorak" in t: return "Анорак"
        if "bomber" in t: return "Бомбер"
        if "coat" in t or "пальто" in t: return "Пальто"
        if "jacket" in t or "куртк" in t: return "Куртка"
        return "Верхняя одежда"
    if code == "S":
        if "boot" in t or "ботин" in t: return "Ботинки"
        if "sneaker" in t or "trainer" in t or "кроссов" in t: return "Кроссовки"
        if "loafer" in t or "лофер" in t: return "Лоферы"
        if "shoe" in t or "shoes" in t: return "Обувь"
        return "Обувь"
    if code == "H":
        if "beanie" in t or "шапк" in t: return "Шапка"
        if "cap" in t or "кепк" in t: return "Кепка"
        if "hat" in t or "шляп" in t: return "Шляпа"
        return "Головной убор"
    if code == "G": return "Сумка"
    if code == "R": return "Ремень"
    if code == "F": return "Шарф"
    if code == "K": return "Галстук"
    if code == "J":
        if "ring" in t or "кольцо" in t: return "Кольцо"
        if "bracelet" in t or "cuff" in t or "браслет" in t: return "Браслет"
        if "necklace" in t or "колье" in t: return "Колье"
        if "earring" in t or "серьг" in t: return "Серьги"
        return "Украшение"
    if code == "Y": return "Очки"
    if code == "P": return "Перчатки"
    return CAT_RU.get(code, "Аксессуар")


def brand_candidates(old_rows: list[list]) -> tuple[list[str], list[str]]:
    old = sorted({str(r[2]).strip() for r in old_rows if len(r) > 2 and r[2]}, key=len, reverse=True)
    extra = sorted(set(EXTRA_BRANDS), key=len, reverse=True)
    return old, extra


def find_brand(title: str, old_brands: list[str], extras: list[str], raw_title: str = "") -> tuple[str, str, str]:
    raw = raw_title or title
    if re.search(r"\battribution\s+unverified\b", raw, re.I):
        return "", "source filename says attribution is unverified", "unknown"
    if re.search(r"\b(?:brand|maker)\s+(?:and\s+model\s+)?(?:unknown|unverified)\b", raw, re.I):
        return "", "source filename says brand or maker is unknown/unverified", "unknown"

    hay = f" {fold(title)} "
    matches = []
    seen = set()
    for origin, candidates in (("matched previous catalog", old_brands), ("explicit in filename", extras)):
        for candidate in candidates:
            n = fold(candidate)
            if not n or n in seen or n in {"vintage", "archive", "indie sleaze"}:
                continue
            seen.add(n)
            needle = f" {n} "
            pos = hay.find(needle)
            if pos < 0:
                continue
            # Short common names such as Only and On must be explicitly
            # capitalized in the source, not incidental words like "only women"
            # or the suffix in "slip-on".
            if n in {"only", "on"} and not re.search(r"(?<!\w)" + re.escape(candidate) + r"(?!\w)", raw):
                continue
            matches.append((pos, -len(n), 0 if origin == "matched previous catalog" else 1,
                            BRAND_CANONICAL.get(n, candidate), origin))
    if not matches:
        return "", "not identified from filename", "unknown"
    pos, neg_len, _, brand, origin = min(matches)
    confidence = "high" if origin == "matched previous catalog" else "medium"
    return brand, origin, confidence


def color_family(rgb: tuple[int, int, int]) -> str:
    r, g, b = [v / 255.0 for v in rgb]
    h, s, v = colorsys.rgb_to_hsv(r, g, b)
    if v < 0.19: return "black"
    if s < 0.15:
        return "white" if v > 0.82 else "grey"
    deg = h * 360
    if 15 <= deg < 48 and v < 0.64: return "brown"
    if 35 <= deg < 62 and v > 0.68 and s < 0.5: return "beige"
    if deg < 14 or deg >= 350: return "red"
    if deg < 35: return "orange"
    if deg < 68: return "yellow"
    if deg < 160: return "green"
    if deg < 205: return "blue"
    if deg < 260: return "blue"
    if deg < 295: return "violet"
    if deg < 330: return "pink"
    return "red"


def image_colors(raw: bytes) -> tuple[str, str, float]:
    with Image.open(BytesIO(raw)) as source:
        image = ImageOps.exif_transpose(source).convert("RGB")
        w, h = image.size
        crop = image.crop((int(w * 0.12), int(h * 0.10), max(int(w * 0.88), 1), max(int(h * 0.90), 1)))
        crop.thumbnail((64, 64))
        pixels = list(crop.getdata())
        if not pixels:
            return "", "", 0.0
        cw, ch = crop.size
        edge = []
        for y in range(ch):
            for x in range(cw):
                if x < 3 or y < 3 or x >= cw - 3 or y >= ch - 3:
                    edge.append(crop.getpixel((x, y)))
        if edge:
            bg = tuple(sorted(p[c] for p in edge)[len(edge) // 2] for c in range(3))
            foreground = [p for p in pixels if sum((p[c] - bg[c]) ** 2 for c in range(3)) > 38 ** 2]
        else:
            foreground = pixels
        if len(foreground) < max(20, int(len(pixels) * 0.12)):
            foreground = pixels
        counts = Counter(color_family(p) for p in foreground)
        total = max(1, sum(counts.values()))
        top = counts.most_common(2)
        main = top[0][0] if top else ""
        accent = top[1][0] if len(top) > 1 and top[1][1] / total >= 0.18 and top[1][0] != main else ""
        return main, accent, top[0][1] / total if top else 0.0


def filename_colors(title: str) -> tuple[str, str]:
    n = fold(title)
    matches = []
    for family, terms in COLOR_TERMS.items():
        for term in terms:
            t = fold(term)
            if t and f" {t} " in f" {n} ":
                matches.append((f" {n} ".find(f" {t} "), family))
    matches.sort()
    unique = []
    for _, family in matches:
        if family not in unique:
            unique.append(family)
    return (unique[0] if unique else "", unique[1] if len(unique) > 1 else "")


def infer_gender(title: str) -> tuple[str, str]:
    if MEN_RE.search(title):
        return "m", "explicit menswear wording"
    if WOMEN_RE.search(title):
        return "f", "explicit womenswear wording"
    if re.search(r"\b(baby tee|cropped tee)\b", title, re.I):
        return "f", "garment convention"
    return "u", "unisex default; archive has no gender field"


def infer_season(code: str, title: str, pid: str = "") -> tuple[str, str]:
    if pid in MANUAL_SEASON_OVERRIDES:
        return MANUAL_SEASON_OVERRIDES[pid]
    if WINTER_RE.search(title):
        return "winter", "winter/material keywords"
    if code == "H" and COLD_HEADWEAR_RE.search(title):
        return "winter", "cold-weather headwear type"
    if code == "H" and COLD_SEASON_HEADWEAR_RE.search(title):
        return "winter", "fall/winter headwear collection marker"
    if code == "S" and PADDED_BOOT_RE.search(title):
        return "winter", "padded/insulated boot type"
    if code == "B" and SHORTS_RE.search(title):
        return "summer", "shorts/jorts are warm-weather bottoms"
    if code == "S" and SUMMER_FOOTWEAR_RE.search(title):
        return "summer", "summer footwear type"
    if code == "Q" and SWIMWEAR_RE.search(title):
        return "summer", "swimwear type"
    if SUMMER_RE.search(title):
        return "summer", "lightweight/short-sleeve keywords"
    if code == "O" and DEMI_RE.search(title):
        return "demi", "outerwear type"
    return "all", "all-season default; archive has no season field"


def price_reference(old_rows: list[list]) -> tuple[dict, dict, dict]:
    by_cat = defaultdict(list)
    by_brand = defaultdict(list)
    by_brand_cat = defaultdict(list)
    for row in old_rows:
        if len(row) < 4 or not isinstance(row[3], (int, float)):
            continue
        cat, brand, price = str(row[0]), fold(row[2]), int(row[3])
        if price <= 0:
            continue
        by_cat[cat].append(price)
        if brand:
            by_brand[brand].append(price)
            by_brand_cat[(brand, cat)].append(price)
    return (
        {k: median(v) for k, v in by_cat.items()},
        {k: median(v) for k, v in by_brand.items()},
        {k: median(v) for k, v in by_brand_cat.items()},
    )


def load_legacy_reference(old_rows: list[list] | None = None) -> tuple[list[str], list[str], tuple[dict, dict, dict]]:
    if LEGACY_REFERENCE_PATH.is_file():
        ref = json.loads(LEGACY_REFERENCE_PATH.read_text(encoding="utf-8"))
        brands = sorted(set(ref["brand_names"]), key=len, reverse=True)
        extras = sorted(set(EXTRA_BRANDS), key=len, reverse=True)
        cat = ref["category_price_medians"]
        brand = ref["brand_price_medians"]
        brand_cat = {}
        for key, value in ref["brand_category_price_medians"].items():
            brand_name, category = key.rsplit("|", 1)
            brand_cat[(brand_name, category)] = value
        return brands, extras, (cat, brand, brand_cat)
    if old_rows is None or len(old_rows) != 2482:
        raise ValueError(
            "Price-reference snapshot is missing. Create catalog/legacy_price_reference.json "
            "from the pre-import catalog before preparing again."
        )
    brands, extras = brand_candidates(old_rows)
    cat, brand, brand_cat = price_reference(old_rows)
    reference = {
        "purpose": "Aggregate estimator reference only; no legacy item rows are stored here.",
        "currency_note": "The previous catalog numeric scale is presumed RUB for estimates; currency and comparability were not independently verified.",
        "brand_names": sorted({str(row[2]).strip() for row in old_rows if len(row) > 2 and row[2]}, key=str.casefold),
        "category_price_medians": cat,
        "brand_price_medians": brand,
        "brand_category_price_medians": {f"{b}|{c}": value for (b, c), value in brand_cat.items()},
    }
    write_json(LEGACY_REFERENCE_PATH, reference)
    return brands, extras, (cat, brand, brand_cat)


def price_tier(brand: str) -> float:
    n = fold(brand)
    luxury = (
        "dior", "balenciaga", "chrome hearts", "rick owens", "gucci", "prada",
        "saint laurent", "louis vuitton", "versace", "alexander mcqueen", "maison margiela",
        "ann demeulemeester", "yohji yamamoto", "junya watanabe", "vivienne westwood",
        "loewe", "the row", "raf simons", "undercover", "comme des garcons",
    )
    premium = ("acne studios", "diesel", "hysteric glamour", "isabel marant", "john galliano", "dior homme")
    if any(fold(x) in n for x in luxury): return 2.2
    if any(fold(x) in n for x in premium): return 1.6
    return 1.0


def estimate_price(brand: str, code: str, title: str, stats: tuple[dict, dict, dict]) -> tuple[int, str, str]:
    cat_prices, brand_prices, brand_cat_prices = stats
    brand_key = fold(brand)
    # Use a brand/category median only when the previous catalog has that
    # combination. A brand-wide median can distort a T-shirt estimate with a
    # coat or bag price, so otherwise fall back to the category reference.
    matched_brand_key = brand_key if brand_key in brand_prices else ""
    if not matched_brand_key and brand_key:
        choices = [k for k in brand_prices if k and (brand_key.startswith(k + " ") or k.startswith(brand_key + " "))]
        if choices:
            matched_brand_key = max(choices, key=len)
    if matched_brand_key and (matched_brand_key, code) in brand_cat_prices:
        base = brand_cat_prices[(matched_brand_key, code)]
        basis = "previous-catalog brand/category median (heuristic)"
        confidence = "low"
    else:
        base = cat_prices.get(code, 7000) or 7000
        base *= price_tier(brand) if brand else 1.0
        basis = "previous-catalog category median plus brand-tier heuristic"
        confidence = "low"
    text = fold(title)
    if not matched_brand_key and any(x in text.split() for x in ("leather", "fur", "cashmere", "shearling", "silver", "wool")):
        base *= 1.12
    if not matched_brand_key and any(x in text.split() for x in ("handmade", "customized", "custom", "deadstock", "limited")):
        base *= 1.08
    step = 1000 if base >= 20000 else 500
    value = max(1000, int(round(base / step) * step))
    return value, basis, confidence


def remove_brand_prefix(title: str, brand: str) -> str:
    if not brand:
        return title.strip()
    escaped = re.escape(brand)
    result = re.sub(r"^\s*" + escaped + r"\b\s*(?:[-–—:|]\s*)?", "", title, flags=re.I)
    # Common source spellings differ from the display brand.
    if result == title:
        aliases = {
            "Comme des Garçons": "Comme des Garcons", "Comme des Garçons Homme": "Comme des Garcons Homme",
            "Levi's": "Levis", "Dolce & Gabbana": "Dolce Gabbana",
            "Saint Laurent": "Yves Saint Laurent", "Dior": "Christian Dior",
            "Vetements": "Ve_tements",
        }
        alt = aliases.get(brand)
        if alt:
            result = re.sub(r"^\s*" + re.escape(alt) + r"\b\s*(?:[-–—:|]\s*)?", "", title, flags=re.I)
    return result.strip(" -–—:|") or title.strip()


def build_item(group: list[SourceEntry], old_brands: list[str], extras: list[str], price_stats: tuple[dict, dict, dict]):
    # Prefer the readable archive.zip filename when duplicated; within that
    # source prefer the unsuffixed original over download copies named "(2)".
    group = sorted(group, key=lambda e: (
        e.archive != "archive.zip",
        bool(re.search(r"\s+\(\d+\)$", Path(e.path).stem)),
        e.path.casefold(),
    ))
    canonical = group[0]
    raw_title = Path(canonical.path).stem
    title, markers = clean_title(canonical.path)
    brand, brand_basis, brand_confidence = find_brand(title, old_brands, extras, raw_title)
    if any(m in markers for m in ("предположительно", "возможный вариант", "похожий вариант", "возможно", "possible variant", "likely/assumed")) and brand_confidence == "high":
        brand_confidence = "medium; source filename carries an uncertainty marker"
    code, category_basis = classify_category(canonical.folder, title)
    pid = canonical.digest[:12]
    manual_category = MANUAL_CATEGORY_OVERRIDES.get(pid)
    if manual_category:
        code = manual_category
        category_basis = "manual visual audit (source folder label overridden)"
    if code is None:
        return None
    # Accessory subtypes keep their category code while sharing the same
    # user-facing filter label in the native and web engines.
    type_code = classify_accessory(title) if code in {"G", "Y", "J", "R", "F", "K", "P", "W", "X"} else code
    type_ru = specific_type(type_code, title)
    short_title = remove_brand_prefix(title, brand)
    if re.search(r"[А-Яа-яЁё]", short_title):
        name = short_title
        if not re.match(r"^(?:футболк|брюк|джинс|куртк|пальто|ботин|кроссов|сумк|ремень|шарф|галстук|кольц|браслет|серьг|очки|шапк|кепк|перчатк|часы|свитшот|свитер|худи|лонгслив)\b", name, re.I):
            name = f"{type_ru} — {name}"
    else:
        name = f"{type_ru} — {short_title}"
    query = re.sub(r"\s+", " ", title).strip()
    if brand and fold(brand) not in fold(query):
        query = f"{brand} {query}".strip()
    gender, gender_basis = infer_gender(raw_title)
    season, season_basis = infer_season(type_code, raw_title, pid)
    color, accent = filename_colors(title)
    color_basis = "filename color words" if color else ""
    color_confidence = 0.75 if color else 0.0
    if not color:
        color, accent, color_confidence = image_colors(canonical.raw)
        color_basis = "central image palette heuristic"
    price, price_basis, price_confidence = estimate_price(brand, type_code, title, price_stats)
    styles = [
        style_id for style_id in STYLE_IDS
        if any(entry.style_code == STYLE_CODE_MAP[style_id] for entry in group)
    ]
    style_labels = [STYLE_LABELS[style] for style in styles]
    fit_styles = infer_fit_styles(title, brand)
    # Source-archive membership is authoritative. Heuristic fit hints are kept
    # separately for audit/export and must never become filter or outfit tags.
    tags = "".join(
        STYLE_CODE_MAP[style] for style in FIT_STYLE_ORDER if style in styles
    )
    sha = canonical.digest
    pid = sha[:12]
    return {
        "pid": pid,
        "sha256": sha,
        "name": name,
        "source_title": title,
        "brand": brand,
        "category": code,
        "category_name": CAT_RU.get(code, "Аксессуары"),
        "specific_type": type_ru,
        "price_rub": price,
        "price_currency_estimate": "RUB (assumed from previous catalog; not verified)",
        "price_is_estimate": True,
        "price_basis": price_basis,
        "price_confidence": price_confidence,
        "styles": styles,
        "style_labels": style_labels,
        "fit_styles_estimate": fit_styles,
        "fit_styles_basis": "heuristic from filename wording and recognized brand; not verified product facts",
        "tags": tags,
        "gender": gender,
        "gender_basis": gender_basis,
        "season": season,
        "season_basis": season_basis,
        "query": query,
        "color": color,
        "color_accent": accent,
        "color_name_ru": COLOR_RU.get(color, ""),
        "color_accent_ru": COLOR_RU.get(accent, ""),
        "color_basis": color_basis,
        "color_confidence": round(color_confidence, 3),
        "brand_basis": brand_basis,
        "brand_confidence": brand_confidence,
        "category_basis": category_basis,
        "source_markers": markers,
        "source_archives": sorted({e.archive for e in group}),
        "source_files": [{"archive": e.archive, "path": e.path, "style": e.style} for e in group],
        "source_sha256": sha,
    }


def row_for(item: dict) -> list:
    return [
        item["category"], item["name"], item["brand"], item["price_rub"], item["tags"],
        item["gender"], item["season"], item["query"], item["pid"], item["color"], item["color_accent"],
    ]


def current_rows() -> list[list]:
    path = ROOT / "app-native" / "assets" / "catalog.json"
    return json.loads(path.read_text(encoding="utf-8"))


def write_json(path: Path, data, compact: bool = False):
    path.parent.mkdir(parents=True, exist_ok=True)
    text = json.dumps(data, ensure_ascii=False, separators=(",", ":") if compact else None, indent=None if compact else 2)
    tmp = path.with_suffix(path.suffix + ".tmp")
    tmp.write_text(text + "\n", encoding="utf-8")
    tmp.replace(path)


def write_estimates_csv(items: list[dict], path: Path):
    path.parent.mkdir(parents=True, exist_ok=True)
    fields = [
        "photo_id", "name", "source_title", "brand_estimate", "category", "category_name",
        "style_labels", "price_rub_estimate", "price_currency_assumption", "price_basis", "price_confidence",
        "gender_estimate", "gender_basis", "season_estimate", "season_basis",
        "color_estimate", "accent_color_estimate", "color_basis", "fit_styles_estimate", "fit_styles_basis",
        "source_markers", "source_files",
    ]
    with path.open("w", encoding="utf-8-sig", newline="") as stream:
        writer = csv.DictWriter(stream, fieldnames=fields, lineterminator="\n")
        writer.writeheader()
        for item in items:
            writer.writerow({
                "photo_id": item["pid"], "name": item["name"], "source_title": item["source_title"],
                "brand_estimate": item["brand"], "category": item["category"], "category_name": item["category_name"],
                "style_labels": " | ".join(item["style_labels"]), "price_rub_estimate": item["price_rub"],
                "price_currency_assumption": item["price_currency_estimate"],
                "price_basis": item["price_basis"], "price_confidence": item["price_confidence"],
                "gender_estimate": item["gender"], "gender_basis": item["gender_basis"],
                "season_estimate": item["season"], "season_basis": item["season_basis"],
                "color_estimate": item["color_name_ru"], "accent_color_estimate": item["color_accent_ru"],
                "color_basis": item["color_basis"],
                "fit_styles_estimate": " | ".join(item["fit_styles_estimate"]),
                "fit_styles_basis": item["fit_styles_basis"],
                "source_markers": " | ".join(item["source_markers"]),
                "source_files": json.dumps(item["source_files"], ensure_ascii=False, separators=(",", ":")),
            })


def source_membership(item: dict) -> tuple[list[str], list[str], str, list[str]]:
    """Return the source-only style fields derived from the recorded archive files."""
    archive_styles = SOURCE_STYLE_BY_ARCHIVE
    files = item.get("source_files")
    if not isinstance(files, list) or not files:
        raise ValueError(f"Photo {item.get('pid')} has no source-file provenance.")
    styles_seen = set()
    archives_seen = set()
    for source_file in files:
        archive_name = source_file.get("archive")
        style_id = source_file.get("style")
        if archive_name not in archive_styles or archive_styles[archive_name] != style_id:
            raise ValueError(f"Photo {item.get('pid')} has a source archive/style mismatch.")
        archives_seen.add(archive_name)
        styles_seen.add(style_id)
    styles = [style_id for style_id in STYLE_IDS if style_id in styles_seen]
    archives = [name for name in SOURCE_ARCHIVE_ORDER if name in archives_seen]
    labels = [STYLE_LABELS[style_id] for style_id in styles]
    tags = "".join(STYLE_CODE_MAP[style_id] for style_id in styles)
    if not styles:
        raise ValueError(f"Photo {item.get('pid')} has no supported source style.")
    return styles, labels, tags, archives


def validate_source_membership(items: list[dict]) -> None:
    """Fail closed if any filter/outfit style tag is not backed by an archive."""
    for item in items:
        styles, labels, tags, archives = source_membership(item)
        row = item.get("row", [])
        if item.get("styles") != styles:
            raise ValueError(f"Photo {item.get('pid')} styles are not derived from its source archives.")
        if item.get("style_labels") != labels:
            raise ValueError(f"Photo {item.get('pid')} style labels do not match its source archives.")
        if item.get("source_archives") != archives:
            raise ValueError(f"Photo {item.get('pid')} source_archives do not match source_files.")
        if item.get("tags") != tags or len(row) <= 4 or row[4] != tags:
            raise ValueError(f"Photo {item.get('pid')} has a non-source style tag.")


def preserve_source_membership(existing: dict, rebuilt: dict) -> dict:
    """Keep existing product metadata but normalize membership from fresh provenance."""
    validate_source_membership([rebuilt])
    styles, labels, tags, archives = source_membership(rebuilt)
    out = dict(existing)
    out["styles"] = styles
    out["style_labels"] = labels
    out["tags"] = tags
    out["source_archives"] = archives
    out["source_files"] = rebuilt["source_files"]
    row = list(out.get("row", []))
    if len(row) <= 4:
        raise ValueError(f"Existing photo {out.get('pid')} has a malformed compact row.")
    row[4] = tags
    out["row"] = row
    return out


def preserve_and_extend_current_manifest(manifest: dict) -> dict:
    """Preserve catalog metadata, normalize source-only membership, and append Streetwear items."""
    current_path = ROOT / "catalog" / MANIFEST_NAME
    if not current_path.is_file():
        raise FileNotFoundError(
            "The current catalog manifest is required to add Streetwear without replacing prior items."
        )
    current = json.loads(current_path.read_text(encoding="utf-8"))
    current_items = current.get("items", [])
    generated_items = manifest.get("items", [])
    current_by_pid = {item.get("pid"): item for item in current_items}
    generated_by_pid = {item.get("pid"): item for item in generated_items}
    if not current_items or len(current_by_pid) != len(current_items):
        raise ValueError("Current manifest has missing or duplicate photo IDs; refusing a non-additive import.")
    if len(generated_by_pid) != len(generated_items):
        raise ValueError("Prepared manifest has duplicate photo IDs; refusing a non-additive import.")
    if not set(current_by_pid).issubset(generated_by_pid):
        missing = sorted(set(current_by_pid) - set(generated_by_pid))
        raise ValueError(f"Prepared sources would drop existing photo IDs: {missing[:8]}")
    for pid, old_item in current_by_pid.items():
        rebuilt = generated_by_pid[pid]
        if old_item.get("sha256") != rebuilt.get("sha256"):
            raise ValueError(f"Prepared image hash changed for existing photo ID {pid}.")

    if len(current_items) == 437:
        expected_old_sources = {"archive.zip": 268, "indie sleaze.zip": 214}
        current_source_counts = {
            source.get("name"): source.get("file_count") for source in current.get("source", [])
        }
        if current_source_counts != expected_old_sources:
            raise ValueError(
                f"Unexpected existing catalog sources; expected {expected_old_sources}, got {current_source_counts}."
            )
        added_items = [item for item in generated_items if item["pid"] not in current_by_pid]
        if len(added_items) != 244:
            raise ValueError(f"Expected 244 genuinely new Streetwear items; found {len(added_items)}.")
        normalized_existing = [
            preserve_source_membership(item, generated_by_pid[item["pid"]])
            for item in current_items
        ]
        for item in added_items:
            if item.get("styles") != ["streetwear"] or item.get("source_archives") != ["streetwear.zip"]:
                raise ValueError(f"New photo {item.get('pid')} is not exclusively from Streetwear.")
            if item.get("tags") != "st" or item.get("row", [None] * 5)[4] != "st":
                raise ValueError(f"New Streetwear photo {item.get('pid')} has a non-source style tag.")
        merged_items = normalized_existing + added_items
        summary = {
            "existing_items_preserved": len(current_items),
            "streetwear_items_added": len(added_items),
            "strategy": "append-only; existing metadata preserved except source-only style membership",
        }
    elif len(current_items) == 681:
        expected_pids = set(generated_by_pid)
        if set(current_by_pid) != expected_pids:
            raise ValueError("The already-expanded manifest does not match the three source archives.")
        current_source_counts = {
            source.get("name"): source.get("file_count") for source in current.get("source", [])
        }
        expected_sources = {"archive.zip": 268, "indie sleaze.zip": 214, "streetwear.zip": 244}
        if current_source_counts != expected_sources:
            raise ValueError(f"Unexpected expanded catalog sources: {current_source_counts}.")
        # Preserve descriptive item data while refreshing every style field from
        # the rebuilt source provenance (including the 45 shared Archive/Indie items).
        merged_items = [
            preserve_source_membership(item, generated_by_pid[item["pid"]])
            for item in current_items
        ]
        summary = dict(current.get("incremental_import", {
            "existing_items_preserved": 437,
            "streetwear_items_added": 244,
        }))
        summary["strategy"] = "append-only; existing metadata preserved except source-only style membership"
    else:
        raise ValueError(
            "Refusing to merge: expected the existing 437-item catalog or a previously expanded "
            f"681-item catalog, found {len(current_items)} items."
        )

    duplicates = sorted(name for name, count in Counter(item.get("name", "") for item in merged_items).items()
                        if name and count > 1)
    if duplicates:
        raise ValueError(f"Merged display names must be unique; conflicts include {duplicates[:8]}.")
    if len(merged_items) != 681:
        raise ValueError(f"Additive Streetwear merge must contain 681 items; found {len(merged_items)}.")
    validate_source_membership(merged_items)
    manifest["items"] = merged_items
    manifest["unique_item_count"] = len(merged_items)
    manifest["style_membership_policy"] = "source_archive_only; fit_styles_estimate is descriptive metadata and does not affect filters or outfit selection"
    manifest["incremental_import"] = summary
    return manifest


def prepare(archive_path: Path, indie_path: Path, streetwear_path: Path):
    if LEGACY_REFERENCE_PATH.is_file():
        old_brands, extras, stats = load_legacy_reference()
    else:
        old_rows = current_rows()
        old_brands, extras, stats = load_legacy_reference(old_rows)
    archive_paths = [archive_path, indie_path, streetwear_path]
    for source_path, source in zip(archive_paths, SOURCES):
        if not source_path.is_file():
            raise FileNotFoundError(f"Missing required source archive {source['name']}: {source_path}")
    entries = [
        entry
        for source_path, source in zip(archive_paths, SOURCES)
        for entry in source_entries(source_path, source)
    ]
    actual_source_counts = Counter(entry.archive for entry in entries)
    expected_source_counts = {source["name"]: source["file_count"] for source in SOURCES}
    if dict(actual_source_counts) != expected_source_counts:
        raise ValueError(f"Expected source image counts {expected_source_counts}, found {dict(actual_source_counts)}")
    expected_item_count = sum(expected_source_counts.values()) - EXPECTED_CROSS_ARCHIVE_DUPLICATES
    groups = defaultdict(list)
    for entry in entries:
        groups[entry.digest].append(entry)
    within_archive_duplicate_count = 0
    cross_archive_duplicate_hashes = 0
    for group in groups.values():
        per_archive = Counter(entry.archive for entry in group)
        within_archive_duplicate_count += sum(max(0, count - 1) for count in per_archive.values())
        if len(per_archive) > 1:
            cross_archive_duplicate_hashes += 1
    if len(groups) != expected_item_count or len(entries) - len(groups) != EXPECTED_CROSS_ARCHIVE_DUPLICATES:
        raise ValueError(
            f"Expected {expected_item_count} unique images / {EXPECTED_CROSS_ARCHIVE_DUPLICATES} exact duplicates; "
            f"got {len(groups)} / {len(entries)-len(groups)}"
        )
    if within_archive_duplicate_count != 0 or cross_archive_duplicate_hashes != EXPECTED_CROSS_ARCHIVE_DUPLICATES:
        raise ValueError(
            f"SHA-256 audit mismatch: within-archive duplicates={within_archive_duplicate_count}, "
            f"cross-archive duplicate hashes={cross_archive_duplicate_hashes}"
        )
    items = [item for group in groups.values()
             if (item := build_item(group, old_brands, extras, stats)) is not None]
    # Make display names unique without losing the original source names.
    counts = Counter(item["name"] for item in items)
    for item in items:
        if counts[item["name"]] > 1:
            source_label = "+".join(STYLE_LABELS[s] for s in item["styles"])
            item["name"] = f"{item['name']} · {source_label} · {item['pid'][:4]}"
    items.sort(key=lambda x: (CAT_ORDER.index(x["category"]) if x["category"] in CAT_ORDER else 99, x["styles"], x["name"].casefold()))
    pids = [item["pid"] for item in items]
    if len(set(pids)) != len(pids):
        raise ValueError("12-character image ID collision detected")
    for item in items:
        item["row"] = row_for(item)
    STAGING.mkdir(parents=True, exist_ok=True)
    stage_photos = STAGING / "photos"
    if stage_photos.exists():
        shutil.rmtree(stage_photos)
    stage_photos.mkdir(parents=True)
    # One encoded WebP per unique image. Decode through Pillow and normalize EXIF.
    entry_by_digest = {entry.digest: entry for entry in entries}
    for item in items:
        raw = entry_by_digest[item["sha256"]].raw
        dest = stage_photos / f"{item['pid']}.webp"
        with Image.open(BytesIO(raw)) as source:
            image = ImageOps.exif_transpose(source).convert("RGB")
            image.thumbnail((1600, 1600), Image.Resampling.LANCZOS)
            image.save(dest, "WEBP", quality=84, method=6)
            item["image_width"], item["image_height"] = image.size
        item["webp_bytes"] = dest.stat().st_size
        with Image.open(dest) as check:
            check.verify()
    manifest = {
        "schema_version": 1,
        "source": [
            {"name": source["name"], "drive_id": source["drive_id"],
             "file_count": actual_source_counts[source["name"]]}
            for source in SOURCES
        ],
        "source_file_count": len(entries),
        "duplicate_image_count": len(entries) - len(items),
        "cross_archive_duplicate_hashes": cross_archive_duplicate_hashes,
        "within_archive_duplicate_count": within_archive_duplicate_count,
        "unique_item_count": len(items),
        "style_labels": STYLE_LABELS,
        "style_membership_policy": "source_archive_only; fit_styles_estimate is descriptive metadata and does not affect filters or outfit selection",
        "items": items,
    }
    manifest = preserve_and_extend_current_manifest(manifest)
    write_json(STAGING / MANIFEST_NAME, manifest)
    write_report(manifest, STAGING / "report.md")
    counts = Counter(item["category"] for item in items)
    brands = Counter(item["brand"] or "(not identified)" for item in items)
    print(f"Prepared {len(items)} unique items from {len(entries)} JPG files ({len(entries)-len(items)} exact duplicates merged).")
    print("Categories:", dict(sorted(counts.items())))
    print("Styles:", dict(Counter(label for item in items for label in item["style_labels"])))
    print("SHA-256 repeats within either archive:", within_archive_duplicate_count)
    print("Brand identified:", sum(bool(item["brand"]) for item in items), "/", len(items))
    print("Price estimates:", min(item["price_rub"] for item in items), "to", max(item["price_rub"] for item in items), "RUB")
    print("Staging manifest:", STAGING / MANIFEST_NAME)
    print("Staging WebPs:", len(list(stage_photos.glob("*.webp"))), "total bytes:", sum(p.stat().st_size for p in stage_photos.glob("*.webp")))


def write_report(manifest: dict, path: Path):
    items = manifest["items"]
    by_cat = Counter(item["category_name"] for item in items)
    by_style = Counter(label for item in items for label in item["style_labels"])
    by_fit_style = Counter(style for item in items for style in item["fit_styles_estimate"])
    price_values = sorted(item["price_rub"] for item in items)
    brands = Counter(item["brand"] or "Не определён по имени файла" for item in items)
    qualifiers = sum(bool(item["source_markers"]) for item in items)
    brand_known = sum(bool(item["brand"]) for item in items)
    import_summary = manifest.get("incremental_import", {})
    preserved_count = int(import_summary.get("existing_items_preserved", 437))
    added_count = int(import_summary.get("streetwear_items_added", 244))
    lines = [
        "# Отчёт добавочного импорта каталога StyleSense",
        "",
        f"Исходные JPEG: **{manifest['source_file_count']}**; точные дубли, объединённые в одну карточку: **{manifest['duplicate_image_count']}**; уникальные позиции: **{manifest['unique_item_count']}**.",
        "",
        "## Что добавлено",
        "",
        f"- Сохранено **{preserved_count}** прежних карточек (стилевые поля сверены с исходными ZIP-архивами); добавлено: **{added_count}** новых вещей Streetwear.",
        "- Точных SHA-256-дубликатов Streetwear с прежним каталогом не обнаружено.",
        "",
        "## Визуальная проверка",
        "",
        "- Просмотрены все 244 изображения Streetwear; явных повреждённых или не относящихся к товарным категориям файлов не найдено.",
        "",
        "Каталог собран из пользовательских ZIP-архивов Google Drive. В архивах нет CSV/JSON с ценами, полом или сезоном. Цены рассчитаны по диапазонам предыдущего каталога и эвристике бренда; ₽ предполагается по прежней шкале, но валюта и сопоставимость не проверены. Бренд, пол, сезон, цвет и подсказки стилевого соответствия также оценочные, не подтверждены продавцами.",
        "",
        "## Распределение по категориям",
        "",
    ]
    lines.extend(f"- {name}: {count}" for name, count in sorted(by_cat.items()))
    accessory_counts = Counter(item["category"] for item in items
                               if item["category"] in ACCESSORY_SUBTYPE_NAMES)
    if accessory_counts:
        lines += ["", "### Разбивка аксессуаров по кодам", ""]
        lines.extend(
            f"- {ACCESSORY_SUBTYPE_NAMES[code]} (`{code}`): {count}"
            for code, count in sorted(accessory_counts.items())
        )
    manual_outerwear = [pid for pid, code in MANUAL_CATEGORY_OVERRIDES.items() if code == "O"]
    manual_tops = [pid for pid, code in MANUAL_CATEGORY_OVERRIDES.items() if code == "T"]
    lines += [
        "", "## Ручная проверка категорий", "",
        "- 10 визуально проверенных пуховиков/парок сохранены в `O` (Верхняя одежда): "
        + ", ".join(f"`{pid}`" for pid in manual_outerwear) + ".",
        "- 4 отдельно проверенных блейзера оставлены в `T` (Верх): "
        + ", ".join(f"`{pid}`" for pid in manual_tops) + ".",
    ]
    lines += ["", "## Стилевые метки", "",
              "Принадлежность определяется только исходным ZIP-архивом. Точные дубли остаются одной карточкой и видны в каждом исходном стиле, где встречаются. Эвристические fit-подсказки не добавляются в фильтры и не используются для подбора образов."]
    lines.extend(f"- {name}: {count} карточек" for name, count in sorted(by_style.items()))
    lines += ["", "## Эвристические fit-подсказки (только справочные данные)", "",
              "Число карточек с каждой неподтверждённой подсказкой по названию/бренду. Эти значения сохранены как metadata и не являются стилевой принадлежностью или сигналом для фильтрации и сборки образов."]
    lines.extend(f"- {name}: {count}" for name, count in sorted(by_fit_style.items()))
    lines += [
        "", "## Проверки и оценки", "",
        f"- Бренд определён по имени файла/словарю: {brand_known}/{len(items)}.",
        f"- В исходных именах сохранены маркеры неопределённости у {qualifiers} карточек; в manifest записаны `source_markers`.",
        f"- Числовой диапазон оценки: {price_values[0]:,}–{price_values[-1]:,}; медиана {price_values[len(price_values)//2]:,}. ₽ предполагается по прежнему каталогу, валюта не подтверждена.",
        f"- Повторяющихся SHA-256 внутри одного архива: {manifest['within_archive_duplicate_count']}; между архивами: {manifest['cross_archive_duplicate_hashes']}.",
        "- Точные дубли объединены в одну карточку; стилевые теги отражают все исходные ZIP-архивы, а не эвристические совпадения.",
        "- Персональные гардеробы, аккаунты, Supabase Auth и пользовательские данные не включены в замену.",
        "", "## Бренды с наибольшим числом карточек", "",
    ]
    lines.extend(f"- {name}: {count}" for name, count in brands.most_common(20))
    path.write_text("\n".join(lines) + "\n", encoding="utf-8")


def replace_json_after(text: str, marker: str, value) -> str:
    pos = text.find(marker)
    if pos < 0:
        raise ValueError(f"Marker not found: {marker}")
    start = pos + len(marker)
    while start < len(text) and text[start].isspace():
        start += 1
    _, end = json.JSONDecoder().raw_decode(text[start:])
    encoded = json.dumps(value, ensure_ascii=False, separators=(",", ":"))
    return text[:start] + encoded + text[start + end:]


def clear_manual_color(text: str) -> str:
    match = re.search(r"var\s+MANUAL_COLOR\s*=\s*", text)
    if not match:
        return text
    start = match.end()
    while start < len(text) and text[start].isspace():
        start += 1
    if start >= len(text) or text[start] != "{":
        raise ValueError("Unexpected MANUAL_COLOR initializer")
    # The map is a flat object of string-to-string entries.
    end = text.find("};", start)
    if end < 0:
        raise ValueError("MANUAL_COLOR terminator not found")
    return text[:start] + "{}" + text[end + 1:]


LEGACY_ESTIMATE_NOTES = (
    "437 уникальных вещей из архивов Archive и Indie Sleaze. Цены оценены по диапазонам прежнего каталога (валюта ₽ предположительна); бренд, пол, сезон и цвет оценены по именам файлов/фото. Подсказки стилевого соответствия также эвристические; ничего из этого не подтверждено объявлениями продавцов.",
    "437 уникальных вещей из архивов Archive и Indie Sleaze. Цены, бренд, пол, сезон и цвет оценены по фото и именам файлов, а не подтверждены объявлениями продавцов.",
    "437 уникальных вещей из архивов Archive и Indie Sleaze. Цены оценены по диапазонам прежнего каталога (валюта ₽ предположительна); бренд, пол, сезон и цвет оценены по именам файлов/фото и не проверены по объявлениям продавцов.",
    "437 unique items from the Archive and Indie Sleaze archives. Prices use previous-catalog ranges (RUB is assumed); brands, gender, season and color are inferred from filenames/photos. Style-fit hints are heuristic too; none of these details are confirmed by seller listings.",
    "437 unique items from the Archive and Indie Sleaze archives. Prices, brands, gender, season and color are inferred from photos and filenames, not verified seller listings.",
    "437 unique items from the Archive and Indie Sleaze archives. Prices use previous-catalog ranges (RUB is assumed); brands, gender, season and color are inferred from filenames/photos, not checked against seller listings.",
    "2482 реальные вещи из 10 магазинов — собери образ под свой стиль, пол и сезон.",
    "2110 реальных вещей из 10 магазинов — собери образ под свой стиль, пол и сезон.",
)
FIT_NOTE_RU = "Образ собран по совпадению со стилем — без оглядки на цены. «Заменить» подберёт другую вещь того же стиля."


def strip_user_facing_estimate_notes(text: str) -> str:
    # Remove the old catalog callout (including its translated i18n entry),
    # runtime text injection, and the appended duplicate in the fit note.
    text = re.sub(
        r'<(?:div|p|small|span)\b[^>]*data-i18n="437 уникальных вещей[^"]*"[^>]*>.*?</(?:div|p|small|span)>',
        "",
        text,
        flags=re.DOTALL,
    )
    text = re.sub(r'I18N\.S\["437 уникальных вещей[^"]*"\]\s*=\s*"[^"]*";?', "", text)
    text = re.sub(
        r"\s*try\{\s*var fe=document\.querySelector\('#fitEntry div div:nth-child\(2\)'\);.*?catch\(e\)\{\}",
        "",
        text,
        flags=re.DOTALL,
    )
    text = re.sub(
        r"note\.textContent=t\('" + re.escape(FIT_NOTE_RU)
        + r"'\)\s*\+\s*' '\s*\+\s*t\('437 уникальных вещей[^']*'\);",
        "note.textContent=t('" + FIT_NOTE_RU + "');",
        text,
    )
    for note in LEGACY_ESTIMATE_NOTES:
        text = text.replace(note, "")
    return text


def update_html(path: Path, rows: list[list], count: int):
    text = path.read_text(encoding="utf-8")
    text = replace_json_after(text, "const CATALOG=", rows)
    if "const FRESH=" in text:
        marker = "const FRESH="
        start = text.find(marker) + len(marker)
        while start < len(text) and text[start].isspace():
            start += 1
        current_fresh, _ = json.JSONDecoder().raw_decode(text[start:])
        if not isinstance(current_fresh, dict):
            raise ValueError(f"Unexpected FRESH initializer in {path}")
        # Preserve prior freshness values; mark only genuinely new IDs as fresh.
        fresh = dict(current_fresh)
        for row in rows:
            fresh.setdefault(str(row[8]), 2)
        text = replace_json_after(text, marker, fresh)
    text = clear_manual_color(text)
    # photoUrl() uses the product name, while item-card builders use the ID
    # directly. Rebuild the name→image map from the same canonical rows.
    if "var PHOTO_IDS" not in text:
        marker = "const CATALOG="
        start = text.find(marker) + len(marker)
        while start < len(text) and text[start].isspace():
            start += 1
        _, end = json.JSONDecoder().raw_decode(text[start:])
        after_json = start + end
        if after_json < len(text) and text[after_json] == ";":
            after_json += 1
        photo_map = "\nvar PHOTO_IDS=(function(rows){var map={};for(var i=0;i<rows.length;i++)map[rows[i][1]]=rows[i][8];return map;})(CATALOG);\n"
        text = text[:after_json] + photo_map + text[after_json:]
    text = text.replace(
        "// фото вещей: id = короткий sha1 нормализованного названия (считается заранее, photos/meta.json)",
        "// Фото привязаны по SHA-256 исходного изображения; ниже строится карта имя→ID.",
    )
    text = text.replace(
        "https://cdn.jsdelivr.net/gh/dosherrk/stylefinder/photos/",
        "https://cdn.jsdelivr.net/gh/dosherrk/stylefinder@feature/genapi-gpt-image-2-6-tryon/photos/",
    )
    text = text.replace(
        "https://raw.githubusercontent.com/dosherrk/stylefinder/main/photos/",
        "https://raw.githubusercontent.com/dosherrk/stylefinder/feature/genapi-gpt-image-2-6-tryon/photos/",
    )
    text = strip_user_facing_estimate_notes(text)
    text = re.sub(r"(КАТАЛОГ ВЕЩЕЙ\s*\()\d+\s+позиций\)", rf"\g<1>{count} позиций)", text)
    old_item_json = (
        "colorAccent: p.accent ? (COLOR_LABEL[p.accent] || p.accent) : null,\n"
        "      formality: p.form, type: p.type"
    )
    style_label_mapper = " ".join(
        ("if" if index == 0 else "else if")
        + f"(tag==={json.dumps(STYLE_CODE_MAP[style])}) labels.push({json.dumps(STYLE_LABELS[style], ensure_ascii=False)});"
        for index, style in enumerate(STYLE_IDS)
    )
    style_labels_line = (
        "      styleLabels: p.tags.reduce(function(labels, tag){ "
        + style_label_mapper + " return labels; }, []),\n"
    )
    new_item_json = (
        "colorAccent: p.accent ? (COLOR_LABEL[p.accent] || p.accent) : null,\n"
        + style_labels_line
        + "      formality: p.form, type: p.type"
    )
    if old_item_json in text:
        text = text.replace(old_item_json, new_item_json)
    if "styleLabels: p.tags.reduce" in text:
        text, replacements = re.subn(
            r"(?m)^      styleLabels: p\.tags\.reduce\([^\n]*\),$",
            style_labels_line.rstrip("\n"), text, count=1,
        )
        if replacements != 1:
            raise ValueError(f"Could not update style labels in {path}")
    elif old_item_json not in text:
        raise ValueError(f"Could not find the outfit item model in {path}")
    old_card_line = (
        "      + '<div class=\"f-cat\"><span>'+(LANG==='ru'?it.catName:(I18N.C[it.catName]||it.catName))+'</span><span class=\"f-season\">'+fitSeasonLabel(it.season)+'</span></div>'\n"
        "      + '<div class=\"f-brand\">'+it.brand+'</div>'"
    )
    new_card_line = (
        "      + '<div class=\"f-cat\"><span>'+(LANG==='ru'?it.catName:(I18N.C[it.catName]||it.catName))+'</span><span class=\"f-season\">'+fitSeasonLabel(it.season)+'</span></div>'\n"
        "      + (it.styleLabels.length ? '<div class=\"f-style-tags\" style=\"margin-top:3px;color:#c5bfd0;font-size:10px;letter-spacing:.06em\">'+it.styleLabels.join(' · ')+'</div>' : '')\n"
        "      + '<div class=\"f-brand\">'+it.brand+'</div>'"
    )
    if old_card_line in text:
        text = text.replace(old_card_line, new_card_line)
    elif "f-style-tags" not in text:
        raise ValueError(f"Could not find the outfit card template in {path}")
    tmp = path.with_suffix(path.suffix + ".tmp")
    tmp.write_text(text, encoding="utf-8")
    tmp.replace(path)


def generated_catalog_data_py() -> str:
    return '''# -*- coding: utf-8 -*-
"""Compatibility adapter over catalog/catalog_items.json (the active catalog)."""
import json
from pathlib import Path

_DATA = json.loads((Path(__file__).with_name("catalog_items.json")).read_text(encoding="utf-8"))
CAT_NAMES = {
    "T": "Верх", "B": "Низ", "D": "Платья", "S": "Обувь", "O": "Верхняя одежда",
    "G": "Аксессуары", "H": "Головной убор", "Y": "Аксессуары", "J": "Аксессуары", "R": "Аксессуары",
    "F": "Аксессуары", "K": "Аксессуары", "P": "Аксессуары", "W": "Аксессуары",
    "X": "Аксессуары", "Q": "Купальники",
}
_STYLE_CONTRACT = json.loads((Path(__file__).with_name("style_contract.json")).read_text(encoding="utf-8"))
STYLE_IDS = tuple(_STYLE_CONTRACT["allowed_ids"])
STYLE_CODE = {tag: style_id for style_id, tag in _STYLE_CONTRACT["tag_codes"].items()}
# Marketplace search bases retained for the offline outfit-engine utility.
BRANDS_RU = {
    "avito": "https://www.avito.ru/rossiya?q=",
    "wb": "https://www.wildberries.ru/catalog/0/search.aspx?search=",
    "ozon": "https://www.ozon.ru/search/?text=",
    "poizon": "https://poizon.ru/search?keyword=",
    "asos": "https://www.asos.com/search/?q=",
    "farfetch": "https://www.farfetch.com/ru/shopping/search/items.aspx?q=",
    "ssense": "https://www.ssense.com/en-us/search?q=",
    "uniqlo": "https://www.uniqlo.com/ru/ru/search?q=",
    "end": "https://www.endclothing.com/gb/search?q=",
    "zalando": "https://www.zalando.ru/catalog/?q=",
}
_ALL = [
    (CAT_NAMES[item["category"]], item["name"], item["brand"], item["price_rub"],
     tuple(dict.fromkeys(style for style in item["styles"] if style in STYLE_IDS)),
     item["gender"], item["season"], item["query"])
    for item in _DATA["items"]
]
'''


def generated_export_js_py() -> str:
    return '''# -*- coding: utf-8 -*-
"""Export the canonical archive-derived catalog to the compact JS data file."""
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent
DATA = json.loads((ROOT / "catalog_items.json").read_text(encoding="utf-8"))
ROWS = [item["row"] for item in DATA["items"]]
JS = "const CATALOG=" + json.dumps(ROWS, ensure_ascii=False, separators=(",", ":")) + ";"
(ROOT / "catalog_js.txt").write_text(JS, encoding="utf-8")
print("вещей:", len(ROWS))
print("размер JS:", len(JS.encode("utf-8")) / 1024, "КБ")
'''


def apply_catalog():
    manifest_path = STAGING / MANIFEST_NAME
    stage_photos = STAGING / "photos"
    if not manifest_path.is_file() or not stage_photos.is_dir():
        raise FileNotFoundError("Run the non-destructive 'prepare' command first.")
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    items = manifest["items"]
    validate_source_membership(items)
    rows = [item["row"] for item in items]
    new_pids = {item["pid"] for item in items}
    expected_items = int(manifest.get("unique_item_count", -1))
    if expected_items < 1 or len(items) != expected_items or len(new_pids) != expected_items:
        raise ValueError("Staged item count does not match the manifest's unique_item_count.")
    import_summary = manifest.get("incremental_import", {})
    expected_base_items = int(import_summary.get("existing_items_preserved", -1))
    if expected_base_items < 1:
        raise ValueError("Staged manifest lacks a valid existing_items_preserved count.")
    expected_additions = next((
        int(import_summary[key]) for key in ("vintage_items_added", "streetwear_items_added")
        if key in import_summary
    ), None)
    if expected_additions is None:
        expected_additions = max(0, expected_items - expected_base_items)
    staged_files = {p.stem for p in stage_photos.glob("*.webp")}
    if staged_files != new_pids:
        raise ValueError("Staged WebP set does not exactly match the manifest.")
    old_rows = current_rows()
    old_pids = {str(r[8]) for r in old_rows if len(r) > 8}
    staged_by_pid = {str(row[8]): row for row in rows if len(row) > 8}
    collisions = old_pids & new_pids if len(old_rows) == 2482 else set()
    if collisions:
        raise ValueError(f"New image ID collides with an existing catalog photo ID: {sorted(collisions)[:5]}")
    allowed_old_counts = {2482, expected_base_items, expected_items}
    if len(old_rows) not in allowed_old_counts:
        raise ValueError(
            f"Refusing replacement: expected 2482 legacy rows, {expected_base_items} preserved rows, "
            f"or {expected_items} current rows; found {len(old_rows)}"
        )
    if len(old_rows) in (expected_base_items, expected_items):
        if not old_pids.issubset(staged_by_pid):
            raise ValueError("Staged catalog would drop one or more existing item IDs.")
        def without_style_tag(row):
            comparable = list(row)
            if len(comparable) > 4:
                comparable[4] = "<source-style-tag>"
            return comparable

        changed = []
        for old_row in old_rows:
            staged_row = staged_by_pid.get(str(old_row[8]))
            if staged_row is None or without_style_tag(staged_row) != without_style_tag(old_row):
                changed.append(str(old_row[8]))
        if changed:
            raise ValueError(f"Staged catalog would modify existing non-style item fields: {changed[:8]}")
        if len(old_rows) == expected_base_items and expected_base_items != expected_items:
            actual_additions = len(new_pids - old_pids)
            if actual_additions != expected_additions:
                raise ValueError(
                    f"Expected {expected_additions} new items from the staged import; found {actual_additions}."
                )
        if len(old_rows) == expected_items and old_pids != new_pids:
            raise ValueError("Idempotent apply refused: current and staged photo ID sets differ.")
    if len(old_rows) == expected_items and old_pids == new_pids:
        print("Catalog IDs match; source-only style-tag normalization and asset sync will be applied.")

    # Install new images first and verify them; old images are not removed until
    # all new assets and data files have been written successfully.
    image_dirs = [ROOT / "photos", ROOT / "site" / "photos", ROOT / "app-native" / "assets" / "photos"]
    for directory in image_dirs:
        directory.mkdir(parents=True, exist_ok=True)
        for source in stage_photos.glob("*.webp"):
            shutil.copyfile(source, directory / source.name)
        installed = {p.stem for p in directory.glob("*.webp") if p.stem in new_pids}
        if installed != new_pids:
            raise ValueError(f"Incomplete WebP install in {directory}: {len(installed)}/{len(new_pids)}")

    write_json(ROOT / "catalog" / MANIFEST_NAME, manifest)
    write_estimates_csv(items, ROOT / "catalog" / "catalog_estimates.csv")
    write_json(ROOT / "app-native" / "assets" / "catalog.json", rows, compact=True)
    styles_path = ROOT / "app-native" / "assets" / "styles.json"
    styles = json.loads(styles_path.read_text(encoding="utf-8"))
    styles = [style for style in styles if style.get("id") in STYLE_IDS]
    styles_by_id = {style.get("id"): style for style in styles}
    if set(styles_by_id) != set(STYLE_IDS):
        raise ValueError("styles.json must contain exactly the seven allowed style IDs before catalog install")
    for style in styles:
        style["name"] = STYLE_LABELS[style["id"]]
    styles = [styles_by_id[style_id] for style_id in STYLE_IDS]
    write_json(styles_path, styles, compact=True)
    write_json(ROOT / "photos" / "meta.json", {
        item["pid"]: {
            "name": item["name"], "q_name": item["name"], "q_saved": item["query"],
            "ok": True, "source": "user-provided Google Drive archive", "source_archives": item["source_archives"],
            "style_labels": item["style_labels"], "source_files": item["source_files"],
            "price_estimated": True, "price_estimate_basis": item["price_basis"],
            "price_currency_assumption": item["price_currency_estimate"],
        } for item in items
    })
    write_json(ROOT / "photos" / "colors.json", {
        item["name"]: {
            "c": item["color_name_ru"], "accent": item["color_accent_ru"] or None,
            "share": item["color_confidence"], "confident": item["color_confidence"] >= 0.55,
            "estimated_from": item["color_basis"],
        } for item in items
    })
    write_json(ROOT / "photos" / "new_items.json", {
        item["name"]: {
            "pid": item["pid"], "source_archives": item["source_archives"],
            "style_labels": item["style_labels"], "price_estimated": True,
        }
        for item in items
    })
    for filename in ("meta.json", "colors.json", "new_items.json"):
        shutil.copyfile(ROOT / "photos" / filename, ROOT / "site" / "photos" / filename)

    update_html(ROOT / "index.html", rows, len(items))
    update_html(ROOT / "site" / "index.html", rows, len(items))
    js = "const CATALOG=" + json.dumps(rows, ensure_ascii=False, separators=(",", ":")) + ";"
    (ROOT / "catalog" / "catalog_js.txt").write_text(js, encoding="utf-8")
    (ROOT / "catalog" / "catalog_data.py").write_text(generated_catalog_data_py(), encoding="utf-8")
    (ROOT / "catalog" / "export_js.py").write_text(generated_export_js_py(), encoding="utf-8")

    # Remove all old item images from the active asset folders, but only after
    # the replacement catalog and all new images have passed the checks above.
    for directory in image_dirs:
        for photo in directory.glob("*.webp"):
            if photo.stem not in new_pids:
                photo.unlink()
        final = {p.stem for p in directory.glob("*.webp")}
        if final != new_pids:
            raise ValueError(f"Post-replacement image set mismatch in {directory}: {len(final)}")

    report_src = STAGING / "report.md"
    if report_src.exists():
        shutil.copyfile(report_src, ROOT / "catalog" / "catalog_import_report.md")
    shutil.rmtree(STAGING)
    print(f"Applied {len(items)} catalog items and synchronized {len(new_pids)} images across web and Android assets.")
    print(f"All {len(old_rows)} current catalog rows were verified; {len(new_pids - old_pids)} new photo IDs were added.")
    if "vintage_items_added" in import_summary:
        print(f"Vintage-only additions in this import: {int(import_summary['vintage_items_added'])}; style tags derive only from source archives.")
    elif "streetwear_items_added" in import_summary:
        print(f"Streetwear-only additions in this import: {int(import_summary['streetwear_items_added'])}; style tags derive only from source archives.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)
    p_prepare = sub.add_parser("prepare", help="Non-destructively read archives and stage the new catalog")
    p_prepare.add_argument("--archive", type=Path, default=DEFAULT_ARCHIVE)
    p_prepare.add_argument("--indie", type=Path, default=DEFAULT_INDIE)
    p_prepare.add_argument("--streetwear", type=Path, default=DEFAULT_STREETWEAR)
    sub.add_parser("apply", help="Synchronize active catalog/assets from the validated additive stage")
    args = parser.parse_args()
    if args.command == "prepare":
        prepare(args.archive, args.indie, args.streetwear)
    else:
        apply_catalog()


if __name__ == "__main__":
    main()
