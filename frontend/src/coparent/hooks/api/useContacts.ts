import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';

import { apiClient } from '../../lib/api/client';
import type { Contact, ContactRequest } from '../../types/contacts';

export const contactKeys = {
  all: ['contacts'] as const,
  list: (familyId: string, archived: boolean) =>
    [...contactKeys.all, 'list', familyId, archived ? 'archived' : 'current'] as const,
  lists: (familyId: string) => [...contactKeys.all, 'list', familyId] as const,
  detail: (familyId: string, id: string) => [...contactKeys.all, 'detail', familyId, id] as const,
};

const base = (familyId: string) => `/families/${familyId}/contacts`;

/** Unarchived contacts, or only archived ones with `archived`, sorted by kind then name. */
export function useContacts(familyId: string | undefined, archived = false) {
  return useQuery({
    queryKey: contactKeys.list(familyId!, archived),
    queryFn: async () =>
      (await apiClient.get<Contact[]>(base(familyId!), { params: { archived } })).data,
    enabled: !!familyId,
  });
}

/** One contact with its history, archived or not. */
export function useContact(familyId: string | undefined, id: string | null | undefined) {
  return useQuery({
    queryKey: contactKeys.detail(familyId!, id!),
    queryFn: async () => (await apiClient.get<Contact>(`${base(familyId!)}/${id}`)).data,
    enabled: !!familyId && !!id,
  });
}

/** Every contact write can move both lists and the open drawer. */
export function invalidateContacts(queryClient: ReturnType<typeof useQueryClient>, familyId: string) {
  queryClient.invalidateQueries({ queryKey: contactKeys.lists(familyId) });
  queryClient.invalidateQueries({ queryKey: [...contactKeys.all, 'detail', familyId] });
}

function useContactMutation<TVariables extends { familyId: string }, TResult>(
  mutationFn: (variables: TVariables) => Promise<TResult>,
) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn,
    // Settled, not success: a 409 means the parent was looking at an old copy, so reload it.
    onSettled: (_data, _error, variables) => invalidateContacts(queryClient, variables.familyId),
  });
}

export function useCreateContact() {
  return useContactMutation(
    async ({ familyId, details }: { familyId: string; details: ContactRequest }) =>
      (await apiClient.post<Contact>(base(familyId), details)).data,
  );
}

export function useUpdateContact() {
  return useContactMutation(
    async ({ familyId, id, version, details }: {
      familyId: string;
      id: string;
      version: number;
      details: ContactRequest;
    }) => (await apiClient.put<Contact>(`${base(familyId)}/${id}`, { ...details, version })).data,
  );
}

export function useArchiveContact() {
  return useContactMutation(
    async ({ familyId, id, version, restore = false }: {
      familyId: string;
      id: string;
      version: number;
      restore?: boolean;
    }) =>
      (await apiClient.post<Contact>(`${base(familyId)}/${id}/${restore ? 'restore' : 'archive'}`, { version })).data,
  );
}
