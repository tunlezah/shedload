// Reads QR codes from the camera or from a photo. Safari has no scanner of its own, so this uses
// zxing-cpp, the same reader as the Android app. It hands on raw bytes: stickers don't hold valid text.

import { readSticker } from './sticker.js'

let zxing = null

/** Loads the reader once. It is about 1 MB, and works offline after the first visit. */
function reader() {
  zxing ??= new Promise((resolve, reject) => {
    const script = document.createElement('script')
    script.src = new URL('../vendor/zxing/zxing-reader.js', import.meta.url)
    script.onload = () => {
      window.ZXingWASM.prepareZXingModule({
        overrides: { locateFile: (name) => new URL(`../vendor/zxing/${name}`, import.meta.url).href },
      })
      resolve(window.ZXingWASM)
    }
    script.onerror = () => {
      zxing = null
      reject(new Error('the scanner didn’t load'))
    }
    document.head.append(script)
  })
  return zxing
}

/** @returns {Promise<object[]>} every sticker in view, each one once */
async function readImage(image) {
  const { readBarcodes } = await reader()
  const results = await readBarcodes(image, {
    formats: ['QRCode'], tryHarder: true, tryRotate: true, tryInvert: true, tryDownscale: true, maxNumberOfSymbols: 12,
  })
  const stickers = await Promise.all(results.filter((r) => r.isValid && r.bytes.length).map((r) => readSticker(r.bytes)))
  return [...new Map(stickers.map((s) => [s.id, s])).values()]
}

function pixels(source, width, height, side) {
  const scale = Math.min(1, side / Math.max(width, height))
  const canvas = document.createElement('canvas')
  canvas.width = Math.max(1, Math.round(width * scale))
  canvas.height = Math.max(1, Math.round(height * scale))
  const context = canvas.getContext('2d', { willReadFrequently: true })
  context.drawImage(source, 0, 0, canvas.width, canvas.height)
  return context.getImageData(0, 0, canvas.width, canvas.height)
}

/** @returns {Promise<object[]>} the stickers in a photo */
export async function scanPhoto(file) {
  const image = await openImage(file)
  try {
    for (const side of [1600, 3200]) {
      const found = await readImage(pixels(image, image.naturalWidth, image.naturalHeight, side))
      if (found.length) return found
    }
    return []
  } finally {
    URL.revokeObjectURL(image.src)
  }
}

/** The caller revokes the image's address once it is done. */
export async function openImage(file) {
  const image = new Image()
  image.src = URL.createObjectURL(file)
  try {
    await image.decode()
  } catch (e) {
    URL.revokeObjectURL(image.src)
    throw e
  }
  return image
}

/** Shows the camera in `video` and calls `onStickers` with what is in each frame, until it is stopped. */
export class Camera {
  #stream = null
  #running = false

  constructor(video, onStickers, onError) {
    this.video = video
    this.onStickers = onStickers
    this.onError = onError
  }

  async start() {
    if (this.#running) return
    this.#running = true
    try {
      if (!navigator.mediaDevices?.getUserMedia) throw new Error('no camera')
      const stream = await navigator.mediaDevices.getUserMedia({
        audio: false, video: { facingMode: 'environment', width: { ideal: 1920 }, height: { ideal: 1080 } },
      })
      // The person may have left while iOS was asking for permission.
      if (!this.#running) return stream.getTracks().forEach((track) => track.stop())
      this.#stream = stream
      this.video.srcObject = stream
      await this.video.play()
      await reader()
      this.#look()
    } catch (e) {
      // Leaving the page stops the video, which counts as a failure too.
      if (!this.#running) return
      this.stop()
      this.onError(e)
    }
  }

  async #look() {
    while (this.#running) {
      const { videoWidth, videoHeight } = this.video
      try {
        const found = videoWidth ? await readImage(pixels(this.video, videoWidth, videoHeight, 1280)) : []
        if (this.#running) this.onStickers(found)
      } catch (e) {
        if (!this.#running) return
        this.stop()
        this.onError(e)
      }
      await new Promise((resolve) => setTimeout(resolve, 60))
    }
  }

  get canLight() {
    return Boolean(this.#stream?.getVideoTracks()[0]?.getCapabilities?.().torch)
  }

  light(on) {
    return this.#stream?.getVideoTracks()[0].applyConstraints({ advanced: [{ torch: on }] })
  }

  stop() {
    this.#running = false
    this.#stream?.getTracks().forEach((track) => track.stop())
    this.#stream = null
    this.video.srcObject = null
  }
}
