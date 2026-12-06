import { useState } from 'react';
import { useSearchParams } from 'react-router-dom';

import { CalendarView } from '../components/calendar/CalendarView';
import { EventCreationDrawer } from '../components/calendar/EventCreationDrawer';
import { SchoolSuggestionsDrawer } from '../components/calendar/SchoolSuggestionsDrawer';
import { ScheduleChangeDrawer } from '../components/calendar/ScheduleChangeDrawer';
import { ScheduleChangeRequestModal } from '../components/calendar/ScheduleChangeRequestModal';
import {
  useParentsWithInvited,
  useChildren,
  useEvents,
  useScheduleChangeRequests,
  useCreateEvent,
  useUpdateEvent,
  useDeleteEvent,
  useSkipOccurrence,
  useCurrentParentId,
  useApproveScheduleChangeRequest,
  useDeclineScheduleChangeRequest,
  useCreateScheduleChangeRequest,
  useDeleteScheduleChangeRequest,
  useSchoolSuggestions,
  useAcceptSchoolSuggestion,
  useDismissSchoolSuggestion,
  useReviewSchoolSuggestion,
} from '../hooks/api';
import { useActiveFamily } from '../hooks/useMembership';
import type { Event, ScheduleChangeRequest, Parent, Child } from '../types/calendar';

type ApiEvent = {
  _id?: string;
  id?: string;
  type?: string;
  title?: string;
  startDate?: string;
  endDate?: string;
  startTime?: string;
  endTime?: string;
  allDay?: boolean;
  parentId?: string | { _id?: string } | null;
  parentIds?: Array<string | { _id?: string }> | { _id?: string } | null;
  childIds?: Array<string | { _id?: string }>;
  location?: string;
  notes?: string | null;
  recurring?: Event['recurring'] | null;
  parentsFromCustody?: boolean;
  parentsOnly?: boolean | null;
};

type ApiScheduleChangeRequest = {
  _id?: string;
  id?: string;
  status?: ScheduleChangeRequest['status'];
  requestedBy?: string | { _id?: string };
  requestedAt?: string;
  resolvedBy?: string | { _id?: string } | null;
  resolvedAt?: string | null;
  originalEventId?: string | { _id?: string } | null;
  proposedChange?: ScheduleChangeRequest['proposedChange'];
  reason?: string;
  responseNote?: string | null;
};

const CalendarPage = () => {
  const [searchParams, setSearchParams] = useSearchParams();
  const { familyId: activeFamilyId, isLoading: familiesLoading, can } = useActiveFamily();
  // A family viewer reads the calendar and nothing else on this page: no editing, no change
  // requests between the parents and no school suggestions waiting for a parent's approval.
  const canEdit = can('CALENDAR_EDIT');
  const canRequestChanges = can('SCHEDULE_CHANGES');
  const canReviewSchool = can('SCHOOL_SUGGESTIONS');
  const dateToYmd = (date: Date) => {
    const year = date.getFullYear();
    const month = String(date.getMonth() + 1).padStart(2, '0');
    const day = String(date.getDate()).padStart(2, '0');
    return `${year}-${month}-${day}`;
  };
  const todayYmd = dateToYmd(new Date());
  const normalizeDate = (value: string | undefined, fallback: string) => {
    if (!value) return fallback;
    return value.includes('T') ? value.slice(0, 10) : value;
  };
  const unwrapId = (value: string | { _id?: string } | null | undefined) => {
    if (!value) return null;
    if (typeof value === 'string') return value;
    return value._id ?? null;
  };
  const normalizeIdArray = (value: ApiEvent['parentIds'] | ApiEvent['childIds']) => {
    if (!value) return [];
    if (Array.isArray(value)) {
      return value
        .map((entry) => (typeof entry === 'string' ? entry : entry?._id))
        .filter((id): id is string => Boolean(id));
    }
    const single = typeof value === 'string' ? value : value?._id;
    return single ? [single] : [];
  };

  // Get drawer state from URL
  const isCreating = canEdit && searchParams.get('create') === 'true';
  // `event` is the link other screens hand out (the dashboard, an applied assistant action);
  // it opens the same drawer as `edit`.
  const editingEventId = searchParams.get('edit') || searchParams.get('event') || undefined;
  const occurrenceDate = searchParams.get('occurrence') || undefined;
  // `request` is what an applied assistant action links to; `requests` opens the list.
  const linkedRequestId = searchParams.get('request') || undefined;
  const requestsOpen =
    canRequestChanges && (Boolean(linkedRequestId) || searchParams.get('requests') === '1');
  // `school=1` is what the "school events need a look" email links to.
  const schoolOpen = canReviewSchool && searchParams.get('school') === '1';
  const [changeTarget, setChangeTarget] = useState<Event | null>(null);
  const isEditing = Boolean(editingEventId);
  const initialDate = searchParams.get('date') || todayYmd;

  // A co-parent invited and not yet joined is on the calendar too: custody usually starts
  // before they accept, and accepting keeps their id, so their events become theirs.
  const { data: parentsWithInvited = [] } = useParentsWithInvited(activeFamilyId);
  const { data: children = [] } = useChildren(activeFamilyId);
  const { data: events = [] } = useEvents(activeFamilyId);
  const { data: scheduleChangeRequests = [] } = useScheduleChangeRequests(
    canRequestChanges ? activeFamilyId : undefined,
  );
  const { data: schoolSuggestions = [] } = useSchoolSuggestions(
    canReviewSchool ? activeFamilyId : undefined,
  );
  const acceptSchoolSuggestion = useAcceptSchoolSuggestion();
  const dismissSchoolSuggestion = useDismissSchoolSuggestion();
  const reviewSchoolSuggestion = useReviewSchoolSuggestion();

  const createEvent = useCreateEvent();
  const updateEvent = useUpdateEvent();
  const deleteEvent = useDeleteEvent();
  const skipOccurrence = useSkipOccurrence();
  const approveScheduleChangeRequest = useApproveScheduleChangeRequest();
  const declineScheduleChangeRequest = useDeclineScheduleChangeRequest();
  const createScheduleChangeRequest = useCreateScheduleChangeRequest();
  const withdrawScheduleChangeRequest = useDeleteScheduleChangeRequest();

  const currentParentId = useCurrentParentId(activeFamilyId) ?? '';

  // Transform data to match component expectations
  const transformedParents: Parent[] = parentsWithInvited.map((p) => ({
    id: p.id,
    name: p.fullName.split(' ')[0] || p.fullName,
    fullName: p.fullName,
    email: p.email || '',
    color: p.color || (p.role === 'primary' ? 'violet' : 'sky'),
    avatarUrl: p.avatarUrl || null,
  }));

  const transformedChildren: Child[] = children.map((c) => ({
    id: c.id,
    name: c.fullName.split(' ')[0] || c.fullName,
    fullName: c.fullName,
    birthdate: c.dateOfBirth,
    avatarUrl: null,
  }));

  const transformedEvents: Event[] = (events as unknown as ApiEvent[]).map((e, index) => {
    const startDate = normalizeDate(e.startDate, todayYmd);
    return {
      id: (e._id ?? e.id ?? `event-${index}`) as string,
      type: e.type ?? 'activity',
      title: e.title ?? 'Untitled event',
      startDate,
      endDate: e.endDate ? normalizeDate(e.endDate, startDate) : undefined,
      startTime: e.startTime ?? undefined,
      endTime: e.endTime ?? undefined,
      allDay: Boolean(e.allDay),
      parentId: unwrapId(e.parentId),
      parentIds: normalizeIdArray(e.parentIds),
      childIds: normalizeIdArray(e.childIds),
      location: e.location ?? undefined,
      notes: e.notes ?? null,
      recurring: e.recurring ?? null,
      parentsFromCustody: e.parentsFromCustody,
      parentsOnly: e.parentsOnly ?? null,
    };
  });

  const transformedRequests: ScheduleChangeRequest[] = (
    scheduleChangeRequests as unknown as ApiScheduleChangeRequest[]
  ).map((r, index) => ({
    id: (r._id ?? r.id ?? `request-${index}`) as string,
    status: r.status ?? 'pending',
    requestedBy: unwrapId(r.requestedBy) ?? '',
    requestedAt: r.requestedAt ?? new Date().toISOString(),
    resolvedBy: unwrapId(r.resolvedBy),
    resolvedAt: r.resolvedAt ?? null,
    originalEventId: unwrapId(r.originalEventId),
    proposedChange: r.proposedChange ?? {
      type: 'add',
      newStartDate: todayYmd,
      newEndDate: todayYmd,
    },
    reason: r.reason ?? '',
    responseNote: r.responseNote ?? null,
  }));

  const editingEvent = editingEventId
    ? transformedEvents.find((event) => event.id === editingEventId)
    : undefined;
  const drawerOpen = isCreating || isEditing;
  const drawerMode: 'create' | 'edit' = isEditing ? 'edit' : 'create';
  const drawerInitialDate = editingEvent?.startDate || initialDate;

  const handleOpenDrawer = (date?: string) => {
    const params: Record<string, string> = { create: 'true' };
    if (date) {
      params.date = date;
    }
    setSearchParams(params);
  };

  const handleCloseDrawer = () => {
    setSearchParams({});
  };

  const handleCreateEvent = async (eventData: Omit<Event, 'id'>) => {
    if (!activeFamilyId) return;
    await createEvent.mutateAsync({ familyId: activeFamilyId, ...eventData });
  };

  const handleUpdateEvent = async (eventId: string, eventData: Omit<Event, 'id'>) => {
    if (!activeFamilyId) return;
    await updateEvent.mutateAsync({ id: eventId, familyId: activeFamilyId, ...eventData });
  };

  const handleViewEvent = async (eventId: string, occurrence?: string) => {
    setSearchParams(occurrence ? { edit: eventId, occurrence } : { edit: eventId });
  };

  const handleSkipOccurrence = async (date: string, skip: boolean) => {
    if (!activeFamilyId || !editingEventId) return;
    await skipOccurrence.mutateAsync({ id: editingEventId, familyId: activeFamilyId, date, skip });
  };

  const handleEditEvent = async (eventId: string) => {
    setSearchParams({ edit: eventId });
  };

  const handleDeleteEvent = async (eventId: string) => {
    if (!activeFamilyId) return;
    await deleteEvent.mutateAsync({ id: eventId, familyId: activeFamilyId });
  };

  // A request about a repeating event is about one occurrence of it, so the target the form
  // proposes changes to is that occurrence, not the series' first date.
  const handleRequestChange = () => {
    if (!editingEvent) return;
    const target =
      editingEvent.recurring && occurrenceDate
        ? { ...editingEvent, startDate: occurrenceDate, endDate: occurrenceDate }
        : editingEvent;
    setChangeTarget(target);
    setSearchParams({});
  };

  const handleSubmitChange = async ({
    proposedChange,
    reason,
  }: {
    proposedChange: ScheduleChangeRequest['proposedChange'];
    reason: string;
  }) => {
    if (!activeFamilyId || !changeTarget) return;
    await createScheduleChangeRequest.mutateAsync({
      familyId: activeFamilyId,
      originalEventId: changeTarget.id,
      proposedChange,
      reason,
    });
  };

  const handleWithdrawRequest = async (requestId: string) => {
    if (!activeFamilyId) return;
    await withdrawScheduleChangeRequest.mutateAsync({ id: requestId, familyId: activeFamilyId });
  };

  const handleApproveRequest = async (requestId: string, responseNote?: string) => {
    if (!activeFamilyId) return;
    await approveScheduleChangeRequest.mutateAsync({
      id: requestId,
      familyId: activeFamilyId,
      responseNote,
    });
  };

  const handleDeclineRequest = async (requestId: string, responseNote?: string) => {
    if (!activeFamilyId) return;
    await declineScheduleChangeRequest.mutateAsync({
      id: requestId,
      familyId: activeFamilyId,
      responseNote,
    });
  };

  const handleViewRequest = (requestId?: string) => {
    setSearchParams(requestId ? { request: requestId } : { requests: '1' });
  };

  const handleChangeView = (view: 'month' | 'week' | 'day') => {
    console.log('View changed to:', view);
  };

  const handleNavigateDate = (date: string) => {
    console.log('Navigate to date:', date);
  };

  if (familiesLoading) {
    return (
      <div className="flex h-screen items-center justify-center">
        <div className="text-slate-600 dark:text-slate-400">Loading...</div>
      </div>
    );
  }

  if (!activeFamilyId) {
    return (
      <div className="flex h-screen items-center justify-center">
        <div className="text-slate-600 dark:text-slate-400">
          No family found. Please set up your family first.
        </div>
      </div>
    );
  }

  return (
    <div className="h-full">
      <CalendarView
        parents={transformedParents}
        children={transformedChildren}
        events={transformedEvents}
        scheduleChangeRequests={transformedRequests}
        currentParentId={currentParentId}
        onViewEvent={handleViewEvent}
        onCreateEvent={canEdit ? (date) => handleOpenDrawer(date) : undefined}
        onEditEvent={handleEditEvent}
        onDeleteEvent={canEdit ? handleDeleteEvent : undefined}
        onApproveRequest={handleApproveRequest}
        onDeclineRequest={handleDeclineRequest}
        onViewRequest={canRequestChanges ? handleViewRequest : undefined}
        schoolSuggestionCount={schoolSuggestions.length}
        onViewSchoolSuggestions={() => setSearchParams({ school: '1' })}
        onChangeView={handleChangeView}
        onNavigateDate={handleNavigateDate}
      />

      <EventCreationDrawer
        open={drawerOpen}
        onClose={handleCloseDrawer}
        initialDate={drawerInitialDate}
        parents={transformedParents}
        children={transformedChildren}
        event={editingEvent}
        mode={drawerMode}
        occurrenceDate={editingEvent?.recurring ? occurrenceDate : undefined}
        readOnly={!canEdit}
        onSkipOccurrence={canEdit ? handleSkipOccurrence : undefined}
        onDelete={canEdit && editingEventId ? () => handleDeleteEvent(editingEventId) : undefined}
        onRequestChange={canRequestChanges ? handleRequestChange : undefined}
        currentParentId={currentParentId}
        familyEvents={transformedEvents}
        onSubmit={(eventData) => {
          if (drawerMode === 'edit' && editingEventId) {
            return handleUpdateEvent(editingEventId, eventData);
          }
          return handleCreateEvent(eventData);
        }}
      />

      {canRequestChanges && (
        <ScheduleChangeRequestModal
          isOpen={changeTarget !== null}
          originalEvent={changeTarget}
          parents={Object.fromEntries(
            parentsWithInvited.map((p) => [
              p.id,
              {
                id: p.id,
                name: p.fullName.split(' ')[0] || p.fullName,
                fullName: p.fullName,
                email: p.email || '',
                color: p.color || (p.role === 'primary' ? 'violet' : 'sky'),
                avatarUrl: p.avatarUrl || null,
              },
            ]),
          )}
          invitedParentIds={parentsWithInvited.filter((p) => p.status === 'invited').map((p) => p.id)}
          currentParentId={currentParentId}
          onClose={() => setChangeTarget(null)}
          onSubmit={handleSubmitChange}
        />
      )}

      {canReviewSchool && (
        <SchoolSuggestionsDrawer
          open={schoolOpen}
          onClose={() => setSearchParams({})}
          suggestions={schoolSuggestions}
          childNames={Object.fromEntries(transformedChildren.map((c) => [c.id, c.name]))}
          anyChildLinked={children.some((c) => Boolean(c.schoolCalendar))}
          onAccept={(id) => acceptSchoolSuggestion.mutateAsync({ familyId: activeFamilyId, id })}
          onDismiss={(id) => dismissSchoolSuggestion.mutateAsync({ familyId: activeFamilyId, id })}
          onReview={(id, action) =>
            reviewSchoolSuggestion.mutateAsync({ familyId: activeFamilyId, id, action })
          }
        />
      )}

      {canRequestChanges && (
        <ScheduleChangeDrawer
          open={requestsOpen}
          onClose={() => setSearchParams({})}
          initialRequestId={linkedRequestId}
          parents={transformedParents}
          children={transformedChildren}
          events={transformedEvents}
          scheduleChangeRequests={transformedRequests}
          currentParentId={currentParentId}
          onApproveRequest={handleApproveRequest}
          onDeclineRequest={handleDeclineRequest}
          onWithdrawRequest={handleWithdrawRequest}
          onViewEvent={(eventId) => setSearchParams({ edit: eventId })}
        />
      )}
    </div>
  );
};

export default CalendarPage;
