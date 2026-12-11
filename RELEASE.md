# StyleSense — состояние релиза

**Прод:** https://stylesense-stylefinder-site.vercel.app
**Версия движка:** v32
**Каталог:** 2110 вещей, у каждой проверенный товарный кадр
**Обновлено:** 2026-12-12

---

## v32 — цены убраны полностью, отбор стал строже

### 1. Цены и бюджет вычищены из движка и интерфейса

Убрано насовсем: бюджетная логика в `core.js` (`priceFit`, `budgetTargets`, `minCost`,
`storePrice`, `priceNoise`, `opts.cap`), ползунок бюджета, итоговая сумма, «Стоимость образа»,
предупреждения о превышении, все «₽» на странице. В карточке вещи остались только фото,
бренд, название и кнопки-ссылки на магазины — **без единой цифры**.

Причина: цена в каталоге демонстрационная и не совпадает с реальной, а как сигнал она
вредна — при равном соответствии дешёвая вещь выигрывала у уместной. Это и был корень
жалоб «в архив подмешивается масс-маркет».

`build(style, gender, season)` больше не принимает бюджет. `replaceItem` — тоже.
API: `{style, gender, season, items, adapted, borrowed, warns, log}`.

### 2. Найдены и закрыты четыре дыры в отборе

Прогон 20 стилей × пол × сезон с проверкой каждой вещи на соответствие стилю выявил:

**а) У аксессуаров не было бренд-зоны.** Сумка Aspinal of London (дом classic) спокойно
попадала в alt и avant-garde, потому что `BRAND_HOME` описывал только одежду. Добавлены
~30 домов и марок аксессуаров (Hermès, LV, Gucci, Prada, Loewe, Chloé, Gentle Monster,
Timberland, Free People…), а для чужих брендов в аксессуарах введён отдельный, более мягкий
штраф (−26 в строгих стилях, −14 в остальных) — сумка всё-таки не «стилеобразующая».

**б) Добор из соседнего стиля не проверялся на родной стиль.** `borrow()` брал первую
попавшуюся вещь из стиля-соседа и ставил её в образ без проверки. Так в balletcore появились
сандалии Birkenstock с соответствием **−73**, а в punk — кимоно с бахромой. Теперь вещь из
соседнего стиля должна быть пригодна и в исходном: планка 4 для одежды, 3 для аксессуаров.
Итог: доборов стало 0 — образы собираются только из «своих» вещей.

**в) Формальность аксессуаров считалась как у платья.** Слово «атлас» в названии поднимало
формальность до 6 — уровня вечернего платья. Атласный ободок за 1290 ₽ конфликтовал с
пачкой и колготками. Материалы (атлас, кружево, шёлк) теперь дают 5, а не 6; головные уборы,
колготки, ремни, очки и украшения ограничены 4; в проверке пары «мелочь + наряд» допуск по
разнице формальностей ослаблен. Заодно льняное платье-сарафан перестало считаться вечерним
(было 5, стало 3) — оно больше не «ссорится» с сандалиями.

**г) Филлерные бренды маркетплейса выигрывали по алфавиту.** При равном соответствии
(10.4 против 10.4) «Брюки Face Code Lamoda Exclusive Pants» вставали в indie sleaze раньше
«Джинсы Zara Wide Leg». Face Code, Lamoda, Oodji, Zolla добавлены в псевдо-бренды.

### 3. Проверка

| Показатель | До правок | После |
|---|---|---|
| Конфликтов в образах | 2 | **0** |
| Доборов из соседних стилей | 16 из 180 | **0** |
| Вещей с соответствием ниже порога | 12 | **0** |
| Сборок с меньше чем 4 вещами | 1 | **0** |
| Пустых сборок | 0 | **0** |

Тестовый прогон после правок: **180 сборок** (20 стилей × 3 пола × 3 сезона),
233 уникальные вещи, ни одной чужой. UI: 0 «₽», 0 ошибок JS, ползунка бюджета нет.

Ключевые образы: archive — Junya Watanabe, Raf Simons, Kiko Kostadinov, Margiela Tabi,
Rick Owens ×2, Ann Demeulemeester; grunge — фланель Urban Outfitters, Nirvana, Levi's 501 DIY,
Dr. Martens ×3; classic — Uniqlo Oxford, лоферы Gucci, сумка Aspinal, Ray-Ban, ремень Vanzetti.

---

## v31 — движок на профилях стилей (главная замена)

Причина: алгоритм собирал «случайный набор» — вещи соседних стилей, лишние аксессуары,
конфликты принтов и цветов. Задача — чтобы состав, типы и цвета соответствовали стилю,
а не только тег вещи.

### Что внутри

**20 профилей стилей** (`STYLE_PROFILE`, ключ — тег каталога). У каждого:
`form` 0–7 (целевая формальность), `pal` (желаемые цвета), `avoid` (недопустимые),
`words` (словарь, ядро весит больше хвоста), `ban` (стоп-слова → −100).

**Бренд-зоны** (`BRAND_HOME`, `BRAND_STRICT`, `SPORT_BRANDS`, `EVERYWHERE`):
каталог прощает ошибки тегов, поэтому бренд решает. Restyle/Killstar/Punk Rave — только
goth/alt/punk. Simone Rocha — coquette/balletcore. Toteme/The Row/Cartier/Hermès — old money
и classic. Nike/adidas/Puma/Fila/Swatch/Casio/Oakley — никогда в формальных стилях.
Uniqlo/COS/Zara/H&M/Ray-Ban/Levi's — везде.

**Строгий порог допуска** `ACCEPT=4`: вещь ниже — не попадает в образ. `borrow`
из соседнего стиля включается только когда в своей категории не осталось ничего.

**Убран лишний шум:** аксессуары ограничены тремя слотами (сумка, ремень, очки + сезонное
головное), аксессуар с конфликтом против тела образа отбрасывается целиком.

**Конфликты:**
- принты: клетка + клетка и полоска + полоска → −40 (несовместимо);
- цвета: таблицы `COLOR_OK`/`COLOR_BAD`, штраф за кислотные тона в сдержанных палитрах;
- формальность: разрыв ≥4 пунктов между вещами → −9;
- вечернее × спортивное → −9;
- галстук без пиджака → −12.

**Слот верхней одежды** для indie / punk / grunge / alt / archive / streetwear / avant-garde:
косуха или куртка — несущая часть образа, а не опция. Платье берётся только если пары
верх+низ в стиле нет; для coquette / cottagecore / balletcore платье остаётся основой.

### Проверка

| прогон | результат |
|---|---|
| 180 сборок (20 стилей × 3 пола × 3 сезона) | 0 пустых, 14 с добором, 265 уникальных вещей |
| аксессуаров больше 4 в образе | 0 |
| EN-версия | без кириллицы |
| JS-ошибки локально и в проде | нет |

### Примеры (женский образ, круглый год)

- **indie** — косуха + худи Vans + чёрные джинсы + кеды Converse + сумка Ottolinger
- **grunge** — куртка-фланель клетка + футболка Soundgarden + рваные чёрные джинсы + Dr. Martens 1460
- **goth** — худи Restyle Occult + юбка Killstar + Dr. Martens в шипах + сумка-гроб Killstar
- **preppy** — оксфорд + юбка Ralph Lauren Plaid + лоферы G.H. Bass + сумка Ralph Lauren
- **old money** — кардиган Toteme + чиносы + лоферы Gucci Horsebit + сумка Paloma Wool
- **cottagecore** — белое льняное платье + Birkenstock + плетёная корзина
- **avant-garde** — деконструированный пиджак Yohji + свитер оверсайз + юбка Junya Watanabe + Crocs Balenciaga

### Фикс категорий каталога

Найдены и исправлены 11 вещей не в своей категории: «Туфли-лодочки» (Massimo Dutti,
Jimmy Choo, Louboutin) лежали в очках (Y), «Очки узкие Y2K» — в обуви (S),
жилеты Patagonia и The North Face, куртки Rick Owens / Stone Island, бомбер Junya,
жилет кожаный — в верхе (T) вместо верхней одежды (O),
«Балетки-кроссовки Puma Speedcat Ballet» — в аксессуарах (C) вместо обуви (S).

---

## v31.1 — честный archive

Жалоба: «archive собирается из неподходящих вещей». Разобрался в причинах — их было три,
и все в данных, а не в нехватке вещей.

**1. Бренд «Archive» — это филлер, а не бренд.** В каталоге так помечены 51 безымянная
вещь (курьёзно, что их же я занёс в список «универсальных» брендов, поэтому они проходили
фильтр). Теперь `PSEUDO_BRANDS` — это ярлык «бренда нет», и в archive он не проходит вовсе
(−26), в grunge/punk почти не мешает (−5), потому что там нужны как раз мерч-вещи без бренда.

**2. Мимикрия под дизайнеров.** Пять вещей называют в заголовке Yohji, Chrome Hearts или
Opium, а бренд у них «Archive». Детектор `impersonates()` сравнивает имя и бренд и снимает 70
баллов. «Пуховик Alaska Yohji Type» ушёл в −54.

**3. Масс-маркет с тегом archive.** Отдельная беда: десятки вещей Befree, Zara, H&M, Bershka,
Face Code несли тег `ar` (в основном `avar` — «авангард + архив»), хотя никакого архива в них нет.
Введён `BRAND_ONLY = { archive: 1 }`: в archive нейтральные марки не берутся (−80).

Плюс описан mid-tier: C.P. Company, A-COLD-WALL*, Ader Error, Coperni, Maharishi, Marine Serre,
Dries Van Noten, Proenza Schouler, Andersson Bell, Wooyoungmi, Études, And Wander, Onitsuka Tiger.

**Побочно:** grunge получил бренд-строгость — Killstar/Restyle/Punk Rave в него больше не
проходят, зато добавлены имена групп (Nirvana, Soundgarden, Pearl Jam, Sex Pistols, The Clash…),
чтобы мерч-футболки проходили честно, а не за счёт тега.

Как теперь выглядит archive (женский, круглый год):
Raf Simons + Margiela + Kiko Kostadinov + Margiela Tabi + Rick Owens + Issey Miyake.
При бюджете 150 000 ₽ — A-COLD-WALL* + Ader Error + True Religion + Arc'teryx.
Grunge: фланель Urban Outfitters + футболка Soundgarden + рваные Levi's 501 DIY + Dr. Martens.

---

## История: v24 и ранее

## Что изменилось в v24 относительно v23

Главная работа — **гигиена фото**. В v23 треть карточек показывала людей-моделей,
коллажи и просто чужие вещи, потому что поиск картинок брал первый похожий кадр.

### Детектор «в кадре человек»
Три независимых признака, любой из которых отбраковывает кадр:

| признак | что ловит | где живёт |
|---|---|---|
| каскады лиц OpenCV (`frontalface`, `profileface`, порог 1.05/3) | лицо в верхней пятой части кадра | `add_items.has_person` |
| кожа в верхней полосе (`top_skin` > 0.03) | человека с обрезанной головой (шея, плечи) | `add_items.top_skin` |
| кожа в середине кадра (`mid_skin` > 0.30) | торс и руки, когда голова вне кадра | `add_items.mid_skin` |

Старый HSV-фильтр (`skin > 0.22`) оставлен, но он не видел тёмную кожу и пропускал
моделей в чёрном. Новые три признака ловят их независимо от тона кожи.

### Ранжирование выдачи поиска
В `imgpipe._rank` добавлены:
- штраф −3.0, если в заголовке картинки `model / wearing / outfit / lookbook / образ / на модели`;
- бонус +1.5 за `product / white background / flat lay / на белом фоне`.

Плюс к запросу добавляется `product white background` — это дало самый большой прирост:
из 18 перекачанных кадров 16 стали чистыми товарными вместо 4.

### Проверка соответствия кадра вещи
`title_check.py` сверяет **подтип** вещи с заголовком картинки: «Кольцо Rick Owens»
не принимает фото «Pyramid Charm **Necklace**». Синонимы (чиносы≈брюки, лоферы≈туфли,
кеды≈кроссовки, берет≈шапка, худи≈свитшот) прописаны как допустимые.

### Карта «бренд × категория»
`brand_fix.py`: у бренда есть сегмент, за пределы которого он не выходит.
Убраны пары вроде «Платье Mini **Dickies**», «Очки Oval **Carhartt**»,
«Пальто Long **Vans**», «Ботинки Iron Ranger **Wolford**».
Универмаги (Zara, COS, Uniqlo, H&M, Massimo Dutti) остаются широкими.

### Перекачка
`refetch.py` берёт записи с забракованным кадром, удаляет файл, ищет заново
с товарным запросом. Итог трёх прогонов:
- **перекачано 75** — новый кадр чистый, цвет пересчитан;
- **снято 95** — чистого кадра нет, вещь убрана из каталога (лучше меньше, но без обмана).

---

## Что сохранилось из v23 (движок сочетаемости)

Профиль вещи (sport/casual/smart/evening, формальность 0–7), `pairPenalty`,
`styleMismatch` (HAT_STYLE, тяжёлые ботинки/фурнитура), сборка:
обувь-якорь → minCost → аксессуары в кошельке 22 % → гармонизация ≤3 раундов
с `run.tried` → `tooLow` по собственному тегу.

Веса категорий: O30 T20 D25 B15 S25 G12 J8 H4 Y8 R4 F6 P4 K4 C2.
Магазины: avito/lamoda/wb/ozon; ≥10k +asos/zalando; ≥30k +poizon/farfetch/ssense.
Детерминизм сохранён.

---

## Структура репозитория (важно)

```
stylefinder/
├── site/
│   ├── index.html      ← прод отдаёт ЭТО (outputDirectory = "site")
│   └── photos/*.webp   ← фото для самой страницы
└── photos/*.webp       ← ОТСЮДА берёт jsDelivr (PHOTO_CDN в index.html)
```

**Обе папки photos должны быть синхронизированы.** jsDelivr настроен на корень:
`https://cdn.jsdelivr.net/gh/dosherrk/stylefinder/photos/<pid>.webp`.
В v24 это была главная засада: фото лежали только в `site/photos`, и на проде
были битые картинки, пока корень не синхронизировали (коммит 3060d89).

---

## Деплой (рецепт, проверен)

```
create_deployment
  project:          prj_sTkki3YlXUiAxVwZL1bdr4LFIAk2   (stylefinder, team Stylefinder Site)
  team_id:          team_IXITaEQpRtXzAV6iHR3JUi1F
  git_source:       {"type":"github","ref":"main","repoId":1491665895}
  target:           production
  project_settings: '{"outputDirectory": "site"}'        ← строго строкой, не объектом
```

Создание деплоев у проекта выключено автотриггером — пуш сам сборку **не** запускает,
только ручной `create_deployment`.

---

## Проверки перед релизом

1. `python3 validate.py` — у каждой записи есть файл фото 420×560, нет битых,
   нет дублей pid и имён, все цены и категории валидны.
2. `node test/local_full.js` — локальный прогон: конструктор, образ, фото.
3. `node prod_check.js` — прод: количество вещей, версия движка, сборка образа,
   сколько фото реально загрузилось, «Заменить», ошибки JS и ответы ≥400.

## Результат прогона на проде (v24)

```
ПРОД:  1391 вещей, engine v24, цвет у 1316
ОБРАЗ: 57 990 ₽ / 8 вещей
ФОТО:  8/8 загружено
ЗАМЕНА: 59 900 ₽ / 8 вещей
ОШИБОК JS: нет | битых запросов: нет
```

Скриншот: `test/prod_v23.png` (последний прод-скрин, конструктор образа).

---

## Что осталось

- ~300 записей из старых 1202 ещё не прошли перекачку — очередь `refetch.py`,
  они либо получат чистый кадр, либо снимаются с публикации.
- Платья покрыты слабо: 92 на 19 стилей, в `streetwear m` и `balletcore m` дефицит
  структурный (мужских платьев не бывает, но и в женских слотах мало).
- Цель 5367 вещей пока не достигнута: 1391 сейчас, план генерации на 2852 позиции
  лежит в `catalog_plan.json`.

## v26 — первая партия вещей с Авито

**Прод:** https://stylesense-stylefinder-site.vercel.app (запасной: https://stylefinder-swart.vercel.app)

- +52 вещи с Авито: кожаные куртки (Chevignon, Redskins, Levi's, Strellson, Pelle 90-х),
  аляски 80–90-х, косухи, джинсы bootcut/baggy, худи (Champion, Nipless, Supreme),
  кроссовки (Adidas Vintage/Bounce/Climacool, Buffalo), сумки, очки, шапки.
- Реплики (Chrome Hearts, Jaded London, Number Nine type) идут под брендом **Archive** —
  чужой бренд в названии не стоит, решение пользователя.
- Настоящий винтаж сохраняет бренд (Chevignon, Redskins, Levi's, Adidas, Champion...).
- У каждой вещи товарный кадр без людей, цвет посчитан по кадру (k-means/HSV).
- Каталог: **1443 вещи** (было 1391). Фото: 1445 в photos/.
- Источник данных: индексированная выдача Авито через поиск (прямой доступ 429/403).
  Манифест соответствия: `photos/avito_manifest.json`.

## v27 — закрытие тонких клеток «стиль × категория»

**Прод:** https://stylesense-stylefinder-site.vercel.app

Стратегия — вариант В: дефицит берём с Авито, объём — из магазинов.

- **+99 вещей**, каталог **1542** (было 1443).
- Закрыты **все 29 тонких клеток**: в каждой теперь 10+ вещей (одна осталась на 9 — шум).
- Спортивные платья (Lamoda): Nike Court Advantage, Nike NSW, adidas WOW Pro,
  Billabong, Roxy, EA7 Tennis, Under Armour Motion, Beach Riot.
- Сумки Mango: DIANA, BAYA, CANNES, LIENZO, VAL, TWIGGY, PENGO, LOIR.
- Винтажные сумки с Авито: Jean Paul Gaultier, Vivienne Westwood, Bimbo, Paul Costelloe.
- Альт/готика: Killstar, Restyle, Disturbia; готические платья, пачка, корсетные вещи с Авито.
- Preppy-платья: Ralph Lauren, Tommy Hilfiger, Gant, Uniqlo.
- Балеткор/coquette верх: тренч, пальто-кокон, мохеровый кардиган, шубка.
- Приёмка: 2 контактных листа на 96 кадров → забраковано 14 (макро-фрагменты,
  водяные знаки, люди в кадре) → пересняты точечными запросами.

## v28 — «масса»: верх, низ, обувь (+206)

**Прод:** https://stylesense-stylefinder-site.vercel.app

Каталог **1748** (было 1542). Стили сбалансированы: 114–285 вещей на стиль.

- **Верх (+126)**: футболки, лонгсливы, худи — Uniqlo U Airism/Supima, COS,
  Carhartt WIP Chase, Champion Reverse Weave, Nike Club, adidas Trefoil, Stüssy,
  Levi's Batwing, Dickies, Ralph Lauren, Tommy Hilfiger, Lacoste, Vans, GAP,
  H&M, Mango, Bershka, Befree, SELA.
- **Низ (+100)**: джинсы Levi's 501/505/512/551Z, Wrangler Texas, Lee Brooklyn,
  Carhartt Newel, Dickies, Colin's, Tom Tailor, Cave, Muzzo, JOTO, Bochetti,
  Face Code, Two Barrels, Zara Flared, H&M, Bershka; брюки Massimo Dutti,
  Uniqlo Smart Ankle, Dickies 874, Carhartt Master, Lime, Love Republic, GLY,
  oodji, O'STIN; юбки Zara, Mango, Tom Tailor, Befree, SELA, UO.
- **Обувь (+64)**: New Balance 530/574/9060/1906R, Vans Old Skool/Knu Skool/
  Authentic/Sk8-Hi, Converse Chuck 70/All Star/One Star, Nike AF1/Dunk/Air Max 90,
  adidas Samba/Gazelle/Campus/Superstar, Puma Suede/Speedcat, Reebok Club C 85,
  Salomon XT-6, Asics Gel-1130/Gel-Kayano 14, Onitsuka Tiger Mexico 66, Veja,
  Saucony, Dr. Martens 1460/Jadon, Timberland 6-Inch, Caterpillar, Buffalo.
- Приёмка: 4 контактных листа на 219 кадров → забраковано 26 (реклама стирального
  порошка, реклама глазной клиники, манго вместо юбки, макро денима, человек в кадре,
  коллажи) → пересняты.

## v29 — верхняя одежда и сумки (+131)

**Прод:** https://stylesense-stylefinder-site.vercel.app
Каталог **1879** (было 1748). O 198→262, G 187→225, T 337→349, B 300→317.

- **Верхняя одежда (+64)**: пуховики The North Face Retro/1996 Nuptse, O'STIN,
  Befree, SELA, Снежная Королева, Baon, Savage, Love Republic, 12 STOREEZ Tsey,
  Nike Windrunner, adidas Helionic, Uniqlo Ultra Light Down, Zara стёганая;
  пальто/тренчи Zara ZW, COS, Massimo Dutti, Mango, Uniqlo Chesterfield, H&M;
  куртки Levi's Trucker/Sherpa, Carhartt WIP Detroit, Dickies Eisenhower,
  Alpha Industries MA-1, Stüssy, бомберы Zara/H&M/Befree.
- **Сумки (+38)**: Solo, Vita, Baggini, Fabretti, Puma Phase/EvoESS, Fila,
  Demix, Outventure, Nike Aura, adidas, Vans, Dr. Martens, Liebeskind,
  Michael Kors, Mango, Zara, Baon, SELA.
- **Добор T/B (+29)**: футболки Gildan Heavy/Hammer, Colorful Standard,
  Los Angeles Apparel, Nike, O'STIN; топы Stradivarius, Pull&Bear, Zarina;
  джинсы Jack & Jones, Vero Moda, Levi's 511; брюки H&M Cargo/Sweatpants,
  SELA, Zarina, Befree; джоггеры.
- Приёмка: 3 контактных листа на 146 кадров → забраковано 14 и переснято;
  кадры без замены (лукбук вместо товарного) сняты из набора — **14 позиций
  вычищено**, всего влито 131 уникальная запись.
- Урок: при неудачной замене fetch_photo удаляет старый файл — впредь сначала
  бэкап кадра, потом замена; final-cleanup проверяет наличие фото у всех записей.

## v29.1 — английская версия + переключатель RU/EN

**Прод:** https://stylesense-stylefinder-site.vercel.app
Каталог **1879**, движок v29. Деплой **dpl_5Jr1hRqYgRkL1D8PZ4LHTp3CLSUP** (sha 9c9f31f).

- Переключатель **RU / EN** — компактная пилюля внизу слева (`position:fixed`, blur-стекло,
  z-index 110), не перекрывает контент; выбор запоминается в `localStorage('ss_lang')`.
- Смена языка — анимация: текст уходит вверх и размывается, новый приходит снизу
  (`@keyframes i18nSwap`, 0.62 c), пилюля едет пружинкой; при
  `prefers-reduced-motion` анимация отключается.
- Переведено: hero, все шаги и чипы, поля и сегменты, галерея 20 стилей (tag/desc/outfit),
  топ-5 трендов, конструктор (стили, сезоны, категории, бюджеты, заметки), карточки вещей
  (название/категория/сезон/магазин), окно результата AI, ошибки и футер.
- Названия вещей — словарный перевод (RU→EN): 394 словоформы + композиты через дефис
  (`Сумка Michael Kors Сумка-тоут` → `Michael Kors Tote Bag`, `Юбка-макси` → `Maxi Skirt`),
  бренды и цифры не трогаются. Таблица на все 1879 названий вшита в страницу (`I18N.N`).
- Формат цен в EN — «59,600 ₽», счётчик «/ 7 items», магазины «Avito».
- Проверка: EN-режим — 0 кириллических текстов в DOM (кроме самих `<script>`),
  0 JS-ошибок, 0 битых запросов; RU-режим и движок не изменились (1879, образ 8/8).

---

## v30 — партия аксессуаров: шарфы, перчатки, галстуки, носки, очки, ремни, украшения, головные уборы + добор обуви

**Каталог:** 1879 → **2110** вещей (+231 после отсева дублей и брака кадров).
**Движок:** v29 → **v30** (веса категорий не менялись).

### Что добавилось по категориям (итог в каталоге)

| кат. | было | стало | что именно |
|---|---|---|---|
| F шарфы | 21 | 61 | Mango кашемир 13 999 ₽, Acne Studios, COS, Loro Piana, Massimo Dutti, 12 STOREEZ, Uniqlo, H&M, Zara, Befree |
| P перчатки | 14 | 44 | Mango 1 599–2 499 ₽, Hestra Deerskin 8 290 ₽, 12 STOREEZ 19 000 ₽, Askent, Lichi, EKONIKA, Barbour, COS |
| K галстуки | 6 | 28 | Hermès, Tom Ford, Charvet, Drakes, Paul Smith, Brooks Brothers, Boss, Massimo Dutti, Zara |
| C носки/колготки | 9 | 34 | Calzedonia 449–1 299 ₽, Omsa, Tezenis, Nike, Jordan, Under Armour, Happy Socks, Falke, Pantherella |
| Y очки | 13 | 76 | Ray-Ban Wayfarer/Clubmaster/Aviator 11 099–13 600 ₽, Oakley Sliver 9 800 ₽, Persol, Prada, Gucci, Gentle Monster, Meller |
| R ремни | 26 (было 0 свободных) | 78 | Ralph Lauren, Calvin Klein, BOSS, Tommy Hilfiger, GANT, Carhartt WIP, Dickies, Massimo Dutti, Mango, Zara |
| J украшения | ~60 | 103 | Vivienne Westwood Orb, Mejuri, Pandora, Swarovski, SOKOLOV, Titanium Silver (цепь/браслет бисмарк), Zara, Mango, Restyle |
| H головные уборы | 68 | 108 | New Era 9FORTY/9TWENTY/940/шапки 1 990–4 590 ₽, Carhartt WIP, Nike, adidas, The North Face, Patagonia, Kangol, Stüssy, Palace |
| S обувь | 262 | 274 | добор: Converse Chuck 70 11 460–14 190 ₽, New Balance 574 16 990 ₽ / 515 / 2002R, Vans, adidas Samba/Gazelle/Campus, Nike AF1/Dunk, Dr. Martens, Timberland, UGG, Birkenstock, Salomon, Asics |

### Инструментарий (важно для следующих партий)

- **Bing Images сломался**: RU-плечо отдаёт «Нет результатов» на любой запрос,
  EN-плечо — подменённую выдачу (запрос про шарф → манго-фрукты, про Calzedonia → Mario).
  `imgpipe.search_images` переписан на **Яндекс.Картинки** (`yandex.ru/images/search?isize=large`,
  разбор `origUrl` + `snippet.title`, до трёх страниц выдачи).
- Фильтры кадра усилены: отбраковка по заголовку (`модел`, `рубашк`, `коллаж`, `бандан`, `стопк`,
  `lookbook`, `отзыв`, `размерная сетка`) плюс прежние skin/top-skin/лицо.
- **Перцептивный дедуп** по 24×24 бинарному хешу (порог Хэмминга ≤14): в выдаче маркетплейсов
  один и тот же ремень приходил под пятью брендами — такие пары вычищены (убрано 40 дублей).
- Ручной просмотр контактных листов: убрано 26 кадров с людьми, журнальными обложками
  и вещами не той категории (платок вместо шарфа, стопка перчаток, рубашка с галстуком).

### i18n

- Словарь расширен: +50 словоформ аксессуаров (`солнцезащитные` → пустая строка,
  `объёмный` → Chunky, `клетчатый` → Checked, `бисмарк` → Bismarck, `овечья` → Sheepskin и т.д.)
  и правило `DUP_FIX` для имён вида «Носки Calzedonia Носки» → `Socks Calzedonia`.
- `I18N.N` перегенерирован: **2110/2110**, 0 кириллических символов в EN-значениях.
- Счётчик «2110 реальных вещей из 10 магазинов» и «2110 позиций» обновлён во всех местах.

### Проверки

| проверка | результат |
|---|---|
| `node --check` всех 5 `<script>` | OK |
| `test/local_full.js` | 2110, v30, образ 58 870 ₽ / 8 вещей, фото 8/8, 0 ошибок |
| `test/i18n_check.js` | RU/EN ок, `leftovers: []`, FIT-EN «59,600 ₽ / 7 items», BACK-RU ок |
| `test/ai_en.js` | EN-окно AI полностью EN, 0 кириллицы, 0 ошибок |
| участие новинок в образах | 48 использований v30-вещей в 72 образах (8 стилей × 3 пола × 3 сезона) |
| фото новинок | 40/40 первых карточек отдают 200 |
| `test/prod_i18n.js` на проде | RU 2110/v30, EN чистый, FIT-EN ок, 0 JS-ошибок, 0 битых |
| `test/prod_sense.js` на проде | образ 58 870 ₽ / 8 вещей, фото 8/8, после замены 57 870 ₽, 0 ошибок |

### Деплой

- Коммиты: `b0f0784` (index.html + каталог + i18n), `53e6cbf` (242 фото).
- Прод-деплой: **dpl_BGjK4rWpcK4p2p1fjGNDqjsWvhZi** (sha 53e6cbf), алиас
  https://stylesense-stylefinder-site.vercel.app
- Отдельно: первый деплой `dpl_4zidvg5WwTSnVQXNEtNDdnLxeoSd` ушёл без фото —
  проверка битых запросов это поймала, фото докоммичены и передеплоено.
