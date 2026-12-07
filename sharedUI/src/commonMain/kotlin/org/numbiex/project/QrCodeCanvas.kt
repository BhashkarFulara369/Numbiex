package org.numbiex.project

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Version 5-L byte QR, enough for the short private-LAN Arcade invite. */
@Composable
internal fun QrCodeCanvas(
    value: String,
    modifier: Modifier = Modifier,
) {
    val matrix = qrVersion5Low(value)
    Canvas(modifier.aspectRatio(1f).clip(RoundedCornerShape(8.dp)).background(Color.White)) {
        val quietZone = 4
        val moduleSize = size.width / (matrix.size + quietZone * 2)
        matrix.forEachIndexed { y, row ->
            row.forEachIndexed { x, dark ->
                if (dark) {
                    drawRect(
                        Color.Black,
                        Offset((x + quietZone) * moduleSize, (y + quietZone) * moduleSize),
                        Size(moduleSize + .2f, moduleSize + .2f),
                    )
                }
            }
        }
    }
}

private fun qrVersion5Low(value: String): Array<BooleanArray> {
    val bytes = value.encodeToByteArray()
    require(bytes.size <= 106) { "Arcade invite is too long for this QR size" }
    val bits = ArrayList<Int>(864)

    fun append(
        number: Int,
        count: Int,
    ) {
        for (shift in count - 1 downTo 0) bits += (number ushr shift) and 1
    }
    append(0b0100, 4)
    append(bytes.size, 8)
    bytes.forEach { append(it.toInt() and 0xff, 8) }
    repeat(minOf(4, 864 - bits.size)) { bits += 0 }
    while (bits.size % 8 != 0) bits += 0
    val data = bits.chunked(8).map { chunk -> chunk.fold(0) { acc, bit -> (acc shl 1) or bit } }.toMutableList()
    var pad = 0xec
    while (data.size < 108) {
        data += pad
        pad = if (pad == 0xec) 0x11 else 0xec
    }
    val allCodewords = data + reedSolomon(data, 26)
    val size = 37
    val matrix = Array(size) { BooleanArray(size) }
    val function = Array(size) { BooleanArray(size) }

    fun setFunction(
        x: Int,
        y: Int,
        dark: Boolean,
    ) {
        if (x in 0 until size && y in 0 until size) {
            matrix[y][x] = dark
            function[y][x] = true
        }
    }

    fun finder(
        centerX: Int,
        centerY: Int,
    ) {
        for (dy in -4..4) {
            for (dx in -4..4) {
                val x = centerX + dx
                val y = centerY + dy
                val distance = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                setFunction(x, y, distance != 2 && distance <= 3)
            }
        }
    }
    finder(3, 3)
    finder(size - 4, 3)
    finder(3, size - 4)
    for (index in 8 until size - 8) {
        setFunction(6, index, index % 2 == 0)
        setFunction(index, 6, index % 2 == 0)
    }
    for (dy in -2..2) {
        for (dx in -2..2) {
            val distance = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
            setFunction(30 + dx, 30 + dy, distance != 1)
        }
    }
    for (i in 0..5) setFunction(8, i, false)
    setFunction(8, 7, false)
    setFunction(8, 8, false)
    setFunction(7, 8, false)
    for (i in 9..14) setFunction(14 - i, 8, false)
    for (i in 0..7) setFunction(size - 1 - i, 8, false)
    for (i in 8..14) setFunction(8, size - 15 + i, false)
    setFunction(8, size - 8, true)

    var bitIndex = 0
    var right = size - 1
    while (right >= 1) {
        if (right == 6) right--
        for (vertical in 0 until size) {
            val upward = ((right + 1) and 2) == 0
            val y = if (upward) size - 1 - vertical else vertical
            for (offset in 0..1) {
                val x = right - offset
                if (!function[y][x]) {
                    val bit =
                        if (bitIndex < allCodewords.size * 8) {
                            (allCodewords[bitIndex ushr 3] ushr (7 - (bitIndex and 7))) and 1
                        } else {
                            0
                        }
                    matrix[y][x] = (bit == 1) xor ((x + y) % 2 == 0)
                    bitIndex++
                }
            }
        }
        right -= 2
    }
    val format = formatBits(0)
    for (i in 0..5) matrix[i][8] = ((format ushr i) and 1) != 0
    matrix[7][8] = ((format ushr 6) and 1) != 0
    matrix[8][8] = ((format ushr 7) and 1) != 0
    matrix[8][7] = ((format ushr 8) and 1) != 0
    for (i in 9..14) matrix[8][14 - i] = ((format ushr i) and 1) != 0
    for (i in 0..7) matrix[8][size - 1 - i] = ((format ushr i) and 1) != 0
    for (i in 8..14) matrix[size - 15 + i][8] = ((format ushr i) and 1) != 0
    matrix[size - 8][8] = true
    return matrix
}

private fun formatBits(mask: Int): Int {
    val data = (0b01 shl 3) or mask
    var remainder = data shl 10
    while (remainder.countLeadingZeroBits() < 32 - 10) {
        val shift = 31 - remainder.countLeadingZeroBits() - 10
        if (shift < 0) break
        remainder = remainder xor (0x537 shl shift)
    }
    return ((data shl 10) or remainder) xor 0x5412
}

private fun reedSolomon(
    data: List<Int>,
    degree: Int,
): List<Int> {
    fun multiply(
        a: Int,
        b: Int,
    ): Int {
        var x = a
        var y = b
        var result = 0
        while (y != 0) {
            if (y and 1 != 0) result = result xor x
            y = y ushr 1
            x = x shl 1
            if (x and 0x100 != 0) x = x xor 0x11d
        }
        return result
    }
    var generator = listOf(1)
    var root = 1
    repeat(degree) {
        generator =
            buildList(generator.size + 1) {
                repeat(generator.size + 1) { add(0) }
                generator.forEachIndexed { index, coefficient ->
                    this[index] = this[index] xor coefficient
                    this[index + 1] = this[index + 1] xor multiply(coefficient, root)
                }
            }
        root = multiply(root, 2)
    }
    val remainder = IntArray(degree)
    data.forEach { byte ->
        val factor = byte xor remainder[0]
        for (index in 0 until degree - 1) remainder[index] = remainder[index + 1]
        remainder[degree - 1] = 0
        for (index in 0 until degree) remainder[index] = remainder[index] xor multiply(generator[index + 1], factor)
    }
    return remainder.toList()
}
