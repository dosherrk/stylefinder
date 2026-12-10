/* STYLEFINDER — движок образов (клиентский, зеркало outfit_engine.py) */
(function (root) {
  "use strict";

  var CAT_NAME = {
    T: "Верх", B: "Низ", D: "Платье", S: "Обувь", O: "Верхняя одежда",
    G: "Сумка", H: "Головной убор", Y: "Очки", J: "Украшения", R: "Ремень",
    F: "Шарф", K: "Галстук", C: "Носки", P: "Перчатки", X: "Аксессуар",
    Q: "Купальник"
  };

  var STYLE_TAGS = {
    casual: "ca", smart: "sm", streetwear: "st", archive: "ar", vintage: "vi",
    grunge: "gr", punk: "pu", indie: "in", y2k: "y2", goth: "go", alt: "al",
    preppy: "pr", oldmoney: "om", classic: "cl", boho: "bo", coquette: "co",
    balletcore: "ba", cottagecore: "cc", sport: "sp", avantgarde: "av"
  };

  var NEIGHBOURS = {
    ba: "coccsm", co: "bay2cc", cc: "bovico", bo: "ccviin", go: "alpuav",
    pu: "gogoal", gr: "puvica", al: "gopugr", ar: "avin", av: "argosm",
    y2: "stcov", in: "smvico", pr: "clomsp", om: "omclpr", cl: "promsm",
    sm: "clcasm", ca: "smstsp", st: "caca2", sp: "spcasca", vi: "cagrbo"
  };

  var STORES = {
    lamoda: ["Lamoda", "https://www.lamoda.ru/catalogsearch/result/?q="],
    wb: ["Wildberries", "https://www.wildberries.ru/catalog/0/search.aspx?search="],
    ozon: ["Ozon", "https://www.ozon.ru/search/?text="],
    poizon: ["Poizon", "https://poizon.ru/search?keyword="],
    asos: ["ASOS", "https://www.asos.com/search/?q="],
    farfetch: ["Farfetch", "https://www.farfetch.com/ru/shopping/search/items.aspx?q="],
    ssense: ["SSENSE", "https://www.ssense.com/en-us/search?q="],
    zalando: ["Zalando", "https://www.zalando.ru/catalog/?q="]
  };

  var GARMENT = { T: 1, B: 1, D: 1, S: 1, O: 1 };

  function seasonOk(s, want) {
    if (s === "all" || want === "all") return true;
    if (s === want) return true;
    if (s === "demi") return want === "winter";
    if (want === "demi") return s === "summer" || s === "winter";
    return false;
  }

  function genderOk(g, want) {
    return g === "u" || want === "any" || g === want;
  }

  function score(it, tags, gender, season) {
    var own = it[4], inter = 0;
    for (var i = 0; i < tags.length; i++) {
      if (own.indexOf(tags[i]) !== -1) inter++;
    }
    if (inter === 0) return 0;
    var s = inter * 12;
    if (it[5] === gender) s += 5;
    else if (it[5] === "u") s += 2;
    if (it[6] === season) s += 4;
    else if (it[6] === "all") s += 1;
    return s;
  }

  function storesFor(price) {
    var out = ["lamoda", "wb", "ozon"];
    if (price >= 30000) out = out.concat(["poizon", "farfetch", "ssense"]);
    else if (price >= 10000) out = out.concat(["asos", "zalando"]);
    return out;
  }

  function itemJson(it) {
    return {
      cat: it[0], catName: CAT_NAME[it[0]] || "Вещь", name: it[1], brand: it[2],
      price: it[3], gender: it[5], season: it[6],
      links: storesFor(it[3]).map(function (k) {
        return { store: STORES[k][0], url: STORES[k][1] + encodeURIComponent(it[7]) };
      })
    };
  }

  function build(styleId, gender, season, budget, catalog) {
    catalog = catalog || root.CATALOG || [];
    var tag = STYLE_TAGS[styleId] || "ca";
    var tags = [tag];
    var soft = NEIGHBOURS[tag] ? NEIGHBOURS[tag].match(/.{2}/g) : [];
    soft = soft.filter(function (t) { return t !== tag; });

    var usedNames = {}, usedBrands = {}, chosen = {};

    function cands(catCodes, strict, cap, softMode) {
      var useTags = softMode ? tags.concat(soft) : tags;
      var out = [];
      for (var i = 0; i < catalog.length; i++) {
        var it = catalog[i];
        if (catCodes.indexOf(it[0]) === -1) continue;
        if (usedNames[it[1]]) continue;
        if (!genderOk(it[5], gender)) continue;
        if (!seasonOk(it[6], season)) continue;
        if (cap != null && it[3] > cap) continue;
        var sc = score(it, useTags, gender, season);
        if (sc <= 0) continue;
        if (strict && GARMENT[it[0]] && it[4].indexOf(tag) === -1 &&
            !(softMode && soft.some(function (t) { return it[4].indexOf(t) !== -1; }))) continue;
        if (season === "all" && it[6] === "all") sc += 3;
        if (usedBrands[it[2]]) sc -= 8;
        out.push([sc, it]);
      }
      out.sort(function (a, b) { return b[0] - a[0] || a[1][3] - b[1][3]; });
      return out;
    }

    function take(catCodes, strict, cap, softMode) {
      var cs = cands(catCodes, strict, cap, softMode);
      if (!cs.length) return null;
      var it = cs[0][1];
      chosen[catCodes[0]] = it;
      usedNames[it[1]] = 1;
      usedBrands[it[2]] = 1;
      return it;
    }

    // платье или верх+низ
    var useDress = false;
    if (gender === "f" || gender === "any") {
      var d = cands(["D"], true), t = cands(["T"], true), b = cands(["B"], true);
      if (d.length && !(t.length && b.length)) useDress = true;
      else if (d.length && t.length && b.length) {
        useDress = d[0][0] >= Math.min(t[0][0], b[0][0]) + 6;
      }
    }

    var plan = (season === "winter" || season === "demi") ? ["O"] : [];
    plan = plan.concat(useDress ? ["D", "S"] : ["T", "B", "S"]);

    // минимальная стоимость комплекта
    function cheap(code, seen) {
      var best = null;
      for (var i = 0; i < catalog.length; i++) {
        var it = catalog[i];
        if (it[0] !== code || seen[it[1]] || !genderOk(it[5], gender) || !seasonOk(it[6], season)) continue;
        if (it[4].indexOf(tag) === -1) continue;
        if (!best || it[3] < best[3]) best = it;
      }
      return best;
    }
    var seenMin = {}, minItems = [];
    for (var p = 0; p < plan.length; p++) {
      var c = cheap(plan[p], seenMin);
      if (c) { minItems.push(c); seenMin[c[1]] = 1; }
    }
    var minCost = minItems.length ? minItems.reduce(function (s, i) { return s + i[3]; }, 0) : null;

    var softUsed = false;
    if (minItems.length < plan.length && soft.length) {
      softUsed = true;
      seenMin = {}; minItems = [];
      var allTags = tags.concat(soft);
      for (var q = 0; q < plan.length; q++) {
        var best2 = null;
        for (var j = 0; j < catalog.length; j++) {
          var it2 = catalog[j];
          if (it2[0] !== plan[q] || seenMin[it2[1]] || !genderOk(it2[5], gender) || !seasonOk(it2[6], season)) continue;
          if (!allTags.some(function (t2) { return it2[4].indexOf(t2) !== -1; })) continue;
          if (!best2 || it2[3] < best2[3]) best2 = it2;
        }
        if (best2) { minItems.push(best2); seenMin[best2[1]] = 1; }
      }
      minCost = minItems.length ? minItems.reduce(function (s, i) { return s + i[3]; }, 0) : null;
    }

    var tooLow = !!(budget && minCost && minCost > budget);
    var weights = { O: 30, T: 20, D: 25, B: 15, S: 25, G: 12, J: 8, H: 4, Y: 8, R: 4, F: 6, P: 4, K: 4, C: 2 };

    var acc = ["G", "J", "Y", "H", "R"];
    if (season === "winter") acc = acc.concat(["F", "P"]);
    if (season === "demi") acc = acc.concat(["F"]);
    if (styleId === "preppy" || styleId === "classic") acc = acc.concat(["K"]);
    if (styleId === "balletcore" || styleId === "coquette") acc = acc.concat(["C"]);

    if (budget && !tooLow) {
      for (var a = 0; a < plan.length; a++) {
        take([plan[a]], true, Math.round(budget * weights[plan[a]] / 100 * 1.35), softUsed);
      }
      var accBudget = Math.round(budget * 0.25), accSpent = 0;
      for (var b2 = 0; b2 < acc.length; b2++) {
        var left = accBudget - accSpent;
        if (left <= 800) break;
        var got = take([acc[b2]], false, Math.min(left, Math.round(budget * 0.15)), softUsed);
        if (got) accSpent += got[3];
      }
    } else if (tooLow) {
      // бюджета заведомо не хватает: собираем самый доступный комплект в стиле
      for (var a4 = 0; a4 < minItems.length; a4++) {
        var mi = minItems[a4];
        chosen[mi[0]] = mi;
        usedNames[mi[1]] = 1;
        usedBrands[mi[2]] = 1;
      }
    } else {
      for (var a2 = 0; a2 < plan.length; a2++) take([plan[a2]], true, null, softUsed);
      for (var b3 = 0; b3 < acc.length; b3++) take([acc[b3]], false, null, softUsed);
    }

    // страховка обязательных категорий
    for (var a3 = 0; a3 < plan.length; a3++) {
      var code = plan[a3];
      if (chosen[code]) continue;
      if (code === "T" && chosen.D) continue;
      var relaxes = [1.35, 1.8, 1.0, 0.0];
      for (var r = 0; r < relaxes.length; r++) {
        var cap = !budget ? null : Math.max(Math.round(budget * weights[code] / 100 * relaxes[r]), 500);
        if (take([code], true, cap, softUsed)) break;
      }
    }

    function total() {
      var s = 0;
      for (var k in chosen) if (chosen.hasOwnProperty(k)) s += chosen[k][3];
      return s;
    }

    if (budget && !tooLow) {
      var optional = ["G", "J", "Y", "H", "R", "F", "P", "K", "C"];
      var guard = 0;
      while (total() > budget && guard++ < 12) {
        var worst = null;
        for (var o = 0; o < optional.length; o++) {
          var cc = optional[o];
          if (chosen[cc] && (!worst || chosen[cc][3] > chosen[worst][3])) worst = cc;
        }
        if (!worst) break;
        delete chosen[worst];
      }
      var order2 = ["O", "S", "D", "T", "B"];
      for (var o2 = 0; o2 < order2.length; o2++) {
        var cat = order2[o2];
        if (total() <= budget || !chosen[cat]) continue;
        var cur = chosen[cat];
        var rest = total() - cur[3];
        var bestAlt = null;
        for (var z = 0; z < catalog.length; z++) {
          var it3 = catalog[z];
          if (it3[0] !== cat || it3[1] === cur[1] || !genderOk(it3[5], gender) || !seasonOk(it3[6], season)) continue;
          if (it3[3] > budget - rest) continue;
          if (it3[4].indexOf(tag) === -1) continue;
          if (!bestAlt || it3[3] < bestAlt[3]) bestAlt = it3;
        }
        if (bestAlt) chosen[cat] = bestAlt;
      }
      // качественный добор
      for (var pass = 0; pass < 3; pass++) {
        var changed = false;
        for (var key in chosen) {
          if (!chosen.hasOwnProperty(key)) continue;
          if (total() > budget * 0.92) break;
          var cur2 = chosen[key];
          var rest2 = total() - cur2[3];
          var baseSc = score(cur2, tags, gender, season);
          var up = null;
          for (var w = 0; w < catalog.length; w++) {
            var it4 = catalog[w];
            if (it4[0] !== key || usedNames[it4[1]] || !genderOk(it4[5], gender) || !seasonOk(it4[6], season)) continue;
            if (it4[3] <= cur2[3] || rest2 + it4[3] > budget * 0.95) continue;
            if (score(it4, tags, gender, season) < baseSc - 3) continue;
            if (!up || it4[3] > up[3]) up = it4;
          }
          if (up) { chosen[key] = up; changed = true; }
        }
        if (!changed) break;
      }
    }

    var ORDER = ["O", "T", "D", "B", "S", "G", "H", "Y", "J", "R", "F", "P", "K", "C"];
    var items = [];
    for (var m = 0; m < ORDER.length; m++) {
      if (chosen[ORDER[m]]) items.push(itemJson(chosen[ORDER[m]]));
    }
    var sum = items.reduce(function (s, i) { return s + i.price; }, 0);

    return {
      style: styleId, gender: gender, season: season, budget: budget || null,
      items: items, total: sum,
      withinBudget: !budget || sum <= budget,
      minCost: minCost, tooLow: tooLow, adapted: softUsed
    };
  }

  function replaceItem(styleId, gender, season, budget, current, catCode) {
    var tag = STYLE_TAGS[styleId] || "ca";
    var tags = [tag];
    var used = {}, brands = {};
    var others = 0;
    for (var i = 0; i < current.length; i++) {
      used[current[i].name] = 1;
      brands[current[i].brand] = 1;
      if (current[i].cat !== catCode) others += current[i].price;
    }
    var cap = !budget ? null : Math.max(budget - others, 500);
    var curName = null;
    for (var j = 0; j < current.length; j++) if (current[j].cat === catCode) curName = current[j].name;

    function find(limit) {
      var best = null;
      for (var k = 0; k < (root.CATALOG || []).length; k++) {
        var it = root.CATALOG[k];
        if (it[0] !== catCode || used[it[1]]) continue;
        if (!genderOk(it[5], gender) || !seasonOk(it[6], season)) continue;
        if (limit != null && it[3] > limit) continue;
        if (it[4].indexOf(tag) === -1) continue;
        var sc = score(it, tags, gender, season) - (brands[it[2]] ? 8 : 0);
        if (!best || sc > best[0]) best = [sc, it];
      }
      return best ? best[1] : null;
    }
    var pick = find(cap) || find(null);
    return pick ? itemJson(pick) : null;
  }

  root.OutfitEngine = { build: build, replace: replaceItem, CAT_NAME: CAT_NAME, STORES: STORES };
})(typeof window !== "undefined" ? window : this);
