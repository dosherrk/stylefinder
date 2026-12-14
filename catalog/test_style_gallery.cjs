"use strict";

const assert = require("assert");
const fs = require("fs");
const path = require("path");
const vm = require("vm");

const ROOT = path.resolve(__dirname, "..");
const contract = JSON.parse(fs.readFileSync(path.join(ROOT, "catalog/style_contract.json"), "utf8"));
const styleIds = contract.allowed_ids;
const expectedTop = ["archive", "streetwear", "indie"];

for (const [file, assetRoot] of [
  ["index.html", ROOT],
  ["site/index.html", path.join(ROOT, "site")],
]) {
  const source = fs.readFileSync(path.join(ROOT, file), "utf8");
  const topMatch = source.match(/const TOP3 = \[([\s\S]*?)\];/);
  assert(topMatch, `${file}: TOP3 array exists`);
  const topContext = {};
  vm.runInNewContext(`${topMatch[0]}\nglobalThis.result = TOP3;`, topContext);
  assert.deepStrictEqual(Array.from(topContext.result, (item) => item.id), expectedTop,
    `${file}: top three order matches the requested styles`);

  const photosMatch = source.match(/const STYLE_PHOTOS=\{([\s\S]*?)\};/);
  assert(photosMatch, `${file}: STYLE_PHOTOS map exists`);
  const photosContext = {};
  vm.runInNewContext(`${photosMatch[0]}\nglobalThis.result = STYLE_PHOTOS;`, photosContext);
  const photos = photosContext.result;
  assert.deepStrictEqual(Object.keys(photos).sort(), [...styleIds].sort(),
    `${file}: every supported style has exactly one mapped photo`);

  for (const id of styleIds) {
    const url = photos[id];
    assert.strictEqual(url, `/photos/style-cards/${id}.jpg`, `${file}: canonical photo URL for ${id}`);
    const asset = path.join(assetRoot, url.slice(1));
    assert(fs.existsSync(asset), `${file}: photo asset exists for ${id}`);
    assert(fs.statSync(asset).size > 10_000, `${file}: photo asset is not empty for ${id}`);
  }

  assert(source.includes('data-i18n="Топ-3 стиля"'), `${file}: localized Top 3 heading`);
  assert(/\.mini img\{width:128px;height:170px;object-fit:cover/.test(source),
    `${file}: remaining-style cards should show substantially larger photos`);
  assert(/@media\(max-width:700px\)\{\.more-list\{grid-template-columns:1fr\}\.mini img\{width:112px;height:149px\}\}/.test(source),
    `${file}: remaining-style photos should stay large on narrow screens`);
  assert(source.includes('data-i18n="Показать остальные 4 стиля ↓"'), `${file}: four remaining styles are disclosed`);
  assert(source.includes('<b>4</b>'), `${file}: remaining-style count is four`);
  for (const obsolete of ["TOP5", "Топ-5 стилей", "Показать остальные 2 стиля ↓", "/base64,"]) {
    assert(!source.includes(obsolete), `${file}: obsolete marker ${obsolete} removed`);
  }
}

for (const id of styleIds) {
  const rootAsset = fs.readFileSync(path.join(ROOT, "photos/style-cards", `${id}.jpg`));
  const siteAsset = fs.readFileSync(path.join(ROOT, "site/photos/style-cards", `${id}.jpg`));
  assert(rootAsset.equals(siteAsset), `root and site copies match for ${id}`);
}

assert.strictEqual(styleIds.filter((id) => !expectedTop.includes(id)).length, 4,
  "four remaining styles stay in the expandable list");
console.log("Style gallery: requested Top 3, all 7 labeled photos, and both web copies verified");
