"use strict";

const assert = require("assert");
const fs = require("fs");
const path = require("path");
const OutfitContract = require("../supabase/functions/_shared/ai_outfit_contract.js");

const catalog = JSON.parse(fs.readFileSync(path.join(__dirname, "../app-native/assets/catalog.json"), "utf8"));
const items = catalog.map((row, index) => ({
  id: String(index), cat: row[0], name: row[1], brand: row[2], price: row[3],
  tags: row[4], gender: row[5], season: row[6], color: row[9],
}));
const webSource = fs.readFileSync(path.join(__dirname, "../index.html"), "utf8");
assert(webSource.includes("var image=await prepareForAPI(sourceImage)"),
  "Web AI selection must prepare the snapshotted source photo");
assert(webSource.includes("analysis:webAnalysisContext(sourceAnalysis)"),
  "Web AI selection must send the snapshotted analysis/profile");
assert(webSource.includes("sourceImage:imageSnapshot,analysis:analysisSnapshot"),
  "Web replacement requests must keep their source photo and analysis snapshot");

assert.strictEqual(catalog.length, 1548, "catalog row count");
for (const [styleId, expected] of [
  ["archive", 268], ["indie", 214], ["casual", 238], ["streetwear", 244], ["vintage", 230], ["oldmoney", 157], ["y2k", 243],
]) {
  const tagged = items.filter((item) => OutfitContract.hasStyleTag(item.tags, OutfitContract.STYLE_TAGS[styleId]));
  assert.strictEqual(tagged.length, expected, `${styleId} exact source tag count`);
  const eligible = OutfitContract.filterEligibleCandidates(items, {
    styleId, gender: "any", season: "all", targetCategory: "", excludeIds: [],
  });
  assert(eligible.length > 0, `${styleId} has candidates`);
  for (const item of eligible) {
    assert(OutfitContract.hasStyleTag(item.tags, OutfitContract.STYLE_TAGS[styleId]),
      `${styleId}: candidate ${item.id} lacks exact source archive tag`);
  }
}

const vintageShoes = items.filter((item) => item.cat === "S"
  && OutfitContract.hasStyleTag(item.tags, "vi"));
assert.strictEqual(vintageShoes.length, 41, "all newly source-backed Vintage shoes are eligible candidates");
assert(vintageShoes.every((item) => item.tags === "vi"), "Vintage shoes must not borrow neighboring style tags");

const archiveIndie = items.filter((item) => OutfitContract.hasStyleTag(item.tags, "ar")
  && OutfitContract.hasStyleTag(item.tags, "in"));
assert.strictEqual(archiveIndie.length, 45, "the exact Archive + Indie duplicate set remains in both styles");
assert.strictEqual(items.filter((item) => OutfitContract.hasStyleTag(item.tags, "st")
  && (OutfitContract.hasStyleTag(item.tags, "ar") || OutfitContract.hasStyleTag(item.tags, "in"))).length, 0,
"Streetwear has no cross-style source overlaps");
assert.strictEqual(items.filter((item) => OutfitContract.hasStyleTag(item.tags, "om")
  && ["ar", "in", "st", "vi"].some((code) => OutfitContract.hasStyleTag(item.tags, code))).length, 0,
"Old Money has no cross-style source overlaps");

assert.strictEqual(OutfitContract.hasStyleTag("arin", "ar"), true);
assert.strictEqual(OutfitContract.hasStyleTag("arin", "in"), true);
assert.strictEqual(OutfitContract.hasStyleTag("xar", "ar"), false, "substring is not an archive tag");

const estimateOnly = {
  id: "estimate-only", cat: "T", name: "Fake Archive candidate", brand: "test",
  price: 1, tags: "in", fit_styles_estimate: "ar", gender: "u", season: "all",
};
const filtered = OutfitContract.filterEligibleCandidates([estimateOnly], {
  styleId: "archive", gender: "any", season: "all",
});
assert.strictEqual(filtered.length, 0, "estimates cannot admit a product into another style");

const summerShorts = {
  id: "summer-shorts", cat: "B", name: "Denim Jorts", brand: "test",
  price: 1000, tags: "ar", gender: "u", season: "summer",
};
assert.strictEqual(OutfitContract.seasonOk("summer", "summer"), true);
assert.strictEqual(OutfitContract.seasonOk("summer", "winter"), false);
assert.strictEqual(OutfitContract.seasonOk("summer", "all"), false,
  "summer-only pieces must not enter round-year outfit candidates");
assert.strictEqual(OutfitContract.seasonOk("winter", "all"), true,
  "existing cold-layer compatibility for round-year outfits is preserved");
for (const season of ["winter", "all"]) {
  assert.strictEqual(OutfitContract.filterEligibleCandidates([summerShorts], {
    styleId: "archive", gender: "any", season,
  }).length, 0, `summer shorts must be filtered from ${season} AI candidates`);
}
assert.strictEqual(OutfitContract.filterEligibleCandidates([summerShorts], {
  styleId: "archive", gender: "any", season: "summer",
}).length, 1, "summer shorts remain eligible for summer outfits");

const candidates = [
  { id: "top", cat: "T", name: "Top", brand: "A", price: 1000, tags: "ar", gender: "u", season: "all" },
  { id: "bottom", cat: "B", name: "Bottom", brand: "B", price: 1000, tags: "ar", gender: "u", season: "all" },
  { id: "shoes", cat: "S", name: "Shoes", brand: "C", price: 1000, tags: "ar", gender: "u", season: "all" },
  { id: "bag", cat: "G", name: "Bag", brand: "D", price: 100, tags: "ar", gender: "u", season: "all" },
  { id: "coat", cat: "O", name: "Coat", brand: "E", price: 1000, tags: "ar", gender: "u", season: "all" },
  { id: "indie-only", cat: "T", name: "Neighbor", brand: "F", price: 100, tags: "in", gender: "u", season: "all" },
];
const allowed = OutfitContract.filterEligibleCandidates(candidates, {
  styleId: "archive", gender: "any", season: "all", targetCategory: "", excludeIds: [],
});
assert.deepStrictEqual(allowed.map((item) => item.id), ["top", "bottom", "shoes", "bag", "coat"]);
assert.strictEqual(OutfitContract.canBuild(allowed, { styleId: "archive", gender: "any", season: "all" }), true);
assert.strictEqual(OutfitContract.validateSelection(
  ["top", "bottom", "shoes", "bag", "coat"], allowed,
  { styleId: "archive", gender: "any", season: "all" }).ok, true, "valid model IDs are accepted");
assert.strictEqual(OutfitContract.validateSelection(
  ["top", "bottom", "shoes", "bag"], allowed,
  { styleId: "archive", gender: "any", season: "all" }).error, "missing_outerwear");
assert.strictEqual(OutfitContract.validateSelection(
  ["top", "bottom", "shoes", "bag", "indie-only"], allowed,
  { styleId: "archive", gender: "any", season: "all" }).error, "unknown_or_duplicate_item");
assert.strictEqual(OutfitContract.filterEligibleCandidates(candidates, {
  styleId: "archive", gender: "any", season: "all", excludeIds: ["coat"],
}).some((item) => item.id === "coat"), false, "excluded IDs never reach the model");

console.log("AI outfit contract: source-only catalog membership, 238 Casual items, 243 Y2K items, 41 Vintage shoes, 45 Archive + Indie duplicates, Old Money isolation, filters, and AI ID validation passed");
