// Sample device data for the preview. On Android these come from CalendarContract and AlarmManager.

export const CALENDARS = [
  { id: 'work', name: { it: 'Lavoro', en: 'Work' }, color: '#039BE5' },
  { id: 'personal', name: { it: 'Personale', en: 'Personal' }, color: '#33B679' },
  { id: 'birthdays', name: { it: 'Compleanni', en: 'Birthdays' }, color: '#8E24AA' },
  { id: 'travel', name: { it: 'Viaggi', en: 'Travel' }, color: '#F4511E' },
];

const MIN = 60000;

export function buildSampleEvents(now = new Date()) {
  const at = (dayOffset, h, m) => {
    const d = new Date(now);
    d.setDate(d.getDate() + dayOffset);
    d.setHours(h, m, 0, 0);
    return d;
  };
  const snap = (ms) => new Date(Math.round(ms / (5 * MIN)) * 5 * MIN);
  const ongoingStart = snap(now.getTime() - 20 * MIN);
  const dinnerStart = snap(now.getTime() + 85 * MIN);

  return [
    {
      id: 'e1', cal: 'work',
      title: { it: 'Call con il team', en: 'Team sync' },
      loc: { it: 'Google Meet', en: 'Google Meet' },
      start: ongoingStart, end: new Date(ongoingStart.getTime() + 60 * MIN),
    },
    {
      id: 'e2', cal: 'personal',
      title: { it: 'Cena da Marco', en: 'Dinner at Marco’s' },
      loc: { it: 'Via Roma 12, Milano', en: 'Via Roma 12, Milan' },
      start: dinnerStart, end: new Date(dinnerStart.getTime() + 120 * MIN),
    },
    {
      id: 'e3', cal: 'birthdays', allDay: true,
      title: { it: 'Compleanno di Giulia', en: 'Giulia’s birthday' },
      start: at(1, 0, 0), end: at(2, 0, 0),
    },
    {
      id: 'e4', cal: 'work',
      title: { it: 'Stand-up', en: 'Stand-up' },
      loc: { it: 'Ufficio · Sala 3', en: 'Office · Room 3' },
      start: at(1, 9, 30), end: at(1, 10, 0),
    },
    {
      id: 'e5', cal: 'personal',
      title: { it: 'Palestra', en: 'Gym' },
      start: at(1, 18, 30), end: at(1, 19, 30),
    },
    {
      id: 'e6', cal: 'personal',
      title: { it: 'Dentista', en: 'Dentist' },
      loc: { it: 'Studio Dr. Bianchi', en: 'Dr. Bianchi’s office' },
      start: at(2, 11, 0), end: at(2, 12, 0),
    },
    {
      id: 'e7', cal: 'work',
      title: { it: 'Workshop Material Design', en: 'Material Design workshop' },
      loc: { it: 'Google Meet', en: 'Google Meet' },
      start: at(4, 10, 0), end: at(4, 12, 30),
    },
    {
      id: 'e8', cal: 'travel',
      title: { it: 'Volo per Londra', en: 'Flight to London' },
      loc: { it: 'Aeroporto di Linate', en: 'Linate Airport' },
      start: at(6, 7, 15), end: at(6, 9, 30),
    },
  ];
}

export function nextAlarm(now = new Date(), h = 7, m = 30) {
  const d = new Date(now);
  d.setHours(h, m, 0, 0);
  if (d <= now) d.setDate(d.getDate() + 1);
  return d;
}
