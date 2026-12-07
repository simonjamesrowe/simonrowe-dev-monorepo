import type { Event } from '../../types/calendar';

import { addDays, dateToYmd, expandRecurringEvents } from './recurrence';

const toYmd = (value: string) => (value.includes('T') ? value.slice(0, 10) : value);

export const isCustody = (event: Pick<Event, 'type'>) =>
  event.type.trim().toLowerCase() === 'custody';

/** Who has the children on one day, and the custody event that says so. */
export interface CustodyDay {
  parentId: string;
  /** The winning event or occurrence; pass it to `occurrenceTarget` to open it. */
  event: Event;
  /** True when another parent's stretch ends this day and this one starts it. */
  handover: boolean;
}

interface Candidate {
  event: Event;
  parentId: string;
  repeating: boolean;
  start: string;
  end: string;
  id: string;
}

const candidateOn = (event: Event, ymd: string): Candidate | null => {
  // A custody block names its parent in parentId; older ones sometimes only in parentIds.
  const parentId = event.parentId ?? event.parentIds?.[0] ?? null;
  if (!isCustody(event) || !parentId) return null;
  const repeating = Boolean(event.recurring);
  // A repeating event counts only as its expanded occurrences, each one day long.
  if (repeating && !event.sourceId) return null;
  const start = toYmd(event.startDate);
  const end = repeating ? start : toYmd(event.endDate ?? event.startDate);
  if (ymd < start || ymd > end) return null;
  return {
    event,
    parentId,
    repeating,
    start: repeating ? (event.seriesStartDate ?? start) : start,
    end,
    id: event.sourceId ?? event.id,
  };
};

/**
 * Orders candidates the way the backend's `CustodyCalendar` does: a one-off block beats a
 * repeating one, so a holiday sits on top of the rota; otherwise the later start wins, so the
 * incoming parent has a handover day and a newer rota takes over from an older one; ties go to
 * the newer event, whose ObjectId sorts later.
 */
const outranks = (a: Candidate, b: Candidate) => {
  if (a.repeating !== b.repeating) return !a.repeating;
  if (a.start !== b.start) return a.start > b.start;
  return a.id > b.id;
};

/** Who has the children on a YYYY-MM-DD day, read from events already expanded over it. */
export function custodyOnDay(expanded: Event[], ymd: string): CustodyDay | null {
  const candidates = expanded
    .map((event) => candidateOn(event, ymd))
    .filter((candidate): candidate is Candidate => candidate !== null);
  if (candidates.length === 0) return null;
  const winner = candidates.reduce((best, candidate) => (outranks(candidate, best) ? candidate : best));
  const handover = !winner.repeating && winner.start === ymd && candidates.some(
    (other) => other !== winner && other.parentId !== winner.parentId && other.end === ymd,
  );
  return { parentId: winner.parentId, event: winner.event, handover };
}

/** Who has the children on a YYYY-MM-DD day, from the family's stored events. */
export function custodyParentOn(events: Event[], ymd: string): string | null {
  return custodyOnDay(expandRecurringEvents(events, ymd, ymd), ymd)?.parentId ?? null;
}

/**
 * How many days each parent has the children from one YYYY-MM-DD day to another, inclusive,
 * by the same precedence the calendar draws. Days nobody's custody covers count under `null`.
 */
export function custodyDaysByParent(events: Event[], from: string, to: string) {
  const counts = new Map<string | null, number>();
  const expanded = expandRecurringEvents(events, from, to);
  const [year, month, day] = from.split('-').map(Number);
  for (
    let date = new Date(year ?? 1970, (month ?? 1) - 1, day ?? 1, 12);
    dateToYmd(date) <= to;
    date = addDays(date, 1)
  ) {
    const parentId = custodyOnDay(expanded, dateToYmd(date))?.parentId ?? null;
    counts.set(parentId, (counts.get(parentId) ?? 0) + 1);
  }
  return counts;
}

/**
 * Whether an event is marked with whoever has the children rather than a parent somebody
 * chose. An event saved before marking existed counts only while it names nobody.
 */
export const markedFromCustody = (event: Event) =>
  !isCustody(event) &&
  (event.parentsFromCustody === true ||
    (event.parentsFromCustody === undefined &&
      !event.parentId &&
      (event.parentIds?.length ?? 0) === 0));
