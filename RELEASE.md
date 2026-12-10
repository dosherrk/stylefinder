# StyleSense — состояние релиза

**Прод:** https://stylefinder-swart.vercel.app
**Версия движка:** v24
**Каталог:** 1391 вещь, у каждой проверенный товарный кадр
**Обновлено:** 2026-12-10

---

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

**Прод:** https://stylesense.stylefinder-site... → https://stylesense-stylefinder-site.vercel.app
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
