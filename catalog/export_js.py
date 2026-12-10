# -*- coding: utf-8 -*-
"""Экспорт каталога в компактный JS для встраивания в index.html."""
import json
import catalog_data as C

STYLE_SHORT = {
    "casual": "ca", "smart": "sm", "streetwear": "st", "archive": "ar",
    "vintage": "vi", "grunge": "gr", "punk": "pu", "indie": "in",
    "y2k": "y2", "goth": "go", "alt": "al", "preppy": "pr",
    "oldmoney": "om", "classic": "cl", "boho": "bo", "coquette": "co",
    "balletcore": "ba", "cottagecore": "cc", "sport": "sp", "avantgarde": "av",
}
TAG2SHORT = {}
for k, v in STYLE_SHORT.items():
    TAG2SHORT[k] = v
# служебные теги -> ближайший стиль
TAG2SHORT.update({"quietluxury": "om", "skate": "st", "athleisure": "sp",
                  "gorpcore": "sp", "hype": "st", "techwear": "ar",
                  "rock": "pu", "mod": "vi", "craft": "bo", "festival": "bo",
                  "climbing": "sp", "hiphop": "st", "retro": "vi",
                  "streetcasual": "ca", "outdoor": "sp"})

CAT_SHORT = {
    "Верх": "T", "Низ": "B", "Платья": "D", "Обувь": "S", "Верхняя одежда": "O",
    "Сумки": "G", "Головные уборы": "H", "Очки": "Y", "Украшения": "J",
    "Ремни": "R", "Шарфы": "F", "Галстуки": "K", "Носки": "C", "Перчатки": "P",
    "Аксессуары": "X", "Купальники": "Q",
}

# короткие имена категорий для подписи
ROWS = []
for it in C._ALL:
    cat, name, brand, price, tags, gender, season, query = it
    st = sorted({TAG2SHORT[t] for t in tags if t in TAG2SHORT})
    if not st:
        st = ["ca"]
    ROWS.append([
        CAT_SHORT.get(cat, "X"),
        name,
        brand,
        price,
        "".join(st),
        gender,
        season,
        query,
    ])

print("вещей:", len(ROWS))

js = "const CATALOG=" + json.dumps(ROWS, ensure_ascii=False, separators=(",", ":")) + ";"

# проверка размера
print("размер JS:", len(js.encode("utf-8")) / 1024, "КБ")
open("catalog_js.txt", "w", encoding="utf-8").write(js)
