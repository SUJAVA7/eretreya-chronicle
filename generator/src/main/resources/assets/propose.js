'use strict';

/*
 * Форма «Предложить запись».
 *
 * Заявки принимаются только от вошедших (GitHub, Discord или Google; вход — assets/account.js). Не вошёл — вместо формы
 * приглашение войти; вошёл — форма, а имя в игре заранее подставлено из логина (его можно поменять).
 *
 * Сервер заявок живёт на бесплатном Render и засыпает после 15 минут тишины; просыпается он
 * 30–60 секунд. Поэтому, как только страница открылась, мы его «будим» (GET /api/ping), а пока он
 * просыпается, показываем «Летописец просыпается…». Обычно к тому моменту, как игрок допишет
 * историю, сервер уже готов.
 */
(function () {
  const form = document.querySelector('form.propose');
  const account = window.eretreyaAccount;
  if (!form || !account) return;

  const loginBox = document.querySelector('.login-needed');
  const loginButton = loginBox.querySelector('.login-button');
  const status = form.querySelector('.propose-status');
  const button = form.querySelector('button[type=submit]');
  const startedAt = Date.now(); // сервер сверит: слишком быстро заполняют только боты
  let awake = false;

  function say(text, kind) {
    status.textContent = text;
    status.className = `propose-status ${kind || ''}`;
  }

  // Черновик: если вход устарел посреди работы, текст сохраняем в sessionStorage — после входа
  // через сервер страница откроется заново, и форма заполнится из черновика
  const DRAFT = 'eretreya-chernovik';
  const FIELDS = ['playerName', 'characterName', 'title', 'epoch', 'year', 'whatHappened', 'contemporaries'];

  function saveDraft() {
    try {
      sessionStorage.setItem(DRAFT, JSON.stringify(Object.fromEntries(FIELDS.map((f) => [f, form.elements[f].value]))));
    } catch {
      /* без sessionStorage просто не сохраним */
    }
  }

  function restoreDraft() {
    try {
      const draft = JSON.parse(sessionStorage.getItem(DRAFT));
      sessionStorage.removeItem(DRAFT);
      if (draft) FIELDS.forEach((f) => { if (draft[f]) form.elements[f].value = draft[f]; });
    } catch {
      /* нет черновика — нечего восстанавливать */
    }
  }

  /** Форма — вошедшим, приглашение войти — остальным. */
  function showForAccount() {
    const who = account.get();
    loginBox.hidden = !!who;
    form.hidden = !who;
    loginButton.href = account.loginUrl();
    if (who) {
      restoreDraft();
      form.querySelector('.propose-login').textContent = account.nameOf(who);
      // Логина нет (Google) — «вошёл через Google», а не «вошёл как Google»
      form.querySelector('.propose-how').textContent = who.login ? 'как' : 'через';
      // Подставляем логин или ник как имя в игре (его можно исправить). У Google логина нет — поле пустое.
      if (!form.elements.playerName.value && who.login) form.elements.playerName.value = who.login;
    }
  }

  /** Будим сервер; если он ещё спит — пробуем снова, до двух минут. */
  async function wake() {
    const deadline = Date.now() + 120_000;
    while (Date.now() < deadline) {
      try {
        const r = await fetch(`${account.server}/api/ping`, { cache: 'no-store' });
        if (r.ok) {
          awake = true;
          say('Летописец готов слушать.', 'ok');
          return;
        }
      } catch {
        /* сервер ещё спит — подождём */
      }
      await new Promise((res) => setTimeout(res, 5000));
    }
    say('Летописец не отвечает. Попробуй отправить позже — текст никуда не денется, пока страница открыта.', 'err');
  }

  function showErrors(errors) {
    form.querySelectorAll('.field-error').forEach((el) => { el.textContent = errors[el.dataset.for] || ''; });
    const first = Object.keys(errors)[0];
    if (first) form.elements[first]?.focus();
  }

  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    showErrors({});
    const value = (name) => form.elements[name].value.trim();
    const year = value('year');
    const body = {
      playerName: value('playerName'),
      characterName: value('characterName') || null,
      title: value('title'),
      epoch: value('epoch') || null,
      year: year === '' ? null : Number(year),
      whatHappened: value('whatHappened'),
      contemporaries: value('contemporaries') || null,
      website: form.elements.website.value,
      startedAt,
    };

    // Простая проверка до отправки — чтобы не гонять заведомо пустую форму на сервер
    const missing = {};
    if (!body.playerName) missing.playerName = 'Как тебя зовут в игре?';
    if (!body.title) missing.title = 'Назови событие';
    if (!body.whatHappened) missing.whatHappened = 'Расскажи, что произошло';
    if (Object.keys(missing).length) {
      showErrors(missing);
      return;
    }

    button.disabled = true;
    say(awake ? 'Отправляем…' : 'Летописец просыпается, отправим, как только он будет готов…');
    try {
      const r = await account.api('/api/zayavki', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(body),
      });
      const answer = await r.json().catch(() => ({}));
      if (r.status === 201) {
        form.reset();
        say(answer.message || 'Заявка принята.', 'ok');
        form.querySelectorAll('label, .propose-row, button').forEach((el) => { el.hidden = true; });
      } else if (r.status === 400) {
        showErrors(answer.errors || {});
        say(answer.message || 'Проверь поля формы.', 'err');
      } else if (r.status === 401) {
        // Пропуск истёк (account.js его уже забыл). Текст — в черновик, он вернётся после входа
        saveDraft();
        say('Вход устарел. Войди ещё раз — написанное вернётся в форму.', 'err');
      } else {
        say(answer.message || `Что-то пошло не так (${r.status}). Попробуй ещё раз позже.`, 'err');
      }
    } catch {
      say('Не получилось связаться с летописцем. Проверь интернет и попробуй ещё раз.', 'err');
    } finally {
      button.disabled = false;
    }
  });

  // Вошёл — форма. Вышел (или пропуск истёк) — показываем «Войти», но форму с текстом не прячем
  document.addEventListener('eretreya:account', (e) => {
    if (e.detail) {
      showForAccount();
    } else {
      loginBox.hidden = false;
      loginButton.href = account.loginUrl();
    }
  });
  loginButton.addEventListener('click', saveDraft); // уходим на вход — написанное не должно пропасть
  account.ready.then(showForAccount);
  wake();
})();
