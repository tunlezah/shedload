// What the app knows, and every change that can happen to it. `data` has the same tables and columns
// as Tables.kt, because that is what a backup holds: { boxes, stickers, items, photos, history }.
// Each function here changes `data` directly. Store runs them on a copy and saves all of it or nothing.

import { LONGEST_NAME, LARGEST_QUANTITY, newItemId } from './lists.js'

export const TIME_IN_BIN = 30 * 24 * 60 * 60 * 1000

export const empty = () => ({ boxes: [], stickers: [], items: [], photos: [], history: [] })

const nextId = (rows) => rows.reduce((most, row) => Math.max(most, row.id), 0) + 1
const sameText = (a, b) => a !== null && b !== null && a.toLowerCase() === b.toLowerCase()

export const boxTitle = (box) => box.name || `Box ${box.code}`

// Reading

/** The boxes this one is in, from the nearest outwards. The limit only matters if the data were damaged. */
export function around(data, boxId) {
  const found = []
  let box = data.boxes.find((b) => b.id === boxId)
  while (box && box.parentId !== null && found.length < data.boxes.length) {
    box = data.boxes.find((b) => b.id === box.parentId)
    if (box) found.push(box)
  }
  return found
}

/** Works out where each box is, and counts everything in it however deep. Last opened first. */
export function arrange(data) {
  const facts = new Map(data.boxes.map((box) => [box.id, {
    ...box,
    title: boxTitle(box),
    inside: around(data, box.id),
    boxCount: 0,
    itemCount: 0,
    canDelete: true,
    cover: coverOf(data, box),
  }]))
  for (const box of facts.values()) {
    for (const outer of box.inside) facts.get(outer.id).boxCount++
    if (box.parentId !== null) facts.get(box.parentId).canDelete = false
  }
  for (const item of data.items) {
    const box = facts.get(item.boxId)
    // One in the bin still belongs to the box.
    box.canDelete = false
    if (item.removedAt !== null) continue
    box.itemCount++
    for (const outer of box.inside) facts.get(outer.id).itemCount++
  }
  const arranged = [...facts.values()]
  for (const box of arranged) {
    box.where = box.inside.length ? `In ${box.inside.map(boxTitle).join(' in ')}` : ''
    box.path = [box, ...box.inside].map(boxTitle).join(' in ')
  }
  return arranged.sort((a, b) => b.openedAt - a.openedAt || b.id - a.id)
}

/** @param owner { boxId } or { itemId } */
export const photosOf = (data, owner) => data.photos
  .filter((p) => (owner.boxId !== undefined ? p.boxId === owner.boxId : p.itemId === owner.itemId))
  .sort((a, b) => a.position - b.position || a.id - b.id)

function coverOf(data, box) {
  const photos = photosOf(data, { boxId: box.id })
  return (photos.find((p) => p.id === box.coverPhotoId) ?? photos[0])?.fileName ?? null
}

/** Newest first, as the box page lists them. */
export const itemsIn = (data, boxId) => data.items
  .filter((item) => item.boxId === boxId && item.removedAt === null)
  .reverse().sort((a, b) => b.addedAt - a.addedAt)

export const inBin = (data) => data.items.filter((item) => item.removedAt !== null).sort((a, b) => b.removedAt - a.removedAt)

/** Every word has to be somewhere in one of the texts, in any order and whatever its case. */
const hasEveryWord = (typed, texts) => typed.toLowerCase().split(/\s+/)
  .every((word) => texts.some((text) => text.toLowerCase().includes(word)))

/** The items `typed` could mean, by name or search words. The ones whose own name fits come first. */
export function search(data, typed) {
  const wanted = typed.trim()
  if (!wanted) return []
  const byName = (item) => (hasEveryWord(wanted, [item.name]) ? 0 : 1)
  return data.items
    .filter((item) => item.removedAt === null && hasEveryWord(wanted, [item.name, item.searchWords]))
    .sort((a, b) => byName(a) - byName(b) || a.name.localeCompare(b.name))
}

/** What is wrong with it, or null. The same checks as Everything.kt, so a backup from here opens there. */
export function problem(data) {
  const { boxes, stickers, items, photos, history } = data
  const boxIds = new Set(boxes.map((b) => b.id))
  const itemIds = new Set(items.map((i) => i.id))
  const codes = boxes.filter((b) => b.code !== null).map((b) => b.code.toUpperCase())
  const twice = (values) => new Set(values).size !== values.length
  const badIds = (rows) => twice(rows.map((r) => r.id)) || rows.some((r) => !(r.id > 0))
  const isBox = (id) => id === null || boxIds.has(id)
  if (badIds(boxes)) return 'two boxes have the same number'
  if (reachable(boxes) !== boxes.length) return 'a box is inside itself, or in one that is missing'
  if (twice(codes)) return 'two boxes have the same code'
  if (boxes.some((b) => b.code === null && !b.name.trim())) return 'a place has no name'
  if (twice(stickers.map((s) => s.stickerId))) return 'a sticker is there twice'
  if (!stickers.every((s) => boxIds.has(s.boxId))) return 'a sticker’s box is missing'
  if (itemIds.size !== items.length) return 'an item is there twice'
  if (!items.every((i) => boxIds.has(i.boxId))) return 'an item’s box is missing'
  if (badIds(photos)) return 'two photos have the same number'
  if (twice(photos.map((p) => p.fileName))) return 'two photos share a file'
  if (photos.some((p) => (p.boxId === null) === (p.itemId === null))) return 'a photo doesn’t belong to one thing'
  if (!photos.every((p) => isBox(p.boxId) && (p.itemId === null || itemIds.has(p.itemId)))) return 'what a photo is of is missing'
  if (badIds(history)) return 'two history entries have the same number'
  if (!history.every((h) => itemIds.has(h.itemId) && isBox(h.fromBoxId) && isBox(h.toBoxId))) return 'history is about something missing'
  return null
}

/** How many boxes can be reached from the outside in. Any others are in a loop, or in nothing that exists. */
function reachable(boxes) {
  const inside = new Map()
  for (const box of boxes) inside.set(box.parentId, [...(inside.get(box.parentId) ?? []), box])
  const found = [...(inside.get(null) ?? [])]
  for (let i = 0; i < found.length; i++) for (const box of inside.get(found[i].id) ?? []) found.push(box)
  return found.length
}

// Boxes

const boxWithCode = (data, code) => data.boxes.find((box) => sameText(box.code, code))

/**
 * Finds the box of a code, or of a sticker. The first sticker that carries the code of a box without
 * one is linked to it.
 *
 * @returns {{found: number}|{taken: number}|{isNew: true}}
 */
export function find(data, code, sticker = null) {
  if (sticker) {
    const known = data.stickers.find((s) => s.stickerId === sticker.id)
    if (known) return { found: known.boxId }
  }
  const box = code && boxWithCode(data, code)
  if (!box) return { isNew: true }
  if (sticker) {
    if (data.stickers.some((s) => s.boxId === box.id)) return { taken: box.id }
    link(data, sticker, box)
  }
  return { found: box.id }
}

const link = (data, sticker, box) => data.stickers.push(
  { stickerId: sticker.id, boxId: box.id, printedCode: box.code, payload: sticker.payload },
)

export function insertBox(data, code, name, parentId, notes, now) {
  const box = { id: nextId(data.boxes), code, name: name.trim(), parentId, notes: notes.trim(), coverPhotoId: null, openedAt: now }
  data.boxes.push(box)
  return box
}

/**
 * Returns the new box's ID, or null if its code or sticker was taken in the meantime.
 *
 * @param keptIn null, { id } or { newPlace: name }
 */
export function createBox(data, { code = null, name = '', keptIn = null, notes = '', sticker = null, photos = [] }, now) {
  if (code === null && (sticker || !name.trim())) throw new Error('a place has a name and no sticker')
  if ((code && boxWithCode(data, code)) || (sticker && data.stickers.some((s) => s.stickerId === sticker.id))) return null
  const box = insertBox(data, code, name, parentOf(data, keptIn, null, now), notes, now)
  if (sticker) link(data, sticker, box)
  addPhotos(data, { boxId: box.id }, photos)
  return box.id
}

/** @param goingIn the box this is for. A new place with its name is another one, or it would be in itself. */
function parentOf(data, keptIn, goingIn, now) {
  if (!keptIn) return null
  if (keptIn.id !== undefined) return keptIn.id
  const name = keptIn.newPlace.trim()
  if (!name) throw new Error('a place has a name')
  const same = data.boxes.find((b) => b.code === null && b.parentId === null && sameText(b.name, name) && b.id !== goingIn)
  return (same ?? insertBox(data, null, name, null, '', now)).id
}

export function updateBox(data, id, { name, keptIn, notes }, now) {
  const box = data.boxes.find((b) => b.id === id)
  if (!box) return
  if (box.code === null && !name.trim()) throw new Error('a place has a name')
  const parentId = parentOf(data, keptIn, id, now)
  Object.assign(box, { name: name.trim(), parentId, notes: notes.trim() })
}

export function openedBox(data, id, now) {
  const box = data.boxes.find((b) => b.id === id)
  if (box) box.openedAt = now
}

/** Deletes a box that holds nothing, not even in the bin. Returns false if it does. */
export function deleteBox(data, id) {
  if (data.items.some((i) => i.boxId === id) || data.boxes.some((b) => b.parentId === id)) return false
  data.boxes = data.boxes.filter((b) => b.id !== id)
  data.stickers = data.stickers.filter((s) => s.boxId !== id)
  data.photos = data.photos.filter((p) => p.boxId !== id)
  for (const entry of data.history) {
    if (entry.fromBoxId === id) entry.fromBoxId = null
    if (entry.toBoxId === id) entry.toBoxId = null
  }
  return true
}

// Items

export const log = (data, action, itemId, fromBoxId, toBoxId, now) => data.history.push(
  { id: nextId(data.history), itemId, action, fromBoxId, toBoxId, at: now },
)

export function insertItem(data, id, boxId, details, confidence, now) {
  const item = {
    id, boxId, name: '', quantity: 1, unit: 'each', category: 'Other', brandModel: '', sizeSpec: '', searchWords: '', notes: '',
    confidence: null, addedAt: now, removedAt: null,
  }
  data.items.push(item)
  describe(item, details, confidence)
  log(data, 'Added', id, null, boxId, now)
}

export function addItem(data, boxId, name, now) {
  if (!name.trim()) return null
  let id = newItemId()
  while (data.items.some((item) => item.id === id)) id = newItemId()
  insertItem(data, id, boxId, { name }, null, now)
  return id
}

export const DETAILS = ['name', 'quantity', 'unit', 'category', 'brandModel', 'sizeSpec', 'searchWords', 'notes']

/** Returns whether anything changed. */
export function describe(item, details, confidence) {
  const before = JSON.stringify(item)
  for (const field of DETAILS) {
    const value = details[field]
    if (value === undefined) continue
    item[field] = typeof value === 'string' ? value.trim() : Math.min(Math.max(value, 1), LARGEST_QUANTITY)
  }
  item.name = item.name.slice(0, LONGEST_NAME)
  item.confidence = confidence
  return JSON.stringify(item) !== before
}

/** Saves a person's edit. That also counts as checking whatever the AI wrote. */
export function editItem(data, id, details, now) {
  const item = data.items.find((i) => i.id === id)
  if (item && describe(item, details, null)) log(data, 'Edited', id, null, null, now)
}

/** Moves items, and boxes with everything in them. Returns what to tell the person if it can't. */
export function move(data, itemIds, boxIds, toBox, now) {
  const outer = [toBox, ...around(data, toBox).map((b) => b.id)]
  if (boxIds.some((id) => outer.includes(id))) return 'A box can’t go inside itself.'
  const items = data.items.filter((i) => itemIds.includes(i.id) && i.boxId !== toBox && i.removedAt === null)
  const boxes = data.boxes.filter((b) => boxIds.includes(b.id) && b.parentId !== toBox)
  if (!items.length && !boxes.length) return 'That’s where it is already.'
  for (const item of items) {
    log(data, 'Moved', item.id, item.boxId, toBox, now)
    item.boxId = toBox
  }
  for (const box of boxes) box.parentId = toBox
  return null
}

export function removeItems(data, ids, now) {
  for (const item of data.items.filter((i) => ids.includes(i.id) && i.removedAt === null)) {
    item.removedAt = now
    log(data, 'Removed', item.id, item.boxId, null, now)
  }
}

export function restoreItems(data, ids, now) {
  for (const item of data.items.filter((i) => ids.includes(i.id) && i.removedAt !== null)) {
    item.removedAt = null
    log(data, 'Restored', item.id, null, item.boxId, now)
  }
}

/** Deletes what has been in the bin for 30 days. */
export function emptyOldBin(data, now) {
  const gone = new Set(data.items.filter((i) => i.removedAt !== null && i.removedAt < now - TIME_IN_BIN).map((i) => i.id))
  if (!gone.size) return
  data.items = data.items.filter((i) => !gone.has(i.id))
  data.photos = data.photos.filter((p) => !gone.has(p.itemId))
  data.history = data.history.filter((h) => !gone.has(h.itemId))
}

// Photos

/** @param stored [{ fileName, takenAt }] */
export function addPhotos(data, owner, stored) {
  let position = photosOf(data, owner).reduce((most, p) => Math.max(most, p.position), -1) + 1
  for (const { fileName, takenAt } of stored) {
    data.photos.push({
      id: nextId(data.photos), boxId: owner.boxId ?? null, itemId: owner.itemId ?? null, fileName, position: position++, takenAt,
    })
  }
}

export function deletePhoto(data, id) {
  data.photos = data.photos.filter((p) => p.id !== id)
  for (const box of data.boxes) if (box.coverPhotoId === id) box.coverPhotoId = null
}

export function setCover(data, photoId) {
  const photo = data.photos.find((p) => p.id === photoId)
  const box = photo && data.boxes.find((b) => b.id === photo.boxId)
  if (box) box.coverPhotoId = photoId
}
