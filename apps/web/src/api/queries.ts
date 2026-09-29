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
