import { Store } from './store.js'
import { UnusableBackup } from './backup.js'
import { UnusableFile, planImport, readInventoryFile, runImport } from './import.js'
import * as inventory from './inventory.js'
import { boxTitle } from './inventory.js'
import { LARGEST_QUANTITY, LONGEST_NAME, amount, categories, contents, count, printedCodeFromTyping, units } from './lists.js'
import { ScanDecider } from './decider.js'
import { Camera, scanPhoto } from './camera.js'
import { picture, readPhoto } from './photos.js'
import { filesOf } from './backup.js'
import { ask, button, day, dayAndTime, field, fileButton, h, icon, mainButton, roundButton, say } from './ui.js'

const store = new Store()
let update = null // A new version of the app that is waiting to be used.

const boxes = () => inventory.arrange(store.data)
const boxById = (id) => boxes().find((box) => box.id === id)

/** Runs something that saves. Says so if it failed, because then nothing has changed. */
async function saving(work) {
  try {
    return await work()
  } catch (e) {
    console.error(e)
    say('That couldn’t be saved, so nothing has changed. Is the phone out of space?')
    return undefined
  }
}

const change = (work, options) => saving(async () => ({ result: await store.change(work, options) }))

// Pages. Each is { element, refresh, dirty, shown, hidden }. All but the last stay, hidden, so that
// going back finds them as they were. The address never changes, because iOS can take away the camera
// when it does.

const pages = []
const top = () => pages.at(-1)
let whenBack = null

function show() {
  const area = document.getElementById('pages')
  for (const child of [...area.children]) if (!pages.some((page) => page.element === child)) child.remove()
  for (const page of pages) {
    const isTop = page === top()
    const scroller = page.element.querySelector('.scroll')
    if (!isTop && !page.element.hidden) {
      page.scrolled = scroller?.scrollTop
      page.element.hidden = true
      page.hidden?.()
    }
    if (isTop) {
      const isNew = !page.element.isConnected
      if (isNew) area.append(page.element)
      const wasHidden = isNew || page.element.hidden
      page.element.hidden = false
      page.refresh?.()
      if (scroller && page.scrolled) scroller.scrollTop = page.scrolled
      if (wasHidden) page.shown?.()
    }
  }
}

function leave(page) {
  if (page.element.isConnected && !page.element.hidden) page.hidden?.()
}

function open(page) {
  document.activeElement?.blur()
  pages.push(page)
  history.pushState({ depth: pages.length - 1 }, '')
  show()
}

/** Puts a page in place of the top one, so that going back skips it. */
function swap(page) {
  document.activeElement?.blur()
  leave(pages.pop())
  pages.push(page)
  show()
}

function back(steps = 1) {
  return new Promise((resolve) => {
    whenBack = resolve
    history.go(-steps)
  })
}

addEventListener('popstate', (event) => {
  const depth = event.state?.depth ?? 0
  if (depth > pages.length - 1) return history.back() // Swiped forward, to a page that is gone.
  const asked = whenBack
  whenBack = null
  if (!asked && top().dirty?.() && !confirm('Leave without saving?')) {
    return history.pushState({ depth: pages.length - 1 }, '')
  }
  while (pages.length > depth + 1) leave(pages.pop())
  document.activeElement?.blur()
  show()
  asked?.()
})

store.onChange = () => top()?.refresh?.()

function pageOf({ title, actions, body, bottom }) {
  return h('section', { className: 'page' },
    h('div', { className: 'scroll' },
      h('div', { className: 'top' }, pages.length > 0 && roundButton('back', 'Back', () => history.back()), h('span', { className: 'space' }), actions),
      title && h('h1', {}, title),
      body),
    bottom && h('div', { className: 'bottom' }, bottom))
}

// Parts

const codeTile = (code, className = '') => code && h('span', { className: `code ${className}` }, code)

function boxCard(box, onclick, { showWhere = true, selected } = {}) {
  const holds = box.itemCount || box.boxCount ? contents(box.boxCount, box.itemCount) : 'Nothing listed yet'
  const spot = box.notes.split('\n')[0]
  return h('button', { type: 'button', className: 'card', onclick, 'aria-pressed': selected === undefined ? null : `${selected}` },
    codeTile(box.code) ?? h('span', { className: 'code place' }, 'Place'),
    h('span', { className: 'grow' },
      h('strong', {}, box.title),
      showWhere && box.where && h('span', { className: 'soft' }, box.where),
      spot && h('span', { className: 'soft spot' }, spot),
      h('span', { className: 'soft' }, holds)),
    box.cover && picture(store, filesOf(box.cover)[1], '', 'thumbnail'))
}

const note = (text) => h('p', { className: 'soft' }, text)

/** A row of photos that open when tapped, and a button to add more. */
function photoStrip(owner) {
  const photos = inventory.photosOf(store.data, owner)
  return h('div', { className: 'photos' },
    photos.map((photo, i) => h('button', { type: 'button', 'aria-label': `Photo ${i + 1}`, onclick: () => open(photoPage(photo)) },
      picture(store, filesOf(photo.fileName)[1], '', 'photo'))),
    fileButton('Add photos', (files) => addPhotos(owner, files), { accept: 'image/*', multiple: true, iconName: 'photo' }))
}

/** @returns the photos that could be read */
async function readPhotos(files) {
  const read = []
  for (const file of files) {
    try {
      read.push(await readPhoto(file))
    } catch (e) {
      console.error(e)
      say(`${file.name || 'A photo'} couldn’t be read, so it wasn’t added.`)
    }
  }
  return read
}

async function addPhotos(owner, files) {
  const read = await readPhotos(files)
  if (read.length) await change((data) => inventory.addPhotos(data, owner, read), { files: read.flatMap((photo) => photo.files) })
}

// Home

function homePage() {
  const banners = h('div', { className: 'stack' })
  const list = h('div', { className: 'stack' })
  const bin = roundButton('bin', 'Bin', () => open(binPage()))
  return {
    element: pageOf({
      actions: [
        roundButton('import', 'Import a file', () => open(importPage())),
        roundButton('backup', 'Back up or restore', () => open(backupPage())),
        bin,
      ],
      title: 'Shedload',
      body: [banners, list],
      bottom: [
        h('div', { className: 'row' }, button('Type a code', typeCode), button('Add a place', () => open(newBoxPage({})))),
        button('Find an item', () => open(findPage()), { iconName: 'search' }),
        mainButton('Scan a box', () => open(scanPage()), { iconName: 'scan' }),
      ],
    }),
    refresh() {
      bin.hidden = !inventory.inBin(store.data).length
      banners.replaceChildren(...[updateBanner(), backupBanner()].filter(Boolean))
      const all = boxes()
      list.replaceChildren(...(all.length
        ? all.map((box) => boxCard(box, () => openBox(box.id)))
        : [h('p', { className: 'large soft' }, 'Scan the sticker on a box to start filling it. A shed or shelf doesn’t need one: add it as a place.'),
          note('Have an inventory file or a backup from another phone? Use the arrows at the top.')]))
    },
  }
}

const banner = (text, action, onclick) => h('div', { className: 'banner' }, h('p', {}, text), button(action, onclick, { className: 'plain' }))

function backupBanner() {
  if (!store.needsBackup) return null
  const { lastSaved } = store.facts
  return banner(
    lastSaved ? `Changes since ${day(lastSaved)} aren’t backed up.` : 'Nothing is backed up yet. If this phone is lost, so is your list.',
    'Back up', () => open(backupPage()))
}

const updateBanner = () => update && banner('A new version of Shedload is ready.', 'Use it', () => update.postMessage('use the new version'))

// Finding a box by its sticker or code

async function typeCode() {
  const code = await askCode('Type the code on the sticker', 'Open')
  if (code) await openCode(code, null, {})
}

function askCode(title, confirm) {
  const { element, input } = field('Code', '', { hint: 'Such as Q2', autocapitalize: 'characters', maxLength: 20 })
  const wrong = h('p', { className: 'wrong' })
  return ask({
    title, confirm, body: [element, wrong],
    read() {
      const code = printedCodeFromTyping(input.value)
      if (!code) wrong.textContent = 'A code has only letters, numbers and dashes, up to 12 of them.'
      return code
    },
  })
}

/**
 * Opens the box that a code or sticker belongs to, or the form for a new one.
 *
 * @param onBox what to do with the box, if not to open it
 * @param replacing whether this takes the place of the page that is showing
 */
async function openCode(code, sticker, { onBox, replacing = false }) {
  const linked = sticker && store.data.stickers.some((s) => s.stickerId === sticker.id)
  if (sticker && !linked && !code) {
    code = await askCode('Which code is printed on this sticker?', 'Next')
    if (!code) return false
  }
  // On a copy first: only a sticker that gets linked to its box is worth saving.
  let result = inventory.find(structuredClone(store.data), code, sticker)
  if (result.found && sticker && !linked) result = (await change((data) => inventory.find(data, code, sticker)))?.result ?? {}
  if (result.taken) {
    say(`${boxById(result.taken).title} already has another sticker with the code ${code}.`)
    return false
  }
  if (result.found) {
    if (onBox) await onBox(result.found)
    else await openBox(result.found, replacing)
  } else if (result.isNew) {
    const page = newBoxPage({ code, sticker, onBox })
    if (replacing) swap(page)
    else open(page)
  }
  return true
}

function openBox(id, replacing = false) {
  const page = boxPage(id)
  if (replacing) swap(page)
  else open(page)
  // Puts it at the top of the list. No matter if that fails.
  return store.change((data, now) => inventory.openedBox(data, id, now), { counts: false }).catch(console.error)
}

/**
 * @param holding a box that is in view already, and shouldn't open by itself
 * @param onBox what to do with the box, if not to open it
 */
function scanPage({ title = 'Point at a sticker', holding = null, onBox } = {}) {
  const video = h('video', { muted: true, playsInline: true, autoplay: true })
  video.setAttribute('playsinline', '')
  const choices = h('div', { className: 'stack' })
  const status = h('p', { className: 'large' }, title)
  const light = roundButton('light', 'Light', () => {
    lit = !lit
    camera.light(lit)?.catch(() => { light.hidden = true })
  }, { hidden: true })
  const heldSticker = store.data.stickers.find((s) => s.boxId === holding)?.stickerId ?? null
  let decider = new ScanDecider(heldSticker)
  let lit = false
  let busy = false
  let shownChoices = ''

  async function choose(sticker) {
    if (busy) return
    busy = true
    camera.stop()
    const done = await openCode(sticker.printedCode, sticker, { onBox, replacing: true })
    busy = false
    if (!done && top() === page) start(sticker.id)
  }

  function start(held) {
    decider = new ScanDecider(held)
    status.textContent = title
    camera.start().then(() => { light.hidden = !camera.canLight })
  }

  function offer(stickers) {
    const key = stickers.map((s) => s.id).join()
    if (key === shownChoices) return
    shownChoices = key
    choices.replaceChildren(...stickers.map((sticker) => {
      const link = store.data.stickers.find((s) => s.stickerId === sticker.id)
      const box = link && boxById(link.boxId)
      return box ? boxCard(box, () => choose(sticker))
        : button(sticker.printedCode ? `${sticker.printedCode}, not used yet` : 'A sticker that isn’t used yet', () => choose(sticker))
    }))
  }

  const camera = new Camera(video, (stickers) => {
    const { choices: several, open: only } = decider.onFrame(stickers, performance.now())
    offer(several)
    if (only) choose(only)
  }, (error) => {
    console.error(error)
    status.textContent = error.name === 'NotAllowedError'
      ? 'Shedload isn’t allowed to use the camera. Go back and try again to be asked once more, or take a photo of the sticker instead.'
      : 'The camera didn’t start. Take a photo of the sticker instead.'
  })

  // The camera goes dark in the background, and doesn't always come back by itself.
  const visibility = () => {
    if (document.hidden) camera.stop()
    else if (top() === page && !busy) start(heldSticker)
  }

  const page = {
    element: h('section', { className: 'page scan' },
      video,
      h('div', { className: 'top' }, roundButton('back', 'Back', () => history.back()), h('span', { className: 'space' }), light),
      h('div', { className: 'bottom' }, status, choices, h('div', { className: 'row' },
        button('Type the code', async () => {
          const code = await askCode('Type the code on the sticker', 'Next')
          if (code) {
            camera.stop()
            await openCode(code, null, { onBox, replacing: true })
          }
        }),
        fileButton('Use a photo', async ([file]) => {
          camera.stop()
          status.textContent = 'Looking for a sticker…'
          const found = await scanPhoto(file).catch(() => [])
          if (found.length === 1) return choose(found[0])
          status.textContent = found.length ? 'Which one?' : 'There’s no sticker to read in that photo. Try closer, in better light.'
          offer(found)
        }, { accept: 'image/*' })))),
    shown() {
      document.addEventListener('visibilitychange', visibility)
      start(heldSticker)
    },
    hidden() {
      document.removeEventListener('visibilitychange', visibility)
      camera.stop()
    },
  }
  return page
}

// Choosing a box

/**
 * @param without IDs of boxes that can't be chosen
 * @param onChoose gets { id }, { newPlace } or null
 */
function choosePage({ title, without = new Set(), nothing, onChoose }) {
  const list = h('div', { className: 'stack' })
  const { element, input } = field('Name or code, or a new place', '', { maxLength: LONGEST_NAME })
  const choose = async (choice) => {
    await back()
    await onChoose(choice)
  }
  const page = {
    element: pageOf({
      title, body: list,
      bottom: [element, mainButton('Scan it instead', () => open(scanPage({
        title: 'Point at the box’s sticker',
        async onBox(id) {
          if (without.has(id)) return say('A box can’t go inside itself.'), back()
          await back(2)
          await onChoose({ id })
        },
      })), { iconName: 'scan' })],
    }),
    refresh() {
      const typed = input.value.trim().toLowerCase()
      const fitting = boxes().filter((box) => !without.has(box.id) && `${box.path} ${box.code ?? ''}`.toLowerCase().includes(typed))
      list.replaceChildren(...[
        typed && button(`Make “${input.value.trim()}” a new place`, () => choose({ newPlace: input.value.trim() }), { iconName: 'add' }),
        !typed && nothing && button(nothing, () => choose(null)),
        ...fitting.map((box) => boxCard(box, () => choose({ id: box.id }))),
      ].filter(Boolean))
    },
  }
  input.addEventListener('input', page.refresh)
  return page
}

/** The box itself and everything inside it, which it can't be put into. */
const withInside = (id) => new Set([id, ...boxes().filter((box) => box.inside.some((outer) => outer.id === id)).map((box) => box.id)])

function moveThings(items, boxIds, title) {
  const without = new Set(boxIds.flatMap((id) => [...withInside(id)]))
  open(choosePage({
    title, without,
    async onChoose(choice) {
      const moved = await change((data, now) => {
        const to = choice.id ?? inventory.createBox(data, { name: choice.newPlace }, now)
        return { why: inventory.move(data, items, boxIds, to, now), to }
      })
      if (moved) say(moved.result.why ?? `Moved to ${boxById(moved.result.to).title}.`)
    },
  }))
}

// Making and changing a box

function keptInField(before, without) {
  let keptIn = before
  const describe = () => {
    if (!keptIn) return 'Not in anything'
    return keptIn.newPlace ? `${keptIn.newPlace}, a new place` : boxById(keptIn.id)?.path ?? 'Not in anything'
  }
  const picked = h('span', {}, describe())
  const element = h('div', { className: 'field' }, h('span', { className: 'label' }, 'Kept in'),
    h('button', {
      type: 'button', className: 'pick', 'aria-label': 'Kept in',
      onclick: () => open(choosePage({
        title: 'Kept in', without, nothing: 'Not in anything',
        onChoose(choice) {
          keptIn = choice
          picked.textContent = describe()
        },
      })),
    }, picked))
  return { element, get value() { return keptIn }, get changed() { return JSON.stringify(keptIn) !== JSON.stringify(before) } }
}

const spotField = (value) => field('Where exactly, and notes', value, { hint: 'Such as top shelf, on the left', lines: 2 })

/** A form for a box with a code, or for a place if there is none. */
function newBoxPage({ code = null, sticker = null, onBox }) {
  const name = field('Name', '', { hint: code ? 'Such as Grey toolbox' : 'Such as Right side shed', maxLength: LONGEST_NAME, autocapitalize: 'sentences' })
  const keptIn = keptInField(null, new Set())
  const notes = spotField('')
  const strip = h('div', { className: 'photos' })
  const photos = []
  let saved = false
  const save = mainButton(code ? 'Make this box' : 'Make this place', async () => {
    if (!code && !name.input.value.trim()) return say('A place needs a name.')
    save.disabled = true
    const details = { code, sticker, name: name.input.value, keptIn: keptIn.value, notes: notes.input.value, photos }
    const made = await change((data, now) => inventory.createBox(data, details, now), { files: photos.flatMap((photo) => photo.files) })
    save.disabled = false
    if (!made) return
    if (made.result === null) return say(`There’s already a box ${code}.`)
    saved = true
    if (onBox) await onBox(made.result)
    else await openBox(made.result, true)
  })
  return {
    element: pageOf({
      title: code ? 'New box' : 'New place',
      body: [codeTile(code, 'big'), name.element, keptIn.element, notes.element, strip,
        fileButton('Add photos', async (files) => {
          for (const photo of await readPhotos(files)) {
            photos.push(photo)
            const url = URL.createObjectURL(new Blob([photo.files[1].content]))
            strip.append(h('img', { className: 'photo', alt: '', src: url, onload: () => URL.revokeObjectURL(url) }))
          }
        }, { accept: 'image/*', multiple: true, iconName: 'photo' })],
      bottom: save,
    }),
    dirty: () => !saved && Boolean(name.input.value || notes.input.value || photos.length || keptIn.changed),
  }
}

function editBoxPage(id) {
  const box = boxById(id)
  const name = field('Name', box.name, { maxLength: LONGEST_NAME, autocapitalize: 'sentences' })
  const keptIn = keptInField(box.parentId === null ? null : { id: box.parentId }, withInside(id))
  const notes = spotField(box.notes)
  let saved = false
  return {
    element: pageOf({
      title: box.code ? 'Edit box' : 'Edit place',
      body: [codeTile(box.code, 'big'), name.element, keptIn.element, notes.element,
        box.canDelete
          ? button(box.code ? 'Delete this box' : 'Delete this place', async () => {
            const sure = await ask({
              title: `Delete ${box.title}?`,
              body: note(`Its photos go too.${box.code ? ' You can use the sticker again for a new box.' : ''}`),
              confirm: 'Delete', dismiss: 'Keep it',
            })
            const gone = sure && await change((data) => inventory.deleteBox(data, id))
            if (!gone) return
            if (!gone.result) return say('It isn’t empty any more, so it wasn’t deleted.')
            saved = true
            await back(2)
          }, { className: 'plain' })
          : note('It can be deleted once nothing is in it, not even in the bin.')],
      bottom: mainButton('Save', async () => {
        if (!box.code && !name.input.value.trim()) return say('A place needs a name.')
        const details = { name: name.input.value, keptIn: keptIn.value, notes: notes.input.value }
        if (!await change((data, now) => inventory.updateBox(data, id, details, now))) return
        saved = true
        await back()
      }),
    }),
    dirty: () => !saved && (name.input.value !== box.name || notes.input.value !== box.notes || keptIn.changed),
  }
}

// A box

function boxPage(id) {
  const content = h('div', { className: 'stack' })
  const input = h('input', { 'aria-label': 'Add an item', placeholder: 'Add an item', maxLength: LONGEST_NAME, autocomplete: 'off', enterKeyHint: 'done', autocapitalize: 'sentences' })
  const adding = h('form', {
    className: 'row',
    async onsubmit(event) {
      event.preventDefault()
      const name = input.value
      if (!name.trim()) return
      // The keyboard stays open for the next one.
      input.value = ''
      if (!await change((data, now) => inventory.addItem(data, id, name, now))) input.value ||= name
    },
  }, input, h('button', { type: 'submit', className: 'round main', 'aria-label': 'Add the item' }, icon('add')),
  roundButton('scan', 'Scan another box', () => open(scanPage({ holding: id }))))
  const picking = h('div', { className: 'stack' })
  let picked = null // The IDs of what is ticked, or null while nothing is being picked.
  let shownPhotos = null
  let strip = null

  const toggle = (key) => {
    if (picked.has(key)) picked.delete(key)
    else picked.add(key)
    page.refresh()
  }
  const stopPicking = () => {
    picked = null
    page.refresh()
  }

  const page = {
    element: pageOf({
      actions: roundButton('edit', 'Edit', () => open(editBoxPage(id))), body: content, bottom: [adding, picking],
    }),
    refresh() {
      const all = boxes()
      const box = all.find((b) => b.id === id)
      if (!box) return content.replaceChildren(note('This box has been deleted.'))
      const inner = all.filter((b) => b.parentId === id)
      const items = inventory.itemsIn(store.data, id)
      // Loading the photos again would make them flicker.
      const photoKey = JSON.stringify(inventory.photosOf(store.data, { boxId: id }))
      if (photoKey !== shownPhotos) strip = photoStrip({ boxId: id })
      shownPhotos = photoKey

      const [outer] = box.inside
      content.replaceChildren(...[
        strip,
        h('div', { className: 'title' }, codeTile(box.code), h('h1', {}, box.title)),
        outer && button(box.where, () => openBox(outer.id), { className: 'plain where' }),
        box.notes && h('p', { className: 'notes' }, box.notes),
        button('Put a box in here', () => open(choosePage({
          title: `Put in ${box.title}`, without: new Set([id, ...box.inside.map((b) => b.id), ...inner.map((b) => b.id)]),
          async onChoose(choice) {
            const done = await change((data, now) => {
              const moving = choice.id ?? inventory.createBox(data, { name: choice.newPlace, keptIn: { id } }, now)
              if (choice.id) return inventory.move(data, [], [moving], id, now)
              return null
            })
            if (done?.result) say(done.result)
          },
        }))),
        h('div', { className: 'heading' },
          h('h2', {}, inner.length || items.length ? contents(inner.length, items.length) : 'Nothing listed yet'),
          (inner.length > 0 || items.length > 0) && button(picked ? 'Cancel' : 'Select', () => {
            picked = picked ? null : new Set()
            page.refresh()
          }, { className: 'plain' })),
        ...inner.map((b) => boxCard(b, () => (picked ? toggle(b.id) : openBox(b.id)), { showWhere: false, selected: picked?.has(b.id) })),
        h('div', { className: 'lines' }, items.map((item) => itemLine(item, () => (picked ? toggle(item.id) : open(itemPage(item.id))), picked?.has(item.id)))),
      ].filter(Boolean))

      adding.hidden = Boolean(picked)
      const pickedItems = items.map((i) => i.id).filter((key) => picked?.has(key))
      const pickedBoxes = inner.map((b) => b.id).filter((key) => picked?.has(key))
      const any = pickedItems.length + pickedBoxes.length > 0
      picking.replaceChildren(...(picked ? [
        // Only items go to the bin. A box is deleted from its own page, once it is empty.
        !pickedBoxes.length && button('Remove', async () => {
          stopPicking()
          await remove(pickedItems)
        }, { disabled: !any }),
        mainButton(any ? `Move ${contents(pickedBoxes.length, pickedItems.length)}` : 'Move', () => {
          stopPicking()
          moveThings(pickedItems, pickedBoxes, 'Move to')
        }, { disabled: !any }),
      ].filter(Boolean) : []))
    },
  }
  return page
}

function itemLine(item, onclick, selected) {
  const [photo] = inventory.photosOf(store.data, { itemId: item.id })
  const details = [item.brandModel, item.sizeSpec].filter(Boolean).join(', ')
  return h('button', { type: 'button', className: 'line', onclick, 'aria-pressed': selected === undefined ? null : `${selected}` },
    photo && picture(store, filesOf(photo.fileName)[1], '', 'thumbnail'),
    h('span', { className: 'grow' }, h('strong', {}, item.name), details && h('span', { className: 'soft' }, details)),
    h('span', {}, amount(item.quantity, item.unit)))
}

async function remove(ids) {
  if (!await change((data, now) => inventory.removeItems(data, ids, now))) return false
  say(`${count(ids.length, 'item')} moved to the bin, for 30 days.`, {
    text: 'Undo', run: () => change((data, now) => inventory.restoreItems(data, ids, now)),
  })
  return true
}

// An item

const HAPPENED = {
  Added: (from, to) => `Added to ${to}`,
  Moved: (from, to) => `Moved from ${from} to ${to}`,
  Edited: () => 'Edited',
  Removed: (from) => `Removed from ${from}`,
  Restored: (from, to) => `Restored to ${to}`,
  MovedByFile: (from, to) => `Moved from ${from} to ${to} by an import`,
  EditedByFile: () => 'Updated by an import',
}

function itemPage(id) {
  const content = h('div', { className: 'stack' })
  return {
    element: pageOf({
      actions: roundButton('edit', 'Edit', () => open(editItemPage(id))),
      body: content,
      bottom: mainButton('Move to another box', () => moveThings([id], [], 'Move to')),
    }),
    refresh() {
      const { data } = store
      const item = data.items.find((i) => i.id === id && i.removedAt === null)
      if (!item) return content.replaceChildren(note('This item has been removed.'))
      const detail = (label, value) => value && h('div', {}, h('span', { className: 'label' }, label), h('p', { className: 'notes' }, value))
      const named = (boxId) => {
        const box = data.boxes.find((b) => b.id === boxId)
        return box ? box.code ?? box.name : 'a deleted box'
      }
      const box = boxById(item.boxId)
      const past = data.history.filter((entry) => entry.itemId === id).sort((a, b) => b.at - a.at || b.id - a.id)
      content.replaceChildren(...[
        photoStrip({ itemId: id }),
        h('h1', {}, item.name),
        boxCard(box, () => openBox(box.id)),
        item.confidence && note(`Read from a photo, with ${item.confidence} confidence. Editing and saving it marks it as checked.`),
        detail('Quantity', amount(item.quantity, item.unit)),
        detail('Category', item.category),
        detail('Brand and model', item.brandModel),
        detail('Size', item.sizeSpec),
        detail('Search words', item.searchWords),
        detail('Notes', item.notes),
        h('h2', {}, 'History'),
        ...past.map((entry) => h('div', { className: 'row between' },
          h('span', {}, HAPPENED[entry.action](named(entry.fromBoxId), named(entry.toBoxId))), h('span', { className: 'soft' }, day(entry.at)))),
        button('Remove this item', async () => { if (await remove([id])) await back() }, { className: 'plain' }),
      ].filter(Boolean))
    },
  }
}

function editItemPage(id) {
  const item = store.data.items.find((i) => i.id === id)
  const fields = {
    name: field('Name', item.name, { maxLength: LONGEST_NAME, autocapitalize: 'sentences' }),
    quantity: field('Quantity', item.quantity, { type: 'number', inputMode: 'numeric', min: 1, max: LARGEST_QUANTITY, step: 1 }),
    unit: field('Unit', item.unit, { options: units }),
    category: field('Category', item.category, { options: categories }),
    brandModel: field('Brand and model', item.brandModel),
    sizeSpec: field('Size', item.sizeSpec, { hint: 'Size, length, voltage or rating' }),
    searchWords: field('Search words', item.searchWords, { hint: 'Other names for it' }),
    notes: field('Notes', item.notes, { lines: 3 }),
  }
  const read = () => Object.fromEntries(Object.entries(fields).map(([name, { input }]) => [name, input.value]))
  const before = JSON.stringify(read())
  let saved = false
  return {
    element: pageOf({
      title: 'Edit item',
      body: Object.values(fields).map(({ element }) => element),
      bottom: mainButton('Save', async () => {
        const details = { ...read(), quantity: Number(fields.quantity.input.value) }
        if (!details.name.trim()) return say('An item needs a name.')
        if (!Number.isInteger(details.quantity) || details.quantity < 1) return say('The quantity has to be a whole number, 1 or more.')
        if (!await change((data, now) => inventory.editItem(data, id, details, now))) return
        saved = true
        await back()
      }),
    }),
    dirty: () => !saved && JSON.stringify(read()) !== before,
  }
}

// A photo

function photoPage(photo) {
  const { id, boxId } = photo
  return {
    element: pageOf({
      body: picture(store, filesOf(photo.fileName)[0], 'The photo', 'full'),
      bottom: h('div', { className: 'row' },
        button('Delete', async () => {
          if (!await ask({ title: 'Delete this photo?', confirm: 'Delete', dismiss: 'Keep it' })) return
          if (await change((data) => inventory.deletePhoto(data, id))) await back()
        }),
        boxId !== null && button('Show it first', async () => {
          if (await change((data) => inventory.setCover(data, id))) say('This photo now stands for the box.')
        })),
    }),
  }
}

// Finding an item

function findPage() {
  const list = h('div', { className: 'stack' })
  const { element, input } = field('What are you looking for?', '', { type: 'search', enterKeyHint: 'search', maxLength: LONGEST_NAME })
  const page = {
    element: pageOf({ title: 'Find an item', body: list, bottom: element }),
    refresh() {
      const found = inventory.search(store.data, input.value)
      const byId = new Map(boxes().map((box) => [box.id, box]))
      list.replaceChildren(...found.map((item) => {
        const box = byId.get(item.boxId)
        const spot = box.notes.split('\n')[0]
        return h('button', { type: 'button', className: 'card', onclick: () => open(itemPage(item.id)) },
          codeTile(box.code) ?? h('span', { className: 'code place' }, 'Place'),
          h('span', { className: 'grow' }, h('strong', {}, item.name), h('span', { className: 'soft' }, `In ${box.path}`),
            spot && h('span', { className: 'soft spot' }, spot)))
      }))
      if (!found.length) {
        list.replaceChildren(note(!store.data.items.length ? 'No box has any items in it yet.'
          : input.value.trim() ? 'No item has that in its name or search words.' : 'Type part of its name, or one of its search words.'))
      }
    },
    shown: () => { if (!input.value) input.focus() },
  }
  input.addEventListener('input', () => {
    page.refresh()
    page.element.querySelector('.scroll').scrollTop = 0
  })
  return page
}

// The bin

function binPage() {
  const list = h('div', { className: 'stack' })
  return {
    element: pageOf({ title: 'Bin', body: [note('Things stay here for 30 days after they were removed.'), list] }),
    refresh() {
      const items = inventory.inBin(store.data)
      list.replaceChildren(...items.map((item) => h('div', { className: 'card' },
        h('span', { className: 'grow' }, h('strong', {}, item.name),
          h('span', { className: 'soft' }, `From ${boxTitle(store.data.boxes.find((b) => b.id === item.boxId))}, ${day(item.removedAt)}`)),
        button('Put back', () => change((data, now) => inventory.restoreItems(data, [item.id], now))))))
      if (!items.length) list.replaceChildren(note('The bin is empty.'))
    },
  }
}

// Importing

function importPage() {
  const content = h('div', { className: 'stack' })
  const useFile = h('input', { type: 'checkbox', onchange: () => page.refresh() })
  const go = mainButton('Import', async () => {
    go.disabled = true
    const before = store.data
    const done = await change((data, now) => runImport(data, file, useFile.checked, now))
    if (!done) return page.refresh()
    await back()
    const added = [store.data.boxes.length - before.boxes.length, store.data.items.length - before.items.length]
    say(added[0] || added[1] ? `${contents(...added)} added.` : 'Brought up to date.')
  })
  let file = null

  async function read([picked]) {
    file = null
    useFile.checked = false
    page.refresh()
    try {
      file = readInventoryFile(new Uint8Array(await picked.arrayBuffer()))
      page.refresh()
    } catch (e) {
      if (!(e instanceof UnusableFile)) console.error(e)
      content.replaceChildren(note(e instanceof UnusableFile ? e.message : 'That file couldn’t be read.'))
    }
  }

  const page = {
    element: pageOf({
      title: 'Import a file', body: content, bottom: [fileButton('Choose a file', read, { iconName: 'import' }), go],
    }),
    refresh() {
      go.hidden = !file
      if (!file) {
        return content.replaceChildren(note('Choose an inventory file, saved as CSV. You’ll see what is in it before anything changes, and an import never deletes anything.'))
      }
      const plan = planImport(file, store.data)
      const wanted = plan.changes.filter((c) => useFile.checked || !c.disagreement)
      go.disabled = !wanted.length
      content.replaceChildren(...[
        plan.newBoxes.length && h('h2', {}, count(plan.newBoxes.length, 'new box', 'new boxes')),
        ...plan.newBoxes.map(note),
        plan.newItems && h('h2', {}, count(plan.newItems, 'new item')),
        plan.updatedBoxes + plan.updatedItems && h('h2', {}, `${contents(plan.updatedBoxes, plan.updatedItems)} to update`),
        plan.updatedBoxes + plan.updatedItems && note('These haven’t been changed here, so they will follow the file.'),
        !plan.changes.length && note('Everything that can be used from this file is already in the app.'),
        plan.inBin && note(`${count(plan.inBin, 'item')} from the file ${plan.inBin === 1 ? 'is' : 'are'} in the bin, and will stay there.`),
        plan.disagreements.length && h('h2', {}, 'Different here'),
        ...plan.disagreements.map(note),
        plan.disagreements.length && h('label', { className: 'card' }, useFile,
          h('span', { className: 'grow' }, h('strong', {}, 'Use the file for these'), h('span', { className: 'soft' }, 'Otherwise they stay as they are.'))),
        plan.problems.length && h('h2', {}, 'To fix in the file'),
        ...plan.problems.map(note),
        plan.problems.length && note('Everything else can still be imported. Fix these and import the file again to add the rest.'),
      ].filter(Boolean))
    },
  }
  return page
}

// Backups

const summary = (data) => {
  const binned = data.items.filter((i) => i.removedAt !== null).length
  return `${contents(data.boxes.length, data.items.length - binned)}, ${count(data.photos.length, 'photo')}${binned ? `, ${binned} in the bin` : ''}`
}

function backupPage() {
  const content = h('div', { className: 'stack' })
  const bottom = h('div', { className: 'stack' })
  let ready = null // A backup that has been made, but not saved anywhere yet.
  let chosen = null // A backup that has been opened and checked.
  let busy = ''
  let safe = null

  /** Shows what is happening, and stops anything else from being tapped meanwhile. */
  async function during(text, work) {
    busy = text
    page.refresh()
    try {
      return await work()
    } catch (e) {
      console.error(e)
      say(e instanceof UnusableBackup ? e.message : 'That didn’t work, so nothing has changed. Is the phone out of space?')
    } finally {
      busy = ''
      page.refresh()
    }
  }

  const make = () => during('Making a backup and checking it…', async () => {
    const { blob, madeAt } = await store.makeBackup()
    const stamp = new Date(madeAt - new Date(madeAt).getTimezoneOffset() * 60_000).toISOString().slice(0, 16).replace(/[T:]/g, '-')
    ready = { madeAt, file: new File([blob], `shedload-${stamp}.zip`, { type: 'application/zip' }) }
  })

  // Its own tap, because iOS opens the share sheet only straight after one.
  async function save() {
    const { file, madeAt } = ready
    if (navigator.canShare?.({ files: [file] })) {
      try {
        await navigator.share({ files: [file] })
      } catch (e) {
        if (e.name !== 'AbortError') console.error(e)
        return say('The backup hasn’t been saved.')
      }
    } else {
      const url = URL.createObjectURL(file)
      h('a', { href: url, download: file.name }).click()
      setTimeout(() => URL.revokeObjectURL(url), 60_000)
    }
    ready = null
    await saving(() => store.backupSaved(madeAt))
    page.refresh()
    say('To be sure that it arrived, choose it under “Restore a backup”. That shows what is in it before anything changes.')
  }

  const check = ([file]) => during('Checking the file…', async () => { chosen = await store.openBackup(file) })

  const replace = async (text, work) => {
    const now = store.data.boxes.length ? `${summary(store.data)} here now will be replaced. You can put that back for 30 days.` : ''
    if (!await ask({ title: text, body: note(now), confirm: 'Replace' })) return
    await during('Putting it in place…', async () => {
      await work()
      chosen = null
      say('Done. Everything is as it was in that backup.')
    })
  }

  const page = {
    element: pageOf({ title: 'Back up and restore', body: content, bottom }),
    refresh() {
      const { lastSaved } = store.facts
      if (busy) {
        content.replaceChildren(h('p', { className: 'large' }, busy))
        return bottom.replaceChildren()
      }
      if (chosen) {
        const lost = chosen.missing.length
        content.replaceChildren(...[
          h('h2', {}, `Backup from ${dayAndTime(chosen.madeAt)}`), h('p', {}, summary(chosen.data)),
          note('Every byte of it has been checked, and it is complete.'),
          lost > 0 && note('Some photos were already missing when it was made.'),
          ...chosen.data.boxes.slice(0, 50).map((box) => note([box.code, box.name].filter(Boolean).join(', '))),
        ].filter(Boolean))
        return bottom.replaceChildren(
          button('Close it, and change nothing', () => { chosen = null; page.refresh() }),
          mainButton('Restore this backup', () => replace('Replace everything with this backup?', () => store.restore(chosen))))
      }
      content.replaceChildren(...[
        h('p', { className: 'large' }, 'A backup kept somewhere else is the only thing that survives a lost phone or a deleted app.'),
        h('p', {}, `Here now: ${summary(store.data)}.`),
        note(lastSaved ? `Last backup: ${dayAndTime(lastSaved)}.${store.needsBackup ? ' Things have changed since.' : ''}` : 'No backup has been saved from here yet.'),
        ready && h('div', { className: 'banner' }, h('p', {}, 'The backup is ready. Choose “Save to Files”, then a folder in iCloud Drive.')),
        note('It holds everything, photos included, and isn’t encrypted. The Shedload phone app can open it too.'),
        safe === false && note('This browser hasn’t promised to keep the data if the phone runs out of space. Adding Shedload to the Home Screen usually gets that promise.'),
        store.kept.length > 0 && h('h2', {}, 'Replaced by a restore'),
        ...store.kept.map((k) => h('div', { className: 'card' },
          h('span', { className: 'grow' }, h('strong', {}, `Until ${dayAndTime(k.at)}`), h('span', { className: 'soft' }, summary(k.data))),
          button('Put back', () => replace('Put this back?', () => store.putBack(k.at))))),
      ].filter(Boolean))
      bottom.replaceChildren(
        fileButton('Restore a backup', check),
        ready ? mainButton('Save the backup', save, { iconName: 'backup' })
          : mainButton('Make a backup', make, { iconName: 'backup', disabled: !store.data.boxes.length }))
    },
  }
  navigator.storage?.persisted?.().then((kept) => {
    safe = kept
    if (top() === page) page.refresh()
  })
  return page
}

// Adding it to the Home Screen

/** On an iPhone or iPad, in a Safari tab rather than from the Home Screen. */
const inTab = () => navigator.standalone === false && navigator.maxTouchPoints > 0

const installPage = () => ({
  element: pageOf({
    title: 'Add Shedload to your Home Screen first',
    body: [
      h('p', { className: 'large' }, 'In a tab, Safari deletes what you enter if you don’t come back for a week. On the Home Screen it stays.'),
      h('ol', {},
        h('li', {}, 'Tap the Share button. It may be behind the ••• button.'),
        h('li', {}, 'Choose “Add to Home Screen”. You may have to scroll down, or tap “View More”.'),
        h('li', {}, 'If there is a switch called “Open as Web App”, leave it on.'),
        h('li', {}, 'Open Shedload from the Home Screen.')),
      note('The two don’t share anything. Boxes you add in this tab won’t be in the one on your Home Screen, unless you move them with a backup.'),
    ],
    bottom: button('Use it in this tab anyway', () => swap(homePage())),
  }),
})

// Starting

function fitToKeyboard() {
  // iOS slides the page up behind the keyboard, which hides the top of it.
  const { visualViewport: view } = window
  if (!view) return
  const fit = () => {
    document.documentElement.style.setProperty('--height', `${view.height}px`)
    scrollTo(0, 0)
  }
  view.addEventListener('resize', fit)
  fit()
}

async function keepAppOffline() {
  if (!('serviceWorker' in navigator)) return
  let asked = false
  const registration = await navigator.serviceWorker.register('sw.js')
  const waiting = () => {
    // Without one in control, this is the first visit and not an update.
    if (!registration.waiting || !navigator.serviceWorker.controller) return
    update = { postMessage: (message) => { asked = true; registration.waiting.postMessage(message) } }
    top()?.refresh?.()
  }
  waiting()
  registration.addEventListener('updatefound', () => registration.installing.addEventListener('statechange', waiting))
  navigator.serviceWorker.addEventListener('controllerchange', () => { if (asked) location.reload() })
  document.addEventListener('visibilitychange', () => { if (!document.hidden) registration.update().catch(() => {}) })
}

async function start() {
  history.replaceState({ depth: 0 }, '')
  fitToKeyboard()
  keepAppOffline().catch(console.error)
  try {
    await store.load()
  } catch (e) {
    console.error(e)
    // Never carry on as if there were nothing here.
    document.getElementById('pages').replaceChildren(h('section', { className: 'page' }, h('div', { className: 'scroll' },
      h('h1', {}, 'Shedload can’t open its storage'),
      h('p', {}, 'Nothing has been deleted. Close the app and open it again. Private Browsing and Lockdown Mode can both cause this.'))))
    return
  }
  pages.push(inTab() ? installPage() : homePage())
  show()
  navigator.storage?.persist?.().catch(() => {})
  store.tidy().then(() => top().refresh?.()).catch(console.error)
}

start()
