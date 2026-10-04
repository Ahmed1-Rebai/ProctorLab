import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { Worker } from 'node:worker_threads'
import type { AccessoryScores } from '../shared/accessories.js'

const here = path.dirname(fileURLToPath(import.meta.url))

/**
 * Runs the accessory detector in a worker thread, one scan at a time. A scan that fails (the model is missing, the worker
 * died) rejects; the caller tries again at the next interval, and the worker is started again when needed.
 */
export class Accessories {
  readonly #modelsDir: string
  #worker: Worker | undefined
  #next = 0
  #pending = new Map<number, { resolve: (s: AccessoryScores) => void; reject: (e: Error) => void }>()
  #busy = false

  constructor(modelsDir: string) {
    this.#modelsDir = modelsDir
  }

  #start() {
    const worker = new Worker(path.join(here, 'accessory-worker.js'), { workerData: { modelsDir: this.#modelsDir } })
    worker.on('message', (reply: { id: number; scores?: AccessoryScores; error?: string }) => {
      const waiting = this.#pending.get(reply.id)
      this.#pending.delete(reply.id)
      if (!waiting) return
      if (reply.scores) waiting.resolve(reply.scores)
      else waiting.reject(new Error(reply.error ?? 'scan failed'))
    })
    const fail = (error: Error) => {
      this.#worker = undefined
      for (const waiting of this.#pending.values()) waiting.reject(error)
      this.#pending.clear()
    }
    worker.on('error', fail)
    worker.on('exit', () => fail(new Error('the accessory detector stopped')))
    return worker
  }

  /** Scans JPEG images; refuses a second scan while one runs (the camera loop only asks every few seconds). */
  scan(images: Uint8Array[]): Promise<AccessoryScores> {
    if (this.#busy) return Promise.reject(new Error('busy'))
    this.#busy = true
    this.#worker ??= this.#start()
    const id = ++this.#next
    return new Promise<AccessoryScores>((resolve, reject) => {
      this.#pending.set(id, { resolve, reject })
      this.#worker!.postMessage({ id, images })
    }).finally(() => { this.#busy = false })
  }

  close() {
    void this.#worker?.terminate()
    this.#worker = undefined
  }
}
