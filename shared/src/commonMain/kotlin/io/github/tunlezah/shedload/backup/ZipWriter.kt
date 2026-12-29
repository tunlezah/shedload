package io.github.tunlezah.shedload.backup

import okio.Buffer
import okio.BufferedSink
import okio.ByteString
import okio.ByteString.Companion.encodeUtf8

private const val MOST_32 = 0xFFFF_FFFFL
private const val MOST_16 = 0xFFFF
private const val NAMES_IN_UTF8 = 0x800

/** 1 January 1980, the earliest a ZIP can say. The real times are in the backup's own list. */
private const val NO_DATE = 0x21

/**
 * Writes a ZIP that any computer can open. Nothing is compressed, because photos already are. Large
 * backups go past 4 GB or 65,535 files, which the older ZIP fields can't hold, so it writes the newer
 * ones when they are needed.
 */
internal class ZipWriter(private val out: BufferedSink) {
    private val directory = Buffer()
    private var written = 0L
    private var count = 0L

    fun add(name: String, content: ByteString) {
        val start = written
        val nameBytes = name.encodeUtf8()
        val sum = crc32(content)
        write(
            Buffer().writeIntLe(0x04034b50).writeShortLe(20).facts(sum, content.size, nameBytes.size).writeShortLe(0).write(nameBytes),
        )
        out.write(content)
        written += content.size

        val far = start >= MOST_32
        directory.writeIntLe(0x02014b50).writeShortLe(45).writeShortLe(if (far) 45 else 20)
            .facts(sum, content.size, nameBytes.size)
            .writeShortLe(if (far) 12 else 0)
            // No comment, first disk, no attributes.
            .writeShortLe(0).writeShortLe(0).writeShortLe(0).writeIntLe(0)
            .writeIntLe(minOf(start, MOST_32).toInt()).write(nameBytes)
        if (far) directory.writeShortLe(1).writeShortLe(8).writeLongLe(start)
        count++
    }

    /** Without this the file is not a ZIP, so one that was cut short can't be mistaken for a whole one. */
    fun finish() {
        val start = written
        val size = directory.size
        write(directory)
        if (count >= MOST_16 || start >= MOST_32 || size >= MOST_32) {
            val end = written
            write(
                Buffer().writeIntLe(0x06064b50).writeLongLe(44).writeShortLe(45).writeShortLe(45).writeIntLe(0).writeIntLe(0)
                    .writeLongLe(count).writeLongLe(count).writeLongLe(size).writeLongLe(start),
            )
            write(Buffer().writeIntLe(0x07064b50).writeIntLe(0).writeLongLe(end).writeIntLe(1))
        }
        val shortCount = minOf(count, MOST_16.toLong()).toInt()
        write(
            Buffer().writeIntLe(0x06054b50).writeShortLe(0).writeShortLe(0).writeShortLe(shortCount).writeShortLe(shortCount)
                .writeIntLe(minOf(size, MOST_32).toInt()).writeIntLe(minOf(start, MOST_32).toInt()).writeShortLe(0),
        )
    }

    private fun Buffer.facts(sum: Int, size: Int, nameSize: Int) =
        writeShortLe(NAMES_IN_UTF8).writeShortLe(0).writeShortLe(0).writeShortLe(NO_DATE)
            .writeIntLe(sum).writeIntLe(size).writeIntLe(size).writeShortLe(nameSize)

    private fun write(part: Buffer) {
        written += part.size
        out.writeAll(part)
    }
}

private val crcTable = IntArray(256) { start ->
    var sum = start
    repeat(8) { sum = if (sum and 1 != 0) (sum ushr 1) xor 0xEDB88320.toInt() else sum ushr 1 }
    sum
}

internal fun crc32(content: ByteString): Int {
    var sum = -1
    for (i in 0 until content.size) sum = crcTable[(sum xor content[i].toInt()) and 0xFF] xor (sum ushr 8)
    return sum.inv()
}
