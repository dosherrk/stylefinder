# -*- coding: utf-8 -*-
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
     tuple(dict.fromkeys(style for style in item["styles"] + item.get("fit_styles_estimate", [])
                         if style in STYLE_IDS)),
     item["gender"], item["season"], item["query"])
    for item in _DATA["items"]
]
