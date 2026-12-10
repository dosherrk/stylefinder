#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Собирает загрузчик (vercel/index.html и preview/index.html) заново:
иконки — SVG инлайном в шапке + PNG по абсолютным ссылкам из Storage.
Файл остаётся маленьким, годится для деплоя на Vercel.
"""
import base64
import os
import re

ROOT = "/home/user"
FAV = os.path.join(ROOT, "favicon")
HOST = "https://sckvvierunssukuhmivv.supabase.co/storage/v1/object/public/site"

svg_inline = open(os.path.join(FAV, "favicon.svg"), encoding="utf-8").read()

TEMPLATE = """<!DOCTYPE html>
<html lang="ru">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>STYLEFINDER — определи свой стиль по фото</title>
<link rel="icon" type="image/png" sizes="32x32" href="__HOST__/favicon-32.png">
<link rel="icon" type="image/png" sizes="16x16" href="__HOST__/favicon-16.png">
<link rel="apple-touch-icon" sizes="180x180" href="__HOST__/apple-touch-icon.png">
<meta name="theme-color" content="#07070a">
<meta name="application-name" content="STYLEFINDER">
<meta name="apple-mobile-web-app-title" content="STYLEFINDER">
<meta name="apple-mobile-web-app-capable" content="yes">
<meta name="apple-mobile-web-app-status-bar-style" content="black-translucent">
<style>
html,body{margin:0;background:#0a0a0a;color:#f5f5f5;font-family:Arial,Helvetica,sans-serif}
main{min-height:100vh;display:flex;align-items:center;justify-content:center;text-align:center;padding:24px}
.box{max-width:520px}
.logo{font-size:22px;letter-spacing:.34em;font-weight:800;opacity:.9}
.msg{margin-top:18px;font-size:14.5px;line-height:1.65;color:#b9b9b9}
.actions{margin-top:22px;display:flex;gap:10px;justify-content:center;flex-wrap:wrap}
button{cursor:pointer;border-radius:10px;padding:11px 18px;font-size:14px;font-family:inherit}
.primary{background:#f5f5f5;color:#0a0a0a;border:0;font-weight:700}
.ghost{background:transparent;color:#ddd;border:1px solid #3a3a3a}
a.link{color:#9c9c9c;font-size:12.5px;text-decoration:none;border-bottom:1px solid #333;padding-bottom:1px}
.hidden{display:none}
.mark{width:64px;height:64px;display:block;margin:0 auto 18px;border-radius:16px;box-shadow:0 14px 34px rgba(0,0,0,.55)}
</style>
</head>
<body>
<main>
  <div class="box">
    __MARK__
    <div class="logo">STYLEFINDER</div>

    <div id="loading" class="msg">Загружаем сайт…</div>

    <div id="error" class="msg hidden">
      <div id="errorText">Не удалось загрузить сайт. Проверьте соединение и обновите страницу.</div>
      <div class="actions">
        <button class="primary" id="retry" type="button">Повторить</button>
        <button class="ghost" id="direct" type="button">Открыть прямую ссылку</button>
      </div>
      <p style="margin-top:16px"><a class="link" id="alt" href="#">Резервный адрес</a></p>
    </div>
  </div>
</main>
<script>
(function () {
  var SRCS = [
    "__SRC0__",
    "https://sckvvierunssukuhmivv.supabase.co/functions/v1/site"
  ];
  var loading = document.getElementById("loading");
  var error = document.getElementById("error");
  var errorText = document.getElementById("errorText");
  var alt = document.getElementById("alt");

  alt.href = SRCS[0];

  function showError(message) {
    loading.className = "msg hidden";
    error.className = "msg";
    if (message) errorText.textContent = message;
  }

  function mount(html) {
    document.open();
    document.write(html);
    document.close();
  }

  function trySource(index) {
    if (index >= SRCS.length) {
      showError("Не удалось загрузить сайт. Проверьте соединение и обновите страницу.");
      return;
    }
    // шлюз не терпит лишних query-параметров; Storage — терпит, поэтому кэш сбиваем только для Storage
    var url = SRCS[index] + (index === 0 ? (SRCS[index].indexOf("?") === -1 ? "?v=" : "&v=") + Date.now() : "");
    var done = false;
    var timer = setTimeout(function () {
      if (!done) { done = true; trySource(index + 1); }
    }, 12000);

    fetch(url, { cache: "no-store", mode: "cors" })
      .then(function (r) {
        if (!r.ok) throw new Error("HTTP " + r.status);
        return r.text();
      })
      .then(function (html) {
        if (done) return;
        done = true;
        clearTimeout(timer);
        if (!html || html.indexOf("<html") === -1 || html.length < 5000) throw new Error("bad payload");
        mount(html);
      })
      .catch(function () {
        if (done) return;
        done = true;
        clearTimeout(timer);
        trySource(index + 1);
      });
  }

  document.getElementById("retry").addEventListener("click", function () {
    location.reload();
  });
  document.getElementById("direct").addEventListener("click", function () {
    window.open(SRCS[0], "_blank");
  });

  trySource(0);
})();
</script>
</body>
</html>
"""


def build(label):
    mark = svg_inline.replace(
        "<svg ", f'<svg class="mark" width="64" height="64" data-brand="{label}" ', 1
    ).replace('id="g"', f'id="g-{label}"').replace('url(#g)', f'url(#g-{label})')

    svg_uri = "data:image/svg+xml;base64," + base64.b64encode(
        open(os.path.join(FAV, "favicon.svg"), "rb").read()
    ).decode()

    # актуальный живой файл — берём из существующего загрузчика
    cur = open(os.path.join(ROOT, "vercel/index.html"), encoding="utf-8").read()
    m = re.search(r"live-[a-f0-9]{8}\.html", cur)
    live = m.group(0)
    src0 = f"{HOST}/{live}"

    out = (TEMPLATE
           .replace("__HOST__", HOST)
           
           .replace("__MARK__", mark.strip())
           .replace("__SRC0__", src0))
    return out, live


if __name__ == "__main__":
    html, live = build("vercel")
    open(os.path.join(ROOT, "vercel/index.html"), "w", encoding="utf-8").write(html)
    print("vercel/index.html:", len(html), "байт ·", live)

    html2, _ = build("preview")
    open(os.path.join(ROOT, "preview/index.html"), "w", encoding="utf-8").write(html2)
    print("preview/index.html:", len(html2), "байт")
