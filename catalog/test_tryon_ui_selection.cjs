"use strict";

const assert = require("assert");
const fs = require("fs");
const path = require("path");
const vm = require("vm");

const ROOT = path.resolve(__dirname, "..");
const source = fs.readFileSync(path.join(ROOT, "site/tryon-ui.js"), "utf8");
assert(!/new MutationObserver\s*\(/.test(source), "try-on selection must not depend on a broad page observer");
for (const file of ["index.html", "site/index.html"]) {
  const html = fs.readFileSync(path.join(ROOT, file), "utf8");
  const includes = html.match(/<script\b[^>]*\bsrc=["'][^"']*tryon-ui\.js(?:\?[^"']*)?["']/gi) || [];
  assert.strictEqual(includes.length, 1, `${file}: try-on UI must be loaded exactly once`);
  assert(html.includes("body.sf-tryon-disabled .tryon-scene-controls"), `${file}: try-on controls must be hidden when disabled`);
  assert(html.includes(".tryon-disabled-note"), `${file}: disabled-state notice must be styled`);
  assert.match(html, /id="tryonSceneTime"[\s\S]*?<option value="day" selected data-i18n="День">День<\/option>[\s\S]*?<option value="sunset_twilight" data-i18n="Закат-сумерки">Закат-сумерки<\/option>/,
    `${file}: time-of-day select must expose day and late-sunset/twilight, with day as the default`);
  assert.match(html, /sceneTime:\s*(?:timeEl|time)\s*\?\s*(?:timeEl|time)\.value\s*:\s*['"]day['"]/,
    `${file}: selected scene time must be returned and older markup must default to day`);
}
assert(/enabled:\s*true/.test(fs.readFileSync(path.join(ROOT, "site/tryon-public-config.js"), "utf8")), "public try-on UI gate must be enabled for the tester rollout");
assert.match(source, /sceneTime:\s*scene\.sceneTime/, "the selected time must be forwarded to the try-on client");
assert.match(source, /tester_access_required/, "non-allowlisted accounts receive a tester-only access message");
assert.match(source, /'tryonSceneTime'/, "the time selector must use the accessible custom-select UI");

function makeElement(text = "") {
  return {
    textContent: text,
    disabled: false,
    hidden: true,
    checked: false,
    dataset: {},
    attributes: {},
    listeners: {},
    setAttribute(name, value) { this.attributes[name] = String(value); },
    getAttribute(name) { return this.attributes[name] ?? null; },
    removeAttribute(name) { delete this.attributes[name]; },
    addEventListener(name, listener) {
      (this.listeners[name] ||= []).push(listener);
    },
    closest(selector) {
      return selector === "[data-tryon-select]" ? this : null;
    },
  };
}

const documentListeners = {};
const windowListeners = {};
let items = [{ cat: "T", pid: "0123456789ab", name: "Test top" }];
const selectButtons = items.map((_, index) => {
  const button = makeElement("Добавить в примерку");
  button.setAttribute("data-tryon-select", String(index));
  return button;
});
const elements = {
  tryonGenerateBtn: makeElement("Создать примерку"),
  tryonConsent: makeElement(),
  tryonSelectionSummary: makeElement(),
  tryonStatus: makeElement(),
  tryonResult: makeElement(),
  tryonResultImage: makeElement(),
  tryonResultDownload: makeElement(),
};
const bodyClasses = new Set();
const document = {
  documentElement: { lang: "ru" },
  body: { classList: {
    add(name) { bodyClasses.add(name); },
    remove(name) { bodyClasses.delete(name); },
    contains(name) { return bodyClasses.has(name); },
  } },
  getElementById(id) { return elements[id] || null; },
  querySelectorAll(selector) {
    if (selector === "[data-tryon-select]") return selectButtons;
    return [];
  },
  addEventListener(name, listener) {
    (documentListeners[name] ||= []).push(listener);
  },
};
const window = {
  StyleSenseTryOnConfig: { enabled: false, turnstileSiteKey: "" },
  StyleSenseTryOnPage: { getItems: () => items, hasPerson: () => false },
  t(value) { return value; },
  addEventListener(name, listener) {
    (windowListeners[name] ||= []).push(listener);
  },
  dispatchEvent(event) {
    (windowListeners[event.type] || []).forEach((listener) => listener(event));
  },
};
const context = { window, document, console, Promise, Set, Array, Number, String, Object, Boolean, Error };
vm.createContext(context);
vm.runInContext(source, context, { timeout: 1000 });
assert(bodyClasses.has("sf-tryon-disabled"), "the website must enter the disabled try-on UI state");

const button = selectButtons[0];
assert.strictEqual(button.getAttribute("aria-pressed"), "true");
assert.strictEqual(button.textContent, "Убрать из примерки");
const click = { target: button };
for (const listener of documentListeners.click || []) listener(click);
assert.strictEqual(button.getAttribute("aria-pressed"), "false");
assert.strictEqual(button.textContent, "Добавить в примерку");
for (const listener of documentListeners.click || []) listener(click);
assert.strictEqual(button.getAttribute("aria-pressed"), "true");

items = [
  { cat: "T", pid: "0123456789ab", name: "Test top" },
  { cat: "B", pid: "abcdef012345", name: "Test bottom" },
];
const secondButton = makeElement("Добавить в примерку");
secondButton.setAttribute("data-tryon-select", "1");
selectButtons.push(secondButton);
window.dispatchEvent({ type: "stylesense-tryon-state-change" });
assert.strictEqual(secondButton.getAttribute("aria-pressed"), "true");
assert.strictEqual(secondButton.textContent, "Убрать из примерки");

console.log("Try-on UI: deselect/reselect and outfit-change synchronization passed");
