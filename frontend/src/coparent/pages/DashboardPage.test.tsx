import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { testExpense } from '../components/expenses/testExpense';
import { ToastProvider } from '../components/ui/ToastProvider';
import * as apiHooks from '../hooks/api';
import { familyWith, viewerMembership } from '../test/memberships';
import type { ExpenseSummary } from '../types/expenses';

import DashboardPage from './DashboardPage';

vi.mock('../hooks/api', () => ({
  useChildren: vi.fn(),
  useConversations: vi.fn(),
  useCurrentParentId: vi.fn(),
  useCurrentUser: vi.fn(),
  useDocuments: vi.fn(),
  useEvents: vi.fn(),
  useExpenseSummary: vi.fn(),
  useExpenseTransition: vi.fn(),
  useExpenses: vi.fn(),
  useFamilies: vi.fn(),
  useInvitationHistory: vi.fn(),
  useInvitations: vi.fn(),
  useLearning: vi.fn(),
  usePraise: vi.fn(),
  useSendPraise: vi.fn(),
  useParents: vi.fn(),
  useParentsWithInvited: vi.fn(),
  useResendInvitation: vi.fn(),
  useScheduleChangeRequests: vi.fn(),
  useUpdateCurrentUser: vi.fn(),
}));

const query = <T,>(data: T) => ({ data, isLoading: false }) as never;
const mutation = (mutateAsync = vi.fn().mockResolvedValue({})) => ({ mutateAsync, isPending: false }) as never;

const simon = { id: 'simon', familyId: 'fam', fullName: 'Simon Rowe', role: 'primary' as const, status: 'active' };
const rhian = {
  id: 'rhian',
  familyId: 'fam',
  fullName: 'Rhian Raftopoulos',
  email: 'rhian@example.com',
  role: 'co-parent' as const,
  status: 'invited',
};

const summary = (overrides: Partial<ExpenseSummary> = {}): ExpenseSummary => ({
  currency: 'GBP',
  balance: {
    netPence: 0,
    debtorParentId: null,
    creditorParentId: null,
    expenseCount: 0,
    awaitingYourConfirmationPence: 0,
    awaitingTheirConfirmationPence: 0,
    carriedPence: 0,
  },
  needsYourAgreement: { count: 0, totalPence: 0 },
  needsYourAction: 0,
  awaitingOther: 0,
  upcoming: { count: 0, totalPence: 0, yourSharePence: 0, next: [] },
  thisMonth: { totalPence: 0, yourSharePence: 0, byCategory: [] },
  ...overrides,
});

const transition = vi.fn().mockResolvedValue({});
const resend = vi.fn().mockResolvedValue({});

const renderPage = () =>
  render(
    <ToastProvider>
      <MemoryRouter>
        <DashboardPage />
      </MemoryRouter>
    </ToastProvider>,
  );

describe('DashboardPage', () => {
  beforeEach(() => {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date(2026, 9, 10, 15, 45));
    vi.mocked(apiHooks.useFamilies).mockReturnValue(
      query([{ id: 'fam', name: 'Rowe', timeZone: 'Europe/London', parentIds: [], childIds: [], invitationIds: [], createdAt: '2026-09-20T10:00:00Z' }]),
    );
    vi.mocked(apiHooks.useCurrentUser).mockReturnValue(query({ auth0Id: 'a', email: 's@example.com', profiles: [], isNewUser: false }));
    vi.mocked(apiHooks.useCurrentParentId).mockReturnValue('simon');
    vi.mocked(apiHooks.useParents).mockReturnValue(query([simon]));
    vi.mocked(apiHooks.useParentsWithInvited).mockReturnValue(query([simon, rhian]));
    vi.mocked(apiHooks.useChildren).mockReturnValue(
      query([
        { id: 'ethan', familyId: 'fam', fullName: 'Ethan Rowe', dateOfBirth: '2016-05-01' },
        { id: 'ava', familyId: 'fam', fullName: 'Ava Rowe', dateOfBirth: '2019-03-01' },
      ]),
    );
    vi.mocked(apiHooks.useInvitations).mockReturnValue(
      query([
        { id: 'inv', familyId: 'fam', email: 'Rhian@example.com', role: 'co-parent', status: 'pending', sentAt: '2026-10-08T19:12:00Z', expiresAt: '2026-10-22T19:12:00Z' },
      ]),
    );
    vi.mocked(apiHooks.useConversations).mockReturnValue(query([]));
    vi.mocked(apiHooks.useEvents).mockReturnValue(query([]));
    vi.mocked(apiHooks.useDocuments).mockReturnValue(query([]));
    vi.mocked(apiHooks.useLearning).mockReturnValue(query(undefined));
    vi.mocked(apiHooks.useScheduleChangeRequests).mockReturnValue(query([]));
    vi.mocked(apiHooks.useExpenses).mockReturnValue(query([]));
    vi.mocked(apiHooks.useExpenseSummary).mockReturnValue(query(summary()));
    vi.mocked(apiHooks.useExpenseTransition).mockReturnValue(mutation(transition));
    vi.mocked(apiHooks.useResendInvitation).mockReturnValue(mutation(resend));
    vi.mocked(apiHooks.useInvitationHistory).mockReturnValue(query(undefined));
    vi.mocked(apiHooks.useUpdateCurrentUser).mockReturnValue(mutation());
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.clearAllMocks();
  });

  it('asks the parent to chase an invitation that is still open, by the invitee name', async () => {
    const user = userEvent.setup();
    renderPage();

    const needs = screen.getByRole('region', { name: 'Needs you' });
    expect(needs).toHaveTextContent("Rhian hasn't joined yet");
    expect(needs).toHaveTextContent('Invitation sent Thursday 8 October.');
    await user.click(within(needs).getByRole('button', { name: 'Resend invitation' }));
    expect(resend).toHaveBeenCalledWith({ id: 'inv', familyId: 'fam' });
  });

  it('says how many times the invitee has been asked, and links to the history', () => {
    vi.mocked(apiHooks.useInvitationHistory).mockReturnValue(
      query({
        invitationId: 'inv',
        status: 'pending',
        email: 'rhian@example.com',
        role: 'co-parent',
        expiresAt: '2026-10-22T19:12:00Z',
        counts: { invitations: 11, emailed: 6, notEmailed: 5, failed: 0, linksCopied: 3, opened: 0 },
        firstSentAt: '2026-09-01T12:00:00Z',
        entries: [],
      }),
    );
    renderPage();

    expect(apiHooks.useInvitationHistory).toHaveBeenCalledWith('inv');
    const needs = screen.getByRole('region', { name: 'Needs you' });
    expect(needs).toHaveTextContent('Invited 11 times since Tuesday 1 September, 6 by email. Last sent Thursday 8 October.');
    expect(within(needs).getByRole('button', { name: 'See history' })).toBeInTheDocument();
  });

  it('puts an expense the other parent sent first, agreeable in one press, without counting it twice', async () => {
    const user = userEvent.setup();
    const deposit = testExpense({
      id: 'ski',
      title: 'Ski trip deposit',
      amountPence: 24000,
      shares: [
        { parentId: 'simon', percent: 50, sharePence: 12000 },
        { parentId: 'rhian', percent: 50, sharePence: 12000 },
      ],
      agreement: { status: 'pending', requestedBy: 'rhian', respondedBy: null, respondedAt: null, note: null },
    });
    vi.mocked(apiHooks.useExpenses).mockReturnValue(query([deposit]));
    vi.mocked(apiHooks.useExpenseSummary).mockReturnValue(query(summary({ needsYourAction: 1 })));
    renderPage();

    const needs = screen.getByRole('region', { name: 'Needs you' });
    const items = needs.querySelectorAll('.cp-brief__ask');
    expect(items[0]).toHaveTextContent('Ski trip deposit · £240.00');
    expect(items[0]).toHaveTextContent('Your share is £120.00.');
    expect(needs).not.toHaveTextContent('waiting on you');
    await user.click(within(items[0] as HTMLElement).getByRole('button', { name: 'Agree' }));
    expect(transition).toHaveBeenCalledWith({ familyId: 'fam', expense: deposit, transition: 'agree' });
  });

  it('lists a schedule change the other parent asked for and an unread message', () => {
    vi.mocked(apiHooks.useParentsWithInvited).mockReturnValue(query([simon, { ...rhian, status: 'active' }]));
    vi.mocked(apiHooks.useInvitations).mockReturnValue(query([]));
    vi.mocked(apiHooks.useScheduleChangeRequests).mockReturnValue(
      query([
        { id: 'req', status: 'pending', requestedBy: 'rhian', reason: 'Work trip that weekend', proposedChange: {} },
        { id: 'mine', status: 'pending', requestedBy: 'simon', reason: 'My own request', proposedChange: {} },
      ]),
    );
    vi.mocked(apiHooks.useConversations).mockReturnValue(
      query([
        {
          id: 'conv',
          type: 'message',
          subject: 'Half term',
          lastMessageAt: '2026-10-10T10:00:00Z',
          unreadCount: 1,
          participants: {},
          messages: [{ id: 'm', senderId: 'rhian', content: 'Can you take them on the Tuesday?', timestamp: '', isRead: false, deliveryStatus: 'delivered' }],
        },
      ]),
    );
    renderPage();

    const needs = screen.getByRole('region', { name: 'Needs you' });
    expect(needs).toHaveTextContent('Rhian asked to change the schedule');
    expect(needs).toHaveTextContent('Work trip that weekend');
    expect(needs).not.toHaveTextContent('My own request');
    expect(needs).toHaveTextContent('Half term');
    expect(needs).toHaveTextContent('Can you take them on the Tuesday?');
  });

  it('says who owes whom in the money line', () => {
    vi.mocked(apiHooks.useExpenseSummary).mockReturnValue(
      query(
        summary({
          balance: {
            netPence: 4245,
            debtorParentId: 'rhian',
            creditorParentId: 'simon',
            expenseCount: 2,
            awaitingYourConfirmationPence: 0,
            awaitingTheirConfirmationPence: 0,
            carriedPence: 0,
          },
        }),
      ),
    );
    renderPage();

    const money = screen.getByRole('region', { name: 'Shared expenses' });
    expect(money).toHaveTextContent('Rhian owes you £42.45');
    expect(within(money).getByRole('button', { name: 'Settle up' })).toBeInTheDocument();
  });

  it('offers a parent a way to record a concern from the dashboard', () => {
    renderPage();

    expect(screen.getByRole('button', { name: 'Record a concern' })).toBeInTheDocument();
  });

  it('says the children are with this parent when a custody day says so', () => {
    vi.mocked(apiHooks.useEvents).mockReturnValue(
      query([
        {
          id: 'weekend',
          type: 'custody',
          title: 'With Simon',
          startDate: '2026-10-10T00:00:00Z',
          endDate: '2026-10-11T00:00:00Z',
          allDay: true,
          parentId: 'simon',
          childIds: ['ethan', 'ava'],
          notes: null,
          recurring: null,
        },
      ]),
    );
    renderPage();

    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Ethan and Ava are with you.');
  });

  describe('for a family viewer', () => {
    // A query a viewer may not make is skipped, so it answers nothing.
    const onlyWithFamily = <T,>(data: T) => (familyId?: string) => query(familyId ? data : undefined);

    beforeEach(() => {
      vi.mocked(apiHooks.useFamilies).mockReturnValue(query([familyWith(viewerMembership())]));
      vi.mocked(apiHooks.useCurrentParentId).mockReturnValue(undefined);
      vi.mocked(apiHooks.useChildren).mockReturnValue(
        query([
          {
            id: 'ethan',
            familyId: 'fam',
            fullName: 'Ethan Rowe',
            dateOfBirth: '2016-05-01',
            school: 'Kilmorie Primary',
            medicalNotes: null,
          },
          { id: 'ava', familyId: 'fam', fullName: 'Ava Rowe', dateOfBirth: '2019-10-25' },
        ]),
      );
      vi.mocked(apiHooks.useEvents).mockReturnValue(
        query([
          {
            id: 'weekend',
            type: 'custody',
            title: 'With Rhian',
            startDate: '2026-10-08T00:00:00Z',
            endDate: '2026-10-11T00:00:00Z',
            allDay: true,
            parentId: 'rhian',
            childIds: ['ethan', 'ava'],
            notes: null,
            recurring: null,
          },
          {
            id: 'with-simon',
            type: 'custody',
            title: 'With Simon',
            startDate: '2026-10-12T00:00:00Z',
            endDate: '2026-10-14T00:00:00Z',
            allDay: true,
            parentId: 'simon',
            childIds: ['ethan', 'ava'],
            notes: null,
            recurring: null,
          },
        ]),
      );
      vi.mocked(apiHooks.useParentsWithInvited).mockReturnValue(query([simon, { ...rhian, status: 'active' }]));
      vi.mocked(apiHooks.useExpenses).mockImplementation(onlyWithFamily([testExpense({ id: 'x' })]));
      vi.mocked(apiHooks.useExpenseSummary).mockImplementation(onlyWithFamily(summary({ needsYourAction: 3 })));
      vi.mocked(apiHooks.useInvitations).mockImplementation(onlyWithFamily([]));
      vi.mocked(apiHooks.useConversations).mockImplementation(onlyWithFamily([]));
      vi.mocked(apiHooks.useScheduleChangeRequests).mockImplementation(onlyWithFamily([]));
      vi.mocked(apiHooks.useDocuments).mockImplementation(onlyWithFamily([]));
    });

    it("lists the children's schools, and medical notes only with that grant", () => {
      vi.mocked(apiHooks.useFamilies).mockReturnValue(
        query([familyWith(viewerMembership({ medicalNotes: true }))]),
      );
      vi.mocked(apiHooks.useChildren).mockReturnValue(
        query([
          {
            id: 'ethan',
            familyId: 'fam',
            fullName: 'Ethan Rowe',
            dateOfBirth: '2016-05-01',
            school: 'Kilmorie Primary',
            medicalNotes: 'Peanut allergy',
          },
        ]),
      );

      renderPage();

      const section = screen.getByRole('region', { name: 'The children' });
      expect(section).toHaveTextContent('Kilmorie Primary');
      expect(section).toHaveTextContent('Medical notes: Peanut allergy');
    });

    it('shows no medical notes without the grant, even if the server sent some', () => {
      vi.mocked(apiHooks.useChildren).mockReturnValue(
        query([
          {
            id: 'ethan',
            familyId: 'fam',
            fullName: 'Ethan Rowe',
            dateOfBirth: '2016-05-01',
            school: 'Kilmorie Primary',
            medicalNotes: 'Peanut allergy',
          },
        ]),
      );

      renderPage();

      const section = screen.getByRole('region', { name: 'The children' });
      expect(section).toHaveTextContent('Kilmorie Primary');
      expect(section).not.toHaveTextContent('Peanut allergy');
    });

    it('never asks for expenses, messages, invitations, change requests or the whole library', () => {
      renderPage();

      for (const hook of [
        apiHooks.useExpenses,
        apiHooks.useExpenseSummary,
        apiHooks.useInvitations,
        apiHooks.useInvitationHistory,
        apiHooks.useConversations,
        apiHooks.useScheduleChangeRequests,
        apiHooks.useDocuments,
      ]) {
        expect(hook).toHaveBeenCalled();
        vi.mocked(hook).mock.calls.forEach(([familyId]) => expect(familyId).toBeUndefined());
      }
      expect(apiHooks.useEvents).toHaveBeenCalledWith('fam');
      expect(apiHooks.useChildren).toHaveBeenCalledWith('fam');
    });

    it("shows who has the children, the next handover and the children's birthdays", () => {
      renderPage();

      expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Ethan and Ava are with Rhian.');
      expect(screen.getByText(/Next handover/)).toHaveTextContent('Next handover Monday 12 October, to Simon.');
      const birthdays = screen.getByRole('region', { name: 'Birthdays' });
      expect(birthdays).toHaveTextContent('Sun 25 Oct');
      expect(birthdays).toHaveTextContent('AvaTurns 7');
      expect(birthdays).not.toHaveTextContent('Ethan');
    });

    it('offers nothing to act on: no Needs you, money, Add event, Quick add or family setup', () => {
      renderPage();

      expect(screen.queryByRole('region', { name: 'Needs you' })).not.toBeInTheDocument();
      expect(screen.queryByRole('region', { name: 'Shared expenses' })).not.toBeInTheDocument();
      expect(screen.queryByRole('button', { name: 'Add event' })).not.toBeInTheDocument();
      expect(screen.queryByRole('button', { name: 'Record a concern' })).not.toBeInTheDocument();
      expect(screen.queryByRole('button', { name: 'Quick add' })).not.toBeInTheDocument();
      expect(screen.queryByRole('button', { name: 'Family settings' })).not.toBeInTheDocument();
      expect(screen.queryByRole('button', { name: 'Your profile' })).not.toBeInTheDocument();
    });
  });

  describe('the learning game', () => {
    const week = {
      nickname: 'Pip',
      days: [true, false, true, false, false, false, false],
      lines: ['4 questions, 3 right first time.', 'Finding tricky: **Verbs**.'],
      wordsDue: '2026-10-09',
      wordsNext: '2026-10-16',
    };
    const learning = (gameUrl: string | null, wordsDue: string | null = week.wordsDue) =>
      vi.mocked(apiHooks.useLearning).mockReturnValue(
        query({ children: [{ childId: 'mia', week: { ...week, wordsDue } }], gameUrl, weeklyEmail: true }),
      );

    beforeEach(() => {
      vi.mocked(apiHooks.useChildren).mockReturnValue(
        query([
          { id: 'leo', familyId: 'fam', fullName: 'Leo Morgan', dateOfBirth: '2016-05-01' },
          { id: 'mia', familyId: 'fam', fullName: 'Mia Morgan', dateOfBirth: '2019-03-01' },
        ]),
      );
    });

    it('shows only the linked child, under the name the family uses', () => {
      learning(null);
      renderPage();
      const section = screen.getByRole('region', { name: 'Learning this week' });
      expect(within(section).getAllByRole('listitem')).toHaveLength(1);
      expect(section).toHaveTextContent('Mia4 questions, 3 right first time.Finding tricky: Verbs.');
      expect(within(section).getByText('Verbs').tagName).toBe('STRONG');
      expect(within(section).getByRole('img', { name: 'Played on Monday, Wednesday' })).toBeInTheDocument();
      expect(within(section).getByRole('button', { name: 'Send Mia a well done' })).toBeInTheDocument();
    });

    it('leaves the section out when no child is linked', () => {
      vi.mocked(apiHooks.useLearning).mockReturnValue(query({ children: [], gameUrl: null, weeklyEmail: true }));
      renderPage();
      expect(screen.queryByRole('region', { name: 'Learning this week' })).not.toBeInTheDocument();
    });

    it.each([
      ['2026-10-09', 'They were due on Friday.'],
      ['2026-10-10', "They're due today."],
      ['2026-10-11', "They're due by Sunday."],
    ])('asks whoever can open the game to scan words due on %s', async (due, detail) => {
      const open = vi.spyOn(window, 'open').mockReturnValue(null);
      learning('https://game.example/grown-ups', due);
      renderPage();
      const needs = screen.getByRole('region', { name: 'Needs you' });
      expect(needs).toHaveTextContent("Mia's spellings haven't been scanned");
      expect(needs).toHaveTextContent(detail);
      await userEvent.click(within(needs).getByRole('button', { name: 'Scan words' }));
      expect(open).toHaveBeenCalledWith('https://game.example/grown-ups/scan', '_blank', 'noopener');
    });

    it('asks nobody who cannot open the game, and nobody once the words are in', () => {
      learning(null);
      const { unmount } = renderPage();
      expect(screen.queryByText(/haven't been scanned/)).not.toBeInTheDocument();
      unmount();
      learning('https://game.example/grown-ups', null);
      renderPage();
      expect(screen.queryByText(/haven't been scanned/)).not.toBeInTheDocument();
    });

    it('gives a viewer who helps with the game that one thing under Needs you', () => {
      vi.mocked(apiHooks.useInvitations).mockReturnValue(query([]));
      vi.mocked(apiHooks.useFamilies).mockReturnValue(query([familyWith(viewerMembership())]));
      learning('https://game.example/grown-ups');
      const { unmount } = renderPage();
      expect(screen.getByRole('region', { name: 'Needs you' }).querySelectorAll('.cp-brief__ask')).toHaveLength(1);
      unmount();
      learning(null);
      renderPage();
      expect(screen.queryByRole('region', { name: 'Needs you' })).not.toBeInTheDocument();
      expect(screen.getByRole('region', { name: 'Learning this week' })).toBeInTheDocument();
    });
  });
});
