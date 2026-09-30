import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, unwrap, type Schemas } from './client'

export type Me = Schemas['Me']
export type ExamSummary = Schemas['ExamSummary']
export type ExamDetails = Schemas['ExamDetails']
export type ExamRequest = Schemas['ExamRequest']
export type SecurityLevel = ExamRequest['securityLevel']
export type ItemView = Schemas['ItemView']
export type ItemRequest = Schemas['ItemRequest']
export type MultipleChoice = Schemas['MultipleChoice']

const keys = {
  me: ['me'] as const,
  exams: ['exams'] as const,
  exam: (id: string) => ['exams', id] as const,
}

export function useMe() {
  return useQuery({ queryKey: keys.me, queryFn: async () => unwrap(await api.GET('/api/me')) })
}

export function useExams() {
  return useQuery({ queryKey: keys.exams, queryFn: async () => unwrap(await api.GET('/api/exams')) })
}

export function useExam(id: string) {
  return useQuery({
    queryKey: keys.exam(id),
    queryFn: async () => unwrap(await api.GET('/api/exams/{id}', { params: { path: { id } } })),
  })
}

export function useCreateExam() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async (body: ExamRequest) => unwrap(await api.POST('/api/exams', { body })),
    onSuccess: (exam) => {
      queryClient.setQueryData(keys.exam(exam.id), exam)
      queryClient.invalidateQueries({ queryKey: keys.exams })
    },
  })
}

export function useUpdateExam(id: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async (body: ExamRequest) => unwrap(await api.PUT('/api/exams/{id}', { params: { path: { id } }, body })),
    onSuccess: (exam) => {
      queryClient.setQueryData(keys.exam(id), exam)
      queryClient.invalidateQueries({ queryKey: keys.exams })
    },
  })
}

export function useDeleteExam() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async (id: string) => unwrap(await api.DELETE('/api/exams/{id}', { params: { path: { id } } })),
    onSuccess: (_, id) => {
      queryClient.removeQueries({ queryKey: keys.exam(id) })
      queryClient.invalidateQueries({ queryKey: keys.exams })
    },
  })
}

/** Question changes: after each one, reload the exam (positions and total points change). */
export function useItemMutations(examId: string) {
  const queryClient = useQueryClient()
  const refresh = () => {
    queryClient.invalidateQueries({ queryKey: keys.exam(examId) })
    queryClient.invalidateQueries({ queryKey: keys.exams })
  }
  const path = { id: examId }
  return {
    add: useMutation({
      mutationFn: async (body: ItemRequest) =>
        unwrap(await api.POST('/api/exams/{id}/items', { params: { path }, body })),
      onSuccess: refresh,
    }),
    update: useMutation({
      mutationFn: async ({ itemId, body }: { itemId: string; body: ItemRequest }) =>
        unwrap(await api.PUT('/api/exams/{id}/items/{itemId}', { params: { path: { ...path, itemId } }, body })),
      onSuccess: refresh,
    }),
    remove: useMutation({
      mutationFn: async (itemId: string) =>
        unwrap(await api.DELETE('/api/exams/{id}/items/{itemId}', { params: { path: { ...path, itemId } } })),
      onSuccess: refresh,
    }),
  }
}

// ── Sessions (teacher) ──────────────────────────────────────────────────

export type SessionSummary = Schemas['SessionSummary']
export type SessionDetails = Schemas['SessionDetails']
export type SessionRequest = Schemas['SessionRequest']
export type SessionStatus = SessionDetails['status']
export type InviteResult = Schemas['InviteResult']
export type ResultRow = Schemas['ResultRow']

const sessionKeys = {
  forExam: (examId: string) => ['exams', examId, 'sessions'] as const,
  session: (id: string) => ['sessions', id] as const,
  results: (id: string) => ['sessions', id, 'results'] as const,
}

export function useExamSessions(examId: string) {
  return useQuery({
    queryKey: sessionKeys.forExam(examId),
    queryFn: async () => unwrap(await api.GET('/api/exams/{examId}/sessions', { params: { path: { examId } } })),
  })
}

export function useSession(id: string) {
  return useQuery({
    queryKey: sessionKeys.session(id),
    queryFn: async () => unwrap(await api.GET('/api/sessions/{id}', { params: { path: { id } } })),
  })
}

export function useScheduleSession(examId: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async (body: SessionRequest) =>
      unwrap(await api.POST('/api/exams/{examId}/sessions', { params: { path: { examId } }, body })),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: sessionKeys.forExam(examId) }),
  })
}

export function useDeleteSession(examId: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async (id: string) => unwrap(await api.DELETE('/api/sessions/{id}', { params: { path: { id } } })),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: sessionKeys.forExam(examId) }),
  })
}

/** Inviting, importing and removing candidates; each refreshes the session and its results. */
export function useCandidateMutations(sessionId: string) {
  const queryClient = useQueryClient()
  const refresh = () => queryClient.invalidateQueries({ queryKey: sessionKeys.session(sessionId) })
  const path = { id: sessionId }
  return {
    invite: useMutation({
      mutationFn: async (emails: string[]) =>
        unwrap(await api.POST('/api/sessions/{id}/candidates', { params: { path }, body: { emails } })),
      onSuccess: refresh,
    }),
    importCsv: useMutation({
      mutationFn: async (file: File) =>
        unwrap(await api.POST('/api/sessions/{id}/candidates/import', {
          params: { path },
          // The generated type describes the file as a string; the real value is the File itself.
          body: { file: file as unknown as string },
          bodySerializer: () => {
            const form = new FormData()
            form.append('file', file)
            return form
          },
        })),
      onSuccess: refresh,
    }),
    remove: useMutation({
      mutationFn: async (email: string) =>
        unwrap(await api.DELETE('/api/sessions/{id}/candidates/{email}', { params: { path: { ...path, email } } })),
      onSuccess: refresh,
    }),
  }
}

export function useResults(sessionId: string, live: boolean) {
  return useQuery({
    queryKey: sessionKeys.results(sessionId),
    queryFn: async () => unwrap(await api.GET('/api/sessions/{id}/results', { params: { path: { id: sessionId } } })) as ResultRow[],
    // While the session is open, results change as candidates start and submit.
    refetchInterval: live ? 10_000 : false,
  })
}

/** Downloads the results as a CSV file (the API answers text/csv when asked for it). */
export async function downloadResultsCsv(sessionId: string, fileName: string) {
  const { data, response } = await api.GET('/api/sessions/{id}/results', {
    params: { path: { id: sessionId } },
    headers: { Accept: 'text/csv' },
    parseAs: 'blob',
  })
  if (!response.ok || !data) throw new Error(`The download failed (${response.status}).`)
  const url = URL.createObjectURL(data as Blob)
  const link = Object.assign(document.createElement('a'), { href: url, download: fileName })
  link.click()
  URL.revokeObjectURL(url)
}

// ── Taking an exam (candidate) ───────────────────────────────────────────

export type MySession = Schemas['MySession']
export type AttemptView = Schemas['AttemptView']
export type Question = Schemas['Question']

const attemptKeys = {
  mine: ['my-sessions'] as const,
  attempt: (id: string) => ['attempts', id] as const,
}

export function useMySessions() {
  return useQuery({ queryKey: attemptKeys.mine, queryFn: async () => unwrap(await api.GET('/api/my/sessions')) })
}

export function useStartAttempt() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async ({ sessionId, accessCode }: { sessionId: string; accessCode: string }) =>
      unwrap(await api.POST('/api/sessions/{sessionId}/attempts', { params: { path: { sessionId } }, body: { accessCode } })),
    onSuccess: (attempt) => {
      queryClient.setQueryData(attemptKeys.attempt(attempt.id), attempt)
      queryClient.invalidateQueries({ queryKey: attemptKeys.mine })
    },
  })
}

export function useAttempt(id: string) {
  return useQuery({
    queryKey: attemptKeys.attempt(id),
    queryFn: async () => unwrap(await api.GET('/api/attempts/{id}', { params: { path: { id } } })),
    refetchOnWindowFocus: false,
  })
}

export function useSaveAnswer(attemptId: string) {
  return useMutation({
    mutationFn: async ({ itemId, selected }: { itemId: string; selected: string[] }) =>
      unwrap(await api.PUT('/api/attempts/{id}/answers/{itemId}', {
        params: { path: { id: attemptId, itemId } },
        body: { selected },
      })),
  })
}

export function useSubmitAttempt(attemptId: string) {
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
