/** Longest side of a photo sent to the server: enough for the models, light on a phone's connection. */
const MAX_SIDE = 1600

/** A region of an image, as fractions of its width and height. */
export type Region = { x: number; y: number; width: number; height: number }

const WHOLE: Region = { x: 0, y: 0, width: 1, height: 1 }

function encode(source: CanvasImageSource, width: number, height: number, region: Region): Promise<Blob> {
  const sw = width * region.width
  const sh = height * region.height
  const scale = Math.min(1, MAX_SIDE / Math.max(sw, sh))
  const canvas = document.createElement('canvas')
  canvas.width = Math.round(sw * scale)
  canvas.height = Math.round(sh * scale)
  canvas.getContext('2d')!.drawImage(source, width * region.x, height * region.y, sw, sh, 0, 0, canvas.width, canvas.height)
  return new Promise((resolve, reject) =>
    canvas.toBlob((blob) => (blob ? resolve(blob) : reject(new Error('The photo could not be encoded.'))), 'image/jpeg', 0.88),
  )
}

/** The camera's current frame, as the camera sees it (not mirrored), optionally cropped to a region. */
export function grab(video: HTMLVideoElement, region: Region = WHOLE) {
  return encode(video, video.videoWidth, video.videoHeight, region)
}

/** A photo from the phone's own camera app, upright (its EXIF orientation applied) and made smaller. */
export async function fromFile(file: Blob) {
  const bitmap = await createImageBitmap(file, { imageOrientation: 'from-image' })
  try {
    return await encode(bitmap, bitmap.width, bitmap.height, WHOLE)
  } finally {
    bitmap.close()
  }
}
