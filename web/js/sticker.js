// The same rules as StickerReader.kt. They must stay the same: a sticker's ID is what ties it to its box.

export const toHex = (bytes) => Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('')
export const sha256 = async (bytes) => toHex(new Uint8Array(await crypto.subtle.digest('SHA-256', bytes)))

const matches = (bytes, at, expected) => expected.every((b, i) => bytes[at + i] === b)

/**
 * Turns the raw bytes of a QR code into { id, printedCode, payload }. printedCode is null for any
 * layout other than Inabox, and the person then has to type it.
 *
 *   12 16 0a 10  <sticker ID: 16>  12 02  <printed code: 2>  1a 40  <not used: 64>
 */
export async function readSticker(bytes) {
  // Signed, because that is how a backup holds them.
  const payload = Array.from(new Int8Array(bytes))
  const isInabox = bytes.length === 90 && matches(bytes, 0, [0x12, 0x16, 0x0a, 0x10]) &&
    matches(bytes, 20, [0x12, 0x02]) && matches(bytes, 24, [0x1a, 0x40])
  if (isInabox) {
    const code = String.fromCharCode(bytes[22], bytes[23])
    if (/^[A-Za-z0-9]{2}$/.test(code)) return { id: toHex(bytes.subarray(4, 20)), printedCode: code, payload }
  }
  return { id: await sha256(bytes), printedCode: null, payload }
}
