# -*- coding: utf-8 -*-
"""Compatibility adapter over catalog/catalog_items.json (the active catalog)."""
import json
from pathlib import Path

_DATA = json.loads((Path(__file__).with_name("catalog_items.json")).read_text(encoding="utf-8"))
CAT_NAMES = {
    "T": "Верх", "B": "Низ", "D": "Платья", "S": "Обувь", "O": "Верхняя одежда",
    "G": "Сумки", "H": "Головные уборы", "Y": "Очки", "J": "Украшения", "R": "Ремни",
    "F": "Шарфы", "K": "Галстуки", "C": "Носки", "P": "Перчатки", "X": "Аксессуары", "Q": "Купальники",
}
STYLE_CODE = {
    "ca": "casual", "sm": "smart", "st": "streetwear", "ar": "archive", "vi": "vintage",
    "gr": "grunge", "pu": "punk", "in": "indie", "y2": "y2k", "go": "goth", "al": "alt",
    "pr": "preppy", "om": "oldmoney", "cl": "classic", "bo": "boho", "co": "coquette",
    "ba": "balletcore", "cc": "cottagecore", "sp": "sport", "av": "avantgarde",
}
# Marketplace search bases retained for the offline outfit-engine utility.
BRANDS_RU = {
    "avito": "https://www.avito.ru/rossiya?q=",
    "lamoda": "https://www.lamoda.ru/catalogsearch/result/?q=",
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
     tuple(dict.fromkeys(item["styles"] + item.get("fit_styles_estimate", []))),
     item["gender"], item["season"], item["query"])
    for item in _DATA["items"]
]
