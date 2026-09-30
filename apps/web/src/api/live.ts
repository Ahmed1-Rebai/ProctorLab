import { Client } from '@stomp/stompjs'
import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { accessToken } from '@/auth'
import { monitorKeys, type MonitorSnapshot, type Seat, type Alert } from './queries'

type MonitorUpdate = { seat: Seat; alerts: Alert[] }

/** Most recent flags kept in the alert panel. */
const ALERTS = 50

/**
 * Follows /topic/sessions/{id}/monitor over STOMP (through the gateway, like /api) and applies each
 * update to the cached snapshot. Reconnects by itself, with a fresh token.
 */
export function useLiveMonitor(sessionId: string) {
  const queryClient = useQueryClient()
  const [connected, setConnected] = useState(false)

  useEffect(() => {
    const client = new Client({
      brokerURL: `${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/ws`,
      reconnectDelay: 3000,
      heartbeatIncoming: 10_000,
      heartbeatOutgoing: 10_000,
      beforeConnect: (c) => { c.connectHeaders = { Authorization: `Bearer ${accessToken() ?? ''}` } },
      onConnect: () => {
        setConnected(true)
        // Anything missed while disconnected: reload the snapshot, then follow the updates.
        void queryClient.invalidateQueries({ queryKey: monitorKeys.snapshot(sessionId) })
        client.subscribe(`/topic/sessions/${sessionId}/monitor`, (frame) => {
          const update = JSON.parse(frame.body) as MonitorUpdate
          queryClient.setQueryData<MonitorSnapshot>(monitorKeys.snapshot(sessionId), (snapshot) => snapshot && apply(snapshot, update))
          if (update.seat.attemptId) void queryClient.invalidateQueries({ queryKey: monitorKeys.timeline(update.seat.attemptId) })
        })
      },
      onWebSocketClose: () => setConnected(false),
    })
    client.activate()
    return () => { void client.deactivate() }
  }, [sessionId, queryClient])

  return connected
}

function apply(snapshot: MonitorSnapshot, { seat, alerts }: MonitorUpdate): MonitorSnapshot {
  // A seat is the candidate's, from before they start (no attempt yet) to the end: match on the email.
  const same = (s: Seat) => s.email === seat.email || (seat.attemptId !== null && s.attemptId === seat.attemptId)
  const seats = snapshot.seats.some(same) ? snapshot.seats.map((s) => (same(s) ? seat : s)) : [...snapshot.seats, seat]
  const known = new Set(snapshot.alerts.map((a) => a.eventId))
  const fresh = alerts.filter((a) => !known.has(a.eventId))
  // A review changes an alert already shown.
  const reviewed = new Map(alerts.map((a) => [a.eventId, a]))
  return {
    ...snapshot,
    seats,
    alerts: [...fresh.reverse(), ...snapshot.alerts.map((a) => reviewed.get(a.eventId) ?? a)].slice(0, ALERTS),
  }
}
