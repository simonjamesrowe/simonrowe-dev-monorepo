import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { useCallback } from 'react';

import { track } from '../../../analytics/analytics';
import type {
  Invitation,
  InvitationHistory,
  CreateInvitationRequest,
  InvitationLink,
  InvitationRole,
} from '../../lib/api/client';
import { apiClient } from '../../lib/api/client';

import { familyKeys } from './useFamilies';
import { parentKeys } from './useParents';

/** useViewers' key prefix, spelled here so the two modules do not import each other. */
const VIEWERS_KEY = ['viewers'] as const;

export const invitationKeys = {
  all: ['invitations'] as const,
  lists: () => [...invitationKeys.all, 'list'] as const,
  list: (familyId: string) => [...invitationKeys.lists(), familyId] as const,
  histories: () => [...invitationKeys.all, 'history'] as const,
  history: (invitationId: string) => [...invitationKeys.histories(), invitationId] as const,
};

/** Refreshes one invitation's history, after something that adds to it outside a mutation. */
export function useRefreshInvitationHistory() {
  const queryClient = useQueryClient();
  return useCallback(
    (invitationId: string) => queryClient.invalidateQueries({ queryKey: invitationKeys.history(invitationId) }),
    [queryClient],
  );
}

/**
 * Every send, copied link and opening of one invitation, with counts. Only the parent who may
 * resend it can read it, so pass no id for anyone else.
 */
export function useInvitationHistory(invitationId: string | undefined) {
  return useQuery({
    queryKey: invitationKeys.history(invitationId!),
    queryFn: async () => {
      const { data } = await apiClient.get<InvitationHistory>(`/invitations/${invitationId}/history`);
      return data;
    },
    enabled: !!invitationId,
  });
}

export function useInvitations(familyId: string | undefined) {
  return useQuery({
    queryKey: invitationKeys.list(familyId!),
    queryFn: async () => {
      const { data } = await apiClient.get<Invitation[]>(`/families/${familyId}/invitations`);
      return data;
    },
    enabled: !!familyId,
  });
}

export function useCreateInvitation() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: async ({
      familyId,
      ...request
    }: CreateInvitationRequest & { familyId: string }) => {
      const { data } = await apiClient.post<Invitation>(
        `/families/${familyId}/invitations`,
        request,
      );
      return data;
    },
    onSuccess: (data) => {
      track('Invite Sent');
      queryClient.invalidateQueries({ queryKey: invitationKeys.list(data.familyId) });
      queryClient.invalidateQueries({ queryKey: invitationKeys.histories() });
      queryClient.invalidateQueries({ queryKey: familyKeys.detail(data.familyId) });
      // An invitation reserves the invited parent, whom expenses can then name.
      queryClient.invalidateQueries({ queryKey: parentKeys.list(data.familyId) });
      // A viewer invitation reserves a viewer row instead.
      if (data.role === 'viewer') queryClient.invalidateQueries({ queryKey: VIEWERS_KEY });
    },
  });
}

export function useResendInvitation() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: async ({ id, familyId }: { id: string; familyId: string }) => {
      const { data } = await apiClient.post<Invitation>(`/invitations/${id}/resend`);
      return { ...data, familyId };
    },
    onSuccess: (data) => {
      queryClient.invalidateQueries({ queryKey: invitationKeys.list(data.familyId) });
      queryClient.invalidateQueries({ queryKey: invitationKeys.histories() });
    },
  });
}

/**
 * Sends a co-parent's invitation to a different address. The parent it reserved moves with it,
 * keeping everything logged against them, and the link sent to the old address stops working.
 */
export function useChangeInvitationEmail() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: async ({ id, familyId, email }: { id: string; familyId: string; email: string }) => {
      const { data } = await apiClient.post<Invitation>(`/invitations/${id}/email`, { email });
      return { ...data, familyId };
    },
    onSuccess: (data) => {
      queryClient.invalidateQueries({ queryKey: invitationKeys.list(data.familyId) });
      queryClient.invalidateQueries({ queryKey: invitationKeys.histories() });
      // The reserved parent's email changed, and a cancelled one is invited again.
      queryClient.invalidateQueries({ queryKey: parentKeys.list(data.familyId) });
    },
  });
}

/**
 * Reads a pending invitation's current accept link. Deliberately a plain call made on click,
 * not a cached query: the link carries the invitation's secret, and a resend replaces it.
 */
export async function fetchInvitationLink(id: string): Promise<InvitationLink> {
  const { data } = await apiClient.get<InvitationLink>(`/invitations/${id}/link`);
  return data;
}

export function useCancelInvitation() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: async ({ id, familyId }: { id: string; familyId: string }) => {
      const { data } = await apiClient.post<Invitation>(`/invitations/${id}/cancel`);
      return { ...data, familyId };
    },
    onSuccess: (data) => {
      queryClient.invalidateQueries({ queryKey: invitationKeys.list(data.familyId) });
      queryClient.invalidateQueries({ queryKey: invitationKeys.histories() });
      // Cancelling retires the invited parent, so expenses stop offering them.
      queryClient.invalidateQueries({ queryKey: parentKeys.list(data.familyId) });
      queryClient.invalidateQueries({ queryKey: VIEWERS_KEY });
    },
  });
}

/** One of a link's token or an invitation id; the ID token proves a sign-in moments ago. */
export interface AcceptInvitationRequest {
  token?: string;
  invitationId?: string;
  idToken?: string;
}

export interface AcceptedInvitation {
  message: string;
  invitation: { id: string; status: string; role?: string; acceptedAt?: string };
  family: { id: string; name: string };
}

/**
 * Joins a family. Works before the passkey lock is set up: the server asks for an unlock or the
 * ID token of a sign-in moments ago instead, so a person joins first and adds Face ID after.
 */
export function useAcceptInvitation() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: async (request: AcceptInvitationRequest) => {
      const { data } = await apiClient.post<AcceptedInvitation>('/invitations/accept', request);
      return data;
    },
    onSuccess: (_data, request) => {
      track('Invite Accepted', { via: request.token ? 'link' : 'email' });
      queryClient.invalidateQueries({ queryKey: invitationKeys.all });
      queryClient.invalidateQueries({ queryKey: familyKeys.all });
      // Accepting adds a profile to /me; without this, pages keyed on it (Messages) treat the
      // new family as one the user does not belong to until the cache goes stale.
      queryClient.invalidateQueries({ queryKey: parentKeys.me() });
    },
  });
}

/** A pending invitation to the signed-in person's own email address. */
export interface MyInvitation {
  id: string;
  familyName: string;
  invitedBy: string | null;
  role: InvitationRole;
  expiresAt: string;
}

/**
 * Invitations waiting for the signed-in person's address: the safety net for a link that was
 * lost on the way, so signing in with the invited address is enough to find it.
 */
export function useMyInvitations(enabled = true) {
  return useQuery({
    queryKey: [...invitationKeys.all, 'mine'] as const,
    queryFn: async () => {
      const { data } = await apiClient.get<MyInvitation[]>('/invitations/mine');
      return data;
    },
    enabled,
  });
}
