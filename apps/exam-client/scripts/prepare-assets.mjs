// Puts the camera-proctoring files where the window is served from (src/renderer/public/mediapipe):
// MediaPipe's WebAssembly runtime (from node_modules) and the two models (downloaded once, and
// checked against their SHA-256). They ship inside the app: no model is fetched during an exam.
import { createHash } from 'node:crypto'
import { copyFileSync, existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { createRequire } from 'node:module'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const appDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const target = path.join(appDir, 'src/renderer/public/mediapipe')
const MODELS = 'https://storage.googleapis.com/mediapipe-models'

const files = [
  {
    name: 'face_landmarker.task',
    url: `${MODELS}/face_landmarker/face_landmarker/float16/1/face_landmarker.task`,
    sha256: '64184e229b263107bc2b804c6625db1341ff2bb731874b0bcc2fe6544e0bc9ff',
  },
  {
    name: 'efficientdet_lite0.tflite',
    url: `${MODELS}/object_detector/efficientdet_lite0/int8/1/efficientdet_lite0.tflite`,
    sha256: '0720bf247bd76e6594ea28fa9c6f7c5242be774818997dbbeffc4da460c723bb',
  },
]

const sha256 = (file) => createHash('sha256').update(readFileSync(file)).digest('hex')

mkdirSync(target, { recursive: true })

// The runtime, matching the installed @mediapipe/tasks-vision (Electron's Chromium supports SIMD).
const wasmDir = path.join(path.dirname(createRequire(import.meta.url).resolve('@mediapipe/tasks-vision')), 'wasm')
for (const name of ['vision_wasm_internal.js', 'vision_wasm_internal.wasm']) {
  copyFileSync(path.join(wasmDir, name), path.join(target, name))
}

for (const { name, url, sha256: expected } of files) {
  const file = path.join(target, name)
  if (existsSync(file) && sha256(file) === expected) continue
  console.log(`Downloading ${name}…`)
  const response = await fetch(url)
  if (!response.ok) throw new Error(`${url}: ${response.status}`)
  const bytes = Buffer.from(await response.arrayBuffer())
  const actual = createHash('sha256').update(bytes).digest('hex')
  if (actual !== expected) throw new Error(`${name}: SHA-256 is ${actual}, expected ${expected}`)
  writeFileSync(file, bytes)
}
console.log(`Camera proctoring assets ready in ${path.relative(appDir, target)}`)
