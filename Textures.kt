package com.archiplan

import android.graphics.*
import java.util.Random

/** Textures de matériaux générées par code (répétables, sans fichiers image). */
object Textures {
    const val S = 128
    private val cache = HashMap<Mat, Bitmap>()
    fun get(m: Mat): Bitmap = cache.getOrPut(m) { make(m) }

    private fun shift(base: Int, d: Int) = Color.rgb(
        (Color.red(base) + d).coerceIn(0, 255), (Color.green(base) + d).coerceIn(0, 255), (Color.blue(base) + d).coerceIn(0, 255))
    private fun jit(base: Int, r: Random, a: Int) = shift(base, r.nextInt(2 * a + 1) - a)

    private fun make(m: Mat): Bitmap {
        val b = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); val r = Random(m.ordinal * 7L + 1); val p = Paint()
        val sf = S.toFloat()
        fun rect(x0: Float, y0: Float, x1: Float, y1: Float, col: Int) { p.color = col; c.drawRect(x0, y0, x1, y1, p) }
        fun speckle(n: Int, a: Int, rad: Float) = repeat(n) {
            p.color = if (r.nextBoolean()) (a shl 24) else (a shl 24) or 0xFFFFFF
            c.drawCircle(r.nextInt(S).toFloat(), r.nextInt(S).toFloat(), rad, p)
        }
        fun courses(rows: Int, brickW: Float, mortar: Int, dv: Int) {
            c.drawColor(mortar); val rh = sf / rows
            for (row in 0 until rows) {
                val off = if (row % 2 == 0) 0f else brickW / 2
                var k = -1
                while (k * brickW + off < sf) {
                    val x = off + k * brickW
                    rect(x + 1.5f, row * rh + 1.5f, x + brickW - 1.5f, (row + 1) * rh - 1.5f, jit(m.base, r, dv)); k++
                }
            }
        }
        when (m) {
            Mat.BRIQUE -> courses(8, 64f, 0xFFC9C2B6.toInt(), 18)
            Mat.PARPAING -> courses(5, 64f, 0xFF7D7D7B.toInt(), 8)
            Mat.BETON -> {
                c.drawColor(m.base); speckle(300, 0x28, 1.2f)
                rect(0f, 0f, sf, 1.5f, 0x30000000); rect(0f, 64f, sf, 65.5f, 0x30000000)
            }
            Mat.PIERRE -> {
                c.drawColor(0xFF8F887A.toInt()); var y = 0f
                for (hh in intArrayOf(32, 24, 40, 32)) {
                    var x = 0f
                    while (x < sf - 1f) {
                        var w = 24f + r.nextInt(28); if (x + w > sf - 16f) w = sf - x
                        rect(x + 1.5f, y + 1.5f, x + w - 1.5f, y + hh - 1.5f, jit(m.base, r, 14)); x += w
                    }
                    y += hh
                }
            }
            Mat.BOIS -> {
                c.drawColor(0xFF5A3A1E.toInt())
                for (i in 0 until 8) {
                    val y0 = i * 16f
                    rect(0f, y0 + 1f, sf, y0 + 15f, jit(m.base, r, 14))
                    repeat(4) { val gy = y0 + 2 + r.nextInt(12); val gx = r.nextInt(60).toFloat(); rect(gx, gy, gx + 60f, gy + 1f, 0x30000000) }
                }
            }
            Mat.ENDUIT, Mat.PVC -> { c.drawColor(m.base); speckle(400, 0x14, 1f) }
            Mat.TUILE, Mat.ARDOISE -> {
                c.drawColor(if (m == Mat.TUILE) 0xFF6E2F18.toInt() else 0xFF2A2F33.toInt())
                for (row in 0 until 8) {
                    val off = if (row % 2 == 0) 0f else 16f
                    for (k in -1..4) {
                        val x = off + k * 32f; val col = jit(m.base, r, 12)
                        rect(x + 1f, row * 16f + 1f, x + 31f, row * 16f + 15f, col)
                        rect(x + 1f, row * 16f + 12f, x + 31f, row * 16f + 15f, shift(col, -30))
                    }
                }
            }
            Mat.TOLE -> {
                for (x in 0 until S step 16) {
                    rect(x.toFloat(), 0f, x + 8f, sf, shift(m.base, 14)); rect(x + 8f, 0f, x + 16f, sf, shift(m.base, -14))
                }
            }
            Mat.BAC_ACIER -> {
                for (x in 0 until S step 32) {
                    rect(x.toFloat(), 0f, x + 20f, sf, m.base)
                    rect(x + 20f, 0f, x + 32f, sf, shift(m.base, -35)); rect(x + 20f, 0f, x + 23f, sf, shift(m.base, 25))
                }
            }
            Mat.GAZON -> {
                c.drawColor(shift(m.base, -14))
                repeat(900) {
                    val x = r.nextInt(S).toFloat(); val y = r.nextInt(S).toFloat()
                    p.color = jit(m.base, r, 28); p.strokeWidth = 1.5f
                    c.drawLine(x, y, x + r.nextInt(5) - 2, y - 3 - r.nextInt(5), p)
                }
            }
            Mat.TAPIS -> {
                c.drawColor(m.base)
                for (i in 0 until 4) for (j in 0 until 4) {
                    val cx = i * 32f + 16f; val cy = j * 32f + 16f
                    val path = Path().apply { moveTo(cx, cy - 13f); lineTo(cx + 13f, cy); lineTo(cx, cy + 13f); lineTo(cx - 13f, cy); close() }
                    p.color = if ((i + j) % 2 == 0) shift(m.base, 55) else shift(m.base, -45)
                    c.drawPath(path, p)
                    p.color = 0xFFF5E6C8.toInt(); c.drawCircle(cx, cy, 3f, p)
                }
            }
            Mat.CARRELAGE -> {
                c.drawColor(0xFF9E9E9E.toInt())
                for (i in 0 until 2) for (j in 0 until 2) rect(i * 64f + 2f, j * 64f + 2f, i * 64f + 62f, j * 64f + 62f, jit(m.base, r, 6))
            }
            Mat.PARQUET -> courses(8, 64f, 0xFF7B5B3E.toInt(), 10)
            Mat.GRAVIER -> {
                c.drawColor(m.base)
                repeat(500) { p.color = jit(m.base, r, 40); c.drawCircle(r.nextInt(S).toFloat(), r.nextInt(S).toFloat(), 1f + r.nextInt(2), p) }
            }
            Mat.PAVES -> courses(4, 32f, 0xFF6B6B6B.toInt(), 14)
            Mat.EAU -> {
                c.drawColor(m.base)
                for (y in 0 until S step 2) rect(0f, y.toFloat(), sf, y + 1f, shift(m.base, (Math.sin(y * 2 * Math.PI / 32.0) * 18).toInt()))
            }
            Mat.ACIER, Mat.ALU -> {
                c.drawColor(m.base)
                repeat(70) { val y = r.nextInt(S).toFloat(); rect(0f, y, sf, y + 1f, if (r.nextBoolean()) 0x22000000 else 0x22FFFFFF) }
            }
        }
        return b
    }
}
