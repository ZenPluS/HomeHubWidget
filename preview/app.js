import { STRINGS, conditionText, uvLevel, aqiLevel, compassLabel, formatDuration } from './i18n.js';
import { fetchWeather, sampleWeather, iconUrl, reverseGeocode, searchCity } from './weather.js';
import { CALENDARS, buildSampleEvents, nextAlarm } from './sample-data.js';
import { themeVars, seedFromCanvas, argbFromHex, hexFromArgb } from './theme.js';

const STORE_KEY = 'homehubwidget.preview.v1';
const GRID = { width: 388, height: 576, rows: 5 };
const INSET = 6;
const FALLBACK_CITY = { name: 'Roma', lat: 41.8933, lon: 12.4829 };
const SECTIONS = {
  weather: 'partly_cloudy_day',
  alarm: 'alarm',
  calendar: 'calendar_month',
  hourly: 'schedule',
  daily: 'calendar_today',
  details: 'info',
};
const SIZE_PRESETS = [[2, 1], [2, 2], [3, 2], [4, 1], [4, 2], [4, 3], [4, 4], [4, 5], [5, 3], [5, 5]];

const WALLPAPERS = [
  { name: 'Oceano', base: '#0b2a4a', blobs: [['#1f6fb2', .15, .15, .75], ['#4fb3d9', .9, .35, .55], ['#0e4d6e', .25, .8, .7], ['#9bd3e8', .75, .95, .35]] },
  { name: 'Tramonto', base: '#3a1a2e', blobs: [['#e0703c', .2, .2, .7], ['#f2a65a', .85, .45, .5], ['#a83d5c', .3, .85, .7], ['#f7c98b', .75, .95, .35]] },
  { name: 'Foresta', base: '#10261a', blobs: [['#3f7d4e', .15, .2, .7], ['#8fbf6a', .85, .4, .5], ['#1f4d33', .4, .85, .75], ['#c8d98f', .8, .95, .3]] },
  { name: 'Lavanda', base: '#241a3d', blobs: [['#7b61c9', .2, .2, .7], ['#c6a4f0', .85, .4, .5], ['#4b3a8f', .3, .85, .7], ['#f0c4e4', .75, .95, .35]] },
  { name: 'Sabbia', base: '#3b2f22', blobs: [['#b08a5b', .2, .2, .7], ['#e3c79c', .8, .4, .55], ['#7a5a3a', .35, .85, .7], ['#f2e2c4', .8, .95, .35]] },
  { name: 'Ardesia', base: '#1c2226', blobs: [['#56636b', .2, .2, .7], ['#8fa3ad', .85, .4, .5], ['#2e3a40', .35, .85, .7], ['#c9d3d8', .8, .95, .3]] },
];

const DEFAULTS = {
  unit: 'C',
  locMode: 'gps',
  city: null,
  theme: 'auto',
  lang: 'it',
  cols: 4,
  widget: { col: 0, row: 0, w: 4, h: 4 },
  wallpaper: 0,
  customWall: null,
  customSeed: null,
  seedOverride: null,
  showAllDay: true,
  calendars: { work: true, personal: true, birthdays: true, travel: true },
  order: ['weather', 'alarm', 'calendar', 'hourly', 'daily', 'details'],
  calPermission: true,
  simAlarm: true,
  simEvents: true,
  dataMode: 'real',
};

const $ = (sel) => document.querySelector(sel);
const clamp = (v, lo, hi) => Math.min(hi, Math.max(lo, v));
const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const cap = (s) => s.charAt(0).toUpperCase() + s.slice(1);

const S = load();
const rt = {
  dark: false,
  scale: 0.8,
  wallUrls: [],
  wallSeeds: [],
  seed: 0,
  weather: null,
  loading: false,
  place: '',
  locSource: null,
  gpsStatus: 'unknown',
  gpsCoords: null,
  events: buildSampleEvents(new Date()),
  alarm: nextAlarm(new Date()),
  search: { q: '', results: null, busy: false, seq: 0, timer: 0 },
};

/* ---------- State ---------- */

function load() {
  const d = structuredClone(DEFAULTS);
  try {
    const saved = JSON.parse(localStorage.getItem(STORE_KEY) || '{}');
    for (const [k, v] of Object.entries(saved)) {
      if (!(k in d)) continue;
      const nested = v && typeof v === 'object' && !Array.isArray(v) && d[k] && typeof d[k] === 'object';
      d[k] = nested ? { ...d[k], ...v } : v;
    }
  } catch { /* corrupted storage: use defaults */ }
  const ids = Object.keys(SECTIONS);
  if (!Array.isArray(d.order) || d.order.length !== ids.length || !ids.every((id) => d.order.includes(id))) {
    d.order = [...ids];
  }
  clampWidget(d);
  return d;
}

function save() {
  try {
    localStorage.setItem(STORE_KEY, JSON.stringify(S));
  } catch {
    S.customWall = null;
    localStorage.setItem(STORE_KEY, JSON.stringify(S));
  }
}

function clampWidget(st = S) {
  const g = st.widget;
  g.w = clamp(g.w, 2, st.cols);
  g.h = clamp(g.h, 1, GRID.rows);
  g.col = clamp(g.col, 0, st.cols - g.w);
  g.row = clamp(g.row, 0, GRID.rows - g.h);
}

/* ---------- Formatting ---------- */

const L = () => STRINGS[S.lang];
const fmt = (date, opts, tz) => new Intl.DateTimeFormat(L().locale, tz ? { ...opts, timeZone: tz } : opts).format(date);
const fmtTime = (d, tz) => fmt(d, { hour: 'numeric', minute: '2-digit' }, tz);
const fmtHour = (d, tz) => fmt(d, { hour: 'numeric' }, tz);
const dayKey = (d, tz) => new Intl.DateTimeFormat('en-CA', { year: 'numeric', month: '2-digit', day: '2-digit', ...(tz ? { timeZone: tz } : {}) }).format(d);
const toUnit = (c) => (S.unit === 'F' ? (c * 9) / 5 + 32 : c);
const T = (c) => `${Math.round(toUnit(c))}°`;
const wind = (kmh) => (S.unit === 'F' ? { v: Math.round(kmh / 1.609), u: 'mph' } : { v: Math.round(kmh), u: 'km/h' });

function dayLabel(d, tz, weekday = 'short') {
  const now = new Date();
  const k = dayKey(d, tz);
  if (k === dayKey(now, tz)) return L().today;
  if (k === dayKey(new Date(now.getTime() + 864e5), tz)) return L().tomorrow;
  return cap(fmt(d, { weekday }, tz));
}

/* ---------- Theme & wallpaper ---------- */

const mql = matchMedia('(prefers-color-scheme: dark)');

function paintWallpaper(def, w = 412, h = 915) {
  const c = document.createElement('canvas');
  c.width = w;
  c.height = h;
  const g = c.getContext('2d');
  g.fillStyle = def.base;
  g.fillRect(0, 0, w, h);
  for (const [color, x, y, r] of def.blobs) {
    const grd = g.createRadialGradient(x * w, y * h, 0, x * w, y * h, r * Math.max(w, h));
    grd.addColorStop(0, color);
    grd.addColorStop(1, `${color}00`);
    g.fillStyle = grd;
    g.fillRect(0, 0, w, h);
  }
  return c;
}

const wallUrl = () => (S.wallpaper === 'custom' && S.customWall ? S.customWall : rt.wallUrls[S.wallpaper] ?? rt.wallUrls[0]);

function applyTheme() {
  rt.dark = S.theme === 'dark' || (S.theme === 'auto' && mql.matches);
  const wallSeed = S.wallpaper === 'custom' && S.customSeed ? argbFromHex(S.customSeed) : rt.wallSeeds[S.wallpaper] ?? rt.wallSeeds[0];
  rt.seed = S.seedOverride ? argbFromHex(S.seedOverride) : wallSeed;
  const style = document.documentElement.style;
  for (const [k, v] of Object.entries(themeVars(rt.seed, rt.dark))) style.setProperty(k, v);
  document.documentElement.dataset.dark = rt.dark ? '1' : '0';
  document.documentElement.lang = S.lang;
  $('#wall').style.backgroundImage = `url(${wallUrl()})`;
}

async function onUpload(file) {
  const url = URL.createObjectURL(file);
  try {
    const img = new Image();
    img.src = url;
    await img.decode();
    const c = document.createElement('canvas');
    c.width = 412;
    c.height = 915;
    const s = Math.max(c.width / img.width, c.height / img.height);
    const dw = img.width * s;
    const dh = img.height * s;
    c.getContext('2d').drawImage(img, (c.width - dw) / 2, (c.height - dh) / 2, dw, dh);
    S.customWall = c.toDataURL('image/jpeg', 0.85);
    S.customSeed = hexFromArgb(seedFromCanvas(c));
    S.wallpaper = 'custom';
    S.seedOverride = null;
    commit(true);
  } catch {
    toast('Immagine non valida');
  } finally {
    URL.revokeObjectURL(url);
  }
}

function computeScale() {
  rt.scale = clamp((window.innerHeight - 120) / 935, 0.5, 1);
  document.documentElement.style.setProperty('--s', rt.scale.toFixed(3));
}

/* ---------- Location & weather ---------- */

function getPosition() {
  return new Promise((resolve, reject) => {
    if (!navigator.geolocation) {
      reject({ code: 2 });
      return;
    }
    navigator.geolocation.getCurrentPosition(resolve, reject, { enableHighAccuracy: false, timeout: 10000, maximumAge: 600000 });
  });
}

async function resolveLocation() {
  if (S.locMode === 'city' && S.city) return { ...S.city, source: 'city' };
  if (S.locMode === 'gps') {
    try {
      if (!rt.gpsCoords) {
        const pos = await getPosition();
        rt.gpsCoords = { lat: pos.coords.latitude, lon: pos.coords.longitude };
      }
      rt.gpsStatus = 'granted';
      let name = null;
      try {
        name = await reverseGeocode(rt.gpsCoords.lat, rt.gpsCoords.lon, S.lang);
      } catch { /* keep coordinates as label */ }
      return { ...rt.gpsCoords, name: name || `${rt.gpsCoords.lat.toFixed(2)}, ${rt.gpsCoords.lon.toFixed(2)}`, source: 'gps' };
    } catch (err) {
      rt.gpsStatus = err?.code === 1 ? 'denied' : 'unavailable';
      toast(L().gpsFailed);
    }
  }
  return { ...(S.city || FALLBACK_CITY), source: 'fallback' };
}

async function refreshWeather() {
  if (rt.loading) return;
  rt.loading = true;
  renderAll();
  try {
    if (S.dataMode === 'sample') {
      rt.weather = sampleWeather();
      rt.place = S.locMode === 'city' && S.city ? S.city.name : 'Milano';
      rt.locSource = S.locMode === 'city' ? 'city' : 'gps';
    } else {
      const loc = await resolveLocation();
      rt.place = loc.name;
      rt.locSource = loc.source;
      try {
        rt.weather = await fetchWeather(loc.lat, loc.lon);
      } catch (err) {
        console.warn('Weather fetch failed', err);
        rt.weather = sampleWeather();
        toast(L().weatherFailed);
      }
    }
  } finally {
    rt.loading = false;
    renderAll();
  }
}

/* ---------- Widget sections ---------- */

const sizeClass = (W) => (W < 160 ? 'xs' : W < 250 ? 'sm' : W < 340 ? 'md' : 'lg');

function secWeather(c) {
  const { L: t, wx } = c;
  if (!wx) {
    return `<div class="tile hero"><div class="hero-loading"><span class="msr spin">progress_activity</span>${esc(t.loadingWeather)}</div></div>`;
  }
  const cur = wx.current;
  const today = wx.daily[0];
  const icon = iconUrl(cur.code, cur.isDay, rt.dark);
  const cond = esc(conditionText(t, cur.code, cur.isDay));
  const minmax = `${t.max} ${T(today.maxC)} · ${t.min} ${T(today.minC)}`;
  const feels = `${t.feelsLike} ${T(cur.feelsC)}`;
  const place = esc(rt.place || '—');
  const locIcon = rt.locSource === 'gps' ? 'near_me' : 'location_on';

  if (c.size === 'xs') {
    return `<div class="tile hero hero-compact hero-xs" data-action="open-weather">
      <div class="row"><img class="wx" src="${icon}" alt=""><span class="temp">${T(cur.tempC)}</span></div>
      <div class="sub">${T(today.maxC)} / ${T(today.minC)}</div>
    </div>`;
  }
  if (c.size === 'sm' || c.short) {
    return `<div class="tile hero hero-compact" data-action="open-weather">
      <img class="wx" src="${icon}" alt="">
      <span class="temp">${T(cur.tempC)}</span>
      <div class="hero-side">
        <div class="cond">${cond}</div>
        <div class="sub">${minmax}</div>
        ${c.size === 'sm' ? '' : `<div class="sub">${feels} · ${place}</div>`}
      </div>
    </div>`;
  }
  const refreshIcon = rt.loading ? '<span class="msr spin">progress_activity</span>' : '<span class="msr">refresh</span>';
  return `<div class="tile hero ${c.size}" data-action="open-weather">
    <div class="hero-top">
      <span class="loc"><span class="msr fill">${locIcon}</span><span>${place}</span></span>
      <span class="grow"></span>
      ${c.size === 'lg' ? `<span class="updated">${esc(t.updated(fmtTime(wx.updatedAt)))}</span>` : ''}
      <button class="icon-btn" data-action="refresh" title="Aggiorna">${refreshIcon}</button>
      <button class="icon-btn" data-action="open-settings" title="Impostazioni"><span class="msr">settings</span></button>
    </div>
    <div class="hero-main">
      <span class="temp">${T(cur.tempC)}</span>
      <img class="hero-icon" src="${icon}" alt="">
    </div>
    <div class="cond">${cond}</div>
    <div class="sub">${minmax} · ${feels}</div>
  </div>`;
}

function secAlarm(c) {
  const t = c.L;
  if (!S.simAlarm) {
    return `<div class="tile alarm none" data-action="open-clock">
      <div class="alarm-ic"><span class="msr">alarm_off</span></div>
      <div class="alarm-txt"><div class="alarm-title">${esc(t.noAlarm)}</div>${c.size === 'xs' ? '' : `<div class="alarm-sub">${esc(t.noAlarmSub)}</div>`}</div>
    </div>`;
  }
  const now = new Date();
  if (rt.alarm <= now) rt.alarm = nextAlarm(now);
  const a = rt.alarm;
  const sub = c.size === 'xs' ? '' : `${dayLabel(a)} · ${t.inTime(formatDuration(t, a - now))}`;
  return `<div class="tile alarm" data-action="open-clock">
    <div class="alarm-ic"><span class="msr fill">alarm</span></div>
    <div class="alarm-txt"><div class="alarm-time">${esc(fmtTime(a))}</div>${sub ? `<div class="alarm-sub">${esc(sub)}</div>` : ''}</div>
    ${c.size === 'md' || c.size === 'lg' ? '<span class="msr chev">chevron_right</span>' : ''}
  </div>`;
}

function visibleEvents() {
  if (!S.simEvents) return [];
  const now = new Date();
  const limit = new Date(now);
  limit.setHours(0, 0, 0, 0);
  limit.setDate(limit.getDate() + 7);
  return rt.events
    .filter((e) => S.calendars[e.cal] !== false && (S.showAllDay || !e.allDay) && e.end > now && e.start < limit)
    .sort((a, b) => dayKey(a.start).localeCompare(dayKey(b.start)) || (b.allDay ? 1 : 0) - (a.allDay ? 1 : 0) || a.start - b.start);
}

function eventItem(e, c) {
  const t = c.L;
  const now = new Date();
  const cal = CALENDARS.find((x) => x.id === e.cal);
  const loc = e.loc?.[S.lang];
  const ongoing = !e.allDay && e.start <= now && e.end > now;
  const soon = !e.allDay && !ongoing && e.start - now < 864e5;
  const time = e.allDay ? t.allDay : `${fmtTime(e.start)} – ${fmtTime(e.end)}`;
  const inline = c.size === 'xs' || c.size === 'sm';
  const meta = [];
  let chip = '';
  if (ongoing) {
    if (inline) meta.push(`<span class="inline-chip">${esc(t.inProgress)}</span>`);
    else meta.push(esc(time));
    meta.push(esc(t.endsIn(formatDuration(t, e.end - now))));
    if (!inline) chip = t.inProgress;
  } else {
    meta.push(esc(time));
    if (soon) {
      const rel = t.inTime(formatDuration(t, e.start - now));
      if (inline) meta.push(`<span class="inline-chip">${esc(rel)}</span>`);
      else chip = rel;
    }
  }
  const pct = ongoing ? Math.round(((now - e.start) / (e.end - e.start)) * 100) : 0;
  const locIcon = loc && /meet|zoom|teams/i.test(loc) ? 'videocam' : 'location_on';
  return `<div class="ev ${ongoing ? 'now' : ''}" data-action="open-event" data-id="${e.id}">
    <div class="ev-bar" style="background:${cal.color}"></div>
    <div class="ev-body">
      <div class="ev-title">${esc(e.title[S.lang])}</div>
      <div class="ev-meta">${meta.join(' · ')}</div>
      ${loc && c.size !== 'xs' ? `<div class="ev-loc"><span class="msr">${locIcon}</span><span>${esc(loc)}</span></div>` : ''}
      ${ongoing ? `<div class="ev-prog"><div style="width:${pct}%"></div></div>` : ''}
    </div>
    ${chip ? `<span class="ev-chip">${esc(chip)}</span>` : ''}
  </div>`;
}

function secCalendar(c) {
  const t = c.L;
  const head = `<div class="tile-head"><span class="msr">calendar_month</span><span>${esc(t.calendar)}</span><span class="grow"></span>
    <button class="icon-btn tonal" data-action="new-event" title="Nuovo evento"><span class="msr">add</span></button></div>`;
  if (!S.calPermission) {
    return `<div class="tile">${head}<div class="empty"><span class="msr">lock</span>${esc(t.calPermNeeded)}
      <button class="btn-small" data-action="grant-calendar">${esc(t.allow)}</button></div></div>`;
  }
  const list = visibleEvents();
  if (!list.length) {
    return `<div class="tile">${head}<div class="empty"><span class="msr">event_available</span>${esc(t.noEvents)}</div></div>`;
  }
  const now = new Date();
  const todayKey = dayKey(now);
  const groups = new Map();
  for (const e of list) {
    const k = dayKey(e.start) < todayKey ? todayKey : dayKey(e.start);
    if (!groups.has(k)) groups.set(k, { date: e.start < now ? now : e.start, items: [] });
    groups.get(k).items.push(e);
  }
  let body = '';
  for (const g of groups.values()) {
    body += `<div class="day-label">${esc(dayLabel(g.date, undefined, 'long'))}<small>${esc(fmt(g.date, { day: 'numeric', month: 'short' }))}</small></div>`;
    body += `<div class="ev-list">${g.items.map((e) => eventItem(e, c)).join('')}</div>`;
  }
  return `<div class="tile">${head}${body}</div>`;
}

function secHourly(c) {
  const { L: t, wx } = c;
  if (!wx) return '';
  const n = clamp(Math.floor((c.W - 24) / 50), 2, 8);
  const hours = wx.hourly.slice(0, n);
  const anyPop = hours.some((h) => h.pop >= 10);
  const items = hours.map((h, i) => `<div class="hour ${i === 0 ? 'is-now' : ''}">
      <div class="h-time">${esc(i === 0 ? t.now : fmtHour(h.time, wx.tz))}</div>
      <img class="wx md" src="${iconUrl(h.code, h.isDay, rt.dark)}" alt="">
      <div class="h-temp">${T(h.tempC)}</div>
      ${anyPop ? `<div class="h-pop ${h.pop < 10 ? 'dim' : ''}"><span class="msr fill">water_drop</span>${h.pop}%</div>` : ''}
    </div>`).join('');
  return `<div class="tile" data-action="open-weather">
    <div class="tile-head"><span class="msr">schedule</span>${esc(t.nextHours)}</div>
    <div class="hours" style="grid-template-columns:repeat(${n},1fr)">${items}</div>
  </div>`;
}

function secDaily(c) {
  const { L: t, wx } = c;
  if (!wx) return '';
  const days = wx.daily;
  const lo = Math.min(...days.map((d) => d.minC));
  const hi = Math.max(...days.map((d) => d.maxC));
  const span = Math.max(1, hi - lo);
  const rows = days.map((d, i) => {
    const name = i === 0 ? t.today : cap(fmt(d.date, { weekday: 'short' }, wx.tz));
    const icon = `<img class="wx sm" src="${iconUrl(d.code, true, rt.dark)}" alt="">`;
    const open = `<div class="day-row" data-action="open-weather"><span class="d-name">${esc(name)}</span>${icon}`;
    if (c.size === 'xs') return `${open}<span class="d-minmax">${T(d.maxC)} <span>${T(d.minC)}</span></span></div>`;
    if (c.size === 'sm') return `${open}<span class="d-min">${T(d.minC)}</span><span class="d-max">${T(d.maxC)}</span></div>`;
    const pop = d.pop >= 10 ? `<span class="d-pop"><span class="msr fill">water_drop</span>${d.pop}%</span>` : '<span></span>';
    const left = ((d.minC - lo) / span) * 100;
    const right = ((hi - d.maxC) / span) * 100;
    const dot = i === 0 ? `<span class="d-dot" style="left:${clamp(((wx.current.tempC - lo) / span) * 100, 0, 100)}%"></span>` : '';
    return `${open}${pop}<span class="d-min">${T(d.minC)}</span>
      <span class="d-bar"><span class="d-fill" style="left:${left}%;right:${right}%"></span>${dot}</span>
      <span class="d-max">${T(d.maxC)}</span></div>`;
  }).join('');
  return `<div class="tile">
    <div class="tile-head"><span class="msr">calendar_today</span>${esc(t.nextDays)}</div>
    <div class="days ${c.size}">${rows}</div>
  </div>`;
}

function secDetails(c) {
  const { L: t, wx } = c;
  if (!wx) return '';
  const cur = wx.current;
  const today = wx.daily[0];
  const w = wind(cur.windKmh);
  const cols = c.W >= 300 ? 2 : 1;
  const arrow = `<span class="msr fill" style="transform:rotate(${(cur.windDir + 180) % 360}deg)">navigation</span>`;
  const cells = [
    ['thermostat', t.feelsLike, T(cur.feelsC), ''],
    ['umbrella', t.rain, `${cur.pop}%`, t.rainSub(today.pop)],
    ['humidity_percentage', t.humidity, `${Math.round(cur.humidity)}%`, ''],
    ['air', t.wind, `${w.v} <small>${w.u}</small>${arrow}`, compassLabel(t, cur.windDir)],
    ['wb_sunny', t.uv, `${Math.round(cur.uv)}`, uvLevel(t, cur.uv)],
    ['aq', t.aqi, wx.aqi == null ? '—' : `${Math.round(wx.aqi)}`, wx.aqi == null ? '' : aqiLevel(t, wx.aqi)],
    ['wb_twilight', t.sunrise, esc(fmtTime(today.sunrise, wx.tz)), ''],
    ['nights_stay', t.sunset, esc(fmtTime(today.sunset, wx.tz)), ''],
  ];
  const html = cells.map(([icon, label, value, sub]) => `<div class="det">
      <span class="det-ic"><span class="msr">${icon}</span></span>
      <div class="det-txt"><div class="det-lbl">${esc(label)}</div>${sub ? `<div class="det-sub">${esc(sub)}</div>` : ''}</div>
      <div class="det-val">${value}</div>
    </div>`).join('');
  return `<div class="tile" data-action="open-weather">
    <div class="tile-head"><span class="msr">info</span>${esc(t.details)}</div>
    <div class="det-grid" style="grid-template-columns:repeat(${cols},1fr)">${html}</div>
  </div>`;
}

const RENDER = { weather: secWeather, alarm: secAlarm, calendar: secCalendar, hourly: secHourly, daily: secDaily, details: secDetails };

function renderWidget(W, H) {
  const c = { W, H, size: sizeClass(W), short: H < 260, L: L(), wx: rt.weather };
  return S.order.map((id) => RENDER[id](c)).join('');
}

/* ---------- Home screen ---------- */

const cellSize = () => ({ w: GRID.width / S.cols, h: GRID.height / GRID.rows });

function widgetRect() {
  const c = cellSize();
  const g = S.widget;
  return {
    x: g.col * c.w + INSET,
    y: g.row * c.h + INSET,
    w: Math.round(g.w * c.w - 2 * INSET),
    h: Math.round(g.h * c.h - 2 * INSET),
  };
}

function renderCells() {
  const c = cellSize();
  let html = '';
  for (let r = 0; r < GRID.rows; r++) {
    for (let col = 0; col < S.cols; col++) {
      html += `<div class="cell" style="left:${col * c.w + INSET}px;top:${r * c.h + INSET}px;width:${c.w - 2 * INSET}px;height:${c.h - 2 * INSET}px"></div>`;
    }
  }
  $('#cells').innerHTML = html;
}

function renderHome() {
  const r = widgetRect();
  Object.assign($('#widgetHost').style, { left: `${r.x}px`, top: `${r.y}px`, width: `${r.w}px`, height: `${r.h}px` });
  const el = $('#widget');
  const top = el.scrollTop;
  el.className = `widget w-${sizeClass(r.w)}`;
  el.innerHTML = renderWidget(r.w, r.h);
  el.scrollTop = top;
  $('#glance').textContent = cap(fmt(new Date(), { weekday: 'short', day: 'numeric', month: 'short' }));
}

function renderStatusBars() {
  const time = fmtTime(new Date()).replace(/\s?[AP]M$/i, '');
  const html = `<span class="sb-time">${esc(time)}</span><span class="grow"></span>
    <span class="msr fill">signal_cellular_4_bar</span><span class="msr fill">wifi</span><span class="msr fill">battery_full</span>`;
  document.querySelectorAll('[data-statusbar]').forEach((el) => { el.innerHTML = html; });
}

/* ---------- App (settings) screen ---------- */

const ic = (name) => `<span class="item-ic"><span class="msr">${name}</span></span>`;
const item = (icon, title, sub, control = '') => `<div class="item">${ic(icon)}<div class="item-text"><div class="item-title">${esc(title)}</div>${sub ? `<div class="item-sub">${esc(sub)}</div>` : ''}</div>${control}</div>`;
const seg = (action, value, options, full = false) => `<div class="seg ${full ? 'full' : ''}">${options.map(([v, label]) => `<button class="${v === value ? 'on' : ''}" data-action="${action}" data-v="${v}">${label}</button>`).join('')}</div>`;
const sw = (action, on, id = '') => `<button class="switch ${on ? 'on' : ''}" data-action="${action}" data-id="${id}" role="switch" aria-checked="${on}"></button>`;

function locPermControl(t) {
  if (rt.gpsStatus === 'granted') return `<span class="status-ok"><span class="msr fill">check_circle</span>${esc(t.granted)}</span>`;
  if (rt.gpsStatus === 'denied') return `<span class="status-bad">${esc(t.denied)}</span><button class="btn tonal sm" data-action="request-gps">${esc(t.allow)}</button>`;
  return `<button class="btn tonal sm" data-action="request-gps">${esc(t.allow)}</button>`;
}

function locStatus(t) {
  if (S.locMode === 'city') return S.city ? t.locManual(S.city.name) : t.locNone;
  if (rt.locSource === 'gps' && rt.place) return t.locCurrent(rt.place);
  if (rt.locSource === 'fallback' && rt.place) return t.locFallback(rt.place);
  return t.locLocating;
}

function cityResults(t) {
  const r = rt.search.results;
  if (rt.search.busy) return '<div class="hint"><span class="msr spin">progress_activity</span></div>';
  if (!r) return '';
  if (!r.length) return `<div class="hint">${esc(t.noResults)}</div>`;
  return r.map((city, i) => `<div class="result" data-action="pick-city" data-i="${i}"><span class="msr">location_on</span>
    <div>${esc(city.name)}<small>${esc(city.detail)}</small></div></div>`).join('');
}

function renderApp() {
  const t = L();
  const prevScroll = document.querySelector('#appScreen .app-scroll')?.scrollTop ?? 0;
  const active = document.activeElement;
  const caret = active?.id === 'cityInput' ? active.selectionStart : null;

  const order = S.order.map((id, i) => `<div class="order-row">${ic(SECTIONS[id])}<span class="name">${esc(t.sectionNames[id])}</span>
      <button class="icon-btn" data-action="move" data-id="${id}" data-dir="-1" ${i === 0 ? 'disabled' : ''}><span class="msr">keyboard_arrow_up</span></button>
      <button class="icon-btn" data-action="move" data-id="${id}" data-dir="1" ${i === S.order.length - 1 ? 'disabled' : ''}><span class="msr">keyboard_arrow_down</span></button>
    </div>`).join('');

  const calendars = CALENDARS.map((cal) => `<div class="cal-row"><span class="cal-dot" style="background:${cal.color}"></span>
      <span class="grow">${esc(cal.name[S.lang])}</span>${sw('toggle-cal', S.calendars[cal.id] !== false, cal.id)}</div>`).join('');

  $('#appScreen').innerHTML = `
    <div class="statusbar" data-statusbar></div><div class="punch"></div>
    <div class="app-scroll">
      <div class="app-bar">
        <div class="app-logo"><span class="msr fill">widgets</span></div>
        <h1>HomeHubWidget</h1>
        <p>${esc(t.appSubtitle)}</p>
      </div>
      <button class="btn filled wide" data-action="add-widget"><span class="msr">add_to_home_screen</span>${esc(t.addWidget)}</button>

      <div class="sec-title">${esc(t.permissions)}</div>
      <div class="group">
        ${item('my_location', t.permLocation, t.permLocationSub, locPermControl(t))}
        ${item('calendar_month', t.permCalendar, t.permCalendarSub, S.calPermission
          ? `<span class="status-ok"><span class="msr fill">check_circle</span></span><button class="btn text sm" data-action="revoke-calendar">${esc(t.revoke)}</button>`
          : `<button class="btn tonal sm" data-action="grant-calendar">${esc(t.allow)}</button>`)}
        ${item('alarm', t.permAlarm, t.permAlarmSub, '<span class="status-ok"><span class="msr fill">check_circle</span></span>')}
      </div>

      <div class="sec-title">${esc(t.weather)}</div>
      <div class="group">
        ${item('device_thermostat', t.unit, S.unit === 'C' ? t.unitSubC : t.unitSubF, seg('unit', S.unit, [['C', '°C'], ['F', '°F']]))}
        <div class="item col">
          <div class="row">${ic('location_on')}<div class="item-text"><div class="item-title">${esc(t.location)}</div><div class="item-sub">${esc(locStatus(t))}</div></div></div>
          ${seg('loc-mode', S.locMode, [['gps', `<span class="msr">my_location</span>${t.locGps}`], ['city', `<span class="msr">edit_location_alt</span>${t.locCity}`]], true)}
          ${S.locMode === 'city' ? `<label class="field"><span class="msr">search</span><input id="cityInput" type="text" placeholder="${esc(t.searchCity)}" value="${esc(rt.search.q)}" autocomplete="off"></label>
            <div class="results" id="cityResults">${cityResults(t)}</div>` : ''}
        </div>
        ${item('update', t.refresh, t.every30)}
      </div>

      <div class="sec-title">${esc(t.calendar)}</div>
      <div class="group">
        ${item('calendar_today', t.calRange, t.next7)}
        ${item('event', t.allDayEvents, t.allDaySub, sw('toggle-allday', S.showAllDay))}
        <div class="item col">
          <div class="row">${ic('calendar_month')}<div class="item-text"><div class="item-title">${esc(t.calendars)}</div><div class="item-sub">${esc(t.calendarsSub)}</div></div></div>
          ${calendars}
        </div>
      </div>

      <div class="sec-title">${esc(t.sections)}</div>
      <div class="group"><div class="item col"><div class="item-sub">${esc(t.sectionsSub)}</div>${order}</div></div>

      <div class="sec-title">${esc(t.about)}</div>
      <div class="group">${item('info', t.version, t.credits)}</div>
    </div>
    <div class="navpill"></div>`;

  $('#appScreen .app-scroll').scrollTop = prevScroll;
  if (caret !== null) {
    const input = $('#cityInput');
    if (input) {
      input.focus();
      input.setSelectionRange(caret, caret);
    }
  }
}

/* ---------- Preview tools ---------- */

function renderTools() {
  const r = widgetRect();
  const seedHex = hexFromArgb(rt.seed);
  const palette = ['primary', 'secondary', 'tertiary', 'primary-container', 'secondary-container', 'tertiary-container', 'surface-container-highest'];
  const wx = rt.weather;
  let status = 'Caricamento meteo…';
  if (wx && wx.sample) status = 'Meteo: dati di esempio';
  else if (wx) status = `Meteo reale da Open-Meteo · ${esc(rt.place)} · aggiornato alle ${esc(fmtTime(wx.updatedAt))}`;
  const gps = { unknown: 'in attesa', granted: 'attivo', denied: 'permesso negato dal browser', unavailable: 'non disponibile in questo browser' }[rt.gpsStatus];

  $('#tools').innerHTML = `
    <div class="tools-title"><span class="msr">tune</span>Strumenti anteprima</div>
    <div class="tools-note">Simulano il telefono e non fanno parte dell’app. Le impostazioni vere dell’app sono nel secondo telefono.</div>

    <div class="tgroup">
      <div class="tlabel">Sfondo → colori Material You</div>
      <div class="walls">
        ${WALLPAPERS.map((w, i) => `<button class="wall-btn ${S.wallpaper === i ? 'on' : ''}" data-action="wallpaper" data-v="${i}" title="${w.name}" style="background-image:url(${rt.wallUrls[i]})"></button>`).join('')}
        ${S.customWall ? `<button class="wall-btn ${S.wallpaper === 'custom' ? 'on' : ''}" data-action="wallpaper" data-v="custom" title="Il tuo sfondo" style="background-image:url(${S.customWall})"></button>` : ''}
        <label class="wall-btn add" title="Carica il tuo sfondo"><input type="file" accept="image/*" hidden data-change="upload"><span class="msr">add_photo_alternate</span></label>
      </div>
      <div class="seed-row">
        <span class="seed-dot" style="background:${seedHex}"></span>
        <span>Colore sorgente</span><code>${seedHex.toUpperCase()}</code>
        <span class="grow"></span>
        <label class="btn text sm"><input type="color" value="${seedHex}" data-change="seed">Scegli</label>
        ${S.seedOverride ? '<button class="btn text sm" data-action="clear-seed">Dallo sfondo</button>' : ''}
      </div>
      <div class="palette">${palette.map((v) => `<span style="background:var(--md-${v})" title="${v}"></span>`).join('')}</div>
    </div>

    <div class="tgroup">
      <div class="tlabel">Tema di sistema</div>
      ${seg('theme', S.theme, [['auto', '<span class="msr">brightness_auto</span>Auto'], ['light', '<span class="msr">light_mode</span>Chiaro'], ['dark', '<span class="msr">dark_mode</span>Scuro']], true)}
    </div>

    <div class="tgroup">
      <div class="tlabel">Lingua di sistema</div>
      ${seg('lang', S.lang, [['it', 'Italiano'], ['en', 'English']], true)}
    </div>

    <div class="tgroup">
      <div class="tlabel">Dimensione widget <span class="tval">${S.widget.w}×${S.widget.h} celle · ${r.w}×${r.h} dp</span></div>
      <div class="chips">${SIZE_PRESETS.filter(([w]) => w <= S.cols).map(([w, h]) => `<button class="chip ${S.widget.w === w && S.widget.h === h ? 'on' : ''}" data-action="size" data-w="${w}" data-h="${h}">${w}×${h}</button>`).join('')}</div>
      ${seg('cols', String(S.cols), [['4', 'Griglia 4 colonne'], ['5', 'Griglia 5 colonne']], true)}
      <div class="thint"><span class="msr">open_with</span>Oppure passa sopra al widget e trascina i pallini bianchi</div>
    </div>

    <div class="tgroup">
      <div class="tlabel">Simula</div>
      <div class="trow"><span class="grow">Sveglia impostata</span>${sw('sim-alarm', S.simAlarm)}</div>
      <div class="trow"><span class="grow">Eventi in calendario</span>${sw('sim-events', S.simEvents)}</div>
      <div class="trow"><span class="grow">Meteo reale (Open-Meteo)</span>${sw('sim-real', S.dataMode === 'real')}</div>
    </div>

    <div class="tgroup">
      <div class="tstatus">${status}<br>GPS del browser: ${gps}</div>
      <div><button class="btn text sm" data-action="reset"><span class="msr">restart_alt</span>Ripristina tutto</button></div>
    </div>`;
}

function renderAll() {
  renderHome();
  renderApp();
  renderTools();
  renderStatusBars();
}

function commit(themeChanged = false) {
  save();
  if (themeChanged) applyTheme();
  renderAll();
}

/* ---------- Interaction ---------- */

let toastTimer = 0;
function toast(msg) {
  const el = $('#toast');
  el.textContent = msg;
  el.classList.add('show');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => el.classList.remove('show'), 2800);
}

function flash(sel) {
  const el = $(sel);
  el.classList.add('flash');
  el.scrollIntoView({ behavior: 'smooth', block: 'center', inline: 'center' });
  setTimeout(() => el.classList.remove('flash'), 1200);
}

document.addEventListener('click', (e) => {
  const el = e.target.closest('[data-action]');
  if (!el || el.disabled) return;
  const { action, v, id } = el.dataset;
  const t = L();
  switch (action) {
    case 'open-weather': toast(t.tapWeather); break;
    case 'open-clock': toast(t.tapClock); break;
    case 'open-event': {
      const ev = rt.events.find((x) => x.id === id);
      if (ev) toast(t.tapEvent(ev.title[S.lang]));
      break;
    }
    case 'new-event': toast(t.tapNewEvent); break;
    case 'add-widget': toast(t.tapAddWidget); break;
    case 'open-settings': flash('#appPhone'); break;
    case 'refresh': refreshWeather(); break;
    case 'grant-calendar': S.calPermission = true; commit(); break;
    case 'revoke-calendar': S.calPermission = false; commit(); break;
    case 'request-gps':
      S.locMode = 'gps';
      rt.gpsCoords = null;
      rt.gpsStatus = 'unknown';
      commit();
      refreshWeather();
      break;
    case 'unit': S.unit = v; commit(); break;
    case 'loc-mode':
      if (S.locMode === v) break;
      S.locMode = v;
      if (v === 'gps') rt.gpsCoords = null;
      commit();
      if (v === 'gps' || S.city) refreshWeather();
      else $('#cityInput')?.focus();
      break;
    case 'pick-city': {
      const city = rt.search.results?.[Number(el.dataset.i)];
      if (!city) break;
      S.city = { name: city.name, lat: city.lat, lon: city.lon };
      S.locMode = 'city';
      rt.search.q = '';
      rt.search.results = null;
      commit();
      refreshWeather();
      break;
    }
    case 'toggle-allday': S.showAllDay = !S.showAllDay; commit(); break;
    case 'toggle-cal': S.calendars[id] = S.calendars[id] === false; commit(); break;
    case 'move': {
      const i = S.order.indexOf(id);
      const j = i + Number(el.dataset.dir);
      if (j < 0 || j >= S.order.length) break;
      [S.order[i], S.order[j]] = [S.order[j], S.order[i]];
      commit();
      break;
    }
    case 'wallpaper': S.wallpaper = v === 'custom' ? 'custom' : Number(v); S.seedOverride = null; commit(true); break;
    case 'clear-seed': S.seedOverride = null; commit(true); break;
    case 'theme': S.theme = v; commit(true); break;
    case 'lang':
      S.lang = v;
      commit(true);
      if (S.locMode === 'gps' && rt.gpsCoords) refreshWeather();
      break;
    case 'size': S.widget.w = Number(el.dataset.w); S.widget.h = Number(el.dataset.h); clampWidget(); commit(); break;
    case 'cols': S.cols = Number(v); clampWidget(); renderCells(); commit(); break;
    case 'sim-alarm': S.simAlarm = !S.simAlarm; commit(); break;
    case 'sim-events': S.simEvents = !S.simEvents; commit(); break;
    case 'sim-real': S.dataMode = S.dataMode === 'real' ? 'sample' : 'real'; commit(); refreshWeather(); break;
    case 'reset': localStorage.removeItem(STORE_KEY); location.reload(); break;
    default: break;
  }
});

document.addEventListener('change', (e) => {
  const kind = e.target.dataset?.change;
  if (kind === 'upload' && e.target.files?.[0]) onUpload(e.target.files[0]);
  if (kind === 'seed') {
    S.seedOverride = e.target.value;
    commit(true);
  }
});

document.addEventListener('input', (e) => {
  if (e.target.id !== 'cityInput') return;
  rt.search.q = e.target.value;
  clearTimeout(rt.search.timer);
  rt.search.timer = setTimeout(async () => {
    const q = rt.search.q.trim();
    const seq = ++rt.search.seq;
    const update = () => {
      const el = $('#cityResults');
      if (el) el.innerHTML = cityResults(L());
    };
    if (q.length < 2) {
      rt.search.results = null;
      rt.search.busy = false;
      update();
      return;
    }
    rt.search.busy = true;
    update();
    let results = [];
    try {
      results = await searchCity(q, S.lang);
    } catch { /* network error: show no results */ }
    if (seq !== rt.search.seq) return;
    rt.search.results = results;
    rt.search.busy = false;
    update();
  }, 300);
});

$('#widgetHost').addEventListener('pointerdown', (e) => {
  const edge = e.target.dataset?.edge;
  if (!edge) return;
  e.preventDefault();
  const handle = e.target;
  const host = $('#widgetHost');
  const ws = $('#workspace');
  const box = ws.getBoundingClientRect();
  const c = cellSize();
  const start = { ...S.widget };
  host.classList.add('resizing');
  ws.classList.add('resizing');
  handle.setPointerCapture(e.pointerId);

  const onMove = (ev) => {
    const x = (ev.clientX - box.left) / rt.scale;
    const y = (ev.clientY - box.top) / rt.scale;
    const g = { ...start };
    if (edge === 'e') g.w = clamp(Math.round(x / c.w), start.col + 2, S.cols) - start.col;
    if (edge === 'w') {
      g.col = clamp(Math.round(x / c.w), 0, start.col + start.w - 2);
      g.w = start.col + start.w - g.col;
    }
    if (edge === 's') g.h = clamp(Math.round(y / c.h), start.row + 1, GRID.rows) - start.row;
    if (edge === 'n') {
      g.row = clamp(Math.round(y / c.h), 0, start.row + start.h - 1);
      g.h = start.row + start.h - g.row;
    }
    const cur = S.widget;
    if (g.w !== cur.w || g.h !== cur.h || g.col !== cur.col || g.row !== cur.row) {
      S.widget = g;
      renderHome();
      renderTools();
    }
  };
  const onUp = () => {
    handle.removeEventListener('pointermove', onMove);
    host.classList.remove('resizing');
    ws.classList.remove('resizing');
    save();
  };
  handle.addEventListener('pointermove', onMove);
  handle.addEventListener('pointerup', onUp, { once: true });
  handle.addEventListener('pointercancel', onUp, { once: true });
});

mql.addEventListener('change', () => {
  if (S.theme !== 'auto') return;
  applyTheme();
  renderAll();
});
window.addEventListener('resize', computeScale);

/* ---------- Boot ---------- */

function init() {
  computeScale();
  for (const w of WALLPAPERS) {
    const canvas = paintWallpaper(w);
    rt.wallUrls.push(canvas.toDataURL('image/jpeg', 0.9));
    rt.wallSeeds.push(seedFromCanvas(canvas));
  }
  applyTheme();
  renderCells();
  renderAll();
  refreshWeather();
  setInterval(() => {
    renderHome();
    renderStatusBars();
  }, 30000);
  setInterval(refreshWeather, 30 * 60000);
}

init();
