import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { test } from 'node:test'
import { UnusableBackup, checkBackup, makeBackup } from '../js/backup.js'
import * as inventory from '../js/inventory.js'
import { readSticker } from '../js/sticker.js'
import { N1, read } from './help.js'

const NOW = 1_798_423_200_000
const fromPhone = async () => new Blob([await read('shared/src/jvmTest/resources/backup-format-1.zip')])

test('opens a backup from the Android app, and makes the same one again', async () => {
  const backup = await checkBackup(await fromPhone())
  assert.equal(backup.data.boxes.length, 4)
  assert.equal(backup.data.items.length, 12)
  assert.equal(inventory.arrange(backup.data).find((b) => b.code === 'N1').where, 'In Shelf in Right side shed')
  const again = await checkBackup(await makeBackup(backup.data, backup.read, NOW))
  assert.deepEqual(again.data, backup.data)
})

/** What BackupTest.kt restores in the Kotlin app. Run with WRITE=1 to make the file again. */
test('the sample for the Kotlin tests is what this makes', async () => {
  const data = inventory.empty()
  const shed = inventory.createBox(data, { name: 'Right side shed', notes: 'Größe “XL” 🔧\nsecond line' }, NOW)
  const box = inventory.createBox(data, {
    code: 'N1', name: 'Drill gear', notes: 'Top shelf, left', keptIn: { id: shed }, sticker: await readSticker(N1),
    photos: [{ fileName: '0011223344556677.jpg', takenAt: NOW }, { fileName: '8899aabbccddeeff.jpg', takenAt: NOW }],
  }, NOW)
  inventory.setCover(data, 2)
  for (const [i, name] of ['Rake', 'Belts', 'Spools'].entries()) {
    inventory.insertItem(data, `${'BCD'[i]}2222222`, box, { name, quantity: i + 1, unit: 'pack', category: 'Garden' }, [null, 'high', 'low'][i], NOW)
  }
  inventory.move(data, ['B2222222'], [], shed, NOW)
  inventory.removeItems(data, ['C2222222'], NOW)
  inventory.editItem(data, 'D2222222', { notes: 'Bent' }, NOW)
  // One picture is missing, as it would be if the phone had lost it.
  const files = { 'photos/0011223344556677.jpg': 'one', 'photos/thumbnails/0011223344556677.jpg': 'small one', 'photos/8899aabbccddeeff.jpg': 'two' }
  const made = await makeBackup(data, async (name) => files[name] && new TextEncoder().encode(files[name]).buffer, NOW)
  const bytes = Buffer.from(await made.arrayBuffer())
  const sample = new URL('../../shared/src/jvmTest/resources/backup-format-1-web.zip', import.meta.url)
  if (process.env.WRITE) await (await import('node:fs/promises')).writeFile(sample, bytes)
  assert.ok(bytes.equals(await readFile(sample)))
})

test('refuses anything that is damaged, cut short or not a backup', async () => {
  const good = new Uint8Array(await (await fromPhone()).arrayBuffer())
  const refused = (bytes) => assert.rejects(checkBackup(new Blob([bytes])), UnusableBackup)
  await refused(new Uint8Array())
  await refused(good.subarray(0, good.length - 1))
  await refused(new TextEncoder().encode('box_code,box_name'))
  // Every byte that holds content, a few at a time. The ZIP's own dates and version numbers don't matter.
  const text = Buffer.from(good).toString('latin1')
  const from = text.indexOf('{"format"')
  for (let at = from; at < from + 5442; at += 97) {
    const bad = good.slice()
    bad[at] ^= 1
    await refused(bad)
  }
})

test('refuses a backup from a newer app instead of dropping what it doesn’t know', async () => {
  const { data } = await checkBackup(await fromPhone())
  const none = async () => undefined
  await assert.rejects(makeBackup({ ...data, loans: [] }, none, NOW), /newer version/)
  await assert.rejects(makeBackup({ ...data, boxes: [{ ...data.boxes[0], colour: 'red' }] }, none, NOW), /newer version/)
})
