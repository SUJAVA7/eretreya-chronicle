'use strict';

/*
 * Вход на сайте летописи: через GitHub, Discord или Google.
 *
 * Сайт статический, вход живёт на сервере заявок. Как это работает:
 *   1. «Войти» ведёт на сервер: /vhod?nazad=<эта страница>. Там человек выбирает службу, сервер отправляет туда.
 *   2. После входа сервер возвращает сюда же с одноразовым кодом: …страница.html#kod=…
 *   3. Мы сразу убираем код из адреса и меняем его на пропуск (POST /api/vhod).
 *   4. Пропуск (JWT) лежит в localStorage и прикладывается к запросам: Authorization: Bearer …
 *
 * Пропуск — это не пароль: в нём только служба, номер аккаунта, логин или ник и срок действия, подписанные сервером.
 * «Выйти» просто забывает его в этом браузере.
 *
 * Другие скрипты (форма, «Мои заявки») берут отсюда window.eretreyaAccount:
 *   get()        — кто вошёл: {login, provider, master, token, expiresAt} или null;
 *   nameOf(a)    — как назвать вошедшего: логин или ник, а у Google (логина нет) — «Google»;
 *   loginUrl()   — куда вести кнопку «Войти»;
 *   api(path, options) — fetch к серверу с пропуском; на 401 забывает пропуск;
 *   ready        — Promise: дождаться, пока закончится обмен кода (если он был).
 * Об изменениях (вошёл, вышел) скрипт сообщает событием «eretreya:account» на document.
 */
(function () {
  const box = document.querySelector('.account');
  if (!box) return;

  const server = box.dataset.server;
  const KEY = 'eretreya-vhod';
  let memory = null; // если localStorage недоступен (приватный режим), помним хотя бы до перехода на другую страницу

  function load() {
    let account = memory;
    try {
      account = JSON.parse(localStorage.getItem(KEY)) || memory;
    } catch {
      /* localStorage недоступен — остаётся то, что в памяти */
    }
    // Просроченный пропуск сервер всё равно не примет — считаем, что не вошёл
    return account && new Date(account.expiresAt) > new Date() ? account : null;
  }

  function save(account) {
    memory = account;
    try {
      if (account) localStorage.setItem(KEY, JSON.stringify(account));
      else localStorage.removeItem(KEY);
    } catch {
      /* не страшно */
    }
    show();
    document.dispatchEvent(new CustomEvent('eretreya:account', { detail: account }));
  }

  const PROVIDERS = { github: 'GitHub', discord: 'Discord', google: 'Google' };

  /** Как назвать вошедшего в шапке и в форме. Имени у Google мы не просим — пишем название службы. */
  function nameOf(account) {
    return account.login || PROVIDERS[account.provider] || 'игрок';
  }

  function loginUrl() {
    const back = location.href.split('#')[0];
    return `${server}/vhod?nazad=${encodeURIComponent(back)}`;
  }

  async function api(path, options = {}) {
    const account = load();
    const headers = { ...(options.headers || {}) };
    if (account) headers.Authorization = `Bearer ${account.token}`;
    const response = await fetch(`${server}${path}`, { ...options, headers });
    if (response.status === 401 && account) save(null); // пропуск больше не действует (истёк или сменили ключ)
    return response;
  }

  // ----- шапка -----
  const login = box.querySelector('.account-login');
  const menu = box.querySelector('.account-menu');
  const name = box.querySelector('.account-name');
  const master = box.querySelector('.account-master');

  function show() {
    const account = load();
    box.hidden = false;
    login.hidden = !!account;
    login.href = loginUrl();
    menu.hidden = !account;
    if (account) {
      name.textContent = nameOf(account);
      master.hidden = !account.master;
    } else {
      menu.open = false;
    }
  }

  box.querySelector('.account-logout').addEventListener('click', () => save(null));

  // Вошли или вышли в другой вкладке — обновляем и эту
  window.addEventListener('storage', (e) => { if (e.key === KEY) show(); });

  // ----- возвращение с сервера после входа -----
  async function exchange(code) {
    login.textContent = 'Входим…';
    try {
      const r = await fetch(`${server}/api/vhod`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ kod: code }),
      });
      if (r.ok) {
        const a = await r.json();
        save({ login: a.login, provider: a.provider, master: a.master, token: a.token, expiresAt: a.expiresAt });
      }
    } catch {
      /* сервер не ответил — останемся невошедшими, кнопка «Войти» на месте */
    } finally {
      login.innerHTML = 'Войти<span class="account-login-long"> в летопись</span>';
      show();
    }
  }

  let ready = Promise.resolve();
  const hash = location.hash;
  if (hash.startsWith('#kod=') || hash === '#vhod=otmenen') {
    // Убираем код из адреса сразу: он одноразовый, но в истории и в «поделиться ссылкой» ему не место
    history.replaceState(null, '', location.pathname + location.search);
    if (hash.startsWith('#kod=')) ready = exchange(decodeURIComponent(hash.slice(5)));
  }

  window.eretreyaAccount = { get: load, nameOf, loginUrl, api, server, ready };
  show();
})();
