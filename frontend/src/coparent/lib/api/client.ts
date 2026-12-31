import type { AxiosInstance, InternalAxiosRequestConfig } from 'axios';
import axios from 'axios';

import { getUnlockToken, setUnlockToken } from '../passkey/unlock';

const API_URL = '/api/coparent';

// Create axios instance
const apiClient: AxiosInstance = axios.create({
  baseURL: API_URL,
  headers: {
    'Content-Type': 'application/json',
  },
});

// Token getter function - will be set by the auth hook
let getAccessToken: (() => Promise<string>) | null = null;

export function setTokenGetter(getter: () => Promise<string>) {
  getAccessToken = getter;
}

// Request interceptor to add auth token
apiClient.interceptors.request.use(
  async (config: InternalAxiosRequestConfig) => {
    // A passkey sign-in (lib/passkey/unlock.ts) is the whole CoParent session: the server signs
    // the request in from the unlock alone, so Auth0 is not asked for a token at all. That is
    // what lets CoParent open with Face ID after its Auth0 session has long expired.
    const unlock = config.headers['X-CoParent-Unlock'] ?? getUnlockToken();
    if (unlock) {
      config.headers['X-CoParent-Unlock'] = unlock;
      return config;
    }
    if (getAccessToken) {
      try {
        const token = await getAccessToken();
        if (token) {
          config.headers.Authorization = `Bearer ${token}`;
        }
      } catch (error) {
        console.error('Failed to get access token:', error);
      }
    }
    return config;
  },
  (error) => {
    return Promise.reject(error);
  },
);

// Response interceptor for error handling
apiClient.interceptors.response.use(
  (response) => response,
  (error) => {
    if (error.response?.status === 423 || error.response?.status === 401) {
      // The unlock has expired or was ended (423 alongside an Auth0 token, 401 on its own): forget
      // it, and the lock screen comes back. Only the unlock this request carried, so a late answer
      // cannot undo a newer unlock.
      if (error.config?.headers?.['X-CoParent-Unlock'] === getUnlockToken()) {
        setUnlockToken(null);
      }
    }
    return Promise.reject(error);
  },
);

export { apiClient };

// Type definitions for API responses
export type ParentRole = 'primary' | 'co-parent';
/** Who an invitation is for: a parent, or a family viewer with read-only access. */
export type InvitationRole = ParentRole | 'viewer';
export type InvitationStatus = 'pending' | 'accepted' | 'expired' | 'canceled';
export type OnboardingStep = 'family' | 'child' | 'invite' | 'review' | 'complete';
export type ConversationType = 'message' | 'permission';
export type PermissionRequestType = 'medical' | 'travel' | 'schedule' | 'extracurricular';
export type PermissionStatus = 'pending' | 'approved' | 'denied';

/**
 * What the signed-in person may do in a family. The server decides; the app only reads it to
 * choose what to render and which requests to make (specs/059-coparent-family-viewers).
 */
export type FamilyPermission =
  | 'FAMILY_READ'
  | 'FAMILY_EDIT'
  | 'MEMBERS_READ'
  | 'MEMBER_EMAILS_READ'
  | 'PARENTS_MANAGE'
  | 'INVITATIONS_READ'
  | 'INVITE'
  | 'COPARENT_INVITE'
  | 'VIEWERS_MANAGE'
  | 'FAMILY_LEAVE'
  | 'ONBOARDING'
  | 'CHILDREN_READ'
  | 'CHILDREN_EDIT'
  | 'CHILD_MEDICAL_READ'
  | 'CALENDAR_READ'
  | 'CALENDAR_PARENTS_ONLY_READ'
  | 'CALENDAR_EDIT'
  | 'SCHEDULE_CHANGES'
  | 'SCHOOL_SUGGESTIONS'
  | 'CONTACTS_READ'
  | 'CONTACTS_EDIT'
  | 'ARCHIVE_READ'
  | 'DOCUMENTS_READ_SHARED'
  | 'DOCUMENTS_READ_ALL'
  | 'DOCUMENTS_EDIT'
  | 'SCHOOL_OFFERS'
  | 'EXPENSES'
  | 'STATEMENTS'
  | 'MESSAGES'
  | 'ASSISTANT'
  | 'HISTORY_READ'
  | 'CONCERNS'
  | 'LEARNING';

export interface FamilyMembership {
  kind: 'parent' | 'viewer';
  role: 'primary' | 'co-parent' | 'viewer';
  permissions: FamilyPermission[];
}

export interface Family {
  id: string;
  name: string;
  timeZone: string;
  parentIds: string[];
  childIds: string[];
  invitationIds: string[];
  createdAt: string;
  /** The caller's membership. Absent from servers older than family viewers. */
  membership?: FamilyMembership;
}

/** The two switches a parent sets for a family viewer. Both default off. */
export interface ViewerGrants {
  medicalNotes: boolean;
  sharedDocuments: boolean;
}

export interface FamilyViewer {
  id: string;
  familyId: string;
  fullName: string;
  email: string;
  relationship: string | null;
  status: 'invited' | 'active';
  grants: ViewerGrants;
  createdAt: string;
  acceptedAt: string | null;
}

export interface UpdateViewerRequest {
  relationship?: string | null;
  grants?: ViewerGrants;
}

export interface Parent {
  id: string;
  familyId: string | null;
  fullName: string;
  /** Null when the caller may not read parents' email addresses (a family viewer). */
  email?: string | null;
  role: ParentRole;
  /** 'active', or 'invited' for a co-parent who has not accepted yet (expenses only). */
  status: string;
  auth0Id?: string;
  color?: string;
  avatarUrl?: string;
  lastSignedInAt?: string;
}

/** How a child is linked to Term Time's school calendar. */
export interface SchoolCalendarLink {
  /** The class as the school writes it, usually the teacher's first name. */
  classTeacher?: string | null;
  /** An explicit year group, or null when it comes from the date of birth. */
  yearGroup?: string | null;
  /** The school year the class was entered for, e.g. 2026/27. */
  academicYear?: string | null;
  /** The year group the child is in today. */
  currentYearGroup?: string | null;
  /** False when the class was entered for an earlier school year. */
  classIsCurrent: boolean;
}

export interface Child {
  id: string;
  familyId: string;
  fullName: string;
  dateOfBirth: string;
  school?: string;
  /** Null for a family viewer without the medical notes grant. */
  medicalNotes?: string | null;
  /** Null or absent when the child is not linked to the school calendar. */
  schoolCalendar?: SchoolCalendarLink | null;
}

export interface Invitation {
  id: string;
  familyId: string;
  email: string;
  role: InvitationRole;
  status: InvitationStatus;
  sentAt: string;
  expiresAt: string;
  acceptedAt?: string;
  canceledAt?: string;
}

/** What happened to one invitation email: `not-sent` means email was switched off. */
export type InvitationDelivery = 'sent' | 'not-sent' | 'failed';

/** One thing that happened to an invitation, oldest first. */
export interface InvitationHistoryEntry {
  at: string;
  /** `create`, `resend`, `change-email`, `copy-link`, `opened`, `cancel` or `accept`. */
  action: string;
  /** The address the invitation went to at that point. */
  email?: string | null;
  previousEmail?: string | null;
  /** Sends only. */
  delivery?: InvitationDelivery | null;
  /** True when the delivery comes from the date email was switched on, not a record. */
  inferred: boolean;
}

/** An invitation's history and counts, for whoever may resend it. */
export interface InvitationHistory {
  invitationId: string;
  status: InvitationStatus;
  email: string;
  role: InvitationRole;
  expiresAt: string;
  counts: {
    invitations: number;
    emailed: number;
    notEmailed: number;
    failed: number;
    linksCopied: number;
    opened: number;
  };
  firstSentAt?: string | null;
  lastEmailedAt?: string | null;
  lastOpenedAt?: string | null;
  entries: InvitationHistoryEntry[];
}

/**
 * A pending invitation's accept link, for passing on by hand. It only works for `email`: the
 * server refuses anyone signed in with another address.
 */
export interface InvitationLink {
  url: string;
  email: string;
  expiresAt: string;
}

export interface OnboardingState {
  id?: string;
  familyId: string;
  currentStep: OnboardingStep;
  completedSteps: OnboardingStep[];
  isComplete: boolean;
  lastUpdated?: string | null;
}

export interface CurrentUserProfile {
  id: string;
  familyId: string;
  fullName: string;
  role: ParentRole;
  status: string;
}

export interface CurrentUser {
  auth0Id: string;
  email: string;
  profiles: CurrentUserProfile[];
  isNewUser: boolean;
}

export interface UpdatedCurrentUserProfile {
  id: string;
  fullName: string;
  email?: string;
  role: ParentRole;
  status: string;
}

export interface ConversationParticipant {
  id: string;
  name: string;
  avatarUrl?: string | null;
}

export interface Message {
  id: string;
  senderId: string;
  content: string;
  timestamp: string;
  isRead: boolean;
  deliveryStatus: 'sent' | 'delivered' | 'read';
}

export interface PermissionRequest {
  id: string;
  type: PermissionRequestType;
  childId: string;
  childName: string;
  description: string;
  requestedBy: string;
  status: PermissionStatus;
  createdAt: string;
  resolvedAt: string | null;
  response: string | null;
}

export interface Conversation {
  id: string;
  type: ConversationType;
  subject: string;
  lastMessageAt: string;
  unreadCount: number;
  participants: {
    parent1: ConversationParticipant;
    parent2: ConversationParticipant;
  };
  messages?: Message[];
  permissionRequest?: PermissionRequest;
}

// API request/response types
export interface CreateFamilyRequest {
  name: string;
  timeZone: string;
  fullName?: string;
}

export interface UpdateFamilyRequest {
  name?: string;
  timeZone?: string;
}

export interface CreateChildRequest {
  fullName: string;
  dateOfBirth: string;
  school?: string;
  medicalNotes?: string;
}

export interface UpdateChildRequest {
  fullName?: string;
  dateOfBirth?: string;
  school?: string;
  medicalNotes?: string;
}

export interface CreateInvitationRequest {
  email: string;
  role: InvitationRole;
  /** Optional: without it the invited parent is named from their email until they join. */
  name?: string;
  /** Viewer invitations only: "Grandma", at most 40 characters. */
  relationship?: string;
  /** Viewer invitations only. */
  grants?: ViewerGrants;
}

export interface UpdateOnboardingRequest {
  currentStep?: OnboardingStep;
  completedSteps?: OnboardingStep[];
  isComplete?: boolean;
}

export interface CompleteStepRequest {
  step: OnboardingStep;
}

export interface UpdateParentRoleRequest {
  role: ParentRole;
}

export interface UpdateCurrentUserRequest {
  fullName?: string;
}

export interface CreateMessageConversationRequest {
  subject?: string;
  message: string;
  recipientId?: string;
}

export interface CreatePermissionConversationRequest {
  subject?: string;
  type: PermissionRequestType;
  childId?: string;
  childName?: string;
  description: string;
}

export interface SendMessageRequest {
  content: string;
}

export interface PermissionResponseRequest {
  response?: string;
}
