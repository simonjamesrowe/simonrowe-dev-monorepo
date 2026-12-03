import type { Event, Parent } from '../../types/calendar';

import { markedFromCustody } from './custody';

/**
 * Whose event this is, for a family with more than one parent on the calendar. With only one,
 * every event would carry the same name, which says nothing and on a phone took the whole pill.
 *
 * An event marked from custody names whoever has the children that day (`custodyParentId`),
 * which is the only way a repeating activity can: its Tuesdays fall on both parents' days.
 */
export const getEventOwnerLabel = (
  event: Event,
  parents: Record<string, Parent>,
  custodyParentId?: string | null,
) => {
  if (Object.keys(parents).length < 2) return undefined;

  const ids = markedFromCustody(event) && custodyParentId
    ? [custodyParentId]
    : event.parentIds && event.parentIds.length > 0
      ? event.parentIds
      : event.parentId
        ? [event.parentId]
        : [];

  if (ids.length === 0) return undefined;

  const names = ids.map((id) => parents[id]?.name).filter((name): name is string => Boolean(name));

  return names.length > 0 ? names.join(', ') : undefined;
};
