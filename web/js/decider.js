const SETTLE_MS = 120
const REMEMBER_MS = 600
const RELEASE_MS = 1000

/**
 * Decides, frame by frame, whether to open a sticker or wait for a tap. The same rules as
 * ScanDecider.kt: a lone sticker has to stay alone for a moment, and one that was just in view still
 * counts, or pointing at two boxes would open whichever was read first.
 */
export class ScanDecider {
  seen = new Map()

  /** @param holding a sticker ID that won't open by itself until it has left the view */
  constructor(holding = null) {
    this.held = holding
    this.heldLastSeen = null
  }

  /** @returns {{choices: object[], open: object|null}} */
  onFrame(stickers, now) {
    for (const sticker of stickers) {
      const entry = this.seen.get(sticker.id) ?? { sticker, since: now }
      entry.last = now
      this.seen.set(sticker.id, entry)
    }
    for (const [id, entry] of this.seen) if (now - entry.last > REMEMBER_MS) this.seen.delete(id)
    this.releaseHeld(now)

    const all = [...this.seen.values()]
    const only = all.length === 1 ? all[0] : null
    const opens = only && only.last === now && now - only.since >= SETTLE_MS && only.sticker.id !== this.held
    const needsTap = all.length > 1 || (only && only.sticker.id === this.held)
    const order = (s) => `${s.printedCode ?? '~'} ${s.id}`
    return {
      choices: needsTap ? all.map((e) => e.sticker).sort((a, b) => (order(a) < order(b) ? -1 : 1)) : [],
      open: opens ? only.sticker : null,
    }
  }

  releaseHeld(now) {
    if (this.held === null) return
    if (this.heldLastSeen === null || this.seen.get(this.held)?.last === now) this.heldLastSeen = now
    else if (now - this.heldLastSeen > RELEASE_MS) this.held = null
  }
}
