import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';

import type { FamilyViewer, UpdateViewerRequest } from '../../lib/api/client';
import { apiClient } from '../../lib/api/client';

import { familyKeys } from './useFamilies';
import { invitationKeys } from './useInvitations';
import { parentKeys } from './useParents';

export const viewerKeys = {
  all: ['viewers'] as const,
  list: (familyId: string) => [...viewerKeys.all, 'list', familyId] as const,
};

/** Invited and active family viewers. Needs VIEWERS_MANAGE; pass no family to skip the call. */
export function useViewers(familyId: string | undefined) {
  return useQuery({
    queryKey: viewerKeys.list(familyId!),
    queryFn: async () =>
      (await apiClient.get<FamilyViewer[]>(`/families/${familyId}/viewers`)).data,
    enabled: !!familyId,
  });
}

export function useUpdateViewer() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({
      familyId,
      viewerId,
      ...request
    }: UpdateViewerRequest & { familyId: string; viewerId: string }) =>
      (
        await apiClient.patch<FamilyViewer>(`/families/${familyId}/viewers/${viewerId}`, request)
      ).data,
    onSettled: (_data, _error, { familyId }) => {
      queryClient.invalidateQueries({ queryKey: viewerKeys.list(familyId) });
    },
  });
}

export function useRemoveViewer() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ familyId, viewerId }: { familyId: string; viewerId: string }) => {
      await apiClient.post(`/families/${familyId}/viewers/${viewerId}/remove`);
    },
    onSuccess: (_data, { familyId }) => {
      queryClient.invalidateQueries({ queryKey: viewerKeys.list(familyId) });
      // Removing an invited viewer retires their invitation too.
      queryClient.invalidateQueries({ queryKey: invitationKeys.list(familyId) });
    },
  });
}

/** A viewer leaving a family they view. Afterwards the family is no longer theirs to open. */
export function useLeaveFamily() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ familyId }: { familyId: string }) => {
      await apiClient.post(`/families/${familyId}/viewers/leave`);
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: familyKeys.all });
      queryClient.invalidateQueries({ queryKey: parentKeys.me() });
    },
  });
}
