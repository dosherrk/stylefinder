/* Authenticated, opt-in browser UI for GenAPI try-on. No provider key is used here. */
(function () {
  'use strict';

  const SUPABASE_FUNCTION = 'tryon-gpt-image';
  const MAX_CATALOG_ITEMS = 15; // GenAPI allows 1–16 image_urls; one reference is the person photo
  const ESTIMATED_GENERATION_MS = 80000;
  const MAX_IN_FLIGHT_PROGRESS = 94;
  const ROLE_BY_CATEGORY = {
    T: 'top', B: 'bottom', D: 'one_piece', Q: 'one_piece', O: 'outerwear',
    S: 'shoes', G: 'bag', H: 'accessory', Y: 'accessory', J: 'accessory',
    R: 'accessory', F: 'accessory', K: 'accessory',
    P: 'accessory', X: 'accessory',
  };
  const selected = new Set();
  let currentSignature = '';
  let busy = false;
  let turnstileToken = '';
  let turnstileWidget = null;
  let turnstileLoadPromise = null;
  let tryonClientPromise = null;
  let progressTicker = null;
  let progressStartedAt = 0;
  let progressServerValue = 0;
  let progressShownValue = 0;
  let progressStage = 'preparing';

  const $ = (id) => document.getElementById(id);
  const config = window.StyleSenseTryOnConfig || { enabled: false, turnstileSiteKey: '' };
  const featureEnabled = Boolean(config.enabled && config.turnstileSiteKey);
  if (document.body && document.body.classList) {
    if (featureEnabled) document.body.classList.remove('sf-tryon-disabled');
    else document.body.classList.add('sf-tryon-disabled');
  }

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
    const text = String(message || '');
    if (status.textContent !== text) status.textContent = text;
    const shouldHide = !text;
    if (status.hidden !== shouldHide) status.hidden = shouldHide;
    if (status.dataset.kind !== kind) status.dataset.kind = kind;
  }

  function setText(element, value) {
    const text = String(value);
    if (element && element.textContent !== text) element.textContent = text;
  }

  function stopProgressTicker() {
    if (progressTicker !== null) {
      window.clearInterval(progressTicker);
      progressTicker = null;
    }
  }

  function formatElapsed(ms) {
    const totalSeconds = Math.max(0, Math.floor(ms / 1000));
    const minutes = String(Math.floor(totalSeconds / 60)).padStart(2, '0');
    const seconds = String(totalSeconds % 60).padStart(2, '0');
    return `${minutes}:${seconds} ${tr('прошло', 'elapsed')}`;
  }

  function formatProgressEta(elapsedMs, percent) {
    if (elapsedMs >= ESTIMATED_GENERATION_MS) {
      return tr('Дольше оценки — продолжаем…', 'Taking longer than estimated — still working…');
    }
    const timeRemaining = ESTIMATED_GENERATION_MS - elapsedMs;
    const progressRemaining = ESTIMATED_GENERATION_MS * (1 - Math.min(90, Math.max(0, percent)) / 100);
    const remainingMs = Math.max(5000, Math.min(timeRemaining, progressRemaining));
    if (remainingMs >= 60000) {
      const minutes = Math.max(1, Math.round(remainingMs / 60000));
      return tr(`Осталось около ${minutes} мин`, `About ${minutes} min left`);
    }
    if (remainingMs >= 10000) {
      const seconds = Math.max(10, Math.ceil(remainingMs / 10000) * 10);
      return tr(`Осталось примерно ${seconds} сек`, `About ${seconds}s left`);
    }
    return tr('Осталось меньше 10 сек', 'Less than 10 seconds left');
  }

  function progressDetail(elapsedMs, percent) {
    if (progressStage === 'preparing') {
      return tr('Подготавливаем фото и выбранные вещи…', 'Preparing your photo and selected pieces…');
    }
    if (progressStage === 'starting') {
      return tr('Запускаем генерацию изображения…', 'Starting image generation…');
    }
    if (elapsedMs >= ESTIMATED_GENERATION_MS) {
      return tr('Обработка занимает дольше оценки — не закрывайте страницу…', 'This is taking longer than estimated — keep this page open…');
    }
    if (percent >= 82) {
      return tr('Почти готово — подготавливаем результат…', 'Almost there — preparing your result…');
    }
    return tr('Модель формирует образ из выбранных вещей…', 'Creating your look from the selected pieces…');
  }

  function resetProgress() {
    stopProgressTicker();
    progressStartedAt = 0;
    progressServerValue = 0;
    progressShownValue = 0;
    progressStage = 'preparing';
    const card = $('tryonProgress');
    if (!card) return;
    card.hidden = true;
    card.classList.remove('is-complete');
    card.setAttribute('aria-busy', 'false');
    setText($('tryonProgressTitle'), tr('Создаём примерку', 'Creating your try-on'));
    setText($('tryonProgressDetail'), tr('Подготавливаем фото и выбранные вещи…', 'Preparing your photo and selected pieces…'));
    setText($('tryonProgressValue'), '0');
    setText($('tryonProgressEta'), tr('Осталось около 1 мин', 'About 1 min left'));
    setText($('tryonProgressElapsed'), `00:00 ${tr('прошло', 'elapsed')}`);
    setText($('tryonProgressCaption'), tr('Прогресс и время — ориентировочные', 'Progress and timing are estimates'));
    const fill = $('tryonProgressFill');
    if (fill) fill.style.width = '0%';
    const bar = $('tryonProgressBar');
    if (bar) {
      bar.setAttribute('aria-label', tr('Примерный прогресс генерации', 'Estimated generation progress'));
      bar.setAttribute('aria-valuenow', '0');
      bar.setAttribute('aria-valuetext', tr('Подготавливаем генерацию', 'Preparing generation'));
    }
  }

  function updateProgress(serverValue = null) {
    const reported = Number(serverValue);
    if (Number.isFinite(reported) && reported > 0) {
      progressServerValue = Math.max(progressServerValue, Math.min(100, reported));
    }
    const card = $('tryonProgress');
    if (!card || card.hidden || !progressStartedAt) return;

    const elapsedMs = Math.max(0, Date.now() - progressStartedAt);
    const ratio = Math.min(1, elapsedMs / ESTIMATED_GENERATION_MS);
    const eased = 1 - Math.pow(1 - ratio, 1.2);
    const timelineEstimate = 5 + 88 * eased;
    const target = Math.min(MAX_IN_FLIGHT_PROGRESS, Math.max(timelineEstimate, progressServerValue));
    const percent = Math.max(progressShownValue, Math.floor(target));
    progressShownValue = percent;

    const title = progressStage === 'preparing'
      ? tr('Готовим примерку', 'Preparing your try-on')
      : progressStage === 'starting'
        ? tr('Запускаем генерацию', 'Starting generation')
        : tr('Создаём ваш образ', 'Creating your look');
    const eta = formatProgressEta(elapsedMs, Math.max(percent, progressServerValue));
    setText($('tryonProgressTitle'), title);
    setText($('tryonProgressDetail'), progressDetail(elapsedMs, percent));
    setText($('tryonProgressValue'), String(percent));
    setText($('tryonProgressEta'), eta);
    setText($('tryonProgressElapsed'), formatElapsed(elapsedMs));
    setText($('tryonProgressCaption'), tr('Прогресс и время — ориентировочные', 'Progress and timing are estimates'));

    const fill = $('tryonProgressFill');
    if (fill) fill.style.width = `${percent}%`;
    const bar = $('tryonProgressBar');
    if (bar) {
      bar.setAttribute('aria-label', tr('Примерный прогресс генерации', 'Estimated generation progress'));
      bar.setAttribute('aria-valuenow', String(percent));
      bar.setAttribute('aria-valuetext', tr(`Около ${percent} процентов. ${eta}.`, `About ${percent} percent. ${eta}.`));
    }
  }

  function beginProgress(stage = 'preparing') {
    resetProgress();
    const card = $('tryonProgress');
    if (!card) return;
    progressStartedAt = Date.now();
    progressStage = stage;
    card.hidden = false;
    card.setAttribute('aria-busy', 'true');
    updateProgress();
    progressTicker = window.setInterval(() => updateProgress(), 1000);
  }

  function setProgressStage(stage) {
    progressStage = stage;
    updateProgress();
  }

  function completeProgress() {
    stopProgressTicker();
    const card = $('tryonProgress');
    if (!card) return;
    const elapsedMs = progressStartedAt ? Date.now() - progressStartedAt : 0;
    progressShownValue = 100;
    card.hidden = false;
    card.classList.add('is-complete');
    card.setAttribute('aria-busy', 'false');
    setText($('tryonProgressTitle'), tr('Примерка готова', 'Try-on is ready'));
    setText($('tryonProgressDetail'), tr('Результат уже ниже — можно открыть или сохранить изображение.', 'Your result is below — open or save the image.'));
    setText($('tryonProgressValue'), '100');
    setText($('tryonProgressEta'), tr('Готово', 'Complete'));
    setText($('tryonProgressElapsed'), formatElapsed(elapsedMs));
    setText($('tryonProgressCaption'), tr('Прогресс и время — ориентировочные', 'Progress and timing are estimates'));
    const fill = $('tryonProgressFill');
    if (fill) fill.style.width = '100%';
    const bar = $('tryonProgressBar');
    if (bar) {
      bar.setAttribute('aria-label', tr('Прогресс генерации', 'Generation progress'));
      bar.setAttribute('aria-valuenow', '100');
      bar.setAttribute('aria-valuetext', tr('Генерация завершена', 'Generation complete'));
    }
  }

  function setI18nText(element, key) {
    if (!element) return;
    element.setAttribute('data-i18n', key);
    element.setAttribute('data-ru', key);
    setText(element, typeof window.t === 'function' ? window.t(key) : key);
  }

  function sceneOptionLabel(option) {
    const key = option && (option.getAttribute('data-i18n') || option.textContent.trim()) || '';
    return { key, text: typeof window.t === 'function' ? window.t(key) : key };
  }

  function sceneOptions(wrapper) {
    return Array.from(wrapper.querySelectorAll('.tryon-select-option'));
  }

  function syncSceneSelect(wrapper, select) {
    if (!wrapper || !select) return;
    const value = wrapper.querySelector('.tryon-select-value');
    const selectedOption = select.options[select.selectedIndex];
    const label = sceneOptionLabel(selectedOption);
    if (value) setI18nText(value, label.key);
    const options = sceneOptions(wrapper);
    options.forEach((button, index) => {
      const source = select.options[index];
      if (!source) return;
      const optionLabel = sceneOptionLabel(source);
      setI18nText(button, optionLabel.key);
      button.setAttribute('aria-selected', String(index === select.selectedIndex));
    });
    const field = wrapper.closest('.tryon-scene-field');
    const fieldLabel = field && field.querySelector('.tryon-scene-field-title');
    const menu = wrapper.querySelector('.tryon-select-menu');
    if (menu && fieldLabel) menu.setAttribute('aria-label', fieldLabel.textContent.trim());
  }

  function closeSceneSelect(wrapper, restoreFocus = false) {
    if (!wrapper) return;
    wrapper.classList.remove('is-open');
    const trigger = wrapper.querySelector('.tryon-select-trigger');
    const menu = wrapper.querySelector('.tryon-select-menu');
    if (trigger) trigger.setAttribute('aria-expanded', 'false');
    if (menu) menu.setAttribute('aria-hidden', 'true');
    if (restoreFocus && trigger) {
      try { trigger.focus({ preventScroll: true }); } catch (_) { trigger.focus(); }
    }
  }

  function openSceneSelect(wrapper, focusSelected = false) {
    if (!wrapper) return;
    document.querySelectorAll('.tryon-custom-select.is-open').forEach((other) => {
      if (other !== wrapper) closeSceneSelect(other, false);
    });
    wrapper.classList.add('is-open');
    const trigger = wrapper.querySelector('.tryon-select-trigger');
    const menu = wrapper.querySelector('.tryon-select-menu');
    if (trigger) trigger.setAttribute('aria-expanded', 'true');
    if (menu) menu.setAttribute('aria-hidden', 'false');
    if (focusSelected) {
      const selected = wrapper.querySelector('.tryon-select-option[aria-selected="true"]') || sceneOptions(wrapper)[0];
      if (selected) {
        try { selected.focus({ preventScroll: true }); } catch (_) { selected.focus(); }
      }
    }
  }

  function upgradeSceneSelect(select) {
    if (!select || select.dataset.tryonCustomSelect === '1') return;
    const field = select.closest('.tryon-scene-field');
    if (!field) return;
    const label = field.querySelector('.tryon-scene-field-title');
    if (!label) return;
    if (!label.id) label.id = `${select.id}Label`;

    select.classList.add('tryon-native-select');
    select.setAttribute('aria-hidden', 'true');
    select.tabIndex = -1;

    const wrapper = document.createElement('div');
    wrapper.className = 'tryon-custom-select';
    wrapper.dataset.selectId = select.id;
    const trigger = document.createElement('button');
    trigger.id = `${select.id}Trigger`;
    trigger.type = 'button';
    trigger.className = 'tryon-select-trigger';
    trigger.setAttribute('aria-haspopup', 'listbox');
    trigger.setAttribute('aria-expanded', 'false');
    trigger.setAttribute('aria-labelledby', `${label.id} ${select.id}Value`);
    trigger.setAttribute('aria-controls', `${select.id}Options`);

    const value = document.createElement('span');
    value.id = `${select.id}Value`;
    value.className = 'tryon-select-value';
    const chevron = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
    chevron.setAttribute('class', 'tryon-select-chevron');
    chevron.setAttribute('viewBox', '0 0 16 16');
    chevron.setAttribute('aria-hidden', 'true');
    const path = document.createElementNS('http://www.w3.org/2000/svg', 'path');
    path.setAttribute('d', 'm3 6 5 5 5-5');
    chevron.appendChild(path);
    trigger.append(value, chevron);

    const menu = document.createElement('div');
    menu.id = `${select.id}Options`;
    menu.className = 'tryon-select-menu';
    menu.setAttribute('role', 'listbox');
    menu.setAttribute('aria-labelledby', label.id);
    menu.setAttribute('aria-hidden', 'true');
    Array.from(select.options).forEach((source, index) => {
      const option = document.createElement('button');
      option.type = 'button';
      option.className = 'tryon-select-option';
      option.setAttribute('role', 'option');
      option.setAttribute('aria-selected', String(index === select.selectedIndex));
      option.tabIndex = -1;
      option.dataset.optionIndex = String(index);
      const optionLabel = sceneOptionLabel(source);
      setI18nText(option, optionLabel.key);
      option.addEventListener('click', () => {
        select.selectedIndex = index;
        select.dispatchEvent(new Event('change', { bubbles: true }));
        syncSceneSelect(wrapper, select);
        closeSceneSelect(wrapper, true);
      });
      option.addEventListener('keydown', (event) => {
        const options = sceneOptions(wrapper);
        const current = options.indexOf(option);
        let next = current;
        if (event.key === 'ArrowDown') next = Math.min(options.length - 1, current + 1);
        else if (event.key === 'ArrowUp') next = Math.max(0, current - 1);
        else if (event.key === 'Home') next = 0;
        else if (event.key === 'End') next = options.length - 1;
        else if (event.key === 'Tab') { closeSceneSelect(wrapper, false); return; }
        else return;
        event.preventDefault();
        const target = options[next];
        if (target) target.focus();
      });
      menu.appendChild(option);
    });

    wrapper.append(trigger, menu);
    select.before(wrapper);
    select.dataset.tryonCustomSelect = '1';
    trigger.addEventListener('click', () => {
      if (wrapper.classList.contains('is-open')) closeSceneSelect(wrapper, false);
      else openSceneSelect(wrapper, false);
    });
    trigger.addEventListener('keydown', (event) => {
      if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
        event.preventDefault();
        openSceneSelect(wrapper, true);
      }
    });
    select.addEventListener('change', () => syncSceneSelect(wrapper, select));
    syncSceneSelect(wrapper, select);
  }

  function refreshSceneSelects() {
    document.querySelectorAll('.tryon-custom-select').forEach((wrapper) => {
      const field = wrapper.closest('.tryon-scene-field');
      const select = field && field.querySelector('select.tryon-native-select');
      if (select) syncSceneSelect(wrapper, select);
    });
  }

  document.addEventListener('click', (event) => {
    if (event.target.closest && event.target.closest('.tryon-custom-select')) return;
    document.querySelectorAll('.tryon-custom-select.is-open').forEach((wrapper) => closeSceneSelect(wrapper, false));
  });
  document.addEventListener('keydown', (event) => {
    if (event.key === 'Escape') {
      const open = document.querySelector('.tryon-custom-select.is-open');
      if (!open) return;
      event.preventDefault();
      event.stopPropagation();
      closeSceneSelect(open, true);
    } else if (event.key === 'Tab') {
      document.querySelectorAll('.tryon-custom-select.is-open').forEach((wrapper) => closeSceneSelect(wrapper, false));
    }
  }, true);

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
    return new Set(entries.map((entry) => entry.index));
  }

  function ensureSelectionMatchesOutfit() {
    const entries = supportedItems();
    const nextSignature = signatureOf(entries);
    if (nextSignature !== currentSignature) {
      if (!busy) resetProgress();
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
      button.disabled = busy || !entry || (!isSelected && selected.size >= MAX_CATALOG_ITEMS);
    });

    const summary = $('tryonSelectionSummary');
    if (summary) {
      const count = selected.size;
      if (count > MAX_CATALOG_ITEMS) {
        setText(summary, tr(
          `Выбрано ${count} вещей, максимум — ${MAX_CATALOG_ITEMS}. Уберите лишние вещи.`,
          `${count} items selected; the model limit is ${MAX_CATALOG_ITEMS}. Remove some items.`,
        ));
      } else {
        setText(summary, count
          ? `${tr('Вещей включено: ', 'Items included: ')}${count}. ${tr('Добавляйте и убирайте вещи кнопками на карточках.', 'Use the card buttons to add or remove pieces.')}`
          : tr('Добавьте хотя бы одну вещь с доступным фото.', 'Add at least one item with an available photo.'));
      }
    }
  }

  function setReadyState(entries) {
    const button = $('tryonGenerateBtn');
    const consent = Boolean($('tryonConsent') && $('tryonConsent').checked);
    const featureReady = Boolean(config.enabled && config.turnstileSiteKey);
    if (button) button.dataset.consented = String(consent);
    if (!featureReady) {
      setStatus(consent
        ? tr('Примерка пока не активирована. Фото не отправляется.', 'Try-on is not enabled yet. No photo is being sent.')
        : '', 'info');
    }
    if (button) {
      const selectedCount = entries.reduce((count, entry) => count + (selected.has(entry.index) ? 1 : 0), 0);
      const hasSelection = selectedCount > 0;
      const withinModelLimit = selectedCount <= MAX_CATALOG_ITEMS;
      button.disabled = busy || !featureReady || !authReady() || !hasPersonPhoto() || !consent || !hasSelection || !withinModelLimit || !turnstileToken;
      button.setAttribute('aria-disabled', String(button.disabled));
    }
  }

  function syncSelectionUi(entries) {
    updateSelectionUi(entries);
    setReadyState(entries);
  }

  function syncUi() {
    const button = $('tryonGenerateBtn');
    if (!button) return;
    const entries = ensureSelectionMatchesOutfit();
    syncSelectionUi(entries);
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
    ['tryonSceneSeason', 'tryonSceneBackground', 'tryonSceneTime'].forEach((id) => {
      const control = $(id);
      if (control) upgradeSceneSelect(control);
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
      const module = await import('/site/genapi-tryon-client.js?v=scene-time');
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
    if (code === 'tester_access_required') {
      return tr('Примерка доступна только аккаунтам из списка тестировщиков.', 'Try-on is currently limited to allowlisted tester accounts.');
    }
    if (code === 'feature_disabled' || code === 'server_not_configured') {
      return tr('Серверная примерка пока не активирована. Фото не отправлено.', 'Server-side try-on is not active yet. No photo was sent.');
    }
    if (code === 'human_check_failed') {
      return tr('Проверка безопасности не прошла. Обновите виджет и попробуйте снова.', 'The security check did not pass. Refresh the widget and try again.');
    }
    if (error?.status === 413 || code === 'request_too_large' || code === 'images_too_large') {
      return tr('Набор изображений слишком большой. Уберите несколько вещей и попробуйте снова; дневная попытка не была использована.', 'The image set is too large. Remove a few items and try again; today’s attempt was not used.');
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
    if (selectedEntries.length > MAX_CATALOG_ITEMS) {
      setStatus(tr('В этом запуске можно использовать до 15 вещей: фото человека тоже занимает один референс.', 'This run supports up to 15 clothing items because the person photo also uses one reference.'), 'error');
      return;
    }

    busy = true;
    const widgetToken = turnstileToken;
    turnstileToken = '';
    const output = $('tryonResult');
    if (output) output.hidden = true;
    beginProgress('preparing');
    setStatus('', 'info');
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
      setProgressStage('starting');
      const started = await client.start({
        personImage,
        items,
        season: scene.season,
        sceneBackground: scene.sceneBackground,
        sceneTime: scene.sceneTime,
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

      setProgressStage('generating');
      const completed = await client.waitForResult({
        jobId: started.jobId,
        jobToken: started.jobToken,
        intervalMs: 4500,
        timeoutMs: 120000,
        onProgress: ({ progress }) => updateProgress(progress),
      });
      completeProgress();
      showResult(completed.resultUrl);
      setStatus(tr('Готово. Временная ссылка действует 15 минут; откройте или сохраните изображение.', 'Done. The temporary link is valid for 15 minutes; open or save the image.'), 'success');
    } catch (error) {
      resetProgress();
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
    else selected.add(index);
    const output = $('tryonResult');
    if (output) output.hidden = true;
    resetProgress();
    syncSelectionUi(entries);
  });

  window.addEventListener('stylesense-tryon-state-change', syncUi);
  window.addEventListener('stylesense-auth-change', syncUi);
  window.addEventListener('stylesense-language-change', () => {
    refreshSceneSelects();
    const progressCard = $('tryonProgress');
    if (progressCard && progressCard.classList.contains('is-complete')) completeProgress();
    else if (progressStartedAt) updateProgress();
    syncUi();
  });
  document.addEventListener('DOMContentLoaded', syncUi, { once: true });
  syncUi();
})();
