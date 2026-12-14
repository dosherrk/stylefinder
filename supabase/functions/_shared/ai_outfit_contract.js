/* Shared browser/Edge Function contract for AI outfit selection.
 * Source archive tags are exact two-character tokens. Descriptive fit estimates
 * are intentionally not consulted here.
 */
(function (root, factory) {
  "use strict";
  var api = factory();
  root.StyleSenseAIOutfitContract = api;
  if (typeof module === "object" && module && module.exports) module.exports = api;
})(typeof globalThis !== "undefined" ? globalThis : this, function () {
  "use strict";

  var STYLE_TAGS = Object.freeze({
    archive: "ar", indie: "in", casual: "ca", oldmoney: "om",
    vintage: "vi", y2k: "y2", streetwear: "st"
  });
  var ACCESSORY_CODES = Object.freeze(["G", "Y", "J", "R", "F", "K", "P", "W", "X"]);
  var ACCESSORY_SET = Object.create(null);
  ACCESSORY_CODES.forEach(function (code) { ACCESSORY_SET[code] = true; });
  var CORE_CODES = Object.freeze(["T", "B", "D", "S"]);
  var TARGET_CODES = Object.freeze(["T", "B", "D", "S", "O", "H", "X"]);
  var CATEGORY_SET = Object.create(null);
  CORE_CODES.forEach(function (code) { CATEGORY_SET[code] = true; });
  ACCESSORY_CODES.forEach(function (code) { CATEGORY_SET[code] = true; });
  CATEGORY_SET.O = true;
  CATEGORY_SET.H = true;

  function hasStyleTag(tags, expected) {
    if (typeof tags !== "string" || typeof expected !== "string" || expected.length !== 2) return false;
    for (var i = 0; i + 1 < tags.length; i += 2) {
      if (tags.slice(i, i + 2) === expected) return true;
    }
    return false;
  }

  function genderOk(itemGender, requestedGender) {
    return itemGender === "u" || requestedGender === "any" || itemGender === requestedGender;
  }

  function seasonOk(itemSeason, requestedSeason) {
    // Round-year outfits may use cold layers, but must not include summer-only pieces.
    if (requestedSeason === "all" && itemSeason === "summer") return false;
    if (itemSeason === "all" || requestedSeason === "all") return true;
    if (itemSeason === requestedSeason) return true;
    if (itemSeason === "demi") return requestedSeason === "winter";
    if (requestedSeason === "demi") return itemSeason === "summer" || itemSeason === "winter";
    return false;
  }

  function isAccessory(code) { return !!ACCESSORY_SET[code]; }

  function categoryGroup(code) { return isAccessory(code) ? "X" : code; }

  function isAllowedCategory(code, season, styleId) {
    if (!CATEGORY_SET[code]) return false;
    if (code === "H" && season !== "all" && season !== "winter" && season !== "demi") return false;
    if (code === "O" && season !== "all" && season !== "winter" && season !== "demi"
        && ["archive", "indie", "streetwear"].indexOf(styleId) < 0) return false;
    return true;
  }

  function requiresOuterwear(styleId, season) {
    return season === "winter" || season === "demi"
      || ["archive", "indie", "streetwear"].indexOf(styleId) >= 0;
  }

  function normalizedTarget(value) {
    if (typeof value !== "string" || !value) return "";
    if (ACCESSORY_SET[value]) return "X";
    return TARGET_CODES.indexOf(value) >= 0 ? value : "";
  }

  function filterEligibleCandidates(candidates, options) {
    options = options || {};
    var styleTag = STYLE_TAGS[options.styleId];
    var gender = options.gender || "any";
    var season = options.season || "all";
    var target = normalizedTarget(options.targetCategory);
    if (!styleTag || !Array.isArray(candidates)) return [];
    if (["any", "f", "m"].indexOf(gender) < 0) return [];
    if (["all", "summer", "winter", "demi"].indexOf(season) < 0) return [];
    if (options.targetCategory && !target) return [];

    var excluded = Object.create(null);
    (Array.isArray(options.excludeIds) ? options.excludeIds : []).forEach(function (id) {
      if (typeof id === "string" || typeof id === "number") excluded[String(id)] = true;
    });

    var seen = Object.create(null);
    var result = [];
    for (var i = 0; i < candidates.length; i++) {
      var item = candidates[i];
      if (!item || typeof item !== "object") continue;
      var id = typeof item.id === "string" ? item.id : "";
      var code = typeof item.cat === "string" ? item.cat : "";
      if (!id || id.length > 80 || seen[id] || excluded[id]) continue;
      if (typeof item.name !== "string" || !item.name.trim() || item.name.length > 240) continue;
      if (!isAllowedCategory(code, season, options.styleId)) continue;
      if (target && categoryGroup(code) !== target) continue;
      if (!hasStyleTag(item.tags, styleTag)) continue;
      if (!genderOk(item.gender, gender) || !seasonOk(item.season, season)) continue;
      if (!Number.isFinite(Number(item.price)) || Number(item.price) < 0) continue;
      seen[id] = true;
      result.push(item);
    }
    return result;
  }

  function hasBuildableBase(candidates, gender) {
    var hasTop = false, hasBottom = false, hasDress = false;
    for (var i = 0; i < candidates.length; i++) {
      var code = candidates[i].cat;
      if (code === "T") hasTop = true;
      else if (code === "B") hasBottom = true;
      else if (code === "D") hasDress = true;
    }
    return (hasTop && hasBottom) || ((gender === "any" || gender === "f") && hasDress);
  }

  function canBuild(candidates, options) {
    options = options || {};
    var eligible = filterEligibleCandidates(candidates, options);
    if (normalizedTarget(options.targetCategory)) return eligible.length > 0;
    var shoe = false, accessory = false;
    for (var i = 0; i < eligible.length; i++) {
      if (eligible[i].cat === "S") shoe = true;
      if (isAccessory(eligible[i].cat)) accessory = true;
    }
    return hasBuildableBase(eligible, options.gender || "any") && shoe && accessory;
  }

  function validateSelection(ids, candidates, options) {
    options = options || {};
    if (!Array.isArray(ids) || ids.length < 1 || ids.length > 10) {
      return { ok: false, error: "invalid_item_count" };
    }
    var eligible = filterEligibleCandidates(candidates, options);
    var byId = Object.create(null);
    for (var i = 0; i < eligible.length; i++) byId[eligible[i].id] = eligible[i];
    var picked = [], seenIds = Object.create(null);
    for (var j = 0; j < ids.length; j++) {
      var id = typeof ids[j] === "string" ? ids[j] : "";
      if (!id || seenIds[id] || !byId[id]) return { ok: false, error: "unknown_or_duplicate_item" };
      seenIds[id] = true;
      picked.push(byId[id]);
    }

    var target = normalizedTarget(options.targetCategory);
    if (options.targetCategory) {
      if (!target || picked.length !== 1 || categoryGroup(picked[0].cat) !== target) {
        return { ok: false, error: "invalid_replacement" };
      }
      return { ok: true, items: picked };
    }

    var counts = Object.create(null), accessoryTypes = Object.create(null);
    var accessoryCount = 0;
    for (var k = 0; k < picked.length; k++) {
      var code = picked[k].cat;
      counts[code] = (counts[code] || 0) + 1;
      if (isAccessory(code)) {
        accessoryCount++;
        if (accessoryTypes[code]) return { ok: false, error: "duplicate_accessory_type" };
        accessoryTypes[code] = true;
      }
    }

    var dress = counts.D || 0;
    var top = counts.T || 0;
    var bottom = counts.B || 0;
    var shoes = counts.S || 0;
    var gender = options.gender || "any";
    var dressLayout = dress === 1 && top === 0 && bottom === 0 && gender !== "m";
    var separatesLayout = dress === 0 && top === 1 && bottom === 1;
    if ((!dressLayout && !separatesLayout) || shoes !== 1) {
      return { ok: false, error: "invalid_outfit_layout" };
    }
    if (accessoryCount < 1 || accessoryCount > 3) {
      return { ok: false, error: "invalid_accessory_count" };
    }
    if ((counts.O || 0) > 1 || (counts.H || 0) > 1) {
      return { ok: false, error: "duplicate_layer" };
    }
    var hasOuterwearCandidate = eligible.some(function (item) { return item.cat === "O"; });
    if (requiresOuterwear(options.styleId, options.season || "all")
        && hasOuterwearCandidate && (counts.O || 0) !== 1) {
      return { ok: false, error: "missing_outerwear" };
    }
    return { ok: true, items: picked };
  }

  return Object.freeze({
    STYLE_TAGS: STYLE_TAGS,
    ACCESSORY_CODES: ACCESSORY_CODES,
    TARGET_CODES: TARGET_CODES,
    hasStyleTag: hasStyleTag,
    genderOk: genderOk,
    seasonOk: seasonOk,
    isAccessory: isAccessory,
    categoryGroup: categoryGroup,
    isAllowedCategory: isAllowedCategory,
    requiresOuterwear: requiresOuterwear,
    filterEligibleCandidates: filterEligibleCandidates,
    hasBuildableBase: hasBuildableBase,
    canBuild: canBuild,
    validateSelection: validateSelection
  });
});
