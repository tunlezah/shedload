// Checks the rules that this app shares with the Kotlin one, so that they can't drift apart unnoticed.
import assert from 'node:assert/strict'
import { test } from 'node:test'
import * as inventory from '../js/inventory.js'
import { planImport, readCsv, readInventoryFile, runImport } from '../js/import.js'
import { LONGEST_NAME, categories, isItemId, newItemId, printedCodeFromTyping, units } from '../js/lists.js'
import { ScanDecider } from '../js/decider.js'
import { readSticker, toHex } from '../js/sticker.js'
import { TABLES } from '../js/backup.js'
import { N1, N2, csv, readKotlin } from './help.js'

const strings = (text) => [...text.matchAll(/"([^"]+)"/g)].map(([, s]) => s)
const NOW = 1_798_423_200_000

test('units and categories match the Kotlin app', async () => {
  const source = await readKotlin('data/ItemLists.kt')
  assert.deepEqual(units, strings(source.match(/val units = listOf\(([^)]*)\)/)[1]))
  assert.deepEqual(categories, strings(source.match(/val categories = listOf\(([^)]*)\)/)[1]))
  assert.equal(LONGEST_NAME, Number(source.match(/LONGEST_NAME = (\d+)/)[1]))
})

test('tables match the Kotlin app', async () => {
  const source = await readKotlin('data/Tables.kt')
  const names = { boxes: 'BoxRow', stickers: 'StickerRow', items: 'ItemRow', photos: 'PhotoRow', history: 'HistoryRow' }
  for (const [table, name] of Object.entries(names)) {
    const body = source.match(new RegExp(`class ${name}\\((.*?)\\n\\)`, 's'))[1]
    assert.deepEqual(Object.keys(TABLES[table]), [...body.matchAll(/val (\w+):/g)].map(([, column]) => column), table)
  }
})

test('stickers get the same IDs', async () => {
  const one = await readSticker(N1)
  assert.equal(one.id, '1bb8f1e0211253419fff7db2ee7168fe')
  assert.equal(one.printedCode, 'N1')
  assert.equal(toHex(Uint8Array.from(one.payload)), toHex(N1))
  assert.equal((await readSticker(N2)).id, 'd61fa5082ecdd24cae25b50e417bf451')

  const nearly = N1.slice()
  nearly[24] = 0x1b
  const other = await readSticker(nearly)
  assert.equal(other.printedCode, null)
  assert.equal(other.id.length, 64)
})

test('codes and item IDs', () => {
  assert.equal(printedCodeFromTyping(' q 2 '), 'Q2')
  for (const bad of ['', '--', 'Q2!', 'ABCDEFGHIJKLM']) assert.equal(printedCodeFromTyping(bad), null)
  for (let i = 0; i < 500; i++) assert.ok(isItemId(newItemId()))
  assert.ok(!isItemId('2BCDFGHJ'))
})

test('a lone sticker settles before it opens, and two wait for a tap', async () => {
  const [one, two] = [await readSticker(N1), await readSticker(N2)]
  const decider = new ScanDecider()
  assert.equal(decider.onFrame([one], 0).open, null)
  assert.equal(decider.onFrame([one], 130).open, one)
  assert.deepEqual(decider.onFrame([one, two], 200), { choices: [one, two], open: null })
  assert.deepEqual(decider.onFrame([two], 400).choices, [one, two])
  assert.equal(decider.onFrame([two], 900).open, two)

  const holding = new ScanDecider(one.id)
  holding.onFrame([one], 0)
  assert.deepEqual(holding.onFrame([one], 500), { choices: [one], open: null })
  holding.onFrame([], 1200)
  holding.onFrame([], 1600)
  holding.onFrame([one], 1700)
  assert.equal(holding.onFrame([one], 1900).open, one)
})

test('CSV', () => {
  assert.deepEqual(readCsv('a,"b, ""c""\nd",6" pipe\r\n,,\n'), [['a', 'b, "c"\nd', '6" pipe'], ['', '', '']])
  assert.equal(readCsv('"a'), null)
})

const SHED = csv(
  'O3,Right side shed,,B2222222,Rake,1,each,Garden,,,,,high',
  'Q2,Left box,O3,C2222222,Belts,2,pack,Tool accessories,Irwin,75 mm,sandpaper,,medium',
  ',Shelf,O3,,,,,,,,,,',
  'Q2,Left box,O3,D2222222,Spools,x,pack,Garden,,,,,',
)

function imported() {
  const data = inventory.empty()
  runImport(data, readInventoryFile(SHED), false, NOW)
  return data
}

test('an import nests boxes, leaves out what is wrong, and changes nothing the second time', () => {
  const data = imported()
  assert.equal(inventory.problem(data), null)
  assert.deepEqual(inventory.arrange(data).map((b) => [b.title, b.where, b.itemCount]).sort(), [
    ['Left box', 'In Right side shed', 1], ['Right side shed', '', 2], ['Shelf', 'In Right side shed', 0],
  ])
  const again = planImport(readInventoryFile(SHED), data)
  assert.deepEqual(again.changes, [])
  assert.deepEqual(again.problems, ['Row 5 was left out: “x” isn’t a whole number from 1 up.'])
})

test('an import asks before it undoes what a person did', () => {
  const data = imported()
  const shed = data.boxes.find((b) => b.code === 'O3')
  inventory.move(data, ['C2222222'], [], shed.id, NOW)
  inventory.editItem(data, 'B2222222', { name: 'Leaf rake' }, NOW)
  const file = readInventoryFile(SHED)
  assert.equal(planImport(file, data).disagreements.length, 2)

  runImport(data, file, false, NOW)
  assert.equal(data.items.find((i) => i.id === 'B2222222').name, 'Leaf rake')
  runImport(data, file, true, NOW)
  assert.equal(data.items.find((i) => i.id === 'B2222222').name, 'Rake')
  assert.equal(data.items.find((i) => i.id === 'C2222222').boxId, data.boxes.find((b) => b.code === 'Q2').id)
  assert.deepEqual(planImport(file, data).changes, [])
})

test('an import can’t put a box inside itself', () => {
  const data = inventory.empty()
  const file = readInventoryFile(csv('A1,,B1,,,,,,,,,,', 'B1,,C1,,,,,,,,,,', 'C1,,A1,,,,,,,,,,'))
  runImport(data, file, true, NOW)
  assert.equal(inventory.problem(data), null)
  assert.equal(planImport(file, inventory.empty()).problems.length, 1)
})

test('random changes never break the inventory or lose an item', () => {
  let seed = 7
  const random = (n) => (seed = (seed * 48271) % 2147483647) % n
  const data = inventory.empty()
  const items = new Set()
  for (let step = 0; step < 3000; step++) {
    const now = NOW + step
    const box = () => data.boxes[random(data.boxes.length)]?.id
    const item = () => data.items[random(data.items.length)]?.id
    const what = random(8)
    if (what === 0 || !data.boxes.length) {
      const keptIn = [null, { id: box() }, { newPlace: `Place ${random(5)}` }][random(data.boxes.length ? 3 : 1)]
      inventory.createBox(data, { code: random(2) ? `B${step}` : null, name: `Box ${step}`, keptIn }, now)
    } else if (what <= 2) items.add(inventory.addItem(data, box(), `Item ${step}`, now))
    else if (what === 3) inventory.move(data, [item()], [box()], box(), now)
    else if (what === 4) inventory.move(data, [], [box(), box()], box(), now)
    else if (what === 5) inventory.removeItems(data, [item()], now)
    else if (what === 6) inventory.restoreItems(data, [item()], now)
    else inventory.deleteBox(data, box())
    assert.equal(inventory.problem(data), null)
  }
  assert.deepEqual(new Set(data.items.map((i) => i.id)), items)
  assert.equal(inventory.arrange(data).length, data.boxes.length)
})

test('a sticker is linked to a box that was made by typing its code', async () => {
  const data = inventory.empty()
  const id = inventory.createBox(data, { code: 'N1' }, NOW)
  assert.deepEqual(inventory.find(data, 'N1', await readSticker(N1)), { found: id })
  assert.equal(data.stickers.length, 1)
  const second = { ...await readSticker(N2), id: 'another' }
  assert.deepEqual(inventory.find(data, 'n1', second), { taken: id })
  assert.deepEqual(inventory.find(data, 'N2', second), { isNew: true })
})

test('search reads names and search words, own names first', () => {
  const data = imported()
  assert.deepEqual(inventory.search(data, 'sand PAPER').map((i) => i.name), ['Belts'])
  assert.deepEqual(inventory.search(data, ' '), [])
  assert.deepEqual(inventory.search(data, 'irwin'), [])
})
