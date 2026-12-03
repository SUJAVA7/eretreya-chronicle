'use strict';

/*
 * Сложные сезонные украшения — всё, что не сводится к «частицы падают сверху» (те рисует seasons.js):
 *
 *   - весна: бабочки порхают по полям и садятся на цветы; в нижних углах полей растут стебли,
 *     и бутоны раскрываются прямо у тебя на глазах; ночью цветы спят — бутоны закрыты;
 *   - «земля» сезона в самом низу страницы, под подвалом: зимой сугробы с ёлками и искрами на снегу,
 *     весной молодая трава с первоцветами, летом высокая трава с колосьями и ромашками,
 *     осенью ковёр опавших листьев и грибы.
 *
 * Всё рисуется здесь же, в SVG, со случайностью — при каждом открытии немного по-другому.
 * Цвета и анимации — в seasons.css. Пользуется этим seasons.js через window.eretreyaScenery.
 * В SVG попадают только наши собственные числа и цвета, поэтому собирать его строкой (innerHTML) безопасно.
 */
(function () {
  const rnd = (a, b) => a + Math.random() * (b - a);
  const pick = (list) => list[Math.floor(Math.random() * list.length)];
  const clamp = (v, a, b) => Math.min(b, Math.max(a, v));
  const r1 = (n) => Math.round(n * 10) / 10; // один знак после запятой — SVG короче

  /** Сколько свободного места по бокам от листа летописи (на телефоне — почти ноль). */
  function margins() {
    const width = document.documentElement.clientWidth;
    const page = document.querySelector('.page');
    if (!page) return { left: 0, right: 0, width };
    const r = page.getBoundingClientRect();
    return { left: Math.max(0, r.left), right: Math.max(0, width - r.right), width };
  }

  /**
   * Цветок с центром в (0, 0): petals лепестков цвета color вокруг жёлтой серединки.
   * Много лепестков (ромашка) — делаем их уже, чтобы не слипались.
   */
  function blossom(r, color, petals = 5) {
    const rx = petals > 6 ? r * 0.2 : r * 0.42;
    let s = '';
    for (let i = 0; i < petals; i++) {
      s += `<ellipse cx="0" cy="${r1(-r * 0.58)}" rx="${r1(rx)}" ry="${r1(r * 0.58)}" transform="rotate(${r1((360 / petals) * i)})" fill="${color}"/>`;
    }
    return `<g class="blossom">${s}<circle r="${r1(r * 0.27)}" fill="#f2c230"/></g>`;
  }

  // ---------- весна: клумбы в нижних углах полей ----------

  const BED_COLORS = ['#fdf6f8', '#f7c3d4', '#f4df72', '#c8b4f0', '#ffffff', '#f6a9c2'];

  /**
   * Клумба в нижнем углу поля. Стебель «прорисовывается» снизу вверх, на нём появляется бутон,
   * а через несколько секунд (у каждого цветка в своё время) бутон раскрывается.
   *
   * @param bloom  false — цветы спят (ночь): бутоны так и остаются закрытыми
   * @returns      головки цветов в координатах окна: {x, y, openAt, busy} — на них садятся бабочки
   */
  function flowerBed(layer, side, width, bloom) {
    const h = Math.min(280, Math.round(window.innerHeight * 0.42));
    const offsetX = side === 'left' ? 0 : margins().width - width;
    const count = clamp(Math.floor(width / 42), 2, 6);
    const heads = [];
    let svg = '';

    for (let i = 0; i < count; i++) {
      const x = r1((i + 0.5 + rnd(-0.3, 0.3)) * (width / count));
      const tall = rnd(h * 0.35, h * 0.92); // высота стебля
      const tipX = r1(clamp(x + rnd(-18, 18), 14, width - 14));
      const tipY = r1(h - tall);
      const bend = rnd(-22, 22);
      const grow = rnd(2.5, 4.5); // сколько секунд растёт стебель
      const delay = rnd(0, 4); // когда начинает расти
      const open = delay + grow + rnd(0.8, 14); // когда раскроется бутон
      const r = rnd(9, 15);

      // Лист сидит на стебле где-то на нижней половине
      const k = rnd(0.2, 0.45);
      const lx = r1(x + (tipX - x) * k);
      const ly = r1(h - tall * k);
      const dir = pick([-1, 1]);
      const leaf = `M${lx},${ly} Q${r1(lx + dir * 12)},${r1(ly - 14)} ${r1(lx + dir * 26)},${r1(ly - 8)} Q${r1(lx + dir * 14)},${r1(ly + 3)} ${lx},${ly}Z`;

      svg += `<g class="stalk" style="--d:${delay.toFixed(2)}s;--grow:${grow.toFixed(2)}s;--open:${open.toFixed(2)}s;--sway-dur:${rnd(4, 7).toFixed(1)}s;transform-origin:${x}px ${h}px">`
        + `<path class="stem" pathLength="1" d="M${x},${h} C${r1(x + bend)},${r1(h - tall * 0.4)} ${r1(tipX - bend)},${r1(h - tall * 0.7)} ${tipX},${tipY}"/>`
        + `<path class="bed-leaf" d="${leaf}"/>`
        + `<g transform="translate(${tipX} ${tipY})"><g class="head">`
        + `<ellipse class="bud" cy="${r1(-r * 0.3)}" rx="${r1(r * 0.34)}" ry="${r1(r * 0.55)}"/>`
        + (bloom ? `<g class="petals">${blossom(r, pick(BED_COLORS))}</g>` : '')
        + '</g></g></g>';

      if (bloom) {
        heads.push({
          x: offsetX + Number(tipX),
          y: window.innerHeight - h + Number(tipY),
          openAt: Date.now() + (open + 1.5) * 1000, // садиться можно, когда цветок уже раскрылся
          busy: false,
        });
      }
    }

    const bed = document.createElement('div');
    bed.className = `flowerbed flowerbed-${side}${bloom ? '' : ' asleep'}`;
    bed.style.width = `${width}px`;
    bed.style.height = `${h}px`;
    bed.innerHTML = `<svg viewBox="0 0 ${width} ${h}" width="${width}" height="${h}">${svg}</svg>`;
    layer.appendChild(bed);
    return heads;
  }

  /** Клумбы в обоих нижних углах — если там есть место (на телефоне полей нет, и клумб тоже). */
  function flowerBeds(layer, bloom) {
    const m = margins();
    let heads = [];
    for (const side of ['left', 'right']) {
      const free = m[side];
      if (free >= 90) heads = heads.concat(flowerBed(layer, side, Math.min(260, free - 16), bloom));
    }
    return heads;
  }

  // ---------- весна: бабочки ----------

  // Лимонница, голубянка, аврора (белая с рыжими кончиками), капустница
  const SPECIES = ['lemon', 'lemon', 'blue', 'aurora', 'white'];

  /**
   * Бабочки летают по полям короткими перелётами с петлями, а иногда садятся на раскрытый цветок
   * и медленно складывают крылья. Полёт — Web Animations API (element.animate): каждый перелёт —
   * отдельная короткая анимация, по её окончании выбираем, куда дальше.
   */
  function butterflies(layer, count, heads) {
    const m = margins();
    const H = window.innerHeight;
    // Где летать: поля слева и справа от листа. Полей нет (телефон: лист во всю ширину, шапка непрозрачная) —
    // бабочек не видно, и не выпускаем их совсем: незачем тратить батарею. Весну там показывает земля внизу.
    const zones = [];
    if (m.left >= 70) zones.push({ x0: 12, x1: m.left - 12, y0: 70, y1: H - 30 });
    if (m.right >= 70) zones.push({ x0: m.width - m.right + 12, x1: m.width - 12, y0: 70, y1: H - 30 });
    if (!zones.length) return;

    for (let i = 0; i < count; i++) {
      const el = document.createElement('div');
      el.className = `butterfly bf-${pick(SPECIES)}`;
      const size = rnd(24, 36);
      el.style.setProperty('--size', `${r1(size)}px`);
      el.style.setProperty('--flap', `${rnd(0.14, 0.24).toFixed(2)}s`);
      el.innerHTML = '<div class="bf-body"><i class="wing wing-l"></i><i class="wing wing-r"></i></div>';
      layer.appendChild(el);
      fly(el, zones, heads, size);
    }
  }

  function fly(el, zones, heads, size) {
    let zone = pick(zones);
    let x = rnd(zone.x0, zone.x1);
    let y = rnd(zone.y0, zone.y1);
    let angle = rnd(-30, 30);
    // Рисунок бабочки смотрит вверх; координаты — её центр
    const at = (px, py, a) => `translate(${r1(px - size / 2)}px, ${r1(py - size / 2)}px) rotate(${r1(a)}deg)`;
    el.style.transform = at(x, y, angle);

    /** Перелёт в точку (tx, ty) со скоростью speed px/с; середина пути смещена вбок — получается петля. */
    function move(tx, ty, speed, done) {
      const dx = tx - x;
      const dy = ty - y;
      const dist = Math.hypot(dx, dy) || 1;
      let heading = (Math.atan2(dy, dx) * 180) / Math.PI + 90;
      heading = angle + ((((heading - angle) % 360) + 540) % 360) - 180; // поворот кратчайшим путём
      const side = rnd(-0.4, 0.4) * dist;
      const mx = x + dx / 2 - (dy / dist) * side;
      const my = y + dy / 2 + (dx / dist) * side;
      const anim = el.animate(
        [{ transform: at(x, y, angle) }, { transform: at(mx, my, (angle + heading) / 2 + rnd(-30, 30)) }, { transform: at(tx, ty, heading) }],
        { duration: (dist / speed) * 1000, easing: 'ease-in-out', fill: 'forwards' },
      );
      x = tx;
      y = ty;
      angle = heading;
      anim.onfinish = () => {
        if (el.isConnected) done(); // слой украшений сменили (другой сезон) — бабочка больше не летает
      };
    }

    function next() {
      const ready = heads.filter((f) => !f.busy && f.openAt < Date.now());
      if (ready.length && Math.random() < 0.25) {
        const flower = pick(ready);
        flower.busy = true;
        move(flower.x, flower.y - 3, rnd(80, 120), () => {
          // Села: разворачивается головой вверх и медленно складывает крылья
          const rest = rnd(-20, 20);
          el.animate([{ transform: at(x, y, angle) }, { transform: at(x, y, rest) }], { duration: 500, fill: 'forwards' });
          angle = rest;
          el.classList.add('perched');
          setTimeout(() => {
            flower.busy = false;
            el.classList.remove('perched');
            if (el.isConnected) next();
          }, rnd(4000, 9000));
        });
        return;
      }
      let tx;
      let ty;
      if (zones.length > 1 && Math.random() < 0.08) {
        // Изредка перелетает на другое поле — прямо за листом летописи
        zone = zones.find((z) => z !== zone);
        tx = rnd(zone.x0, zone.x1);
        ty = rnd(zone.y0, zone.y1);
      } else {
        tx = clamp(x + rnd(-150, 150), zone.x0, zone.x1);
        ty = clamp(y + rnd(-120, 120), zone.y0, zone.y1);
      }
      move(tx, ty, rnd(60, 110), next);
    }

    // Взлетают не все разом. К этому времени слой уже на странице.
    setTimeout(() => {
      if (el.isConnected) next();
    }, rnd(0, 1500));
  }

  // ---------- земля сезона внизу страницы ----------

  /**
   * Холмистая кромка: точки примерно через step, высота от yMin до yMax, углы сглажены кривыми.
   * Фигура замкнута снизу по краю рисунка (H).
   */
  function hills(W, H, step, yMin, yMax) {
    const pts = [];
    for (let x = -step; x < W + step * 2; x += step * rnd(0.7, 1.3)) pts.push([x, rnd(yMin, yMax)]);
    const mid = (a, b) => `${r1((a[0] + b[0]) / 2)},${r1((a[1] + b[1]) / 2)}`;
    let d = `M${r1(pts[0][0])},${H} L${r1(pts[0][0])},${r1(pts[0][1])} L${mid(pts[0], pts[1])}`;
    for (let i = 1; i < pts.length - 1; i++) d += ` Q${r1(pts[i][0])},${r1(pts[i][1])} ${mid(pts[i], pts[i + 1])}`;
    const last = pts[pts.length - 1];
    return `${d} L${r1(last[0])},${r1(last[1])} L${r1(last[0])},${H}Z`;
  }

  /** Травинка: узкий изогнутый треугольник от земли (H) вверх на h, кончик отклонён на lean. */
  function blade(x, H, h, w, lean) {
    return `M${r1(x - w)},${H} Q${r1(x + lean * 0.3)},${r1(H - h * 0.6)} ${r1(x + lean)},${r1(H - h)} `
      + `Q${r1(x + lean * 0.3 + w * 0.5)},${r1(H - h * 0.55)} ${r1(x + w)},${H}Z`;
  }

  /**
   * Трава кусками по 140 px: каждый кусок — группа, которая качается на ветру (класс sway).
   * Задержка зависит от x — по траве бежит волна. Травинки одного цвета сливаем в один path:
   * сотни отдельных элементов браузеру тяжелее.
   *
   * @param o  step — шаг между травинками, h/w — высота и толщина [от, до], lean — наклон,
   *           colors — цвета, extra(x0, x1) — что ещё вырастить в этом куске (цветы, колосья)
   */
  function grass(W, H, o) {
    let out = '';
    for (let gx = 0; gx < W; gx += 140) {
      const x1 = Math.min(W + 10, gx + 140);
      const byColor = {};
      for (let x = gx; x < x1; x += o.step * rnd(0.5, 1.5)) {
        const c = pick(o.colors);
        byColor[c] = (byColor[c] || '') + blade(x, H + 2, rnd(o.h[0], o.h[1]), rnd(o.w[0], o.w[1]), rnd(-o.lean, o.lean));
      }
      const paths = Object.entries(byColor).map(([c, d]) => `<path fill="${c}" d="${d}"/>`).join('');
      const delay = -((gx / W) * 4 + rnd(0, 0.5));
      out += `<g class="sway" style="--delay:${delay.toFixed(2)}s">${paths}${o.extra ? o.extra(gx, x1) : ''}</g>`;
    }
    return out;
  }

  /** Вертикальный градиент для заливки: id и два цвета (сверху вниз). */
  const gradient = (id, top, bottom) =>
    `<linearGradient id="${id}" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="${top}"/><stop offset="1" stop-color="${bottom}"/></linearGradient>`;

  /** Цветок на стебельке в траве: x — где растёт, h — высота стебля. */
  function meadowFlower(x, H, h, r, color, petals) {
    const lean = rnd(-4, 4);
    return `<path class="flower-stem" d="M${r1(x)},${H} Q${r1(x + lean * 0.3)},${r1(H - h * 0.5)} ${r1(x + lean)},${r1(H - h)}"/>`
      + `<g transform="translate(${r1(x + lean)} ${r1(H - h)})">${blossom(r, color, petals)}</g>`;
  }

  // Зима: ёлки за сугробами
  function spruce(x, base, h) {
    let s = `<rect x="${r1(x - 1.5)}" y="${r1(base - h * 0.12)}" width="3" height="${r1(h * 0.14)}" fill="#4a3424"/>`;
    for (let t = 0; t < 3; t++) {
      const top = base - h + t * h * 0.24;
      const bottom = top + h * 0.42;
      const half = h * 0.45 * (0.5 + t * 0.22);
      s += `<path fill="#2f4c40" d="M${r1(x)},${r1(top)} L${r1(x + half)},${r1(bottom)} L${r1(x - half)},${r1(bottom)}Z"/>`;
      // снежная шапка на каждом ярусе
      s += `<path fill="#f3f7fc" d="M${r1(x)},${r1(top)} L${r1(x + half * 0.5)},${r1(top + h * 0.2)} L${r1(x + half * 0.15)},${r1(top + h * 0.15)} L${r1(x)},${r1(top + h * 0.19)} L${r1(x - half * 0.2)},${r1(top + h * 0.14)} L${r1(x - half * 0.5)},${r1(top + h * 0.2)}Z"/>`;
    }
    return s;
  }

  // Осень: листья такой же формы, как падающие (seasons.css), в квадрате 100×100
  const LEAF_SHAPES = [
    'M50 4 L57 27 L76 15 L71 40 L95 42 L77 56 L86 74 L61 67 L53 96 L47 96 L39 67 L14 74 L23 56 L5 42 L29 40 L24 15 L43 27 Z',
    'M50 4 C60 10 56 20 64 24 C74 22 77 34 68 40 C78 46 75 58 65 60 C71 70 62 80 54 77 L52 96 L48 96 L46 77 C38 80 29 70 35 60 C25 58 22 46 32 40 C23 34 26 22 36 24 C44 20 40 10 50 4 Z',
    'M50 3 C74 22 84 52 52 86 L52 97 L48 97 L48 86 C16 52 26 22 50 3 Z',
  ];
  const LEAF_COLORS = ['#d9822f', '#b8501d', '#c4452a', '#8a3a16', '#e8a83c', '#a9a34a', '#9c5a1f', '#e0b44a'];

  // Осень: гриб — мухомор (красный в белую крапинку) или боровик (бурая шляпка)
  function mushroom(x, base, h, fly) {
    const capW = h * 0.95;
    let s = `<path fill="#efe3cf" d="M${r1(x - h * 0.15)},${r1(base)} Q${r1(x - h * 0.08)},${r1(base - h * 0.5)} ${r1(x - h * 0.12)},${r1(base - h * 0.78)} `
      + `L${r1(x + h * 0.12)},${r1(base - h * 0.78)} Q${r1(x + h * 0.08)},${r1(base - h * 0.5)} ${r1(x + h * 0.15)},${r1(base)}Z"/>`;
    s += `<path fill="${fly ? '#c8371f' : '#7b4a24'}" d="M${r1(x - capW / 2)},${r1(base - h * 0.7)} Q${r1(x)},${r1(base - h * 1.3)} ${r1(x + capW / 2)},${r1(base - h * 0.7)}Z"/>`;
    if (fly) {
      for (let i = 0; i < 5; i++) {
        s += `<circle cx="${r1(x + rnd(-capW * 0.32, capW * 0.32))}" cy="${r1(base - h * rnd(0.78, 0.92))}" r="${r1(rnd(1, 2.1))}" fill="#fff6e8"/>`;
      }
    }
    return s;
  }

  const GROUND = {
    // Сугробы в два слоя, за ними ёлки в снежных шапках; на снегу вспыхивают искры
    winter(W, H) {
      let s = `<defs>${gradient('gw-back', '#e4edf8', '#c2d2e6')}${gradient('gw-front', '#ffffff', '#dbe6f3')}</defs>`;
      // Ёлки стоят где поодиночке, где кучкой по две-три, и все разного роста
      for (let x = rnd(20, 200); x < W; x += rnd(180, 460)) {
        const group = pick([1, 1, 2, 3]);
        for (let g = 0; g < group; g++) s += spruce(x + g * rnd(14, 26), H * rnd(0.6, 0.7), rnd(H * 0.45, H * 0.95));
      }
      s += `<path fill="url(#gw-back)" d="${hills(W, H, 150, H * 0.3, H * 0.6)}"/>`;
      s += `<path fill="url(#gw-front)" d="${hills(W, H, 230, H * 0.52, H * 0.82)}"/>`;
      for (let i = 0; i < W / 30; i++) {
        s += `<g transform="translate(${r1(rnd(0, W))} ${r1(rnd(H * 0.66, H * 0.97))})">`
          + `<path class="sparkle" style="--delay:${(-rnd(0, 4)).toFixed(2)}s;--dur:${rnd(2, 4.5).toFixed(1)}s" d="M0,-3.5 L0.7,-0.7 L3.5,0 L0.7,0.7 L0,3.5 L-0.7,0.7 L-3.5,0 L-0.7,-0.7Z"/></g>`;
      }
      return s;
    },

    // Молодая трава, невысокая и светлая; в ней первоцветы: пролески, мать-и-мачеха, ветреницы
    spring(W, H) {
      let s = `<defs>${gradient('gs-soil', '#86bb5e', '#5c8f3e')}</defs>`;
      s += `<path fill="url(#gs-soil)" d="${hills(W, H, 160, H * 0.8, H * 0.9)}"/>`;
      s += grass(W, H, {
        step: 4, h: [H * 0.1, H * 0.34], w: [1.2, 2.4], lean: 6,
        colors: ['#8cc46a', '#78b556', '#a6d47f', '#6aa648'],
        extra: (x0, x1) => {
          let f = '';
          for (let x = x0 + rnd(10, 60); x < x1; x += rnd(40, 90)) {
            f += meadowFlower(x, H, rnd(H * 0.15, H * 0.36), rnd(3.2, 5), pick(['#fdfbf4', '#f6dc5a', '#b9a3ec', '#8fb4f0', '#f7c3d4']), 5);
          }
          return f;
        },
      });
      return s;
    },

    // Высокая трава, выгоревшая на солнце; колосья, ромашки и васильки; качается сильнее весенней
    summer(W, H) {
      let s = `<defs>${gradient('gu-soil', '#7d9a33', '#5c7a24')}</defs>`;
      s += `<path fill="url(#gu-soil)" d="${hills(W, H, 180, H * 0.84, H * 0.92)}"/>`;
      s += grass(W, H, {
        step: 3.5, h: [H * 0.3, H * 0.85], w: [1.4, 3], lean: 14,
        colors: ['#7a9a2e', '#8fa83a', '#a5b048', '#c2b25a', '#678a28'],
        extra: (x0, x1) => {
          let f = '';
          for (let x = x0 + rnd(5, 40); x < x1; x += rnd(25, 60)) {
            const kind = Math.random();
            if (kind < 0.45) f += ear(x, H, rnd(H * 0.55, H * 0.9), rnd(-10, 10));
            else if (kind < 0.8) f += meadowFlower(x, H, rnd(H * 0.4, H * 0.75), rnd(5.5, 7.5), '#ffffff', 12);
            else f += meadowFlower(x, H, rnd(H * 0.35, H * 0.7), rnd(4, 5.2), '#4a72c8', 8);
          }
          return f;
        },
      });
      return s;
    },

    // Земля, сухая трава и ковёр опавших листьев; кое-где грибы
    autumn(W, H) {
      let s = `<defs>${gradient('ga-soil', '#7a5434', '#523621')}</defs>`;
      s += `<path fill="url(#ga-soil)" d="${hills(W, H, 160, H * 0.78, H * 0.9)}"/>`;
      s += grass(W, H, { step: 7, h: [H * 0.06, H * 0.22], w: [1, 2], lean: 8, colors: ['#b89a4a', '#a08236', '#8c7a40'] });
      for (let x = rnd(60, 300); x < W; x += rnd(320, 700)) s += mushroom(x, H * 0.92, rnd(H * 0.2, H * 0.32), Math.random() < 0.5);
      for (let i = 0; i < W / 6; i++) {
        const size = rnd(10, 20);
        s += `<path fill="${pick(LEAF_COLORS)}" transform="translate(${r1(rnd(-10, W))} ${r1(rnd(H * 0.76, H * 1.02))}) rotate(${r1(rnd(0, 360))}) scale(${(size / 100).toFixed(3)}) translate(-50 -50)" d="${pick(LEAF_SHAPES)}"/>`;
      }
      return s;
    },
  };

  /** Колосок: соломина и зёрнышки ёлочкой у верхушки. */
  function ear(x, H, h, lean) {
    const tx = x + lean;
    const ty = H - h;
    let s = `<path class="straw" d="M${r1(x)},${H} Q${r1(x + lean * 0.3)},${r1(H - h * 0.6)} ${r1(tx)},${r1(ty)}"/>`;
    for (let k = 0; k < 6; k++) {
      const cy = ty + 1 + k * 3;
      for (const side of [-1, 1]) {
        const cx = tx + side * 1.5;
        s += `<ellipse cx="${r1(cx)}" cy="${r1(cy)}" rx="1.4" ry="2.7" fill="#d8b75c" transform="rotate(${side * 22} ${r1(cx)} ${r1(cy)})"/>`;
      }
    }
    return s;
  }

  /**
   * Земля сезона — в самом низу страницы, под подвалом. Высота — 110 px (на телефоне 72).
   * У body появляется отступ снизу (класс has-ground), чтобы земля не наезжала на текст подвала.
   */
  function ground(season) {
    document.querySelector('.ground')?.remove();
    const W = document.documentElement.clientWidth;
    const H = W < 640 ? 72 : 110;
    const el = document.createElement('div');
    el.className = `ground ground-${season}`;
    el.setAttribute('aria-hidden', 'true');
    el.innerHTML = `<svg viewBox="0 0 ${W} ${H}" width="100%" height="${H}" preserveAspectRatio="xMidYMax slice">${GROUND[season](W, H)}</svg>`;
    document.body.style.setProperty('--ground-h', `${H}px`);
    document.body.classList.add('has-ground');
    document.body.append(el);
  }

  window.eretreyaScenery = { flowerBeds, butterflies, ground };
})();
