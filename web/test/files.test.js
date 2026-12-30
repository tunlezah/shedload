import assert from 'node:assert/strict'
import { readFile, readdir } from 'node:fs/promises'
import { test } from 'node:test'

const web = new URL('../', import.meta.url)

test('every file of the app is kept for use with no signal', async () => {
  const worker = (await readFile(new URL('sw.js', web))).toString()
  const kept = [...worker.match(/const FILES = \[(.*?)\]/s)[1].matchAll(/'([^']+)'/g)].map(([, file]) => file)
  const all = (await readdir(web, { recursive: true, withFileTypes: true }))
    .filter((entry) => entry.isFile())
    .map((entry) => `${entry.parentPath}/${entry.name}`.replaceAll('//', '/').slice(web.pathname.length))
    .filter((file) => !/^(test|node_modules)\/|^package|^sw\.js$|LICENSE$/.test(file))
  assert.deepEqual(kept.map((file) => (file === './' ? 'index.html' : file)).sort(), all.sort())
})
