import { ApiError, attemptKeys, unwrap, useApi, type Schemas } from '@proctorlab/api-client'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect } from 'react'
import type { DeviceReport } from '../shared/system-check'

/** The session the launch link was for, the candidate, and the programs to close. */
export function useClientSession() {
  const api = useApi()
  return useQuery({
    queryKey: ['client-session'],
    queryFn: async () => unwrap(await api.GET('/api/client/session')),
  })
}

export function useStartFromClient() {
  const api = useApi()
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async (body: { accessCode: string; systemCheck: DeviceReport }) =>
      unwrap(await api.POST('/api/client/attempts', { body })),
    onSuccess: (attempt) => queryClient.setQueryData(attemptKeys.attempt(attempt.id), attempt),
  })
}

/** Screens, programs and virtual machine, checked again every 3 s and whenever a screen changes. */
export function useSystemFacts() {
  const query = useQuery({
    queryKey: ['system-facts'],
    queryFn: () => window.proctorlab.systemFacts(),
    refetchInterval: 3000,
    refetchIntervalInBackground: true,
  })
  const { refetch } = query
  useEffect(() => window.proctorlab.onDisplaysChanged(() => void refetch()), [refetch])
  return query
}

export type CheckIn = Schemas['CheckInView']
export type CheckInRequest = Schemas['CheckInRequest']

/** The candidate's check-in: checked every 3 s while a proctor reviews it. */
export function useCheckIn(attemptId: string) {
  const api = useApi()
  return useQuery({
    queryKey: ['checkin', attemptId],
    queryFn: async () => {
      const result = await api.GET('/api/attempts/{id}/checkin', { params: { path: { id: attemptId } } })
      // Not submitted yet.
      if (result.response.status === 404) return null
      return unwrap(result)
    },
    refetchInterval: (query) => (query.state.data?.status === 'PENDING' ? 3000 : false),
  })
}

export function useSubmitCheckIn(attemptId: string) {
  const api = useApi()
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async (body: CheckInRequest) => unwrap(await api.PUT('/api/attempts/{id}/checkin', { params: { path: { id: attemptId } }, body })),
    onSuccess: (checkIn) => queryClient.setQueryData(['checkin', attemptId], checkIn),
  })
}

export type Pairing = Schemas['Pairing']
export type CheckInProgress = Schemas['Progress']
export type CheckView = Schemas['CheckView']

/** A QR link and a code for the candidate's phone (a new pairing replaces one not used yet). */
export function usePairPhone(attemptId: string) {
  const api = useApi()
  return useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/attempts/{id}/checkin/mobile', { params: { path: { id: attemptId } } })),
  })
}

/** What the phone has done so far: checked every 2 s while the candidate uses it. */
export function useCheckInProgress(attemptId: string, enabled: boolean) {
  const api = useApi()
  return useQuery({
    queryKey: ['checkin-progress', attemptId],
    queryFn: async () => unwrap(await api.GET('/api/attempts/{id}/checkin/progress', { params: { path: { id: attemptId } } })),
    enabled,
    refetchInterval: enabled ? 2000 : false,
  })
}

/** The webcam's photo of the candidate, compared with the phone's selfie (multipart, so through its own channel). */
export function useDeskFace() {
  return useMutation({
    mutationFn: async (photo: Uint8Array): Promise<CheckView> => {
      const response = await window.proctorlab.checkDeskFace(photo)
      const body = response.body ? JSON.parse(response.body) : {}
      if (response.status >= 300) throw new ApiError(body, response.status)
      return body as CheckView
    },
  })
}
