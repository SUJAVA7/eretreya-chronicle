'use strict';

/*
 * Форма «Предложить запись».
 *
 * Сервер заявок живёт на бесплатном Render и засыпает после 15 минут тишины; просыпается он
 * 30–60 секунд. Поэтому, как только страница открылась, мы его «будим» (GET /api/ping), а пока он
 * просыпается, показываем «Летописец просыпается…». Обычно к тому моменту, как игрок допишет
 * историю, сервер уже готов.
 */
(function () {
  const form = document.querySelector('form.propose');
  if (!form) return;

  const api = form.dataset.api;
  const status = form.querySelector('.propose-status');
  const button = form.querySelector('button[type=submit]');
  const startedAt = Date.now(); // сервер сверит: слишком быстро заполняют только боты
  let awake = false;

  function say(text, kind) {
    status.textContent = text;
    status.className = `propose-status ${kind || ''}`;
  }

  /** Будим сервер; если он ещё спит — пробуем снова, до двух минут. */
  async function wake() {
    const deadline = Date.now() + 120_000;
    while (Date.now() < deadline) {
      try {
        const r = await fetch(`${api}/api/ping`, { cache: 'no-store' });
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
      const r = await fetch(`${api}/api/zayavki`, {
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
      } else {
        say(answer.message || `Что-то пошло не так (${r.status}). Попробуй ещё раз позже.`, 'err');
      }
    } catch {
      say('Не получилось связаться с летописцем. Проверь интернет и попробуй ещё раз.', 'err');
    } finally {
      button.disabled = false;
    }
  });

  wake();
})();
