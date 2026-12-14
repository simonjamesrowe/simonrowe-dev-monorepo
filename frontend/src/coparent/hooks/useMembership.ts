import { useCallback, useMemo } from 'react';

import type { Family, FamilyMembership, FamilyPermission } from '../lib/api/client';

import { useFamilies } from './api';

/**
 * What a family from a server older than family viewers grants: everything a parent could do.
 * Such a server only ever listed families the caller is a parent of, so this reproduces what the
 * app did before memberships existed. It decides only what is rendered; the server still checks
 * every request.
 */
const LEGACY_PARENT: FamilyMembership = {
  kind: 'parent',
  role: 'primary',
  permissions: [
    'FAMILY_READ',
    'FAMILY_EDIT',
    'MEMBERS_READ',
    'MEMBER_EMAILS_READ',
    'PARENTS_MANAGE',
    'INVITATIONS_READ',
    'INVITE',
    'COPARENT_INVITE',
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
  ],
};

export const membershipOf = (family: Family): FamilyMembership => family.membership ?? LEGACY_PARENT;

/**
 * The family the app opens: the caller's own (parent) family when they have one, otherwise the
 * first family they view. The server lists parent memberships first; this does not rely on it.
 * There is no family switcher (spec §5), so every page must use this, never `families[0]`.
 */
export function pickActiveFamily(families: Family[]): Family | undefined {
  return families.find((family) => membershipOf(family).kind === 'parent') ?? families[0];
}

export interface Membership {
  membership: FamilyMembership | undefined;
  /** False for everything while the family is unknown. */
  can: (permission: FamilyPermission) => boolean;
}

function useCan(membership: FamilyMembership | undefined) {
  return useCallback(
    (permission: FamilyPermission) => membership?.permissions.includes(permission) ?? false,
    [membership],
  );
}

/**
 * The caller's membership of one family. Components ask `can('CALENDAR_EDIT')`, never whether
 * the caller is a viewer, so a future role or grant needs no change here.
 */
export function useMembership(familyId: string | undefined): Membership {
  const { data: families } = useFamilies();
  const membership = useMemo(() => {
    const family = families?.find((entry) => entry.id === familyId);
    return family ? membershipOf(family) : undefined;
  }, [families, familyId]);
  return { membership, can: useCan(membership) };
}

/** The active family (see `pickActiveFamily`) and the caller's membership of it. */
export function useActiveFamily() {
  const { data, isLoading } = useFamilies();
  const families = useMemo(() => data ?? [], [data]);
  const family = useMemo(() => pickActiveFamily(families), [families]);
  const membership = family ? membershipOf(family) : undefined;
  const can = useCan(membership);
  return { families, family, familyId: family?.id, isLoading, membership, can };
}
