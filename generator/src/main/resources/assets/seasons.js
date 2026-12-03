'use strict';

/*
 * Сезонные темы: выбор оформления в шапке и украшения на полях.
 *
 * Начальную тему уже поставил крошечный скрипт в <head> (до отрисовки, чтобы не было «мигания»).
 * Здесь — всё остальное:
 *   - значок сезона в углу шапки; по щелчку — «Авто / Зима / Весна / Лето / Осень»;
 *     выбор запоминается в localStorage, «Авто» — тема по реальной дате (северное полушарие);
 *   - украшения по сезону И времени суток (день, вечер, ночь) — см. таблицу SCENES ниже;
 *     вечером и ночью поля страницы — тёмное небо (seasons.css).
 *
 * Для показа тем можно открыть страницу с ?tema=winter (spring, summer, autumn) и ?vremya=den|vecher|noch —
 * тогда тема и время берутся из адреса и в браузере не запоминаются.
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
    }
    // Кнопки сезонов есть в двух местах: значок в углу (компьютер) и низ панели меню (телефон)
    document.querySelectorAll('button[data-season]').forEach((b) => {
      b.setAttribute('aria-pressed', String(b.dataset.season === choice));
    });
    // Земля внизу страницы — даже при «меньше движения»: она неподвижна, только трава не качается
    scenery.ground(season);
    decorate(season);
  }

  // ---------- выбор оформления ----------
  // Без JavaScript выбор бесполезен, поэтому в разметке он скрыт
  if (picker) picker.hidden = false;
  const drawerSeasons = document.querySelector('.drawer-seasons');
  if (drawerSeasons) drawerSeasons.hidden = false;

  document.addEventListener('click', (e) => {
    const button = e.target.closest('button[data-season]');
    if (!button) return;
    choice = button.dataset.season;
    save(choice === 'auto' ? null : choice);
    apply();
    if (picker) picker.open = false;
  });

  // ---------- время суток ----------
  // Начальное время уже поставил скрипт в <head>. Раз в 5 минут сверяемся с часами:
  // если вкладка открыта с обеда, к вечеру небо потемнеет само. (?vremya=… в адресе — время зафиксировано.)
  const fixedTime = new URLSearchParams(location.search).get('vremya');

  function timeByClock(date = new Date()) {
    const h = date.getHours();
    if (h >= 7 && h < 18) return 'day';
    if (h >= 18 && h < 22) return 'evening';
    return 'night';
  }

  if (!fixedTime) {
    setInterval(() => {
      const now = timeByClock();
      if (now !== html.dataset.time) {
        html.dataset.time = now;
        apply();
      }
    }, 5 * 60 * 1000);
  }

  // ---------- украшения ----------
  // Сложные украшения (бабочки, клумбы, земля) — в assets/scenery.js; он подключён раньше этого файла
  const scenery = window.eretreyaScenery;
  let layer = null;
  const rnd = (a, b) => a + Math.random() * (b - a);
  const pick = (list) => list[Math.floor(Math.random() * list.length)];

  /**
   * Частицы: у каждой свои место, размер, скорость и снос ветром, иначе выглядит как узор.
   * Все числа — диапазоны [от, до]; конкретное значение у каждой частицы своё, случайное.
   *
   * @param cls    CSS-классы частицы, например 'fall snow' или 'star'
   * @param count  сколько штук
   * @param o      size, dur (секунды), drift (vw), sway (px), x/y (vw/vh), extra() — доп. класс для каждой
   */
  function particles(cls, count, o) {
    for (let i = 0; i < count; i++) {
      const item = document.createElement('i');
      item.className = o.extra ? `${cls} ${o.extra()}` : cls;
      const x = o.x || [-5, 100];
      const y = o.y || [5, 90];
      const dur = rnd(o.dur[0], o.dur[1]);
      item.style.setProperty('--x', `${rnd(x[0], x[1]).toFixed(1)}vw`);
      item.style.setProperty('--y', `${rnd(y[0], y[1]).toFixed(1)}vh`);
      item.style.setProperty('--size', `${rnd(o.size[0], o.size[1]).toFixed(1)}px`);
      item.style.setProperty('--dur', `${dur.toFixed(2)}s`);
      item.style.setProperty('--delay', `${(-rnd(0, o.dur[1])).toFixed(2)}s`); // отрицательная задержка: сразу «в пути»
      const drift = o.drift || [-15, 15];
      item.style.setProperty('--drift', `${rnd(drift[0], drift[1]).toFixed(1)}vw`);
      const sway = o.sway || [15, 45];
      item.style.setProperty('--sway', `${rnd(sway[0], sway[1]).toFixed(0)}px`);
      item.style.setProperty('--flutter', `${rnd(1.4, 3).toFixed(2)}s`);
      layer.appendChild(item);
    }
  }

  /** Отдельный элемент неба: луна, закатное солнце, туман. */
  function add(cls, html = '') {
    const el = document.createElement('div');
    el.className = cls;
    el.innerHTML = html;
    layer.appendChild(el);
  }

  /*
   * Что рисуем: сезон × время суток. n(x) — количество частиц с поправкой на ширину экрана.
   * Чтобы поменять сцену, достаточно поправить эту таблицу.
   */
  const SCENES = {
    winter: {
      day: (n) => particles('fall snow', n(45), { size: [4, 11], dur: [12, 26] }),
      // Буран: густой снег несёт ветром вбок + белые порывы
      evening: (n) => {
        particles('fall snow', n(80), { size: [3, 9], dur: [3, 6], drift: [45, 80], sway: [5, 20] });
        particles('gust', n(18), { size: [80, 200], dur: [1.2, 2.6], y: [0, 80] });
      },
      night: (n) => {
        particles('star', n(90), { size: [1, 3], dur: [2, 6], y: [0, 70] });
        add('moon');
        particles('fall snow', n(25), { size: [3, 8], dur: [16, 30] });
      },
    },
    // Весна — не «что-то падает», а «что-то растёт и оживает» (иначе выходит та же осень, только розовая)
    spring: {
      // В нижних углах растут цветы и раскрываются на глазах; бабочки порхают и садятся на них (scenery.js)
      day: (n) => {
        const flowers = scenery.flowerBeds(layer, true);
        scenery.butterflies(layer, n(7), flowers);
      },
      // Закат после тёплого дождя: дождик стихает, над полями проступает радуга
      evening: (n) => {
        add('rainbow');
        particles('fall rain', n(28), { size: [8, 14], dur: [0.8, 1.4], drift: [3, 6], sway: [0, 0] });
        scenery.flowerBeds(layer, true);
      },
      // Ночью цветы спят: бутоны закрыты; звёзды и луна
      night: (n) => {
        particles('star', n(80), { size: [1, 3], dur: [2, 6], y: [0, 70] });
        add('moon');
        scenery.flowerBeds(layer, false);
      },
    },
    summer: {
      day: () => add('decor-sun', '<span class="rays"></span><span class="rays rays-slow"></span><span class="disc"></span>'),
      evening: (n) => {
        add('sunset');
        particles('firefly', n(30), { size: [3, 6], dur: [3, 7], y: [25, 95] });
      },
      night: (n) => {
        particles('star', n(110), { size: [1, 3], dur: [2, 6], y: [0, 75] });
        add('moon');
        particles('firefly', n(24), { size: [3, 6], dur: [3, 7], y: [35, 95] });
      },
    },
    autumn: {
      day: (n) => particles('fall leaf', n(30), { size: [22, 38], dur: [9, 18], extra: () => pick(['maple', 'maple', 'oak', 'birch']) }),
      // Сумерки и косой осенний дождь, листья летят тяжелее
      evening: (n) => {
        particles('fall rain', n(70), { size: [9, 16], dur: [0.6, 1.1], drift: [6, 12], sway: [0, 0] });
        particles('fall leaf', n(18), { size: [22, 36], dur: [6, 12], drift: [10, 30], extra: () => pick(['maple', 'oak', 'birch']) });
      },
      night: (n) => {
        particles('star', n(70), { size: [1, 3], dur: [2, 6], y: [0, 60] });
        add('moon');
        particles('fog', 3, { size: [1, 1], dur: [40, 70], y: [-8, 12] });
        particles('fall leaf', n(8), { size: [20, 32], dur: [14, 22], extra: () => pick(['maple', 'oak', 'birch']) });
      },
    },
  };

  function decorate(season) {
    if (layer) layer.remove();
    layer = null;
    if (reducedMotion) return;

    const time = html.dataset.time || timeByClock();
    layer = document.createElement('div');
    layer.className = `decor decor-${season}-${time}`;
    layer.setAttribute('aria-hidden', 'true');
    // На узком экране частиц вдвое меньше: и места меньше, и батарею телефона бережём
    const scale = window.innerWidth < 640 ? 0.5 : 1;
    SCENES[season][time]((count) => Math.max(1, Math.round(count * scale)));
    document.body.prepend(layer);
  }

  // Клумбы, бабочки и земля рисуются под ширину окна. Окно заметно изменилось (повернули телефон,
  // растянули окно) — перерисовываем; мелкие изменения (полоса прокрутки, адресная строка) не трогаем.
  let drawnWidth = window.innerWidth;
  let resizeTimer = 0;
  window.addEventListener('resize', () => {
    clearTimeout(resizeTimer);
    resizeTimer = setTimeout(() => {
      if (Math.abs(window.innerWidth - drawnWidth) < 40) return;
      drawnWidth = window.innerWidth;
      apply();
    }, 300);
  });

  apply();
})();
