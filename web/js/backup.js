// Reads and writes the same backup file as BackupFile.kt, so that a backup made here opens in the
// phone app, and the other way round: a ZIP with inventory.json, the photos and checksums.txt.

import { problem } from './inventory.js'
import { sha256 } from './sticker.js'

const FORMAT = 1
const INVENTORY = 'inventory.json'
const CHECKSUMS = 'checksums.txt'

/** Nothing in the file can be trusted, so none of it is used. The message says why. */
export class UnusableBackup extends Error {}
const damaged = () => new UnusableBackup('This backup is damaged, so it can’t be used.')
const newer = () => new UnusableBackup('This backup is from a newer version of the app. Update the app, then try again.')

/** Where a photo's two files are, both in a backup and in this app's storage. */
export const filesOf = (fileName) => [`photos/${fileName}`, `photos/thumbnails/${fileName}`]

/**
 * Makes a backup and reads it back to check it.
 *
 * @param readFile (name) => Promise<ArrayBuffer|undefined>
 * @returns {Promise<Blob>}
 */
export async function makeBackup(data, readFile, madeAt) {
  const zip = new ZipWriter()
  const missing = []
  let sums = ''
  const add = async (name, bytes) => {
    zip.add(name, bytes)
    sums += `${await sha256(bytes)}  ${name}\n`
  }
  for (const photo of data.photos) {
    for (const name of filesOf(photo.fileName)) {
      const content = await readFile(name)
      // One lost photo must not stand in the way of saving all the rest.
      if (content) await add(name, new Uint8Array(content))
      else missing.push(name)
    }
  }
  const encode = (text) => new TextEncoder().encode(text)
  await add(INVENTORY, encode(JSON.stringify({ format: FORMAT, madeAt, missing, inventory: data })))
  zip.add(CHECKSUMS, encode(sums))
  const blob = zip.finish()
  const checked = await checkBackup(blob)
  if (JSON.stringify(checked.data) !== JSON.stringify(data)) throw new Error('the backup isn’t the same as the inventory')
  return blob
}

/**
 * Reads all of a backup and checks it. Throws UnusableBackup if anything at all is wrong.
 *
 * @returns {Promise<{data: object, madeAt: number, missing: string[], read: (name: string) => Promise<Uint8Array>}>}
 */
export async function checkBackup(blob) {
  let zip, sums, contents
  try {
    zip = await openZip(blob)
    if (!zip.has(CHECKSUMS)) throw new UnusableBackup('This isn’t a Shedload backup.')
    const text = new TextDecoder().decode(await zip.read(CHECKSUMS))
    sums = new Map(text.split('\n').filter(Boolean).map((line) => [line.slice(line.indexOf('  ') + 2), line.slice(0, line.indexOf('  '))]))
    for (const [name, sum] of sums) if (await sha256(await zip.read(name)) !== sum) throw damaged()
    if (!sums.has(INVENTORY)) throw damaged()
    contents = JSON.parse(new TextDecoder().decode(await zip.read(INVENTORY)))
  } catch (e) {
    if (e instanceof UnusableBackup) throw e
    console.error(e)
    throw new UnusableBackup('This isn’t a complete Shedload backup. It may be damaged, or only partly copied.')
  }
  // Strict, because skipping something this app doesn't know would lose it.
  if (contents?.format !== FORMAT || !fits(contents, WHOLE)) throw newer()
  const data = contents.inventory
  const files = data.photos.flatMap((photo) => filesOf(photo.fileName))
  if (files.some((name) => !sums.has(name) && !contents.missing.includes(name))) throw damaged()
  const wrong = problem(data)
  if (wrong) throw new UnusableBackup(`This backup can’t be used, because ${wrong}.`)
  return {
    data,
    madeAt: contents.madeAt,
    missing: contents.missing,
    async read(name) {
      if (contents.missing.includes(name)) return null
      const bytes = await zip.read(name)
      if (await sha256(bytes) !== sums.get(name)) throw damaged()
      return bytes
    },
  }
}

// What each part has to look like. The names and types come from Tables.kt.
const whole = Number.isSafeInteger
const text = (v) => typeof v === 'string'
const orNull = (check) => (v) => v === null || check(v)
const listOf = (shape) => (v) => Array.isArray(v) && v.every((entry) => (typeof shape === 'function' ? shape(entry) : fits(entry, shape)))
const ACTIONS = ['Added', 'Moved', 'Edited', 'Removed', 'Restored', 'MovedByFile', 'EditedByFile']

export const TABLES = {
  boxes: { id: whole, code: orNull(text), name: text, parentId: orNull(whole), notes: text, coverPhotoId: orNull(whole), openedAt: whole },
  stickers: { stickerId: text, boxId: whole, printedCode: text, payload: listOf((b) => whole(b) && b >= -128 && b <= 127) },
  items: {
    id: text, boxId: whole, name: text, quantity: whole, unit: text, category: text, brandModel: text, sizeSpec: text,
    searchWords: text, notes: text, confidence: orNull(text), addedAt: whole, removedAt: orNull(whole),
  },
  photos: { id: whole, boxId: orNull(whole), itemId: orNull(text), fileName: text, position: whole, takenAt: whole },
  history: {
    id: whole, itemId: text, action: (v) => ACTIONS.includes(v), fromBoxId: orNull(whole), toBoxId: orNull(whole), at: whole,
  },
}
const WHOLE = {
  format: whole,
  madeAt: whole,
  missing: listOf(text),
  inventory: (v) => fits(v, Object.fromEntries(Object.entries(TABLES).map(([name, shape]) => [name, listOf(shape)]))),
}

function fits(value, shape) {
  return typeof value === 'object' && value !== null && Object.keys(value).length === Object.keys(shape).length &&
    Object.entries(shape).every(([name, check]) => name in value && check(value[name]))
}

// ZIP

const crcTable = Array.from({ length: 256 }, (_, sum) => {
  for (let bit = 0; bit < 8; bit++) sum = sum & 1 ? (sum >>> 1) ^ 0xedb88320 : sum >>> 1
  return sum >>> 0
})

export function crc32(bytes) {
  let sum = 0xffffffff
  for (let i = 0; i < bytes.length; i++) sum = crcTable[(sum ^ bytes[i]) & 0xff] ^ (sum >>> 8)
  return (sum ^ 0xffffffff) >>> 0
}

/** Joins little-endian numbers, given as [value, bytes]. */
function numbers(...fields) {
  const view = new DataView(new ArrayBuffer(fields.reduce((size, [, bytes]) => size + bytes, 0)))
  let at = 0
  for (const [value, bytes] of fields) {
    if (bytes === 2) view.setUint16(at, value, true)
    else view.setUint32(at, value, true)
    at += bytes
  }
  return new Uint8Array(view.buffer)
}

/** Nothing is compressed, because photos already are. */
class ZipWriter {
  parts = []
  directory = []
  size = 0
  count = 0

  add(name, bytes) {
    const nameBytes = new TextEncoder().encode(name)
    // UTF-8 names, stored, 1 January 1980. The real times are in the backup's own list.
    const facts = [[0x800, 2], [0, 2], [0, 2], [0x21, 2], [crc32(bytes), 4], [bytes.length, 4], [bytes.length, 4], [nameBytes.length, 2]]
    this.directory.push(numbers([0x02014b50, 4], [20, 2], [20, 2], ...facts, [0, 2], [0, 2], [0, 2], [0, 2], [0, 4], [this.size, 4]), nameBytes)
    const header = numbers([0x04034b50, 4], [20, 2], ...facts, [0, 2])
    // A Blob for each file lets the browser keep it out of memory.
    this.parts.push(header, nameBytes, new Blob([bytes]))
    this.size += header.length + nameBytes.length + bytes.length
    this.count++
  }

  finish() {
    const size = this.directory.reduce((sum, part) => sum + part.length, 0)
    if (this.size + size >= 0xffffffff || this.count >= 0xffff) throw new Error('too big for one backup')
    const end = numbers([0x06054b50, 4], [0, 2], [0, 2], [this.count, 2], [this.count, 2], [size, 4], [this.size, 4], [0, 2])
    return new Blob([...this.parts, ...this.directory, end], { type: 'application/zip' })
  }
}

async function openZip(blob) {
  const slice = async (from, to) => new DataView(await blob.slice(from, to).arrayBuffer())
  const tailStart = Math.max(0, blob.size - 65_557)
  const tail = await slice(tailStart, blob.size)
  let end = tail.byteLength - 22
  while (end >= 0 && tail.getUint32(end, true) !== 0x06054b50) end--
  if (end < 0) throw new Error('not a ZIP file')
  const count = tail.getUint16(end + 10, true)
  const start = tail.getUint32(end + 16, true)
  if (count === 0xffff || start === 0xffffffff) throw new UnusableBackup('This backup is too big for this app.')

  const directory = await slice(start, start + tail.getUint32(end + 12, true))
  const files = new Map()
  for (let i = 0, at = 0; i < count; i++) {
    if (directory.getUint32(at, true) !== 0x02014b50) throw new Error('damaged list of files')
    const field = (offset, bytes) => (bytes === 2 ? directory.getUint16(at + offset, true) : directory.getUint32(at + offset, true))
    const nameSize = field(28, 2)
    const name = new TextDecoder().decode(new Uint8Array(directory.buffer, at + 46, nameSize))
    files.set(name, { method: field(10, 2), size: field(20, 4), start: field(42, 4) })
    at += 46 + nameSize + field(30, 2) + field(32, 2)
  }
  return {
    has: (name) => files.has(name),
    async read(name) {
      const file = files.get(name)
      if (!file) throw new Error(`${name} is missing`)
      const header = await slice(file.start, file.start + 30)
      if (header.getUint32(0, true) !== 0x04034b50) throw new Error('damaged file')
      const from = file.start + 30 + header.getUint16(26, true) + header.getUint16(28, true)
      const content = blob.slice(from, from + file.size)
      if (file.method === 0) return new Uint8Array(await content.arrayBuffer())
      // Somebody unpacked the backup and packed it again.
      if (file.method !== 8) throw new Error('packed in an unknown way')
      const unpacked = content.stream().pipeThrough(new DecompressionStream('deflate-raw'))
      return new Uint8Array(await new Response(unpacked).arrayBuffer())
    },
  }
}
