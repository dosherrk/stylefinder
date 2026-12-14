"use strict";

const assert = require("assert");
const fs = require("fs");
const path = require("path");
const vm = require("vm");

const ROOT = path.resolve(__dirname, "..");
const contract = JSON.parse(fs.readFileSync(path.join(ROOT, "catalog/style_contract.json"), "utf8"));
const expected = contract.allowed_ids.map((id) => [id, contract.display_names[id]]);

function extractBalanced(source, marker, opening) {
  const markerAt = source.indexOf(marker);
  assert(markerAt >= 0, `missing ${marker}`);
  const start = source.indexOf(opening, markerAt + marker.length);
  assert(start >= 0, `missing ${opening} after ${marker}`);
  const closeFor = { "[": "]", "{": "}" };
  const stack = [];
  let quote = "";
  let escaped = false;
  let lineComment = false;
  let blockComment = false;
  for (let i = start; i < source.length; i++) {
    const char = source[i];
    const next = source[i + 1];
    if (lineComment) {
      if (char === "\n") lineComment = false;
      continue;
    }
    if (blockComment) {
      if (char === "*" && next === "/") { blockComment = false; i++; }
      continue;
    }
    if (quote) {
      if (escaped) escaped = false;
      else if (char === "\\") escaped = true;
      else if (char === quote) quote = "";
      continue;
    }
    if (char === "/" && next === "/") { lineComment = true; i++; continue; }
    if (char === "/" && next === "*") { blockComment = true; i++; continue; }
    if (char === "'" || char === '"' || char === "`") { quote = char; continue; }
    if (char === "[" || char === "{") stack.push(closeFor[char]);
    else if (char === "]" || char === "}") {
      assert.strictEqual(stack.pop(), char, `unbalanced source at ${i}`);
      if (stack.length === 0) return source.slice(start, i + 1);
    }
  }
  throw new Error(`unterminated declaration ${marker}`);
}

function extractFunction(source, name) {
  const marker = `function ${name}(`;
  const start = source.indexOf(marker);
  assert(start >= 0, `missing function ${name}`);
  const open = source.indexOf("{", start + marker.length);
  const body = extractBalanced(source.slice(start), marker, "{");
  return source.slice(start, open) + body;
}

function webHelpers(html, label) {
  const styleArray = extractBalanced(html, "const STYLES =", "[");
  const functions = ["styleKey", "findStyleByName", "normalizeAIResponse"]
    .map((name) => extractFunction(html, name));
  const sandbox = { LANG: "ru" };
  vm.runInNewContext(`const STYLES = ${styleArray};\n${functions.join("\n")}\nglobalThis.__test = { STYLES, findStyleByName, normalizeAIResponse };`, sandbox);
  const helpers = sandbox.__test;
  assert.deepStrictEqual(Array.from(helpers.STYLES, (style) => [style.id, style.name]), expected,
    `${label}: visible style list must match the catalog contract`);
  for (const [id, name] of expected) {
    assert.strictEqual(helpers.findStyleByName(id)?.id, id, `${label}: ID ${id}`);
    assert.strictEqual(helpers.findStyleByName(name)?.id, id, `${label}: name ${name}`);
  }

  const normalized = helpers.normalizeAIResponse({
    style: "Old Money / Quiet Luxury",
    alternatives: [
      { style: "Grunge", match: 0.97 },
      { style: "Old Money", match: 0.8 },
      { style: "Y2K", match: 0.78 },
      { style: "y2k", match: 0.45 },
      { style: "Streetwear", match: 130 },
    ],
  });
  assert.strictEqual(normalized.style, "Old Money", `${label}: supported legacy alias canonicalized`);
  assert.deepStrictEqual(Array.from(normalized.alternatives, (style) => style.style), ["Y2K", "Streetwear"],
    `${label}: retired, duplicate, and primary alternatives are removed`);
  assert.strictEqual(normalized.alternatives[1].match, 1, `${label}: alternative score is clamped`);
  assert.throws(() => helpers.normalizeAIResponse({ style: "Grunge", alternatives: [] }),
    /стиль.*каталоге/i, `${label}: unsupported primary style is rejected`);
}

function serverHelpers(source) {
  const styles = extractBalanced(source, "const STYLES =", "[");
  const styleIds = extractBalanced(source, "const STYLE_IDS =", "{");
  const functions = ["normalizeKey", "normalizeStyle", "clamp01", "stringArray", "normalize"]
    .map((name) => extractFunction(source, name));
  const sandbox = {};
  vm.runInNewContext(`const STYLES = ${styles};\nconst STYLE_IDS = ${styleIds};\n${functions.join("\n")}\nglobalThis.__test = { STYLES, normalizeStyle, normalize };`, sandbox);
  return sandbox.__test;
}

const androidStyles = JSON.parse(fs.readFileSync(
  path.join(ROOT, "app-native/assets/styles.json"), "utf8"));
assert.deepStrictEqual(androidStyles.map((style) => [style.id, style.name]), expected,
  "Android style asset must match the seven-style contract");

for (const [file, label] of [["index.html", "root web"], ["site/index.html", "site copy"]]) {
  webHelpers(fs.readFileSync(path.join(ROOT, file), "utf8"), label);
}

const serverSource = fs.readFileSync(path.join(ROOT, "supabase/functions/analyze/index.ts"), "utf8");
const server = serverHelpers(serverSource);
assert.deepStrictEqual(Array.from(server.STYLES), expected.map((entry) => entry[1]),
  "Supabase analysis function must use only current display names");
assert.strictEqual(server.normalizeStyle("Goth"), null, "Supabase must reject a retired style");
assert.strictEqual(server.normalizeStyle("oldmoney"), "Old Money", "Supabase accepts current IDs");
assert.throws(() => server.normalize({
  style: "Goth",
  alternatives: [{ style: "Archive Fashion", match: 0.86 }],
}), /unsupported_primary_style/, "Supabase rejects an unknown primary instead of silently relabeling it");
const serverResult = server.normalize({
  style: "Indie Sleaze",
  alternatives: [
    { style: "Grunge", match: 0.99 },
    { style: "Archive Fashion", match: 0.86 },
    { style: "archive", match: 0.4 },
    { style: "Indie", match: 0.51 },
    { style: "Y2K", match: 0.73 },
  ],
});
assert.strictEqual(serverResult.style, "Indie Sleaze", "supported server primary is preserved");
assert.deepStrictEqual(Array.from(serverResult.alternatives, (style) => style.style),
  ["Archive Fashion", "Y2K"], "Supabase removes unknown, duplicate, and primary alternatives");
assert(serverSource.includes('style: { type: "STRING", enum: STYLES }'),
  "Gemini schema constrains the primary style");

console.log("Style contract: 7 IDs/names match Android, web, and Supabase; retired style cases rejected/filtered");
