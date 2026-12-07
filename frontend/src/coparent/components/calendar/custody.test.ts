import { describe, expect, it } from 'vitest';

import type { Event, Parent } from '../../types/calendar';

import { custodyDaysByParent, custodyOnDay, custodyParentOn, markedFromCustody } from './custody';
import { getEventOwnerLabel } from './eventOwners';
import { expandRecurringEvents, rotaParentOn } from './recurrence';

// The arrangement CoParent was asked to hold for December 2026, which the backend's
// CustodyCalendarTest checks day for day too: from Monday 30 November, Simon 2 days, Rhian 2,
// Simon 5, Rhian 5; Rhian from Friday 18 December to Christmas Day; Simon from Christmas Day to
// Tuesday 5 January; then the rota again, in step.
const SIMON = '6740000000000000000000a1';
const RHIAN = '6740000000000000000000b2';

const event = (overrides: Partial<Event>): Event => ({
  id: 'event',
  type: 'custody',
  title: 'Custody',
  startDate: '2026-11-30',
  allDay: true,
  parentId: null,
  childIds: ['child'],
  notes: null,
  recurring: null,
  ...overrides,
});

const rota = event({
  id: '6750000000000000000000a1',
  title: 'Custody rota',
  startDate: '2026-11-30T00:00:00Z',
  recurring: {
    frequency: 'rota',
    rota: [
      { parentId: SIMON, days: 2 },
      { parentId: RHIAN, days: 2 },
      { parentId: SIMON, days: 5 },
      { parentId: RHIAN, days: 5 },
    ],
  },
});
const rhianHoliday = event({
  id: '6750000000000000000000a2',
  startDate: '2026-12-18T00:00:00Z',
  endDate: '2026-12-25T00:00:00Z',
  parentId: RHIAN,
});
const simonHoliday = event({
  id: '6750000000000000000000a3',
  startDate: '2026-12-25T00:00:00Z',
  endDate: '2027-01-05T00:00:00Z',
  parentId: SIMON,
});
const december = [rota, rhianHoliday, simonHoliday];

describe('custodyParentOn', () => {
  it.each([
    ['2026-11-30', SIMON], ['2026-12-01', SIMON],
    ['2026-12-02', RHIAN], ['2026-12-03', RHIAN],
    ['2026-12-04', SIMON], ['2026-12-08', SIMON],
    ['2026-12-09', RHIAN], ['2026-12-13', RHIAN],
    ['2026-12-14', SIMON], ['2026-12-17', RHIAN],
    // The holiday overrides the rota, which gives Simon the 18th.
    ['2026-12-18', RHIAN], ['2026-12-24', RHIAN],
    // Handover day: the incoming parent has it.
    ['2026-12-25', SIMON], ['2027-01-05', SIMON],
    // Back to the rota in step.
    ['2027-01-06', RHIAN], ['2027-01-10', RHIAN], ['2027-01-11', SIMON],
  ])('%s belongs to the right parent', (day, parent) => {
    expect(custodyParentOn(december, day)).toBe(parent);
  });

  it('marks the handover day, and only that day', () => {
    const range = expandRecurringEvents(december, '2026-12-24', '2026-12-26');
    expect(custodyOnDay(range, '2026-12-25')?.handover).toBe(true);
    expect(custodyOnDay(range, '2026-12-24')?.handover).toBe(false);
    expect(custodyOnDay(range, '2026-12-26')?.handover).toBe(false);
  });

  it('opens the rota occurrence rather than a missing id', () => {
    const day = custodyOnDay(expandRecurringEvents(december, '2026-12-02', '2026-12-02'), '2026-12-02');
    expect(day?.event.sourceId).toBe(rota.id);
    expect(day?.event.startDate).toBe('2026-12-02');
  });

  it('lets a newer rota take over from its start', () => {
    const older = event({
      id: '6750000000000000000000a0',
      startDate: '2026-09-07',
      recurring: { frequency: 'rota', rota: [{ parentId: RHIAN, days: 7 }, { parentId: SIMON, days: 7 }] },
    });
    expect(custodyParentOn([older, rota], '2026-11-29')).toBe(SIMON);
    expect(custodyParentOn([older, rota], '2026-12-02')).toBe(RHIAN);
  });

  it('gives nobody a skipped rota day, but still knows whose it was', () => {
    const skipping = { ...rota, recurring: { ...rota.recurring!, excludedDates: ['2026-12-02'] } };
    expect(custodyParentOn([skipping], '2026-12-02')).toBeNull();
    expect(rotaParentOn(skipping, '2026-12-02')).toBe(RHIAN);
  });
});

describe('custodyDaysByParent', () => {
  it('counts December 2026 day for day, holidays over the rota included', () => {
    const counts = custodyDaysByParent(december, '2026-12-01', '2026-12-31');
    expect(counts.get(SIMON)).toBe(15);
    expect(counts.get(RHIAN)).toBe(16);
    expect(counts.has(null)).toBe(false);
  });

  it('counts days no custody covers under null', () => {
    const counts = custodyDaysByParent(december, '2026-11-28', '2026-11-30');
    expect(counts.get(null)).toBe(2);
    expect(counts.get(SIMON)).toBe(1);
  });
});

describe('marking activities from custody', () => {
  const parents: Record<string, Parent> = {
    [SIMON]: { id: SIMON, name: 'Simon', fullName: 'Simon Rowe', email: '', color: 'sky', avatarUrl: null },
    [RHIAN]: { id: RHIAN, name: 'Rhian', fullName: 'Rhian R', email: '', color: 'violet', avatarUrl: null },
  };

  it('names the custody parent of each occurrence of a repeating activity', () => {
    const football = event({
      id: 'football',
      type: 'activity',
      title: 'Football',
      startDate: '2026-12-01',
      parentIds: [],
      parentsFromCustody: true,
      recurring: { frequency: 'weekly', days: ['tuesday', 'wednesday'] },
    });
    expect(getEventOwnerLabel(football, parents, custodyParentOn(december, '2026-12-01'))).toBe('Simon');
    expect(getEventOwnerLabel(football, parents, custodyParentOn(december, '2026-12-02'))).toBe('Rhian');
  });

  it('keeps a parent somebody chose', () => {
    const dentist = event({
      id: 'dentist',
      type: 'medical',
      parentIds: [SIMON],
      parentsFromCustody: false,
    });
    expect(markedFromCustody(dentist)).toBe(false);
    expect(getEventOwnerLabel(dentist, parents, RHIAN)).toBe('Simon');
  });

  it('treats an older event that names nobody as marked, and custody itself as never marked', () => {
    expect(markedFromCustody(event({ type: 'activity', parentIds: [] }))).toBe(true);
    expect(markedFromCustody(event({ type: 'activity', parentIds: [SIMON] }))).toBe(false);
    expect(markedFromCustody(rhianHoliday)).toBe(false);
  });
});
