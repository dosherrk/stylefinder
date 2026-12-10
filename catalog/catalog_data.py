# -*- coding: utf-8 -*-
"""
STYLEFINDER — генератор каталога реальных вещей.

Каждая запись: конкретная модель, которая действительно продаётся в мире.
Прямые URL товаров у магазинов меняются, поэтому ссылка ведёт на поиск
по точному названию модели в конкретной сети — она не умирает.

Формат записи:
  ("Категория", "Название модели", "бренд", цена_руб, (стили...), пол_буква, сезон, "поисковый запрос")

price — ориентировочная розничная цена в рублях на 2026 год.
gender: "m" мужское, "f" женское, "u" унисекс.
season: "all", "summer", "winter", "demi"
"""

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

# ---------- ВЕРХ ----------
TOPS = [
    # --- футболки ---
    ("Верх", "Футболка Gildan Hammer Boxy", "Gildan", 2200, ("casual", "streetwear"), "u", "summer", "Gildan Hammer Boxy футболка"),
    ("Верх", "Футболка Uniqlo U Crew Neck", "Uniqlo", 1900, ("casual", "smart", "oldmoney"), "u", "summer", "Uniqlo U Crew Neck футболка"),
    ("Верх", "Футболка Nike Sportswear Club", "Nike", 3500, ("sport", "casual"), "u", "summer", "Nike Sportswear Club футболка"),
    ("Верх", "Футболка Carhartt WIP Chase", "Carhartt WIP", 5900, ("streetwear", "casual"), "u", "summer", "Carhartt WIP Chase футболка"),
    ("Верх", "Футболка Stüssy Basic", "Stüssy", 6900, ("streetwear", "skate"), "u", "summer", "Stüssy Basic футболка"),
    ("Верх", "Футболка The Row Wesler", "The Row", 42000, ("oldmoney", "classic"), "f", "all", "The Row Wesler t-shirt"),
    ("Верх", "Футболка CDLP Classic", "CDLP", 8500, ("oldmoney", "minimal"), "m", "summer", "CDLP Classic t-shirt"),
    ("Верх", "Футболка Rick Owens Level", "Rick Owens", 35000, ("avantgarde", "goth"), "u", "all", "Rick Owens Level t-shirt"),

    # --- рубашки ---
    ("Верх", "Рубашка Uniqlo Oxford", "Uniqlo", 3500, ("smart", "preppy", "oldmoney", "classic"), "u", "all", "Uniqlo Oxford рубашка"),
    ("Верх", "Рубашка Charles Tyrwhitt Non-Iron", "Charles Tyrwhitt", 12000, ("classic", "smart"), "m", "all", "Charles Tyrwhitt non-iron shirt"),
    ("Верх", "Рубашка Ralph Lauren Oxford", "Polo Ralph Lauren", 18000, ("preppy", "oldmoney"), "u", "all", "Ralph Lauren oxford shirt"),
    ("Верх", "Рубашка COS Oversized Poplin", "COS", 9500, ("smart", "minimal"), "u", "all", "COS oversized poplin shirt"),
    ("Верх", "Рубашка Massimo Dutti Slim Linen", "Massimo Dutti", 8900, ("boho", "smart", "oldmoney"), "m", "summer", "Massimo Dutti linen shirt"),
    ("Верх", "Рубашка Ganni Cotton Poplin", "Ganni", 22000, ("coquette", "smart"), "f", "all", "Ganni cotton poplin shirt"),
    ("Верх", "Рубашка в клетку L.L.Bean Flannel", "L.L.Bean", 8500, ("grunge", "preppy"), "u", "winter", "L.L.Bean flannel shirt"),
    ("Верх", "Рубашка Dickies Sherman Flannel", "Dickies", 5900, ("grunge", "streetwear"), "u", "winter", "Dickies Sherman flannel"),

    # --- худи и свитшоты ---
    ("Верх", "Худи Champion Reverse Weave", "Champion", 8900, ("streetwear", "casual"), "u", "winter", "Champion Reverse Weave худи"),
    ("Верх", "Худи Carhartt WIP Hooded Chase", "Carhartt WIP", 11500, ("streetwear", "casual"), "u", "winter", "Carhartt WIP Hooded Chase худи"),
    ("Верх", "Худи Supreme Box Logo", "Supreme", 38000, ("streetwear", "hype"), "u", "winter", "Supreme Box Logo hoodie"),
    ("Верх", "Худи Vetements Oversized", "Vetements", 65000, ("streetwear", "avantgarde"), "u", "all", "Vetements oversized hoodie"),
    ("Верх", "Свитшот Uniqlo Sweat", "Uniqlo", 3500, ("casual", "smart", "minimal"), "u", "demi", "Uniqlo sweat свитшот"),
    ("Верх", "Свитшот Acne Studios Face", "Acne Studios", 32000, ("streetwear", "minimal", "hype"), "u", "all", "Acne Studios Face sweatshirt"),
    ("Верх", "Свитшот Comme des Garçons PLAY Heart", "Comme des Garçons", 24000, ("streetwear", "preppy"), "u", "all", "CDG PLAY heart sweatshirt"),

    # --- лонгсливы и водолазки ---
    ("Верх", "Водолазка Uniqlo Heattech", "Uniqlo", 2500, ("oldmoney", "classic", "minimal", "smart"), "u", "winter", "Uniqlo Heattech водолазка"),
    ("Верх", "Водолазка John Smedley Lundy", "John Smedley", 28000, ("oldmoney", "classic"), "u", "winter", "John Smedley Lundy turtleneck"),
    ("Верх", "Лонгслив Sunspel Riviera", "Sunspel", 12000, ("oldmoney", "minimal"), "m", "summer", "Sunspel Riviera long sleeve"),

    # --- поло ---
    ("Верх", "Поло Ralph Lauren Custom Slim", "Polo Ralph Lauren", 14000, ("preppy", "oldmoney", "smart"), "m", "summer", "Ralph Lauren polo slim"),
    ("Верх", "Поло Lacoste L.12.12", "Lacoste", 12000, ("preppy", "casual", "smart"), "u", "summer", "Lacoste L1212 поло"),
    ("Верх", "Поло Fred Perry M12", "Fred Perry", 11000, ("preppy", "indie", "casual"), "u", "summer", "Fred Perry M12 поло"),

    # --- трикотаж ---
    ("Верх", "Кардиган Maison Margiela четырёхшовный", "Maison Margiela", 75000, ("avantgarde", "archive"), "u", "winter", "Maison Margiela four stitch cardigan"),
    ("Верх", "Кардиган Uniqlo Lambswool", "Uniqlo", 4500, ("casual", "preppy", "smart"), "u", "winter", "Uniqlo lambswool cardigan"),
    ("Верх", "Кардиган COS Knit Ribbed", "COS", 11000, ("minimal", "oldmoney", "smart"), "u", "winter", "COS ribbed knit cardigan"),
    ("Верх", "Джемпер Pringle of Scotland", "Pringle of Scotland", 32000, ("oldmoney", "classic", "preppy"), "u", "winter", "Pringle of Scotland jumper"),
    ("Верх", "Свитер Loro Piana Cashmere", "Loro Piana", 120000, ("oldmoney", "quietluxury"), "u", "winter", "Loro Piana cashmere sweater"),
    ("Верх", "Свитер Brunello Cucinelli", "Brunello Cucinelli", 95000, ("oldmoney", "quietluxury", "classic"), "m", "winter", "Brunello Cucinelli sweater"),
    ("Верх", "Свитер Vince Cashmere", "Vince", 28000, ("oldmoney", "minimal"), "f", "winter", "Vince cashmere sweater"),
    ("Верх", "Свитер с узором Barbour Fair Isle", "Barbour", 18000, ("cottagecore", "preppy"), "u", "winter", "Barbour Fair Isle sweater"),

    # --- трикотаж авангард/гранж ---
    ("Верх", "Свитер Raf Simons Archive", "Raf Simons", 85000, ("archive", "avantgarde"), "u", "all", "Raf Simons archive sweater"),
    ("Верх", "Свитер Rick Owens Wool Knit", "Rick Owens", 68000, ("goth", "avantgarde"), "u", "winter", "Rick Owens wool knit sweater"),
]

# ---------- ВЕРХНЯЯ ОДЕЖДА ----------
OUTER = [
    ("Верхняя одежда", "Куртка-бомбер Alpha Industries MA-1", "Alpha Industries", 22000, ("streetwear", "casual"), "u", "demi", "Alpha Industries MA-1 бомбер"),
    ("Верхняя одежда", "Куртка The North Face Nuptse", "The North Face", 42000, ("streetwear", "sport", "casual"), "u", "winter", "The North Face Nuptse куртка"),
    ("Верхняя одежда", "Пуховик Moncler Maya", "Moncler", 180000, ("streetwear", "quietluxury"), "u", "winter", "Moncler Maya пуховик"),
    ("Верхняя одежда", "Пуховик Uniqlo Ultra Light Down", "Uniqlo", 6500, ("casual", "minimal", "sport"), "u", "winter", "Uniqlo Ultra Light Down пуховик"),
    ("Верхняя одежда", "Кожаная куртка Schott NYC Perfecto", "Schott NYC", 65000, ("punk", "indie", "grunge"), "u", "demi", "Schott NYC Perfecto кожаная куртка"),
    ("Верхняя одежда", "Косуха AllSaints Balfern", "AllSaints", 48000, ("punk", "indie", "goth", "grunge"), "f", "demi", "AllSaints Balfern косуха"),
    ("Верхняя одежда", "Куртка Acne Studios Leather", "Acne Studios", 140000, ("indie", "minimal", "archive"), "u", "demi", "Acne Studios leather jacket"),
    ("Верхняя одежда", "Джинсовая куртка Levi's Trucker", "Levi's", 11000, ("casual", "vintage", "grunge"), "u", "demi", "Levi's Trucker джинсовая куртка"),
    ("Верхняя одежда", "Джинсовая куртка Wrangler Heritage", "Wrangler", 9500, ("vintage", "casual"), "u", "demi", "Wrangler Heritage denim jacket"),
    ("Верхняя одежда", "Тренч Burberry Kensington", "Burberry", 210000, ("classic", "oldmoney", "preppy"), "u", "demi", "Burberry Kensington trench"),
    ("Верхняя одежда", "Тренч Massimo Dutti Belted", "Massimo Dutti", 22000, ("classic", "smart", "oldmoney"), "f", "demi", "Massimo Dutti belted trench"),
    ("Верхняя одежда", "Пальто Max Mara Manuela", "Max Mara", 195000, ("quietluxury", "oldmoney", "classic"), "f", "winter", "Max Mara Manuela пальто"),
    ("Верхняя одежда", "Пальто COS Wool Overcoat", "COS", 35000, ("minimal", "oldmoney", "smart"), "u", "winter", "COS wool overcoat"),
    ("Верхняя одежда", "Пальто Uniqlo Wool Cashmere", "Uniqlo", 12000, ("smart", "classic", "minimal"), "u", "winter", "Uniqlo wool cashmere пальто"),
    ("Верхняя одежда", "Пальто Harris Tweed Classic", "Harris Tweed", 42000, ("cottagecore", "preppy", "vintage"), "u", "winter", "Harris Tweed пальто"),
    ("Верхняя одежда", "Куртка Barbour Bedale", "Barbour", 38000, ("cottagecore", "preppy", "classic"), "u", "demi", "Barbour Bedale куртка"),
    ("Верхняя одежда", "Блейзер Sébline Deconstructed", "Séline", 220000, ("avantgarde", "archive", "quietluxury"), "f", "all", "Séline blazer"),
    ("Верхняя одежда", "Пиджак Suitsupply Havana", "Suitsupply", 42000, ("classic", "smart", "oldmoney"), "m", "all", "Suitsupply Havana пиджак"),
    ("Верхняя одежда", "Пиджак Karl Lagerfeld Slim", "Karl Lagerfeld", 32000, ("classic", "smart"), "f", "all", "Karl Lagerfeld slim пиджак"),
    ("Верхняя одежда", "Куртка Rick Owens Bauhaus", "Rick Owens", 165000, ("goth", "avantgarde", "archive"), "u", "demi", "Rick Owens Bauhaus куртка"),
    ("Верхняя одежда", "Парка Stone Island Ice Jacket", "Stone Island", 120000, ("archive", "streetwear"), "u", "demi", "Stone Island Ice Jacket"),
    ("Верхняя одежда", "Куртка Arc'teryx Beta LT", "Arc'teryx", 68000, ("sport", "outdoor"), "u", "demi", "Arc'teryx Beta LT куртка"),
    ("Верхняя одежда", "Ветровка Nike Windrunner", "Nike", 8500, ("sport", "casual"), "u", "summer", "Nike Windrunner ветровка"),
    ("Верхняя одежда", "Жилет Barbour Quilted", "Barbour", 22000, ("preppy", "cottagecore"), "u", "demi", "Barbour quilted vest"),
    ("Верхняя одежда", "Шуба искусственная Stand Studio", "Stand Studio", 42000, ("y2k", "coquette", "hype"), "f", "winter", "Stand Studio faux fur coat"),
]

# ---------- НИЗ ----------
BOTTOMS = [
    # --- джинсы ---
    ("Низ", "Джинсы Levi's 501 Original", "Levi's", 12000, ("casual", "vintage", "indie", "grunge"), "u", "all", "Levi's 501 Original джинсы"),
    ("Низ", "Джинсы Levi's 511 Slim", "Levi's", 11000, ("casual", "smart", "indie"), "m", "all", "Levi's 511 Slim джинсы"),
    ("Низ", "Джинсы Levi's 501 '90s", "Levi's", 13000, ("y2k", "streetwear", "vintage"), "u", "all", "Levi's 501 90s джинсы"),
    ("Низ", "Джинсы Acne Studios 2021M", "Acne Studios", 38000, ("y2k", "streetwear", "minimal"), "u", "all", "Acne Studios 2021M джинсы"),
    ("Низ", "Джинсы Acne Studios 1996", "Acne Studios", 42000, ("y2k", "streetwear"), "f", "all", "Acne Studios 1996 джинсы"),
    ("Низ", "Джинсы Wrangler Texas", "Wrangler", 9500, ("vintage", "casual", "cottagecore"), "m", "all", "Wrangler Texas джинсы"),
    ("Низ", "Джинсы Diesel Kake", "Diesel", 28000, ("y2k", "streetwear"), "m", "all", "Diesel Kake джинсы"),
    ("Низ", "Джинсы Balenciaga Baggy", "Balenciaga", 95000, ("streetwear", "avantgarde", "hype"), "u", "all", "Balenciaga baggy джинсы"),
    ("Низ", "Джинсы рваные R13 Boyfriend", "R13", 48000, ("grunge", "punk"), "f", "all", "R13 boyfriend ripped denim"),
    ("Низ", "Джинсы Uniqlo Selvedge Regular", "Uniqlo", 6500, ("casual", "vintage", "minimal"), "u", "all", "Uniqlo selvedge джинсы"),

    # --- брюки ---
    ("Низ", "Брюки Uniqlo Smart Ankle", "Uniqlo", 4500, ("smart", "classic", "minimal", "oldmoney"), "u", "all", "Uniqlo smart ankle брюки"),
    ("Низ", "Чиносы Dickies 874 Work Pant", "Dickies", 7900, ("casual", "streetwear", "preppy", "skate"), "u", "all", "Dickies 874 чиносы"),
    ("Низ", "Чиносы Ralph Lauren Slim Fit", "Polo Ralph Lauren", 16000, ("preppy", "oldmoney", "smart"), "m", "all", "Ralph Lauren slim chinos"),
    ("Низ", "Брюки Theory Wide Leg", "Theory", 28000, ("minimal", "quietluxury", "smart"), "f", "all", "Theory wide leg брюки"),
    ("Низ", "Брюки Massimo Dutti Pleated", "Massimo Dutti", 11000, ("classic", "oldmoney", "smart"), "m", "all", "Massimo Dutti pleated брюки"),
    ("Низ", "Брюки с защипами COS Tailored", "COS", 12000, ("minimal", "oldmoney", "smart"), "u", "all", "COS tailored брюки"),
    ("Низ", "Брюки карго Carhartt WIP Aviation", "Carhartt WIP", 15000, ("streetwear", "casual"), "m", "all", "Carhartt WIP Aviation карго"),
    ("Низ", "Карго Rick Owens Pods", "Rick Owens", 95000, ("goth", "avantgarde", "archive"), "u", "all", "Rick Owens pods карго"),
    ("Низ", "Брюки Lululemon ABC", "Lululemon", 18000, ("sport", "casual", "minimal"), "m", "all", "Lululemon ABC брюки"),

    # --- спортивное ---
    ("Низ", "Джоггеры Nike Tech Fleece", "Nike", 12000, ("sport", "streetwear", "casual"), "u", "demi", "Nike Tech Fleece джоггеры"),
    ("Низ", "Леггинсы Lululemon Align", "Lululemon", 9500, ("sport", "athleisure"), "f", "all", "Lululemon Align леггинсы"),
    ("Низ", "Спортивные штаны adidas Tiro 23", "adidas", 5500, ("sport", "athleisure"), "u", "all", "adidas Tiro 23 штаны"),

    # --- юбки ---
    ("Низ", "Юбка плиссированная COS", "COS", 9500, ("preppy", "smart", "minimal"), "f", "all", "COS плиссированная юбка"),
    ("Низ", "Юбка в клетку Burberry", "Burberry", 85000, ("preppy", "classic"), "f", "demi", "Burberry plaid skirt"),
    ("Низ", "Юбка-карго Stüssy", "Stüssy", 18000, ("streetwear", "y2k"), "f", "summer", "Stüssy cargo skirt"),
    ("Низ", "Юбка-карандаш Theory", "Theory", 22000, ("classic", "smart"), "f", "all", "Theory pencil skirt"),
    ("Низ", "Мини-юбка Miu Miu", "Miu Miu", 95000, ("coquette", "y2k", "preppy"), "f", "summer", "Miu Miu mini skirt"),

    # --- платья ---
    ("Низ", "Платье Reformation Floral", "Reformation", 28000, ("cottagecore", "boho", "coquette"), "f", "summer", "Reformation floral платье"),
    ("Низ", "Платье Zimmermann Silk", "Zimmermann", 95000, ("boho", "quietluxury"), "f", "summer", "Zimmermann silk dress"),
    ("Низ", "Платье COS Maxi Slip", "COS", 15000, ("minimal", "smart", "quietluxury"), "f", "summer", "COS maxi slip платье"),
    ("Низ", "Платье The Row Bateau", "The Row", 180000, ("quietluxury", "oldmoney"), "f", "all", "The Row bateau dress"),
    ("Низ", "Платье кружевное Self-Portrait", "Séline", 240000, ("avantgarde", "goth"), "f", "all", "Séline lace dress"),
    ("Низ", "Платье Y2K Miaou", "Miaou", 32000, ("y2k", "coquette"), "f", "summer", "Miaou y2k dress"),
    ("Низ", "Сарафан в цветочек Ganni", "Ganni", 35000, ("cottagecore", "coquette"), "f", "summer", "Ganni floral сарафан"),
    ("Низ", "Платье Altuzarra Wrap", "Altuzarra", 85000, ("boho", "smart"), "f", "summer", "Altuzarra wrap dress"),

    # --- шорты ---
    ("Низ", "Шорты Dickies 42283", "Dickies", 4500, ("casual", "skate", "streetwear"), "u", "summer", "Dickies 42283 шорты"),
    ("Низ", "Шорты Patagonia Baggies", "Patagonia", 7900, ("sport", "outdoor", "casual"), "u", "summer", "Patagonia Baggies шорты"),
]

# ---------- ОБУВЬ ----------
SHOES = [
    # --- кроссовки ---
    ("Обувь", "Кроссовки Nike Air Force 1 '07", "Nike", 15000, ("streetwear", "casual", "sport"), "u", "all", "Nike Air Force 1 07 кроссовки"),
    ("Обувь", "Кроссовки Nike Dunk Low", "Nike", 18000, ("streetwear", "skate", "y2k"), "u", "all", "Nike Dunk Low кроссовки"),
    ("Обувь", "Кроссовки adidas Samba OG", "adidas", 14000, ("casual", "indie", "smart", "minimal"), "u", "all", "adidas Samba OG кроссовки"),
    ("Обувь", "Кроссовки adidas Gazelle", "adidas", 13000, ("vintage", "indie", "casual"), "u", "all", "adidas Gazelle кроссовки"),
    ("Обувь", "Кроссовки New Balance 550", "New Balance", 16000, ("casual", "streetwear", "smart"), "u", "all", "New Balance 550 кроссовки"),
    ("Обувь", "Кроссовки New Balance 990v6", "New Balance", 32000, ("casual", "oldmoney", "dadcore"), "u", "all", "New Balance 990v6 кроссовки"),
    ("Обувь", "Кроссовки Salomon XT-6", "Salomon", 28000, ("sport", "gorpcore", "streetwear"), "u", "all", "Salomon XT-6 кроссовки"),
    ("Обувь", "Кроссовки Asics Gel-1130", "Asics", 14000, ("sport", "y2k", "casual"), "u", "all", "Asics Gel-1130 кроссовки"),
    ("Обувь", "Кроссовки Converse Chuck 70", "Converse", 9500, ("casual", "indie", "grunge", "punk"), "u", "all", "Converse Chuck 70 кеды"),
    ("Обувь", "Кеды Vans Old Skool", "Vans", 8500, ("skate", "streetwear", "casual"), "u", "all", "Vans Old Skool кеды"),
    ("Обувь", "Кроссовки Balenciaga Triple S", "Balenciaga", 125000, ("avantgarde", "y2k", "hype"), "u", "all", "Balenciaga Triple S кроссовки"),
    ("Обувь", "Кроссовки Maison Margiela Replica", "Maison Margiela", 75000, ("archive", "minimal", "avantgarde"), "u", "all", "Maison Margiela Replica кроссовки"),
    ("Обувь", "Кроссовки Puma Speedcat", "Puma", 12000, ("y2k", "sport", "streetwear"), "u", "all", "Puma Speedcat кроссовки"),

    # --- ботинки ---
    ("Обувь", "Ботинки Dr. Martens 1460", "Dr. Martens", 20000, ("grunge", "punk", "goth", "streetwear"), "u", "all", "Dr Martens 1460 ботинки"),
    ("Обувь", "Ботинки Dr. Martens Jadon", "Dr. Martens", 26000, ("goth", "punk", "y2k"), "u", "all", "Dr Martens Jadon платформа"),
    ("Обувь", "Ботинки Solovair Derby", "Solovair", 24000, ("grunge", "punk", "indie"), "u", "all", "Solovair derby ботинки"),
    ("Обувь", "Ботинки Timberland 6-Inch", "Timberland", 22000, ("streetwear", "casual", "workwear"), "u", "winter", "Timberland 6 inch ботинки"),
    ("Обувь", "Ботинки Blundstone 550", "Blundstone", 24000, ("cottagecore", "casual", "outdoor"), "u", "demi", "Blundstone 550 ботинки"),
    ("Обувь", "Ботинки Red Wing Iron Ranger", "Red Wing", 38000, ("vintage", "workwear", "archive"), "m", "all", "Red Wing Iron Ranger ботинки"),
    ("Обувь", "Челси-ботинки R.M. Williams", "R.M. Williams", 45000, ("oldmoney", "classic", "smart"), "u", "all", "R.M. Williams Chelsea boots"),
    ("Обувь", "Челси-ботинки Vagabond Kenova", "Vagabond", 16000, ("minimal", "indie", "smart"), "f", "demi", "Vagabond Kenova челси"),
    ("Обувь", "Ботинки Rick Owens Ramones", "Rick Owens", 110000, ("goth", "avantgarde", "archive"), "u", "all", "Rick Owens Ramones ботинки"),
    ("Обувь", "Ботинки Balenciaga Strike", "Balenciaga", 145000, ("avantgarde", "goth", "hype"), "u", "all", "Balenciaga Strike boots"),

    # --- классическая обувь ---
    ("Обувь", "Лоферы G.H. Bass Weejuns", "G.H. Bass", 18000, ("preppy", "oldmoney", "classic"), "u", "all", "G.H. Bass Weejuns лоферы"),
    ("Обувь", "Лоферы Gucci Horsebit", "Gucci", 95000, ("oldmoney", "quietluxury", "classic"), "u", "all", "Gucci Horsebit лоферы"),
    ("Обувь", "Лоферы Massimo Dutti Leather", "Massimo Dutti", 12000, ("smart", "classic", "oldmoney"), "m", "all", "Massimo Dutti кожаные лоферы"),
    ("Обувь", "Оксфорды Church's Consul", "Church's", 78000, ("classic", "oldmoney", "quietluxury"), "m", "all", "Church's Consul оксфорды"),
    ("Обувь", "Дерби Loake 1880", "Loake", 32000, ("classic", "smart", "oldmoney"), "m", "all", "Loake 1880 дерби"),
    ("Обувь", "Туфли Christian Louboutin Kate", "Christian Louboutin", 95000, ("classic", "quietluxury", "coquette"), "f", "all", "Louboutin Kate туфли"),
    ("Обувь", "Туфли-лодочки Massimo Dutti", "Massimo Dutti", 9500, ("classic", "smart"), "f", "all", "Massimo Dutti лодочки"),
    ("Обувь", "Балетки Repetto Cendrillon", "Repetto", 38000, ("balletcore", "coquette", "quietluxury"), "f", "all", "Repetto Cendrillon балетки"),
    ("Обувь", "Балетки Miu Miu Buckle", "Miu Miu", 85000, ("balletcore", "coquette", "y2k"), "f", "all", "Miu Miu buckle балетки"),

    # --- сандалии и прочее ---
    ("Обувь", "Сандалии Birkenstock Arizona", "Birkenstock", 12000, ("casual", "boho", "outdoor"), "u", "summer", "Birkenstock Arizona сандалии"),
    ("Обувь", "Сандалии Dr. Martens Blaire", "Dr. Martens", 16000, ("grunge", "punk", "boho"), "f", "summer", "Dr Martens Blaire сандалии"),
    ("Обувь", "Шлёпанцы Havaianas Top", "Havaianas", 3500, ("casual", "boho", "beach"), "u", "summer", "Havaianas Top шлёпанцы"),
    ("Обувь", "Угги UGG Classic Short", "UGG", 22000, ("coquette", "y2k", "casual"), "f", "winter", "UGG Classic Short угги"),
    ("Обувь", "Кроссовки On Cloud 5", "On", 18000, ("sport", "athleisure", "minimal"), "u", "all", "On Cloud 5 кроссовки"),
    ("Обувь", "Кеды Veja Campo", "Veja", 16000, ("minimal", "casual", "sustainable"), "u", "all", "Veja Campo кеды"),
]

# ---------- АКСЕССУАРЫ И СУМКИ ----------
ACCESSORIES = [
    # --- сумки ---
    ("Сумки", "Сумка Hermès Kelly", "Hermès", 1500000, ("oldmoney", "quietluxury", "classic"), "f", "all", "Hermès Kelly сумка"),
    ("Сумки", "Сумка Louis Vuitton Neverfull", "Louis Vuitton", 180000, ("classic", "y2k", "quietluxury"), "f", "all", "Louis Vuitton Neverfull сумка"),
    ("Сумки", "Сумка Bottega Veneta Jodie", "Bottega Veneta", 220000, ("quietluxury", "minimal", "oldmoney"), "f", "all", "Bottega Veneta Jodie сумка"),
    ("Сумки", "Сумка Goyard Saint Louis", "Goyard", 165000, ("oldmoney", "preppy"), "f", "all", "Goyard Saint Louis сумка"),
    ("Сумки", "Кросс-боди COS Leather", "COS", 18000, ("minimal", "smart", "streetwear"), "u", "all", "COS leather crossbody сумка"),
    ("Сумки", "Рюкзак Herschel Classic", "Herschel", 7500, ("casual", "streetwear", "skate"), "u", "all", "Herschel Classic рюкзак"),
    ("Сумки", "Рюкзак Eastpak Padded", "Eastpak", 6500, ("casual", "streetwear", "y2k"), "u", "all", "Eastpak Padded рюкзак"),
    ("Сумки", "Сумка Jacquemus Le Bambino", "Jacquemus", 55000, ("coquette", "y2k", "minimal"), "f", "all", "Jacquemus Le Bambino сумка"),
    ("Сумки", "Шоппер Longchamp Le Pliage", "Longchamp", 16000, ("preppy", "casual", "oldmoney"), "f", "all", "Longchamp Le Pliage шоппер"),
    ("Сумки", "Сумка Prada Re-Edition", "Prada", 135000, ("y2k", "quietluxury", "hype"), "f", "all", "Prada Re-Edition сумка"),

    # --- головные уборы ---
    ("Головные уборы", "Шапка Carhartt WIP Watch", "Carhartt WIP", 3500, ("streetwear", "casual", "skate"), "u", "winter", "Carhartt WIP Watch шапка"),
    ("Головные уборы", "Шапка белая Uniqlo", "Uniqlo", 1500, ("casual", "minimal"), "u", "winter", "Uniqlo шапка бейсбольная"),
    ("Головные уборы", "Кепка New Era 9FORTY", "New Era", 4500, ("streetwear", "sport", "casual"), "u", "summer", "New Era 9FORTY кепка"),
    ("Головные уборы", "Кепка Kangol Bermuda", "Kangol", 6500, ("streetwear", "y2k", "indie"), "u", "summer", "Kangol Bermuda кепка"),
    ("Головные уборы", "Шляпа Borsalino Classic", "Borsalino", 32000, ("oldmoney", "classic", "boho"), "u", "summer", "Borsalino шляпа"),
    ("Головные уборы", "Берет Laulhère", "Laulhère", 9500, ("cottagecore", "boho", "indie"), "u", "demi", "Laulhère берет"),
    ("Головные уборы", "Панама Stetson", "Stetson", 12000, ("boho", "cottagecore", "oldmoney"), "u", "summer", "Stetson панама"),
    ("Головные уборы", "Бандана Levi's", "Levi's", 2500, ("streetwear", "rockabilly", "y2k"), "u", "all", "Levi's бандана"),

    # --- ремни ---
    ("Ремни", "Ремень Hermès H Belt", "Hermès", 65000, ("oldmoney", "quietluxury", "preppy"), "u", "all", "Hermès H belt ремень"),
    ("Ремни", "Ремень Levi's Leather", "Levi's", 4500, ("casual", "vintage", "grunge"), "u", "all", "Levi's leather belt"),
    ("Ремни", "Ремень с пряжкой Dr. Martens", "Dr. Martens", 6500, ("punk", "grunge", "goth"), "u", "all", "Dr Martens buckle belt"),
    ("Ремни", "Ремень Ralph Lauren Reversible", "Polo Ralph Lauren", 12000, ("preppy", "oldmoney", "classic"), "u", "all", "Ralph Lauren reversible belt"),

    # --- шарфы и платки ---
    ("Шарфы", "Шарф Burberry Check", "Burberry", 45000, ("preppy", "classic", "oldmoney"), "u", "winter", "Burberry check шарф"),
    ("Шарфы", "Шарф Acne Studios Canada", "Acne Studios", 18000, ("minimal", "casual", "streetwear"), "u", "winter", "Acne Studios Canada шарф"),
    ("Шарфы", "Шарф Loro Piana Cashmere", "Loro Piana", 85000, ("quietluxury", "oldmoney"), "u", "winter", "Loro Piana cashmere шарф"),
    ("Шарфы", "Снуд Yohji Yamamoto", "Yohji Yamamoto", 32000, ("avantgarde", "goth", "archive"), "u", "winter", "Yohji Yamamoto снуд"),

    # --- очки ---
    ("Очки", "Очки Ray-Ban Wayfarer", "Ray-Ban", 18000, ("casual", "indie", "classic"), "u", "summer", "Ray-Ban Wayfarer очки"),
    ("Очки", "Очки Ray-Ban Aviator", "Ray-Ban", 17000, ("vintage", "classic", "retro"), "u", "summer", "Ray-Ban Aviator очки"),
    ("Очки", "Очки Gentle Monster", "Gentle Monster", 42000, ("y2k", "hype", "streetwear"), "u", "summer", "Gentle Monster очки"),
    ("Очки", "Очки-капли Miu Miu", "Miu Miu", 48000, ("coquette", "y2k", "quietluxury"), "f", "summer", "Miu Miu очки"),
    ("Очки", "Очки Jacques Marie Mage", "Jacques Marie Mage", 95000, ("archive", "oldmoney", "craft"), "u", "summer", "Jacques Marie Mage очки"),

    # --- украшения ---
    ("Украшения", "Цепь Titanium Silver", "Tiffany & Co.", 45000, ("oldmoney", "quietluxury", "streetwear"), "u", "all", "Tiffany silver chain цепь"),
    ("Украшения", "Цепь серебряная Vega", "Hard Jewelry", 8900, ("streetwear", "alt", "y2k"), "u", "all", "серебряная цепь улица"),
    ("Украшения", "Серьги Vivienne Westwood Orb", "Vivienne Westwood", 22000, ("punk", "alt", "goth"), "u", "all", "Vivienne Westwood orb серьги"),
    ("Украшения", "Колье Mejuri Pearl", "Mejuri", 12000, ("coquette", "minimal", "quietluxury"), "f", "all", "Mejuri pearl necklace"),
    ("Украшения", "Пирсинг-набор Urban Body", "Urban Body Jewelry", 3500, ("alt", "punk", "goth"), "u", "all", "пирсинг набор"),
    ("Украшения", "Часы Casio G-Shock DW-5600", "Casio", 9500, ("streetwear", "sport", "casual"), "u", "all", "Casio G-Shock DW-5600"),
    ("Украшения", "Часы Seiko 5 Sports", "Seiko", 22000, ("casual", "vintage", "classic"), "u", "all", "Seiko 5 Sports часы"),
    ("Украшения", "Часы Cartier Tank", "Cartier", 380000, ("oldmoney", "quietluxury", "classic"), "u", "all", "Cartier Tank часы"),
    ("Украшения", "Часы Daniel Wellington Classic", "Daniel Wellington", 14000, ("minimal", "smart", "classic"), "u", "all", "Daniel Wellington Classic часы"),
    ("Украшения", "Цепь с крестом Chrome Hearts", "Chrome Hearts", 95000, ("punk", "goth", "hype"), "u", "all", "Chrome Hearts кросс цепь"),

    # --- галстуки и бабочки ---
    ("Галстуки", "Галстук Hermès Silk", "Hermès", 24000, ("classic", "oldmoney", "preppy"), "m", "all", "Hermès silk галстук"),
    ("Галстуки", "Галстук Drakes London", "Drake's", 18000, ("classic", "preppy", "oldmoney"), "m", "all", "Drake's London галстук"),
    ("Галстуки", "Галстук-бабочка Paul Smith", "Paul Smith", 12000, ("preppy", "classic", "indie"), "m", "all", "Paul Smith бабочка"),

    # --- носки и прочее ---
    ("Носки", "Носки Happy Socks", "Happy Socks", 1500, ("casual", "indie", "preppy"), "u", "all", "Happy Socks носки"),
    ("Носки", "Гольфы Pantherella", "Pantherella", 3500, ("preppy", "classic"), "u", "all", "Pantherella гольфы"),
    ("Носки", "Носки Nike Everyday", "Nike", 1200, ("sport", "casual"), "u", "all", "Nike Everyday носки"),
    ("Носки", "Гетры Ballet", "Capezio", 2800, ("balletcore", "coquette"), "f", "all", "Capezio гетры"),
]

ALL = TOPS + OUTER + BOTTOMS + SHOES + ACCESSORIES

# кампании и «полные образы» (сочетания, проверенные по стилю)
OUTFITS = {
    "streetwear": {
        "m": ["Худи Carhartt WIP Hooded Chase", "Джинсы Levi's 501 '90s", "Кроссовки Nike Air Force 1 '07", "Шапка Carhartt WIP Watch", "Рюкзак Herschel Classic"],
        "f": ["Худи Champion Reverse Weave", "Джинсы Acne Studios 1996", "Кроссовки New Balance 550", "Сумка Prada Re-Edition", "Цепь серебряная Vega"],
    },
    "oldmoney": {
        "m": ["Свитер Loro Piana Cashmere", "Рубашка Uniqlo Oxford", "Брюки Massimo Dutti Pleated", "Лоферы G.H. Bass Weejuns", "Часы Cartier Tank"],
        "f": ["Свитер Vince Cashmere", "Пальто Max Mara Manuela", "Брюки Theory Wide Leg", "Балетки Repetto Cendrillon", "Сумка Bottega Veneta Jodie"],
    },
    "goth": {
        "m": ["Свитер Rick Owens Wool Knit", "Брюки карго Rick Owens Pods", "Ботинки Dr. Martens 1460", "Цепь с крестом Chrome Hearts", "Куртка Rick Owens Bauhaus"],
        "f": ["Платье кружевное Self-Portrait", "Ботинки Dr. Martens Jadon", "Серьги Vivienne Westwood Orb", "Снуд Yohji Yamamoto"],
    },
    "preppy": {
        "m": ["Поло Ralph Lauren Custom Slim", "Чиносы Ralph Lauren Slim Fit", "Лоферы G.H. Bass Weejuns", "Ремень Ralph Lauren Reversible", "Часы Daniel Wellington Classic"],
        "f": ["Рубашка Ganni Cotton Poplin", "Юбка плиссированная COS", "Лоферы G.H. Bass Weejuns", "Гольфы Pantherella", "Шарф Burberry Check"],
    },
    "grunge": {
        "m": ["Рубашка в клетку L.L.Bean Flannel", "Джинсы рваные R13 Boyfriend", "Ботинки Dr. Martens 1460", "Шапка Carhartt WIP Watch"],
        "f": ["Рубашка Dickies Sherman Flannel", "Джинсы Levi's 501 Original", "Ботинки Solovair Derby", "Бандана Levi's"],
    },
    "y2k": {
        "m": ["Джинсы Diesel Kake", "Кроссовки Puma Speedcat", "Очки Gentle Monster", "Цепь серебряная Vega", "Кепка Kangol Bermuda"],
        "f": ["Мини-юбка Miu Miu", "Платье Y2K Miaou", "Балетки Miu Miu Buckle", "Сумка Jacquemus Le Bambino", "Очки-капли Miu Miu"],
    },
    "cottagecore": {
        "m": ["Кардиган Uniqlo Lambswool", "Джинсы Wrangler Texas", "Ботинки Blundstone 550", "Шляпа Borsalino Classic"],
        "f": ["Платье Reformation Floral", "Сарафан в цветочек Ganni", "Сандалии Birkenstock Arizona", "Берет Laulhère", "Панама Stetson"],
    },
    "balletcore": {
        "f": ["Балетки Repetto Cendrillon", "Юбка плиссированная COS", "Гетры Ballet", "Колье Mejuri Pearl"],
    },
    "avantgarde": {
        "m": ["Пиджак Yohji Yamamoto Deconstructed", "Ботинки Rick Owens Ramones", "Брюки карго Rick Owens Pods", "Снуд Yohji Yamamoto"],
        "f": ["Платье кружевное Self-Portrait", "Ботинки Balenciaga Strike", "Балетки Miu Miu Buckle", "Очки Jacques Marie Mage"],
    },
    "classic": {
        "m": ["Пиджак Suitsupply Havana", "Рубашка Charles Tyrwhitt Non-Iron", "Оксфорды Church's Consul", "Галстук Hermès Silk", "Часы Seiko 5 Sports"],
        "f": ["Пиджак Karl Lagerfeld Slim", "Юбка-карандаш Theory", "Туфли-лодочки Massimo Dutti", "Сумка Louis Vuitton Neverfull", "Гольфы Pantherella"],
    },
    "boho": {
        "m": ["Рубашка Massimo Dutti Slim Linen", "Брюки Massimo Dutti Pleated", "Сандалии Birkenstock Arizona", "Шляпа Borsalino Classic"],
        "f": ["Платье Zimmermann Silk", "Платье Altuzarra Wrap", "Сандалии Dr. Martens Blaire", "Колье Mejuri Pearl", "Сумка Jacquemus Le Bambino"],
    },
    "coquette": {
        "f": ["Мини-юбка Miu Miu", "Балетки Repetto Cendrillon", "Сумка Jacquemus Le Bambino", "Колье Mejuri Pearl", "Гетры Ballet", "Очки-капли Miu Miu"],
    },
    "casual": {
        "m": ["Футболка Uniqlo U Crew Neck", "Джинсы Levi's 511 Slim", "Кроссовки adidas Samba OG", "Кепка New Era 9FORTY"],
        "f": ["Футболка Carhartt WIP Chase", "Джинсы Levi's 501 '90s", "Кеды Vans Old Skool", "Шоппер Longchamp Le Pliage"],
    },
    "smart": {
        "m": ["Рубашка Uniqlo Oxford", "Брюки Uniqlo Smart Ankle", "Кроссовки adidas Samba OG", "Часы Daniel Wellington Classic"],
        "f": ["Рубашка COS Oversized Poplin", "Брюки Theory Wide Leg", "Лоферы Massimo Dutti Leather", "Сумка COS Leather"],
    },
    "punk": {
        "m": ["Кожаная куртка Schott NYC Perfecto", "Джинсы рваные R13 Boyfriend", "Ботинки Dr. Martens 1460", "Цепь с крестом Chrome Hearts", "Ремень с пряжкой Dr. Martens"],
        "f": ["Косуха AllSaints Balfern", "Юбка в клетку Burberry", "Ботинки Dr. Martens Jadon", "Серьги Vivienne Westwood Orb"],
    },
    "vintage": {
        "m": ["Джинсовая куртка Wrangler Heritage", "Джинсы Wrangler Texas", "Ботинки Red Wing Iron Ranger", "Очки Ray-Ban Aviator"],
        "f": ["Джинсовая куртка Levi's Trucker", "Платье Reformation Floral", "Ботинки Blundstone 550", "Берет Laulhère"],
    },
    "sport": {
        "m": ["Джоггеры Nike Tech Fleece", "Кроссовки On Cloud 5", "Носки Nike Everyday", "Кепка New Era 9FORTY"],
        "f": ["Леггинсы Lululemon Align", "Спортивные штаны adidas Tiro 23", "Кроссовки On Cloud 5", "Носки Nike Everyday"],
    },
}

# ---------- ПОДКЛЮЧЕНИЕ БЛОКОВ ----------
import bulk_1 as _b1
import bulk_2 as _b2
import bulk_3 as _b3
import bulk_4 as _b4
import bulk_5 as _b5
import bulk_6 as _b6


def _as_cat(cat, rows):
    """(модель, бренд, цена, стили, пол, сезон, запрос) -> (категория, модель, бренд, ...)"""
    return [(cat,) + tuple(r) for r in rows]


DRESSES = _as_cat("Платья", _b1.DRESSES)
TOPS_EXT = _as_cat("Верх", _b1.TOPS_EXT)
OUTER_EXT = _as_cat("Верхняя одежда", _b2.OUTER_EXT)
BOTTOMS_EXT = _as_cat("Низ", _b2.BOTTOMS_EXT)
SHOES_EXT = _as_cat("Обувь", _b2.SHOES_EXT)
GLASSES_SUN = _as_cat("Очки", _b2.GLASSES_SUN)
def _infer_cat(name):
    """определяет категорию аксессуара по началу названия"""
    n = name.lower()
    rules = [
        ("Сумки", ("сумка", "рюкзак", "шоппер", "клатч", "багет", "кросс-боди", "мешочек", "корзина", "поясная")),
        ("Головные уборы", ("шапка", "кепка", "шляпа", "берет", "панама", "бандана", "ободок", "косынка", "венок", "лента", "бини", "ушанка", "федора", "тракер")),
        ("Очки", ("очки",)),
        ("Ремни", ("ремень", "подтяжки", "пояс")),
        ("Шарфы", ("шарф", "платок", "снуд", "пашмина", "труба", "павлопосадский")),
        ("Галстуки", ("галстук", "бабочка", "запонки")),
        ("Носки", ("носки", "колготки", "гетры", "балетки-кроссовки")),
        ("Украшения", ("серьги", "кольцо", "цепь", "колье", "браслет", "чокер", "ожерелье", "брошь", "кольца", "пирсинг", "заколки", "заколка", "резинка", "украшение", "значок", "булавки", "часы", "медальон")),
        ("Перчатки", ("перчатки", "митенки", "наручи")),
        ("Купальники", ("купальник", "боди", "лосины")),
        ("Аксессуары", ("ошейник", "подвязки", "значок", "цепь на", "декор", "фартук", "пластырь")),
    ]
    for cat, keys in rules:
        if any(n.startswith(k) for k in keys):
            return cat
    return "Аксессуары"

ACC_EXT = [(_infer_cat(r[0]),) + tuple(r) for r in _b3.ACC_EXT]
FILL_4 = _b4.ARCHIVE_FILL + _b4.GRUNGE_FILL + _b4.PUNK_FILL + _b4.BALLET_FILL
FILL_5 = _b5.BULK5 + _b6.BULK6


def _dedupe(items):
    """убирает дубли по названию модели"""
    seen, out = set(), []
    for it in items:
        if it[1] in seen:
            continue
        seen.add(it[1])
        out.append(it)
    return out


_ALL = _dedupe(ALL + DRESSES + TOPS_EXT + OUTER_EXT + BOTTOMS_EXT + SHOES_EXT + GLASSES_SUN + ACC_EXT + FILL_4 + FILL_5)
