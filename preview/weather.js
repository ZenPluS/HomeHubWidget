const ICON_BASE = 'https://maps.gstatic.com/weather/v1/';

// WMO weather code (Open-Meteo) -> Google weather icon name; [day, night] when they differ.
const ICONS = {
  0: ['sunny', 'clear'],
  1: ['mostly_sunny', 'mostly_clear'],
  2: ['partly_cloudy', 'partly_clear'],
  3: 'cloudy',
  45: 'mist',
  48: 'mist',
  51: 'drizzle',
  53: 'drizzle',
  55: 'showers',
  56: 'wintry_mix',
  57: 'wintry_mix',
  61: 'drizzle',
  63: 'showers',
  65: 'heavy',
  66: 'wintry_mix',
  67: 'wintry_mix',
  71: 'flurries',
  73: 'snow_showers',
  75: 'heavy_snow',
  77: 'flurries',
  80: 'scattered_showers',
  81: 'showers',
  82: 'heavy',
  85: 'scattered_snow',
  86: 'heavy_snow',
  95: 'isolated_tstorms',
  96: 'strong_tstorms',
  99: 'strong_tstorms',
};

export function iconUrl(code, isDay, dark) {
  const entry = ICONS[code] ?? 'cloudy';
  const name = Array.isArray(entry) ? entry[isDay ? 0 : 1] : entry;
  return `${ICON_BASE}${name}${dark ? '_dark' : ''}.svg`;
}

async function getJson(url) {
  const res = await fetch(url);
  if (!res.ok) throw new Error(`HTTP ${res.status}`);
  return res.json();
}

export async function fetchWeather(lat, lon) {
  const forecast = new URLSearchParams({
    latitude: lat.toFixed(4),
    longitude: lon.toFixed(4),
    current: 'temperature_2m,apparent_temperature,relative_humidity_2m,is_day,weather_code,wind_speed_10m,wind_direction_10m,uv_index',
    hourly: 'temperature_2m,weather_code,precipitation_probability,is_day',
    daily: 'weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset,uv_index_max',
    timezone: 'auto',
    forecast_days: '7',
    timeformat: 'unixtime',
    wind_speed_unit: 'kmh',
  });
  const air = new URLSearchParams({
    latitude: lat.toFixed(4),
    longitude: lon.toFixed(4),
    current: 'european_aqi',
    timezone: 'auto',
  });

  const [w, a] = await Promise.all([
    getJson(`https://api.open-meteo.com/v1/forecast?${forecast}`),
    getJson(`https://air-quality-api.open-meteo.com/v1/air-quality?${air}`).catch(() => null),
  ]);

  const nowSec = Date.now() / 1000;
  const H = w.hourly;
  let start = H.time.findIndex((t) => t + 3600 > nowSec);
  if (start < 0) start = 0;
  const hourly = [];
  for (let i = start; i < Math.min(H.time.length, start + 24); i++) {
    hourly.push({
      time: new Date(H.time[i] * 1000),
      tempC: H.temperature_2m[i],
      code: H.weather_code[i],
      pop: H.precipitation_probability[i] ?? 0,
      isDay: !!H.is_day[i],
    });
  }

  const D = w.daily;
  const daily = D.time.map((t, i) => ({
    date: new Date(t * 1000),
    code: D.weather_code[i],
    maxC: D.temperature_2m_max[i],
    minC: D.temperature_2m_min[i],
    pop: D.precipitation_probability_max[i] ?? 0,
    sunrise: new Date(D.sunrise[i] * 1000),
    sunset: new Date(D.sunset[i] * 1000),
    uvMax: D.uv_index_max[i] ?? 0,
  }));

  const c = w.current;
  return {
    sample: false,
    tz: w.timezone,
    updatedAt: new Date(),
    current: {
      tempC: c.temperature_2m,
      feelsC: c.apparent_temperature,
      humidity: c.relative_humidity_2m,
      windKmh: c.wind_speed_10m,
      windDir: c.wind_direction_10m,
      uv: c.uv_index ?? 0,
      isDay: !!c.is_day,
      code: c.weather_code,
      pop: hourly[0]?.pop ?? 0,
    },
    hourly,
    daily,
    aqi: a?.current?.european_aqi ?? null,
  };
}

export function sampleWeather() {
  const now = new Date();
  const tz = Intl.DateTimeFormat().resolvedOptions().timeZone;
  const hourCodes = [2, 2, 3, 3, 61, 61, 63, 80, 3, 3, 2, 2, 1, 1, 0, 0, 1, 2, 2, 3, 3, 2, 1, 1];
  const hourPops = [5, 10, 20, 35, 60, 70, 75, 55, 30, 20, 10, 5, 0, 0, 0, 0, 0, 5, 5, 10, 15, 10, 5, 0];
  const base = new Date(now);
  base.setMinutes(0, 0, 0);
  const hourly = hourCodes.map((code, i) => {
    const time = new Date(base.getTime() + i * 3600e3);
    const h = time.getHours();
    return {
      time,
      tempC: 8 + 5 * Math.sin(((h - 9) / 24) * 2 * Math.PI),
      code,
      pop: hourPops[i],
      isDay: h >= 7 && h < 17,
    };
  });
  const dayCodes = [61, 3, 0, 1, 80, 2, 71];
  const maxs = [13, 11, 14, 15, 10, 9, 4];
  const mins = [6, 5, 4, 6, 5, 2, -1];
  const pops = [70, 20, 0, 5, 65, 15, 55];
  const daily = dayCodes.map((code, i) => {
    const date = new Date(now);
    date.setDate(date.getDate() + i);
    date.setHours(0, 0, 0, 0);
    const sunrise = new Date(date);
    sunrise.setHours(7, 28 + i, 0, 0);
    const sunset = new Date(date);
    sunset.setHours(16, 42 - i, 0, 0);
    return { date, code, maxC: maxs[i], minC: mins[i], pop: pops[i], sunrise, sunset, uvMax: 2 };
  });
  return {
    sample: true,
    tz,
    updatedAt: now,
    current: {
      tempC: hourly[0].tempC,
      feelsC: hourly[0].tempC - 2.4,
      humidity: 78,
      windKmh: 14,
      windDir: 225,
      uv: 1,
      isDay: hourly[0].isDay,
      code: 2,
      pop: hourly[0].pop,
    },
    hourly,
    daily,
    aqi: 28,
  };
}

export async function reverseGeocode(lat, lon, lang) {
  const q = new URLSearchParams({ latitude: lat, longitude: lon, localityLanguage: lang });
  const j = await getJson(`https://api.bigdatacloud.net/data/reverse-geocode-client?${q}`);
  return j.city || j.locality || j.principalSubdivision || null;
}

export async function searchCity(query, lang) {
  const q = new URLSearchParams({ name: query, count: '6', language: lang, format: 'json' });
  const j = await getJson(`https://geocoding-api.open-meteo.com/v1/search?${q}`);
  return (j.results || []).map((r) => ({
    name: r.name,
    lat: r.latitude,
    lon: r.longitude,
    detail: [r.admin1, r.country].filter(Boolean).join(', '),
  }));
}
