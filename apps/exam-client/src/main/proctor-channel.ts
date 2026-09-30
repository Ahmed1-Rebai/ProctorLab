import { Client } from '@stomp/stompjs'
import WebSocket from 'ws'
import type { ProctorMessage } from '../shared/ipc.js'
import type { ApiSession } from './api-session.js'

/**
 * The proctor's messages to this candidate: STOMP over WebSocket (/ws, /user/queue/messages), with
 * the client token. After each (re)connection the messages sent meanwhile are read from the API, so
 * none is missed; each message is delivered once.
 */
export class ProctorChannel {
  readonly #api: ApiSession
  readonly #deliver: (message: ProctorMessage) => void
  readonly #delivered = new Set<string>()
  #client: Client | undefined
  #attemptId: string | undefined

  constructor(api: ApiSession, deliver: (message: ProctorMessage) => void) {
    this.#api = api
    this.#deliver = deliver
  }

  open(attemptId: string) {
    if (this.#attemptId === attemptId && this.#client) return
    void this.close()
    const connection = this.#api.webSocket('/ws')
    if (!connection) return
    this.#attemptId = attemptId
    this.#client = new Client({
      webSocketFactory: () => new WebSocket(connection.url),
      connectHeaders: { Authorization: `Bearer ${connection.token}` },
      reconnectDelay: 3000,
      heartbeatIncoming: 10_000,
      heartbeatOutgoing: 10_000,
      onConnect: () => {
        this.#client?.subscribe('/user/queue/messages', (frame) => this.#receive(JSON.parse(frame.body) as ProctorMessage))
        void this.#catchUp()
      },
    })
    this.#client.activate()
  }

  async close() {
    const client = this.#client
    this.#client = undefined
    this.#attemptId = undefined
    await client?.deactivate()
  }

  async #catchUp() {
    const attemptId = this.#attemptId
    if (!attemptId) return
    const response = await this.#api.send('GET', `/api/attempts/${attemptId}/messages`)
    if (response.status === 200) (JSON.parse(response.body) as ProctorMessage[]).forEach((m) => this.#receive(m))
  }

  #receive(message: ProctorMessage) {
    if (message.attemptId !== this.#attemptId || this.#delivered.has(message.id)) return
    this.#delivered.add(message.id)
    this.#deliver(message)
  }
}
