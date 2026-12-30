// Keeps everything in the browser's own database, IndexedDB. Each change happens completely or not at
// all, and is checked before it is saved.

import { TIME_IN_BIN, empty, emptyOldBin, problem } from './inventory.js'
import { checkBackup, filesOf, makeBackup } from './backup.js'
import { toHex } from './sticker.js'

const NAME = 'shedload'
const TABLES = ['boxes', 'stickers', 'items', 'photos', 'history']
const KEY = { boxes: 'id', stickers: 'stickerId', items: 'id', photos: 'id', history: 'id' }
const DAY = 24 * 60 * 60 * 1000

const asked = (request) => new Promise((resolve, reject) => {
  request.onsuccess = () => resolve(request.result)
  request.onerror = () => reject(request.error)
})

const finished = (tx) => new Promise((resolve, reject) => {
  tx.oncomplete = () => resolve()
  tx.onabort = () => reject(tx.error ?? new Error('not saved'))
})

export class Store {
  data = empty()
  /** { lastSaved, lastChange }, in milliseconds since 1970. Either can be missing. */
  facts = {}
  /** What restores have replaced, newest first: { at, data }. */
  kept = []
  onChange = () => {}
  #db = null
  #queue = Promise.resolve()
  #others = 'BroadcastChannel' in globalThis ? new BroadcastChannel(NAME) : null

  constructor(clock = Date.now) {
    this.clock = clock
    // Another tab saved something.
    if (this.#others) this.#others.onmessage = () => this.load()
  }

  async #open() {
    if (this.#db) return this.#db
    const request = indexedDB.open(NAME, 1)
    request.onupgradeneeded = () => {
      // Never delete a table here. A new version adds to what is there.
      const db = request.result
      // Rows as they are in a backup, wrapped with their place in the list: { key, seq, row }.
      for (const table of TABLES) db.createObjectStore(table, { keyPath: 'key' })
      // Pictures: { name, content, at }.
      db.createObjectStore('files', { keyPath: 'name' }).createIndex('at', 'at')
      db.createObjectStore('kept', { keyPath: 'at' })
      db.createObjectStore('facts')
    }
    const db = await asked(request)
    // iOS can close the database while the app is in the background.
    db.onclose = () => { this.#db = null }
    db.onversionchange = () => { db.close(); this.#db = null }
    this.#db = db
    return db
  }

  async #transaction(stores, mode) {
    // "strict" means that once it is saved, a flat battery can't undo it.
    const begin = async () => (await this.#open()).transaction(stores, mode, { durability: 'strict' })
    try {
      return await begin()
    } catch {
      this.#db = null
      return begin()
    }
  }

  /** One at a time, in the order they were asked for. */
  #inTurn(work) {
    const result = this.#queue.then(work)
    this.#queue = result.catch(() => {})
    return result
  }

  load() {
    return this.#inTurn(async () => {
      const tx = await this.#transaction([...TABLES, 'kept', 'facts'], 'readonly')
      const [rows, kept, lastSaved, lastChange] = await Promise.all([
        readRows(tx), asked(tx.objectStore('kept').getAll()),
        asked(tx.objectStore('facts').get('lastSaved')), asked(tx.objectStore('facts').get('lastChange')),
      ])
      this.data = rows.data
      this.kept = kept.reverse()
      this.facts = { lastSaved, lastChange }
      this.onChange()
    })
  }

  /**
   * Runs `work(data, now)` on a copy of everything, checks the result and saves what is different.
   * If anything goes wrong, nothing has changed and this throws.
   *
   * @param files pictures to save with it: [{ name, content }]
   * @param counts false for a change that needs no new backup, such as opening a box
   */
  change(work, { files = [], counts = true, replaces = false } = {}) {
    return this.#inTurn(async () => {
      const now = this.clock()
      const tx = await this.#transaction([...TABLES, 'files', 'kept', 'facts'], 'readwrite')
      const done = finished(tx)
      // `done` is what gets reported. This only stops a second report of the same failure.
      done.catch(() => {})
      let result, data, kept
      const facts = { ...this.facts }
      try {
        const before = await readRows(tx)
        kept = await asked(tx.objectStore('kept').getAll())
        data = structuredClone(before.data)
        result = work(data, now)
        const wrong = problem(data)
        if (wrong) throw new Error(wrong)

        if (replaces && before.data.boxes.length) {
          const at = Math.max(now, ...kept.map((k) => k.at + 1))
          kept.push({ at, data: before.data })
          tx.objectStore('kept').put(kept.at(-1))
        }
        for (const { name, content } of files) tx.objectStore('files').put({ name, content, at: now })
        writeRows(tx, before, data)
        const inUse = new Set([data, ...kept.map((k) => k.data)].flatMap((d) => d.photos.map((p) => p.fileName)))
        for (const { fileName } of before.data.photos) {
          if (!inUse.has(fileName)) for (const name of filesOf(fileName)) tx.objectStore('files').delete(name)
        }
        if (counts) {
          facts.lastChange = now
          tx.objectStore('facts').put(now, 'lastChange')
        }
      } catch (e) {
        try { tx.abort() } catch { /* It has stopped by itself. */ }
        throw e
      }
      await done
      this.data = data
      this.kept = kept.reverse()
      this.facts = facts
      this.#others?.postMessage('changed')
      this.onChange()
      return result
    })
  }

  // Pictures

  async readFile(name) {
    const tx = await this.#transaction(['files'], 'readonly')
    return (await asked(tx.objectStore('files').get(name)))?.content
  }

  static newFileName = () => `${toHex(crypto.getRandomValues(new Uint8Array(8)))}.jpg`

  // Backups

  /** Whether anything has changed since the last backup. */
  get needsBackup() {
    return this.data.boxes.length > 0 && (this.facts.lastSaved ?? 0) < (this.facts.lastChange ?? 0)
  }

  /** @returns {Promise<{blob: Blob, madeAt: number}>} */
  async makeBackup() {
    // Waits for anything still being saved.
    const { data, madeAt } = await this.#inTurn(async () => ({ data: this.data, madeAt: this.clock() }))
    return { blob: await makeBackup(data, (name) => this.readFile(name), madeAt), madeAt }
  }

  async backupSaved(madeAt) {
    const tx = await this.#transaction(['facts'], 'readwrite')
    tx.objectStore('facts').put(madeAt, 'lastSaved')
    await finished(tx)
    this.facts.lastSaved = madeAt
    this.onChange()
  }

  openBackup = (blob) => checkBackup(blob)

  /**
   * Puts a checked backup in place of everything, and keeps what it replaced for 30 days.
   * The pictures go in first, under new names. Until the last step nothing refers to them.
   */
  async restore(backup) {
    const data = structuredClone(backup.data)
    const added = []
    try {
      for (const photo of data.photos) {
        const from = filesOf(photo.fileName)
        photo.fileName = Store.newFileName()
        const to = filesOf(photo.fileName)
        const contents = [await backup.read(from[0]), await backup.read(from[1])]
        const tx = await this.#transaction(['files'], 'readwrite')
        const done = finished(tx)
        contents.forEach((bytes, i) => {
          if (!bytes) return
          added.push(to[i])
          tx.objectStore('files').put({ name: to[i], content: bytes.slice().buffer, at: this.clock() })
        })
        await done
      }
      await this.#replaceWith(data)
    } catch (e) {
      const tx = await this.#transaction(['files'], 'readwrite')
      for (const name of added) tx.objectStore('files').delete(name)
      throw e
    }
  }

  /** Brings back what was here before the restore at `at`. */
  putBack(at) {
    return this.#replaceWith(structuredClone(this.kept.find((k) => k.at === at).data))
  }

  #replaceWith(data) {
    return this.change((now, time) => {
      for (const table of TABLES) now[table] = data[table]
      // What was in the bin when an old backup was made would otherwise be deleted for good at the next start.
      for (const item of now.items) if (item.removedAt !== null && item.removedAt < time - TIME_IN_BIN) item.removedAt = time
    }, { replaces: true })
  }

  /** Deletes what has been in the bin or kept for 30 days, and pictures left by a restore that was cut short. */
  async tidy() {
    const now = this.clock()
    if (this.data.items.some((i) => i.removedAt !== null && i.removedAt < now - TIME_IN_BIN)) await this.change(emptyOldBin)
    await this.#inTurn(async () => {
      const tx = await this.#transaction([...TABLES, 'files', 'kept'], 'readwrite')
      const done = finished(tx)
      const files = tx.objectStore('files')
      const { data } = await readRows(tx)
      const kept = await asked(tx.objectStore('kept').getAll())
      const old = kept.filter((k) => k.at < now - TIME_IN_BIN)
      for (const { at } of old) tx.objectStore('kept').delete(at)
      this.kept = kept.filter((k) => !old.includes(k)).reverse()
      const inUse = new Set([data, ...this.kept.map((k) => k.data)].flatMap((d) => d.photos.flatMap((p) => filesOf(p.fileName))))
      // A restore in another tab may be in the middle of adding newer ones.
      for (const name of await asked(files.index('at').getAllKeys(IDBKeyRange.upperBound(now - DAY)))) {
        if (!inUse.has(name)) files.delete(name)
      }
      await done
    })
  }
}

/** All the tables, in the order their rows were added. */
async function readRows(tx) {
  const data = {}
  const saved = {}
  await Promise.all(TABLES.map(async (table) => {
    const records = await asked(tx.objectStore(table).getAll())
    records.sort((a, b) => a.seq - b.seq)
    saved[table] = records
    data[table] = records.map((record) => record.row)
  }))
  return { data, saved }
}

/** Saves only the rows that differ. */
function writeRows(tx, before, data) {
  for (const table of TABLES) {
    const store = tx.objectStore(table)
    const old = new Map(before.saved[table].map((record) => [record.key, record]))
    // A row that stays keeps its place, unless the new order differs, as it can after a restore.
    let last = -1
    for (const row of data[table]) {
      const key = row[KEY[table]]
      const record = old.get(key)
      old.delete(key)
      const seq = record && record.seq > last ? record.seq : last + 1
      last = seq
      if (record?.seq !== seq || JSON.stringify(record.row) !== JSON.stringify(row)) store.put({ key, seq, row })
    }
    for (const key of old.keys()) store.delete(key)
  }
}
