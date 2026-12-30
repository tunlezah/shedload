// Uses the app as a person would, at the size of an iPhone. BROWSER=webkit runs it in Safari's engine,
// which GitHub Actions does. SCREENS=folder saves pictures of the pages.
import assert from 'node:assert/strict'
import { mkdtemp, rm, writeFile } from 'node:fs/promises'
import { createRequire } from 'node:module'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { csv } from './help.js'
import { serve } from './serve.js'

const playwright = createRequire(import.meta.url)('playwright')
const engine = process.env.BROWSER ?? 'chromium'
const inEngine = (name) => engine === name
const file = (path) => fileURLToPath(new URL(`../../${path}`, import.meta.url))
const N1 = file('androidApp/src/androidTest/assets/n1.png')
const BOTH = file('androidApp/src/androidTest/assets/n1-and-upside-down-n2.png')

const folder = await mkdtemp(join(tmpdir(), 'shedload-'))
const server = await serve()
const address = `http://localhost:${server.address().port}/`
const { defaultBrowserType, ...phone } = playwright.devices['iPhone 15']
const problems = []
let context, page

async function launch(more = {}) {
  context = await playwright[engine].launchPersistentContext(join(folder, 'profile'), { ...phone, acceptDownloads: true, ...more })
  page = context.pages()[0] ?? await context.newPage()
  page.setDefaultTimeout(15_000)
  page.on('pageerror', (e) => problems.push(`${e}`))
  page.on('console', (m) => { if (m.type() === 'error') problems.push(m.text()) })
  await page.goto(address)
}

/** A camera that shows a picture. Only Chromium can pretend to have one. */
async function fakeCamera(picture) {
  const browser = await playwright.chromium.launch()
  const drawing = await browser.newPage()
  const { readFile } = await import('node:fs/promises')
  const source = `data:image/png;base64,${(await readFile(picture)).toString('base64')}`
  await drawing.setContent(`<img src="${source}">`)
  const grey = await drawing.evaluate(async () => {
    const image = document.querySelector('img')
    await image.decode()
    const canvas = new OffscreenCanvas(1280, 720)
    const c = canvas.getContext('2d')
    c.fillStyle = '#999'
    c.fillRect(0, 0, 1280, 720)
    c.drawImage(image, 400, 120, 480, 480)
    return Array.from(c.getImageData(0, 0, 1280, 720).data.filter((_, i) => i % 4 === 0))
  })
  await browser.close()
  const path = join(folder, 'camera.y4m')
  const frame = Buffer.concat([Buffer.from('FRAME\n'), Buffer.from(grey), Buffer.alloc(1280 * 720 / 2, 128)])
  await writeFile(path, Buffer.concat([Buffer.from('YUV4MPEG2 W1280 H720 F10:1 Ip A1:1 C420jpeg\n'), frame, frame]))
  return path
}

const tap = (name) => page.getByRole('button', { name, exact: true }).click()
const sees = (text) => page.getByText(text).locator('visible=true').first().waitFor()
const choose = (label, path) => page.locator('label', { hasText: label }).locator('visible=true').locator('input').setInputFiles(path)
const type = (label, text) => page.getByLabel(label, { exact: true }).locator('visible=true').fill(text)
let screens = 0
const picture = async (name) => {
  if (process.env.SCREENS) await page.screenshot({ path: join(process.env.SCREENS, `${++screens}-${name}.png`) })
}
const step = (text) => console.log(`- ${text}`)

try {
  await launch()

  step('make a place, and a box in it from a photo of its sticker')
  await sees('Scan the sticker on a box')
  await picture('empty')
  await tap('Add a place')
  await type('Name', 'Right side shed')
  await tap('Make this place')
  await page.getByRole('heading', { name: 'Right side shed' }).waitFor()
  await tap('Back')
  await tap('Scan a box')
  await choose('Use a photo', N1)
  await sees('New box')
  await type('Name', 'Drill gear')
  await type('Where exactly, and notes', 'Top shelf, left')
  await tap('Kept in')
  await picture('kept-in')
  await tap(/Place Right side shed/)
  await sees('Right side shed')
  await choose('Add photos', BOTH)
  await page.locator('img.photo').waitFor()
  await picture('new-box')
  await tap('Make this box')
  await sees('In Right side shed')

  step('add items, edit one, and find it')
  for (const name of ['Hammer drill', 'Masonry bits']) {
    await page.getByLabel('Add an item').fill(name)
    await page.keyboard.press('Enter')
    await sees(name)
  }
  await tap(/^Masonry bits/)
  await tap('Edit')
  await type('Quantity', '3')
  await page.getByLabel('Unit').selectOption('pack')
  await type('Search words', 'concrete')
  await picture('edit-item')
  await tap('Save')
  await sees('3 packs')
  await picture('item')
  await tap('Back')
  await picture('box')
  await tap('Back')
  await tap('Find an item')
  await page.getByLabel('What are you looking for?').fill('concrete')
  await sees('In Drill gear in Right side shed')
  await sees('Top shelf, left')
  await picture('find')
  await tap('Back')

  step('two stickers in one photo wait for a tap')
  await tap('Scan a box')
  await choose('Use a photo', BOTH)
  await sees('N2, not used yet')
  await sees('Drill gear')
  await tap('Back')

  step('import an inventory file')
  await tap('Import a file')
  const list = join(folder, 'list.csv')
  await writeFile(list, csv('Q2,Left box,Right side shed,C2222222,"Belts, 120 grit",2,pack,Tool accessories,Irwin,75 mm,sandpaper,,medium'))
  await choose('Choose a file', list)
  await sees('Left box, in Right side shed')
  await picture('import')
  await tap('Import')
  await sees('1 box and 1 item added.')

  step('leaving a form asks first')
  await tap('Add a place')
  await type('Name', 'Oops')
  page.once('dialog', (dialog) => dialog.dismiss())
  await tap('Back')
  assert.equal(await page.getByLabel('Name', { exact: true }).inputValue(), 'Oops')
  page.once('dialog', (dialog) => dialog.accept())
  await tap('Back')
  await sees('Scan a box')

  step('everything is still there after closing the app, and with no signal')
  await page.evaluate(() => navigator.serviceWorker.ready)
  await context.close()
  await launch()
  await sees('Drill gear')
  await picture('home')
  if (inEngine('chromium')) {
    await page.evaluate(() => navigator.serviceWorker.controller || new Promise((r) => { navigator.serviceWorker.oncontrollerchange = r }))
    await context.setOffline(true)
    await page.reload()
    await sees('Drill gear')
    await context.setOffline(false)
  }

  step('save a backup')
  await page.evaluate(() => { delete Navigator.prototype.canShare })
  await sees('Nothing is backed up yet')
  await tap('Back up')
  await tap('Make a backup')
  await sees('The backup is ready')
  await picture('backup')
  const [download] = await Promise.all([page.waitForEvent('download'), tap('Save the backup')])
  const backup = join(folder, download.suggestedFilename())
  await download.saveAs(backup)
  assert.match(backup, /shedload-\d{4}-\d\d-\d\d-\d\d-\d\d\.zip$/)
  await tap('Back')
  assert.equal(await page.getByText('Nothing is backed up yet').count(), 0)

  step('remove, undo, move and delete')
  await tap(/Q2 Left box/)
  await tap('Select')
  await tap(/^Belts/)
  await tap('Remove')
  await sees('Nothing listed yet')
  await tap('Undo')
  await sees('Belts, 120 grit')
  await tap('Select')
  await tap(/^Belts/)
  await tap('Move 1 item')
  await tap('Scan it instead')
  await choose('Use a photo', N1)
  await sees('Moved to Drill gear')
  await tap('Edit')
  await tap('Delete this box')
  await tap('Delete')
  await sees('Scan a box')
  assert.equal(await page.getByRole('button', { name: /Left box/ }).count(), 0)

  step('restore the backup, then put back what it replaced')
  await tap('Back up or restore')
  await choose('Restore a backup', list)
  await sees('This isn’t a complete Shedload backup')
  await choose('Restore a backup', backup)
  await sees('3 boxes and 3 items, 1 photo')
  await tap('Restore this backup')
  await tap('Replace')
  await sees('Here now: 3 boxes and 3 items, 1 photo')
  await tap('Put back')
  await tap('Replace')
  await sees('Here now: 2 boxes and 3 items, 1 photo')
  await tap('Back')
  await tap(/N1 Drill gear/)
  await sees('Belts, 120 grit')
  await page.waitForFunction(() => [...document.querySelectorAll('img.photo')].some((i) => i.naturalWidth > 0))
  await page.getByRole('button', { name: 'Photo 1' }).click()
  await page.waitForFunction(() => document.querySelector('img.full')?.naturalWidth === 900)
  await context.close()

  step('a tab on an iPhone asks to be added to the Home Screen')
  await launch()
  // What Safari says in a tab on an iPhone. WebKit on a computer says that it has no touch screen.
  await page.addInitScript(() => Object.defineProperties(navigator, {
    standalone: { get: () => false }, maxTouchPoints: { get: () => 5 },
  }))
  await page.reload()
  await sees('Add Shedload to your Home Screen first')
  await picture('add-to-home-screen')
  await tap('Use it in this tab anyway')
  await sees('Drill gear')
  await context.close()

  if (inEngine('chromium')) {
    step('the live camera opens the box by itself')
    const camera = await fakeCamera(N1)
    await launch({
      permissions: ['camera'],
      args: ['--use-fake-device-for-media-stream', '--use-fake-ui-for-media-stream', `--use-file-for-fake-video-capture=${camera}`],
    })
    await tap('Scan a box')
    await page.getByRole('heading', { name: 'Drill gear' }).waitFor()
    await tap('Scan another box')
    // It is still in view, so it waits for a tap.
    await tap(/N1 Drill gear/)
    await page.getByRole('heading', { name: 'Drill gear' }).waitFor()
    await context.close()
  }

  // Taking a picture adds a style sheet, which the app's own rules refuse. WebKit reports each one.
  const refused = problems.filter((text) => text.startsWith('Refused to apply a stylesheet'))
  assert.ok(refused.length <= screens, `${refused.length} style sheets were refused`)
  // The refused file, and a computer without a camera, are reported on purpose.
  assert.deepEqual(problems.filter((text) => !/not a ZIP file|complete Shedload backup|Refused to apply a stylesheet|device not found|no camera/.test(text)), [])
  console.log(`Passed in ${engine}.`)
} catch (e) {
  console.error(problems)
  if (process.env.SCREENS) await page.screenshot({ path: join(process.env.SCREENS, 'failed.png') }).catch(() => {})
  throw e
} finally {
  await context?.close().catch(() => {})
  server.close()
  await rm(folder, { recursive: true, force: true })
}
