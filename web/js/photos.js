import { openImage } from './camera.js'
import { filesOf } from './backup.js'
import { Store } from './store.js'

/** The same sizes as the Android app: sharp enough to read a label, at about 1 MB each. */
const FULL = { side: 2560, quality: 0.88 }
const THUMBNAIL = { side: 480, quality: 0.8 }

/**
 * Draws the photo again as an upright JPEG, big and small. That leaves behind everything in the
 * original that isn't picture, such as where it was taken.
 *
 * @returns {Promise<{fileName: string, takenAt: number, files: {name: string, content: ArrayBuffer}[]}>}
 */
export async function readPhoto(file) {
  const image = await openImage(file)
  try {
    const fileName = Store.newFileName()
    const [full, thumbnail] = filesOf(fileName)
    return {
      fileName,
      takenAt: file.lastModified || Date.now(),
      files: [
        { name: full, content: await draw(image, FULL) },
        { name: thumbnail, content: await draw(image, THUMBNAIL) },
      ],
    }
  } finally {
    URL.revokeObjectURL(image.src)
  }
}

async function draw(image, { side, quality }) {
  const scale = Math.min(1, side / Math.max(image.naturalWidth, image.naturalHeight))
  const canvas = document.createElement('canvas')
  canvas.width = Math.max(1, Math.round(image.naturalWidth * scale))
  canvas.height = Math.max(1, Math.round(image.naturalHeight * scale))
  canvas.getContext('2d').drawImage(image, 0, 0, canvas.width, canvas.height)
  const blob = await new Promise((resolve) => canvas.toBlob(resolve, 'image/jpeg', quality))
  // iOS gives back memory for a canvas only once it is small.
  canvas.width = canvas.height = 0
  if (!blob) throw new Error('can’t save the photo')
  return blob.arrayBuffer()
}

/** An <img> that shows a stored picture once it has loaded. */
export function picture(store, name, alt, className) {
  const image = document.createElement('img')
  image.alt = alt
  image.className = className
  store.readFile(name).then((content) => {
    if (!content) return image.classList.add('gone')
    const url = URL.createObjectURL(new Blob([content], { type: 'image/jpeg' }))
    image.onload = image.onerror = () => URL.revokeObjectURL(url)
    image.src = url
  }).catch(() => image.classList.add('gone'))
  return image
}
