// Puts the files of the phone check-in's live face guidance where the app is served from (public/mediapipe):
// MediaPipe's WebAssembly runtime (from node_modules) and BlazeFace, its small face detector (downloaded once,
// checked against its SHA-256). They only guide the camera on the phone; the verdict is the server's.
import { createHash } from 'node:crypto'
import { copyFileSync, existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { createRequire } from 'node:module'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const appDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const target = path.join(appDir, 'public/mediapipe')

const model = {
  name: 'blaze_face_short_range.tflite',
  url: 'https://storage.googleapis.com/mediapipe-models/face_detector/blaze_face_short_range/float16/1/blaze_face_short_range.tflite',
  sha256: 'b4578f35940bf5a1a655214a1cce5cab13eba73c1297cd78e1a04c2380b0152f',
}

const sha256 = (bytes) => createHash('sha256').update(bytes).digest('hex')

mkdirSync(target, { recursive: true })

// The runtime matching the installed @mediapipe/tasks-vision, with and without SIMD (older phones lack it).
const wasmDir = path.join(path.dirname(createRequire(import.meta.url).resolve('@mediapipe/tasks-vision')), 'wasm')
for (const name of ['vision_wasm_internal.js', 'vision_wasm_internal.wasm', 'vision_wasm_nosimd_internal.js', 'vision_wasm_nosimd_internal.wasm']) {
  copyFileSync(path.join(wasmDir, name), path.join(target, name))
}

const file = path.join(target, model.name)
if (!existsSync(file) || sha256(readFileSync(file)) !== model.sha256) {
  console.log(`Downloading ${model.name}…`)
  const response = await fetch(model.url)
  if (!response.ok) throw new Error(`${model.url}: ${response.status}`)
  const bytes = Buffer.from(await response.arrayBuffer())
  if (sha256(bytes) !== model.sha256) throw new Error(`${model.name}: SHA-256 is ${sha256(bytes)}, expected ${model.sha256}`)
  writeFileSync(file, bytes)
}
console.log(`Face guidance assets ready in ${path.relative(appDir, target)}`)
