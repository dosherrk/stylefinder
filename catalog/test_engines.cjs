"use strict";

const assert = require("assert");
const fs = require("fs");
const path = require("path");
const vm = require("vm");

const ROOT = path.resolve(__dirname, "..");
const STYLE_CONTRACT = JSON.parse(fs.readFileSync(path.join(ROOT, "catalog/style_contract.json"), "utf8"));
const STYLES = STYLE_CONTRACT.allowed_ids;
const DISPLAY_NAMES = STYLE_CONTRACT.display_names;
const TAG_CODES = STYLE_CONTRACT.tag_codes;
const EXPECTED_TAGS = Object.fromEntries(STYLES.map((id) => [id, TAG_CODES[id]]));
const EXPECTED_NEIGHBOURS = Object.fromEntries(STYLES.map((id) => [
  TAG_CODES[id], STYLE_CONTRACT.neighbors[id].map((neighbor) => TAG_CODES[neighbor]),
]));
const TAG_CODE_SET = new Set(Object.values(TAG_CODES));
const SOURCE_ARCHIVE_STYLES = {
  "archive.zip": "archive",
  "indie sleaze.zip": "indie",
  "streetwear.zip": "streetwear",
};
const ACCESSORY_TYPES = new Set(["G", "Y", "J", "R", "F", "K", "P", "W", "X"]);
const REVIEWED_OUTERWEAR = {
  "13b96e89cbb6": "Парка",
  "41ca41e103b4": "Пуховик",
  "690e848d20ec": "Пуховик",
  "4a81ad167255": "Пуховик",
  "24e01e2b45e0": "Парка",
  "68b0047bf26b": "Пуховик",
  "97c218a80088": "Пуховик",
  "ae94d59a35c2": "Пуховик",
  "69aeffd819e3": "Пуховик",
  "3a66b5704e0f": "Пуховик",
};
const BLAZERS_RETAINED_IN_TOP = ["4c3e2d7919fc", "7b56e34bed30", "9b9b7908d340", "03082153d032"];
const OUTERWEAR_TITLE = /куртк|косух|бомбер|пальто|жилет|плащ|пуховик|ветровк|тренч|парка|(?:^|[^a-z])(?:puffer|parka|jacket|coat|bomber|windbreaker|trench|anorak|overcoat)(?:$|[^a-z])/i;
const REMOVED_COPY = [
  "дешевле всего:",
  "ориентир по рынку",
  "В этом стиле полный комплект стоит минимум ",
  "Комплект собран из каталога и укладывается в бюджет.",
  "Бюджет превышен — подними лимит или верни исходный образ кнопкой «Пересобрать».",
];

// Decode an embedded JSON assignment without evaluating other page scripts.
function readJsonAssignment(source, marker) {
  const index = source.indexOf(marker);
  assert(index >= 0, `missing ${marker}`);
  let start = index + marker.length;
  while (/\s/.test(source[start] || "")) start++;
  const first = source[start];
  assert(first === "[" || first === "{", `unexpected JSON after ${marker}`);
  let depth = 0;
  let inString = false;
  let escaped = false;
  for (let i = start; i < source.length; i++) {
    const char = source[i];
    if (inString) {
      if (escaped) escaped = false;
      else if (char === "\\") escaped = true;
      else if (char === '"') inString = false;
      continue;
    }
    if (char === '"') inString = true;
    else if (char === "[" || char === "{") depth++;
    else if (char === "]" || char === "}") {
      depth--;
      if (depth === 0) return JSON.parse(source.slice(start, i + 1));
    }
  }
  throw new Error(`unterminated JSON after ${marker}`);
}

function embeddedScripts(html) {
  return Array.from(html.matchAll(/<script\b([^>]*)>([\s\S]*?)<\/script\s*>/gi))
    .filter((match) => !/\bsrc\s*=/.test(match[1]))
    .map((match) => match[2]);
}

function assertSummerOnlySelectionPolicy(label, build) {
  const probe = [
    ["T", "Probe top", "Top", 1000, "ca", "u", "all", "Probe top", "probe-top", "black", ""],
    ["B", "Probe year-round trousers", "Bottom", 1000, "ca", "u", "all", "Probe trousers", "probe-trousers", "black", ""],
    ["B", "Probe summer shorts", "Bottom", 1000, "ca", "u", "summer", "Probe shorts", "probe-shorts", "black", ""],
    ["S", "Probe shoes", "Shoes", 1000, "ca", "u", "all", "Probe shoes", "probe-shoes", "black", ""],
    ["G", "Probe bag", "Bag", 100, "ca", "u", "all", "Probe bag", "probe-bag", "black", ""],
  ];
  const allSeason = build("all", probe);
  const winter = build("winter", probe);
  const summer = build("summer", probe);
  for (const [season, result] of [["all", allSeason], ["winter", winter]]) {
    assert(!result.items.some((item) => item.name === "Probe summer shorts"),
      `${label}: summer-only shorts must be excluded from ${season} outfits`);
    assert(result.items.some((item) => item.name === "Probe year-round trousers"),
      `${label}: year-round trousers should remain eligible for ${season} outfits`);
  }
  assert(summer.items.some((item) => item.name === "Probe summer shorts"),
    `${label}: summer shorts should remain eligible for summer outfits`);
}

function testWebBuild(file, label) {
  const html = fs.readFileSync(path.join(ROOT, file), "utf8");
  const catalog = readJsonAssignment(html, "const CATALOG=");
  assert.strictEqual(catalog.length, 681, `${label}: unexpected catalog size`);
  const styleBlock = html.match(/const STYLES = \[([\s\S]*?)\n\];/);
  assert(styleBlock, `${label}: STYLES list missing`);
  const webStyleIds = Array.from(styleBlock[1].matchAll(/\{id:'([^']+)'/g), (m) => m[1]);
  const webStyleNames = Array.from(styleBlock[1].matchAll(/\{id:'([^']+)', name:'([^']+)'/g), (m) => [m[1], m[2]]);
  assert.deepStrictEqual(webStyleIds, STYLES, `${label}: visible styles differ from contract`);
  assert.deepStrictEqual(Object.fromEntries(webStyleNames), DISPLAY_NAMES,
    `${label}: visible display names differ from contract`);
  const fitBlock = html.match(/var FIT_STYLES = \[([\s\S]*?)\n\];/);
  assert(fitBlock, `${label}: FIT_STYLES list missing`);
  const fitEntries = Array.from(fitBlock[1].matchAll(/\['([^']+)','([^']+)'\]/g), (m) => [m[1], m[2]]);
  assert.deepStrictEqual(fitEntries, STYLES.map((id) => [id, DISPLAY_NAMES[id]]),
    `${label}: outfit builder styles differ from contract`);
  const topBlock = html.match(/const TOP3 = \[([\s\S]*?)\n\];/);
  assert(topBlock, `${label}: TOP3 list missing`);
  const topIds = Array.from(topBlock[1].matchAll(/id:'([^']+)'/g), (m) => m[1]);
  assert.deepStrictEqual(topIds, ["archive", "streetwear", "indie"],
    `${label}: editorial Top 3 order must be Archive, Streetwear, Indie Sleaze`);
  assert.strictEqual(new Set(topIds).size, topIds.length, `${label}: duplicate top style`);
  assert(topIds.every((id) => STYLES.includes(id)), `${label}: TOP3 includes a disallowed style`);
  const i18n = readJsonAssignment(html, "I18N=");
  assert.deepStrictEqual(Object.keys(i18n.ST).sort(), [...STYLES].sort(),
    `${label}: style translations include a stale style ID`);
  assert(!/20 styles|15 styles|20 стилей|15 стилей|out of 20|из 20|Остальные\s*<b>\s*15\s*<\/b>/i.test(html),
    `${label}: old 20-style copy/count remains`);
  assert(/Другие стили<\/span>\s*<b>\s*4\s*<\/b>/.test(html),
    `${label}: remaining-style gallery count should be 4`);
  assert(!catalog.some((item) => item[0] === "C"), `${label}: removed category C found`);
  const summerShorts = catalog.filter((item) => item[0] === "B"
    && /\b(?:shorts?|jorts?|bermudas?)\b/i.test(`${item[1]} ${item[7]}`));
  assert.strictEqual(summerShorts.length, 11, `${label}: expected all 11 shorts/jorts records`);
  assert(summerShorts.every((item) => item[6] === "summer"),
    `${label}: shorts/jorts must be marked summer, not all-season`);
  const byPid = new Map(catalog.map((item) => [item[8], item]));
  for (const item of catalog) {
    assert.strictEqual(item[4].length % 2, 0, `${label}: odd-length style tag string for ${item[8]}`);
    for (let i = 0; i < item[4].length; i += 2) {
      assert(TAG_CODE_SET.has(item[4].slice(i, i + 2)),
        `${label}: unapproved style tag ${item[4].slice(i, i + 2)} on ${item[8]}`);
    }
  }
  for (const [pid, type] of Object.entries(REVIEWED_OUTERWEAR)) {
    const item = byPid.get(pid);
    assert(item, `${label}: reviewed outerwear ${pid} is missing`);
    assert.strictEqual(item[0], "O", `${label}: ${pid} should be in outerwear`);
    assert(item[1].startsWith(`${type} — `), `${label}: ${pid} display title should say ${type}`);
  }
  for (const pid of BLAZERS_RETAINED_IN_TOP) {
    assert(byPid.has(pid), `${label}: reviewed blazer ${pid} is missing`);
    assert.strictEqual(byPid.get(pid)[0], "T", `${label}: ${pid} should remain in tops`);
  }
  assert.strictEqual(catalog.filter((item) => item[0] === "T").length, 137,
    `${label}: expected 137 top items after Streetwear import and manual category review`);
  assert.strictEqual(catalog.filter((item) => item[0] === "O").length, 112,
    `${label}: expected 112 outerwear items after Streetwear import and manual category review`);
  const misclassifiedOuterwear = catalog.filter((item) => item[0] === "T"
    && OUTERWEAR_TITLE.test(`${item[1]} ${item[7]}`));
  assert.deepStrictEqual(misclassifiedOuterwear.map((item) => item[8]), [],
    `${label}: puffer/parka/jacket remains in the top category`);

  for (const phrase of REMOVED_COPY) assert(!html.includes(phrase), `${label}: stale copy ${phrase}`);
  assert(!/https?:\/\/[^\s"'<>]*lamoda(?:\.ru)?/i.test(html), `${label}: Lamoda search URL remains`);

  const scripts = embeddedScripts(html);
  scripts.forEach((script, index) => {
    assert.doesNotThrow(() => new vm.Script(script), `${label}: inline script ${index} has a syntax error`);
  });
  const engine = scripts.find((script) => script.includes("root.OutfitEngine ="));
  assert(engine, `${label}: embedded OutfitEngine not found`);
  assert(!/\|C\|/.test(engine), `${label}: removed category C remains in a category matcher`);
  const styles = html.match(/<style\b[^>]*>([\s\S]*?)<\/style\s*>/i);
  assert(styles, `${label}: auth stylesheet not found`);
  assert(/#sfAuthActions:not\(\[hidden\]\)\s+\.sf-auth-action\s*\{[^}]*animation:\s*sfAuthActionIn/.test(styles[1]),
    `${label}: top sign-in/sign-up animation rule missing`);
  assert(/#sfAccountBar:not\(\[hidden\]\)\s*\{[^}]*animation:\s*sfAccountBarIn/.test(styles[1])
    && /@keyframes\s+sfAccountBarIn/.test(styles[1]),
    `${label}: account-bar enter animation rule/keyframes missing`);
  assert(/prefers-reduced-motion:\s*reduce[^}]*#sfAccountBar[^}]*animation:none!important/.test(styles[1]),
    `${label}: account-bar animation ignores reduced-motion preference`);
  const logoMapBlock = html.match(/var BRAND_LOGOS = (\{[\s\S]*?\});\s*function brandNameHtml/);
  assert(logoMapBlock && /brandNameHtml\(it\.brand\)/.test(html)
    && !/brandLabelHtml\(it\.brand\)/.test(html),
    `${label}: outfit cards should show brand names without adjacent logo images`);
  assert(/\.f-brand\{[^}]*display:flex[^}]*gap:6px/.test(html),
    `${label}: brand name spacing is missing`);
  assert(/\.f-brand-logo--color\{opacity:\.92\}/.test(html),
    `${label}: colored brand marks should retain their original colors`);
  assert(/\.f-brand-logo--bw\{filter:none;opacity:1\}/.test(html),
    `${label}: monochrome marks should not be forced through the white-only filter`);
  const logoMap = JSON.parse(logoMapBlock[1]);
  const nameFunctionBlock = html.match(/function brandNameHtml\(brand\)\{[\s\S]*?\n\}/);
  const groupsFunctionBlock = html.match(/function brandConstellationGroups\(rows\)\{[\s\S]*?\n  \}/);
  const markFunctionBlock = html.match(/function brandFloaterMarkHtml\(brand\)\{[\s\S]*?\n  \}/);
  const itemFunctionBlock = html.match(/function brandFloaterItemHtml\(brand,index,side\)\{[\s\S]*?\n  \}/);
  const listFunctionBlock = html.match(/function brandFloaterListHtml\(groups\)\{[\s\S]*?\n  \}/);
  const viewportFunctionBlock = html.match(/function brandFloaterInViewport\(top,bottom,viewportHeight,viewportInset\)\{[\s\S]*?\n  \}/);
  const pairViewportFunctionBlock = html.match(/function brandFloaterPairInViewport\(first,second,viewportHeight,viewportInset\)\{[\s\S]*?\n  \}/);
  assert(nameFunctionBlock && groupsFunctionBlock && markFunctionBlock && itemFunctionBlock
    && listFunctionBlock && viewportFunctionBlock && pairViewportFunctionBlock,
    `${label}: outfit-card or foreground-brand renderers are missing`);
  const logoContext = {};
  vm.runInNewContext([
    `var BRAND_LOGOS = ${logoMapBlock[1]};`, nameFunctionBlock[0], groupsFunctionBlock[0],
    markFunctionBlock[0], itemFunctionBlock[0], listFunctionBlock[0],
    viewportFunctionBlock[0], pairViewportFunctionBlock[0],
  ].join("\n"), logoContext);
  const logoAssets = {
    "Maison Margiela": { file: "maison-margiela.svg", mime: "image/svg+xml", className: "f-brand-logo--mono" },
    "Rick Owens": { file: "rick-owens.svg", mime: "image/svg+xml", className: "f-brand-logo--mono" },
    "Balenciaga": { file: "balenciaga.svg", mime: "image/svg+xml", className: "f-brand-logo--mono" },
    "Dolce & Gabbana": { file: "dolce-gabbana.svg", mime: "image/svg+xml", className: "f-brand-logo--white" },
    "Jean Paul Gaultier": { file: "jean-paul-gaultier.svg", mime: "image/svg+xml", className: "f-brand-logo--mono" },
    "Supreme": { file: "supreme.svg", mime: "image/svg+xml", className: "f-brand-logo--color" },
    "BAPE": { file: "bape.png", mime: "image/png", className: "f-brand-logo--mono f-brand-logo--large" },
    "Diesel": { file: "diesel.png", mime: "image/png", className: "f-brand-logo--bw" },
    "If Six Was Nine": { file: "if-six-was-nine.png", mime: "image/png", className: "f-brand-logo--white" },
    "Stüssy": { file: "stussy.png", mime: "image/png", className: "f-brand-logo--mono f-brand-logo--large" },
    "Vetements": { file: "vetements.png", mime: "image/png", className: "f-brand-logo--white" },
    "adidas": { file: "adidas-2022.svg", mime: "image/svg+xml", className: "f-brand-logo--mono" },
    "Chrome Hearts": { file: "chrome-hearts.svg", mime: "image/svg+xml", className: "f-brand-logo--mono" },
    "Dior": { file: "dior-2022.svg", mime: "image/svg+xml", className: "f-brand-logo--mono" },
    "Shine Luxury Studios": { file: "shine-luxury-studios.png", mime: "image/png", className: "f-brand-logo--mono" },
    "Undercover": { file: "undercover.svg", mime: "image/svg+xml", className: "f-brand-logo--mono" },
    "Acne Studios": { file: "acne-studios.svg", mime: "image/svg+xml", className: "f-brand-logo--mono" },
    "Comme des Garçons": { file: "comme-des-garcons.svg", mime: "image/svg+xml", className: "f-brand-logo--mono" },
    "DC Shoes": { file: "dc-shoes.png", mime: "image/png", className: "f-brand-logo--white" },
    "Racer Worldwide": { file: "racer-worldwide.svg", mime: "image/svg+xml", className: "f-brand-logo--mono" },
  };
  const supremeSvg = fs.readFileSync(path.join(ROOT, "brand-logos", "supreme.svg"), "utf8");
  assert(supremeSvg.includes('M575.84 198.67H0V0h575.84v198.67" style="fill:#fff;')
    && supremeSvg.includes('style="fill:#000;') && !/fill:#ed1c24/i.test(supremeSvg),
    `${label}: Supreme should use a white box with black lettering on the dark UI`);
  assert.deepStrictEqual(Object.keys(logoMap).sort(), Object.keys(logoAssets).sort(),
    `${label}: unexpected verified logo set`);
  for (const [brand, asset] of Object.entries(logoAssets)) {
    const source = fs.readFileSync(path.join(ROOT, "brand-logos", asset.file)).toString("base64");
    assert.strictEqual(logoMap[brand].src, `data:${asset.mime};base64,${source}`,
      `${label}: ${brand} embedded logo differs from the vetted asset`);
    assert.strictEqual(logoMap[brand].className, asset.className,
      `${label}: ${brand} logo treatment changed`);
    const safeBrand = brand.replace(/&/g, "&amp;");
    assert.strictEqual(logoContext.brandNameHtml(brand), `<span class="f-brand-name">${safeBrand}</span>`,
      `${label}: outfit-card brand label should be text only`);
    const floatingMark = logoContext.brandFloaterMarkHtml(brand);
    assert(floatingMark.startsWith(`<img class="f-brand-logo ${asset.className}"`)
      && floatingMark.includes(`src="${logoMap[brand].src}"`)
      && floatingMark.includes('alt="" aria-hidden="true"'),
      `${label}: ${brand} should return as a foreground floating logo`);
  }
  const escapedName = '<span class="f-brand-name">&lt;script&gt;&quot;&amp;&#39;</span>';
  assert.strictEqual(logoContext.brandNameHtml(`<script>"&'`), escapedName,
    `${label}: card brand name is not HTML-escaped`);
  assert.strictEqual(logoContext.brandFloaterMarkHtml(`<script>"&'`),
    '<span class="brand-floater-name">&lt;script&gt;&quot;&amp;&#39;</span>',
    `${label}: fallback floating brand name is not HTML-escaped`);

  const brandCounts = new Map();
  for (const item of catalog) {
    const brand = String(item[2] || "").trim();
    if (brand) brandCounts.set(brand, (brandCounts.get(brand) || 0) + 1);
  }
  const excludedFloaters = ["Dior Homme", "Comme des Garçons Homme"];
  const expectedPopular = Array.from(brandCounts.entries())
    .sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0], "en", { sensitivity: "base" }))
    .filter(([brand]) => !excludedFloaters.includes(brand))
    .slice(0, 16)
    .map(([brand]) => brand);
  assert.deepStrictEqual(expectedPopular.filter((brand) => !Object.prototype.hasOwnProperty.call(logoAssets, brand)), [],
    `${label}: every foreground brand mark should use a verified logo asset`);
  const expectedGroups = {
    left: expectedPopular.filter((_, index) => index % 2 === 0),
    right: expectedPopular.filter((_, index) => index % 2 === 1),
  };
  assert.deepStrictEqual(JSON.parse(JSON.stringify(logoContext.brandConstellationGroups(catalog))), expectedGroups,
    `${label}: the 16 most common catalog brands should be restored on both sides`);
  assert.strictEqual(expectedGroups.left.length, 8, `${label}: eight foreground logos should be on the left`);
  assert.strictEqual(expectedGroups.right.length, 8, `${label}: eight foreground logos should be on the right`);
  const logoMarkup = logoContext.brandFloaterListHtml(expectedGroups);
  const floatingBrandItems = Array.from(logoMarkup.matchAll(/<li class="brand-floater brand-floater--(left|right)" data-brand-index="(\d+)" aria-hidden="true">/g));
  assert.strictEqual(floatingBrandItems.length, 16, `${label}: all 16 floating logos should return`);
  assert(!/style=|background|border-radius/.test(logoMarkup),
    `${label}: floating logos should remain unboxed over the photos`);
  floatingBrandItems.forEach((match, index) => {
    assert.strictEqual(Number(match[2]), index, `${label}: floating logos should retain popularity order`);
    assert.strictEqual(match[1], index % 2 === 0 ? "left" : "right",
      `${label}: foreground logos should alternate across both photo columns`);
  });
  const logoContainer = html.match(/<aside class="brand-constellation" id="brandConstellation" aria-labelledby="brandConstellationHeading">([\s\S]*?)<\/aside>\s*<script>/);
  assert(logoContainer && /id="brandFloaterList"/.test(logoContainer[1])
    && /brandConstellationHeading/.test(logoContainer[1]),
    `${label}: foreground logo layer is missing`);
  const brandCssBlock = html.match(/\/\* Standalone brand marks are positioned[\s\S]*?@media\(prefers-reduced-motion:reduce\)\{[\s\S]*?\n\}/);
  assert(brandCssBlock
    && /\.brand-constellation\{position:absolute[^}]*z-index:5/.test(brandCssBlock[0])
    && /\.brand-floater\.is-visible\{visibility:visible;opacity:1/.test(brandCssBlock[0])
    && /\.brand-floater \.f-brand-logo\{[^}]*max-height:50px/.test(brandCssBlock[0])
    && /@media\(max-width:1359px\)[\s\S]*?\.brand-floater\{position:relative/.test(brandCssBlock[0]),
    `${label}: crisp logos should sit in the foreground above the photos and stay responsive`);
  const brandInitBlock = html.match(/\(function initBrandFloaters\(\)\{[\s\S]*?\n  \}\)\(\);/);
  assert(brandInitBlock
    && /var scheduled=false,layoutScheduled=false/.test(brandInitBlock[0])
    && /brandFloaterLayout\(items,wrap,layer\)/.test(brandInitBlock[0])
    && /brandFloaterPairInViewport\(firstRect,secondRect,viewportHeight,viewportInset\)/.test(brandInitBlock[0])
    && /window\.addEventListener\('scroll',handleScroll,\{passive:true\}\)/.test(brandInitBlock[0])
    && /syncVisibility\(\);\s*\}\)\(\);/.test(brandInitBlock[0])
    && !/hasScrolled/.test(brandInitBlock[0]),
    `${label}: foreground logos should be visible on load and respond to scrolling`);

  const photoContainer = html.match(/<aside class="outfit-photo-constellation" id="outfitPhotoConstellation" aria-hidden="true">([\s\S]*?)<\/aside>\s*<script>/);
  assert(photoContainer && /id="outfitPhotoList"/.test(photoContainer[1]),
    `${label}: decorative outfit-photo layer is missing or exposed to assistive technology`);
  const photos = readJsonAssignment(html, "var OUTFIT_FLOATING_PHOTOS =");
  const expectedPhotoFiles = Array.from({ length: 8 }, (_, index) => `look-${String(index + 1).padStart(2, "0")}.jpg`);
  assert.strictEqual(photos.length, 8, `${label}: exactly eight outfit photos should float at the sides`);
  assert.deepStrictEqual(photos.map((photo) => photo.src),
    expectedPhotoFiles.map((file) => `/photos/outfit-floaters/${file}`),
    `${label}: the floating set should use all eight uploaded outfit photos in order`);
  assert.deepStrictEqual([...new Set(photos.map((photo) => `${photo.width}x${photo.height}`))], ["720x900"],
    `${label}: all outfit photos should use the same 720-by-900 resolution`);
  assert.deepStrictEqual(fs.readdirSync(path.join(ROOT, "photos", "outfit-floaters")).sort(), expectedPhotoFiles.sort(),
    `${label}: outfit-photo asset directory should contain exactly the eight selected images`);
  for (const photo of photos) {
    assert(Number.isInteger(photo.width) && photo.width === 720
      && Number.isInteger(photo.height) && photo.height === 900,
      `${label}: ${photo.src} should use the common 720-by-900 resolution`);
    const assetPath = path.join(ROOT, photo.src.replace(/^\//, ""));
    const bytes = fs.readFileSync(assetPath);
    assert(bytes[0] === 0xff && bytes[1] === 0xd8,
      `${label}: ${photo.src} is not a JPEG photo`);
    assert(bytes.length < 300 * 1024, `${label}: ${photo.src} should stay optimized for the page`);
  }
  const photoItemFunctionBlock = html.match(/function outfitPhotoItemHtml\(photo,index\)\{[\s\S]*?\n  \}/);
  const photoListFunctionBlock = html.match(/function outfitPhotoListHtml\(photos\)\{[\s\S]*?\n  \}/);
  const photoViewportFunctionBlock = html.match(/function outfitPhotoInViewport\(top,bottom,viewportHeight,viewportInset\)\{[\s\S]*?\n  \}/);
  const photoPairViewportFunctionBlock = html.match(/function outfitPhotoPairInViewport\(first,second,viewportHeight,viewportInset\)\{[\s\S]*?\n  \}/);
  const photoLayoutFunctionBlock = html.match(/function outfitPhotoLayout\(items,wrap,layer\)\{[\s\S]*?\n  \}/);
  assert(photoItemFunctionBlock && photoListFunctionBlock && photoViewportFunctionBlock && photoPairViewportFunctionBlock && photoLayoutFunctionBlock,
    `${label}: outfit-photo renderer, layout, or viewport helpers are missing`);
  const photoContext = {};
  vm.runInNewContext([
    photoItemFunctionBlock[0], photoListFunctionBlock[0],
    photoViewportFunctionBlock[0], photoPairViewportFunctionBlock[0], photoLayoutFunctionBlock[0],
  ].join("\n"), photoContext);
  const photoMarkup = photoContext.outfitPhotoListHtml(photos.slice(2));
  const floatingItems = Array.from(photoMarkup.matchAll(/<li class="outfit-photo-floater outfit-photo-floater--(left|right)" data-photo-index="(\d+)"><img src="([^"]+)" width="(\d+)" height="(\d+)" alt="" loading="lazy" decoding="async"><\/li>/g));
  assert.strictEqual(floatingItems.length, 6, `${label}: the crossed-out top pair should be omitted from the side-photo layout`);
  floatingItems.forEach((match, index) => {
    const photo = photos[index + 2];
    assert.strictEqual(Number(match[2]), index, `${label}: visible outfit photos should retain their order`);
    assert.strictEqual(match[1], index % 2 === 0 ? "left" : "right",
      `${label}: visible outfit photos should alternate evenly across both sides`);
    assert.strictEqual(match[3], photo.src, `${label}: rendered photo source differs from its approved asset`);
    assert.strictEqual(Number(match[4]), photo.width, `${label}: intrinsic photo width should avoid layout shift`);
    assert.strictEqual(Number(match[5]), photo.height, `${label}: intrinsic photo height should avoid layout shift`);
  });
  assert.strictEqual(floatingItems.filter((match) => match[1] === "left").length, 3,
    `${label}: three outfit photos should remain on the left`);
  assert.strictEqual(floatingItems.filter((match) => match[1] === "right").length, 3,
    `${label}: three outfit photos should remain on the right`);
  assert(!/style=|border-radius|<h[1-6]/.test(photoMarkup),
    `${label}: generated background photos should stay unboxed and purely decorative`);
  assert.deepStrictEqual([
    photoContext.outfitPhotoInViewport(20, 60, 100, 12),
    photoContext.outfitPhotoInViewport(-50, -1, 100, 12),
    photoContext.outfitPhotoInViewport(100, 150, 100, 12),
    photoContext.outfitPhotoInViewport(-40, 10, 100, 12),
    photoContext.outfitPhotoInViewport(90, 110, 100, 12),
    photoContext.outfitPhotoInViewport(0, 10, 0, 12),
    photoContext.outfitPhotoInViewport(-10, 10, 100),
  ], [true, false, false, false, false, false, true],
  `${label}: side photos should stay inside the viewport inset while entering and exiting`);
  assert.deepStrictEqual([
    photoContext.outfitPhotoPairInViewport({ top: 20, bottom: 60 }, { top: 20, bottom: 60 }, 100, 12),
    photoContext.outfitPhotoPairInViewport({ top: 20, bottom: 60 }, { top: -40, bottom: 10 }, 100, 12),
    photoContext.outfitPhotoPairInViewport({ top: -50, bottom: -10 }, { top: 20, bottom: 60 }, 100, 12),
    photoContext.outfitPhotoPairInViewport({ top: 20, bottom: 60 }, null, 100, 12),
  ], [true, false, false, true],
  `${label}: left/right outfit images should cross the visibility boundary together`);

  const photoCssBlock = html.match(/\/\* Muted outfit photos sit[\s\S]*?@media\(prefers-reduced-motion:reduce\)\{[\s\S]*?\n\}/);
  assert(photoCssBlock
    && /\.outfit-photo-constellation\{position:absolute[^}]*z-index:1;pointer-events:none/.test(photoCssBlock[0])
    && /\.outfit-photo-constellation::before\{[^}]*rgba\(7,7,10,\.99\)[^}]*var\(--photo-left-width,0px\)[^}]*var\(--photo-right-width,0px\)/.test(photoCssBlock[0])
    && /\.outfit-photo-list\{position:absolute;z-index:1/.test(photoCssBlock[0])
    && /\.outfit-photo-floater\{position:absolute/.test(photoCssBlock[0])
    && /border:0[^}]*background:#09090c;overflow:hidden/.test(photoCssBlock[0])
    && /\.outfit-photo-floater--left\{[^}]*border-radius:0 26px 26px 0;[^}]*mask-image:linear-gradient\(90deg,transparent 0%,#000 18px,#000 calc\(100% - 18px\),transparent 100%\)/.test(photoCssBlock[0])
    && /\.outfit-photo-floater--right\{[^}]*border-radius:26px 0 0 26px;[^}]*mask-image:linear-gradient\(90deg,transparent 0%,#000 18px,#000 calc\(100% - 18px\),transparent 100%\)/.test(photoCssBlock[0])
    && /\.outfit-photo-floater img\{[^}]*filter:brightness\(\.62\) saturate\(\.48\) contrast\(\.9\) blur\(\.55px\)/.test(photoCssBlock[0])
    && /\.outfit-photo-floater img\{[^}]*width:100%;height:100%;object-fit:cover/.test(photoCssBlock[0])
    && /\.outfit-photo-floater::after\{[^}]*border-radius:inherit[^}]*filter:blur\(8px\)/.test(photoCssBlock[0])
    && /\.outfit-photo-floater:nth-child\(-n\+2\)::after\{[^}]*transparent 96px[^}]*filter:blur\(12px\)/.test(photoCssBlock[0])
    && /\.outfit-photo-floater:nth-last-child\(-n\+2\)::after\{[^}]*calc\(100% - 96px\)[^}]*filter:blur\(12px\)/.test(photoCssBlock[0])
    && /\.outfit-photo-floater\.is-visible\{visibility:visible;opacity:\.34/.test(photoCssBlock[0])
    && /@media\(max-width:1359px\)[\s\S]*?\.outfit-photo-constellation\{display:none!important\}/.test(photoCssBlock[0])
    && /@media\(prefers-reduced-motion:reduce\)[\s\S]*?\.outfit-photo-floater\.is-visible\{visibility:visible;opacity:\.34\}/.test(photoCssBlock[0]),
    `${label}: photos must stay dark, rounded and softly feathered at their sides and top/bottom, behind the UI, and hidden on narrow screens`);

  const photoLayoutContext = {
    window: { matchMedia: () => ({ matches: false }), innerWidth: 1568 },
    document: { documentElement: { clientWidth: 1568 } },
  };
  vm.runInNewContext(photoLayoutFunctionBlock[0], photoLayoutContext);
  const photoLayoutItems = Array.from({ length: 6 }, (_, index) => ({
    style: {},
    classList: { contains: (name) => name === (index % 2 ? "outfit-photo-floater--right" : "outfit-photo-floater--left") },
  }));
  const photoWrap = {
    offsetHeight: 1200,
    scrollHeight: 1200,
    getBoundingClientRect: () => ({ left: 244, right: 1324 }),
    querySelector: (selector) => selector === "#step1" ? { offsetTop: 400 } : null,
  };
  const photoLayer = { style: { setProperty(name, value) { this[name] = value; } } };
  photoLayoutContext.outfitPhotoLayout(photoLayoutItems, photoWrap, photoLayer);
  const columnNudge = Math.min(12, Math.max(8, Math.round(1568 * .006)));
  assert.strictEqual(photoLayoutItems[0].style.top, "400px", `${label}: first remaining photos should align with the upload card top`);
  assert.strictEqual(photoLayoutItems[1].style.top, "400px", `${label}: left and right photos should start on the same row`);
  assert.strictEqual(photoLayoutItems[0].style.width, `${244 + 22 + columnNudge}px`, `${label}: left photo edge should close the remaining gap`);
  assert.strictEqual(photoLayoutItems[1].style.width, `${1568 - (1324 - 22 + columnNudge)}px`, `${label}: right photo column should move away from the interface`);
  assert.strictEqual(photoLayoutItems[0].style.left, "0px", `${label}: left photos should remain flush to the viewport edge`);
  assert.strictEqual(photoLayoutItems[1].style.right, "0px", `${label}: right photos should remain flush to the viewport edge`);
  assert.strictEqual(photoLayer.style.height, "1200px", `${label}: photo layer should track the page height`);
  assert.strictEqual(photoLayer.style["--photo-start"], "400px", `${label}: background video shade should start with the photos`);
  assert.strictEqual(photoLayer.style["--photo-left-width"], `${244 + 22 + columnNudge}px`, `${label}: left video shade should cover the full photo column`);
  assert.strictEqual(photoLayer.style["--photo-right-width"], `${1568 - (1324 - 22 + columnNudge)}px`, `${label}: right video shade should cover the full photo column`);
  for (let row = 0; row < 3; row += 1) {
    const left = photoLayoutItems[row * 2];
    const right = photoLayoutItems[row * 2 + 1];
    assert.strictEqual(left.style.top, right.style.top, `${label}: each left/right photo pair should share a row`);
    assert.strictEqual(left.style.height, right.style.height, `${label}: each left/right photo pair should share a row height`);
    const bottom = Number.parseInt(left.style.top, 10) + Number.parseInt(left.style.height, 10);
    if (row < 2) assert.strictEqual(bottom, Number.parseInt(photoLayoutItems[(row + 1) * 2].style.top, 10), `${label}: photo rows must touch without overlapping`);
    else assert.strictEqual(bottom, 1200, `${label}: final photo row should end at the page boundary`);
  }
  assert.strictEqual((html.match(/var sideNudge=Math\.min\(12,Math\.max\(8,Math\.round\(viewportWidth\*\.006\)\)\)/g) || []).length, 2,
    `${label}: photo columns and foreground logos should use the same horizontal adjustment`);
  const photoInitBlock = html.match(/\(function initOutfitPhotoFloaters\(\)\{[\s\S]*?\n  \}\)\(\);/);
  assert(photoInitBlock
    && /list\.innerHTML=outfitPhotoListHtml\(OUTFIT_FLOATING_PHOTOS\.slice\(2\)\)/.test(photoInitBlock[0])
    && /var scheduled=false,layoutScheduled=false/.test(photoInitBlock[0])
    && /outfitPhotoLayout\(items,wrap,layer\)/.test(photoInitBlock[0])
    && /outfitPhotoPairInViewport\(firstRect,secondRect,viewportHeight,viewportInset\)/.test(photoInitBlock[0])
    && /window\.addEventListener\('scroll',handleScroll,\{passive:true\}\)/.test(photoInitBlock[0])
    && /window\.addEventListener\('resize',scheduleLayout,\{passive:true\}\)/.test(photoInitBlock[0])
    && /syncVisibility\(\);\s*\}\)\(\);/.test(photoInitBlock[0]),
    `${label}: side photos should appear on entry, follow scroll/resize, and remain reversible`);
  const authBlock = html.match(/<div\s+id="sfAuthActions"[^>]*>([\s\S]*?)<\/div>/i);
  assert(authBlock && !/\bhidden\b/.test(authBlock[0]), `${label}: top auth controls should be visible initially`);
  assert(/id="sfOpenLogin"/.test(authBlock[1]) && /id="sfOpenSignup"/.test(authBlock[1]),
    `${label}: sign-in/sign-up controls missing`);

  const context = {
    CATALOG: catalog,
    FRESH: {},
    console,
    Math,
    Date,
    performance: { now: () => 0 },
  };
  context.window = context;
  vm.createContext(context);
  vm.runInContext(engine, context, { timeout: 5000 });
  const outfitEngine = context.OutfitEngine;
  assert(outfitEngine && typeof outfitEngine.build === "function", `${label}: engine did not initialize`);
  assertSummerOnlySelectionPolicy(label, (season, probe) => {
    const original = context.CATALOG;
    context.CATALOG = probe;
    try { return outfitEngine.build("casual", "any", season); }
    finally { context.CATALOG = original; }
  });
  assert.deepStrictEqual(JSON.parse(JSON.stringify(outfitEngine.STYLE_TAGS)), EXPECTED_TAGS,
    `${label}: embedded engine style map differs from contract`);
  assert.deepStrictEqual(JSON.parse(JSON.stringify(outfitEngine.NEIGHBOURS)), EXPECTED_NEIGHBOURS,
    `${label}: embedded engine neighbors differ from contract`);
  assert.throws(() => outfitEngine.build("goth", "any", "all"), /Unsupported style ID/,
    `${label}: embedded engine accepted a retired style ID`);
  for (const type of ACCESSORY_TYPES) {
    assert.strictEqual(outfitEngine.CAT_NAME[type], "Аксессуары", `${label}: ${type} not grouped as accessories`);
  }
  assert.strictEqual(outfitEngine.CAT_NAME.H, "Головной убор", `${label}: H must remain headwear`);
  assert(!Object.prototype.hasOwnProperty.call(outfitEngine.CAT_NAME, "C"), `${label}: category C name remains`);

  let cases = 0;
  for (const style of STYLES) {
    for (const [gender, season] of [["any", "all"], ["f", "winter"]]) {
      for (const mode of ["build", "rebuild"]) {
        const result = mode === "build"
          ? outfitEngine.build(style, gender, season)
          : outfitEngine.rebuild(style, gender, season, 20261210 + cases, []);
        const items = result.items || [];
        const sourceTag = TAG_CODES[style];
        const styleExistsInSources = catalog.some((row) => row[4].includes(sourceTag));
        if (!styleExistsInSources) {
          assert.strictEqual(items.length, 0,
            `${label} ${style}/${season}/${mode}: absent source archive must not borrow a neighboring style`);
          assert.strictEqual(result.adapted, false, `${label} ${style}: strict selection cannot be marked adapted`);
          cases++;
          continue;
        }
        assert(items.every((item) => {
          const row = byPid.get(item.pid);
          return row && row[4].includes(sourceTag);
        }), `${label} ${style}/${season}/${mode}: outfit item is not backed by its source archive tag`);
        assert(!items.some((item) => {
          if (item.cat !== "T") return false;
          const source = byPid.get(item.pid);
          return source && OUTERWEAR_TITLE.test(`${item.name} ${source[7]}`);
        }), `${label} ${style}/${season}/${mode}: outerwear leaked into the top slot`);
        const accessories = items.filter((item) => item.cat === "X");
        const headwear = items.filter((item) => item.cat === "H");
        assert(accessories.length >= 1 && accessories.length <= 3,
          `${label} ${style}/${season}/${mode}: ${accessories.length} accessories`);
        assert(accessories.every((item) => item.catName === "Аксессуары" && ACCESSORY_TYPES.has(item.subtype)),
          `${label} ${style}: accessory category/subtype mismatch`);
        assert(headwear.every((item) => item.catName === "Головной убор"),
          `${label} ${style}: headwear was grouped with accessories`);
        assert.strictEqual(new Set(items.map((item) => item.name)).size, items.length,
          `${label} ${style}: duplicate catalog items`);
        assert(!items.some((item) => (item.links || []).some((link) => /lamoda/i.test(`${link.store} ${link.url}`))),
          `${label} ${style}: Lamoda product-search link returned`);
        if (mode === "build") {
          for (const item of accessories) {
            const replacement = outfitEngine.replace(style, gender, season, items, item.cat, item.name);
            assert(replacement && replacement.cat === "X" && replacement.catName === "Аксессуары"
              && replacement.name !== item.name,
            `${label} ${style}: accessory replacement failed`);
            const replacementRow = byPid.get(replacement.pid);
            assert(replacementRow && replacementRow[4].includes(sourceTag),
              `${label} ${style}: accessory replacement crossed the source-archive boundary`);
          }
        }
        cases++;
      }
    }
  }
  const originalCatalog = context.CATALOG;
  const sourceProbe = [
    ["T", "Rick Owens archive leather jacket", "Rick Owens", 1000, TAG_CODES.archive, "u", "all", "probe", "source-top", "black", ""],
    ["T", "Indie Sleaze neighbor jacket", "Other brand", 900, TAG_CODES.indie, "u", "all", "probe", "neighbor-top", "black", ""],
    ["B", "Indie Sleaze neighbor trousers", "Other brand", 900, TAG_CODES.indie, "u", "all", "probe", "neighbor-bottom", "black", ""],
    ["S", "Indie Sleaze neighbor boots", "Other brand", 900, TAG_CODES.indie, "u", "all", "probe", "neighbor-shoes", "black", ""],
    ["G", "Indie Sleaze neighbor bag", "Other brand", 50, TAG_CODES.indie, "u", "all", "probe", "neighbor-bag", "black", ""],
  ];
  context.CATALOG = sourceProbe;
  const sourceProbeOutfit = outfitEngine.build("archive", "any", "all");
  assert(sourceProbeOutfit.items.every((item) => {
    const row = sourceProbe.find((entry) => entry[8] === item.pid);
    return row && row[4].includes(TAG_CODES.archive);
  }), `${label}: synthetic outfit borrowed an item from the Indie Sleaze archive`);
  const sourceProbeTop = { cat: "T", name: "Rick Owens archive leather jacket" };
  const sourceProbeReplacement = outfitEngine.replace(
    "archive", "any", "all", [sourceProbeTop], "T", sourceProbeTop.name);
  if (sourceProbeReplacement) {
    const row = sourceProbe.find((entry) => entry[8] === sourceProbeReplacement.pid);
    assert(row && row[4].includes(TAG_CODES.archive),
      `${label}: synthetic replacement borrowed from a neighboring archive`);
  }
  context.CATALOG = sourceProbe.filter((entry) => !entry[4].includes(TAG_CODES.archive));
  const noArchiveItems = outfitEngine.build("archive", "any", "all");
  assert.strictEqual(noArchiveItems.items.length, 0,
    `${label}: neighbor-only catalog must stay empty for Archive Fashion`);
  context.CATALOG = originalCatalog;

  for (const mode of ["build", "rebuild"]) {
    const result = mode === "build"
      ? outfitEngine.build("archive", "any", "all")
      : outfitEngine.rebuild("archive", "any", "all", 20261210, []);
    const coldGarment = (result.items || []).some((item) => ["O", "T", "D"].includes(item.cat)
      && ["winter", "demi"].includes(item.season));
    if (coldGarment) assert((result.items || []).some((item) => item.cat === "H"),
      `${label} archive/all/${mode}: cold garment should add separate headwear`);
  }
  for (const mode of ["build", "rebuild"]) {
    const result = mode === "build"
      ? outfitEngine.build("archive", "any", "winter")
      : outfitEngine.rebuild("archive", "any", "winter", 20261211, []);
    assert((result.items || []).some((item) => item.cat === "H"),
      `${label} archive/winter/${mode}: separate headwear missing`);
  }

  console.log(`${label}: ${cases} build/rebuild cases; reviewed categories; cold-outfit headwear; auth animation present`);
}

function testStandaloneEngine() {
  const catalogSource = fs.readFileSync(path.join(ROOT, "catalog/catalog_js.txt"), "utf8");
  const catalog = readJsonAssignment(catalogSource, "const CATALOG=");
  assert.strictEqual(catalog.length, 681);
  assert(!catalog.some((item) => item[0] === "C"), "utility catalog contains removed category C");
  const byName = new Map(catalog.map((row) => [row[1], row]));

  const root = { CATALOG: catalog };
  const context = { window: root, console, Math, Date };
  vm.createContext(context);
  const source = fs.readFileSync(path.join(ROOT, "catalog/js_engine.js"), "utf8");
  vm.runInContext(source, context, { timeout: 5000 });
  const engine = root.OutfitEngine;
  assertSummerOnlySelectionPolicy("standalone", (season, probe) =>
    engine.build("casual", "any", season, 0, probe));
  assert.deepStrictEqual(JSON.parse(JSON.stringify(engine.STYLE_TAGS)), EXPECTED_TAGS,
    "standalone: style map differs from contract");
  const standaloneNeighbours = Object.fromEntries(STYLES.map((id) => [
    TAG_CODES[id], STYLE_CONTRACT.neighbors[id].map((neighbor) => TAG_CODES[neighbor]).join(""),
  ]));
  assert.deepStrictEqual(JSON.parse(JSON.stringify(engine.NEIGHBOURS)), standaloneNeighbours,
    "standalone: neighbors differ from contract");
  assert.throws(() => engine.build("goth", "any", "all", 0, catalog), /Unsupported style ID/,
    "standalone: accepted a retired style ID");
  for (const type of ACCESSORY_TYPES) {
    assert.strictEqual(engine.CAT_NAME[type], "Аксессуары", `standalone: ${type} not grouped as accessories`);
  }
  assert.strictEqual(engine.CAT_NAME.H, "Головной убор", "standalone: H must remain headwear");
  assert(!Object.prototype.hasOwnProperty.call(engine.CAT_NAME, "C"), "standalone: category C name remains");
  const budgets = [0, 10000, 15000, 20000, 30000, 50000, 60000];
  let cases = 0;
  let tooLowCases = 0;

  for (const style of STYLES) {
    for (const gender of ["any", "m", "f"]) {
      for (const season of ["all", "summer", "winter", "demi"]) {
        for (const budget of budgets) {
          const result = engine.build(style, gender, season, budget, catalog);
          const sourceTag = TAG_CODES[style];
          const styleExistsInSources = catalog.some((row) => row[4].includes(sourceTag));
          if (!styleExistsInSources) {
            assert.strictEqual(result.items.length, 0,
              `${style}/${gender}/${season}/${budget}: absent archive must not fall back to a neighboring style`);
            assert.strictEqual(result.adapted, false, `${style}: strict selection cannot be marked adapted`);
            cases++;
            continue;
          }
          assert(result.items.every((item) => {
            const row = byName.get(item.name);
            return row && row[4].includes(sourceTag);
          }), `${style}/${gender}/${season}/${budget}: outfit contains an item from another source archive`);
          const accessories = result.items.filter((item) => item.cat === "X");
          const headwear = result.items.filter((item) => item.cat === "H");
          assert(accessories.length >= 1 && accessories.length <= 3,
            `${style}/${gender}/${season}/${budget}: ${accessories.length} accessories`);
          assert(accessories.every((item) => item.catName === "Аксессуары"
            && ACCESSORY_TYPES.has(item.subtype)), `${style}: accessory grouping mismatch`);
          assert(headwear.every((item) => item.catName === "Головной убор"),
            `${style}: headwear label mismatch`);
          assert.strictEqual(new Set(result.items.map((item) => item.name)).size, result.items.length,
            `${style}: duplicate items`);
          if (budget > 0) {
            if (result.tooLow) {
              tooLowCases++;
              assert(result.minCost > budget, `${style}: tooLow flag without minimum-cost explanation`);
            } else {
              assert(result.total <= budget, `${style}: unflagged outfit exceeds budget`);
            }
          }
          assert(!result.items.some((item) => (item.links || []).some((link) => /lamoda/i.test(`${link.store} ${link.url}`))),
            `${style}: Lamoda search link returned`);
          cases++;
        }
      }
    }
  }

  const originalCatalog = root.CATALOG;
  const sourceProbe = [
    ["T", "Rick Owens archive leather jacket", "Rick Owens", 1000, TAG_CODES.archive, "u", "all", "probe", "source-top", "black", ""],
    ["T", "Indie Sleaze neighbor jacket", "Other brand", 900, TAG_CODES.indie, "u", "all", "probe", "neighbor-top", "black", ""],
    ["B", "Indie Sleaze neighbor trousers", "Other brand", 900, TAG_CODES.indie, "u", "all", "probe", "neighbor-bottom", "black", ""],
    ["S", "Indie Sleaze neighbor boots", "Other brand", 900, TAG_CODES.indie, "u", "all", "probe", "neighbor-shoes", "black", ""],
    ["G", "Indie Sleaze neighbor bag", "Other brand", 50, TAG_CODES.indie, "u", "all", "probe", "neighbor-bag", "black", ""],
  ];
  root.CATALOG = sourceProbe;
  const sourceProbeOutfit = engine.build("archive", "any", "all", 0, sourceProbe);
  assert(sourceProbeOutfit.items.every((item) => {
    const row = sourceProbe.find((entry) => entry[1] === item.name);
    return row && row[4].includes(TAG_CODES.archive);
  }), "standalone: synthetic outfit borrowed an item from the Indie Sleaze archive");
  const sourceProbeTop = { cat: "T", name: "Rick Owens archive leather jacket" };
  const sourceProbeReplacement = engine.replace(
    "archive", "any", "all", 0, [sourceProbeTop], "T", sourceProbeTop.name);
  if (sourceProbeReplacement) {
    const row = sourceProbe.find((entry) => entry[1] === sourceProbeReplacement.name);
    assert(row && row[4].includes(TAG_CODES.archive),
      "standalone: synthetic replacement borrowed from a neighboring archive");
  }
  root.CATALOG = sourceProbe.filter((entry) => !entry[4].includes(TAG_CODES.archive));
  assert.strictEqual(engine.build("archive", "any", "all", 0, root.CATALOG).items.length, 0,
    "standalone: neighbor-only catalog must stay empty for Archive Fashion");
  root.CATALOG = originalCatalog;

  function headwearProbeCatalog(topSeason) {
    return [
      ["T", "Probe top", "Top brand", 1000, "ca", "u", topSeason, "Probe top", "probe-top", "black", ""],
      ["B", "Probe bottom", "Bottom brand", 1000, "ca", "u", "all", "Probe bottom", "probe-bottom", "black", ""],
      ["S", "Probe shoes", "Shoe brand", 1000, "ca", "u", "all", "Probe shoes", "probe-shoes", "black", ""],
      ["G", "Probe bag", "Bag brand", 100, "ca", "u", "all", "Probe bag", "probe-bag", "black", ""],
      ["H", "Probe hat", "Hat brand", 100, "ca", "u", "all", "Probe hat", "probe-hat", "black", ""],
    ];
  }
  const coldLayerOutfit = engine.build("casual", "any", "all", 0, headwearProbeCatalog("winter"));
  assert(coldLayerOutfit.items.some((item) => item.cat === "H"),
    "standalone: selected winter top in all-season outfit should add separate headwear");
  const warmLayerOutfit = engine.build("casual", "any", "all", 0, headwearProbeCatalog("all"));
  assert(!warmLayerOutfit.items.some((item) => item.cat === "H"),
    "standalone: warm all-season outfit should not force headwear");

  // Probe remaining-budget replacement against outfits that are not too-low.
  let replacements = 0;
  for (const style of STYLES) {
    for (const [gender, season] of [["any", "all"], ["f", "winter"]]) {
      const budget = 100000;
      const outfit = engine.build(style, gender, season, budget, catalog);
      if (outfit.tooLow) continue;
      for (const item of outfit.items.filter((entry) => entry.cat === "X")) {
        const replacement = engine.replace(style, gender, season, budget, outfit.items, "X", item.name);
        if (replacement) {
          const replacementTotal = outfit.total - item.price + replacement.price;
          assert(replacementTotal <= budget,
            `${style}: accessory replacement exceeds budget (${replacementTotal} > ${budget})`);
          assert(replacement.cat === "X" && replacement.catName === "Аксессуары",
            `${style}: replacement left the unified accessory group`);
          const replacementRow = byName.get(replacement.name);
          assert(replacementRow && replacementRow[4].includes(TAG_CODES[style]),
            `${style}: replacement crossed the source-archive boundary`);
          replacements++;
        }
      }
    }
  }
  console.log(`catalog/js_engine.js: ${cases} budget cases (${tooLowCases} explicitly too-low); ${replacements} capped accessory replacements`);
}

function testCatalogContractParity() {
  const manifest = JSON.parse(fs.readFileSync(path.join(ROOT, "catalog/catalog_items.json"), "utf8"));
  assert.deepStrictEqual(manifest.style_labels, DISPLAY_NAMES, "manifest display-name map differs from contract");
  assert.strictEqual(manifest.items.length, 681, "manifest item count changed");
  assert.strictEqual(manifest.style_membership_policy,
    "source_archive_only; fit_styles_estimate is descriptive metadata and does not affect filters or outfit selection");
  const sharedSourceItems = [];
  const manifestRows = manifest.items.map((item) => {
    assert(item.styles.every((id) => STYLES.includes(id)), `${item.pid}: unsupported source style`);
    assert(item.fit_styles_estimate.every((id) => STYLES.includes(id)), `${item.pid}: unsupported fit style`);
    const sourceFiles = item.source_files || [];
    assert(sourceFiles.length > 0, `${item.pid}: source-file provenance missing`);
    const sourceArchives = new Set(sourceFiles.map((file) => file.archive));
    const sourceStyles = new Set(sourceFiles.map((file) => {
      assert(SOURCE_ARCHIVE_STYLES[file.archive], `${item.pid}: unknown source archive ${file.archive}`);
      assert.strictEqual(file.style, SOURCE_ARCHIVE_STYLES[file.archive],
        `${item.pid}: source archive/style mismatch`);
      return file.style;
    }));
    const expectedStyles = STYLES.filter((id) => sourceStyles.has(id));
    const expectedArchives = Object.keys(SOURCE_ARCHIVE_STYLES).filter((name) => sourceArchives.has(name));
    const expectedTags = expectedStyles.map((id) => TAG_CODES[id]).join("");
    assert.deepStrictEqual(item.styles, expectedStyles, `${item.pid}: style membership must follow source archives only`);
    assert.deepStrictEqual(item.style_labels, expectedStyles.map((id) => DISPLAY_NAMES[id]),
      `${item.pid}: display labels must follow source archives only`);
    assert.deepStrictEqual(item.source_archives, expectedArchives,
      `${item.pid}: source archive list differs from file provenance`);
    assert.strictEqual(item.tags, expectedTags, `${item.pid}: heuristic styles leaked into compact tags`);
    assert.strictEqual(item.row[4], expectedTags, `${item.pid}: compact catalog tag differs from source archives`);
    if (expectedStyles.length > 1) sharedSourceItems.push(item);
    return item.row;
  });
  assert.strictEqual(sharedSourceItems.length, 45, "the 45 exact cross-archive duplicates should remain shared");
  assert(sharedSourceItems.every((item) => item.styles.join("/") === "archive/indie"
    && item.source_archives.join("/") === "archive.zip/indie sleaze.zip"),
  "only items present in both Archive and Indie Sleaze archives may carry both style tags");
  assert(manifest.items.some((item) => item.fit_styles_estimate.includes("oldmoney")
    && !item.styles.includes("oldmoney") && !item.tags.includes(TAG_CODES.oldmoney)),
  "heuristic fit estimates must remain descriptive and must not create style membership");
  const categoryCounts = manifestRows.reduce((counts, row) => {
    counts[row[0]] = (counts[row[0]] || 0) + 1;
    return counts;
  }, {});
  assert.deepStrictEqual(categoryCounts, {
    T: 137, B: 127, S: 129, O: 112, H: 91,
    G: 30, J: 18, R: 10, F: 5, X: 16, Y: 4, K: 1, P: 1,
  }, "reviewed category distribution changed (including Streetwear accessory subtypes)");
  assert.strictEqual(manifest.source_file_count, 726, "source archive file count changed");
  assert.strictEqual(manifest.unique_item_count, 681, "unique item count differs from manifest");
  assert.strictEqual(manifest.duplicate_image_count, 45, "duplicate image audit changed");
  assert.deepStrictEqual(manifest.incremental_import, {
    existing_items_preserved: 437,
    streetwear_items_added: 244,
    strategy: "append-only; existing metadata preserved except source-only style membership",
  }, "incremental import metadata should document the additive update and tag normalization");
  const sourceStyleCounts = manifest.items.reduce((counts, item) => {
    for (const style of item.styles) counts[style] = (counts[style] || 0) + 1;
    return counts;
  }, {});
  assert.deepStrictEqual(sourceStyleCounts, { archive: 268, indie: 214, streetwear: 244 },
    "source style labels do not match the three imported Drive archives");
  const streetwearItems = manifest.items.filter((item) => item.styles.includes("streetwear"));
  assert.strictEqual(streetwearItems.length, 244, "Streetwear must add exactly 244 source-tagged items");
  assert(streetwearItems.every((item) => item.style_labels.includes("Streetwear")
    && item.row[4].includes("st")), "a new Streetwear item is missing its display label or outfit tag");
  const htmlWithFresh = fs.readFileSync(path.join(ROOT, "index.html"), "utf8");
  const freshIds = readJsonAssignment(htmlWithFresh, "const FRESH=");
  assert.strictEqual(Object.keys(freshIds).length, 681, "freshness map must preserve all current IDs");
  assert(streetwearItems.every((item) => freshIds[item.pid] === 2),
    "new Streetwear items should receive the normal freshness marker");
  const streetwearSource = manifest.source.find((source) => source.name === "streetwear.zip");
  assert(streetwearSource && streetwearSource.drive_id === "1r8WQpZsaMghMXoKzNwnJ-tI5du3iQdgZ"
    && streetwearSource.file_count === 244, "Streetwear Drive source provenance is missing");
  for (const directory of ["photos", "site/photos", "app-native/assets/photos"]) {
    const imageIds = fs.readdirSync(path.join(ROOT, directory))
      .filter((filename) => filename.endsWith(".webp"))
      .map((filename) => filename.slice(0, -5)).sort();
    assert.deepStrictEqual(imageIds, manifest.items.map((item) => item.pid).sort(),
      `${directory}: active images differ from the manifest`);
  }
  const nativeCatalog = JSON.parse(fs.readFileSync(path.join(ROOT, "app-native/assets/catalog.json"), "utf8"));
  const standaloneCatalog = readJsonAssignment(fs.readFileSync(path.join(ROOT, "catalog/catalog_js.txt"), "utf8"), "const CATALOG=");
  assert.deepStrictEqual(manifestRows, nativeCatalog, "manifest and Android catalog rows differ");
  assert.deepStrictEqual(manifestRows, standaloneCatalog, "manifest and standalone JS catalog rows differ");
  const nativeStyles = JSON.parse(fs.readFileSync(path.join(ROOT, "app-native/assets/styles.json"), "utf8"));
  assert.deepStrictEqual(nativeStyles.map((style) => [style.id, style.name]),
    STYLES.map((id) => [id, DISPLAY_NAMES[id]]), "Android style data differs from contract");
  for (const file of ["index.html", "site/index.html"]) {
    const embedded = readJsonAssignment(fs.readFileSync(path.join(ROOT, file), "utf8"), "const CATALOG=");
    assert.deepStrictEqual(embedded, manifestRows, `${file}: embedded catalog differs from canonical manifest`);
  }
  console.log("catalog/native/web style contract parity: 7 styles and 681 rows");
}

testCatalogContractParity();
testWebBuild("index.html", "root web build");
testWebBuild("site/index.html", "site web build");
testStandaloneEngine();
