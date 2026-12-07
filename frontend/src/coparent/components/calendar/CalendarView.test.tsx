import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';

import { CalendarView } from './CalendarView';

const parents = [
  {
    id: 'parent-1',
    name: 'Alex',
    fullName: 'Alex Rowe',
    email: 'alex@example.com',
    color: 'violet',
    avatarUrl: null,
  },
  {
    id: 'parent-2',
    name: 'Sam',
    fullName: 'Sam Rowe',
    email: 'sam@example.com',
    color: 'sky',
    avatarUrl: null,
  },
];

const children = [
  {
    id: 'child-1',
    name: 'Theo',
    fullName: 'Theo Rowe',
    birthdate: '2016-04-22',
    avatarUrl: null,
  },
];

describe('CalendarView', () => {
  afterEach(() => {
    vi.useRealTimers();
  });

  it('renders calendar shell with empty events', () => {
    render(
      <CalendarView
        parents={parents}
        children={children}
        events={[]}
        scheduleChangeRequests={[]}
        currentParentId="parent-1"
        onCreateEvent={vi.fn()}
      />,
    );

    expect(screen.getByRole('heading', { name: 'Family calendar' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Add event' })).toBeInTheDocument();
  });

  it('offers no Add event and no change requests to a member who cannot make them', () => {
    render(
      <CalendarView
        parents={parents}
        children={children}
        events={[]}
        scheduleChangeRequests={[]}
        currentParentId=""
      />,
    );

    expect(screen.queryByRole('button', { name: 'Add event' })).not.toBeInTheDocument();
    expect(screen.queryByText('Pending')).not.toBeInTheDocument();
  });

  it('renders events in the current calendar view', () => {
    const today = new Date();
    const isoDate = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`;

    render(
      <CalendarView
        parents={parents}
        children={children}
        events={[
          {
            id: 'event-1',
            type: 'activity',
            title: 'Visible Event',
            startDate: isoDate,
            endDate: isoDate,
            allDay: true,
            parentId: 'parent-1',
            parentIds: ['parent-1'],
            childIds: ['child-1'],
            notes: null,
            recurring: null,
          },
        ]}
        scheduleChangeRequests={[]}
        currentParentId="parent-1"
      />,
    );

    expect(screen.getByText('Visible Event')).toBeInTheDocument();
    expect(screen.getByText('This month').parentElement).toHaveTextContent('1 events');
  });

  it('names the add button for screen readers, whose text is hidden on a phone', () => {
    render(
      <CalendarView
        parents={parents}
        children={children}
        events={[]}
        scheduleChangeRequests={[]}
        currentParentId="parent-1"
        onCreateEvent={vi.fn()}
      />,
    );

    expect(screen.getAllByRole('button', { name: 'Add event' }).length).toBeGreaterThan(0);
  });

  it('supports view switching', async () => {
    const user = userEvent.setup();
    const onChangeView = vi.fn();
    const onNavigateDate = vi.fn();

    render(
      <CalendarView
        parents={parents}
        children={children}
        events={[]}
        scheduleChangeRequests={[]}
        currentParentId="parent-1"
        onChangeView={onChangeView}
        onNavigateDate={onNavigateDate}
      />,
    );

    const monthDay = screen
      .getAllByRole('button')
      .find((element) => element.getAttribute('tabindex') === '0');
    expect(monthDay).toBeDefined();
    monthDay?.focus();
    await user.keyboard('{Enter}');

    await user.click(screen.getByRole('button', { name: 'Week' }));
    const weekDay = screen
      .getAllByRole('button')
      .find((element) => element.getAttribute('tabindex') === '0');
    expect(weekDay).toBeDefined();
    weekDay?.focus();
    await user.keyboard(' ');
    await user.click(screen.getByRole('button', { name: 'Day' }));

    expect(onChangeView).toHaveBeenCalledWith('week');
    expect(onChangeView).toHaveBeenCalledWith('day');
    expect(onNavigateDate).toHaveBeenCalledTimes(2);
  });

  it('counts this month by occurrence, so a series that started last month still counts', () => {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date(2026, 9, 10, 12, 0)); // October 2026
    render(
      <CalendarView
        parents={parents}
        children={children}
        scheduleChangeRequests={[]}
        currentParentId="parent-1"
        events={[
          {
            id: 'football',
            type: 'activity',
            title: 'Football training',
            startDate: '2026-09-08',
            startTime: '18:00',
            endTime: '19:00',
            allDay: false,
            parentId: null,
            childIds: ['child-1'],
            notes: null,
            recurring: { frequency: 'weekly', days: ['tuesday'], excludedDates: ['2026-10-13'] },
          },
          {
            id: 'dentist',
            type: 'medical',
            title: 'Dentist',
            startDate: '2026-10-07',
            allDay: true,
            parentId: null,
            childIds: ['child-1'],
            notes: null,
            recurring: null,
          },
          {
            id: 'old-appointment',
            type: 'medical',
            title: 'Last month',
            startDate: '2026-09-02',
            allDay: true,
            parentId: null,
            childIds: ['child-1'],
            notes: null,
            recurring: null,
          },
        ]}
      />,
    );

    // Tuesdays in October 2026: 6, 13 (skipped), 20, 27, plus the dentist on the 7th.
    const stat = (label: string) =>
      screen.getByText(label).parentElement?.textContent?.replace(label, '').trim();
    expect(stat('This month')).toBe('4 events');
    expect(stat('Activities')).toBe('3 scheduled');
    expect(stat('Medical')).toBe('1 appointments');
  });

  it('shows custody alone, and each parent\'s days this month, when asked', async () => {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date(2026, 11, 10, 12, 0));
    const user = userEvent.setup();
    const base = { allDay: true, childIds: ['child-1'], notes: null, recurring: null };

    render(
      <CalendarView
        parents={parents}
        children={children}
        events={[
          { ...base, id: 'c1', type: 'custody', title: 'Custody', startDate: '2026-12-01', endDate: '2026-12-20', parentId: 'parent-1' },
          { ...base, id: 'c2', type: 'custody', title: 'Custody', startDate: '2026-12-21', endDate: '2026-12-28', parentId: 'parent-2' },
          { ...base, id: 'a1', type: 'activity', title: 'Swimming', startDate: '2026-12-10', parentId: 'parent-1' },
        ]}
        scheduleChangeRequests={[]}
        currentParentId="parent-1"
      />,
    );

    expect(screen.getByText('Swimming')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'All events' })).toHaveAttribute('aria-pressed', 'true');

    await user.click(screen.getByRole('button', { name: 'Custody only' }));

    expect(screen.getByRole('button', { name: 'Custody only' })).toHaveAttribute('aria-pressed', 'true');
    expect(screen.queryByText('Swimming')).not.toBeInTheDocument();
    expect(screen.getAllByText("Alex's day").length).toBeGreaterThan(0);
    const stat = (label: string) =>
      screen.getByText(label).parentElement?.textContent?.replace(label, '').trim();
    expect(stat("Alex's days")).toBe('20 days this month');
    expect(stat("Sam's days")).toBe('8 days this month');
    expect(stat('No custody set')).toBe('3 days');
    expect(screen.queryByText('This month')).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'All events' }));
    expect(screen.getByText('Swimming')).toBeInTheDocument();
  });

  describe('across the October clock change in London', () => {
    const originalTz = process.env.TZ;

    afterEach(() => {
      process.env.TZ = originalTz;
    });

    it('moves one day per press, even through the 25-hour day', async () => {
      process.env.TZ = 'Europe/London';
      vi.useFakeTimers({ toFake: ['Date'] });
      // Midnight is what a day picked from the month view holds.
      vi.setSystemTime(new Date(2026, 9, 24, 0, 0));
      const user = userEvent.setup();

      render(
        <CalendarView
          parents={parents}
          children={children}
          events={[]}
          scheduleChangeRequests={[]}
          currentParentId="parent-1"
        />,
      );

      await user.click(screen.getByRole('button', { name: 'Day' }));
      await user.click(screen.getByRole('button', { name: 'Next' }));
      expect(screen.getByRole('heading', { level: 2 })).toHaveTextContent('Sunday, October 25');
      // Adding 24 hours to midnight on the 25th lands at 23:00 on the 25th.
      await user.click(screen.getByRole('button', { name: 'Next' }));
      expect(screen.getByRole('heading', { level: 2 })).toHaveTextContent('Monday, October 26');
    });
  });
});
