// Small helpers for building pages. Text always goes in as text, never as HTML.

export function h(tag, props = {}, ...children) {
  const element = document.createElement(tag)
  for (const [name, value] of Object.entries(props)) {
    if (value === undefined || value === null || value === false) continue
    if (name.startsWith('on')) element.addEventListener(name.slice(2), value)
    else if (name in element && name !== 'list') element[name] = value
    else element.setAttribute(name, value === true ? '' : value)
  }
  element.append(...children.flat(Infinity).filter((child) => child !== null && child !== undefined && child !== false && child !== ''))
  return element
}

const ICONS = {
  back: 'M15 5l-7 7 7 7',
  edit: 'M4 20l1-5L16 4l4 4L9 19zM14 6l4 4',
  scan: 'M4 8V4h4M16 4h4v4M20 16v4h-4M8 20H4v-4M8 8h3v3H8zM13 8h3v3h-3zM8 13h3v3H8zM14 14h2v2h-2z',
  search: 'M10.5 4a6.5 6.5 0 1 0 0 13 6.5 6.5 0 0 0 0-13zM15.5 15.5L20 20',
  import: 'M12 4v11M7 10l5 5 5-5M5 20h14',
  backup: 'M8 20V5M4 9l4-4 4 4M16 4v15M12 15l4 4 4-4',
  bin: 'M5 7h14M9 7V4h6v3M7 7l1 13h8l1-13',
  add: 'M12 5v14M5 12h14',
  photo: 'M4 8h4l2-3h4l2 3h4v11H4zM12 10a3.5 3.5 0 1 0 0 7 3.5 3.5 0 0 0 0-7z',
  light: 'M8 3h8v4l-2 3v11h-4V10L8 7z',
}

export function icon(name) {
  const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg')
  svg.setAttribute('viewBox', '0 0 24 24')
  svg.setAttribute('aria-hidden', 'true')
  const path = document.createElementNS('http://www.w3.org/2000/svg', 'path')
  path.setAttribute('d', ICONS[name])
  svg.append(path)
  return svg
}

export const button = (text, onclick, { className = 'quiet', iconName, ...props } = {}) =>
  h('button', { type: 'button', className, onclick, ...props }, iconName && icon(iconName), h('span', {}, text))

export const mainButton = (text, onclick, props = {}) => button(text, onclick, { className: 'main', ...props })

export const roundButton = (iconName, label, onclick, props = {}) =>
  h('button', { type: 'button', className: 'round', 'aria-label': label, onclick, ...props }, icon(iconName))

/** A button that opens the phone's own photo or file picker. */
export function fileButton(text, onfiles, { accept, multiple = false, capture, className = 'quiet', iconName } = {}) {
  const input = h('input', { type: 'file', multiple, className: 'hidden-input' })
  if (accept) input.accept = accept
  if (capture) input.setAttribute('capture', capture)
  input.addEventListener('change', () => {
    const files = [...input.files]
    // So that choosing the same file again counts.
    input.value = ''
    if (files.length) onfiles(files)
  })
  return h('label', { className: `button ${className}` }, iconName && icon(iconName), h('span', {}, text), input)
}

let fields = 0

/** @returns {{element: HTMLElement, input: HTMLInputElement}} */
export function field(label, value, { hint, lines, options, ...props } = {}) {
  const id = `field-${++fields}`
  const input = options
    ? h('select', { id }, options.map((option) => h('option', { value: option }, option)))
    : h(lines ? 'textarea' : 'input', { id, placeholder: hint, rows: lines, autocomplete: 'off', ...props })
  input.value = value
  return { element: h('div', { className: 'field' }, h('label', { htmlFor: id }, label), input), input }
}

let hideMessage = 0

export function say(text, action) {
  const area = document.getElementById('messages')
  clearTimeout(hideMessage)
  area.replaceChildren(h('div', { className: 'message' }, h('p', {}, text), action && button(action.text, () => {
    area.replaceChildren()
    action.run()
  }, { className: 'plain' })))
  hideMessage = setTimeout(() => area.replaceChildren(), action ? 8000 : 5000)
}

/** Resolves to what `read` returns, or to null if the person backs out. `read` returns null to keep it open. */
export function ask({ title, body = [], confirm, dismiss = 'Cancel', read = () => true }) {
  return new Promise((resolve) => {
    let answer = null
    const form = h('form', {
      method: 'dialog',
      onsubmit: (event) => {
        event.preventDefault()
        answer = read()
        if (answer !== null) dialog.close()
      },
    }, h('h2', {}, title), body, h('div', { className: 'row' },
      button(dismiss, () => dialog.close()), h('button', { type: 'submit', className: 'main' }, confirm)))
    const dialog = h('dialog', {
      onclose: () => {
        dialog.remove()
        resolve(answer)
      },
    }, form)
    document.body.append(dialog)
    dialog.showModal()
  })
}

export const day = (at) => new Date(at).toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: 'numeric' })
export const dayAndTime = (at) => new Date(at).toLocaleString(undefined, { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' })
