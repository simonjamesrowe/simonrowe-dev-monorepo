import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';

import { apiClient } from '../../lib/api/client';
import type { LearningDetail, LearningView, SentPraise } from '../../types/learning';

const learningKeys = {
  view: (familyId: string) => ['learning', familyId] as const,
  detail: (familyId: string, childId: string) => ['learning', familyId, childId] as const,
  praise: (familyId: string, childId: string) => ['learning', familyId, childId, 'praise'] as const,
};

const base = (familyId: string) => `/families/${familyId}/learning`;

/** Each linked child's week in the learning game. No children when none is linked. */
export function useLearning(familyId: string | undefined) {
  return useQuery({
    queryKey: learningKeys.view(familyId!),
    queryFn: async () => (await apiClient.get<LearningView>(base(familyId!))).data,
    enabled: !!familyId,
  });
}

export function useLearningDetail(familyId: string | undefined, childId: string | undefined) {
  return useQuery({
    queryKey: learningKeys.detail(familyId!, childId!),
    queryFn: async () => (await apiClient.get<LearningDetail>(`${base(familyId!)}/${childId}`)).data,
    enabled: !!familyId && !!childId,
  });
}

/** What anybody has sent the child lately, and whether they have seen it. */
export function usePraise(familyId: string, childId: string) {
  return useQuery({
    queryKey: learningKeys.praise(familyId, childId),
    queryFn: async () => (await apiClient.get<SentPraise[]>(`${base(familyId)}/${childId}/praise`)).data,
  });
}

export function useSendPraise(familyId: string, childId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (praise: { text: string; signed: string }) =>
      (await apiClient.post<SentPraise[]>(`${base(familyId)}/${childId}/praise`, praise)).data,
    onSuccess: (sent) => queryClient.setQueryData(learningKeys.praise(familyId, childId), sent),
  });
}

/** Turns the Sunday email on or off, for the signed-in person alone. */
export function useWeeklyEmail(familyId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (on: boolean) =>
      (await apiClient.put<LearningView>(`${base(familyId)}/email`, { on })).data,
    onSuccess: (view) => queryClient.setQueryData(learningKeys.view(familyId), view),
  });
}
