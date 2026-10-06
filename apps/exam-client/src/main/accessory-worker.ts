// Runs in a worker thread of the main process: an open-vocabulary object detector (OWL-ViT, quantized, from the app's own
// files) that looks for what the camera detector's fixed classes do not cover: headphones, earbuds, phones seen from the
// back or in part, and the remotes and televisions it misses. Several seconds apart, so it costs a small share of one core (one thread).
import { parentPort, workerData } from 'node:worker_threads'
import type { AccessoryScores } from '../shared/accessories.js'
import { ACCESSORY_LABELS } from '../shared/accessories.js'

type Request = { id: number; images: Uint8Array[] }

const { modelsDir } = workerData as { modelsDir: string }

// Loaded on the first request (the import and the model take a few seconds).
let detector: Promise<(image: Blob, labels: string[], options: { threshold: number }) => Promise<{ label: string; score: number }[]>> | undefined

function load() {
  detector ??= (async () => {
    const { env, pipeline } = await import('@huggingface/transformers')
    env.allowRemoteModels = false
    env.allowLocalModels = true
    env.localModelPath = modelsDir
    const pipe = await pipeline('zero-shot-object-detection', 'Xenova/owlvit-base-patch32', {
      dtype: 'q8',
      session_options: { intraOpNumThreads: 1 },
    })
    return (image, labels, options) => (pipe as unknown as (i: Blob, l: string[], o: object) => Promise<{ label: string; score: number }[]>)(image, labels, options)
  })()
  return detector
}

/** The best score of each kind over the images (the whole frame, the head and shoulders). */
async function scores(images: Uint8Array[]): Promise<AccessoryScores> {
  const detect = await load()
  const labels = Object.values(ACCESSORY_LABELS)
  const best: AccessoryScores = { phone: 0, headphones: 0, remote: 0, tv: 0 }
  const kind: Record<string, keyof AccessoryScores> = {
    [ACCESSORY_LABELS.phone]: 'phone',
    [ACCESSORY_LABELS.phoneBack]: 'phone',
    [ACCESSORY_LABELS.headphones]: 'headphones',
    [ACCESSORY_LABELS.earbuds]: 'headphones',
    [ACCESSORY_LABELS.remote]: 'remote',
    [ACCESSORY_LABELS.tv]: 'tv',
  }
  for (const jpeg of images) {
    const found = await detect(new Blob([new Uint8Array(jpeg)], { type: 'image/jpeg' }), labels, { threshold: 0.02 })
    for (const { label, score } of found) {
      const k = kind[label]
      if (k) best[k] = Math.max(best[k], score)
    }
  }
  return best
}

parentPort?.on('message', (request: Request) => {
  scores(request.images).then(
    (result) => parentPort?.postMessage({ id: request.id, scores: result }),
    (error: unknown) => parentPort?.postMessage({ id: request.id, error: error instanceof Error ? error.message : String(error) }),
  )
})
