"use strict";

const assert = require("assert");
const fs = require("fs");
const path = require("path");
const vm = require("vm");

const ROOT = path.resolve(__dirname, "..");
const STYLES = [
  "casual", "smart", "streetwear", "archive", "vintage", "grunge", "punk", "indie",
  "y2k", "goth", "alt", "preppy", "oldmoney", "classic", "boho", "coquette",
  "balletcore", "cottagecore", "sport", "avantgarde",
];
const ACCESSORY_TYPES = new Set(["G", "Y", "J", "R", "F", "K", "P", "W", "X"]);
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

function testWebBuild(file, label) {
  const html = fs.readFileSync(path.join(ROOT, file), "utf8");
  const catalog = readJsonAssignment(html, "const CATALOG=");
  assert.strictEqual(catalog.length, 437, `${label}: unexpected catalog size`);
  assert(!catalog.some((item) => item[0] === "C"), `${label}: removed category C found`);

  for (const phrase of REMOVED_COPY) assert(!html.includes(phrase), `${label}: stale copy ${phrase}`);
  assert(!/https?:\/\/[^\s"'<>]*lamoda(?:\.ru)?/i.test(html), `${label}: Lamoda search URL remains`);

  const scripts = embeddedScripts(html);
  const engine = scripts.find((script) => script.includes("root.OutfitEngine ="));
  assert(engine, `${label}: embedded OutfitEngine not found`);
  assert(!/\|C\|/.test(engine), `${label}: removed category C remains in a category matcher`);
  const styles = html.match(/<style\b[^>]*>([\s\S]*?)<\/style\s*>/i);
  assert(styles, `${label}: auth stylesheet not found`);
  assert(/#sfAuthActions:not\(\[hidden\]\)\s+\.sf-auth-action\s*\{[^}]*animation:\s*sfAuthActionIn/.test(styles[1]),
    `${label}: top sign-in/sign-up animation rule missing`);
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
          }
        }
        cases++;
      }
    }
  }
  console.log(`${label}: ${cases} build/rebuild cases; accessories 1–3; headwear separate; auth animation present`);
}

function testStandaloneEngine() {
  const catalogSource = fs.readFileSync(path.join(ROOT, "catalog/catalog_js.txt"), "utf8");
  const catalog = readJsonAssignment(catalogSource, "const CATALOG=");
  assert.strictEqual(catalog.length, 437);
  assert(!catalog.some((item) => item[0] === "C"), "utility catalog contains removed category C");

  const root = { CATALOG: catalog };
  const context = { window: root, console, Math, Date };
  vm.createContext(context);
  const source = fs.readFileSync(path.join(ROOT, "catalog/js_engine.js"), "utf8");
  vm.runInContext(source, context, { timeout: 5000 });
  const engine = root.OutfitEngine;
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
          replacements++;
        }
      }
    }
  }
  console.log(`catalog/js_engine.js: ${cases} budget cases (${tooLowCases} explicitly too-low); ${replacements} capped accessory replacements`);
}

testWebBuild("index.html", "root web build");
testWebBuild("site/index.html", "site web build");
testStandaloneEngine();
