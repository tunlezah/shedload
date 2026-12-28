package io.github.tunlezah.shedload.sticker

/** Real payloads read from the Bulk Pack stickers, copied from the design. */
object TestStickers {
    val n1 = Sticker(
        code = "N1",
        id = "1bb8f1e0211253419fff7db2ee7168fe",
        payload = "12160a101bb8f1e0211253419fff7db2ee7168fe12024e311a40" +
            "b418c8f7ea619f868468fa37154084379f2aff888cb6688a62a733472da8cde9" +
            "27c3cff3f19efc31e98b2d5d2e389f71c46c1eeed193fd1ce9aba1e5e0394b08",
    )
    val n2 = Sticker(
        code = "N2",
        id = "d61fa5082ecdd24cae25b50e417bf451",
        payload = "12160a10d61fa5082ecdd24cae25b50e417bf45112024e321a40" +
            "c63dfe12aa636a9948d4f95838d081bd5472cede333ce8d1780c4958a62c6bcc" +
            "a5e224416ac8396cccf28a84e9172d4994f4ca8b4c879f0e9d0d767bf8cba005",
    )

    class Sticker(val code: String, val id: String, payload: String) {
        val bytes: ByteArray = payload.hexToByteArray()
    }
}
