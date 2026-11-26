'use strict';

/*
 * Сезонные темы: переключатель в шапке и украшения на полях.
 *
 * Начальную тему уже поставил крошечный скрипт в <head> (до отрисовки, чтобы не было «мигания»).
 * Здесь — всё остальное:
 *   - переключатель «Авто / Зима / Весна / Лето / Осень»; выбор запоминается в localStorage;
 *   - «Авто» — тема по реальной дате (северное полушарие);
 *   - украшения: снег, лепестки, блики (летом днём) или светлячки (летом вечером), листья.
 *
 * Для показа тем можно открыть страницу с ?tema=winter (spring, summer, autumn) — тогда тема
 * берётся из адреса и в браузере не запоминается.
 */
(function () {
  const KEY = 'eretreya-season';
  const SEASONS = ['winter', 'spring', 'summer', 'autumn'];
  const html = document.documentElement;
  const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;

  // localStorage может быть недоступен (приватный режим, запрет cookies) — тогда просто не запоминаем
  function load() {
    try {
      return localStorage.getItem(KEY);
    } catch {
      return null;
    }
  }

  function save(value) {
    try {
      if (value) localStorage.setItem(KEY, value);
      else localStorage.removeItem(KEY);
    } catch {
      /* ничего: выбор просто не переживёт перезагрузку */
    }
  }

  /** Сезон по дате: декабрь–февраль зима, март–май весна, июнь–август лето, сентябрь–ноябрь осень. */
  function bySeasonDate(date = new Date()) {
    const m = date.getMonth(); // 0 — январь
    if (m === 11 || m <= 1) return 'winter';
    if (m <= 4) return 'spring';
    if (m <= 7) return 'summer';
    return 'autumn';
  }

  const fromUrl = new URLSearchParams(location.search).get('tema');
  let choice = SEASONS.includes(fromUrl) ? fromUrl : (SEASONS.includes(load()) ? load() : 'auto');

  function apply() {
    const season = choice === 'auto' ? bySeasonDate() : choice;
    html.dataset.season = season;
    document.querySelectorAll('.season-switch button').forEach((b) => {
      b.setAttribute('aria-pressed', String(b.dataset.season === choice));
    });
    decorate(season);
  }

  // ---------- переключатель ----------
  const sw = document.querySelector('.season-switch');
  if (sw) {
    sw.hidden = false; // без JavaScript переключатель бесполезен, поэтому он скрыт в разметке
    sw.addEventListener('click', (e) => {
      const button = e.target.closest('button');
      if (!button) return;
      choice = button.dataset.season;
      save(choice === 'auto' ? null : choice);
      apply();
    });
  }

  // ---------- украшения ----------
  let layer = null;

  function decorate(season) {
    if (layer) layer.remove();
    layer = null;
    if (reducedMotion) return;

    const hour = new Date().getHours();
    const evening = hour >= 19 || hour < 5;
    const kind = {
      winter: 'snow', spring: 'petal', autumn: 'leaf', summer: evening ? 'firefly' : 'glint',
    }[season];

    layer = document.createElement('div');
    layer.className = `decor decor-${kind}`;
    layer.setAttribute('aria-hidden', 'true');
    const count = kind === 'glint' ? 10 : 16;
    for (let i = 0; i < count; i++) {
      const item = document.createElement('i');
      // У каждой снежинки свои место, размер, скорость и снос ветром — иначе выглядит как узор
      const rnd = (a, b) => a + Math.random() * (b - a);
      const size = { snow: rnd(3, 7), petal: rnd(8, 13), leaf: rnd(10, 16), glint: rnd(40, 110), firefly: rnd(3, 5) }[kind];
      item.style.setProperty('--x', `${rnd(0, 100).toFixed(1)}vw`);
      item.style.setProperty('--y', `${rnd(5, 90).toFixed(1)}vh`);
      item.style.setProperty('--size', `${size.toFixed(1)}px`);
      item.style.setProperty('--dur', `${rnd(kind === 'snow' ? 14 : 9, kind === 'snow' ? 26 : 18).toFixed(1)}s`);
      item.style.setProperty('--delay', `${(-rnd(0, 20)).toFixed(1)}s`); // отрицательная задержка: сразу «в пути»
      item.style.setProperty('--drift', `${rnd(-12, 12).toFixed(1)}vw`);
      layer.appendChild(item);
    }
    document.body.prepend(layer);
  }

  apply();
})();
