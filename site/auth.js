/* StyleSense site-wide email/password authentication gate.
 * Public Supabase key only; never place service-role or provider secrets here.
 */
(function () {
  'use strict';

  const SUPABASE_URL = 'https://sckvvierunssukuhmivv.supabase.co';
  const SUPABASE_PUBLISHABLE_KEY = 'sb_publishable_3cJQ-Pi_B5Pq9cA0QMEFUA_rHNlUzEb';
  const $ = (id) => document.getElementById(id);
  const gate = $('sfAuthGate');
  const form = $('sfAuthForm');
  const status = $('sfAuthStatus');
  const notice = $('sfAuthNotice');
  const accountBar = $('sfAccountBar');
  const authActions = $('sfAuthActions');
  let client = null;
  let currentSession = null;
  let currentUser = null;
  let mode = 'login';
  let busy = false;
  let recoveryPending = false;
  let authOpener = null;
  let noticeReturnsToLogin = false;
  let backgroundPausedForAuth = false;
  let backgroundShouldResume = false;

  function tr(ru, en) {
    if (typeof window.t === 'function') {
      const translated = window.t(ru);
      if (translated !== ru) return translated;
    }
    return document.documentElement.lang === 'en' ? en : ru;
  }

  function setStatus(message, kind) {
    if (!status) return;
    status.textContent = message || '';
    status.dataset.kind = kind || 'info';
  }

  function clearPasswordField() {
    const password = $('sfAuthPassword');
    if (password) password.value = '';
  }

  function announceAuth() {
    window.dispatchEvent(new CustomEvent('stylesense-auth-change', {
      detail: { authenticated: Boolean(currentSession && currentUser) },
    }));
  }

  function setBusy(value) {
    busy = value;
    const submit = $('sfAuthSubmit');
    if (submit) submit.disabled = value || !client;
    if ($('sfAuthEmail')) $('sfAuthEmail').disabled = value || mode === 'recovery';
    if ($('sfAuthPassword')) $('sfAuthPassword').disabled = value || mode === 'forgot';
    document.querySelectorAll('#sfAuthTabs button, #sfAuthForgot, #sfAuthReturn, #sfAuthClose, #sfAuthLang button')
      .forEach((button) => { button.disabled = value; });
  }

  function renderMode() {
    const isRecovery = mode === 'recovery';
    const isForgot = mode === 'forgot';
    const tabs = $('sfAuthTabs');
    const emailWrap = $('sfAuthEmailWrap');
    const passwordLabel = $('sfAuthPasswordLabel');
    const passwordWrap = $('sfAuthPasswordWrap');
    const forgot = $('sfAuthForgot');
    const returnButton = $('sfAuthReturn');
    const submit = $('sfAuthSubmit');
    const description = $('sfAuthDescription');
    const title = $('sfAuthTitle');
    const closeButton = $('sfAuthClose');
    const email = $('sfAuthEmail');
    const password = $('sfAuthPassword');

    if (title) {
      const copy = isRecovery
        ? ['Новый пароль', 'New password']
        : isForgot
          ? ['Восстановить пароль', 'Reset your password']
          : mode === 'signup'
            ? ['Создайте аккаунт', 'Create your account']
            : ['Войти в StyleSense', 'Sign in to StyleSense'];
      title.textContent = tr(copy[0], copy[1]);
    }
    if (closeButton) closeButton.hidden = isRecovery;
    if (tabs) tabs.hidden = isRecovery || isForgot;
    if (emailWrap) emailWrap.hidden = isRecovery;
    if (passwordWrap) passwordWrap.hidden = isForgot;
    if (passwordLabel) passwordLabel.textContent = tr(isRecovery ? 'Новый пароль' : 'Пароль', isRecovery ? 'New password' : 'Password');
    if (forgot) forgot.hidden = mode !== 'login';
    if (returnButton) returnButton.hidden = !(isRecovery || isForgot);
    if (email) {
      email.placeholder = tr('you@example.com', 'you@example.com');
      email.autocomplete = 'email';
      email.required = !isRecovery;
    }
    if (password) {
      password.placeholder = isRecovery
        ? tr('Минимум 8 символов', 'At least 8 characters')
        : tr('Не менее 8 символов', 'At least 8 characters');
      password.autocomplete = isRecovery || mode === 'signup' ? 'new-password' : 'current-password';
      password.minLength = 8;
      password.required = !isForgot;
    }
    if (submit) {
      submit.textContent = tr(
        isRecovery ? 'Сохранить пароль' : isForgot ? 'Отправить ссылку' : mode === 'signup' ? 'Создать аккаунт' : 'Войти',
        isRecovery ? 'Save password' : isForgot ? 'Send reset link' : mode === 'signup' ? 'Create account' : 'Sign in',
      );
    }
    if (description) {
      const copy = isRecovery
        ? ['Задайте новый пароль для аккаунта.', 'Choose a new password for your account.']
        : isForgot
          ? ['Укажите email — мы отправим ссылку для сброса пароля.', 'Enter your email and we will send a password reset link.']
          : mode === 'signup'
            ? ['Создайте аккаунт. После регистрации подтвердите email по ссылке из письма.', 'Create an account. Confirm your email using the link we send.']
            : ['Войдите или зарегистрируйтесь, чтобы пользоваться сайтом.', 'Sign in or create an account to use the site.'];
      description.textContent = tr(copy[0], copy[1]);
    }
    const loginTab = $('sfAuthLoginTab');
    const signupTab = $('sfAuthSignupTab');
    if (loginTab) loginTab.setAttribute('aria-pressed', String(mode === 'login'));
    if (signupTab) signupTab.setAttribute('aria-pressed', String(mode === 'signup'));
    if (!busy) setBusy(false);
  }

  function syncAuthControls() {
    const authenticated = Boolean(currentSession && currentUser);
    if (authActions) authActions.hidden = authenticated;
    if (accountBar) accountBar.hidden = !authenticated;
    const email = $('sfAccountEmail');
    if (email) email.textContent = authenticated
      ? (currentUser.email || tr('Аккаунт', 'Account'))
      : '';
    announceAuth();
  }

  function syncLanguageToggle() {
    const control = $('sfAuthLang');
    if (!control) return;
    const language = document.documentElement.lang === 'en' ? 'en' : 'ru';
    control.setAttribute('data-lang', language);
    ['ru', 'en'].forEach((code) => {
      const button = $('sfAuthLang' + (code === 'ru' ? 'Ru' : 'En'));
      if (button) button.setAttribute('aria-pressed', String(code === language));
    });
  }

  function setBackgroundPausedForAuth(isOpen) {
    const video = document.querySelector('.bgwrap video');
    if (isOpen) {
      if (backgroundPausedForAuth) return;
      backgroundPausedForAuth = true;
      backgroundShouldResume = Boolean(video && !video.paused && !video.ended);
      if (backgroundShouldResume) video.pause();
      return;
    }
    if (!backgroundPausedForAuth) return;
    const shouldResume = backgroundShouldResume;
    backgroundPausedForAuth = false;
    backgroundShouldResume = false;
    if (shouldResume && video) {
      const playback = video.play();
      if (playback && typeof playback.catch === 'function') playback.catch(() => {});
    }
  }

  function openAuthModal(nextMode, message, keepOpener) {
    if (!gate) return false;
    if (gate.hidden && !keepOpener) authOpener = document.activeElement;
    if (recoveryPending) mode = 'recovery';
    else mode = nextMode === 'signup' ? 'signup' : nextMode === 'forgot' ? 'forgot' : 'login';
    setStatus(message || '', message ? 'error' : 'info');
    renderMode();
    gate.hidden = false;
    document.body.classList.add('sf-auth-open');
    setBackgroundPausedForAuth(true);
    syncLanguageToggle();
    announceAuth();
    window.requestAnimationFrame(() => {
      const email = $('sfAuthEmail');
      if (email && !email.disabled && !email.closest('[hidden]')) email.focus();
    });
    return true;
  }

  function showAuthNotice(titleText, messageText, returnToLogin) {
    const title = $('sfAuthNoticeTitle');
    const message = $('sfAuthNoticeText');
    if (!notice || !title || !message) {
      setStatus(messageText, 'success');
      return;
    }
    title.textContent = titleText;
    message.textContent = messageText;
    clearPasswordField();
    noticeReturnsToLogin = returnToLogin !== false;
    if (gate) gate.hidden = true;
    notice.hidden = false;
    document.body.classList.add('sf-auth-open');
    setBackgroundPausedForAuth(true);
    setStatus('', 'info');
    window.requestAnimationFrame(() => $('sfAuthNoticeClose')?.focus());
  }

  function dismissAuthNotice() {
    if (!notice || notice.hidden) return;
    notice.hidden = true;
    if (noticeReturnsToLogin) {
      noticeReturnsToLogin = false;
      openAuthModal('login', '', true);
      return;
    }
    document.body.classList.remove('sf-auth-open');
    setBackgroundPausedForAuth(false);
    if (authOpener && document.contains(authOpener)) authOpener.focus();
    authOpener = null;
  }

  function closeAuthModal(restoreFocus) {
    if (!gate || gate.hidden || recoveryPending || mode === 'recovery') return false;
    gate.hidden = true;
    document.body.classList.remove('sf-auth-open');
    setBackgroundPausedForAuth(false);
    setStatus('', 'info');
    if (restoreFocus !== false && authOpener && document.contains(authOpener)) authOpener.focus();
    authOpener = null;
    announceAuth();
    return true;
  }

  function unlock(session, user) {
    if (!session || !user) return;
    if (recoveryPending) return;
    currentSession = session;
    currentUser = user;
    if (gate) gate.hidden = true;
    if (notice) notice.hidden = true;
    noticeReturnsToLogin = false;
    document.body.classList.remove('sf-auth-open');
    setBackgroundPausedForAuth(false);
    authOpener = null;
    syncAuthControls();
    setStatus('', 'info');
  }

  function clearPrivatePageState() {
    try {
      if (typeof imgURL !== 'undefined' && imgURL) URL.revokeObjectURL(imgURL);
      if (typeof imgURL !== 'undefined') imgURL = null;
      if (typeof imgEl !== 'undefined') imgEl = null;
      if (typeof aiResult !== 'undefined') aiResult = null;
      if (typeof selectedTags !== 'undefined' && selectedTags.clear) selectedTags.clear();
      const preview = $('previewImg');
      if (preview) preview.removeAttribute('src');
      const scan = $('scanImg');
      if (scan) scan.removeAttribute('src');
      const result = $('result');
      if (result) { result.replaceChildren(); result.hidden = true; }
      const previewWrap = $('previewWrap');
      if (previewWrap) previewWrap.hidden = true;
      const dropzone = $('dropzone');
      if (dropzone) dropzone.hidden = false;
      const input = $('fileInput');
      if (input) input.value = '';
    } catch (_) { /* the auth boundary remains locked even if page cleanup fails */ }
  }

  function authErrorText(error) {
    return String([error && error.code, error && error.message, error && error.name].filter(Boolean).join(' ')).toLowerCase();
  }

  function isDuplicateSignupError(error) {
    const raw = authErrorText(error);
    return raw.includes('already registered') || raw.includes('user already exists') ||
      raw.includes('email already exists') || raw.includes('email_exists') || raw.includes('user_already_exists');
  }

  function isUnconfirmedEmailError(error) {
    const raw = authErrorText(error);
    return raw.includes('email not confirmed') || raw.includes('email_not_confirmed') || raw.includes('email not verified');
  }

  function duplicateSignupMessage() {
    return tr('Аккаунт с таким email уже существует. Войдите или восстановите пароль.',
      'An account with this email already exists. Sign in or reset your password.');
  }

  function friendlyError(error) {
    const raw = authErrorText(error);
    if (raw.includes('invalid login') || raw.includes('invalid credentials')) {
      return tr('Неверный email или пароль.', 'Email or password is incorrect.');
    }
    if (raw.includes('already registered') || raw.includes('user already registered')) {
      return tr('Аккаунт с этим email уже существует — войдите.', 'An account with this email already exists — sign in.');
    }
    if (raw.includes('email not confirmed')) {
      return tr('Сначала подтвердите email по ссылке в письме.', 'Confirm your email using the link we sent first.');
    }
    if (raw.includes('password should be at least') || raw.includes('weak password')) {
      return tr('Пароль должен содержать не менее 8 символов.', 'Password must contain at least 8 characters.');
    }
    if (raw.includes('rate limit') || raw.includes('too many requests')) {
      return tr('Слишком много попыток. Подождите и попробуйте снова.', 'Too many attempts. Wait a while and try again.');
    }
    return tr('Не удалось связаться с сервисом входа. Проверьте подключение и попробуйте снова.', 'Could not reach the sign-in service. Check your connection and try again.');
  }

  function redirectUrl() {
    return window.location.origin + window.location.pathname;
  }

  async function checkExistingEmail(email) {
    let controller = null;
    let timeoutId = null;
    try {
      if (typeof AbortController === 'function') {
        controller = new AbortController();
        timeoutId = window.setTimeout(() => controller.abort(), 8000);
      }
      const options = {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          apikey: SUPABASE_PUBLISHABLE_KEY,
        },
        cache: 'no-store',
        body: JSON.stringify({ email }),
      };
      if (controller) options.signal = controller.signal;
      const response = await window.fetch(SUPABASE_URL + '/functions/v1/auth-email-check', options);
      let result = null;
      try { result = await response.json(); } catch (_) { /* normalized below */ }
      if (!response.ok || !result || typeof result.exists !== 'boolean') return null;
      return result.exists;
    } catch (_) {
      return null;
    } finally {
      if (timeoutId !== null) window.clearTimeout(timeoutId);
    }
  }

  async function handleSubmit(event) {
    event.preventDefault();
    if (busy || !client) return;
    const email = String($('sfAuthEmail') && $('sfAuthEmail').value || '').trim().toLowerCase();
    const password = String($('sfAuthPassword') && $('sfAuthPassword').value || '');
    if (mode !== 'recovery' && mode !== 'forgot' && !email) {
      setStatus(tr('Введите email.', 'Enter your email.'), 'error');
      return;
    }
    if ((mode === 'login' || mode === 'signup' || mode === 'recovery') && password.length < 8) {
      setStatus(tr('Пароль должен содержать не менее 8 символов.', 'Password must contain at least 8 characters.'), 'error');
      return;
    }

    setBusy(true);
    setStatus(tr('Выполняем запрос…', 'Working…'), 'info');
    try {
      if (mode === 'login') {
        const { data, error } = await client.auth.signInWithPassword({ email, password });
        if (error) throw error;
        if (data && data.session && data.user) unlock(data.session, data.user);
        else setStatus(tr('Не удалось открыть сессию. Попробуйте войти ещё раз.', 'Could not start a session. Please sign in again.'), 'error');
      } else if (mode === 'signup') {
        setStatus(tr('Проверяем email…', 'Checking email…'), 'info');
        const emailExists = await checkExistingEmail(email);
        if (emailExists === null) {
          setStatus(tr('Не удалось проверить email. Попробуйте позже.', 'Could not check this email. Please try again later.'), 'error');
          return;
        }
        if (emailExists) {
          clearPasswordField();
          setStatus(duplicateSignupMessage(), 'error');
          return;
        }
        setStatus(tr('Выполняем запрос…', 'Working…'), 'info');
        const { data, error } = await client.auth.signUp({
          email,
          password,
          options: { emailRedirectTo: redirectUrl() },
        });
        if (error) throw error;
        const createdUser = data && data.user;
        const identities = createdUser && createdUser.identities;
        if (Array.isArray(identities) && identities.length === 0) {
          clearPasswordField();
          setStatus(duplicateSignupMessage(), 'error');
        } else if (data && data.session && createdUser) {
          unlock(data.session, createdUser);
        } else if (createdUser) {
          showAuthNotice(
            tr('Проверьте почту', 'Check your email'),
            tr('Мы отправили письмо со ссылкой подтверждения. Подтвердите email, затем вернитесь ко входу.', 'We sent a confirmation link. Verify your email, then return to sign in.'),
            true,
          );
        } else {
          setStatus(tr('Не удалось создать аккаунт. Проверьте данные и попробуйте снова.', 'Could not create the account. Check your details and try again.'), 'error');
        }
      } else if (mode === 'forgot') {
        if (!email) throw new Error('missing email');
        const { error } = await client.auth.resetPasswordForEmail(email, { redirectTo: redirectUrl() });
        if (error) throw error;
        setStatus(tr('Если адрес зарегистрирован, письмо со ссылкой уже отправлено.', 'If the address is registered, a reset link has been sent.'), 'success');
      } else if (mode === 'recovery') {
        const { data, error } = await client.auth.updateUser({ password });
        if (error) throw error;
        recoveryPending = false;
        if (currentSession && data && data.user) unlock(currentSession, data.user);
        else {
          const { data: sessionData } = await client.auth.getSession();
          if (sessionData && sessionData.session && data && data.user) unlock(sessionData.session, data.user);
          else setStatus(tr('Пароль обновлён. Теперь войдите с новым паролем.', 'Password updated. Sign in with your new password.'), 'success');
        }
      }
    } catch (error) {
      if (mode === 'signup' && isDuplicateSignupError(error)) {
        clearPasswordField();
        setStatus(duplicateSignupMessage(), 'error');
      } else if (mode === 'login' && isUnconfirmedEmailError(error)) {
        showAuthNotice(
          tr('Проверьте почту', 'Check your email'),
          tr('Сначала подтвердите адрес электронной почты по ссылке из письма, затем войдите.', 'Confirm your email using the link we sent, then sign in.'),
          true,
        );
      } else {
        setStatus(friendlyError(error), 'error');
      }
    } finally {
      setBusy(false);
      renderMode();
    }
  }

  function setMode(next) {
    mode = next;
    if (mode !== 'recovery') recoveryPending = false;
    setStatus('', 'info');
    renderMode();
  }

  if (!gate || !form) return;

  syncAuthControls();
  syncLanguageToggle();
  $('sfOpenLogin')?.addEventListener('click', () => openAuthModal('login'));
  $('sfOpenSignup')?.addEventListener('click', () => openAuthModal('signup'));
  $('sfAuthLoginTab')?.addEventListener('click', () => setMode('login'));
  $('sfAuthSignupTab')?.addEventListener('click', () => setMode('signup'));
  $('sfAuthForgot')?.addEventListener('click', () => setMode('forgot'));
  $('sfAuthReturn')?.addEventListener('click', () => setMode('login'));
  $('sfAuthClose')?.addEventListener('click', () => closeAuthModal());
  $('sfAuthNoticeClose')?.addEventListener('click', dismissAuthNotice);
  gate.addEventListener('click', (event) => {
    if (event.target === gate) closeAuthModal();
  });
  notice?.addEventListener('click', (event) => {
    if (event.target === notice) dismissAuthNotice();
  });
  document.addEventListener('keydown', (event) => {
    const activeDialog = notice && !notice.hidden ? notice : gate && !gate.hidden ? gate : null;
    if (!activeDialog) return;
    if (event.key === 'Escape') {
      event.preventDefault();
      if (activeDialog === notice) dismissAuthNotice();
      else closeAuthModal();
      return;
    }
    if (event.key === 'Tab') {
      const focusable = Array.from(activeDialog.querySelectorAll('button:not([disabled]), input:not([disabled])'))
        .filter((element) => !element.hidden && element.offsetParent !== null);
      if (!focusable.length) return;
      const first = focusable[0];
      const last = focusable[focusable.length - 1];
      if (!activeDialog.contains(document.activeElement)) {
        event.preventDefault();
        (event.shiftKey ? last : first).focus();
      } else if (event.shiftKey && document.activeElement === first) {
        event.preventDefault();
        last.focus();
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault();
        first.focus();
      }
    }
  });
  window.addEventListener('stylesense-language-change', () => {
    syncLanguageToggle();
    renderMode();
  });
  $('sfAuthLangRu')?.addEventListener('click', () => {
    if (typeof window.setLang === 'function') window.setLang('ru', true);
  });
  $('sfAuthLangEn')?.addEventListener('click', () => {
    if (typeof window.setLang === 'function') window.setLang('en', true);
  });
  $('sfSignOutButton')?.addEventListener('click', async () => {
    if (!client) return;
    setBusy(true);
    try { await client.auth.signOut({ scope: 'local' }); }
    finally {
      currentSession = null;
      currentUser = null;
      recoveryPending = false;
      clearPrivatePageState();
      setMode('login');
      closeAuthModal(false);
      setBackgroundPausedForAuth(false);
      syncAuthControls();
      setBusy(false);
    }
  });
  form.addEventListener('submit', handleSubmit);

  window.StyleSenseAuth = Object.freeze({
    getAccessToken: async function () {
      if (!client) return null;
      const { data, error } = await client.auth.getSession();
      return !error && data && data.session ? data.session.access_token : null;
    },
    getUserId: function () { return currentUser && currentUser.id || null; },
    isAuthenticated: function () { return Boolean(currentSession && currentUser); },
    getSupabaseConfig: function () { return { url: SUPABASE_URL, publishableKey: SUPABASE_PUBLISHABLE_KEY }; },
    openLogin: function () { return openAuthModal('login'); },
    openSignup: function () { return openAuthModal('signup'); },
    requireLogin: function (message, nextMode) {
      if (currentSession && currentUser && !message) return true;
      const hadSession = Boolean(currentSession || currentUser);
      if (hadSession) {
        currentSession = null;
        currentUser = null;
        clearPrivatePageState();
        syncAuthControls();
      }
      recoveryPending = false;
      openAuthModal(nextMode || (message || hadSession ? 'login' : 'signup'), message);
      if (hadSession && client) client.auth.signOut({ scope: 'local' }).catch(function () {});
      return false;
    },
  });

  renderMode();
  if (!window.supabase || typeof window.supabase.createClient !== 'function') {
    setStatus(tr('Не загрузилась библиотека авторизации. Проверьте подключение к интернету.', 'The authentication library did not load. Check your internet connection.'), 'error');
    setBusy(true);
    return;
  }

  try {
    client = window.supabase.createClient(SUPABASE_URL, SUPABASE_PUBLISHABLE_KEY, {
      auth: {
        autoRefreshToken: true,
        persistSession: true,
        detectSessionInUrl: true,
        flowType: 'pkce',
      },
    });
    client.auth.onAuthStateChange((event, session) => {
      if (event === 'PASSWORD_RECOVERY') {
        currentSession = session;
        recoveryPending = true;
        mode = 'recovery';
        openAuthModal('recovery');
        renderMode();
        setStatus(tr('Задайте новый пароль для аккаунта.', 'Choose a new password for your account.'), 'info');
        return;
      }
      if (event === 'SIGNED_OUT') {
        currentSession = null;
        currentUser = null;
        recoveryPending = false;
        clearPrivatePageState();
        setMode('login');
        syncAuthControls();
        return;
      }
      if (session && session.user && (event === 'SIGNED_IN' || event === 'TOKEN_REFRESHED' || event === 'USER_UPDATED')) {
        if (session.user.email_confirmed_at || session.user.confirmed_at) unlock(session, session.user);
      }
    });
  } catch (_) {
    setStatus(tr('Не удалось запустить авторизацию. Обновите страницу.', 'Could not initialize authentication. Refresh the page.'), 'error');
    setBusy(true);
    return;
  }

  (async function restoreSession() {
    try {
      const { data, error } = await client.auth.getSession();
      if (error) throw error;
      const session = data && data.session;
      if (!session) {
        currentSession = null;
        currentUser = null;
        setMode('login');
        syncAuthControls();
        return;
      }
      const { data: userData, error: userError } = await client.auth.getUser(session.access_token);
      if (userError || !userData || !userData.user) throw userError || new Error('invalid session');
      const user = userData.user;
      if (!(user.email_confirmed_at || user.confirmed_at)) {
        await client.auth.signOut({ scope: 'local' });
        currentSession = null;
        currentUser = null;
        setMode('login');
        syncAuthControls();
        return;
      }
      unlock(session, user);
    } catch (_) {
      currentSession = null;
      currentUser = null;
      setMode('login');
      syncAuthControls();
    }
  })();
})();
