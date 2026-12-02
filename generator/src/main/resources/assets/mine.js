'use strict';

/*
 * «Мои заявки»: список заявок вошедшего игрока с решением мастера (GET /api/moi-zayavki).
 * Вход — assets/account.js. Текст заявок приходит с сервера и вставляется только через textContent:
 * HTML из чужого текста в страницу не попадёт.
 */
(function () {
  const section = document.querySelector('section.mine');
  const account = window.eretreyaAccount;
  if (!section || !account) return;

  const loginBox = document.querySelector('.login-needed');
  const list = section.querySelector('.mine-list');
  const status = section.querySelector('.propose-status');
  const dateFormat = new Intl.DateTimeFormat('ru', { day: 'numeric', month: 'long', year: 'numeric' });

  function say(text, kind) {
    status.hidden = !text;
    status.textContent = text || '';
    status.className = `propose-status ${kind || ''}`;
  }

  /** Маленький помощник: элемент с классом и текстом. */
  function make(tag, className, text) {
    const el = document.createElement(tag);
    if (className) el.className = className;
    if (text != null) el.textContent = text;
    return el;
  }

  function render(items) {
    list.replaceChildren();
    if (!items.length) {
      say('Заявок пока нет. Самое время рассказать летописцу, что было в игре.');
      return;
    }
    say('');
    for (const s of items) {
      const li = make('li', `mine-item mine-${s.status.toLowerCase()}`);
      const head = make('p', 'mine-head');
      head.append(make('span', 'mine-badge', s.statusLabel), ' ', make('strong', null, s.title));
      li.append(head);

      let when = `Отправлено ${dateFormat.format(new Date(s.createdAt))}`;
      if (s.reviewedAt) when += ` · решено ${dateFormat.format(new Date(s.reviewedAt))}`;
      li.append(make('p', 'mine-when', when));

      if (s.status === 'APPROVED') {
        li.append(make('p', 'mine-note', s.inVault
          ? 'Записано в летопись. На сайте появится через несколько минут — после пересборки.'
          : 'Одобрено. Мастер скоро внесёт запись в летопись.'));
      } else if (s.status === 'PENDING') {
        li.append(make('p', 'mine-note', 'Ждёт мастера.'));
      }
      if (s.comment) {
        const comment = make('blockquote', 'mine-comment');
        comment.append(make('span', 'mine-comment-label', 'Мастер: '), s.comment);
        li.append(comment);
      }
      list.append(li);
    }
  }

  /** Загрузить список. Сервер может спать — тогда пробуем ещё, до двух минут. */
  async function loadList() {
    say('Летописец просыпается…');
    const deadline = Date.now() + 120_000;
    while (Date.now() < deadline) {
      try {
        const r = await account.api('/api/moi-zayavki', { cache: 'no-store' });
        if (r.status === 401) return; // пропуск истёк — account.js сообщит, покажем «Войти»
        if (r.ok) {
          render(await r.json());
          return;
        }
      } catch {
        /* сервер ещё спит */
      }
      await new Promise((res) => setTimeout(res, 5000));
    }
    say('Летописец не отвечает. Попробуй открыть страницу позже.', 'err');
  }

  function showForAccount() {
    const who = account.get();
    loginBox.hidden = !!who;
    section.hidden = !who;
    loginBox.querySelector('.login-button').href = account.loginUrl();
    if (who) loadList();
    else list.replaceChildren();
  }

  document.addEventListener('eretreya:account', showForAccount);
  account.ready.then(showForAccount);
})();
