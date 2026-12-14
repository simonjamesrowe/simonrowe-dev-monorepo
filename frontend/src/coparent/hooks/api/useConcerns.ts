import { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';

import { apiClient } from '../../lib/api/client';
import type { Concern, ConcernRequest } from '../../types/concerns';

export const concernKeys = {
  all: ['concerns'] as const,
  list: (familyId: string) => [...concernKeys.all, 'list', familyId] as const,
  detail: (familyId: string, id: string) => [...concernKeys.all, 'detail', familyId, id] as const,
};

const base = (familyId: string) => `/families/${familyId}/concerns`;

/** Multipart bodies leave Content-Type unset so the browser writes the boundary. */
const MULTIPART = { headers: { 'Content-Type': undefined } };

function filesForm(files: File[], details?: unknown): FormData {
  const form = new FormData();
  if (details !== undefined) {
    form.append('details', new Blob([JSON.stringify(details)], { type: 'application/json' }));
  }
  files.forEach((file) => form.append('files', file, file.name));
  return form;
}

/** The caller's own entries, newest happening first. Nobody else's are ever returned. */
export function useConcerns(familyId: string | undefined, enabled = true) {
  return useQuery({
    queryKey: concernKeys.list(familyId!),
    queryFn: async () => (await apiClient.get<Concern[]>(base(familyId!))).data,
    enabled: !!familyId && enabled,
  });
}

/** One entry, with the words its edits replaced. */
export function useConcern(familyId: string | undefined, id: string | null | undefined) {
  return useQuery({
    queryKey: concernKeys.detail(familyId!, id!),
    queryFn: async () => (await apiClient.get<Concern>(`${base(familyId!)}/${id}`)).data,
    enabled: !!familyId && !!id,
  });
}

function useConcernMutation<TVariables extends { familyId: string }, TResult>(
  mutationFn: (variables: TVariables) => Promise<TResult>,
) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn,
    // Settled, not success: a 409 means the parent was looking at an old copy, so reload it.
    onSettled: (_data, _error, variables) => {
      queryClient.invalidateQueries({ queryKey: concernKeys.list(variables.familyId) });
      queryClient.invalidateQueries({ queryKey: [...concernKeys.all, 'detail', variables.familyId] });
    },
  });
}

export function useCreateConcern() {
  return useConcernMutation(
    async ({ familyId, details, files }: { familyId: string; details: ConcernRequest; files: File[] }) =>
      (await apiClient.post<Concern>(base(familyId), filesForm(files, details), MULTIPART)).data,
  );
}

export function useUpdateConcern() {
  return useConcernMutation(
    async ({ familyId, id, version, details }: {
      familyId: string;
      id: string;
      version: number;
      details: ConcernRequest;
    }) => (await apiClient.put<Concern>(`${base(familyId)}/${id}`, { ...details, version })).data,
  );
}

export function useDeleteConcern() {
  return useConcernMutation(
    async ({ familyId, id, version }: { familyId: string; id: string; version: number }) => {
      await apiClient.delete(`${base(familyId)}/${id}`, { params: { version } });
    },
  );
}

export function useAddConcernEvidence() {
  return useConcernMutation(
    async ({ familyId, id, version, files }: { familyId: string; id: string; version: number; files: File[] }) =>
      (await apiClient.post<Concern>(`${base(familyId)}/${id}/evidence`, filesForm(files), {
        ...MULTIPART,
        params: { version },
      })).data,
  );
}

export function useRemoveConcernEvidence() {
  return useConcernMutation(
    async ({ familyId, id, version, evidenceId }: {
      familyId: string;
      id: string;
      version: number;
      evidenceId: string;
    }) =>
      (await apiClient.delete<Concern>(`${base(familyId)}/${id}/evidence/${evidenceId}`, { params: { version } }))
        .data,
  );
}

/** A file's bytes. The request carries the sign-in, so a plain link cannot open it. */
export async function fetchConcernEvidence(
  familyId: string,
  concernId: string,
  evidenceId: string,
  download = false,
): Promise<Blob> {
  const { data } = await apiClient.get<Blob>(`${base(familyId)}/${concernId}/evidence/${evidenceId}`, {
    responseType: 'blob',
    params: download ? { download: true } : undefined,
  });
  return data;
}

/** An object URL for one file, revoked when the component lets go of it. */
export function useConcernEvidenceUrl(
  familyId: string | undefined,
  concernId: string | undefined,
  evidenceId: string | undefined,
): { url: string | null; failed: boolean } {
  const key = familyId && concernId && evidenceId ? `${familyId}/${concernId}/${evidenceId}` : '';
  const [state, setState] = useState<{ key: string; url: string | null; failed: boolean }>({
    key: '',
    url: null,
    failed: false,
  });

  useEffect(() => {
    if (!familyId || !concernId || !evidenceId) return undefined;
    const current = `${familyId}/${concernId}/${evidenceId}`;
    let created: string | null = null;
    let cancelled = false;
    fetchConcernEvidence(familyId, concernId, evidenceId)
      .then((blob) => {
        if (cancelled) return;
        created = URL.createObjectURL(blob);
        setState({ key: current, url: created, failed: false });
      })
      .catch(() => {
        if (!cancelled) setState({ key: current, url: null, failed: true });
      });
    return () => {
      cancelled = true;
      if (created) URL.revokeObjectURL(created);
    };
  }, [familyId, concernId, evidenceId]);

  return state.key === key ? { url: state.url, failed: state.failed } : { url: null, failed: false };
}

/** Saves a file to the device under the name it was uploaded with. */
export async function downloadConcernEvidence(
  familyId: string,
  concernId: string,
  evidence: { id: string; fileName: string },
): Promise<void> {
  const blob = await fetchConcernEvidence(familyId, concernId, evidence.id, true);
  const url = URL.createObjectURL(blob);
  try {
    const link = document.createElement('a');
    link.href = url;
    link.download = evidence.fileName;
    document.body.appendChild(link);
    link.click();
    link.remove();
  } finally {
    URL.revokeObjectURL(url);
  }
}
