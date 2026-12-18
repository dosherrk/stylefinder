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
  "vintage.zip": "vintage",
  "old money.rar": "oldmoney",
  "Casual.rar": "casual",
  "Y2K.zip": "y2k",
};
const EXPECTED_CATALOG_COUNT = 1548;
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
  assert.strictEqual(catalog.length, EXPECTED_CATALOG_COUNT, `${label}: unexpected catalog size`);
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
  assert.strictEqual(summerShorts.length, 12, `${label}: expected all 12 shorts/jorts records, including Y2K`);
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
  assert.strictEqual(catalog.filter((item) => item[0] === "T").length, 288,
    `${label}: expected 288 top items after all additive imports and category review`);
  assert.strictEqual(catalog.filter((item) => item[0] === "O").length, 253,
    `${label}: expected 253 outerwear items after all additive imports and category review`);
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
  assert(nameFunctionBlock && groupsFunctionBlock && markFunctionBlock
    && itemFunctionBlock && listFunctionBlock && viewportFunctionBlock && pairViewportFunctionBlock,
    `${label}: floating-brand renderers or viewport helpers are missing`);
  const logoContext = {};
  vm.runInNewContext([
    `var BRAND_LOGOS = ${logoMapBlock[1]};`,
    nameFunctionBlock[0], groupsFunctionBlock[0], markFunctionBlock[0],
    itemFunctionBlock[0], listFunctionBlock[0], viewportFunctionBlock[0], pairViewportFunctionBlock[0],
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
    const cardLabel = logoContext.brandNameHtml(brand);
    assert.strictEqual(cardLabel, `<span class="f-brand-name">${safeBrand}</span>`,
      `${label}: outfit-card brand label should be text only`);
    const floatingMark = logoContext.brandFloaterMarkHtml(brand);
    assert(floatingMark.startsWith(`<img class="f-brand-logo ${asset.className}"`)
      && floatingMark.includes(`src="${logoMap[brand].src}"`)
      && floatingMark.includes('alt="" aria-hidden="true"'),
      `${label}: ${brand} floating mark should be a standalone accessible logo`);
  }
  const escapedName = '<span class="f-brand-name">&lt;script&gt;&quot;&amp;&#39;</span>';
  assert.strictEqual(logoContext.brandNameHtml(`<script>"&'`), escapedName,
    `${label}: card brand name is not HTML-escaped`);
  assert.strictEqual(logoContext.brandFloaterMarkHtml(`<script>"&'`),
    escapedName.replace('f-brand-name', 'brand-floater-name'),
    `${label}: floating fallback brand name is not HTML-escaped`);

  const constellationBlock = html.match(/<aside class="brand-constellation" id="brandConstellation" aria-labelledby="brandConstellationHeading">([\s\S]*?)<\/aside>\s*<script>/);
  assert(constellationBlock && /id="brandConstellationHeading"/.test(constellationBlock[1])
    && /id="brandFloaterList"/.test(constellationBlock[1]),
    `${label}: accessible floating-brand container is missing`);
  assert(!/brand-rail|brandRail/.test(html), `${label}: obsolete grouped side-rail markup remains`);
  const brandCssBlock = html.match(/\/\* Standalone brand marks are positioned[\s\S]*?@media\(prefers-reduced-motion:reduce\)\{[\s\S]*?\n\}/);
  assert(brandCssBlock && /\.brand-constellation\{position:absolute/.test(brandCssBlock[0])
    && /\.brand-floater\{position:absolute/.test(brandCssBlock[0])
    && !/position:fixed/.test(brandCssBlock[0])
    && /border:0[^}]*background:none[^}]*box-shadow:none/.test(brandCssBlock[0])
    && /\.brand-floater\{[^}]*min-height:50px/.test(brandCssBlock[0])
    && /\.brand-floater \.f-brand-logo\{[^}]*max-height:50px/.test(brandCssBlock[0])
    && /\.brand-floater \.f-brand-logo--large\{max-height:68px\}/.test(brandCssBlock[0])
    && /@media\(max-width:1359px\)[\s\S]*?\.brand-floater \.f-brand-logo--large\{max-height:54px\}/.test(brandCssBlock[0])
    && /@media\(max-width:560px\)[\s\S]*?\.brand-floater \.f-brand-logo--large\{max-height:46px\}/.test(brandCssBlock[0])
    && /\.brand-floater \.f-brand-logo--bw\{filter:none;opacity:1\}/.test(brandCssBlock[0])
    && /\.brand-floater-name--if-six-was-nine\{font-size:16px;font-weight:600;letter-spacing:\.06em\}/.test(brandCssBlock[0])
    && /@media\(max-width:560px\)[\s\S]*?\.brand-floater-name--if-six-was-nine\{font-size:14px\}/.test(brandCssBlock[0])
    && /\.brand-floater\{[^}]*opacity:0;visibility:hidden;transform:translate3d\(-115vw,0,0\) scale\(\.82\);filter:blur\(6px\);transition:opacity \.62s cubic-bezier\(\.2,\.7,\.2,1\),transform \.75s cubic-bezier\(\.2,\.7,\.2,1\),filter \.62s cubic-bezier\(\.2,\.7,\.2,1\),visibility 0s linear \.75s\}/.test(brandCssBlock[0])
    && /\.brand-floater--right\{right:var\(--brand-x,12px\);transform:translate3d\(115vw,0,0\) scale\(\.82\)\}/.test(brandCssBlock[0])
    && /\.brand-floater\.is-visible\{visibility:visible;opacity:1;transform:translate3d\(0,0,0\) scale\(1\);filter:blur\(0\);transition:opacity \.62s cubic-bezier\(\.2,\.7,\.2,1\),transform \.75s cubic-bezier\(\.2,\.7,\.2,1\),filter \.62s cubic-bezier\(\.2,\.7,\.2,1\),visibility 0s;will-change:transform,opacity,filter\}/.test(brandCssBlock[0])
    && /\.brand-floater\.is-exiting\{visibility:visible;animation:brandFlyOutLeft \.6s cubic-bezier\(\.4,0,\.8,\.4\) both;will-change:transform,opacity,filter\}/.test(brandCssBlock[0])
    && /\.brand-floater--right\.is-exiting\{animation-name:brandFlyOutRight\}/.test(brandCssBlock[0])
    && /@keyframes brandFlyOutLeft\{0%\{opacity:1;filter:blur\(0\);transform:translate3d\(0,0,0\) scale\(1\)\}55%\{opacity:\.55;filter:blur\(3px\);transform:translate3d\(-10px,0,0\) scale\(\.88\)\}100%\{opacity:0;visibility:hidden;filter:blur\(8px\);transform:translate3d\(-115vw,0,0\) scale\(\.72\)\}\}/.test(brandCssBlock[0])
    && /@keyframes brandFlyOutRight\{0%\{opacity:1;filter:blur\(0\);transform:translate3d\(0,0,0\) scale\(1\)\}55%\{opacity:\.55;filter:blur\(3px\);transform:translate3d\(10px,0,0\) scale\(\.88\)\}100%\{opacity:0;visibility:hidden;filter:blur\(8px\);transform:translate3d\(115vw,0,0\) scale\(\.72\)\}\}/.test(brandCssBlock[0])
    && /@media\(prefers-reduced-motion:reduce\)[\s\S]*?\.brand-floater,.brand-floater\.is-visible,.brand-floater\.is-exiting\{transition:none!important;animation:none!important;transform:none!important;filter:none!important;will-change:auto\}[\s\S]*?\.brand-floater\.is-visible\{visibility:visible;opacity:1\}[\s\S]*?\.brand-floater\.is-exiting\{visibility:hidden;opacity:0\}/.test(brandCssBlock[0])
    && /@media\(max-width:1359px\)[\s\S]*?\.brand-constellation-list\{position:relative[^}]*display:grid/.test(brandCssBlock[0]),
    `${label}: marks must be unboxed, anchored, reversible from both edges, and responsive`);
  const scrollInitBlock = html.match(/window\.addEventListener\('scroll',handleScroll[\s\S]*?\n  \}\)\(\);/);
  assert(/addEventListener\('scroll',handleScroll/.test(html)
    && /var scheduled=false,layoutScheduled=false,hasScrolled=false/.test(html)
    && /function setBrandFloaterVisible\(item,visible\)\{[\s\S]*?item\.classList\.remove\('is-exiting'\)[\s\S]*?item\.classList\.add\('is-visible'\)[\s\S]*?item\.setAttribute\('aria-hidden','false'\)[\s\S]*?item\.classList\.remove\('is-visible'\)[\s\S]*?item\.classList\.add\('is-exiting'\)[\s\S]*?item\.setAttribute\('aria-hidden','true'\)/.test(html)
    && /list\.addEventListener\('animationend',function\(event\)\{[\s\S]*?event\.animationName==='brandFlyOutLeft'\|\|event\.animationName==='brandFlyOutRight'[\s\S]*?item\.classList\.remove\('is-exiting'\)/.test(html)
    && /var viewportInset=Math\.min\(120,Math\.round\(viewportHeight\*\.15\)\)/.test(html)
    && /for\(var index=0;index<items\.length;index\+=2\)[\s\S]*?var firstRect=item\.getBoundingClientRect\(\);[\s\S]*?var secondRect=partner\?partner\.getBoundingClientRect\(\):null;[\s\S]*?brandFloaterPairInViewport\(firstRect,secondRect,viewportHeight,viewportInset\)[\s\S]*?setBrandFloaterVisible\(item,visible\)[\s\S]*?if\(partner\) setBrandFloaterVisible\(partner,visible\)/.test(html)
    && !/revealTarget|revealTimer|scrollStartThreshold|brandFloaterVisibleCount/.test(html)
    && /if\(!hasScrolled\|\|scheduled\) return/.test(html)
    && /function handleScroll\(\)\{\s*var scrollTop=Number\(window\.scrollY\|\|window\.pageYOffset\|\|0\);\s*if\(scrollTop>0\) hasScrolled=true;\s*syncVisibility\(\);\s*\}/.test(html)
    && scrollInitBlock && !/\n\s*syncVisibility\(\);\s*\n/.test(scrollInitBlock[0])
    && /tag===\"st\"\) labels\.push\(\"Streetwear\"\)/.test(html)
    && /brandConstellationGroups\(window\.CATALOG\)/.test(html)
    && /brandFloaterLayout\(items,wrap,layer\)/.test(html)
    && /var pageHeight=wrap\.offsetHeight\|\|wrap\.scrollHeight/.test(html)
    && /var topInset=Math\.max\(150,Math\.round\(viewportHeight\*\.82\)\)/.test(html)
    && /var width=Math\.max\(64,Math\.min\(190,Math\.round\(gutter\*\.68\)\)\)/.test(html)
    && /var rowCount=Math\.max\(1,Math\.ceil\(items\.length\/2\)\)/.test(html)
    && /var rowSpan=Math\.max\(1,rowCount-1\)/.test(html)
    && /var row=Math\.floor\(index\/2\)/.test(html)
    && /var top=topInset\+verticalSpace\*\(row\/rowSpan\)/.test(html)
    && /var leftX=Math\.max\(0,Math\.round\(\(leftGutter-width\)\/2\)\)/.test(html)
    && /var rightX=Math\.max\(0,Math\.round\(\(rightGutter-width\)\/2\)\)/.test(html)
    && /item\.style\.left=leftX\+'px'/.test(html)
    && /item\.style\.right=rightX\+'px'/.test(html)
    && /brandFloaterPairInViewport\(firstRect,secondRect,viewportHeight,viewportInset\)/.test(html)
    && /item\.getBoundingClientRect\(\)/.test(html)
    && /classList\.add\('is-visible'/.test(html)
    && /setAttribute\('aria-hidden','false'\)/.test(html),
    `${label}: pairs should animate out, then return from both sides on reverse scroll`);
  const counts = new Map();
  for (const item of catalog) {
    const brand = String(item[2] || "").trim();
    if (brand) counts.set(brand, (counts.get(brand) || 0) + 1);
  }
  const excludedFloaters = ["Dior Homme", "Comme des Garçons Homme"];
  const expectedPopular = Array.from(counts.entries())
    .sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0], "en", { sensitivity: "base" }))
    .filter(([brand]) => !excludedFloaters.includes(brand))
    .slice(0, 16)
    .map(([brand]) => brand);
  const textOnlyBrands = expectedPopular.filter((brand) => !Object.prototype.hasOwnProperty.call(logoAssets, brand));
  assert(textOnlyBrands.every((brand) => typeof brand === "string" && brand.trim().length > 1),
    `${label}: text-only popular brands should have a readable fallback label`);
  assert(excludedFloaters.every((brand) => !expectedPopular.includes(brand)),
    `${label}: Dior Homme and Comme des Garçons Homme should not appear as floating labels`);
  for (const brand of textOnlyBrands) {
    const safeBrand = brand.replace(/&/g, "&amp;");
    const expectedText = `<span class="f-brand-name">${safeBrand}</span>`;
    assert.strictEqual(logoContext.brandNameHtml(brand), expectedText,
      `${label}: ${brand} text fallback failed in an outfit card`);
    const floaterClass = brand === "If Six Was Nine"
      ? "brand-floater-name brand-floater-name--if-six-was-nine"
      : "brand-floater-name";
    assert.strictEqual(logoContext.brandFloaterMarkHtml(brand),
      `<span class="${floaterClass}">${safeBrand}</span>`,
      `${label}: ${brand} text-only floating mark should be readable and correctly styled`);
  }
  assert(Object.keys(logoMap).every((brand) => counts.has(brand)),
    `${label}: embedded logo map contains a brand with no catalog items`);
  const expectedGroups = {
    left: expectedPopular.filter((_, index) => index % 2 === 0),
    right: expectedPopular.filter((_, index) => index % 2 === 1),
  };
  assert.deepStrictEqual(JSON.parse(JSON.stringify(logoContext.brandConstellationGroups(catalog))), expectedGroups,
    `${label}: floating marks should split the 16 most common catalog brands evenly across both sides`);
  assert.strictEqual(expectedGroups.left.length, 8, `${label}: left side should have 8 floating marks`);
  assert.strictEqual(expectedGroups.right.length, 8, `${label}: right side should have 8 floating marks`);
  const floatingMarkup = logoContext.brandFloaterListHtml(expectedGroups);
  const floatingItems = Array.from(floatingMarkup.matchAll(/<li class="brand-floater brand-floater--(left|right)" data-brand-index="(\d+)" aria-hidden="true">/g));
  assert.strictEqual(floatingItems.length, 16, `${label}: each popular brand should get its own floating item`);
  assert(!/style=|background|border-radius/.test(floatingMarkup),
    `${label}: generated marks should not have a badge or per-item layout baked into their markup`);
  floatingItems.forEach((match, index) => {
    assert.strictEqual(Number(match[2]), index, `${label}: floating items should retain popularity order`);
    assert.strictEqual(match[1], index % 2 === 0 ? "left" : "right",
      `${label}: floating brands should alternate between the side margins`);
  });
  assert.deepStrictEqual([
    logoContext.brandFloaterInViewport(20, 60, 100, 12),
    logoContext.brandFloaterInViewport(-50, -1, 100, 12),
    logoContext.brandFloaterInViewport(100, 150, 100, 12),
    logoContext.brandFloaterInViewport(-40, 10, 100, 12),
    logoContext.brandFloaterInViewport(90, 110, 100, 12),
    logoContext.brandFloaterInViewport(0, 10, 0, 12),
    logoContext.brandFloaterInViewport(-10, 10, 100),
  ], [true, false, false, false, false, false, true],
  `${label}: visibility should switch inside the viewport inset, before a mark leaves the screen`);
  assert.deepStrictEqual([
    logoContext.brandFloaterPairInViewport({ top: 20, bottom: 60 }, { top: 20, bottom: 60 }, 100, 12),
    logoContext.brandFloaterPairInViewport({ top: 20, bottom: 60 }, { top: -40, bottom: 10 }, 100, 12),
    logoContext.brandFloaterPairInViewport({ top: -50, bottom: -10 }, { top: 20, bottom: 60 }, 100, 12),
    logoContext.brandFloaterPairInViewport({ top: 20, bottom: 60 }, null, 100, 12),
  ], [true, false, false, true],
  `${label}: paired marks should cross the inset visibility boundary together`);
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
  assert.strictEqual(catalog.length, EXPECTED_CATALOG_COUNT);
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
  assert.strictEqual(manifest.items.length, EXPECTED_CATALOG_COUNT, "manifest item count changed");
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
  assert.strictEqual(sharedSourceItems.length, 46, "the exact cross-archive duplicate set should remain shared");
  const archiveIndieShared = sharedSourceItems.filter((item) => item.styles.join("/") === "archive/indie");
  const archiveVintageShared = sharedSourceItems.filter((item) => item.styles.join("/") === "archive/vintage");
  assert.strictEqual(archiveIndieShared.length, 45);
  assert.strictEqual(archiveVintageShared.length, 1);
  assert(archiveIndieShared.every((item) => item.source_archives.join("/") === "archive.zip/indie sleaze.zip"),
    "Archive + Indie tags must come only from the 45 exact duplicate source images");
  assert(archiveVintageShared.every((item) => item.source_archives.join("/") === "archive.zip/vintage.zip"),
    "Archive + Vintage tags must come only from the one exact duplicate source image");
  assert(manifest.items.some((item) => item.fit_styles_estimate.includes("oldmoney")
    && !item.styles.includes("oldmoney") && !item.tags.includes(TAG_CODES.oldmoney)),
  "heuristic fit estimates must remain descriptive and must not create style membership");
  const categoryCounts = manifestRows.reduce((counts, row) => {
    counts[row[0]] = (counts[row[0]] || 0) + 1;
    return counts;
  }, {});
  assert.deepStrictEqual(categoryCounts, {
    T: 288, B: 282, S: 274, O: 253, H: 222,
    G: 79, J: 32, R: 24, F: 9, X: 54, Y: 14, K: 5, P: 12,
  }, "reviewed category distribution changed after the Y2K archive import");
  assert.strictEqual(manifest.source_file_count, 1598, "source archive file count changed");
  assert.strictEqual(manifest.unique_item_count, EXPECTED_CATALOG_COUNT, "unique item count differs from manifest");
  assert.strictEqual(manifest.duplicate_image_count, 48, "duplicate image audit changed");
  assert.strictEqual(manifest.exact_duplicate_image_count, 48, "exact-duplicate image count changed");
  assert.strictEqual(manifest.near_duplicate_product_image_count, 0, "unconfirmed Y2K pHash candidates must not be merged");
  assert.strictEqual(manifest.within_archive_duplicate_count, 2, "within-archive exact duplicate count changed");
  assert.strictEqual(manifest.cross_archive_duplicate_hashes, 46, "cross-archive exact duplicate count changed");
  assert.strictEqual(manifest.duplicate_image_count_includes_manual_near_duplicate_merges, false);
  assert.strictEqual(manifest.excluded_source_file_count, 2, "excluded hosiery count changed");
  assert.strictEqual(manifest.incremental_import.existing_items_preserved, 1025);
  assert.strictEqual(manifest.incremental_import.vintage_items_added, 42);
  assert.strictEqual(manifest.incremental_import.vintage_items_added_total, 229);
  assert.strictEqual(manifest.incremental_import.vintage_source_files, 230);
  assert.strictEqual(manifest.incremental_import.streetwear_items_added, 244);
  assert.strictEqual(manifest.incremental_import.oldmoney_items_added, 157);
  assert.strictEqual(manifest.incremental_import.oldmoney_source_files, 159);
  assert.strictEqual(manifest.incremental_import.oldmoney_exact_duplicates_merged, 2);
  assert.strictEqual(manifest.incremental_import.casual_items_added, 238);
  assert.strictEqual(manifest.incremental_import.casual_source_files, 240);
  assert.strictEqual(manifest.incremental_import.casual_exact_duplicates_merged, 0);
  assert.strictEqual(manifest.incremental_import.casual_excluded_source_files, 2);
  assert.strictEqual(manifest.incremental_import.casual_existing_items_preserved, 1067);
  assert.strictEqual(manifest.incremental_import.y2k_items_added, 243);
  assert.strictEqual(manifest.incremental_import.y2k_source_files, 243);
  assert.strictEqual(manifest.incremental_import.y2k_near_duplicate_product_images_merged, 0);
  assert.strictEqual(manifest.incremental_import.y2k_near_duplicate_merge_groups, 0);
  const sourceStyleCounts = manifest.items.reduce((counts, item) => {
    for (const style of item.styles) counts[style] = (counts[style] || 0) + 1;
    return counts;
  }, {});
  assert.deepStrictEqual(sourceStyleCounts, {
    archive: 268, indie: 214, streetwear: 244, vintage: 230, oldmoney: 157, casual: 238, y2k: 243,
  }, "source style labels do not match the imported Drive archives");
  const y2kSource = manifest.source.find((source) => source.name === "Y2K.zip");
  assert(y2kSource && y2kSource.drive_id === "1nPDmdp0q_vXFn3exBbW219LYRiaUsior"
    && y2kSource.file_count === 243, "Y2K Drive source provenance is missing");
  const y2kItems = manifest.items.filter((item) => item.styles.includes("y2k"));
  assert.strictEqual(y2kItems.length, 243, "Y2K source-tag count");
  assert(y2kItems.every((item) => item.styles.join("/") === "y2k"
    && item.style_labels.join("/") === "Y2K"
    && item.tags === "y2" && item.row[4] === "y2"
    && item.source_archives.join("/") === "Y2K.zip"
    && item.source_files.length === 1
    && item.source_files[0].archive === "Y2K.zip"
    && item.source_files[0].style === "y2k"),
  "Y2K cards must have one source image each and be isolated to Y2K.zip");
  assert.deepStrictEqual(y2kItems.reduce((counts, item) => {
    counts[item.row[0]] = (counts[item.row[0]] || 0) + 1;
    return counts;
  }, {}), { B: 41, G: 17, H: 42, J: 7, O: 39, S: 40, T: 41, X: 13, Y: 3 },
  "Y2K category distribution changed");
  const reviewedJeansPaths = [
    "Джинсы/15 Black wing graphic baggy jeans.jpg",
    "Джинсы/39 Black wing print baggy jeans back view.jpg",
  ];
  const reviewedJeans = reviewedJeansPaths.map((sourcePath) => y2kItems.find((item) =>
    item.source_files[0].path === sourcePath));
  assert(reviewedJeans.every(Boolean) && new Set(reviewedJeans.map((item) => item.pid)).size === 2,
    "visually distinct wing-print jeans must remain separate catalog cards");
  const casualSource = manifest.source.find((source) => source.name === "Casual.rar");
  assert(casualSource && casualSource.drive_id === "1W-GbMfjwfJmPFhJge6ZN_DgwCXeooh6M"
    && casualSource.file_count === 240, "Casual Drive source provenance is missing");
  const casualItems = manifest.items.filter((item) => item.styles.includes("casual"));
  assert.strictEqual(casualItems.length, 238, "Casual source-tag count");
  assert(casualItems.every((item) => item.styles.join("/") === "casual"
    && item.style_labels.join("/") === "Casual"
    && item.tags === "ca" && item.row[4] === "ca"
    && item.source_archives.join("/") === "Casual.rar"
    && item.source_files.length === 1
    && item.source_files[0].archive === "Casual.rar"
    && item.source_files[0].style === "casual"
    && item.source_files[0].path.startsWith("Casual/CASUAL_200/")),
  "Casual items must be isolated to the Casual RAR source");
  assert.deepStrictEqual(casualItems.reduce((counts, item) => {
    counts[item.row[0]] = (counts[item.row[0]] || 0) + 1;
    return counts;
  }, {}), { B: 40, F: 4, G: 9, H: 40, J: 2, O: 40, P: 2, R: 4, S: 40, T: 40, X: 12, Y: 5 },
  "Casual category distribution changed");
  assert.deepStrictEqual(manifest.incremental_import.casual_excluded_source_paths.sort(), [
    "Casual/CASUAL_200/аксессуары/16 - Norse Projects Bykle Neps Wool Rib Sock.jpg",
    "Casual/CASUAL_200/аксессуары/19 - Stan Ray Field Sock (Khaki - Gold).jpg",
  ], "only the two reviewed hosiery images should be excluded");
  const vintageSource = manifest.source.find((source) => source.name === "vintage.zip");
  assert(vintageSource && vintageSource.drive_id === "12jMyuuxiCMEzlU1eHxVO9-XiZ0N-SqEl"
    && vintageSource.file_count === 230, "updated Vintage Drive source provenance is missing");
  const newVintageItems = manifest.items.filter((item) => item.source_files.some((source) =>
    source.archive === "vintage.zip" && source.path.includes("Из папки обувь")));
  assert.strictEqual(newVintageItems.length, 42, "new Vintage archive additions");
  assert(newVintageItems.every((item) => item.styles.join("/") === "vintage"
    && item.tags === "vi" && item.row[4] === "vi"
    && !item.name.toLowerCase().includes("из папки обувь")
    && !item.query.toLowerCase().includes("из папки обувь")),
  "new Vintage cards must be source-only and omit the archive-folder note from display/search text");
  assert.deepStrictEqual(newVintageItems.reduce((counts, item) => {
    counts[item.row[0]] = (counts[item.row[0]] || 0) + 1;
    return counts;
  }, {}), { B: 1, S: 41 }, "updated Vintage additions should add one bottom and 41 shoe items");
  const streetwearItems = manifest.items.filter((item) => item.styles.includes("streetwear"));
  assert.strictEqual(streetwearItems.length, 244, "Streetwear must add exactly 244 source-tagged items");
  assert(streetwearItems.every((item) => item.style_labels.includes("Streetwear")
    && item.row[4].includes("st")), "a new Streetwear item is missing its display label or outfit tag");
  const htmlWithFresh = fs.readFileSync(path.join(ROOT, "index.html"), "utf8");
  const freshIds = readJsonAssignment(htmlWithFresh, "const FRESH=");
  assert.strictEqual(Object.keys(freshIds).length, EXPECTED_CATALOG_COUNT, "freshness map must preserve all current IDs");
  assert(casualItems.every((item) => freshIds[item.pid] === 2),
    "new Casual items should receive the normal freshness marker");
  assert(streetwearItems.every((item) => freshIds[item.pid] === 2),
    "new Streetwear items should receive the normal freshness marker");
  assert(y2kItems.every((item) => freshIds[item.pid] === 2),
    "new Y2K items should receive the normal freshness marker");
  const streetwearSource = manifest.source.find((source) => source.name === "streetwear.zip");
  assert(streetwearSource && streetwearSource.drive_id === "1r8WQpZsaMghMXoKzNwnJ-tI5du3iQdgZ"
    && streetwearSource.file_count === 244, "Streetwear Drive source provenance is missing");
  const oldMoneyItems = manifest.items.filter((item) => item.styles.includes("oldmoney"));
  assert.strictEqual(oldMoneyItems.length, 157, "Old Money source tag count");
  assert(oldMoneyItems.every((item) => item.styles.join("/") === "oldmoney"
    && item.style_labels.join("/") === "Old Money"
    && item.tags === "om" && item.row[4] === "om"
    && item.source_archives.join("/") === "old money.rar"
    && item.source_files.every((source) => source.archive === "old money.rar" && source.style === "oldmoney")),
  "Old Money items must be tagged only by their own RAR source");
  assert.strictEqual(oldMoneyItems.reduce((sum, item) => sum + item.source_files.length, 0), 159,
    "Old Money exact duplicate files must remain listed in provenance after merge");
  assert(oldMoneyItems.every((item) => freshIds[item.pid] === 2),
    "new Old Money items should receive the normal freshness marker");
  const oldMoneySource = manifest.source.find((source) => source.name === "old money.rar");
  assert(oldMoneySource && oldMoneySource.drive_id === "18nWlIZ3IwVLM3U-866Ulo7w2lx3TWwyn"
    && oldMoneySource.file_count === 159, "Old Money Drive source provenance is missing");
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
  console.log(`catalog/native/web style contract parity: 7 styles and ${EXPECTED_CATALOG_COUNT} rows`);
}

testCatalogContractParity();
testWebBuild("index.html", "root web build");
testWebBuild("site/index.html", "site web build");
testStandaloneEngine();
