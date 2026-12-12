/* Authenticated, opt-in browser UI for GenAPI try-on. No provider key is used here. */
(function () {
  'use strict';

  const SUPABASE_FUNCTION = 'tryon-gpt-image';
  const ROLE_BY_CATEGORY = {
    T: 'top', B: 'bottom', D: 'one_piece', Q: 'one_piece', O: 'outerwear',
    S: 'shoes', G: 'bag', H: 'accessory', Y: 'accessory', J: 'accessory',
    R: 'accessory', F: 'accessory', K: 'accessory', C: 'accessory',
    P: 'accessory', X: 'accessory',
  };
  const selected = new Set();
  let currentSignature = '';
  let busy = false;
  let turnstileToken = '';
  let turnstileWidget = null;
  let turnstileLoadPromise = null;
  let tryonClientPromise = null;

  const $ = (id) => document.getElementById(id);
  const config = window.StyleSenseTryOnConfig || { enabled: false, turnstileSiteKey: '' };

  function tr(ru, en) {
    if (typeof window.t === 'function') {
      const translated = window.t(ru);
      if (translated !== ru) return translated;
    }
    return document.documentElement.lang === 'en' ? en : ru;
  }

  function setStatus(message, kind = 'info') {
    const status = $('tryonStatus');
    if (!status) return;
    if (status.textContent !== message) status.textContent = message;
    if (status.dataset.kind !== kind) status.dataset.kind = kind;
  }

  function setText(element, value) {
    const text = String(value);
    if (element && element.textContent !== text) element.textContent = text;
  }

  function supportedItems() {
    const page = window.StyleSenseTryOnPage;
    if (!page || typeof page.getItems !== 'function') return [];
    return page.getItems().map((item, index) => ({
      item,
      index,
      role: ROLE_BY_CATEGORY[item && item.cat],
      photoId: item && typeof item.pid === 'string' ? item.pid.toLowerCase() : '',
    })).filter((entry) => entry.role && /^[a-f0-9]{12}$/.test(entry.photoId));
  }

  function signatureOf(entries) {
    return entries.map(({ item, photoId, role }) => `${photoId}:${role}:${item.name || ''}`).join('|');
  }

  function initialSelection(entries) {
    const available = entries.slice();
    const chosen = [];
    const add = (entry) => {
      if (entry && chosen.length < 2 && !chosen.some((existing) => existing.photoId === entry.photoId)) chosen.push(entry);
    };
    const find = (role) => available.find((entry) => entry.role === role);
    const dress = available.find((entry) => entry.item.cat === 'D' || entry.item.cat === 'Q');
    if (dress) {
      add(dress);
      add(find('outerwear'));
    } else {
      add(find('top'));
      add(find('bottom'));
      if (!chosen.length) add(find('outerwear'));
    }
    for (const entry of available) add(entry);
    return new Set(chosen.map((entry) => entry.index));
  }

  function ensureSelectionMatchesOutfit() {
    const entries = supportedItems();
    const nextSignature = signatureOf(entries);
    if (nextSignature !== currentSignature) {
      currentSignature = nextSignature;
      selected.clear();
      for (const index of initialSelection(entries)) selected.add(index);
      const output = $('tryonResult');
      if (output) output.hidden = true;
      const image = $('tryonResultImage');
      if (image) image.removeAttribute('src');
      const link = $('tryonResultDownload');
      if (link) link.removeAttribute('href');
    }
    return entries;
  }

  function authReady() {
    return Boolean(window.StyleSenseAuth && window.StyleSenseAuth.isAuthenticated && window.StyleSenseAuth.isAuthenticated());
  }

  function hasPersonPhoto() {
    return Boolean(window.StyleSenseTryOnPage && window.StyleSenseTryOnPage.hasPerson && window.StyleSenseTryOnPage.hasPerson());
  }

  function updateSelectionUi(entries) {
    const buttons = document.querySelectorAll('[data-tryon-select]');
    buttons.forEach((button) => {
      const index = Number(button.getAttribute('data-tryon-select'));
      const entry = entries.find((candidate) => candidate.index === index);
      const isSelected = selected.has(index);
      button.setAttribute('aria-pressed', String(isSelected));
      setText(button, tr(isSelected ? 'Убрать из примерки' : 'Добавить в примерку', isSelected ? 'Remove from try-on' : 'Add to try-on'));
      button.disabled = !entry || (!isSelected && selected.size >= 2);
    });

    const summary = $('tryonSelectionSummary');
    if (summary) {
      const count = selected.size;
      setText(summary, count
        ? `${tr('Выбрано', 'Selected')}: ${count} ${tr('из 2 вещей', 'of 2 items')}. ${tr('Нажмите «Добавить в примерку» на карточке, чтобы заменить выбор.', 'Use “Add to try-on” on a card to change the selection.')}`
        : tr('Выберите хотя бы одну вещь с доступным фото.', 'Select at least one item with an available photo.'));
    }
  }

  function setReadyState(entries) {
    const button = $('tryonGenerateBtn');
    const note = $('tryonSecurityNote');
    if (note) {
      setText(note, !config.enabled || !config.turnstileSiteKey
        ? tr(
          'Примерка закрыта до настройки Cloudflare Turnstile и серверной защиты.',
          'Try-on stays closed until Cloudflare Turnstile and server-side protections are configured.',
        )
        : tr('Пройдите проверку ниже; токен используется только для одного запуска.', 'Complete the check below; its token is used for one start request.'));
    }
    if (!config.enabled || !config.turnstileSiteKey) {
      setStatus(tr('Примерка пока не активирована. Фото не отправляется.', 'Try-on is not enabled yet. No photo is being sent.'), 'info');
    }
    if (button) {
      const consent = Boolean($('tryonConsent') && $('tryonConsent').checked);
      const hasSelection = [...selected].some((index) => entries.some((entry) => entry.index === index));
      button.disabled = busy || !config.enabled || !config.turnstileSiteKey || !authReady() || !hasPersonPhoto() || !consent || !hasSelection || !turnstileToken;
      button.setAttribute('aria-disabled', String(button.disabled));
    }
  }

  function syncUi() {
    const button = $('tryonGenerateBtn');
    if (!button) return;
    const entries = ensureSelectionMatchesOutfit();
    updateSelectionUi(entries);
    setReadyState(entries);
    bindLiveControls();
    if (config.enabled && config.turnstileSiteKey) initializeTurnstile();
  }

  function bindLiveControls() {
    const consent = $('tryonConsent');
    if (consent && consent.dataset.tryonBound !== '1') {
      consent.dataset.tryonBound = '1';
      consent.addEventListener('change', syncUi);
    }
    const generate = $('tryonGenerateBtn');
    if (generate && generate.dataset.tryonBound !== '1') {
      generate.dataset.tryonBound = '1';
      generate.addEventListener('click', startTryOn);
    }
    ['tryonSceneSeason', 'tryonSceneBackground'].forEach((id) => {
      const control = $(id);
      if (control && control.dataset.tryonBound !== '1') {
        control.dataset.tryonBound = '1';
        control.addEventListener('change', syncUi);
      }
    });
  }

  function addTurnstileScript() {
    if (window.turnstile) return Promise.resolve(window.turnstile);
    if (turnstileLoadPromise) return turnstileLoadPromise;
    turnstileLoadPromise = new Promise((resolve, reject) => {
      const existing = document.querySelector('script[data-sf-turnstile="1"]');
      const script = existing || document.createElement('script');
      script.src = 'https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit';
      script.async = true;
      script.defer = true;
      script.dataset.sfTurnstile = '1';
      script.onload = () => window.turnstile ? resolve(window.turnstile) : reject(new Error('turnstile_unavailable'));
      script.onerror = () => reject(new Error('turnstile_unavailable'));
      if (!existing) document.head.appendChild(script);
    });
    return turnstileLoadPromise;
  }

  async function initializeTurnstile() {
    const container = $('tryonTurnstile');
    if (!container || turnstileWidget !== null || !config.turnstileSiteKey) return;
    try {
      const turnstile = await addTurnstileScript();
      if (!container.isConnected || turnstileWidget !== null) return;
      turnstileWidget = turnstile.render(container, {
        sitekey: config.turnstileSiteKey,
        action: 'tryon_start',
        theme: 'dark',
        callback: (token) => {
          turnstileToken = typeof token === 'string' ? token : '';
          if (turnstileToken) setStatus(tr('Проверка пройдена. Можно запускать примерку.', 'Check complete. You can start the try-on.'), 'success');
          syncUi();
        },
        'error-callback': () => {
          turnstileToken = '';
          setStatus(tr('Не удалось пройти проверку. Обновите её и попробуйте снова.', 'The check failed. Refresh it and try again.'), 'error');
          syncUi();
        },
        'expired-callback': () => {
          turnstileToken = '';
          setStatus(tr('Проверка истекла — пройдите её ещё раз.', 'The check expired. Complete it again.'), 'info');
          syncUi();
        },
      });
    } catch (_) {
      setStatus(tr('Не загрузилась защита от автоматических запросов. Попробуйте позже.', 'The bot-protection widget did not load. Try again later.'), 'error');
    }
  }

  async function getClient() {
    if (tryonClientPromise) return tryonClientPromise;
    tryonClientPromise = (async () => {
      const auth = window.StyleSenseAuth;
      if (!auth || typeof auth.getSupabaseConfig !== 'function') throw new Error('auth_required');
      const { url, publishableKey } = auth.getSupabaseConfig();
      const module = await import('/site/genapi-tryon-client.js');
      return module.createTryOnClient({
        supabaseUrl: url,
        publishableKey,
        getAccessToken: () => auth.getAccessToken(),
      });
    })();
    return tryonClientPromise;
  }

  function showResult(resultUrl) {
    const wrapper = $('tryonResult');
    const image = $('tryonResultImage');
    const link = $('tryonResultDownload');
    if (!wrapper || !image || !link) return;
    image.src = resultUrl;
    link.href = resultUrl;
    wrapper.hidden = false;
    wrapper.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
  }

  function readableError(error) {
    const code = String(error && error.message || '').toLowerCase();
    if ((error && error.status === 401) || code === 'auth_required') {
      const message = tr('Сессия входа истекла. Войдите снова, затем попробуйте продолжить.', 'Your sign-in session expired. Sign in again before continuing.');
      if (window.StyleSenseAuth && window.StyleSenseAuth.requireLogin) window.StyleSenseAuth.requireLogin(message);
      return message;
    }
    if (error && error.status === 429 || code === 'daily_limit_reached') {
      return tr('Лимит на сегодня уже использован. Новая попытка будет доступна после полуночи по Москве.', 'Today’s allowance has been used. The next attempt is available after midnight Moscow time.');
    }
    if (code === 'feature_disabled' || code === 'server_not_configured') {
      return tr('Серверная примерка пока не активирована. Фото не отправлено.', 'Server-side try-on is not active yet. No photo was sent.');
    }
    if (code === 'human_check_failed') {
      return tr('Проверка безопасности не прошла. Обновите виджет и попробуйте снова.', 'The security check did not pass. Refresh the widget and try again.');
    }
    if (code === 'bad_item_image' || code === 'catalog_image_unavailable') {
      return tr('Не удалось подготовить фото одной из вещей. Выберите вещь с доступным изображением.', 'Could not prepare one item image. Choose a piece with an available image.');
    }
    if (error && error.retrySafe === false || code === 'submission_unknown' || code === 'generation_timeout') {
      return tr('Статус платного запроса неясен. Не запускайте повторно сегодня: сначала проверьте результат и дневной лимит.', 'The paid request status is unclear. Do not restart today; first check the result and daily allowance.');
    }
    return tr('Не удалось завершить примерку. Дневная попытка может быть уже занята; не нажимайте запуск повторно сегодня.', 'Try-on could not be completed. Today’s allowance may already be used; do not restart today.');
  }

  async function startTryOn(event) {
    event.preventDefault();
    if (busy) return;
    const entries = ensureSelectionMatchesOutfit();
    const selectedEntries = entries.filter((entry) => selected.has(entry.index));
    if (!authReady() || !config.enabled || !config.turnstileSiteKey || !turnstileToken || !hasPersonPhoto() || !($('tryonConsent') && $('tryonConsent').checked) || !selectedEntries.length) {
      syncUi();
      return;
    }

    busy = true;
    const widgetToken = turnstileToken;
    turnstileToken = '';
    const output = $('tryonResult');
    if (output) output.hidden = true;
    setStatus(tr('Подготавливаем изображения и проверяем сессию…', 'Preparing images and checking the session…'), 'info');
    syncUi();

    try {
      const page = window.StyleSenseTryOnPage;
      const personImage = await page.getPersonImage();
      const items = await Promise.all(selectedEntries.map(async (entry) => ({
        photoId: entry.photoId,
        role: entry.role,
        imageDataUrl: await page.getCatalogImage(entry.photoId),
      })));
      const scene = page.getScene();
      const client = await getClient();
      setStatus(tr('Отправляем один запрос в GenAPI через Supabase…', 'Sending one request to GenAPI through Supabase…'), 'info');
      const started = await client.start({
        personImage,
        items,
        season: scene.season,
        sceneBackground: scene.sceneBackground,
        turnstileToken: widgetToken,
      });

      if (started && started.status === 'submission_unknown') {
        const unknown = new Error('submission_unknown');
        unknown.retrySafe = false;
        throw unknown;
      }
      if (!started || typeof started.jobId !== 'string' || typeof started.jobToken !== 'string') {
        const unknown = new Error('submission_unknown');
        unknown.retrySafe = false;
        throw unknown;
      }

      setStatus(tr('Генерация выполняется. Не закрывайте страницу…', 'Generation is processing. Keep this page open…'), 'info');
      const completed = await client.waitForResult({
        jobId: started.jobId,
        jobToken: started.jobToken,
        intervalMs: 4500,
        timeoutMs: 120000,
        onProgress: ({ progress }) => {
          if (progress > 0) setStatus(`${tr('Генерация выполняется', 'Generating')}: ${progress}%`, 'info');
        },
      });
      showResult(completed.resultUrl);
      setStatus(tr('Готово. Временная ссылка действует 15 минут; откройте или сохраните изображение.', 'Done. The temporary link is valid for 15 minutes; open or save the image.'), 'success');
    } catch (error) {
      setStatus(readableError(error), 'error');
    } finally {
      busy = false;
      if (window.turnstile && turnstileWidget !== null) {
        try { window.turnstile.reset(turnstileWidget); } catch (_) { /* optional reset */ }
      }
      syncUi();
    }
  }

  document.addEventListener('click', (event) => {
    const button = event.target.closest && event.target.closest('[data-tryon-select]');
    if (!button || button.disabled) return;
    const index = Number(button.getAttribute('data-tryon-select'));
    const entries = ensureSelectionMatchesOutfit();
    if (!entries.some((entry) => entry.index === index)) return;
    if (selected.has(index)) selected.delete(index);
    else if (selected.size < 2) selected.add(index);
    else setStatus(tr('Можно выбрать не более двух вещей.', 'Choose no more than two items.'), 'error');
    const output = $('tryonResult');
    if (output) output.hidden = true;
    syncUi();
  });

  window.addEventListener('stylesense-auth-change', syncUi);
  const observer = new MutationObserver(syncUi);
  observer.observe(document.body, { childList: true, subtree: true, attributes: true, attributeFilter: ['hidden', 'src'] });
  document.addEventListener('DOMContentLoaded', syncUi, { once: true });
  syncUi();
})();
