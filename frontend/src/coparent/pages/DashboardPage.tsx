import { useMemo } from 'react';
import { useNavigate } from 'react-router-dom';

import { useQuickAdd } from '../components/assistant';
import { dateToYmd } from '../components/calendar/recurrence';
import { useNow } from '../components/calendar/timeGrid';
import {
  DashboardBriefing,
  type BriefingMoney,
  type NeedsYouItem,
} from '../components/dashboard/DashboardBriefing';
import {
  briefingChildren,
  custodyParentOn,
  nextHandover,
  upcomingBirthdays,
} from '../components/dashboard/briefing';
import { dueLine, expiringSoon } from '../components/documents/documentText';
import { formatMoney } from '../components/expenses/money';
import { firstName } from '../components/expenses/parentTone';
import { LearningThisWeek } from '../components/learning/LearningThisWeek';
import { useToast } from '../components/ui/ToastProvider';
import {
  useChildren,
  useConversations,
  useCurrentParentId,
  useDocuments,
  useEvents,
  useExpenseSummary,
  useExpenseTransition,
  useExpenses,
  useInvitationHistory,
  useInvitations,
  useLearning,
  useParents,
  useParentsWithInvited,
  useResendInvitation,
  useScheduleChangeRequests,
} from '../hooks/api';
import { useActiveFamily } from '../hooks/useMembership';
import type { FamilyPermission } from '../lib/api/client';

const SENT_ON = new Intl.DateTimeFormat('en-GB', { weekday: 'long', day: 'numeric', month: 'long' });

const sentOn = (iso: string) => {
  const date = new Date(iso);
  return Number.isNaN(date.getTime()) ? null : SENT_ON.format(date).replace(',', '');
};

const preview = (text: string, length = 90) =>
  text.length > length ? `${text.slice(0, length - 1).trimEnd()}…` : text;

const DashboardPage = () => {
  const navigate = useNavigate();
  const { showToast } = useToast();
  const quickAdd = useQuickAdd();
  const now = useNow();

  const { family, familyId: activeFamilyId, isLoading: familiesLoading, can } = useActiveFamily();
  // Each read is made only by a member allowed it, so a family viewer's dashboard asks for the
  // calendar, children and parents and nothing about money, messages or invitations.
  const allowed = (permission: FamilyPermission) => (can(permission) ? activeFamilyId : undefined);

  const currentParentId = useCurrentParentId(activeFamilyId);
  const { data: parents = [], isLoading: parentsLoading } = useParents(allowed('MEMBERS_READ'));
  // Expenses, messages and invitations can name a co-parent who has not joined yet.
  const { data: allParents = [] } = useParentsWithInvited(allowed('MEMBERS_READ'));
  const { data: children = [], isLoading: childrenLoading } = useChildren(allowed('CHILDREN_READ'));
  const { data: invitations = [] } = useInvitations(allowed('INVITATIONS_READ'));
  // How many times the co-parent has been asked to join, for the parent who may resend it.
  const pendingCoParentInvite = invitations.find(
    (invitation) => invitation.status === 'pending' && invitation.role !== 'viewer',
  );
  const { data: inviteHistory } = useInvitationHistory(
    can('COPARENT_INVITE') ? pendingCoParentInvite?.id : undefined,
  );
  const { data: conversations = [] } = useConversations(allowed('MESSAGES'));
  const { data: events = [], isLoading: eventsLoading } = useEvents(allowed('CALENDAR_READ'));
  const { data: scheduleChangeRequests = [] } = useScheduleChangeRequests(allowed('SCHEDULE_CHANGES'));
  const { data: expenses = [] } = useExpenses(allowed('EXPENSES'));
  const { data: expenseSummary } = useExpenseSummary(allowed('EXPENSES'));
  // Expiry reminders are a parent's job; a viewer sees only what is shared, and acts on nothing.
  const { data: documents = [] } = useDocuments(allowed('DOCUMENTS_READ_ALL'));
  const { data: learning } = useLearning(allowed('LEARNING'));
  const expenseTransition = useExpenseTransition();
  const resendInvitation = useResendInvitation();

  const kids = useMemo(() => briefingChildren(children), [children]);

  const otherParents = allParents.filter((parent) => parent.id !== currentParentId);
  const otherParent =
    otherParents.find((parent) => parent.status === 'active') ??
    otherParents.find((parent) => parent.status === 'invited');
  const otherName = firstName(otherParent);
  const nameOf = (parentId: string) =>
    parentId === currentParentId
      ? 'you'
      : firstName(allParents.find((parent) => parent.id === parentId), 'your co-parent');

  const today = dateToYmd(now);
  const custodyParentId = useMemo(() => custodyParentOn(events, today), [events, today]);
  const handover = useMemo(() => nextHandover(events, today), [events, today]);

  const agreeToExpense = async (expenseId: string) => {
    const expense = expenses.find((entry) => entry.id === expenseId);
    if (!activeFamilyId || !expense) return;
    try {
      await expenseTransition.mutateAsync({ familyId: activeFamilyId, expense, transition: 'agree' });
      showToast({ variant: 'success', title: 'Agreed', description: `${expense.title} is agreed.` });
    } catch {
      showToast({ variant: 'error', title: 'That did not work', description: 'Reload and try again.' });
    }
  };

  const resend = async (invitationId: string) => {
    if (!activeFamilyId) return;
    try {
      await resendInvitation.mutateAsync({ id: invitationId, familyId: activeFamilyId });
      showToast({ variant: 'success', title: 'Invitation resent', description: 'A new invitation email is on its way.' });
    } catch {
      showToast({ variant: 'error', title: 'Invitation not sent', description: 'Try again.' });
    }
  };

  // Everything waiting on this parent, most consequential first: money they are asked to agree,
  // decisions the other parent asked for, then unread messages and anyone not yet joined.
  const needs: NeedsYouItem[] = [];

  const expenseApprovals = expenses.filter(
    (expense) => expense.agreement.status === 'pending' && expense.agreement.requestedBy !== currentParentId,
  );
  expenseApprovals.forEach((expense) => {
    const myShare = expense.shares.find((share) => share.parentId === currentParentId)?.sharePence ?? 0;
    needs.push({
      id: `expense-${expense.id}`,
      kind: 'expense',
      title: `${expense.title} · ${formatMoney(expense.amountPence)}`,
      detail: `${otherName} added it and asks you to agree. Your share is ${formatMoney(myShare)}.`,
      actions: [
        { label: 'Open expense', onClick: () => navigate(`/expenses?expense=${encodeURIComponent(expense.id)}`) },
        {
          label: 'Agree',
          primary: true,
          disabled: expenseTransition.isPending,
          onClick: () => void agreeToExpense(expense.id),
        },
      ],
    });
  });

  const otherExpenseActions = Math.max(0, (expenseSummary?.needsYourAction ?? 0) - expenseApprovals.length);
  if (otherExpenseActions > 0) {
    needs.push({
      id: 'expenses-other',
      kind: 'expense',
      title:
        otherExpenseActions === 1
          ? 'An expense is waiting on you'
          : `${otherExpenseActions} expenses are waiting on you`,
      detail: 'A repayment to confirm, a dispute to settle or a payment to record.',
      actions: [{ label: 'Open expenses', primary: true, onClick: () => navigate('/expenses') }],
    });
  }

  scheduleChangeRequests
    .filter((request) => request.status === 'pending' && request.requestedBy !== currentParentId)
    .forEach((request) => {
      needs.push({
        id: `schedule-${request.id}`,
        kind: 'schedule',
        title: `${firstName(allParents.find((parent) => parent.id === request.requestedBy))} asked to change the schedule`,
        detail: preview(request.reason || 'No reason given.'),
        actions: [
          {
            label: 'Review request',
            primary: true,
            onClick: () => navigate(`/calendar?request=${encodeURIComponent(request.id)}`),
          },
        ],
      });
    });

  conversations.forEach((conversation) => {
    const request = conversation.permissionRequest;
    const openThread = () => navigate(`/messages?conversation=${encodeURIComponent(conversation.id)}`);
    if (request?.status === 'pending' && request.requestedBy !== currentParentId) {
      needs.push({
        id: `permission-${request.id}`,
        kind: 'permission',
        title: conversation.subject || `Permission for ${request.childName}`,
        detail: preview(request.description),
        actions: [{ label: 'Respond', primary: true, onClick: openThread }],
      });
    } else if (conversation.unreadCount > 0) {
      const last = conversation.messages?.[conversation.messages.length - 1];
      needs.push({
        id: `message-${conversation.id}`,
        kind: 'message',
        title: conversation.subject || `Message from ${otherName}`,
        detail: preview(last?.content ?? 'New message.'),
        actions: [{ label: 'Read message', primary: true, onClick: openThread }],
      });
    }
  });

  // A document expiring within 3 months: a passport takes weeks to renew.
  expiringSoon(documents, today).forEach((document) => {
    const line = dueLine(document, kids, today);
    needs.push({
      id: `document-${document.id}`,
      kind: 'document',
      title: line.title,
      detail: line.detail,
      actions: [
        {
          label: 'Open document',
          primary: true,
          onClick: () => navigate(`/documents?doc=${encodeURIComponent(document.id)}`),
        },
      ],
    });
  });

  // School words nobody has photographed yet, for whoever can open the game and do it.
  const gameUrl = learning?.gameUrl;
  if (gameUrl) {
    learning.children.forEach(({ childId, week }) => {
      const name = kids.find((kid) => kid.id === childId)?.firstName;
      if (!name || !week.wordsDue) return;
      const due = new Date(`${week.wordsDue}T12:00:00`).toLocaleDateString('en-GB', { weekday: 'long' });
      needs.push({
        id: `words-${childId}`,
        kind: 'learning',
        title: `${name}'s spellings haven't been scanned`,
        detail: `${week.wordsDue < today ? `They were due on ${due}` : week.wordsDue === today ? "They're due today" : `They're due by ${due}`}. Take a photo of the spelling book.`,
        actions: [
          {
            label: 'Scan words',
            primary: true,
            onClick: () => window.open(`${gameUrl}/scan`, '_blank', 'noopener'),
          },
        ],
      });
    });
  }

  // Co-parent invitations only: a family viewer not joining yet holds nothing up.
  invitations
    .filter((invitation) => invitation.status === 'pending' && invitation.role !== 'viewer')
    .forEach((invitation) => {
      const invited = allParents.find(
        (parent) => parent.status === 'invited' && parent.email?.toLowerCase() === invitation.email.toLowerCase(),
      );
      const name = invited ? firstName(invited) : invitation.email;
      const sent = sentOn(invitation.sentAt);
      const history = inviteHistory?.invitationId === invitation.id ? inviteHistory : undefined;
      const asked = history && history.counts.invitations > 1
        ? `Invited ${history.counts.invitations} times${history.firstSentAt ? ` since ${sentOn(history.firstSentAt)}` : ''}, ${history.counts.emailed} by email. `
        : '';
      needs.push({
        id: `invite-${invitation.id}`,
        kind: 'invite',
        title: `${name} hasn't joined yet`,
        detail: `${asked}${sent ? `${asked ? 'Last sent' : 'Invitation sent'} ${sent}. ` : ''}They can't see the calendar or agree to expenses until they join.`,
        actions: [
          {
            label: 'Resend invitation',
            primary: true,
            disabled: resendInvitation.isPending,
            onClick: () => void resend(invitation.id),
          },
          ...(history
            ? [{ label: 'See history', onClick: () => navigate('/settings/people') }]
            : []),
        ],
      });
    });

  const money: BriefingMoney | null = expenseSummary && can('EXPENSES')
    ? (() => {
        const { balance, upcoming } = expenseSummary;
        const addExpense = { label: 'Add expense', onClick: () => navigate('/expenses?new=1') };
        const upcomingLine =
          upcoming.count > 0
            ? `${upcoming.count === 1 ? 'One shared cost' : `${upcoming.count} shared costs`} coming up, your share ${formatMoney(upcoming.yourSharePence)}.`
            : 'No shared costs coming up.';
        if (balance.netPence === 0) {
          return { headline: 'All square', detail: upcomingLine, actions: [addExpense] };
        }
        const owedToMe = balance.creditorParentId === currentParentId;
        return {
          headline: owedToMe
            ? `${otherName} owes you ${formatMoney(balance.netPence)}`
            : `You owe ${otherName} ${formatMoney(balance.netPence)}`,
          detail: upcomingLine,
          actions: [
            addExpense,
            { label: 'Settle up', primary: true, onClick: () => navigate('/expenses?settle=1') },
          ],
        };
      })()
    : null;

  // "Your profile" edits the signed-in person, so it is offered only to someone with a profile
  // in this family (a parent; a viewer's name lives on their viewer record).
  const hasProfile = parents.some((parent) => parent.id === currentParentId);

  // A member who can act on nothing here (a family viewer) gets no "Needs you" section, unless
  // they also help run the learning game and it needs them. The children's birthdays are there instead.
  const canAct = (['EXPENSES', 'MESSAGES', 'SCHEDULE_CHANGES', 'INVITATIONS_READ'] as const).some(can);
  const birthdays = useMemo(
    () => (canAct ? undefined : upcomingBirthdays(children, today)),
    [canAct, children, today],
  );

  // Settings → Children is where parents see the children's school and medical notes; a member who
  // cannot open it (a viewer) sees them here, the notes only with that grant.
  const aboutChildren = useMemo(() => {
    if (can('CHILDREN_EDIT') || !can('CHILDREN_READ')) return undefined;
    return children.map((child, index) => ({
      child: kids[index],
      school: child.school?.trim() || null,
      medicalNotes: can('CHILD_MEDICAL_READ') ? child.medicalNotes?.trim() || null : null,
    }));
  }, [can, children, kids]);

  if (familiesLoading || parentsLoading || childrenLoading || eventsLoading) {
    return (
      <div className="cp-brief cp-brief--loading">
        <p className="cp-brief__empty">Loading your day…</p>
      </div>
    );
  }

  if (!family) {
    return (
      <main className="cp-brief">
        <h1 className="cp-brief__headline">No family yet.</h1>
        <p className="cp-brief__sub">Finish onboarding to create your first family.</p>
        <div className="cp-brief__actions">
          <button
            type="button"
            className="cp-button cp-button--primary cp-button--sm"
            onClick={() => navigate('/onboarding')}
          >
            Go to onboarding
          </button>
        </div>
      </main>
    );
  }

  return (
    <DashboardBriefing
      now={now}
      children={kids}
      events={events}
      custodyParentName={custodyParentId ? nameOf(custodyParentId) : null}
      handover={handover ? { date: handover.date, parentName: nameOf(handover.parentId) } : null}
      needs={canAct || needs.length > 0 ? needs : null}
      money={money}
      birthdays={birthdays}
      aboutChildren={aboutChildren}
      learning={
        activeFamilyId && learning && learning.children.length > 0 ? (
          <LearningThisWeek
            familyId={activeFamilyId}
            learning={learning}
            children={kids}
            onSeeEverything={() => navigate('/learning')}
          />
        ) : undefined
      }
      onQuickAdd={quickAdd.available ? quickAdd.open : undefined}
      onAddEvent={can('CALENDAR_EDIT') ? () => navigate('/calendar?create=true') : undefined}
      onRecordConcern={can('CONCERNS') ? () => navigate('/concerns?new=1') : undefined}
      onOpenCalendar={() => navigate('/calendar')}
      onOpenEvent={(eventId, occurrence) =>
        navigate(
          occurrence
            ? `/calendar?edit=${encodeURIComponent(eventId)}&occurrence=${occurrence}`
            : `/calendar?event=${encodeURIComponent(eventId)}`,
        )
      }
      onEditProfile={hasProfile ? () => navigate('/settings/profile') : undefined}
      onFamilySetup={
        can('CHILDREN_EDIT')
          ? () => navigate(children.length === 0 ? '/settings/children' : '/settings')
          : undefined
      }
    />
  );
};

export default DashboardPage;
