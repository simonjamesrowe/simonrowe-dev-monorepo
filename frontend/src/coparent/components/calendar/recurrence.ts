import type { Event } from '../../types/calendar';

const WEEKDAY_KEYS = ['sunday', 'monday', 'tuesday', 'wednesday', 'thursday', 'friday', 'saturday'];

const toYmd = (value: string) => (value.includes('T') ? value.slice(0, 10) : value);
const toLocalDay = (value: string) => new Date(`${toYmd(value)}T12:00:00`);

/**
 * Moves by calendar days, not by 24-hour steps. A day is 23 or 25 hours long when the clocks
 * change, so adding milliseconds from midnight on 25 October lands on 25 October again.
 */
export const addDays = (date: Date, amount: number) => {
  const next = new Date(date);
  next.setDate(next.getDate() + amount);
  return next;
};

export const dateToYmd = (date: Date) => {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
};

// Two letters identify every weekday, so any spelling from "TU" to "Tuesday" resolves to the
// one key the expansion compares against. The backend stores canonical names; this keeps a
// restored or older series from being saved yet silently rendering no occurrences.
const weekdayKey = (value: string) => {
  const lower = value.trim().toLowerCase();
  return lower.length >= 2 ? WEEKDAY_KEYS.find((key) => key.startsWith(lower)) : undefined;
};

export const expandRecurringEvents = (events: Event[], rangeStart: string, rangeEnd: string) => {
  const rangeStartDay = toLocalDay(rangeStart);
  const rangeEndDay = toLocalDay(rangeEnd);

  return events.flatMap((event) => {
    if (!event.recurring) return [event];

    const eventStart = toLocalDay(event.startDate);
    // A series' end date is the day it stops repeating, not how long each occurrence lasts, so
    // every occurrence is a single day. A series with no end date repeats indefinitely; treating
    // the start as its end would show one occurrence and nothing after it.
    const eventEnd = event.endDate ? toLocalDay(event.endDate) : rangeEndDay;
    const effectiveStart = eventStart > rangeStartDay ? eventStart : rangeStartDay;
    const effectiveEnd = eventEnd < rangeEndDay ? eventEnd : rangeEndDay;

    if (effectiveStart > effectiveEnd) return [];

    const frequency = event.recurring.frequency;
    const skipped = new Set(event.recurring.excludedDates ?? []);

    if (frequency === 'daily') {
      const days: Event[] = [];
      for (let day = new Date(effectiveStart); day <= effectiveEnd; day = addDays(day, 1)) {
        const startYmd = dateToYmd(day);
        if (skipped.has(startYmd)) continue;
        days.push({
          ...event,
          id: `${event.id}:${startYmd}`,
          sourceId: event.id,
          seriesStartDate: toYmd(event.startDate),
          startDate: startYmd,
          endDate: startYmd,
        });
      }
      return days;
    }

    if (frequency === 'weekly') {
      const recognisedDays = (event.recurring.days ?? []).flatMap((day) => {
        const key = weekdayKey(day);
        return key ? [key] : [];
      });
      const allowedDays =
        recognisedDays.length > 0 ? recognisedDays : [WEEKDAY_KEYS[eventStart.getDay()]];

      const days: Event[] = [];
      for (let day = new Date(effectiveStart); day <= effectiveEnd; day = addDays(day, 1)) {
        const weekday = WEEKDAY_KEYS[day.getDay()];
        if (!allowedDays.includes(weekday)) continue;

        const startYmd = dateToYmd(day);
        if (skipped.has(startYmd)) continue;
        days.push({
          ...event,
          id: `${event.id}:${startYmd}`,
          sourceId: event.id,
          seriesStartDate: toYmd(event.startDate),
          startDate: startYmd,
          endDate: startYmd,
        });
      }
      return days;
    }

    if (frequency === 'rota') {
      const blocks = (event.recurring.rota ?? []).filter((block) => block.days > 0);
      const length = blocks.reduce((total, block) => total + block.days, 0);
      if (length === 0) return [];
      const days: Event[] = [];
      for (let day = new Date(effectiveStart); day <= effectiveEnd; day = addDays(day, 1)) {
        const startYmd = dateToYmd(day);
        if (skipped.has(startYmd)) continue;
        days.push({
          ...event,
          id: `${event.id}:${startYmd}`,
          sourceId: event.id,
          seriesStartDate: toYmd(event.startDate),
          // Each day of a rota belongs to its turn's parent.
          parentId: rotaParentOn(event, startYmd),
          startDate: startYmd,
          endDate: startYmd,
        });
      }
      return days;
    }

    return [event];
  });
};

const MS_PER_DAY = 86_400_000;

/** Whole days from one YYYY-MM-DD to another, counted on the calendar, not in hours. */
const daysBetween = (from: string, to: string) =>
  Math.round((Date.UTC(+to.slice(0, 4), +to.slice(5, 7) - 1, +to.slice(8, 10))
    - Date.UTC(+from.slice(0, 4), +from.slice(5, 7) - 1, +from.slice(8, 10))) / MS_PER_DAY);

/**
 * The parent whose turn a rota gives a YYYY-MM-DD day, or null outside the rota. The turns
 * repeat in order from the event's start: the backend's `CustodyCalendar.rotaParentOn` does
 * the same sum.
 */
export const rotaParentOn = (event: Event, ymd: string): string | null => {
  const blocks = (event.recurring?.rota ?? []).filter((block) => block.days > 0);
  const length = blocks.reduce((total, block) => total + block.days, 0);
  const start = toYmd(event.startDate);
  if (event.recurring?.frequency !== 'rota' || length === 0 || ymd < start) return null;
  if (event.endDate && ymd > toYmd(event.endDate)) return null;
  let offset = ((daysBetween(start, ymd) % length) + length) % length;
  for (const block of blocks) {
    if (offset < block.days) return block.parentId;
    offset -= block.days;
  }
  return null;
};

/**
 * What a click on a rendered event refers to: the stored event, plus the date of the
 * occurrence when it came from a repeating series, so that one week can be skipped.
 */
export const occurrenceTarget = (event: Event): [string, string | undefined] =>
  event.sourceId ? [event.sourceId, event.startDate] : [event.id, undefined];
