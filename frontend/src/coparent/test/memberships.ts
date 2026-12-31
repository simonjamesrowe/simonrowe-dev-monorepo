import type { Family, FamilyMembership, FamilyPermission } from '../lib/api/client';

/** What the server grants a family viewer (plan §2.2), plus whichever grants are switched on. */
export function viewerMembership(
  grants: { medicalNotes?: boolean; sharedDocuments?: boolean } = {},
): FamilyMembership {
  const permissions: FamilyPermission[] = [
    'FAMILY_READ',
    'MEMBERS_READ',
    'CHILDREN_READ',
    'CALENDAR_READ',
    'CONTACTS_READ',
    'FAMILY_LEAVE',
    'LEARNING',
  ];
  if (grants.medicalNotes) permissions.push('CHILD_MEDICAL_READ');
  if (grants.sharedDocuments) permissions.push('DOCUMENTS_READ_SHARED');
  return { kind: 'viewer', role: 'viewer', permissions };
}

/** A co-parent: everything but the primary parent's own permissions. */
export function coParentMembership(): FamilyMembership {
  return {
    kind: 'parent',
    role: 'co-parent',
    permissions: [
      'FAMILY_READ',
      'FAMILY_EDIT',
      'MEMBERS_READ',
      'MEMBER_EMAILS_READ',
      'INVITATIONS_READ',
      'INVITE',
      'VIEWERS_MANAGE',
      'ONBOARDING',
      'CHILDREN_READ',
      'CHILDREN_EDIT',
      'CHILD_MEDICAL_READ',
      'CALENDAR_READ',
      'CALENDAR_PARENTS_ONLY_READ',
      'CALENDAR_EDIT',
      'SCHEDULE_CHANGES',
      'SCHOOL_SUGGESTIONS',
      'CONTACTS_READ',
      'CONTACTS_EDIT',
      'ARCHIVE_READ',
      'DOCUMENTS_READ_SHARED',
      'DOCUMENTS_READ_ALL',
      'DOCUMENTS_EDIT',
      'SCHOOL_OFFERS',
      'EXPENSES',
      'STATEMENTS',
      'MESSAGES',
      'ASSISTANT',
      'HISTORY_READ',
      'CONCERNS',
      'LEARNING',
    ],
  };
}

export function familyWith(membership: FamilyMembership | undefined, overrides: Partial<Family> = {}): Family {
  return {
    id: 'fam',
    name: 'Rowe',
    timeZone: 'Europe/London',
    parentIds: [],
    childIds: [],
    invitationIds: [],
    createdAt: '2026-09-20T10:00:00Z',
    ...(membership ? { membership } : {}),
    ...overrides,
  };
}
