import { type DayEvent, eventOnDay } from '../calendar/multiDay';
import { dateToYmd, expandRecurringEvents } from '../calendar/recurrence';
import type { Event } from '../../types/calendar';
import { custodyParentOn, isCustody } from '../calendar/custody';

/** The parts of a child the briefing needs: who they are and the colour that marks them. */
export interface BriefingChild {
  id: string;
  firstName: string;
  tone: number;
}

/** One occurrence on one day, as the briefing lists it. */
export interface BriefingItem {
  /** What a click opens: the stored event, and the date when it is one week of a series. */
  eventId: string;
  occurrence?: string;
  date: string;
  title: string;
  startTime?: string;
  endTime?: string;
  allDay: boolean;
  /** What to print in place of a time on one day of a multi-day event, such as "Until Fri". */
  spanLabel?: string;
  location?: string;
  children: BriefingChild[];
}

/** How many child colours the stylesheet defines; a fifth child reuses the first. */
export const CHILD_TONES = 4;

export const briefingChildren = (children: { id: string; fullName: string }[]): BriefingChild[] =>
  children.map((child, index) => ({
    id: child.id,
    firstName: child.fullName.trim().split(/\s+/)[0] || child.fullName,
    tone: index % CHILD_TONES,
  }));

const toYmd = (value: string) => (value.includes('T') ? value.slice(0, 10) : value);

/** The local date `offset` calendar days after a YYYY-MM-DD date, at midday so a clock change cannot move it. */
export const addDaysTo = (ymd: string, offset: number): Date => {
  const date = new Date(`${ymd}T12:00:00`);
  date.setDate(date.getDate() + offset);
  return date;
};

/**
 * Titles are often written "Ethan - Football training". The child is already named beside the
 * title, so the prefix is dropped, but only when it is exactly the one child the event is for.
 */
export const stripChildPrefix = (title: string, children: BriefingChild[]): string => {
  if (children.length !== 1) return title;
  const name = children[0].firstName.toLowerCase();
  const lower = title.toLowerCase();
  if (!lower.startsWith(name)) return title;
  const rest = title.slice(name.length).replace(/^\s*[-–—:]\s*/, '');
  return rest.length > 0 && rest.length < title.length - name.length ? rest : title;
};

const WEEKDAYS = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];

/**
 * A label for one day of a timed multi-day event, short enough for the time column:
 * "From 09:30" on the first day, "Until Fri" between, "Until 15:30" on the last.
 */
const spanLabelOf = (event: DayEvent): string | undefined => {
  const span = event.span;
  if (!span?.startTime || event.allDay) return undefined;
  if (span.part === 'first') return `From ${span.startTime}`;
  if (span.part === 'last') return span.endTime ? `Until ${span.endTime}` : undefined;
  return `Until ${WEEKDAYS[addDaysTo(span.endDate, 0).getDay()] ?? ''}`;
};

/**
 * Every non-custody occurrence from `from` to `to` inclusive, grouped by day in order. A
 * multi-day event is listed on each day it covers, as an all-day item with a `spanLabel`, so it
 * stays off the timed strip and is never greyed out as finished part-way through.
 */
export const itemsByDay = (
  events: Event[],
  children: BriefingChild[],
  from: string,
  to: string,
): Map<string, BriefingItem[]> => {
  const byId = new Map(children.map((child) => [child.id, child]));
  const days = new Map<string, BriefingItem[]>();
  for (let day = from; day <= to; day = dateToYmd(addDaysTo(day, 1))) days.set(day, []);

  expandRecurringEvents(
    events.map((event) => ({ ...event, startDate: toYmd(event.startDate) })),
    from,
    to,
  )
    .filter((event) => !isCustody(event))
    .forEach((stored) =>
      days.forEach((list, date) => {
        const event = eventOnDay(stored, date);
        if (!event) return;
        const spanLabel = spanLabelOf(event);
        const eventChildren = event.childIds.flatMap((id) => {
          const child = byId.get(id);
          return child ? [child] : [];
        });
        list.push({
          eventId: event.sourceId ?? event.id,
          occurrence: event.sourceId ? date : undefined,
          date,
          title: stripChildPrefix(event.title, eventChildren),
          startTime: event.allDay || spanLabel ? undefined : event.startTime,
          endTime: event.allDay || spanLabel ? undefined : event.endTime,
          allDay: event.allDay || !event.startTime || Boolean(spanLabel),
          spanLabel,
          location: event.location ?? undefined,
          children: eventChildren,
        });
      }),
    );

  days.forEach((list) =>
    list.sort((left, right) => {
      if (left.allDay !== right.allDay) return left.allDay ? -1 : 1;
      return (left.startTime ?? '').localeCompare(right.startTime ?? '');
    }),
  );
  return days;
};

const minutesOf = (time: string) => {
  const [hours = 0, minutes = 0] = time.split(':').map(Number);
  return hours * 60 + minutes;
};

/** Whether an item is over by `now`. An all-day item lasts the whole day. */
export const isFinished = (item: BriefingItem, now: Date): boolean => {
  if (item.allDay || !item.startTime) return false;
  const end = item.endTime ? minutesOf(item.endTime) : minutesOf(item.startTime) + 60;
  return now.getHours() * 60 + now.getMinutes() >= end;
};

/** Which parent has the children on a day, read from custody events, or null if none says. */
export { custodyParentOn };

/** The next day within a fortnight on which the children move to a different parent. */
export const nextHandover = (
  events: Event[],
  today: string,
): { date: string; parentId: string } | null => {
  const current = custodyParentOn(events, today);
  for (let offset = 1; offset <= 14; offset += 1) {
    const date = dateToYmd(addDaysTo(today, offset));
    const parentId = custodyParentOn(events, date);
    if (parentId && parentId !== current) return { date, parentId };
  }
  return null;
};

/** "Ethan", "Ethan and Ava", "Ethan, Ava and Mia". */
export const joinNames = (names: string[]): string => {
  if (names.length <= 1) return names[0] ?? '';
  return `${names.slice(0, -1).join(', ')} and ${names[names.length - 1]}`;
};

/** What the headline says after the children's names. */
export const headlinePredicate = ({
  childCount,
  custodyParentName,
  remainingToday,
}: {
  childCount: number;
  /** "you", a parent's first name, or null when no custody event covers today. */
  custodyParentName: string | null;
  remainingToday: number;
}): string => {
  const plural = childCount !== 1;
  if (custodyParentName) {
    return `${plural ? 'are' : 'is'} with ${custodyParentName}.`;
  }
  if (remainingToday === 0) return `${plural ? 'have' : 'has'} nothing else on today.`;
  if (remainingToday === 1) return `${plural ? 'have' : 'has'} one more thing today.`;
  return `${plural ? 'have' : 'has'} ${remainingToday} more things today.`;
};

const LONG_DATE = new Intl.DateTimeFormat('en-GB', { weekday: 'long', day: 'numeric', month: 'long' });
const SHORT_WEEKDAY = new Intl.DateTimeFormat('en-GB', { weekday: 'short' });

/** "Saturday 10 October". */
export const longDate = (date: Date): string => LONG_DATE.format(date).replace(',', '');

/** "Mon" for a YYYY-MM-DD date. */
export const shortWeekday = (ymd: string): string => SHORT_WEEKDAY.format(addDaysTo(ymd, 0));

/** A child's next birthday, as the briefing lists it. */
export interface UpcomingBirthday {
  child: BriefingChild;
  /** YYYY-MM-DD of the next birthday, today included. */
  date: string;
  /** The age they turn on it. */
  turns: number;
  /** Whole days from today: 0 is today. */
  inDays: number;
}

/**
 * Each child's next birthday within `withinDays`, soonest first. A 29 February birthday falls
 * on 28 February in a year without one. Children with an unreadable date of birth are left out.
 */
export const upcomingBirthdays = (
  children: { id: string; fullName: string; dateOfBirth: string }[],
  today: string,
  withinDays = 60,
): UpcomingBirthday[] => {
  const tones = briefingChildren(children);
  const start = addDaysTo(today, 0);
  const result: UpcomingBirthday[] = [];
  children.forEach((entry, index) => {
    const match = /^(\d{4})-(\d{2})-(\d{2})/.exec(entry.dateOfBirth ?? '');
    if (!match) return;
    const [, born, month, day] = match.map(Number);
    for (const year of [start.getFullYear(), start.getFullYear() + 1]) {
      const lastDay = new Date(year, month, 0).getDate();
      const next = new Date(year, month - 1, Math.min(day, lastDay), 12);
      const inDays = Math.round((next.getTime() - start.getTime()) / 86_400_000);
      if (inDays < 0) continue;
      if (inDays <= withinDays && year > born) {
        result.push({ child: tones[index], date: dateToYmd(next), turns: year - born, inDays });
      }
      break;
    }
  });
  return result.sort((a, b) => a.inDays - b.inDays);
};
