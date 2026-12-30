// Reads an inventory file and works out what it would change. The same rules as InventoryFile.kt and
// ImportPlan.kt, which the README describes.

import { LARGEST_QUANTITY, LONGEST_NAME, categories, isItemId, printedCodeFromTyping, units } from './lists.js'
import { DETAILS, boxTitle, describe, insertBox, insertItem, log } from './inventory.js'

const COLUMNS = [
  'box_code', 'box_name', 'box_kept_in',
  'item_id', 'name', 'quantity', 'unit', 'category', 'brand_model', 'size_spec', 'search_words', 'notes', 'confidence',
]

/** Nothing in the file can be used. The message says why. */
export class UnusableFile extends Error {}

// A file names a box by its code, or by its name if it is a place. These strings stand for either.
const byCode = (code) => `code ${code.toUpperCase()}`
const byPlace = (name) => `place ${name.toLowerCase()}`
const refOf = (box) => (box.code === null ? byPlace(box.name) : byCode(box.code))

/** @returns {{boxes: object[], items: object[], problems: string[]}} */
export function readInventoryFile(bytes) {
  let text
  try {
    text = new TextDecoder('utf-8', { fatal: true }).decode(bytes)
  } catch {
    throw new UnusableFile('This isn’t a CSV file in UTF-8. In a spreadsheet, save it as “CSV UTF-8”.')
  }
  const rows = readCsv(text)
  if (!rows) throw new UnusableFile('A quotation mark in this file is never closed, so its rows can’t be told apart.')
  const header = (rows[0] ?? []).map((cell) => cell.trim().toLowerCase())
  const missing = COLUMNS.filter((column) => !header.includes(column))
  if (missing.length === COLUMNS.length) throw new UnusableFile('This isn’t an inventory file. Its first row has to name the columns.')
  if (missing.length) throw new UnusableFile(`This file has no column called ${missing.join(', ')}.`)

  const boxes = new Map()
  const items = new Map()
  const problems = new Set()
  rows.forEach((row, index) => {
    if (index === 0 || row.every((cell) => !cell.trim())) return
    const cell = (column) => (row[header.indexOf(column)] ?? '').trim()
    const skip = (why) => { problems.add(`Row ${index + 1} was left out: ${why}.`) }
    const ref = readBox(cell, boxes, problems, skip)
    if (ref && COLUMNS.slice(3).some((column) => cell(column))) readItem(cell, ref, items, skip)
  })
  return { boxes: [...boxes.values()], items: [...items.values()], problems: [...problems] }
}

function readBox(cell, boxes, problems, skip) {
  const typed = cell('box_code')
  const name = cell('box_name')
  const keptIn = cell('box_kept_in')
  const code = printedCodeFromTyping(typed)
  if (typed && !code) return skip(`“${typed}” can’t be a box code`)
  if (!code && !name) return skip('it doesn’t say which box it is about')
  const ref = code ? byCode(code) : byPlace(name)
  const box = boxes.get(ref) ?? { ref, code, name: '', keptIn: '' }
  const differ = (before, now) => before && now && before.toLowerCase() !== now.toLowerCase()
  if (differ(box.name, name)) problems.add(`${boxTitle(box)} has another name on some rows, “${name}”. The first one was used.`)
  if (differ(box.keptIn, keptIn)) problems.add(`${boxTitle(box)} is also in ${keptIn} on some rows. The first one, ${box.keptIn}, was used.`)
  boxes.set(ref, { ...box, name: box.name || name, keptIn: box.keptIn || keptIn })
  return ref
}

function readItem(cell, box, items, skip) {
  const id = cell('item_id').toUpperCase()
  const name = cell('name')
  const quantity = /^\+?\d+$/.test(cell('quantity')) ? Number(cell('quantity')) : 0
  const listed = (list, column) => list.find((entry) => entry.toLowerCase() === cell(column).toLowerCase())
  const unit = listed(units, 'unit')
  const category = listed(categories, 'category')
  const confidence = cell('confidence').toLowerCase()
  if (!id) return skip('it has no item_id')
  if (!isItemId(id)) return skip(`“${id}” isn’t a proper item_id`)
  if (items.has(id)) return skip(`its item_id, ${id}, was already used higher up`)
  if (!name) return skip('the item has no name')
  if (name.length > LONGEST_NAME) return skip(`the name is longer than ${LONGEST_NAME} characters`)
  if (quantity < 1 || quantity > LARGEST_QUANTITY) return skip(`“${cell('quantity')}” isn’t a whole number from 1 up`)
  if (!unit) return skip(`“${cell('unit')}” isn’t one of the app’s units`)
  if (!category) return skip(`“${cell('category')}” isn’t one of the app’s categories`)
  if (!['', 'high', 'medium', 'low'].includes(confidence)) return skip(`“${confidence}” isn’t high, medium or low`)
  const details = {
    name, quantity, unit, category,
    brandModel: cell('brand_model'), sizeSpec: cell('size_spec'), searchWords: cell('search_words'), notes: cell('notes'),
  }
  items.set(id, { id, box, details, confidence: confidence || null })
}

/** Splits CSV text into rows of cells, as RFC 4180 describes. Returns null if a quote is never closed. */
export function readCsv(text) {
  const rows = []
  let row = []
  let cell = ''
  let quoted = false
  const endRow = () => {
    rows.push([...row, cell])
    row = []
    cell = ''
  }
  for (let i = 0; i < text.length; i++) {
    const c = text[i]
    if (quoted) {
      if (c !== '"') cell += c
      else if (text[i + 1] === '"') cell += text[++i]
      else quoted = false
    } else if (c === '"' && cell === '') quoted = true // Only at the start of a cell, so that 6" pipe is safe.
    else if (c === ',') {
      row.push(cell)
      cell = ''
    } else if (c === '\n' || c === '\r') {
      if (c === '\r' && text[i + 1] === '\n') i++
      endRow()
    } else cell += c
  }
  if (quoted) return null
  if (row.length || cell) endRow()
  return rows
}

/** Items that a person changed or moved more recently than a file did. */
function changedByPerson(history, byPerson, byFile) {
  const last = new Map()
  for (const { itemId, action, id } of history) {
    if ((action === byPerson || action === byFile) && id > (last.get(itemId)?.id ?? 0)) last.set(itemId, { id, action })
  }
  return new Set([...last].filter(([, entry]) => entry.action === byPerson).map(([itemId]) => itemId))
}

/**
 * Compares a file with what is in the app. Changes nothing. A box or item that the file doesn't mention
 * stays as it is, and so does anything about a box that the file leaves blank. A change with a
 * `disagreement` would undo something the person did.
 */
export function planImport(file, data) {
  const problems = [...file.problems]
  const here = new Map()
  for (const box of data.boxes) here.set(refOf(box), [...(here.get(refOf(box)) ?? []), box])
  const byId = new Map(data.boxes.map((box) => [box.id, box]))
  // Shelves in different sheds can share a name, so there can be more than one.
  const found = (ref) => here.get(ref) ?? []

  const unclear = new Set(file.boxes.filter((box) => found(box.ref).length > 1).map((box) => box.ref))
  for (const box of file.boxes.filter((b) => unclear.has(b.ref))) {
    problems.push(`${boxTitle(box)} was left out with everything in it, because the app has more than one place with that name.`)
  }
  const fileBoxes = file.boxes.filter((box) => !unclear.has(box.ref))
  const inFile = new Map(fileBoxes.map((box) => [box.ref, box]))
  const title = (ref) => {
    const box = found(ref)[0] ?? inFile.get(ref)
    return boxTitle({ code: box.code, name: box.name || inFile.get(ref)?.name })
  }
  /** The box or place a file means, if there is exactly one. */
  const outer = (keptIn) => [byCode(keptIn.replace(/\s/g, '')), byPlace(keptIn)]
    .find((ref) => inFile.has(ref) || found(ref).length === 1)

  const changes = []
  const putting = []
  for (const box of fileBoxes) {
    const [before] = found(box.ref)
    if (!before) changes.push({ type: 'addBox', box })
    else if (box.name && box.code && box.name !== before.name) {
      const disagreement = before.name ? `Box ${before.code} is called “${before.name}” here, and “${box.name}” in the file.` : null
      changes.push({ type: 'nameBox', ref: box.ref, name: box.name, disagreement })
    }
    if (!box.keptIn) continue
    const into = outer(box.keptIn)
    const now = before && byId.get(before.parentId)
    if (!into) problems.push(`${title(box.ref)} is kept in ${box.keptIn}, which isn’t one box in the file or the app. That part was left out.`)
    else if (!now || !found(into).includes(now)) {
      const disagreement = now ? `${title(box.ref)} is in ${boxTitle(now)} here, and in ${title(into)} in the file.` : null
      putting.push({ type: 'putBox', ref: box.ref, into, disagreement })
    }
  }

  // Tries every move, so that no choice the person makes can put a box inside itself.
  const key = (ref) => found(ref)[0]?.id ?? ref
  const parents = new Map(data.boxes.map((box) => [box.id, box.parentId]))
  for (const put of agreedFirst(putting)) {
    let next = key(put.into)
    while (next !== undefined && next !== null && next !== key(put.ref)) next = parents.get(next)
    if (next === key(put.ref)) {
      problems.push(`${title(put.ref)} can’t go in ${title(put.into)}, because that would put it inside itself. That part was left out.`)
    } else {
      parents.set(key(put.ref), key(put.into))
      changes.push(put)
    }
  }

  const items = new Map(data.items.map((item) => [item.id, item]))
  const edited = changedByPerson(data.history, 'Edited', 'EditedByFile')
  const moved = changedByPerson(data.history, 'Moved', 'MovedByFile')
  let binned = 0
  for (const item of file.items) {
    if (unclear.has(item.box)) continue
    const row = items.get(item.id)
    if (!row) changes.push({ type: 'addItem', item })
    else if (row.removedAt !== null) binned++
    else {
      // Editing in the app clears the rating, so a rating by itself is nothing to disagree about.
      const byHand = edited.has(item.id)
      if (DETAILS.some((field) => item.details[field] !== row[field]) || (!byHand && item.confidence !== row.confidence)) {
        const disagreement = byHand ? `“${row.name}” was edited here, and the file still has something else.` : null
        changes.push({ type: 'editItem', item, disagreement })
      }
      const box = byId.get(row.boxId)
      if (!found(item.box).includes(box)) {
        const disagreement = moved.has(item.id)
          ? `“${row.name}” was moved to ${boxTitle(box)} here. The file has it in ${title(item.box)}.` : null
        changes.push({ type: 'moveItem', id: item.id, into: item.box, disagreement })
      }
    }
  }

  const putInto = new Map(changes.filter((c) => c.type === 'putBox').map((c) => [c.ref, c.into]))
  const agreed = changes.filter((c) => !c.disagreement)
  const added = new Set(changes.filter((c) => c.type === 'addBox').map((c) => c.box.ref))
  return {
    changes: agreedFirst(changes),
    newBoxes: [...added].map((ref) => title(ref) + (putInto.has(ref) ? `, in ${title(putInto.get(ref))}` : '')),
    newItems: changes.filter((c) => c.type === 'addItem').length,
    updatedBoxes: new Set(agreed.filter((c) => c.ref && !added.has(c.ref)).map((c) => c.ref)).size,
    updatedItems: new Set(agreed.filter((c) => c.type === 'editItem' || c.type === 'moveItem').map((c) => c.id ?? c.item.id)).size,
    disagreements: changes.filter((c) => c.disagreement).map((c) => c.disagreement),
    inBin: binned,
    problems,
  }
}

const agreedFirst = (changes) => [...changes.filter((c) => !c.disagreement), ...changes.filter((c) => c.disagreement)]

/**
 * Adds what the file has and the app doesn't, and brings the rest up to date. Deletes nothing. Plans
 * again first, because something may have changed since the person looked.
 *
 * @param useFile whether the file wins where it disagrees with what a person did
 */
export function runImport(data, file, useFile, now) {
  const { changes } = planImport(file, data)
  const boxes = new Map(data.boxes.map((box) => [refOf(box), box]))
  const items = new Map(data.items.map((item) => [item.id, item]))
  const wanted = changes.filter((change) => useFile || !change.disagreement)
  for (const change of wanted) {
    if (change.type === 'addBox') boxes.set(change.box.ref, insertBox(data, change.box.code, change.box.name, null, '', now))
    if (change.type === 'nameBox') boxes.get(change.ref).name = change.name
    if (change.type === 'putBox') boxes.get(change.ref).parentId = boxes.get(change.into).id
    if (change.type === 'editItem') {
      describe(items.get(change.item.id), change.item.details, change.item.confidence)
      log(data, 'EditedByFile', change.item.id, null, null, now)
    }
    if (change.type === 'moveItem') {
      const item = items.get(change.id)
      const into = boxes.get(change.into).id
      log(data, 'MovedByFile', item.id, item.boxId, into, now)
      item.boxId = into
    }
  }
  // Backwards, because a box lists its newest item first. This way it reads like the file.
  for (const { item } of wanted.filter((change) => change.type === 'addItem').reverse()) {
    insertItem(data, item.id, boxes.get(item.box).id, item.details, item.confidence, now)
  }
}
