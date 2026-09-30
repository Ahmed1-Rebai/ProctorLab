import { attemptKeys, unwrap, useApi } from '@proctorlab/api-client'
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
