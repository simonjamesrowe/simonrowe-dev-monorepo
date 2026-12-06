import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import * as apiHooks from '../hooks/api';
import { familyWith, viewerMembership } from '../test/memberships';

import CalendarPage from './CalendarPage';

const createEventMutate = vi.fn();

vi.mock('../hooks/api', () => ({
  useFamilies: vi.fn(),
  useParents: vi.fn(),
  useParentsWithInvited: vi.fn(),
  useChildren: vi.fn(),
  useEvents: vi.fn(),
  useScheduleChangeRequests: vi.fn(),
  useCreateEvent: vi.fn(),
  useUpdateEvent: vi.fn(),
  useDeleteEvent: vi.fn(),
  useSkipOccurrence: vi.fn(),
  useCurrentParentId: vi.fn(() => 'parent-1'),
  useCreateScheduleChangeRequest: vi.fn(() => ({ mutateAsync: vi.fn() })),
  useDeleteScheduleChangeRequest: vi.fn(() => ({ mutateAsync: vi.fn() })),
  useApproveScheduleChangeRequest: vi.fn(),
  useDeclineScheduleChangeRequest: vi.fn(),
  useSchoolSuggestions: vi.fn(() => ({ data: [] })),
  useAcceptSchoolSuggestion: vi.fn(() => ({ mutateAsync: vi.fn() })),
  useDismissSchoolSuggestion: vi.fn(() => ({ mutateAsync: vi.fn() })),
  useReviewSchoolSuggestion: vi.fn(() => ({ mutateAsync: vi.fn() })),
}));

const mockedUseFamilies = vi.mocked(apiHooks.useFamilies);
const mockedUseParents = vi.mocked(apiHooks.useParents);
const mockedUseChildren = vi.mocked(apiHooks.useChildren);
const mockedUseEvents = vi.mocked(apiHooks.useEvents);
const mockedUseScheduleChangeRequests = vi.mocked(apiHooks.useScheduleChangeRequests);
const mockedUseCreateEvent = vi.mocked(apiHooks.useCreateEvent);
const mockedUseUpdateEvent = vi.mocked(apiHooks.useUpdateEvent);
const mockedUseDeleteEvent = vi.mocked(apiHooks.useDeleteEvent);
const mockedUseSkipOccurrence = vi.mocked(apiHooks.useSkipOccurrence);
const mockedUseApproveScheduleChangeRequest = vi.mocked(apiHooks.useApproveScheduleChangeRequest);
const mockedUseDeclineScheduleChangeRequest = vi.mocked(apiHooks.useDeclineScheduleChangeRequest);

describe('CalendarPage', () => {
  beforeEach(() => {
    vi.clearAllMocks();

    createEventMutate.mockResolvedValue({ id: 'event-1' });

    mockedUseFamilies.mockReturnValue({
      data: [
        {
          id: 'fam-1',
          name: 'Calendar Family',
          timeZone: 'America/New_York',
          parentIds: ['parent-1'],
          childIds: ['child-1'],
          invitationIds: ['invite-1'],
          createdAt: '2026-01-01T00:00:00.000Z',
        },
      ],
      isLoading: false,
    } as unknown as ReturnType<typeof apiHooks.useFamilies>);

    vi.mocked(apiHooks.useParentsWithInvited).mockImplementation(
      (familyId) => mockedUseParents(familyId) as unknown as ReturnType<typeof apiHooks.useParentsWithInvited>,
    );
    mockedUseParents.mockReturnValue({
      data: [
        {
          id: 'parent-1',
          familyId: 'fam-1',
          fullName: 'Alex Rowe',
          email: 'alex@example.com',
          role: 'primary',
          status: 'active',
          color: 'violet',
          avatarUrl: null,
          auth0Id: 'auth0|test',
          lastSignedInAt: '2026-01-01T00:00:00.000Z',
        },
      ],
    } as unknown as ReturnType<typeof apiHooks.useParents>);

    mockedUseChildren.mockReturnValue({
      data: [
        {
          id: 'child-1',
          familyId: 'fam-1',
          fullName: 'Theo Rowe',
          dateOfBirth: '2016-04-22',
          school: 'River Elementary',
          medicalNotes: '',
        },
      ],
    } as unknown as ReturnType<typeof apiHooks.useChildren>);

    mockedUseEvents.mockReturnValue({
      data: [],
    } as unknown as ReturnType<typeof apiHooks.useEvents>);

    mockedUseScheduleChangeRequests.mockReturnValue({
      data: [],
    } as unknown as ReturnType<typeof apiHooks.useScheduleChangeRequests>);

    mockedUseCreateEvent.mockReturnValue({
      mutateAsync: createEventMutate,
    } as unknown as ReturnType<typeof apiHooks.useCreateEvent>);

    mockedUseUpdateEvent.mockReturnValue({
      mutateAsync: vi.fn(),
    } as unknown as ReturnType<typeof apiHooks.useUpdateEvent>);

    mockedUseDeleteEvent.mockReturnValue({
      mutateAsync: vi.fn(),
    } as unknown as ReturnType<typeof apiHooks.useDeleteEvent>);

    mockedUseSkipOccurrence.mockReturnValue({
      mutateAsync: vi.fn(),
    } as unknown as ReturnType<typeof apiHooks.useSkipOccurrence>);

    mockedUseApproveScheduleChangeRequest.mockReturnValue({
      mutateAsync: vi.fn(),
    } as unknown as ReturnType<typeof apiHooks.useApproveScheduleChangeRequest>);

    mockedUseDeclineScheduleChangeRequest.mockReturnValue({
      mutateAsync: vi.fn(),
    } as unknown as ReturnType<typeof apiHooks.useDeclineScheduleChangeRequest>);
  });

  it('renders calendar view', async () => {
    render(
      <MemoryRouter>
        <CalendarPage />
      </MemoryRouter>,
    );

    await waitFor(() => {
      expect(screen.getByRole('heading', { name: 'Family calendar' })).toBeInTheDocument();
    });
  });

  it('opens event creation drawer and submits a new event', async () => {
    const user = userEvent.setup();

    render(
      <MemoryRouter>
        <CalendarPage />
      </MemoryRouter>,
    );

    await waitFor(() => {
      expect(screen.getByRole('button', { name: 'Add event' })).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: 'Add event' }));
    await user.type(screen.getByPlaceholderText('e.g. Football training'), 'Test Event');
    await user.click(screen.getByRole('button', { name: 'Add event' }));

    await waitFor(() => {
      expect(createEventMutate).toHaveBeenCalled();
    });
  });

  it('opens the school events Term Time found from the header', async () => {
    const user = userEvent.setup();
    const acceptMutate = vi.fn().mockResolvedValue({});
    vi.mocked(apiHooks.useAcceptSchoolSuggestion).mockReturnValue({
      mutateAsync: acceptMutate,
    } as unknown as ReturnType<typeof apiHooks.useAcceptSchoolSuggestion>);
    vi.mocked(apiHooks.useSchoolSuggestions).mockReturnValue({
      data: [
        {
          id: 'sugg-1',
          status: 'pending',
          review: null,
          childIds: ['child-1'],
          details: {
            title: 'Winter Sing Along',
            startDate: '2026-12-10',
            endDate: '2026-12-10',
            startTime: '15:00',
            endTime: null,
            location: null,
            notes: null,
            sourceTime: '3 PM',
          },
          proposed: null,
          sourceTitles: ['Year 5 and Year 6 Winter Sing Along'],
          calendarEventId: null,
        },
      ],
    } as unknown as ReturnType<typeof apiHooks.useSchoolSuggestions>);

    render(
      <MemoryRouter>
        <CalendarPage />
      </MemoryRouter>,
    );

    await user.click(await screen.findByRole('button', { name: 'From school (1)' }));
    expect(await screen.findByText('For Theo')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Add to calendar' }));
    expect(acceptMutate).toHaveBeenCalledWith({ familyId: 'fam-1', id: 'sugg-1' });
  });

  describe('for a family viewer', () => {
    const today = new Date();
    const ymd = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`;

    beforeEach(() => {
      mockedUseFamilies.mockReturnValue({
        data: [familyWith(viewerMembership(), { id: 'fam-1' })],
        isLoading: false,
      } as unknown as ReturnType<typeof apiHooks.useFamilies>);
      mockedUseEvents.mockReturnValue({
        data: [
          {
            id: 'swim',
            type: 'activity',
            title: 'Swimming',
            startDate: ymd,
            endDate: ymd,
            startTime: '16:00',
            endTime: '17:00',
            allDay: false,
            parentId: null,
            parentIds: ['parent-1'],
            childIds: ['child-1'],
            location: 'Leisure centre',
            notes: 'Bring goggles',
            recurring: null,
          },
        ],
      } as unknown as ReturnType<typeof apiHooks.useEvents>);
    });

    it('never asks for change requests or school suggestions, and offers no Add event', async () => {
      render(
        <MemoryRouter>
          <CalendarPage />
        </MemoryRouter>,
      );

      expect(await screen.findByRole('heading', { name: 'Family calendar' })).toBeInTheDocument();
      expect(screen.queryByRole('button', { name: 'Add event' })).not.toBeInTheDocument();
      expect(mockedUseScheduleChangeRequests).toHaveBeenCalled();
      mockedUseScheduleChangeRequests.mock.calls.forEach(([familyId]) => expect(familyId).toBeUndefined());
      vi.mocked(apiHooks.useSchoolSuggestions).mock.calls.forEach(([familyId]) =>
        expect(familyId).toBeUndefined(),
      );
      expect(mockedUseEvents).toHaveBeenCalledWith('fam-1');
    });

    it('opens an event to read, with no form, delete or change request', async () => {
      render(
        <MemoryRouter initialEntries={['/calendar?event=swim']}>
          <CalendarPage />
        </MemoryRouter>,
      );

      expect((await screen.findAllByRole('heading', { name: 'Event' })).length).toBeGreaterThan(0);
      expect(screen.getByText('Bring goggles')).toBeInTheDocument();
      expect(screen.getByText('Leisure centre')).toBeInTheDocument();
      expect(screen.getAllByRole('button', { name: 'Close' }).length).toBeGreaterThan(0);
      expect(screen.queryByRole('button', { name: 'Save changes' })).not.toBeInTheDocument();
      expect(screen.queryByRole('button', { name: /Delete/ })).not.toBeInTheDocument();
      expect(screen.queryByRole('button', { name: /Request a change/ })).not.toBeInTheDocument();
      expect(screen.queryByPlaceholderText('e.g. Football training')).not.toBeInTheDocument();
    });

    it('ignores a link that would open the add form', async () => {
      render(
        <MemoryRouter initialEntries={['/calendar?create=true']}>
          <CalendarPage />
        </MemoryRouter>,
      );

      expect(await screen.findByRole('heading', { name: 'Family calendar' })).toBeInTheDocument();
      expect(screen.queryByPlaceholderText('e.g. Football training')).not.toBeInTheDocument();
    });
  });
});
