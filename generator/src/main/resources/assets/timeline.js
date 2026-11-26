'use strict';

/*
 * Линия времени летописи.
 *
 * Данные — из <script id="timeline-data"> (тот же JSON, что timeline.json).
 * Рисуем сами в SVG; из D3 берём только d3-zoom: перетаскивание, колесо, щипок, инерцию.
 *
 * Вид: одна светящаяся нить истории. Прошлое — яркое, будущее после «сейчас» — бледное, со стрелкой.
 * События — точки на нити; подписи вынесены вверх и вниз ломаными выносками со скосом 45°.
 * «Сейчас» — главная точка с ореолом и вертикальным лучом. Цвета берутся из CSS-переменных
 * (--tl-*), поэтому сезонные темы просто подставят свои значения.
 *
 * Как устроен масштаб. Есть «базовая» шкала x: год → пиксель при масштабе 1, когда вся история
 * ровно помещается в ширину. d3-zoom хранит текущее преобразование t = {k, x}: экранная
 * координата = t.k * x(год) + t.x. При каждом движении мы просто перерисовываем всё по новому t.
 * Событий в летописи сотни, не миллионы, — полная перерисовка дешёвая и сильно упрощает код.
 *
 * Под нитью — дорожки родов (включаются переключателями): тонкая линия от основания рода
 * до угасания или до «сейчас», ветви отходят от родительской дорожки под 45°, между дорожками — связи.
 *
 * Состояние (центр, масштаб, включённые роды) хранится в адресе страницы:
 * #god=120&m=3.5&rody=rod-zari,rod-kamnya — такой ссылкой можно поделиться, и линия откроется там же.
 */
(function () {
  const dataEl = document.getElementById('timeline-data');
  const root = document.getElementById('timeline');
  if (!dataEl || !root || !window.d3) return;

  const data = JSON.parse(dataEl.textContent);
  const SVG_NS = 'http://www.w3.org/2000/svg';
  const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;

  // ---------- размеры ----------
  const AXIS_Y = 18;               // строка с годами сверху
  const EPOCH_Y = 40;              // строка с названиями эпох
  const NOW_LABEL_Y = 64;          // подпись «сейчас» над лучом
  const LEVELS = [50, 94, 138];    // на каком расстоянии от нити стоят подписи (три яруса)
  const LABEL_H = 34;              // высота подписи: год + название
  const LINE_Y = NOW_LABEL_Y + 26 + LEVELS[2] + 12;   // сама нить истории
  const EVENTS_BOTTOM = LINE_Y + LEVELS[2] + LABEL_H;
  const STEM = 14;                 // выноска: сначала прямо от точки…
  const SHIFT = 20;                // …потом скос 45° вбок на столько же вверх и вправо
  const LANES_GAP = 26;            // отступ между событиями и дорожками родов
  const LANE_H = 48;               // высота дорожки рода
  const PAD_BOTTOM = 18;
  const MAX_PX_PER_YEAR = 260;     // сильнее приближать бессмысленно: внутри года только сезоны
  const MIN_TICK_PX = 72;          // минимум пикселей между подписями годов

  const viewport = root.querySelector('.tl-viewport');
  const svg = root.querySelector('.tl-svg');
  const tooltip = root.querySelector('.tl-tooltip');
  const card = root.querySelector('.tl-card');
  const rangeLabel = root.querySelector('.tl-range');
  const clansBox = root.querySelector('.tl-clans');
  const legend = root.querySelector('.tl-legend');

  // ---------- роды ----------
  // Порядок дорожек — «деревом»: сначала род, сразу под ним его ветви. Корни — по году основания.
  const clans = (function orderClans() {
    const byParent = new Map();
    const ids = new Set(data.clans.map((c) => c.id));
    for (const c of data.clans) {
      const parent = c.parent && ids.has(c.parent) ? c.parent : null;
      if (!byParent.has(parent)) byParent.set(parent, []);
      byParent.get(parent).push(c);
    }
    const result = [];
    const visit = (parent, depth) => {
      for (const c of (byParent.get(parent) || []).sort((a, b) => a.founded - b.founded)) {
        result.push({ ...c, depth, colorIndex: result.length });
        visit(c.id, depth + 1);
      }
    };
    visit(null, 0);
    return result;
  })();
  const clanById = new Map(clans.map((c) => [c.id, c]));
  const enabled = new Set(); // id включённых родов; по умолчанию — ни одного
  const visibleClans = () => clans.filter((c) => enabled.has(c.id));
  const clanColor = (c) => c.color || `var(--tl-clan-${c.colorIndex % 6})`;

  const KIND_CLASS = { 'союз': 'ally', 'брак': 'marriage', 'вражда': 'enmity', 'конфликт': 'conflict' };

  // ---------- границы истории ----------
  const years = [data.now];
  data.epochs.forEach((e) => years.push(e.start, e.end ?? data.now));
  data.events.forEach((e) => years.push(e.year, e.yearEnd ?? e.year));
  data.clans.forEach((c) => years.push(c.founded, c.extinct ?? c.founded));
  const minYear = Math.min(...years);
  const maxYear = Math.max(...years) + 1; // +1: последний год должен целиком попасть на экран
  const span = Math.max(maxYear - minYear, 1);
  const pad = span * 0.04;
  const domain = [minYear - pad, maxYear + pad * 2]; // справа запас побольше — там стрелка «дальше»

  // ---------- шкала ----------
  /** Линейная шкала: [d0, d1] → [r0, r1]. Вместо d3-scale: нам нужны только эти две функции. */
  function linear([d0, d1], [r0, r1]) {
    const k = (r1 - r0) / (d1 - d0);
    const scale = (v) => r0 + (v - d0) * k;
    scale.invert = (px) => d0 + (px - r0) / k;
    return scale;
  }

  let width = 0;
  let height = 0;
  let x = linear(domain, [0, 1]);       // базовая шкала, пересчитывается при смене ширины
  let t = d3.zoomIdentity;               // текущее преобразование от d3-zoom
  const sx = (year) => t.applyX(x(year)); // год → экран
  const syear = (px) => x.invert(t.invertX(px)); // экран → год

  // ---------- SVG-слои ----------
  function el(name, attrs = {}, parent) {
    const node = document.createElementNS(SVG_NS, name);
    for (const [k, v] of Object.entries(attrs)) node.setAttribute(k, v);
    if (parent) parent.appendChild(node);
    return node;
  }

  // Общие «заготовки»: свечение, ореол вокруг «сейчас», стрелка на конце нити
  const defs = el('defs', {}, svg);
  // filterUnits="userSpaceOnUse": область фильтра считается от всего рисунка, а не от элемента.
  // Иначе у горизонтальной линии (высота 0) область фильтра тоже нулевая — и линия просто исчезает.
  const glow = el('filter', {
    id: 'tl-glow', filterUnits: 'userSpaceOnUse', x: '-10%', y: '-10%', width: '120%', height: '120%',
  }, defs);
  el('feGaussianBlur', { stdDeviation: 2.5, result: 'blur' }, glow);
  const merge = el('feMerge', {}, glow);
  el('feMergeNode', { in: 'blur' }, merge);
  el('feMergeNode', { in: 'SourceGraphic' }, merge);
  const halo = el('radialGradient', { id: 'tl-halo' }, defs);
  el('stop', { offset: '0%', class: 'tl-halo-in' }, halo);
  el('stop', { offset: '100%', class: 'tl-halo-out' }, halo);
  const arrow = el('marker', {
    id: 'tl-arrow', viewBox: '0 0 10 10', refX: 8, refY: 5, markerWidth: 9, markerHeight: 9, orient: 'auto',
  }, defs);
  el('path', { d: 'M1,1L8,5L1,9', class: 'tl-arrow' }, arrow);

  const gEpochs = el('g', { class: 'tl-epochs' }, svg);
  const gAxis = el('g', { class: 'tl-axis' }, svg);
  const gLine = el('g', { class: 'tl-mainline' }, svg);
  const gNow = el('g', { class: 'tl-now' }, svg);
  // Связи рисуем ПОД дорожками: если линия связи пересекает чужой род, видно, что она идёт «за» ним
  const gRelations = el('g', { class: 'tl-relations' }, svg);
  const gLanes = el('g', { class: 'tl-lanes' }, svg);
  const gEvents = el('g', { class: 'tl-events' }, svg);
  const gOverlay = el('g', { class: 'tl-overlay' }, svg); // поверх всего: «прилипшие» названия эпох на телефоне

  // Ширина текста нужна, чтобы подписи не налезали друг на друга. Меряем через canvas — быстро.
  // canvas не знает про letter-spacing, поэтому разрядку прибавляем сами.
  const measureCtx = document.createElement('canvas').getContext('2d');
  function textWidth(text, font, spacing = 0) {
    measureCtx.font = font;
    return measureCtx.measureText(text).width + spacing * text.length;
  }
  const css = (name) => getComputedStyle(root).getPropertyValue(name).trim();
  const FONT_CAPS = () => css('--tl-font-caps') || 'sans-serif';
  const FONT_MONO = () => css('--tl-font-mono') || 'monospace';

  // ---------- рисование ----------
  function render() {
    gOverlay.replaceChildren();
    if (vertical) {
      renderVertical();
      return;
    }
    renderEpochs();
    renderAxis();
    renderLine();
    renderNow();
    renderEvents();
    renderLanes();
    renderRelations();
    const [y0, y1] = [syear(0), syear(width)].map((v) => Math.round(Math.max(minYear, Math.min(maxYear, v))));
    rangeLabel.textContent = `Годы ${y0}–${y1}`;
  }

  /** Эпохи: едва заметная подложка, граница-пунктир и название разрядкой, «прилипающее» к левому краю. */
  function renderEpochs() {
    gEpochs.replaceChildren();
    const font = `11px ${FONT_CAPS()}`;
    data.epochs.forEach((e, i) => {
      const x0 = sx(e.start);
      const x1 = sx(e.end == null ? domain[1] : e.end + 1);
      if (x1 < 0 || x0 > width) return;
      el('rect', {
        class: `tl-epoch tl-epoch-${i % 2}`,
        x: x0, y: 0, width: Math.max(0, x1 - x0), height,
      }, gEpochs);
      if (i > 0) el('line', { class: 'tl-epoch-edge', x1: x0, x2: x0, y1: 26, y2: height }, gEpochs);

      const label = e.name.toUpperCase();
      const w = textWidth(label, font, 2.5);
      let lx = Math.max(x0, 0) + 14;
      if (lx + w > x1 - 14) lx = x1 - 14 - w;
      if (lx < x0 + 4 && x1 - x0 < w + 28) return; // эпоха на экране слишком узкая — не подписываем
      const text = el('text', { class: 'tl-epoch-label', x: lx, y: EPOCH_Y }, gEpochs);
      text.textContent = label;
    });
  }

  /** Шаг подписей годов: 1, 2, 5, 10, 20, 50… — чтобы между ними было не меньше MIN_TICK_PX. */
  function tickStep() {
    const pxPerYear = sx(1) - sx(0);
    for (let mult = 1; mult <= 1e6; mult *= 10) {
      for (const base of [1, 2, 5]) {
        if (base * mult * pxPerYear >= MIN_TICK_PX) return base * mult;
      }
    }
    return 1e6;
  }

  /** Годы — мелко и бледно сверху, плюс короткие засечки на самой нити. */
  function renderAxis() {
    gAxis.replaceChildren();
    const step = tickStep();
    const first = Math.ceil(syear(0) / step) * step;
    for (let year = first; sx(year) <= width; year += step) {
      if (year < minYear || year > maxYear) continue;
      const px = sx(year);
      const label = el('text', { x: px, y: AXIS_Y, class: 'tl-tick' }, gAxis);
      label.textContent = year;
      el('line', { class: 'tl-tickmark', x1: px, x2: px, y1: LINE_Y - 3, y2: LINE_Y + 3 }, gAxis);
    }
  }

  /** Нить истории: прошлое светится, будущее после «сейчас» — бледное и уходит в стрелку. */
  function renderLine() {
    gLine.replaceChildren();
    const start = Math.max(sx(domain[0]), -10);
    const nowX = sx(data.now + 0.5);
    const end = sx(domain[1]) - 4;
    if (nowX > start) {
      el('line', { class: 'tl-line', x1: start, x2: Math.min(nowX, width + 10), y1: LINE_Y, y2: LINE_Y }, gLine);
    }
    if (end > Math.max(nowX, -10)) {
      const future = el('line', { class: 'tl-line-future', x1: Math.max(nowX, -10), x2: end, y1: LINE_Y, y2: LINE_Y }, gLine);
      if (end <= width + 10) future.setAttribute('marker-end', 'url(#tl-arrow)');
    }
  }

  /** Четырёхлучевая звёздочка ✦ на концах луча «сейчас». */
  const sparkle = (cx, cy, r) => `M${cx},${cy - r}L${cx + r * 0.25},${cy - r * 0.25}L${cx + r},${cy}L${cx + r * 0.25},${cy + r * 0.25}`
    + `L${cx},${cy + r}L${cx - r * 0.25},${cy + r * 0.25}L${cx - r},${cy}L${cx - r * 0.25},${cy - r * 0.25}Z`;

  function renderNow() {
    gNow.replaceChildren();
    const px = sx(data.now + 0.5);
    if (px < -60 || px > width + 60) return;
    const top = NOW_LABEL_Y + 30; // звёздочка луча — ниже подписи «год N»
    const bottom = LINE_Y + LEVELS[2] + 16;
    el('line', { class: 'tl-now-ray', x1: px, x2: px, y1: top + 8, y2: bottom - 8 }, gNow);
    el('path', { class: 'tl-now-sparkle', d: sparkle(px, top, 5) }, gNow);
    el('path', { class: 'tl-now-sparkle', d: sparkle(px, bottom, 5) }, gNow);
    el('circle', { class: 'tl-now-halo', cx: px, cy: LINE_Y, r: 48 }, gNow);
    el('circle', { class: 'tl-now-ring', cx: px, cy: LINE_Y, r: 10 }, gNow);
    el('circle', { class: 'tl-now-dot', cx: px, cy: LINE_Y, r: 5 }, gNow);
    // Подпись по центру над лучом, но не вылезает за края экрана
    const half = textWidth('СЕЙЧАС', `15px ${FONT_CAPS()}`, 4) / 2 + 8;
    const lx = Math.min(Math.max(px, half), width - half);
    const label = el('text', { class: 'tl-now-label', x: lx, y: NOW_LABEL_Y, 'text-anchor': 'middle' }, gNow);
    label.textContent = 'СЕЙЧАС';
    const sub = el('text', { class: 'tl-now-sub', x: lx, y: NOW_LABEL_Y + 16, 'text-anchor': 'middle' }, gNow);
    sub.textContent = `год ${data.now}`;
  }

  const PRIORITY = { 'великое': 0, 'важное': 1, 'малое': 2 };
  const NODE_R = { 'великое': 4.5, 'важное': 4, 'малое': 3 };

  /**
   * Раскладка подписей: над нитью и под ней по три яруса.
   *
   * Считаем в координатах «масштаб без сдвига»: bx = k * x(год). Сдвиг (перетаскивание) двигает
   * всё одинаково и не меняет, кто с кем пересекается, поэтому раскладка зависит только от масштаба.
   * Пересчитываем её лишь при смене масштаба или ширины — при прокрутке подписи не прыгают.
   *
   * Сначала великие события (их подписи важнее всего), потом важные, потом малые. Стороны чередуем,
   * как на гравюре: вверх, вниз, вверх… Для каждого события ищем ярус, где:
   *   — подпись не налезает на другую подпись того же яруса;
   *   — сквозь подпись не проходит чужая выноска к более дальнему ярусу;
   *   — своя выноска не протыкает подписи ближних ярусов.
   * Не нашлось места — остаётся только точка, название покажет подсказка.
   */
  let layoutCache = { k: null, width: null, items: [] };

  function layout() {
    if (layoutCache.k === t.k && layoutCache.width === width) return layoutCache.items;
    const bx = (year) => t.k * x(year);
    const yearFont = `13px ${FONT_CAPS()}`;
    const nameFont = `12px ${FONT_MONO()}`;
    const greatFont = `12px ${FONT_CAPS()}`;
    const labels = { up: [[], [], []], down: [[], [], []] }; // занятые отрезки [a, b] по ярусам
    const leaders = { up: [], down: [] };                    // выноски: {x, level}
    const overlaps = (list, a, b) => list.some(([s, e]) => !(b < s || a > e));
    const fits = (side, level, a, b, lx) =>
      !overlaps(labels[side][level], a, b)
      && !leaders[side].some((l) => l.level > level && l.x >= a && l.x <= b)
      && !labels[side].slice(0, level).some((list) => overlaps(list, lx, lx));

    const order = [...data.events].sort((a, b) => PRIORITY[a.importance] - PRIORITY[b.importance] || a.pos - b.pos);
    const historyEnd = bx(domain[1]);
    const placed = [];
    let flip = 0;
    for (const ev of order) {
      const x0 = bx(ev.pos);
      const x1 = ev.yearEnd != null ? bx(ev.yearEnd + 1) : x0;
      const great = ev.importance === 'великое';
      const yearText = ev.yearEnd != null ? `${ev.year}–${ev.yearEnd}` : `${ev.year}`;
      const nameText = great ? ev.name.toUpperCase() : ev.name;
      const w = Math.max(
        textWidth(yearText, yearFont, 2),
        great ? textWidth(nameText, greatFont, 1.5) : textWidth(nameText, nameFont)) + 14;
      // У конца истории подпись справа не поместится — скашиваем выноску влево, текст ставим слева
      const leftward = x0 + SHIFT + w > historyEnd - 8;
      const lx = leftward ? x0 - SHIFT : x0 + SHIFT;
      const [a, b] = leftward ? [lx - w - 10, lx + 6] : [lx - 6, lx + w + 10];

      const sides = flip++ % 2 === 0 ? ['up', 'down'] : ['down', 'up'];
      let slot = null;
      for (let level = 0; level < LEVELS.length && !slot; level++) {
        for (const side of sides) {
          if (fits(side, level, a, b, lx)) { slot = { side, level }; break; }
        }
      }
      if (slot) {
        labels[slot.side][slot.level].push([a, b]);
        leaders[slot.side].push({ x: lx, level: slot.level });
      }
      placed.push({ ev, x0, x1, slot, yearText, nameText, great, w, leftward });
    }
    layoutCache = { k: t.k, width, items: placed };
    return placed;
  }

  function renderEvents() {
    gEvents.replaceChildren();
    for (const { ev, x0: bx0, x1: bx1, slot, yearText, nameText, great, w, leftward } of layout()) {
      // Экранные координаты = координаты раскладки + текущий сдвиг
      const x0 = bx0 + t.x;
      const x1 = bx1 + t.x;
      if (x1 < -20 - w || x0 > width + 20) continue; // за краем — не рисуем
      const g = el('g', { class: `tl-event tl-${importanceClass(ev.importance)}` }, gEvents);

      if (x1 > x0) {
        el('line', { class: 'tl-span', x1: x0, x2: x1, y1: LINE_Y, y2: LINE_Y }, g);
        el('line', { class: 'tl-span-end', x1: x1, x2: x1, y1: LINE_Y - 4, y2: LINE_Y + 4 }, g);
      }

      if (slot) {
        // Выноска: прямо от точки, скос 45°, снова прямо до подписи
        const dir = slot.side === 'up' ? -1 : 1;
        const yStem = LINE_Y + dir * STEM;
        const yDiag = yStem + dir * SHIFT;
        const yLabel = LINE_Y + dir * LEVELS[slot.level];
        const lx = leftward ? x0 - SHIFT : x0 + SHIFT;
        el('path', {
          class: 'tl-leader',
          d: `M${x0},${LINE_Y + dir * 6}V${yStem}L${lx},${yDiag}V${yLabel}`,
        }, g);
        el('circle', { class: 'tl-leader-dot', cx: lx, cy: yLabel, r: 2.5 }, g);
        const textAttrs = leftward ? { x: lx - 10, 'text-anchor': 'end' } : { x: lx + 10 };
        const year = el('text', { class: 'tl-year', y: yLabel + 4, ...textAttrs }, g);
        year.textContent = yearText;
        const name = el('text', { class: great ? 'tl-name tl-name-great' : 'tl-name', y: yLabel + 20, ...textAttrs }, g);
        name.textContent = nameText;
      }

      if (great) {
        el('circle', { class: 'tl-node-ring', cx: x0, cy: LINE_Y, r: 8 }, g);
      }
      el('circle', { class: 'tl-node', cx: x0, cy: LINE_Y, r: NODE_R[ev.importance] || 3 }, g);
      // Невидимый круг побольше — по маленькой точке пальцем не попасть
      el('circle', { class: 'tl-hit', cx: x0, cy: LINE_Y, r: 13 }, g);
      interactive(g, `${ev.name} · ${ev.when}`, () => eventCard(ev));
    }
  }

  function importanceClass(importance) {
    return { 'малое': 'minor', 'важное': 'major', 'великое': 'great' }[importance] || 'minor';
  }

  // ---------- дорожки родов ----------
  const lanesTop = () => EVENTS_BOTTOM + LANES_GAP;
  const laneY = (i) => lanesTop() + i * LANE_H + 16; // где идёт линия рода

  function renderLanes() {
    gLanes.replaceChildren();
    const lanes = visibleClans();
    if (!lanes.length) return;
    el('line', { class: 'tl-lanes-sep', x1: 0, x2: width, y1: lanesTop() - LANES_GAP / 2, y2: lanesTop() - LANES_GAP / 2 }, gLanes);

    const yOf = new Map(lanes.map((c, i) => [c.id, laneY(i)]));
    const labelFont = `11px ${FONT_CAPS()}`;
    const personFont = `11px ${FONT_MONO()}`;

    lanes.forEach((c) => {
      const y = yOf.get(c.id);
      const x0 = sx(c.founded);
      const x1 = sx((c.extinct ?? data.now) + 0.5);
      const color = clanColor(c);
      const g = el('g', { class: 'tl-lane' }, gLanes);
      g.style.setProperty('--clan', color);

      // Ветвь — ломаная под 45° от линии родителя к началу своей линии (если родитель тоже включён)
      if (c.parent && yOf.has(c.parent)) {
        const py = yOf.get(c.parent);
        el('path', { class: 'tl-branch', d: `M${x0 - Math.abs(y - py)},${py}L${x0},${y}` }, g);
      }

      if (x1 >= -40 && x0 <= width + 40) {
        el('line', { class: 'tl-lane-line', x1: x0, x2: x1, y1: y, y2: y }, g);
        el('circle', { class: 'tl-lane-start', cx: x0, cy: y, r: 3 }, g);
        if (c.extinct != null) {
          // Угасший род: линия обрывается поперечной чертой
          el('line', { class: 'tl-lane-end', x1: x1, x2: x1, y1: y - 6, y2: y + 6 }, g);
        }
        // Название рода разрядкой, «прилипает» к левому краю, как у эпох
        const label = c.name.toUpperCase() + (c.extinct != null ? ` · УГАС В ${c.extinct}` : '');
        const w = textWidth(label, labelFont, 2);
        let lx = Math.max(x0, 6);
        if (lx + w > x1) lx = Math.max(x0, x1 - w);
        const name = el('text', { class: 'tl-lane-label', x: lx, y: y - 10 }, g);
        name.textContent = label;
        interactive(name, c.name, () => clanCard(c));
      }

      // Ключевые персонажи рода: кольца на линии, имена под ней (если есть место)
      let lastEnd = -Infinity;
      for (const person of [...c.people].filter((p) => p.year != null).sort((a, b) => a.year - b.year)) {
        const px = sx(person.year + 0.5);
        if (px < -60 || px > width + 60) continue;
        const pg = el('g', { class: 'tl-person' }, g);
        el('circle', { class: 'tl-person-ring', cx: px, cy: y, r: 4 }, pg);
        el('circle', { class: 'tl-hit', cx: px, cy: y, r: 12 }, pg);
        const w = textWidth(person.name, personFont);
        if (px - w / 2 > lastEnd + 8) {
          const label = el('text', { class: 'tl-person-name', x: px, y: y + 18, 'text-anchor': 'middle' }, pg);
          label.textContent = person.name;
          lastEnd = px + w / 2;
        }
        interactive(pg, `${person.name} · появился в ${person.year} году`, () => ({
          title: person.name, when: `${c.name} · появился в ${person.year} году`,
          summary: person.summary, url: person.url, linkText: 'Открыть страницу персонажа →',
        }));
      }

      // События рода — маленькие точки прямо на линии рода
      for (const ev of data.events) {
        if (!ev.clans.includes(c.id)) continue;
        const ex = sx(ev.pos);
        if (ex < -20 || ex > width + 20) continue;
        const eg = el('g', { class: `tl-lane-event tl-${importanceClass(ev.importance)}` }, g);
        el('circle', { class: 'tl-lane-dot', cx: ex, cy: y, r: ev.importance === 'малое' ? 2 : 3 }, eg);
        el('circle', { class: 'tl-hit', cx: ex, cy: y, r: 10 }, eg);
        interactive(eg, `${ev.name} · ${ev.when}`, () => eventCard(ev));
      }
    });
  }

  function clanCard(c) {
    const parent = c.parent ? clanById.get(c.parent) : null;
    return {
      title: c.name,
      when: [c.race, `основан в ${c.founded} году`, c.extinct != null ? `угас в ${c.extinct}` : 'род жив',
        parent ? `ветвь рода ${parent.name}` : null].filter(Boolean).join(' · '),
      summary: c.summary, url: c.url, linkText: 'Открыть страницу рода →',
    };
  }

  // ---------- связи между родами ----------
  /** Зигзаг от y1 до y2 — так рисуем конфликт. */
  function zigzag(px, y1, y2) {
    const step = 6;
    let d = `M${px},${y1}`;
    const dir = Math.sign(y2 - y1);
    for (let y = y1 + dir * step, i = 0; dir * (y2 - y) > 0; y += dir * step, i++) {
      d += `L${px + (i % 2 ? -4 : 4)},${y}`;
    }
    return `${d}L${px},${y2}`;
  }

  function renderRelations() {
    gRelations.replaceChildren();
    const lanes = visibleClans();
    if (lanes.length < 2) return;
    const yOf = new Map(lanes.map((c, i) => [c.id, laneY(i)]));
    for (const rel of data.relations) {
      if (!yOf.has(rel.a) || !yOf.has(rel.b)) continue;
      const ya = yOf.get(rel.a);
      const yb = yOf.get(rel.b);
      const [top, bottom] = [Math.min(ya, yb) + 5, Math.max(ya, yb) - 5];
      const kind = KIND_CLASS[rel.kind] || 'ally';
      const a = clanById.get(rel.a);
      const b = clanById.get(rel.b);
      const years = `${rel.from}–${rel.to ?? 'сейчас'}`;

      // Связь рисуем в год начала; если она закончилась — бледная отметка в год конца
      const points = [[rel.from, 'start']];
      if (rel.to != null) points.push([rel.to, 'end']);
      for (const [year, which] of points) {
        const px = sx(year + 0.5);
        if (px < -10 || px > width + 10) continue;
        const g = el('g', { class: `tl-rel tl-rel-${kind} tl-rel-${which}` }, gRelations);
        if (kind === 'marriage') {
          el('line', { x1: px - 2, x2: px - 2, y1: top, y2: bottom }, g);
          el('line', { x1: px + 2, x2: px + 2, y1: top, y2: bottom }, g);
        } else if (kind === 'conflict') {
          el('path', { d: zigzag(px, top, bottom) }, g);
        } else {
          el('line', { x1: px, x2: px, y1: top, y2: bottom }, g);
        }
        el('rect', { class: 'tl-hit', x: px - 8, y: top, width: 16, height: bottom - top }, g);
        const title = `${capitalize(rel.kind)}: ${a.name} и ${b.name}`;
        interactive(g, `${title}, ${years}`, () => ({
          title, when: which === 'end' ? `${years} · здесь связь закончилась` : years,
          summary: rel.event ? `Событие: ${rel.event}` : '',
          url: rel.eventUrl, linkText: 'Открыть событие →',
        }));
      }
    }
  }

  const capitalize = (s) => s.charAt(0).toUpperCase() + s.slice(1);

  // =====================================================================
  // Вертикальный режим (узкий экран, телефон)
  // =====================================================================
  //
  // Время идёт сверху вниз, страница листается обычной прокруткой — жесты одним пальцем мы не
  // перехватываем, это родная прокрутка телефона. Масштаб: щипок двумя пальцами или кнопки «−»/«+».
  // Нить — у левого края, слева годы, справа выноски с подписями. Роды — до трёх тонких колонок
  // у правого края, связи — горизонтальные чёрточки между колонками.
  //
  // Код намеренно отдельный от горизонтального: раскладка подписей здесь другая (одна колонка
  // подписей, сдвиг вниз вместо ярусов), а общие кусочки (карточки, звёздочка, зигзаг) переиспользуются.

  const VERTICAL_BELOW = 600;      // уже этого — вертикальный режим
  const V_TOP = 30;
  const V_LINE_X = 52;             // где идёт нить
  const V_LABEL_X = V_LINE_X + 34; // где начинаются подписи
  const V_COL_W = 22;              // расстояние между колонками родов
  const V_MAX_CLANS = 3;
  const V_LABEL_GAP = 40;          // высота одной подписи (год + название) с зазором
  const V_MAX_PUSH = 120;          // насколько далеко подпись может «съехать» вниз от своей точки

  let vertical = false;
  let vk = 1;                      // масштаб в вертикальном режиме
  let vBase = 4;                   // пикселей на год при vk = 1
  const vMaxK = () => Math.max(1, MAX_PX_PER_YEAR / vBase);
  const vy = (year) => V_TOP + (year - domain[0]) * vBase * vk;
  const vyear = (py) => domain[0] + (py - V_TOP) / (vBase * vk);
  const vClans = () => visibleClans().slice(0, V_MAX_CLANS);

  /** Какой год сейчас посередине экрана телефона (в координатах рисунка). */
  function vCenterYear() {
    const r = svg.getBoundingClientRect();
    return vyear(window.innerHeight / 2 - r.top);
  }

  /** Прокрутить страницу так, чтобы год {@code year} оказался на высоте {@code clientY} экрана. */
  function vScrollTo(year, clientY = window.innerHeight / 2) {
    const svgTop = svg.getBoundingClientRect().top + window.scrollY;
    window.scrollTo({ top: svgTop + vy(year) - clientY, behavior: 'instant' });
  }

  function vZoom(factor, clientY = window.innerHeight / 2) {
    const r = svg.getBoundingClientRect();
    const anchor = vyear(clientY - r.top); // год под пальцами (или в центре) должен остаться на месте
    vk = Math.min(vMaxK(), Math.max(1, vk * factor));
    renderVertical();
    vScrollTo(anchor, clientY);
    saveToUrlSoon();
  }

  function renderVertical() {
    height = Math.ceil(vy(domain[1]) + 30);
    svg.setAttribute('width', width);
    svg.setAttribute('height', height);
    svg.setAttribute('viewBox', `0 0 ${width} ${height}`);
    const lanes = vClans();
    const colX = (i) => width - 14 - (lanes.length - 1 - i) * V_COL_W;
    const labelRight = lanes.length ? colX(0) - 14 : width - 10;

    renderEpochsV();
    renderAxisV();
    renderLineV();
    renderNowV(labelRight);
    renderEventsV(labelRight);
    renderLanesV(lanes, colX);
    renderRelationsV(lanes, colX);
    const [y0, y1] = [vyear(-svg.getBoundingClientRect().top), vyear(window.innerHeight - svg.getBoundingClientRect().top)]
      .map((v) => Math.round(Math.max(minYear, Math.min(maxYear, v))));
    rangeLabel.textContent = `Годы ${y0}–${y1}`;
  }

  /** Эпохи: подложка во всю ширину; название «прилипает» к верху экрана, пока листаешь эпоху. */
  function renderEpochsV() {
    gEpochs.replaceChildren();
    gOverlay.replaceChildren();
    const visibleTop = Math.max(0, -svg.getBoundingClientRect().top);
    data.epochs.forEach((e, i) => {
      const y0 = vy(e.start);
      const y1 = vy(e.end == null ? domain[1] : e.end + 1);
      el('rect', { class: `tl-epoch tl-epoch-${i % 2}`, x: 0, y: y0, width, height: Math.max(0, y1 - y0) }, gEpochs);
      if (i > 0) el('line', { class: 'tl-epoch-edge', x1: 8, x2: width - 8, y1: y0, y2: y0 }, gEpochs);
      if (y1 - y0 < 24) return;
      // Строка названия эпохи. Пока листаешь эпоху, название «прилипает» к верху экрана
      // и получает тёмную подложку, чтобы читаться поверх подписей событий.
      const ly = Math.min(Math.max(y0 + 18, visibleTop + 18), y1 - 8);
      const sticky = ly > y0 + 18;
      const label = e.name.toUpperCase();
      if (sticky) {
        const w = textWidth(label, `11px ${FONT_CAPS()}`, 2.5);
        el('rect', { class: 'tl-epoch-plate', x: V_LABEL_X - 8, y: ly - 13, width: w + 16, height: 19 }, gOverlay);
      }
      const text = el('text', { class: 'tl-epoch-label', x: V_LABEL_X, y: ly }, sticky ? gOverlay : gEpochs);
      text.textContent = label;
    });
  }

  function renderAxisV() {
    gAxis.replaceChildren();
    const ppy = vBase * vk;
    let step = 1e6;
    outer: for (let mult = 1; mult <= 1e6; mult *= 10) {
      for (const base of [1, 2, 5]) {
        if (base * mult * ppy >= 48) { step = base * mult; break outer; }
      }
    }
    for (let year = Math.ceil(minYear / step) * step; year <= maxYear; year += step) {
      const py = vy(year);
      const label = el('text', { class: 'tl-tick', x: V_LINE_X - 14, y: py + 3, 'text-anchor': 'end' }, gAxis);
      label.textContent = year;
      el('line', { class: 'tl-tickmark', x1: V_LINE_X - 3, x2: V_LINE_X + 3, y1: py, y2: py }, gAxis);
    }
  }

  function renderLineV() {
    gLine.replaceChildren();
    const nowY = vy(data.now + 0.5);
    el('line', { class: 'tl-line', x1: V_LINE_X, x2: V_LINE_X, y1: vy(domain[0]), y2: nowY }, gLine);
    el('line', {
      class: 'tl-line-future', x1: V_LINE_X, x2: V_LINE_X, y1: nowY, y2: vy(domain[1]) - 4,
      'marker-end': 'url(#tl-arrow)',
    }, gLine);
  }

  function renderNowV(labelRight) {
    gNow.replaceChildren();
    const py = vy(data.now + 0.5);
    el('line', { class: 'tl-now-ray', x1: 14, x2: labelRight, y1: py, y2: py }, gNow);
    el('path', { class: 'tl-now-sparkle', d: sparkle(10, py, 4) }, gNow);
    el('path', { class: 'tl-now-sparkle', d: sparkle(labelRight + 4, py, 4) }, gNow);
    el('circle', { class: 'tl-now-halo', cx: V_LINE_X, cy: py, r: 40 }, gNow);
    el('circle', { class: 'tl-now-ring', cx: V_LINE_X, cy: py, r: 9 }, gNow);
    el('circle', { class: 'tl-now-dot', cx: V_LINE_X, cy: py, r: 4.5 }, gNow);
    const label = el('text', { class: 'tl-now-label', x: labelRight, y: py - 10, 'text-anchor': 'end' }, gNow);
    label.textContent = 'СЕЙЧАС';
    const sub = el('text', { class: 'tl-now-sub', x: labelRight, y: py + 18, 'text-anchor': 'end' }, gNow);
    sub.textContent = `год ${data.now}`;
  }

  /** Обрезать текст многоточием, чтобы он поместился в {@code maxW} пикселей. */
  function fit(text, font, maxW, spacing = 0) {
    if (textWidth(text, font, spacing) <= maxW) return text;
    let s = text;
    while (s.length > 1 && textWidth(s + '…', font, spacing) > maxW) s = s.slice(0, -1);
    return s + '…';
  }

  /**
   * Подписи событий — одной колонкой справа от нити. Идём сверху вниз; если подпись налезает
   * на предыдущую, сдвигаем её вниз, а выноска делает скос 45° и спускается к ней.
   * Съехала бы слишком далеко — оставляем только точку (название — по нажатию).
   */
  function renderEventsV(labelRight) {
    gEvents.replaceChildren();
    const yearFont = `13px ${FONT_CAPS()}`;
    const nameFont = `12px ${FONT_MONO()}`;
    const greatFont = `12px ${FONT_CAPS()}`;
    const maxW = labelRight - V_LABEL_X;
    let nextFree = -Infinity;
    const epochRows = data.epochs.map((e) => vy(e.start)); // под каждой границей эпохи — строка её названия
    for (const ev of [...data.events].sort((a, b) => a.pos - b.pos)) {
      const ny = vy(ev.pos);
      for (const ey of epochRows) {
        if (ey <= ny + 4) nextFree = Math.max(nextFree, ey + 40);
      }
      const ny1 = ev.yearEnd != null ? vy(ev.yearEnd + 1) : ny;
      const great = ev.importance === 'великое';
      const g = el('g', { class: `tl-event tl-${importanceClass(ev.importance)}` }, gEvents);

      if (ny1 > ny) {
        el('line', { class: 'tl-span', x1: V_LINE_X, x2: V_LINE_X, y1: ny, y2: ny1 }, g);
        el('line', { class: 'tl-span-end', x1: V_LINE_X - 4, x2: V_LINE_X + 4, y1: ny1, y2: ny1 }, g);
      }

      const labelY = Math.max(ny, nextFree);
      if (labelY - ny <= V_MAX_PUSH) {
        nextFree = labelY + V_LABEL_GAP;
        const d = Math.min(labelY - ny, 12); // скос 45°: сколько вниз, столько и вправо
        el('path', {
          class: 'tl-leader',
          d: `M${V_LINE_X + 6},${ny}H${V_LINE_X + 12}L${V_LINE_X + 12 + d},${ny + d}V${labelY}H${V_LABEL_X - 8}`,
        }, g);
        el('circle', { class: 'tl-leader-dot', cx: V_LABEL_X - 8, cy: labelY, r: 2.5 }, g);
        const year = el('text', { class: 'tl-year', x: V_LABEL_X, y: labelY + 4 }, g);
        year.textContent = ev.yearEnd != null ? `${ev.year}–${ev.yearEnd}` : `${ev.year}`;
        const name = el('text', { class: great ? 'tl-name tl-name-great' : 'tl-name', x: V_LABEL_X, y: labelY + 20 }, g);
        name.textContent = great ? fit(ev.name.toUpperCase(), greatFont, maxW, 1.5) : fit(ev.name, nameFont, maxW);
      }

      if (great) el('circle', { class: 'tl-node-ring', cx: V_LINE_X, cy: ny, r: 8 }, g);
      el('circle', { class: 'tl-node', cx: V_LINE_X, cy: ny, r: NODE_R[ev.importance] || 3 }, g);
      el('circle', { class: 'tl-hit', cx: V_LINE_X, cy: ny, r: 14 }, g);
      interactive(g, `${ev.name} · ${ev.when}`, () => eventCard(ev));
    }
  }

  /** Колонки родов: линия от основания вниз до угасания или «сейчас»; ветвь — скос 45° от родителя. */
  function renderLanesV(lanes, colX) {
    gLanes.replaceChildren();
    const xOf = new Map(lanes.map((c, i) => [c.id, colX(i)]));
    for (const c of lanes) {
      const cx = xOf.get(c.id);
      const y0 = vy(c.founded);
      const y1 = vy((c.extinct ?? data.now) + 0.5);
      const g = el('g', { class: 'tl-lane' }, gLanes);
      g.style.setProperty('--clan', clanColor(c));
      if (c.parent && xOf.has(c.parent)) {
        const px = xOf.get(c.parent);
        el('path', { class: 'tl-branch', d: `M${px},${y0 - Math.abs(cx - px)}L${cx},${y0}` }, g);
      }
      el('line', { class: 'tl-lane-line', x1: cx, x2: cx, y1: y0, y2: y1 }, g);
      el('circle', { class: 'tl-lane-start', cx, cy: y0, r: 3 }, g);
      if (c.extinct != null) el('line', { class: 'tl-lane-end', x1: cx - 6, x2: cx + 6, y1, y2: y1 }, g);
      // Название рода — вдоль колонки, сверху вниз
      const name = el('text', { class: 'tl-lane-label', x: cx + 6, y: y0 + 8, transform: `rotate(90 ${cx + 6} ${y0 + 8})` }, g);
      name.textContent = c.name.toUpperCase();
      interactive(name, c.name, () => clanCard(c));

      for (const person of c.people.filter((p) => p.year != null)) {
        const pg = el('g', { class: 'tl-person' }, g);
        const py = vy(person.year + 0.5);
        el('circle', { class: 'tl-person-ring', cx, cy: py, r: 4 }, pg);
        el('circle', { class: 'tl-hit', cx, cy: py, r: 12 }, pg);
        interactive(pg, `${person.name} · появился в ${person.year} году`, () => ({
          title: person.name, when: `${c.name} · появился в ${person.year} году`,
          summary: person.summary, url: person.url, linkText: 'Открыть страницу персонажа →',
        }));
      }
      for (const ev of data.events) {
        if (!ev.clans.includes(c.id)) continue;
        const eg = el('g', { class: `tl-lane-event tl-${importanceClass(ev.importance)}` }, g);
        const ey = vy(ev.pos);
        el('circle', { class: 'tl-lane-dot', cx, cy: ey, r: ev.importance === 'малое' ? 2 : 3 }, eg);
        el('circle', { class: 'tl-hit', cx, cy: ey, r: 10 }, eg);
        interactive(eg, `${ev.name} · ${ev.when}`, () => eventCard(ev));
      }
    }
  }

  /** Горизонтальный зигзаг от x1 до x2 — конфликт в вертикальном режиме. */
  function zigzagH(py, x1, x2) {
    let d = `M${x1},${py}`;
    for (let x = x1 + 5, i = 0; x < x2; x += 5, i++) d += `L${x},${py + (i % 2 ? -3 : 3)}`;
    return `${d}L${x2},${py}`;
  }

  function renderRelationsV(lanes, colX) {
    gRelations.replaceChildren();
    if (lanes.length < 2) return;
    const xOf = new Map(lanes.map((c, i) => [c.id, colX(i)]));
    for (const rel of data.relations) {
      if (!xOf.has(rel.a) || !xOf.has(rel.b)) continue;
      const [left, right] = [Math.min(xOf.get(rel.a), xOf.get(rel.b)) + 4, Math.max(xOf.get(rel.a), xOf.get(rel.b)) - 4];
      const kind = KIND_CLASS[rel.kind] || 'ally';
      const a = clanById.get(rel.a);
      const b = clanById.get(rel.b);
      const years = `${rel.from}–${rel.to ?? 'сейчас'}`;
      const points = [[rel.from, 'start']];
      if (rel.to != null) points.push([rel.to, 'end']);
      for (const [year, which] of points) {
        const py = vy(year + 0.5);
        const g = el('g', { class: `tl-rel tl-rel-${kind} tl-rel-${which}` }, gRelations);
        if (kind === 'marriage') {
          el('line', { x1: left, x2: right, y1: py - 2, y2: py - 2 }, g);
          el('line', { x1: left, x2: right, y1: py + 2, y2: py + 2 }, g);
        } else if (kind === 'conflict') {
          el('path', { d: zigzagH(py, left, right) }, g);
        } else {
          el('line', { x1: left, x2: right, y1: py, y2: py }, g);
        }
        el('rect', { class: 'tl-hit', x: left, y: py - 8, width: right - left, height: 16 }, g);
        const title = `${capitalize(rel.kind)}: ${a.name} и ${b.name}`;
        interactive(g, `${title}, ${years}`, () => ({
          title, when: which === 'end' ? `${years} · здесь связь закончилась` : years,
          summary: rel.event ? `Событие: ${rel.event}` : '',
          url: rel.eventUrl, linkText: 'Открыть событие →',
        }));
      }
    }
  }

  // Щипок двумя пальцами. Одним пальцем страница листается как обычно (touch-action: pan-y в CSS).
  const pointers = new Map();
  let pinchDist = null;
  svg.addEventListener('pointerdown', (e) => {
    if (vertical && e.pointerType === 'touch') pointers.set(e.pointerId, e);
  });
  svg.addEventListener('pointermove', (e) => {
    if (!vertical || !pointers.has(e.pointerId)) return;
    pointers.set(e.pointerId, e);
    if (pointers.size !== 2) return;
    const [p1, p2] = [...pointers.values()];
    const dist = Math.hypot(p1.clientX - p2.clientX, p1.clientY - p2.clientY);
    if (pinchDist) vZoom(dist / pinchDist, (p1.clientY + p2.clientY) / 2);
    pinchDist = dist;
  });
  const endPointer = (e) => {
    pointers.delete(e.pointerId);
    if (pointers.size < 2) pinchDist = null;
  };
  ['pointerup', 'pointercancel', 'pointerleave'].forEach((type) => svg.addEventListener(type, endPointer));

  // При прокрутке страницы: названия эпох «прилипают» к верху, диапазон лет и адрес обновляются
  let scrollFrame = 0;
  window.addEventListener('scroll', () => {
    if (!vertical || scrollFrame) return;
    scrollFrame = requestAnimationFrame(() => {
      scrollFrame = 0;
      renderEpochsV();
      const r = svg.getBoundingClientRect();
      const [y0, y1] = [vyear(-r.top), vyear(window.innerHeight - r.top)]
        .map((v) => Math.round(Math.max(minYear, Math.min(maxYear, v))));
      rangeLabel.textContent = `Годы ${y0}–${y1}`;
      saveToUrlSoon();
    });
  }, { passive: true });

  let saveTimer = 0;
  function saveToUrlSoon() {
    clearTimeout(saveTimer);
    saveTimer = setTimeout(saveToUrl, 300);
  }

  // ---------- переключатели родов ----------
  function buildClanToggles() {
    if (!clans.length) return;
    clansBox.hidden = false;
    const list = clansBox.querySelector('.tl-clans-list');
    for (const c of clans) {
      const label = document.createElement('label');
      label.className = 'tl-clan-toggle';
      label.style.marginLeft = `${c.depth * 1.25}rem`; // ветви — с отступом под родителем
      const box = document.createElement('input');
      box.type = 'checkbox';
      box.value = c.id;
      box.checked = enabled.has(c.id);
      const swatch = document.createElement('span');
      swatch.className = 'tl-swatch';
      swatch.style.background = clanColor(c);
      label.append(box, swatch, document.createTextNode(c.name));
      list.append(label);
    }
    clansBox.addEventListener('change', (e) => {
      if (e.target.type !== 'checkbox') return;
      const hint = clansBox.querySelector('.tl-clans-hint');
      hint.hidden = true;
      if (vertical && e.target.checked && enabled.size >= V_MAX_CLANS) {
        // На узком экране больше трёх колонок не поместится
        e.target.checked = false;
        hint.hidden = false;
        return;
      }
      if (e.target.checked) enabled.add(e.target.value);
      else enabled.delete(e.target.value);
      lanesChanged();
    });
    clansBox.addEventListener('click', (e) => {
      const action = e.target.closest('button')?.dataset.clans;
      if (!action) return;
      clans.forEach((c) => (action === 'all' ? enabled.add(c.id) : enabled.delete(c.id)));
      clansBox.querySelectorAll('input[type=checkbox]').forEach((box) => { box.checked = enabled.has(box.value); });
      lanesChanged();
    });
  }

  function lanesChanged() {
    legend.hidden = (vertical ? vClans() : visibleClans()).length < 2;
    resize();
    saveToUrl();
  }

  // ---------- подсказка и карточка ----------
  function placeNear(box, g) {
    const r = g.getBoundingClientRect();
    const v = viewport.getBoundingClientRect();
    const left = Math.min(Math.max(r.left - v.left, 8), v.width - box.offsetWidth - 8);
    box.style.left = `${left}px`;
    box.style.top = `${r.bottom - v.top + 8}px`;
  }

  /**
   * Делает элемент линии «живым»: подсказка при наведении и фокусе, карточка по щелчку и Enter.
   * cardOf — функция, которая вернёт содержимое карточки {title, when, summary, url, linkText}.
   */
  function interactive(g, tip, cardOf) {
    g.setAttribute('tabindex', 0);
    g.setAttribute('role', 'button');
    g.setAttribute('aria-label', tip);
    g.addEventListener('pointerenter', () => showTooltip(tip, g));
    g.addEventListener('pointerleave', hideTooltip);
    g.addEventListener('focus', () => showTooltip(tip, g));
    g.addEventListener('blur', hideTooltip);
    g.addEventListener('click', () => openCard(cardOf(), g));
    g.addEventListener('keydown', (e) => {
      if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); openCard(cardOf(), g); }
    });
  }

  function eventCard(ev) {
    return {
      title: ev.name, when: [ev.when, ev.place].filter(Boolean).join(' · '),
      summary: ev.summary, url: ev.url, linkText: 'Открыть запись →',
    };
  }

  function showTooltip(text, g) {
    tooltip.textContent = text;
    tooltip.hidden = false;
    placeNear(tooltip, g);
  }

  function hideTooltip() {
    tooltip.hidden = true;
  }

  let cardOpener = null;
  function openCard(info, g) {
    hideTooltip();
    card.querySelector('.tl-card-when').textContent = info.when || '';
    card.querySelector('.tl-card-title').textContent = info.title;
    card.querySelector('.tl-card-summary').textContent = info.summary || '';
    const link = card.querySelector('.tl-card-link');
    link.hidden = !info.url;
    if (info.url) {
      link.href = info.url;
      link.textContent = info.linkText || 'Открыть запись →';
    }
    card.hidden = false;
    placeNear(card, g);
    cardOpener = g;
    card.querySelector('.tl-card-close').focus();
  }

  function closeCard() {
    if (card.hidden) return;
    card.hidden = true;
    // Возвращаем фокус туда, откуда открыли — важно для работы с клавиатуры
    if (cardOpener && cardOpener.isConnected) cardOpener.focus();
  }
  card.querySelector('.tl-card-close').addEventListener('click', closeCard);
  document.addEventListener('keydown', (e) => { if (e.key === 'Escape') closeCard(); });
  document.addEventListener('pointerdown', (e) => {
    if (!card.hidden && !card.contains(e.target) && !e.target.closest('[role=button]')) closeCard();
  });

  // ---------- масштаб и прокрутка ----------
  const zoom = d3.zoom()
    .scaleExtent([1, 1])
    .clickDistance(4) // сдвинул мышь меньше чем на 4px — это щелчок, а не перетаскивание
    .on('zoom', (e) => {
      t = e.transform;
      closeCard();
      hideTooltip();
      render();
    })
    .on('end', saveToUrl);
  const selection = d3.select(svg);

  function resize() {
    const wasVertical = vertical;
    const center = !width ? null : wasVertical ? vCenterYear() : syear(width / 2);
    const k = t.k;
    width = viewport.clientWidth;
    vertical = width < VERTICAL_BELOW;
    root.classList.toggle('tl-vertical', vertical);
    if (vertical) {
      selection.on('.zoom', null); // d3-zoom выключаем: на телефоне листает сама страница
      vBase = Math.max(2, (window.innerHeight * 1.5) / (domain[1] - domain[0]));
      renderVertical();
      if (center != null) vScrollTo(center);
      return;
    }
    const lanes = visibleClans().length;
    height = lanes ? lanesTop() + lanes * LANE_H + PAD_BOTTOM : EVENTS_BOTTOM + PAD_BOTTOM;
    svg.setAttribute('width', width);
    svg.setAttribute('height', height);
    svg.setAttribute('viewBox', `0 0 ${width} ${height}`);
    x = linear(domain, [0, width]);
    const maxK = Math.max(1, MAX_PX_PER_YEAR / (width / (domain[1] - domain[0])));
    zoom.scaleExtent([1, maxK])
      .extent([[0, 0], [width, height]])
      .translateExtent([[0, 0], [width, height]]);
    selection.call(zoom);
    if (center != null) jumpTo(center, k, false);
    else render();
  }

  /** Поставить год {@code year} в центр экрана при масштабе {@code k}. */
  function jumpTo(year, k, animate) {
    const target = d3.zoomIdentity.translate(width / 2 - k * x(year), 0).scale(k);
    (animate && !reducedMotion ? selection.transition().duration(450) : selection).call(zoom.transform, target);
  }

  function zoomBy(factor) {
    if (vertical) {
      vZoom(factor);
      return;
    }
    (reducedMotion ? selection : selection.transition().duration(250)).call(zoom.scaleBy, factor, [width / 2, 0]);
  }

  // Колесо мыши по умолчанию в d3-zoom масштабирует. Горизонтальную прокрутку тачпада превращаем в сдвиг.
  selection.on('wheel.pan', (e) => {
    if (vertical) {
      // Узкое окно на компьютере: Ctrl + колесо (и щипок на тачпаде) — масштаб, просто колесо — прокрутка
      if (e.ctrlKey) {
        e.preventDefault();
        vZoom(e.deltaY < 0 ? 1.15 : 1 / 1.15, e.clientY);
      }
      return;
    }
    if (Math.abs(e.deltaX) > Math.abs(e.deltaY)) {
      e.preventDefault();
      selection.call(zoom.translateBy, -e.deltaX / t.k, 0);
    }
  });

  root.querySelector('.tl-toolbar').addEventListener('click', (e) => {
    const action = e.target.closest('button')?.dataset.action;
    if (action === 'zoom-in') zoomBy(1.6);
    if (action === 'zoom-out') zoomBy(1 / 1.6);
    if (vertical) {
      if (action === 'all') { vk = 1; renderVertical(); vScrollTo(domain[0], 0); }
      if (action === 'now') vScrollTo(data.now);
      return;
    }
    if (action === 'all') jumpTo((domain[0] + domain[1]) / 2, 1, true);
    if (action === 'now') jumpTo(data.now, Math.max(1, span / 40), true);
  });

  viewport.addEventListener('keydown', (e) => {
    if (e.target !== viewport) return;
    if (vertical) {
      if (e.key === '+' || e.key === '=') zoomBy(1.6);
      else if (e.key === '-') zoomBy(1 / 1.6);
      else return; // стрелки вверх-вниз — обычная прокрутка страницы
      e.preventDefault();
      return;
    }
    const stepPx = width / 8;
    if (e.key === 'ArrowLeft') selection.call(zoom.translateBy, stepPx / t.k, 0);
    else if (e.key === 'ArrowRight') selection.call(zoom.translateBy, -stepPx / t.k, 0);
    else if (e.key === '+' || e.key === '=') zoomBy(1.6);
    else if (e.key === '-') zoomBy(1 / 1.6);
    else return;
    e.preventDefault();
  });

  // ---------- состояние в адресе ----------
  function saveToUrl() {
    // Собираем адрес руками: URLSearchParams превратил бы запятые в «%2C», а ссылкой делятся люди
    const center = vertical ? vCenterYear() : syear(width / 2);
    let hash = `#god=${center.toFixed(1)}&m=${(vertical ? vk : t.k).toFixed(2)}`;
    if (enabled.size) hash += `&rody=${[...enabled].join(',')}`;
    history.replaceState(null, '', hash);
  }

  function readFromUrl() {
    const params = new URLSearchParams(location.hash.slice(1));
    for (const id of (params.get('rody') || '').split(',')) {
      if (clanById.has(id)) enabled.add(id);
    }
    const year = parseFloat(params.get('god'));
    const k = parseFloat(params.get('m'));
    return Number.isFinite(year) ? { year, k: Number.isFinite(k) ? k : 1 } : null;
  }

  // ---------- запуск ----------
  // При перезагрузке браузер сам прокручивает страницу туда, где она была, — и перебивает год из адреса
  if ('scrollRestoration' in history) history.scrollRestoration = 'manual';
  const fromUrl = readFromUrl(); // заодно включает роды из адреса
  buildClanToggles();
  resize();
  legend.hidden = (vertical ? vClans() : visibleClans()).length < 2;
  if (fromUrl && vertical) {
    vk = Math.min(vMaxK(), Math.max(1, fromUrl.k));
    renderVertical();
    vScrollTo(fromUrl.year);
  } else if (fromUrl) {
    jumpTo(fromUrl.year, fromUrl.k, false);
  }
  new ResizeObserver(() => { if (viewport.clientWidth !== width) resize(); }).observe(viewport);
})();
