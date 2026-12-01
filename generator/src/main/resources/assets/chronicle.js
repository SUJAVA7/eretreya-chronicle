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
 *
 * Компьютер: группы («Летопись», «Мир») — элементы <details>, раскрываются сами, без нашего кода.
 * Здесь только удобства: открыта одна группа за раз, закрыть щелчком мимо или клавишей Esc.
 *
 * Телефон: меню — панель, выезжающая слева по кнопке ☰ (вид — в style.css). Открываем и закрываем
 * классом nav-open на шапке; пока панель открыта, страница под ней не прокручивается, а фокус
 * (для работы с клавиатуры и экранных читалок) живёт внутри панели.
 */
(function () {
  const header = document.querySelector('.site-header');
  if (!header) return;
  const phone = window.matchMedia('(max-width: 40rem)');
  const groups = [...header.querySelectorAll('.nav-group')];
  const picker = header.querySelector('.season-picker');
  const toggle = header.querySelector('.nav-toggle');
  const backdrop = header.querySelector('.nav-backdrop');
  const nav = header.querySelector('.site-nav');
  const closeButton = header.querySelector('.drawer-close');

  // ----- компьютер: выпадающие группы -----
  const dropdowns = [...groups, picker].filter(Boolean);
  dropdowns.forEach((d) => d.addEventListener('toggle', () => {
    if (d.open && !phone.matches) dropdowns.filter((o) => o !== d).forEach((o) => { o.open = false; });
  }));
  document.addEventListener('click', (e) => {
    if (phone.matches) return;
    dropdowns.forEach((d) => { if (d.open && !d.contains(e.target)) d.open = false; });
  });

  // ----- телефон: выезжающая панель -----
  function openDrawer() {
    header.classList.add('nav-open');
    toggle.setAttribute('aria-expanded', 'true');
    groups.forEach((g) => { g.open = true; }); // в панели группы — сразу раскрытые списки
    document.body.style.overflow = 'hidden';  // страница под панелью не прокручивается
    closeButton.focus();
  }

  function closeDrawer() {
    if (!header.classList.contains('nav-open')) return;
    header.classList.remove('nav-open');
    toggle.setAttribute('aria-expanded', 'false');
    document.body.style.overflow = '';
    toggle.focus();
  }

  toggle.hidden = false;
  backdrop.hidden = false;
  toggle.addEventListener('click', openDrawer);
  closeButton.addEventListener('click', closeDrawer);
  backdrop.addEventListener('click', closeDrawer);
  // Выбрали раздел — панель закрывается (страница всё равно сменится, но так не мигает)
  nav.addEventListener('click', (e) => { if (e.target.closest('a') && phone.matches) closeDrawer(); });

  // Повернули телефон или растянули окно до «компьютерной» ширины — панель закрываем, группы сворачиваем
  phone.addEventListener('change', () => {
    closeDrawer();
    groups.forEach((g) => { g.open = false; });
  });

  document.addEventListener('keydown', (e) => {
    if (e.key !== 'Escape') return;
    if (header.classList.contains('nav-open')) {
      closeDrawer();
      return;
    }
    dropdowns.forEach((d) => {
      if (d.open) {
        d.open = false;
        d.querySelector('summary').focus();
      }
    });
  });
})();
