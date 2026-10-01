import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ApiError, unwrap, type Schemas } from './client'
import { useApi } from './context'

// A candidate's workspace (VS Code in the browser) and the runs of their code: the same hooks serve
// the web app and the Secure Client.

export type WorkspaceView = Schemas['WorkspaceView']
export type WorkspaceToken = Schemas['WorkspaceToken']
export type RunView = Schemas['RunView']
export type RunDetails = Schemas['RunDetails']
export type RunKind = Schemas['RunRequest']['kind']

export const workspaceKeys = {
  workspace: (attemptId: string) => ['attempts', attemptId, 'workspace'] as const,
  runs: (attemptId: string) => ['attempts', attemptId, 'runs'] as const,
  run: (attemptId: string, runId: string) => ['attempts', attemptId, 'runs', runId] as const,
}

/** A run that is still waiting for a slot of the pool, or executing. */
export const isOpenRun = (run: Pick<RunView, 'status'>) => run.status === 'QUEUED' || run.status === 'RUNNING'

/** The attempt's workspace, or null while it has none. Checks again every second or two while it starts. */
export function useWorkspace(attemptId: string, enabled = true) {
  const api = useApi()
  return useQuery({
    queryKey: workspaceKeys.workspace(attemptId),
    enabled,
    queryFn: async (): Promise<WorkspaceView | null> => {
      try {
        return unwrap(await api.GET('/api/attempts/{id}/workspace', { params: { path: { id: attemptId } } }))
      } catch (error) {
        if (error instanceof ApiError && error.status === 404) return null
        throw error
      }
    },
    // While it starts, closely; once it runs, now and then: if its container was lost, it is started again from the autosave.
    refetchInterval: (query) => (query.state.data?.status === 'PROVISIONING' ? 1500 : query.state.data?.status === 'READY' ? 15_000 : false),
    refetchOnWindowFocus: false,
  })
}

/** Gives the attempt its workspace, or starts one. Safe to repeat. */
export function useOpenWorkspace(attemptId: string) {
  const api = useApi()
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/attempts/{id}/workspace', { params: { path: { id: attemptId } } })),
    onSuccess: (workspace) => queryClient.setQueryData(workspaceKeys.workspace(attemptId), workspace),
  })
}

/** A token to open the READY workspace through the gateway (it expires with the attempt). */
export function useWorkspaceToken(attemptId: string) {
  const api = useApi()
  return useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/attempts/{id}/workspace/token', { params: { path: { id: attemptId } } })),
  })
}

/** The latest runs of the attempt, refreshed every second while one is waiting or running. */
export function useRuns(attemptId: string, enabled = true) {
  const api = useApi()
  return useQuery({
    queryKey: workspaceKeys.runs(attemptId),
    enabled,
    queryFn: async () => unwrap(await api.GET('/api/attempts/{id}/runs', { params: { path: { id: attemptId } } })),
    refetchInterval: (query) => (query.state.data?.some(isOpenRun) ? 1000 : false),
    refetchOnWindowFocus: false,
  })
}

/** One run with its output; refreshed every second until it is over. */
export function useRunDetails(attemptId: string, runId: string | undefined) {
  const api = useApi()
  return useQuery({
    queryKey: workspaceKeys.run(attemptId, runId ?? ''),
    enabled: runId !== undefined,
    queryFn: async () => unwrap(await api.GET('/api/attempts/{id}/runs/{runId}', { params: { path: { id: attemptId, runId: runId! } } })),
    refetchInterval: (query) => (query.state.data && !isOpenRun(query.state.data.run) ? false : 1000),
    refetchOnWindowFocus: false,
  })
}

/** Runs the code in the shared pool of sandboxes. */
export function useStartRun(attemptId: string) {
  const api = useApi()
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async (kind: RunKind) => unwrap(await api.POST('/api/attempts/{id}/runs', { params: { path: { id: attemptId } }, body: { kind } })),
    onSettled: () => queryClient.invalidateQueries({ queryKey: workspaceKeys.runs(attemptId) }),
  })
}
