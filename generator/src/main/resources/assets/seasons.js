'use strict';

/*
 * Сезонные темы: выбор оформления в шапке и украшения на полях.
 *
 * Начальную тему уже поставил крошечный скрипт в <head> (до отрисовки, чтобы не было «мигания»).
 * Здесь — всё остальное:
 *   - значок сезона в углу шапки; по щелчку — «Авто / Зима / Весна / Лето / Осень»;
 *     выбор запоминается в localStorage, «Авто» — тема по реальной дате (северное полушарие);
 *   - украшения: снег, лепестки, листья; летом днём — солнце с лучами, вечером — светлячки.
 *
 * Для показа тем можно открыть страницу с ?tema=winter (spring, summer, autumn) — тогда тема
 * берётся из адреса и в браузере не запоминается.
 */
(function () {
  const KEY = 'eretreya-season';
  const SEASONS = ['winter', 'spring', 'summer', 'autumn'];
  const ICONS = { winter: '❄', spring: '✿', summer: '☀', autumn: '❦' };
  const NAMES = { winter: 'зима', spring: 'весна', summer: 'лето', autumn: 'осень' };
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
  const stored = load();
  let choice = SEASONS.includes(fromUrl) ? fromUrl : (SEASONS.includes(stored) ? stored : 'auto');

  const picker = document.querySelector('.season-picker');

  function apply() {
    const season = choice === 'auto' ? bySeasonDate() : choice;
    html.dataset.season = season;
    if (picker) {
      picker.querySelector('.season-icon').textContent = ICONS[season];
      picker.querySelector('summary').setAttribute('aria-label',
        `Оформление: ${NAMES[season]}${choice === 'auto' ? ' (по дате)' : ''}. Сменить`);
      picker.querySelectorAll('button[data-season]').forEach((b) => {
        b.setAttribute('aria-pressed', String(b.dataset.season === choice));
      });
    }
    decorate(season);
  }

  // ---------- выбор оформления ----------
  if (picker) {
    picker.hidden = false; // без JavaScript выбор бесполезен, поэтому он скрыт в разметке
    picker.addEventListener('click', (e) => {
      const button = e.target.closest('button[data-season]');
      if (!button) return;
      choice = button.dataset.season;
      save(choice === 'auto' ? null : choice);
      apply();
      picker.open = false;
    });
  }

  // ---------- украшения ----------
  let layer = null;
  const rnd = (a, b) => a + Math.random() * (b - a);

  /** Падающие или парящие частицы: у каждой свои место, размер, скорость и снос ветром. */
  function particles(kind, count, sizes, speeds) {
    for (let i = 0; i < count; i++) {
      const item = document.createElement('i');
      item.style.setProperty('--x', `${rnd(-5, 100).toFixed(1)}vw`);
      item.style.setProperty('--y', `${rnd(5, 90).toFixed(1)}vh`);
      item.style.setProperty('--size', `${rnd(sizes[0], sizes[1]).toFixed(1)}px`);
      item.style.setProperty('--dur', `${rnd(speeds[0], speeds[1]).toFixed(1)}s`);
      item.style.setProperty('--delay', `${(-rnd(0, speeds[1])).toFixed(1)}s`); // отрицательная задержка: сразу «в пути»
      item.style.setProperty('--drift', `${rnd(-15, 15).toFixed(1)}vw`);
      item.style.setProperty('--sway', `${rnd(15, 45).toFixed(0)}px`);
      layer.appendChild(item);
    }
  }

  /** Летнее солнце: мягкий диск в углу и медленно вращающиеся лучи. */
  function sun() {
    const el = document.createElement('div');
    el.className = 'decor-sun';
    el.innerHTML = '<span class="rays"></span><span class="rays rays-slow"></span><span class="disc"></span>';
    layer.appendChild(el);
  }

  function decorate(season) {
    if (layer) layer.remove();
    layer = null;
    if (reducedMotion) return;

    const hour = new Date().getHours();
    const evening = hour >= 19 || hour < 5;
    const kind = { winter: 'snow', spring: 'petal', autumn: 'leaf', summer: evening ? 'firefly' : 'day' }[season];
    // (не «sun»: класс слоя decor-sun совпал бы с классом самого солнца, и стили солнца достались бы слою)

    layer = document.createElement('div');
    layer.className = `decor decor-${kind}`;
    layer.setAttribute('aria-hidden', 'true');
    // На узком экране частиц меньше: и места меньше, и батарею телефона бережём
    const scale = window.innerWidth < 640 ? 0.5 : 1;
    switch (kind) {
      case 'snow': particles(kind, Math.round(45 * scale), [4, 11], [12, 26]); break;
      case 'petal': particles(kind, Math.round(32 * scale), [10, 18], [10, 20]); break;
      case 'leaf': particles(kind, Math.round(30 * scale), [14, 26], [9, 18]); break;
      case 'firefly': particles(kind, Math.round(24 * scale), [3, 6], [3, 7]); break;
      case 'day': sun(); break;
    }
    document.body.prepend(layer);
  }

  apply();
})();
