// =============================================================================
// Data Types
// =============================================================================

export interface Parent {
  id: string;
  name: string;
  fullName: string;
  email: string;
  color: string;
  avatarUrl: string | null;
}

export interface Child {
  id: string;
  name: string;
  fullName: string;
  birthdate: string;
  avatarUrl: string | null;
}

/** One parent's turn in a custody rota. */
export interface RotaBlock {
  parentId: string;
  days: number;
}

export interface RecurringPattern {
  /** A `rota` is a custody event whose turns repeat in order from its start date. */
  frequency: 'daily' | 'weekly' | 'rota';
  days?: string[];
  /** YYYY-MM-DD dates on which one occurrence is skipped, e.g. a cancelled week. */
  excludedDates?: string[];
  /** A rota's turns in order, such as Simon 2, Rhian 2, Simon 5, Rhian 5. */
  rota?: RotaBlock[];
}

export interface Event {
  id: string;
  sourceId?: string;
  type: string;
  title: string;
  startDate: string;
  endDate?: string;
  startTime?: string;
  endTime?: string;
  allDay: boolean;
  parentId: string | null;
  parentIds?: string[];
  childIds: string[];
  location?: string;
  notes: string | null;
  recurring: RecurringPattern | null;
  /**
   * True when the parents were filled in from whoever has the children that day, so the
   * calendar names the custody parent of each occurrence rather than a stored choice.
   */
  parentsFromCustody?: boolean;
  /**
   * "Only parents can see this": hidden from family viewers. Null means false. Never true on a
   * custody event, which a viewer needs to know who has the children.
   */
  parentsOnly?: boolean | null;
  /** On an occurrence of a repeating event, the date the series began. */
  seriesStartDate?: string;
}

export interface ProposedChange {
  type: 'swap' | 'extend' | 'add' | 'remove';
  originalStartDate?: string;
  originalEndDate?: string;
  newStartDate: string;
  newEndDate: string;
}

export interface ScheduleChangeRequest {
  id: string;
  status: 'pending' | 'approved' | 'declined';
  requestedBy: string;
  requestedAt: string;
  resolvedBy: string | null;
  resolvedAt: string | null;
  originalEventId: string | null;
  proposedChange: ProposedChange;
  reason: string;
  responseNote: string | null;
}

// =============================================================================
// Component Props
// =============================================================================

export interface CalendarSchedulingProps {
  /** The two co-parents */
  parents: Parent[];
  /** The children being co-parented */
  children: Child[];
  /** All calendar events */
  events: Event[];
  /** Pending, approved, and declined schedule change requests */
  scheduleChangeRequests: ScheduleChangeRequest[];
  /** The currently logged-in parent's ID */
  currentParentId: string;

  // Event actions
  /** Called when user wants to view event details; a repeating event also names the date */
  onViewEvent?: (eventId: string, occurrenceDate?: string) => void;
  /** Called when user wants to create a new event */
  onCreateEvent?: (date?: string) => void;
  /** Called when user wants to edit an event */
  onEditEvent?: (eventId: string) => void;
  /** Called when user wants to delete an event */
  onDeleteEvent?: (eventId: string) => void;

  // Schedule change request actions
  /** Called when user wants to request a schedule change */
  onRequestScheduleChange?: (eventId: string) => void;
  /** Called when user approves a schedule change request */
  onApproveRequest?: (requestId: string, responseNote?: string) => void | Promise<void>;
  /** Called when user declines a schedule change request */
  onDeclineRequest?: (requestId: string, responseNote?: string) => void | Promise<void>;
  /** Called when user wants to view request details */
  onViewRequest?: (requestId?: string) => void;

  // School events offered from Term Time
  /** How many school events wait for a decision */
  schoolSuggestionCount?: number;
  /** Called when user wants to see the school events */
  onViewSchoolSuggestions?: () => void;

  // View actions
  /** Called when user changes the calendar view */
  onChangeView?: (view: 'month' | 'week' | 'day') => void;
  /** Called when user navigates to a different date */
  onNavigateDate?: (date: string) => void;
}
