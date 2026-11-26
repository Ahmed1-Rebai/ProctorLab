import { useMutation, useQueries, useQuery, useQueryClient } from '@tanstack/react-query'
import { attemptKeys } from '@proctorlab/api-client'
import { api, unwrap, type Schemas } from './client'

export type Me = Schemas['Me']
export type ExamSummary = Schemas['ExamSummary']
export type ExamDetails = Schemas['ExamDetails']
export type ExamRequest = Schemas['ExamRequest']
export type SecurityLevel = ExamRequest['securityLevel']
export type CheckInPolicy = Schemas['CheckInPolicy']
export type ResultPolicy = Schemas['ResultPolicy']
export type ItemView = Schemas['ItemView']
export type ItemRequest = Schemas['ItemRequest']
export type MultipleChoice = Schemas['MultipleChoice']

const keys = {
  me: ['me'] as const,
  exams: ['exams'] as const,
  examList: (archived: boolean) => ['exams', 'list', archived] as const,
  exam: (id: string) => ['exams', id] as const,
  examImage: (examId: string, imageId: string) => ['exams', examId, 'images', imageId] as const,
}

export type Removal = Schemas['Removal']
export type ImageView = Schemas['ImageView']

export function useMe() {
  return useQuery({ queryKey: keys.me, queryFn: async () => unwrap(await api.GET('/api/me')) })
}

/** The institution's exams; with {@code archived}, the archived ones instead. */
export function useExams(archived = false) {
  return useQuery({
    queryKey: keys.examList(archived),
    queryFn: async () => unwrap(await api.GET('/api/exams', { params: { query: { archived } } })),
  })
}

export function useExam(id: string) {
  return useQuery({
    queryKey: keys.exam(id),
    // A page may know the exam only after loading something else (a session).
    enabled: id !== '',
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

/** Removes an exam: deleted, or archived when candidates' results depend on it (the answer says which). */
export function useRemoveExam() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async (id: string): Promise<Removal> => unwrap(await api.DELETE('/api/exams/{id}', { params: { path: { id } } })),
    onSuccess: (removal, id) => {
      if (removal.outcome === 'DELETED') queryClient.removeQueries({ queryKey: keys.exam(id) })
      else queryClient.invalidateQueries({ queryKey: keys.exam(id) })
      queryClient.invalidateQueries({ queryKey: keys.exams })
    },
  })
}

export function useRestoreExam() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async (id: string) => unwrap(await api.POST('/api/exams/{id}/restore', { params: { path: { id } } })),
    onSuccess: (exam) => {
      queryClient.setQueryData(keys.exam(exam.id), exam)
      queryClient.invalidateQueries({ queryKey: keys.exams })
    },
  })
}

/** Uploads a picture for an exam's questions (the question then names it by id). */
export function useUploadExamImage(examId: string) {
  return useMutation({
    mutationFn: async (file: File): Promise<ImageView> =>
      unwrap(await api.POST('/api/exams/{id}/images', {
        params: { path: { id: examId } },
        // The generated type describes the file as a string; the real value is the File itself.
        body: { file: file as unknown as string },
        bodySerializer: () => {
          const form = new FormData()
          form.append('file', file)
          return form
        },
      })),
  })
}

/** A picture of an exam's questions, as a data: URL. */
export function useExamImage(examId: string, imageId: string | null | undefined) {
  return useQuery({
    queryKey: keys.examImage(examId, imageId ?? ''),
    enabled: Boolean(imageId),
    staleTime: Infinity,
    queryFn: async () => {
      const image = unwrap(await api.GET('/api/exams/{id}/images/{imageId}', { params: { path: { id: examId, imageId: imageId! } } }))
      return `data:${image.contentType};base64,${image.data}`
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

const sessionKeys = {
  forExam: (examId: string) => ['exams', examId, 'sessions'] as const,
  session: (id: string) => ['sessions', id] as const,
}

export function useExamSessions(examId: string) {
  return useQuery({
    queryKey: sessionKeys.forExam(examId),
    queryFn: async () => unwrap(await api.GET('/api/exams/{examId}/sessions', { params: { path: { examId } } })),
  })
}

/** How many exams the overview asks about their sessions (the ones changed last). */
const OVERVIEW_EXAMS = 12

/**
 * The sessions that are open or scheduled, across the organization's exams, soonest first: what the overview shows.
 * It asks each recent exam that has sessions, so it stays one small request per exam.
 */
export function useCurrentSessions() {
  const exams = useExams()
  const withSessions = (exams.data ?? []).filter((exam) => exam.sessionCount > 0).slice(0, OVERVIEW_EXAMS)
  const results = useQueries({
    queries: withSessions.map((exam) => ({
      queryKey: sessionKeys.forExam(exam.id),
      queryFn: async () => unwrap(await api.GET('/api/exams/{examId}/sessions', { params: { path: { examId: exam.id } } })),
    })),
  })
  const sessions = results.flatMap((result, index) =>
    (result.data ?? []).map((session) => ({ ...session, examId: withSessions[index].id, examTitle: withSessions[index].title })))
    .filter((session) => session.status !== 'CLOSED')
    .sort((a, b) => (a.status === b.status ? Date.parse(a.startsAt) - Date.parse(b.startsAt) : a.status === 'OPEN' ? -1 : 1))
  return {
    sessions,
    isPending: exams.isPending || results.some((result) => result.isPending),
    error: exams.error ?? results.find((result) => result.error)?.error ?? null,
  }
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

// ── Taking an exam (candidate) ───────────────────────────────────────────
// The attempt itself (questions, answers, submit) is shared with the Secure Client: see @proctorlab/api-client.

export {
  attemptKeys, useAttempt, useSaveAnswer, useSubmitAttempt,
  type AttemptView, type MySession, type Question,
} from '@proctorlab/api-client'

export function useMySessions() {
  return useQuery({
    queryKey: attemptKeys.mine,
    queryFn: async () => unwrap(await api.GET('/api/my/sessions')),
    // A coding task is graded after the deadline: look again until the score is there.
    refetchInterval: (query) => (query.state.data?.some((session) => session.gradingPending) ? 5000 : false),
  })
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

/** A single-use link (valid one minute) that opens the Secure Client for this session. */
export function useLaunchTicket() {
  return useMutation({
    mutationFn: async (sessionId: string) =>
      unwrap(await api.POST('/api/sessions/{id}/launch-ticket', { params: { path: { id: sessionId } } })),
  })
}

// ── Check-ins (proctor) ──────────────────────────────────────────────────

export type CheckInReview = Schemas['CheckInReview']

const checkInKeys = { forSession: (sessionId: string) => ['sessions', sessionId, 'checkins'] as const }

/** The session's check-ins, waiting ones first; refreshed every 5 s while the session is open. */
export function useCheckIns(sessionId: string, live: boolean) {
  return useQuery({
    queryKey: checkInKeys.forSession(sessionId),
    queryFn: async () => unwrap(await api.GET('/api/sessions/{id}/checkins', { params: { path: { id: sessionId } } })),
    refetchInterval: live ? 5000 : false,
  })
}

/** Approving starts the candidate's exam time; rejecting asks for new photos. */
export function useReviewCheckIn(sessionId: string) {
  const queryClient = useQueryClient()
  const refresh = () => {
    queryClient.invalidateQueries({ queryKey: checkInKeys.forSession(sessionId) })
    queryClient.invalidateQueries({ queryKey: gradingKeys.gradebook(sessionId) })
  }
  return {
    approve: useMutation({
      mutationFn: async (attemptId: string) =>
        unwrap(await api.POST('/api/attempts/{id}/checkin/approve', { params: { path: { id: attemptId } } })),
      onSuccess: refresh,
    }),
    reject: useMutation({
      mutationFn: async ({ attemptId, reason }: { attemptId: string; reason: string }) =>
        unwrap(await api.POST('/api/attempts/{id}/checkin/reject', { params: { path: { id: attemptId } }, body: { reason } })),
      onSuccess: refresh,
    }),
  }
}


// ── Live dashboard (proctor) ─────────────────────────────────────────────

export type MonitorSnapshot = Schemas['MonitorSnapshot']
export type Seat = Schemas['Seat']
export type Alert = Schemas['Alert']
export type EventView = Schemas['EventView']

export const monitorKeys = {
  snapshot: (sessionId: string) => ['sessions', sessionId, 'monitor'] as const,
  timeline: (attemptId: string) => ['attempts', attemptId, 'events'] as const,
}

/** The session at a glance; the live connection keeps it current, and it is reloaded every 30 s (risk fades with time). */
export function useMonitor(sessionId: string) {
  return useQuery({
    queryKey: monitorKeys.snapshot(sessionId),
    queryFn: async () => unwrap(await api.GET('/api/sessions/{id}/monitor', { params: { path: { id: sessionId } } })),
    refetchInterval: 30_000,
  })
}

/** Everything that happened during one attempt. */
export function useTimeline(attemptId: string | undefined) {
  return useQuery({
    queryKey: monitorKeys.timeline(attemptId ?? ''),
    queryFn: async () => unwrap(await api.GET('/api/attempts/{id}/events', { params: { path: { id: attemptId! } } })),
    enabled: attemptId !== undefined,
  })
}

/** Confirm or dismiss a flag, write to a candidate, warn them, or end their attempt. */
export function useProctorActions(sessionId: string, attemptId: string | undefined) {
  const queryClient = useQueryClient()
  const refresh = () => {
    queryClient.invalidateQueries({ queryKey: monitorKeys.snapshot(sessionId) })
    if (attemptId) queryClient.invalidateQueries({ queryKey: monitorKeys.timeline(attemptId) })
  }
  return {
    review: useMutation({
      mutationFn: async ({ eventId, status, note }: { eventId: string; status: 'CONFIRMED' | 'DISMISSED'; note?: string }) =>
        unwrap(await api.PATCH('/api/events/{id}', { params: { path: { id: eventId } }, body: { status, note: note ?? null } })),
      onSuccess: refresh,
    }),
    message: useMutation({
      mutationFn: async ({ kind, text }: { kind: 'MESSAGE' | 'WARNING'; text: string }) =>
        unwrap(await api.POST('/api/attempts/{id}/messages', { params: { path: { id: attemptId! } }, body: { kind, text } })),
      onSuccess: refresh,
    }),
    terminate: useMutation({
      mutationFn: async (reason: string) =>
        unwrap(await api.POST('/api/attempts/{id}/terminate', { params: { path: { id: attemptId! } }, body: { reason } })),
      onSuccess: refresh,
    }),
  }
}

// ── Coding environments (teacher) ────────────────────────────────────────

export type TemplateView = Schemas['TemplateView']
export type Template = TemplateView['template']
export type EnvironmentSummary = Schemas['EnvironmentSummary']
export type EnvironmentDetails = Schemas['EnvironmentDetails']
export type EnvironmentRequest = Schemas['EnvironmentRequest']
export type BuildView = Schemas['BuildView']

const environmentKeys = {
  templates: ['environment-templates'] as const,
  all: ['environments'] as const,
  one: (id: string) => ['environments', id] as const,
  build: (id: string, buildId: string) => ['environments', id, 'builds', buildId] as const,
}

export function useTemplates() {
  return useQuery({ queryKey: environmentKeys.templates, queryFn: async () => unwrap(await api.GET('/api/environments/templates')), staleTime: Infinity })
}

export function useEnvironments() {
  return useQuery({ queryKey: environmentKeys.all, queryFn: async () => unwrap(await api.GET('/api/environments')) })
}

export function useEnvironment(id: string) {
  return useQuery({
    queryKey: environmentKeys.one(id),
    queryFn: async () => unwrap(await api.GET('/api/environments/{id}', { params: { path: { id } } })),
    // While a build runs, its status changes.
    refetchInterval: (query) => (query.state.data?.builds.some((b) => b.status === 'QUEUED' || b.status === 'RUNNING') ? 3000 : false),
  })
}

/** A build's status and log, refreshed every 2 s until it finishes. */
export function useBuild(environmentId: string, buildId: string | undefined) {
  return useQuery({
    queryKey: environmentKeys.build(environmentId, buildId ?? ''),
    queryFn: async () => unwrap(await api.GET('/api/environments/{id}/builds/{buildId}', { params: { path: { id: environmentId, buildId: buildId! } } })),
    enabled: buildId !== undefined,
    refetchInterval: (query) => (query.state.data && ['QUEUED', 'RUNNING'].includes(query.state.data.build.status) ? 2000 : false),
  })
}

export function useEnvironmentMutations(id?: string) {
  const queryClient = useQueryClient()
  const refresh = (environment?: EnvironmentDetails) => {
    if (environment) queryClient.setQueryData(environmentKeys.one(environment.id), environment)
    queryClient.invalidateQueries({ queryKey: environmentKeys.all })
  }
  return {
    create: useMutation({
      mutationFn: async (body: EnvironmentRequest) => unwrap(await api.POST('/api/environments', { body })),
      onSuccess: refresh,
    }),
    update: useMutation({
      mutationFn: async (body: EnvironmentRequest) => unwrap(await api.PUT('/api/environments/{id}', { params: { path: { id: id! } }, body })),
      onSuccess: refresh,
    }),
    remove: useMutation({
      mutationFn: async () => unwrap(await api.DELETE('/api/environments/{id}', { params: { path: { id: id! } } })),
      onSuccess: () => queryClient.invalidateQueries({ queryKey: environmentKeys.all }),
    }),
    build: useMutation({
      mutationFn: async () => unwrap(await api.POST('/api/environments/{id}/builds', { params: { path: { id: id! } } })),
      onSuccess: () => {
        queryClient.invalidateQueries({ queryKey: environmentKeys.one(id!) })
        queryClient.invalidateQueries({ queryKey: environmentKeys.all })
      },
    }),
  }
}

// ── Workspaces of a session (teacher) ────────────────────────────────────

export type SessionWorkspaces = Schemas['SessionWorkspaces']
export type PrewarmView = Schemas['PrewarmView']
export type Coding = Schemas['Coding']

const workspaceKeys = {
  session: (sessionId: string) => ['sessions', sessionId, 'workspaces'] as const,
}

/** How many workspaces are warm, starting, in use or closed for the session, and the capacity left. */
export function useSessionWorkspaces(sessionId: string, enabled: boolean, live: boolean) {
  return useQuery({
    queryKey: workspaceKeys.session(sessionId),
    enabled,
    queryFn: async () => unwrap(await api.GET('/api/sessions/{id}/workspaces', { params: { path: { id: sessionId } } })),
    refetchInterval: live ? 3000 : false,
  })
}

export function usePrewarm(sessionId: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/sessions/{id}/prewarm', { params: { path: { id: sessionId } } })),
    onSettled: () => queryClient.invalidateQueries({ queryKey: workspaceKeys.session(sessionId) }),
  })
}

// ── Grading (teacher) ────────────────────────────────────────────────────

export type ReferenceCheckView = Schemas['ReferenceCheckView']
export type GradingView = Schemas['GradingView']
export type TestView = Schemas['TestView']
export type Gradebook = Schemas['Gradebook']
export type GradebookRow = Schemas['GradebookRow']
export type Review = Schemas['Review']
export type ReviewFile = Schemas['ReviewFile']

const gradingKeys = {
  check: (examId: string, itemId: string) => ['exams', examId, 'items', itemId, 'reference-check'] as const,
  gradebook: (sessionId: string) => ['sessions', sessionId, 'gradebook'] as const,
  review: (attemptId: string) => ['attempts', attemptId, 'review'] as const,
}

/** The latest check of a coding task's hidden tests against its reference solution; refreshed while it runs. */
export function useReferenceCheck(examId: string, itemId: string) {
  return useQuery({
    queryKey: gradingKeys.check(examId, itemId),
    queryFn: async () => unwrap(await api.GET('/api/exams/{examId}/items/{itemId}/reference-check', { params: { path: { examId, itemId } } })),
    refetchInterval: (query) => (query.state.data?.grading?.status === 'QUEUED' ? 2000 : false),
  })
}

export function useCheckReference(examId: string, itemId: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/exams/{examId}/items/{itemId}/reference-check', { params: { path: { examId, itemId } } })),
    onSettled: () => queryClient.invalidateQueries({ queryKey: gradingKeys.check(examId, itemId) }),
  })
}

/** Every candidate of the session with their tests and score; refreshed while the session is open or something is being graded. */
export function useGradebook(sessionId: string, live: boolean) {
  return useQuery({
    queryKey: gradingKeys.gradebook(sessionId),
    queryFn: async () => unwrap(await api.GET('/api/sessions/{id}/gradebook', { params: { path: { id: sessionId } } })) as Gradebook,
    refetchInterval: (query) => (live || (query.state.data?.pending ?? 0) > 0 ? 5000 : false),
  })
}

/** Downloads the gradebook as a CSV file (the API answers text/csv when asked for it). */
export async function downloadGradebookCsv(sessionId: string, fileName: string) {
  const { data, response } = await api.GET('/api/sessions/{id}/gradebook', {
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

/** A candidate's grading and final files, to review; refreshed while the grading waits for the pool. */
export function useReview(attemptId: string) {
  return useQuery({
    queryKey: gradingKeys.review(attemptId),
    queryFn: async () => unwrap(await api.GET('/api/attempts/{id}/review', { params: { path: { id: attemptId } } })),
    refetchInterval: (query) => (query.state.data?.grading?.status === 'QUEUED' ? 3000 : false),
  })
}

/** Grades again with the hidden tests the exam has now (all candidates), or this candidate's work only. */
export function useRejudge(sessionId: string, attemptId?: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async () => attemptId
      ? unwrap(await api.POST('/api/attempts/{id}/rejudge', { params: { path: { id: attemptId } } }))
      : unwrap(await api.POST('/api/sessions/{id}/rejudge', { params: { path: { id: sessionId } } })),
    onSettled: () => {
      queryClient.invalidateQueries({ queryKey: gradingKeys.gradebook(sessionId) })
      if (attemptId) queryClient.invalidateQueries({ queryKey: gradingKeys.review(attemptId) })
    },
  })
}

// ── Certificates ──

export type CertificateTemplate = Schemas['CertificateTemplateView']
export type CertificateField = Schemas['CertificateField']
export type MyCertificate = Schemas['CertificateView']
export type IssuedCertificate = Schemas['IssuedCertificate']

const certificateKeys = {
  template: (examId: string) => ['exams', examId, 'certificate-template'] as const,
  background: (examId: string) => ['exams', examId, 'certificate-template', 'background'] as const,
  mine: ['my', 'certificates'] as const,
  session: (sessionId: string) => ['sessions', sessionId, 'certificates'] as const,
}

export function useCertificateTemplate(examId: string) {
  return useQuery({
    queryKey: certificateKeys.template(examId),
    queryFn: async () => unwrap(await api.GET('/api/exams/{id}/certificate-template', { params: { path: { id: examId } } })),
  })
}

/** The template's background as an image (an object URL), for the designer. */
export function useCertificateBackground(examId: string, background: string | undefined) {
  return useQuery({
    queryKey: [...certificateKeys.background(examId), background],
    enabled: background !== undefined,
    staleTime: Infinity,
    queryFn: async () => {
      const { data, response } = await api.GET('/api/exams/{id}/certificate-template/background', {
        params: { path: { id: examId } },
        parseAs: 'blob',
      })
      if (!response.ok || !data) throw new Error(`The design could not be loaded (${response.status}).`)
      return URL.createObjectURL(data as Blob)
    },
  })
}

export function useSaveCertificateTemplate(examId: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async (fields: CertificateField[]) =>
      unwrap(await api.PUT('/api/exams/{id}/certificate-template', { params: { path: { id: examId } }, body: { fields } })),
    onSuccess: (template) => queryClient.setQueryData(certificateKeys.template(examId), template),
  })
}

export function useUploadCertificateBackground(examId: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async (file: File) =>
      unwrap(await api.POST('/api/exams/{id}/certificate-template/background', {
        params: { path: { id: examId } },
        // The generated type describes the file as a string; the real value is the File itself.
        body: { file: file as unknown as string },
        bodySerializer: () => {
          const form = new FormData()
          form.append('file', file)
          return form
        },
      })),
    onSuccess: (template) => {
      queryClient.setQueryData(certificateKeys.template(examId), template)
      void queryClient.invalidateQueries({ queryKey: certificateKeys.background(examId) })
    },
  })
}

export function useUseBuiltInDesign(examId: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async () =>
      unwrap(await api.DELETE('/api/exams/{id}/certificate-template/background', { params: { path: { id: examId } } })),
    onSuccess: (template) => {
      queryClient.setQueryData(certificateKeys.template(examId), template)
      void queryClient.invalidateQueries({ queryKey: certificateKeys.background(examId) })
    },
  })
}

/** Opens the certificate with sample values (as the saved template draws it) in a new tab. */
export async function openCertificatePreview(examId: string) {
  // Opened first, from the click, so that pop-up blockers allow it; the PDF arrives in it.
  const tab = window.open('', '_blank')
  const { data, response } = await api.GET('/api/exams/{id}/certificate-template/preview', {
    params: { path: { id: examId } },
    parseAs: 'blob',
  })
  if (!response.ok || !data) {
    tab?.close()
    throw new Error(`The preview failed (${response.status}).`)
  }
  const url = URL.createObjectURL(data as Blob)
  if (tab) tab.location.href = url
  else window.open(url, '_blank')
}

/** The signed-in candidate's certificates ({@code watch}: a score is still being graded, so one may come). */
export function useMyCertificates(watch = false) {
  return useQuery({
    queryKey: certificateKeys.mine,
    queryFn: async () => unwrap(await api.GET('/api/my/certificates')),
    refetchInterval: watch ? 5000 : false,
  })
}

/** The certificates issued in a session (by attempt). */
export function useSessionCertificates(sessionId: string) {
  return useQuery({
    queryKey: certificateKeys.session(sessionId),
    queryFn: async () => unwrap(await api.GET('/api/sessions/{id}/certificates', { params: { path: { id: sessionId } } })),
  })
}

// ── A new account's first step ──

export type OnboardingState = Schemas['OnboardingState']
export type OrganizationRequest = Schemas['OrganizationRequest']

export function useOnboarding() {
  return useQuery({ queryKey: ['onboarding'], queryFn: async () => unwrap(await api.GET('/api/onboarding')) })
}

export function useCreateOrganization() {
  return useMutation({
    mutationFn: async (body: OrganizationRequest) => unwrap(await api.POST('/api/onboarding/organization', { body })),
  })
}

export function useJoinAsCandidate() {
  return useMutation({
    mutationFn: async (organizationId: string) => unwrap(await api.POST('/api/onboarding/candidate', { body: { organizationId } })),
  })
}

// ── Prices ──

export type ExamEstimate = Schemas['ExamEstimate']

/** What a session of this exam would cost for this many candidates (and whether it is the organization's free first one). */
export function useExamEstimate(examId: string, candidates: number, enabled: boolean) {
  return useQuery({
    queryKey: ['exams', examId, 'estimate', candidates],
    enabled: enabled && candidates > 0,
    placeholderData: (previous) => previous,
    queryFn: async () => unwrap(await api.POST('/api/exams/{id}/estimate', { params: { path: { id: examId } }, body: { candidates } })),
  })
}

// ── Paying for sessions ──

export type SessionBilling = Schemas['SessionBilling']
export type PaymentView = Schemas['PaymentView']
export type PaymentSummary = Schemas['PaymentSummary']

const billingKeys = {
  session: (sessionId: string) => ['sessions', sessionId, 'billing'] as const,
  payment: (paymentId: string) => ['payments', paymentId] as const,
  overview: ['billing'] as const,
}

export function useSessionBilling(sessionId: string) {
  return useQuery({
    queryKey: billingKeys.session(sessionId),
    queryFn: async () => unwrap(await api.GET('/api/sessions/{id}/billing', { params: { path: { id: sessionId } } })),
  })
}

/** A payment for what the session owes now. */
export function useCheckout(sessionId: string) {
  return useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/sessions/{id}/checkout', { params: { path: { id: sessionId } } })),
  })
}

export function usePayment(paymentId: string) {
  return useQuery({
    queryKey: billingKeys.payment(paymentId),
    queryFn: async () => unwrap(await api.GET('/api/payments/{id}', { params: { path: { id: paymentId } } })),
  })
}

export function usePay(paymentId: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async (card: { number: string; expiry: string; cvc: string; holder: string }) =>
      unwrap(await api.POST('/api/payments/{id}/pay', { params: { path: { id: paymentId } }, body: card })),
    onSuccess: (payment) => {
      queryClient.setQueryData(billingKeys.payment(paymentId), payment)
      void queryClient.invalidateQueries({ queryKey: billingKeys.session(payment.sessionId) })
    },
  })
}

export function useConfirmPayment(paymentId: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async (code: string) =>
      unwrap(await api.POST('/api/payments/{id}/confirm', { params: { path: { id: paymentId } }, body: { code } })),
    onSuccess: (payment) => {
      queryClient.setQueryData(billingKeys.payment(paymentId), payment)
      void queryClient.invalidateQueries({ queryKey: billingKeys.session(payment.sessionId) })
    },
  })
}

export function useBillingOverview() {
  return useQuery({ queryKey: billingKeys.overview, queryFn: async () => unwrap(await api.GET('/api/billing')) })
}

/** Saves a paid session's invoice (PDF). */
export async function downloadInvoice(paymentId: string, number: string) {
  const { data, response } = await api.GET('/api/billing/invoices/{paymentId}/pdf', {
    params: { path: { paymentId } },
    parseAs: 'blob',
  })
  if (!response.ok || !data) throw new Error(`The invoice could not be downloaded (${response.status}).`)
  const url = URL.createObjectURL(data as Blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `${number}.pdf`
  link.click()
  URL.revokeObjectURL(url)
}
