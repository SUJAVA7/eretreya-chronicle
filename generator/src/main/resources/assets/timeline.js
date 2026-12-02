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
 *
 * На телефоне линия та же, горизонтальная: открывается крупнее (последние лет сорок), палец вбок
 * двигает её, щипок меняет масштаб, а карточка события встаёт под линией во всю ширину.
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
    legend.hidden = visibleClans().length < 2;
    resize();
    saveToUrl();
  }

  // ---------- подсказка и карточка ----------
  // На телефоне карточка не всплывает рядом с отметкой (на узком экране она закрыла бы полэкрана),
  // а встаёт под линией во всю ширину — это делает style.css. Здесь только не двигаем её.
  const phone = window.matchMedia('(max-width: 40rem)');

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
    // Подсказка — только для мыши: пальцем «навести» нельзя, касание сразу открывает карточку
    g.addEventListener('pointerenter', (e) => { if (e.pointerType === 'mouse') showTooltip(tip, g); });
    g.addEventListener('pointerleave', hideTooltip);
    g.addEventListener('focus', () => { if (!phone.matches) showTooltip(tip, g); });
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
    cardOpener = g;
    if (phone.matches) {
      card.style.left = '';
      card.style.top = '';
      card.querySelector('.tl-card-close').focus({ preventScroll: true });
      // Карточка под линией могла оказаться ниже края экрана — подкручиваем страницу ровно настолько
      card.scrollIntoView({ block: 'nearest', behavior: reducedMotion ? 'auto' : 'smooth' });
    } else {
      placeNear(card, g);
      card.querySelector('.tl-card-close').focus();
    }
  }

  function closeCard() {
    if (card.hidden) return;
    card.hidden = true;
    // Возвращаем фокус туда, откуда открыли — важно для работы с клавиатуры
    if (cardOpener && cardOpener.isConnected) cardOpener.focus({ preventScroll: true });
  }
  card.querySelector('.tl-card-close').addEventListener('click', closeCard);
  document.addEventListener('keydown', (e) => { if (e.key === 'Escape') closeCard(); });
  document.addEventListener('pointerdown', (e) => {
    if (!card.hidden && !card.contains(e.target) && !e.target.closest('[role=button]')) closeCard();
  });

  // ---------- масштаб и прокрутка ----------
  let saveTimer = 0;
  function saveToUrlSoon() {
    // Адрес обновляем не на каждое движение, а когда линия «успокоилась»: Safari не любит
    // больше сотни history.replaceState за полминуты и начинает выдавать ошибки
    clearTimeout(saveTimer);
    saveTimer = setTimeout(saveToUrl, 300);
  }

  const zoom = d3.zoom()
    .scaleExtent([1, 1])
    .clickDistance(4) // сдвинул мышь меньше чем на 4px — это щелчок, а не перетаскивание
    // Пальцы обрабатываем сами (см. ниже), d3-zoom достаются мышь, колесо и тачпад
    .filter((e) => !e.type.startsWith('touch') && (!e.ctrlKey || e.type === 'wheel') && !e.button)
    .on('zoom', (e) => {
      if (e.transform.k === t.k && e.transform.x === t.x) return; // ничего не сдвинулось
      t = e.transform;
      closeCard();
      hideTooltip();
      render();
    })
    .on('end', saveToUrlSoon);
  const selection = d3.select(svg);

  /*
   * Касания (телефон, планшет).
   *
   * Почему не d3-zoom: он на касании запрещает странице прокручиваться, и если палец попал на линию,
   * страницу уже не пролистать. Поэтому так: в CSS у экрана touch-action: pan-y — вертикальный жест
   * браузер забирает себе (обычная прокрутка) и присылает нам pointercancel, а горизонтальный
   * остаётся нам. Одним пальцем вбок — двигаем линию, двумя — щипок, масштаб вокруг точки между пальцами.
   */
  const touches = new Map(); // id пальца → {x, y}
  let pinchDist = null;
  let dragFrom = null;       // где палец коснулся; линию двигаем, только когда он ушёл дальше 6px
  svg.addEventListener('pointerdown', (e) => {
    if (e.pointerType !== 'touch') return;
    touches.set(e.pointerId, { x: e.clientX, y: e.clientY });
    dragFrom = touches.size === 1 ? e.clientX : null;
    pinchDist = null;
  });
  svg.addEventListener('pointermove', (e) => {
    const prev = touches.get(e.pointerId);
    if (!prev) return;
    const now = { x: e.clientX, y: e.clientY };
    if (touches.size === 1) {
      // Мелкая дрожь пальца при нажатии — не перетаскивание, иначе не сработает нажатие на отметку
      if (dragFrom != null && Math.abs(now.x - dragFrom) < 6) return;
      dragFrom = null;
      selection.call(zoom.translateBy, (now.x - prev.x) / t.k, 0);
    } else if (touches.size === 2) {
      const [a, b] = [...touches].map(([id, p]) => (id === e.pointerId ? now : p));
      const dist = Math.hypot(a.x - b.x, a.y - b.y);
      const mid = (a.x + b.x) / 2 - svg.getBoundingClientRect().left;
      if (pinchDist) selection.call(zoom.scaleBy, dist / pinchDist, [mid, 0]);
      pinchDist = dist;
    }
    touches.set(e.pointerId, now);
  });
  const releaseTouch = (e) => {
    touches.delete(e.pointerId);
    pinchDist = null;
    dragFrom = null;
  };
  ['pointerup', 'pointercancel'].forEach((type) => svg.addEventListener(type, releaseTouch));

  function resize() {
    const center = width ? syear(width / 2) : null;
    const k = t.k;
    width = viewport.clientWidth;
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

  /**
   * Сколько лет показывать «с порога» и по кнопке «Сейчас»: около 9 px на год. На компьютере это обычно
   * вся история, а на телефоне — лет сорок: вся история на узком экране превращается в кашу.
   */
  const visibleYears = () => Math.max(40, width / 9);
  const kForYears = (years) => Math.max(1, (domain[1] - domain[0]) / years);

  /** Показать последние годы: «сейчас» — на 70% ширины, справа остаётся немного будущего. */
  function showNow(k, animate) {
    const years = (domain[1] - domain[0]) / k;
    jumpTo(data.now + 0.5 - years * 0.2, k, animate);
  }

  function zoomBy(factor) {
    (reducedMotion ? selection : selection.transition().duration(250)).call(zoom.scaleBy, factor, [width / 2, 0]);
  }

  // Колесо мыши по умолчанию в d3-zoom масштабирует. Горизонтальную прокрутку тачпада превращаем в сдвиг.
  selection.on('wheel.pan', (e) => {
    if (Math.abs(e.deltaX) > Math.abs(e.deltaY)) {
      e.preventDefault();
      selection.call(zoom.translateBy, -e.deltaX / t.k, 0);
    }
  });

  root.querySelector('.tl-toolbar').addEventListener('click', (e) => {
    const action = e.target.closest('button')?.dataset.action;
    if (action === 'zoom-in') zoomBy(1.6);
    if (action === 'zoom-out') zoomBy(1 / 1.6);
    if (action === 'all') jumpTo((domain[0] + domain[1]) / 2, 1, true);
    if (action === 'now') showNow(Math.max(kForYears(visibleYears()), span / 40), true);
  });

  viewport.addEventListener('keydown', (e) => {
    if (e.target !== viewport) return;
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
    let hash = `#god=${syear(width / 2).toFixed(1)}&m=${t.k.toFixed(2)}`;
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
  const fromUrl = readFromUrl(); // заодно включает роды из адреса
  buildClanToggles();
  resize();
  legend.hidden = visibleClans().length < 2;
  if (fromUrl) {
    jumpTo(fromUrl.year, fromUrl.k, false);
  } else {
    // Без адреса: на компьютере — вся история; на телефоне — последние годы, «сейчас» ближе к правому краю
    const k = kForYears(visibleYears());
    if (phone.matches && k > 1) showNow(k, false);
  }
  new ResizeObserver(() => { if (viewport.clientWidth !== width) resize(); }).observe(viewport);
})();
