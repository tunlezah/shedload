// Copied from ItemLists.kt, ItemId.kt and PrintedCode.kt. web/test/lists.test.mjs checks that they still match.

export const units = ['each', 'pair', 'set', 'pack', 'box', 'roll', 'bottle', 'can', 'tube', 'bag', 'length']

export const categories = [
  'Hand tools', 'Power tools', 'Tool accessories', 'Fasteners', 'Electrical', 'Electronics and cables', 'Plumbing',
  'Paint and adhesives', 'Chemicals and fuels', 'Garden', 'Automotive', 'Cleaning', 'Safety gear',
  'Camping and outdoor', 'Sports and toys', 'Hobby and craft', 'Household', 'Documents', 'Other',
]

export const LONGEST_NAME = 80
export const LARGEST_QUANTITY = 999_999

/** "2", "1 pair" or "3 boxes". */
export function amount(quantity, unit) {
  if (unit === 'each') return `${quantity}`
  if (quantity === 1) return `1 ${unit}`
  return unit === 'box' ? `${quantity} boxes` : `${quantity} ${unit}s`
}

export const count = (n, one, many = `${one}s`) => `${n} ${n === 1 ? one : many}`

/** "2 boxes and 5 items", leaving out whichever there is none of. */
export function contents(boxes, items) {
  const parts = []
  if (boxes) parts.push(count(boxes, 'box', 'boxes'))
  if (items || !boxes) parts.push(count(items, 'item'))
  return parts.join(' and ')
}

// No vowels, so no accidental words. No 0, 1, I, L or O, which look alike.
const LETTERS = 'BCDFGHJKMNPQRSTVWXYZ'
const DIGITS = '23456789'
const ITEM_ID = new RegExp(`^[${LETTERS}][${LETTERS}${DIGITS}]{7}$`)

function pick(from) {
  // Throws away the few numbers that would make some characters more likely than others.
  const limit = 256 - (256 % from.length)
  for (;;) {
    const [n] = crypto.getRandomValues(new Uint8Array(1))
    if (n < limit) return from[n % from.length]
  }
}

export const newItemId = () => pick(LETTERS) + Array.from({ length: 7 }, () => pick(LETTERS + DIGITS)).join('')
export const isItemId = (text) => ITEM_ID.test(text)

/** Tidies a typed code so it matches the printed one, or returns null if it can't be a code. */
export function printedCodeFromTyping(typed) {
  const code = typed.replace(/\s/g, '').toUpperCase()
  return /^[A-Z0-9-]{1,12}$/.test(code) && /[A-Z0-9]/.test(code) ? code : null
}
