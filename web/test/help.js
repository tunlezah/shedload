import { readFile } from 'node:fs/promises'

const repository = new URL('../../', import.meta.url)
const kotlin = 'shared/src/commonMain/kotlin/io/github/tunlezah/shedload/'
export const read = (path) => readFile(new URL(path, repository))
export const readKotlin = async (path) => (await read(kotlin + path)).toString()

const stickers = (await read('shared/src/commonTest/kotlin/io/github/tunlezah/shedload/sticker/TestStickers.kt')).toString()
/** The real payloads of stickers N1 and N2. */
export const [N1, N2] = [...stickers.matchAll(/payload = (.*?),\n/gs)]
  .map(([, block]) => Uint8Array.from(Buffer.from([...block.matchAll(/"([0-9a-f]+)"/g)].map(([, hex]) => hex).join(''), 'hex')))

export const HEADER = 'box_code,box_name,box_kept_in,item_id,name,quantity,unit,category,brand_model,size_spec,search_words,notes,confidence'
export const csv = (...rows) => new TextEncoder().encode([HEADER, ...rows].join('\n'))
