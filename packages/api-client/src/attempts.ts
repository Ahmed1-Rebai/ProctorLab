import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { unwrap, type Schemas } from './client'
import { useApi } from './context'

// Taking an exam: the same hooks serve the web app and the Secure Client.

export type MySession = Schemas['MySession']
export type AttemptView = Schemas['AttemptView']
export type Question = Schemas['Question']

export const attemptKeys = {
  mine: ['my-sessions'] as const,
  attempt: (id: string) => ['attempts', id] as const,
}

export function useAttempt(id: string) {
  const api = useApi()
  return useQuery({
    queryKey: attemptKeys.attempt(id),
    queryFn: async () => unwrap(await api.GET('/api/attempts/{id}', { params: { path: { id } } })),
    refetchOnWindowFocus: false,
    // A coding task is graded after the deadline: look again until the score is there.
    refetchInterval: (query) => (query.state.data?.gradingPending ? 3000 : false),
  })
}

export function useSaveAnswer(attemptId: string) {
  const api = useApi()
  return useMutation({
    mutationFn: async ({ itemId, selected }: { itemId: string; selected: string[] }) =>
      unwrap(await api.PUT('/api/attempts/{id}/answers/{itemId}', {
        params: { path: { id: attemptId, itemId } },
        body: { selected },
      })),
  })
}

export function useSubmitAttempt(attemptId: string) {
  const api = useApi()
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/attempts/{id}/submit', { params: { path: { id: attemptId } } })),
    onSuccess: (attempt) => {
      queryClient.setQueryData(attemptKeys.attempt(attemptId), attempt)
      queryClient.invalidateQueries({ queryKey: attemptKeys.mine })
    },
    // A 409 means the deadline passed or it was already submitted: reload to show the final state.
    onError: () => queryClient.invalidateQueries({ queryKey: attemptKeys.attempt(attemptId) }),
  })
}

/** The picture of a question of one's own attempt, as a data: URL (the API sends it in Base64, which the Secure Client can relay). */
export function useQuestionImage(attemptId: string, itemId: string, enabled: boolean) {
  const api = useApi()
  return useQuery({
    queryKey: [...attemptKeys.attempt(attemptId), 'images', itemId],
    enabled,
    staleTime: Infinity,
    retry: 1,
    queryFn: async () => {
      const image = unwrap(await api.GET('/api/attempts/{id}/questions/{itemId}/image', { params: { path: { id: attemptId, itemId } } }))
      return `data:${image.contentType};base64,${image.data}`
    },
  })
}

