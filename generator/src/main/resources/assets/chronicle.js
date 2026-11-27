'use strict';

/*
 * Фильтры и поиск для списков (хронология, творчество).
 *
 * Без JavaScript всё просто показано целиком, а форма фильтров спрятана (атрибут hidden),
 * поэтому сайт читается и с выключенными скриптами.
 *
 * Каждый элемент списка (.filterable) несёт:
 *   data-f    — JSON вида {"place": ["Целест"], "person": ["Отец", "Волариус"]}
 *   data-text — текст для поиска в нижнем регистре
 * Группа (.filter-group: эпоха, год) прячется, если в ней не осталось видимых элементов.
 */
document.querySelectorAll('form.filters').forEach((form) => {
  const scope = document.querySelector(form.dataset.target);
  if (!scope) return;

  const items = [...scope.querySelectorAll('.filterable')];
  const data = new Map(items.map((el) => [el, parseFilters(el)]));
  const selects = [...form.querySelectorAll('select[data-key]')];
  const search = form.querySelector('input[data-search]');
  const counter = form.querySelector('.filters-count');

  form.hidden = false;

  function apply() {
    const query = normalize(search ? search.value : '');
    let shown = 0;
    for (const el of items) {
      const values = data.get(el);
      const matchesSelects = selects.every(
        (s) => !s.value || (values[s.dataset.key] || []).includes(s.value)
      );
      const matchesSearch = !query || (el.dataset.text || '').includes(query);
      el.hidden = !(matchesSelects && matchesSearch);
      if (!el.hidden) shown++;
    }
    scope.querySelectorAll('.filter-group').forEach((group) => {
      group.hidden = !group.querySelector('.filterable:not([hidden])');
    });
    counter.textContent = shown === items.length ? '' : `Показано ${shown} из ${items.length}`;
  }

  form.addEventListener('input', apply);
  form.addEventListener('submit', (e) => e.preventDefault());
});

function parseFilters(el) {
  try {
    return JSON.parse(el.dataset.f || '{}');
  } catch {
    return {};
  }
}

/** Как в генераторе: нижний регистр и «ё» → «е». */
function normalize(text) {
  return text.trim().toLowerCase().replaceAll('ё', 'е');
}

/*
 * Меню в шапке.
 * Группы («Летопись», «Мир») — элементы <details>: раскрываются сами, без нашего кода.
 * Здесь только удобства: открыта одна группа за раз, закрыть щелчком мимо или клавишей Esc,
 * а на телефоне меню прячется за кнопку «Меню».
 */
(function () {
  const header = document.querySelector('.site-header');
  if (!header) return;
  const menus = [...header.querySelectorAll('details')];

  menus.forEach((d) => d.addEventListener('toggle', () => {
    if (d.open) menus.filter((other) => other !== d).forEach((other) => { other.open = false; });
  }));
  document.addEventListener('click', (e) => {
    menus.forEach((d) => { if (d.open && !d.contains(e.target)) d.open = false; });
  });
  document.addEventListener('keydown', (e) => {
    if (e.key !== 'Escape') return;
    menus.forEach((d) => {
      if (d.open) {
        d.open = false;
        d.querySelector('summary').focus();
      }
    });
  });

  const toggle = header.querySelector('.nav-toggle');
  toggle.hidden = false;
  toggle.addEventListener('click', () => {
    const open = header.classList.toggle('nav-open');
    toggle.setAttribute('aria-expanded', String(open));
  });
})();
