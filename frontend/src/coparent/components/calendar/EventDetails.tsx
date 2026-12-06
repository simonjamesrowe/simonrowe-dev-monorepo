import { CalendarCheck, Lock } from 'lucide-react';

import type { Child, Event, Parent } from '../../types/calendar';

import { custodyParentOn, markedFromCustody } from './custody';
import { describeEvent, describeRota, joinNames } from './eventSummary';

export interface EventDetailsProps {
  event: Event;
  parents: Parent[];
  children: Child[];
  /** The family's events, so an event marked from custody can name who has the children. */
  familyEvents?: Event[];
  /** The occurrence that was opened, when the event repeats. */
  occurrenceDate?: string;
}

/**
 * An event to read, for a member who cannot change it (a family viewer). Says what the edit form
 * says, without a single control.
 */
export function EventDetails({ event, parents, children, familyEvents, occurrenceDate }: EventDetailsProps) {
  const isCustody = event.type.trim().toLowerCase() === 'custody';
  const nameOf = (id: string | null | undefined) => parents.find((parent) => parent.id === id)?.name;
  const childNames = children.filter((child) => event.childIds.includes(child.id)).map((child) => child.name);
  const day = occurrenceDate ?? event.startDate;
  const custodyParent = familyEvents ? custodyParentOn(familyEvents, day) : null;
  const rota = event.recurring?.frequency === 'rota' ? event.recurring.rota : undefined;

  let who: string | null = null;
  if (isCustody) {
    // A rota names nobody itself: on an opened day, its turn is whoever has the children.
    who = (rota ? (occurrenceDate ? nameOf(custodyParent) : null) : nameOf(event.parentId)) ?? null;
  } else if (markedFromCustody(event)) {
    who = custodyParent && nameOf(custodyParent) ? `${nameOf(custodyParent)} (whoever has the children)` : 'Whoever has the children';
  } else {
    const ids = event.parentIds && event.parentIds.length > 0 ? event.parentIds : event.parentId ? [event.parentId] : [];
    who = joinNames(ids.map((id) => nameOf(id)).filter((name): name is string => Boolean(name))) || null;
  }

  const summary = describeEvent({
    title: isCustody && who ? `${event.title || 'Custody'} with ${who}` : event.title,
    childNames,
    startDate: occurrenceDate ?? event.startDate,
    endDate: occurrenceDate ? occurrenceDate : event.endDate,
    startTime: event.startTime,
    endTime: event.endTime,
    allDay: event.allDay,
    frequency: occurrenceDate ? null : event.recurring?.frequency,
    days: event.recurring?.days,
  });

  return (
    <div className="event-details">
      <p className="event-form__summary" data-testid="event-summary">
        <CalendarCheck size={18} aria-hidden="true" />
        <span>{summary}</span>
      </p>
      <dl className="event-details__facts">
        <dt>Type</dt>
        <dd>{event.type.charAt(0).toUpperCase() + event.type.slice(1)}</dd>
        {childNames.length > 0 && (
          <>
            <dt>Children</dt>
            <dd>{joinNames(childNames)}</dd>
          </>
        )}
        {rota && (
          <>
            <dt>Rota</dt>
            <dd>{describeRota(rota, nameOf)}</dd>
          </>
        )}
        {who && (
          <>
            <dt>{isCustody ? 'With' : 'Who is going'}</dt>
            <dd>{who}</dd>
          </>
        )}
        {event.location && (
          <>
            <dt>Where</dt>
            <dd>{event.location}</dd>
          </>
        )}
        {event.notes && (
          <>
            <dt>Notes</dt>
            <dd className="event-details__notes">{event.notes}</dd>
          </>
        )}
      </dl>
      {event.parentsOnly && (
        <p className="event-details__private">
          <Lock size={14} aria-hidden="true" /> Only parents can see this.
        </p>
      )}
    </div>
  );
}
