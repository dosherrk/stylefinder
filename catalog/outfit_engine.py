# -*- coding: utf-8 -*-
"""
StyleSense — движок подбора аутфита из реальных вещей.

Собирает законченный образ: верх + низ (или платье) + обувь + аксессуары,
проверяет бюджет, пол, сезон, избегает повторов брендов, умеет заменять вещь.
"""
import urllib.parse
import random
import catalog_data as C

STYLE_MAP = {
    "casual":       ["casual"],
    "smart":        ["smart"],
    "streetwear":   ["streetwear", "skate"],
    "archive":      ["archive"],
    "vintage":      ["vintage"],
    "grunge":       ["grunge"],
    "punk":         ["punk"],
    "indie":        ["indie"],
    "y2k":          ["y2k"],
    "goth":         ["goth"],
    "alt":          ["alt", "punk", "goth"],
    "preppy":       ["preppy"],
    "oldmoney":     ["oldmoney", "quietluxury"],
    "classic":      ["classic"],
    "boho":         ["boho"],
    "coquette":     ["coquette"],
    "balletcore":   ["balletcore"],
    "cottagecore":  ["cottagecore"],
    "sport":        ["sport", "athleisure"],
    "avantgarde":   ["avantgarde"],
}

STYLE_NAMES = {
    "casual": "Casual", "smart": "Smart Casual", "streetwear": "Streetwear",
    "archive": "Archive", "vintage": "Vintage", "grunge": "Grunge",
    "punk": "Punk", "indie": "Indie Sleaze", "y2k": "Y2K", "goth": "Goth",
    "alt": "Alt", "preppy": "Preppy", "oldmoney": "Old Money",
    "classic": "Classic", "boho": "Boho", "coquette": "Coquette",
    "balletcore": "Balletcore", "cottagecore": "Cottagecore",
    "sport": "Sport", "avantgarde": "Avant-garde",
}

STORES = {
    "avito": "Авито", "lamoda": "Lamoda", "wb": "Wildberries", "ozon": "Ozon",
    "poizon": "Poizon", "asos": "ASOS", "farfetch": "Farfetch",
    "ssense": "SSENSE", "uniqlo": "Uniqlo", "end": "END.", "zalando": "Zalando",
}

# какие магазины показывать для какой цены
def stores_for(price):
    out = ["avito", "lamoda", "wb", "ozon"]
    if price >= 30000:
        out += ["poizon", "farfetch", "ssense"]
    elif price >= 10000:
        out += ["asos", "zalando"]
    return out


def search_url(query, store="lamoda"):
    return C.BRANDS_RU[store] + urllib.parse.quote_plus(query)


def season_ok(item_season, want):
    if item_season == "all" or want == "all":
        return True
    if item_season == want:
        return True
    if item_season == "demi":
        return want == "winter"
    if want == "demi":
        return item_season in ("summer", "winter")
    return False


def gender_ok(item_gender, want):
    if item_gender == "u" or want == "any":
        return True
    return item_gender == want


def score(item, tags, gender, season):
    """0 = вещь не подходит (нет общего тега стиля)."""
    inter = len(set(item[4]) & set(tags))
    if inter == 0:
        return 0
    s = inter * 12
    if item[5] == gender:
        s += 5
    elif item[5] == "u":
        s += 2
    if item[6] == season:
        s += 4
    elif item[6] == "all":
        s += 1
    return s


def pool(cats):
    return [i for i in C._ALL if i[0] in cats]


TOP_CATS = ["Верх"]
BOTTOM_CATS = ["Низ"]
DRESS_CATS = ["Платья"]
OUTER_CATS = ["Верхняя одежда"]
SHOE_CATS = ["Обувь"]
BAG_CATS = ["Сумки"]
HAT_CATS = ["Головные уборы"]
BELT_CATS = ["Ремни"]
GLASS_CATS = ["Очки"]
JEWEL_CATS = ["Украшения"]
SCARF_CATS = ["Шарфы"]
TIE_CATS = ["Галстуки"]
SOCK_CATS = ["Носки"]
GLOVE_CATS = ["Перчатки"]


GARMENT_CATS = {"Верх", "Низ", "Платья", "Обувь", "Верхняя одежда", "Сумки"}

def candidates(cat, tags, gender, season, budget=None, exclude=(), brand_used=()):
    """Все подходящие вещи категории, отсортированные по соответствию.
    Для одежды общий тег стиля обязателен, для аксессуаров — достаточный скоринг."""
    out = []
    strict = bool(set(cat) & GARMENT_CATS)
    for it in pool(cat):
        if it[1] in exclude:
            continue
        if not gender_ok(it[5], gender):
            continue
        if budget is not None and it[3] > budget:
            continue
        sc = score(it, tags, gender, season)
        if sc <= 0:
            continue
        if strict and not (set(it[4]) & set(tags)):
            continue
        # мягкий штраф за повтор бренда
        if it[2] in brand_used:
            sc -= 6
        out.append((sc, it))
    out.sort(key=lambda x: (-x[0], x[1][3]))
    return [it for _, it in out]


def pick(cat, tags, gender, season, budget=None, exclude=(), brand_used=()):
    c = candidates(cat, tags, gender, season, budget, exclude, brand_used)
    return c[0] if c else None


def to_json(it):
    return {
        "category": it[0],
        "name": it[1],
        "brand": it[2],
        "price": it[3],
        "gender": it[5],
        "season": it[6],
        "tags": list(it[4]),
        "query": it[7],
        "links": [{"store": STORES[s], "url": search_url(it[7], s)} for s in stores_for(it[3])],
    }


def build_outfit(style_id, gender="any", season="all", budget=None):
    """
    Собирает образ: приоритет — соответствие стилю, затем цена в рамках бюджета.
    """
    tags = STYLE_MAP.get(style_id, ["casual"])
    NEIGHBOURS = {
        "balletcore": ["coquette", "cottagecore", "minimal"],
        "coquette": ["balletcore", "y2k", "cottagecore"],
        "cottagecore": ["boho", "vintage", "coquette"],
        "boho": ["cottagecore", "vintage", "indie"],
        "goth": ["alt", "punk", "avantgarde"],
        "punk": ["grunge", "goth", "alt"],
        "grunge": ["punk", "vintage", "casual"],
        "alt": ["goth", "punk", "grunge"],
        "archive": ["avantgarde", "streetwear", "indie"],
        "avantgarde": ["archive", "goth", "minimal"],
        "y2k": ["streetwear", "coquette", "vintage"],
        "indie": ["minimal", "vintage", "cottagecore"],
        "preppy": ["classic", "oldmoney", "sport"],
        "oldmoney": ["quietluxury", "classic", "preppy"],
        "classic": ["preppy", "oldmoney", "smart"],
        "smart": ["classic", "minimal", "preppy"],
        "casual": ["minimal", "streetwear", "sport"],
        "streetwear": ["skate", "casual", "y2k"],
        "sport": ["athleisure", "gorpcore", "casual"],
        "vintage": ["casual", "grunge", "boho"],
    }
    soft_tags = []
    for n in NEIGHBOURS.get(style_id, []):
        for t in STYLE_MAP.get(n, [n]):
            if t not in tags and t not in soft_tags:
                soft_tags.append(t)

    used_names, brand_used, chosen = set(), set(), {}
    spent = 0

    def gok(it):
        return gender_ok(it[5], gender)

    def sok(it):
        s = it[6]
        if season == "all":
            return True
        if s == "all" or s == season:
            return True
        if season == "winter" and s == "demi":
            return True
        if season == "demi" and s in ("winter", "summer"):
            return True
        return False

    def cands(cats, strict=True, cap=None, relax_brand=False, soft=False):
        out = []
        use_tags = tags + soft_tags if soft else tags
        for it in pool(cats):
            if it[1] in used_names or not gok(it) or not sok(it):
                continue
            if cap is not None and it[3] > cap:
                continue
            sc = score(it, use_tags, gender, season)
            if sc <= 0:
                continue
            if strict and cats[0] in ("Верх", "Низ", "Платья", "Обувь", "Верхняя одежда"):
                if not (set(it[4]) & set(use_tags)):
                    continue
            # бонус за универсальность в сезоне "all", за отсутствие повтора бренда
            if season == "all" and it[6] == "all":
                sc += 3
            if it[2] in brand_used and not relax_brand:
                sc -= 8
            out.append((sc, it))
        out.sort(key=lambda x: (-x[0], x[1][3]))
        return out

    def take(cats, strict=True, cap=None):
        cs = cands(cats, strict, cap, soft=soft_used)
        if not cs:
            return None
        it = cs[0][1]
        chosen[cats[0]] = it
        used_names.add(it[1])
        brand_used.add(it[2])
        return it

    # --- платье или верх+низ ---
    use_dress = False
    if gender in ("f", "any"):
        d = cands(DRESS_CATS)
        t = cands(TOP_CATS)
        b = cands(BOTTOM_CATS)
        if d and not (t and b):
            use_dress = True
        elif d and t and b:
            use_dress = d[0][0] >= min(t[0][0], b[0][0]) + 6

    # план категорий
    plan = ([OUTER_CATS] if season in ("winter", "demi") else []) + \
           ([DRESS_CATS, SHOE_CATS] if use_dress else [TOP_CATS, BOTTOM_CATS, SHOE_CATS])

    # минимальная стоимость полного комплекта в рамках стиля
    def cheap(cats, exclude=()):
        cs = [i for i in pool(cats) if gok(i) and sok(i) and i[1] not in exclude
              and (set(i[4]) & set(tags))]
        cs.sort(key=lambda i: i[3])
        return cs[0] if cs else None

    min_items, seen = [], set()
    for cats in plan:
        c = cheap(cats, seen)
        if c:
            min_items.append(c)
            seen.add(c[1])
    min_cost = sum(i[3] for i in min_items) if min_items else None

    soft_used = False
    if len(min_items) < len(plan) and soft_tags:
        # для этого пола в чистом стиле вещей нет — берём ближайшие стили
        soft_used = True
        min_items, seen = [], set()
        for cats in plan:
            cs = [i for i in pool(cats) if gok(i) and sok(i) and i[1] not in seen
                  and (set(i[4]) & set(tags + soft_tags))]
            cs.sort(key=lambda i: i[3])
            if cs:
                min_items.append(cs[0])
                seen.add(cs[0][1])
        min_cost = sum(i[3] for i in min_items) if min_items else None

    budget_too_low = bool(budget and min_cost and min_cost > budget)

    # доли бюджета
    weights = {"Верхняя одежда": 30, "Верх": 20, "Платья": 25, "Низ": 15,
               "Обувь": 25, "Сумки": 12, "Украшения": 8, "Головные уборы": 4,
               "Очки": 8, "Ремни": 4, "Шарфы": 6, "Перчатки": 4,
               "Галстуки": 4, "Носки": 2}
    acc_cats = [BAG_CATS, JEWEL_CATS, GLASS_CATS, HAT_CATS, BELT_CATS]
    if season == "winter":
        acc_cats += [SCARF_CATS, GLOVE_CATS]
    if season == "demi":
        acc_cats += [SCARF_CATS]
    if style_id in ("preppy", "classic"):
        acc_cats.append(TIE_CATS)
    if style_id in ("balletcore", "coquette"):
        acc_cats.append(SOCK_CATS)

    if budget and not budget_too_low:
        # 1) обязательные вещи в пределах своей доли
        for cats in plan:
            w = weights.get(cats[0], 20)
            take(cats, cap=int(budget * w / 100 * 1.35))
        # 2) аксессуары на остаток (до ~25% бюджета на все)
        acc_budget = int(budget * 0.25)
        acc_spent = 0
        for cats in acc_cats:
            left = acc_budget - acc_spent
            if left <= 800:
                break
            it = take(cats, strict=False, cap=min(left, int(budget * 0.15)))
            if it:
                acc_spent += it[3]
    else:
        for cats in plan:
            take(cats)
        if not budget_too_low:
            for cats in acc_cats:
                take(cats, strict=False)

    # --- страховка: добрать обязательные, если бюджет отсёк ---
    for cats in plan:
        if cats[0] in chosen:
            continue
        if cats[0] == "Верх" and "Платья" in chosen:
            continue
        for relax in (1.35, 1.8, 1.0, 0.0):
            cap = None if not budget else max(int(budget * weights.get(cats[0], 20) / 100 * relax), 500)
            it = take(cats, cap=cap)
            if it:
                break

    # --- если перебор: убираем/заменяем ---
    def total():
        return sum(v[3] for v in chosen.values())

    if budget and not budget_too_low:
        optional = ["Сумки", "Украшения", "Очки", "Головные уборы", "Ремни",
                    "Шарфы", "Перчатки", "Галстуки", "Носки"]
        while total() > budget:
            opts = [(c, chosen[c]) for c in optional if c in chosen]
            if not opts:
                break
            worst = max(opts, key=lambda x: x[1][3])
            del chosen[worst[0]]
        # всё ещё дорого — понижаем обязательные
        for cat in ("Верхняя одежда", "Обувь", "Платья", "Верх", "Низ"):
            if total() <= budget or cat not in chosen:
                continue
            cur = chosen[cat]
            rest = total() - cur[3]
            used2 = {v[1] for c, v in chosen.items() if c != cat}
            alt = [i for i in pool([cat]) if i[1] not in used2 and gok(i) and sok(i)
                   and i[3] <= budget - rest and (set(i[4]) & set(tags))]
            if alt:
                alt.sort(key=lambda i: (not (set(i[4]) & set(tags)), -score(i, tags, gender, season), i[3]))
                chosen[cat] = alt[0]

    if budget and not budget_too_low:
        # --- качественный добор: улучшаем, пока есть запас, не теряя соответствия ---
        for _ in range(3):
            changed = False
            for cat, cur in list(chosen.items()):
                if total() > budget * 0.92:
                    break
                rest = total() - cur[3]
                used2 = {v[1] for c, v in chosen.items() if c != cat}
                fit_tags = tags + soft_tags if soft_used else tags
                base_sc = score(cur, fit_tags, gender, season)
                ups = [i for i in pool([cat]) if i[1] not in used2 and gok(i) and sok(i)
                       and i[3] > cur[3] and rest + i[3] <= budget * 0.95
                       and score(i, fit_tags, gender, season) >= max(base_sc - 3, 1)]
                if ups:
                    ups.sort(key=lambda i: (-score(i, fit_tags, gender, season), i[3]))
                    chosen[cat] = ups[0]
                    changed = True
            if not changed:
                break

    ORDER = ["Верхняя одежда", "Верх", "Платья", "Низ", "Обувь", "Сумки",
             "Головные уборы", "Очки", "Украшения", "Ремни", "Шарфы",
             "Перчатки", "Галстуки", "Носки"]
    items = [to_json(chosen[c]) for c in ORDER if c in chosen]
    return {
        "style": style_id,
        "styleName": STYLE_NAMES.get(style_id, style_id),
        "gender": gender,
        "season": season,
        "budget": budget,
        "items": items,
        "total": sum(i["price"] for i in items),
        "within_budget": budget is None or sum(i["price"] for i in items) <= budget,
        "min_cost": min_cost,
        "budget_too_low": budget_too_low,
        "adapted": soft_used,
        "note": ("Для выбранного пола вещей в чистом стиле мало — образ собран из близких направлений. " if soft_used else None) or
                ("Минимальный образ в этом стиле — {:,.0f} ₽. Бюджет ниже, собрали самый доступный вариант.".format(min_cost).replace(",", " ")
                 if budget_too_low else None),
    }


def replace_item(style_id, gender, season, budget, current_items, cat_to_replace, current_name):
    """Замена одной вещи на следующую по соответствию."""
    tags = STYLE_MAP.get(style_id, ["casual"])
    cat_map = {
        "Верх": TOP_CATS, "Низ": BOTTOM_CATS, "Платья": DRESS_CATS,
        "Обувь": SHOE_CATS, "Верхняя одежда": OUTER_CATS, "Сумки": BAG_CATS,
        "Головные уборы": HAT_CATS, "Очки": GLASS_CATS, "Украшения": JEWEL_CATS,
        "Ремни": BELT_CATS, "Шарфы": SCARF_CATS, "Галстуки": TIE_CATS,
        "Носки": SOCK_CATS, "Перчатки": GLOVE_CATS,
    }
    cats = cat_map.get(cat_to_replace, TOP_CATS)
    used = {i["name"] for i in current_items}
    brand_used = {i["brand"] for i in current_items}
    # бюджет с учётом остального образа
    others = sum(i["price"] for i in current_items if i["name"] != current_name)
    cap = None if budget is None else max(budget - others, 0)
    cands = candidates(cats, tags, gender, season, cap, used, brand_used)
    if not cands:
        cands = candidates(cats, tags, gender, season, cap, used - {current_name}, ())
    return to_json(cands[0]) if cands else None


if __name__ == "__main__":
    for st in ["streetwear", "oldmoney", "goth", "balletcore", "preppy",
               "avantgarde", "cottagecore", "y2k", "boho", "sport"]:
        for g in ("m", "f"):
            r = build_outfit(st, g, "all", 60000)
            names = " | ".join(f"{i['brand']} {i['name'].split(' ',1)[-1][:22]}" for i in r["items"])
            print(f"{st:12}/{g} {r['total']:>8,}₽ {len(r['items'])}шт  {names[:120]}")
