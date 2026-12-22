package com.archiplan

import android.graphics.*
import java.util.Random
import kotlin.math.floor

/** Textures de matériaux générées par code (répétables, sans fichiers image). */
object Textures {
    /** Définition de chaque image (en points). Le dessin de base est fait sur 128 puis agrandi, et le grain est ajouté en pleine définition. */
    const val S = 256
    private const val B = 128
    private val cache = HashMap<Mat, Bitmap>()
    fun get(m: Mat): Bitmap = cache.getOrPut(m) { make(m) }

    private fun shift(base: Int, d: Int) = Color.rgb(
        (Color.red(base) + d).coerceIn(0, 255), (Color.green(base) + d).coerceIn(0, 255), (Color.blue(base) + d).coerceIn(0, 255))
    private fun jit(base: Int, r: Random, a: Int) = shift(base, r.nextInt(2 * a + 1) - a)

    private fun make(m: Mat): Bitmap {
        val b = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); val r = Random(m.ordinal * 7L + 1); val p = Paint()
        c.scale(S.toFloat() / B, S.toFloat() / B)
        val sf = B.toFloat()
        fun rect(x0: Float, y0: Float, x1: Float, y1: Float, col: Int) { p.color = col; c.drawRect(x0, y0, x1, y1, p) }
        fun speckle(n: Int, a: Int, rad: Float) = repeat(n) {
            p.color = if (r.nextBoolean()) (a shl 24) else (a shl 24) or 0xFFFFFF
            c.drawCircle(r.nextInt(B).toFloat(), r.nextInt(B).toFloat(), rad, p)
        }
        fun courses(rows: Int, brickW: Float, mortar: Int, dv: Int) {
            c.drawColor(mortar); val rh = sf / rows
            for (row in 0 until rows) {
                val off = if (row % 2 == 0) 0f else brickW / 2
                var k = -1
                while (k * brickW + off < sf) {
                    val x = off + k * brickW
                    val x0 = x + 1.5f; val x1 = x + brickW - 1.5f; val y0 = row * rh + 1.5f; val y1 = (row + 1) * rh - 1.5f
                    rect(x0, y0, x1, y1, jit(m.base, r, dv))
                    // léger relief : arête haute éclairée, arête basse dans l'ombre
                    rect(x0, y0, x1, y0 + 0.9f, 0x26FFFFFF)
                    rect(x0, y1 - 1.1f, x1, y1, 0x30000000)
                    k++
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
                        rect(x + 1.5f, y + 1.5f, x + w - 1.5f, y + hh - 1.5f, jit(m.base, r, 14))
                        rect(x + 1.5f, y + 1.5f, x + w - 1.5f, y + 2.4f, 0x22FFFFFF)
                        x += w
                    }
                    y += hh
                }
            }
            Mat.BOIS -> {
                c.drawColor(0xFF5A3A1E.toInt())
                for (i in 0 until 8) {
                    val y0 = i * 16f
                    rect(0f, y0 + 1f, sf, y0 + 15f, jit(m.base, r, 14))
                    repeat(6) { val gy = y0 + 2 + r.nextInt(12); val gx = r.nextInt(60).toFloat(); rect(gx, gy, gx + 40f + r.nextInt(40), gy + 1f, 0x30000000) }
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
                        rect(x + 1f, row * 16f + 1f, x + 31f, row * 16f + 2.2f, 0x22FFFFFF)
                    }
                }
            }
            Mat.TOLE -> {
                for (x in 0 until B step 16) {
                    rect(x.toFloat(), 0f, x + 8f, sf, shift(m.base, 14)); rect(x + 8f, 0f, x + 16f, sf, shift(m.base, -14))
                }
            }
            Mat.BAC_ACIER -> {
                for (x in 0 until B step 32) {
                    rect(x.toFloat(), 0f, x + 20f, sf, m.base)
                    rect(x + 20f, 0f, x + 32f, sf, shift(m.base, -35)); rect(x + 20f, 0f, x + 23f, sf, shift(m.base, 25))
                }
            }
            Mat.GAZON -> {
                c.drawColor(shift(m.base, -8))
                // des plaques un peu plus claires, plus jaunes ou plus foncées, puis de nombreux brins d'herbe
                repeat(18) {
                    val d = r.nextInt(33) - 16
                    p.color = Color.argb(0x40, (Color.red(m.base) + d + 10).coerceIn(0, 255), (Color.green(m.base) + d + 4).coerceIn(0, 255), (Color.blue(m.base) + d - 8).coerceIn(0, 255))
                    c.drawCircle(r.nextInt(B).toFloat(), r.nextInt(B).toFloat(), 10f + r.nextInt(17), p)
                }
                p.strokeWidth = 1.2f
                repeat(3000) {
                    val x = r.nextInt(B).toFloat(); val y = r.nextInt(B).toFloat()
                    var g = jit(m.base, r, 28)
                    if (r.nextInt(6) == 0) g = Color.rgb((Color.red(g) + 34).coerceIn(0, 255), (Color.green(g) + 20).coerceIn(0, 255), Color.blue(g))
                    p.color = g
                    c.drawLine(x, y, x + r.nextInt(5) - 2, y - 2 - r.nextInt(5), p)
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
                for (i in 0 until 2) for (j in 0 until 2) {
                    rect(i * 64f + 2f, j * 64f + 2f, i * 64f + 62f, j * 64f + 62f, jit(m.base, r, 6))
                    rect(i * 64f + 2f, j * 64f + 2f, i * 64f + 62f, j * 64f + 3.4f, 0x30FFFFFF)
                }
            }
            Mat.PARQUET -> courses(8, 64f, 0xFF7B5B3E.toInt(), 10)
            Mat.GRAVIER -> {
                c.drawColor(m.base)
                repeat(700) { p.color = jit(m.base, r, 40); c.drawCircle(r.nextInt(B).toFloat(), r.nextInt(B).toFloat(), 1f + r.nextInt(2), p) }
            }
            Mat.PAVES -> courses(4, 32f, 0xFF6B6B6B.toInt(), 14)
            Mat.EAU -> {
                c.drawColor(m.base)
                for (y in 0 until B step 2) rect(0f, y.toFloat(), sf, y + 1f, shift(m.base, (Math.sin(y * 2 * Math.PI / 32.0) * 18).toInt()))
            }
            Mat.ACIER, Mat.ALU -> {
                c.drawColor(m.base)
                repeat(70) { val y = r.nextInt(B).toFloat(); rect(0f, y, sf, y + 1f, if (r.nextBoolean()) 0x22000000 else 0x22FFFFFF) }
            }
        }
        grain(b, m)
        b.setHasMipMap(true)
        return b
    }

    /**
     * Grain de matière en pleine définition : de grandes taches très douces (un mur n'est jamais parfaitement uniforme)
     * et un fin grain. Le bruit se répète sans raccord visible.
     */
    private fun grain(b: Bitmap, m: Mat) {
        val low: Float; val high: Float
        when (m) {
            Mat.ENDUIT, Mat.PVC -> { low = 0.035f; high = 0.03f }
            Mat.BETON -> { low = 0.08f; high = 0.045f }
            Mat.PIERRE, Mat.BRIQUE, Mat.PARPAING, Mat.PAVES -> { low = 0.06f; high = 0.035f }
            Mat.GAZON -> { low = 0.10f; high = 0.05f }
            Mat.BOIS, Mat.PARQUET -> { low = 0.05f; high = 0.03f }
            Mat.EAU -> { low = 0.03f; high = 0.01f }
            else -> { low = 0.04f; high = 0.025f }
        }
        val r = Random(m.ordinal * 131L + 17)
        val cells = 8
        val lat = FloatArray(cells * cells) { r.nextFloat() }
        fun v(i: Int, j: Int) = lat[Math.floorMod(j, cells) * cells + Math.floorMod(i, cells)]
        fun noise(x: Int, y: Int): Float {
            val gx = x.toFloat() / S * cells; val gy = y.toFloat() / S * cells
            val x0 = floor(gx).toInt(); val y0 = floor(gy).toInt()
            val fx = gx - x0; val fy = gy - y0
            val sx = fx * fx * (3f - 2f * fx); val sy = fy * fy * (3f - 2f * fy)
            val a = v(x0, y0) + (v(x0 + 1, y0) - v(x0, y0)) * sx
            val c = v(x0, y0 + 1) + (v(x0 + 1, y0 + 1) - v(x0, y0 + 1)) * sx
            return a + (c - a) * sy
        }
        val px = IntArray(S * S)
        b.getPixels(px, 0, S, 0, 0, S, S)
        for (y in 0 until S) for (x in 0 until S) {
            val i = y * S + x; val col = px[i]
            val f = 1f + low * (noise(x, y) * 2f - 1f) + high * (r.nextFloat() * 2f - 1f)
            px[i] = Color.argb(Color.alpha(col),
                (Color.red(col) * f).toInt().coerceIn(0, 255), (Color.green(col) * f).toInt().coerceIn(0, 255), (Color.blue(col) * f).toInt().coerceIn(0, 255))
        }
        b.setPixels(px, 0, S, 0, 0, S, S)
    }
}
