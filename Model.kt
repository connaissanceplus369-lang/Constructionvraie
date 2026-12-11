package com.archiplan

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.*

enum class OType { DOOR, WINDOW }
enum class Tool(val label: String) {
    PAN("Déplacer"), SELECT("Sélection"), WALL("Mur"), COLUMN("Poteau"), DOOR("Porte"), WINDOW("Fenêtre"), ERASE("Gomme")
}
enum class RoofType(val label: String) { FLAT("Terrasse"), GABLE("2 pentes"), HIP("4 pentes") }

/** tileM = taille réelle (m) d'une tuile de texture. */
enum class Mat(val label: String, val base: Int, val tileM: Float) {
    BRIQUE("Brique", 0xFFB0502F.toInt(), 0.6f), PARPAING("Parpaing", 0xFF9A9A98.toInt(), 1f),
    BETON("Béton", 0xFFA8A8A4.toInt(), 1f), PIERRE("Pierre", 0xFFC8BBA0.toInt(), 1f),
    BOIS("Bois", 0xFFB27B45.toInt(), 0.5f), ENDUIT("Enduit", 0xFFF0EBE0.toInt(), 1f),
    TUILE("Tuile", 0xFFB5532F.toInt(), 0.6f), ARDOISE("Ardoise", 0xFF4A525A.toInt(), 0.6f),
    TOLE("Tôle", 0xFF9AA3A8.toInt(), 0.5f), ACIER("Acier", 0xFF6B747C.toInt(), 0.5f),
    PVC("PVC", 0xFFF4F4F2.toInt(), 1f), ALU("Aluminium", 0xFF8C9399.toInt(), 0.5f)
}
val WALL_MATS = listOf(Mat.ENDUIT, Mat.BRIQUE, Mat.PARPAING, Mat.BETON, Mat.PIERRE, Mat.BOIS)
val STRUCT_MATS = listOf(Mat.BETON, Mat.BOIS, Mat.ACIER, Mat.PIERRE, Mat.BRIQUE)
val ROOF_MATS = listOf(Mat.TUILE, Mat.ARDOISE, Mat.TOLE, Mat.BETON, Mat.BOIS)
val FRAME_MATS = listOf(Mat.BOIS, Mat.PVC, Mat.ALU, Mat.ACIER)
val TINTS = listOf(0xFFFFFFFF, 0xFFF5E6C8, 0xFFE3C9A0, 0xFFD9A441, 0xFFC46B5A, 0xFFA9BFA0, 0xFFB8D0E6, 0xFF9E9E9E, 0xFF4A4F55).map { it.toInt() }

data class Wall(
    val id: Long, val ax: Float, val ay: Float, val bx: Float, val by: Float,
    val h: Float = 2.5f, val t: Float = 0.2f, val mat: Mat = Mat.ENDUIT, val tint: Int = -1,
    val chainH: Float = 0f, val chainMat: Mat = Mat.BETON
) { val len: Float get() = hypot(bx - ax, by - ay) }

data class Opening(
    val id: Long, val wallId: Long, val t: Float, val type: OType,
    val w: Float, val sill: Float, val h: Float, val mat: Mat, val tint: Int = -1
)

data class Poteau(val id: Long, val x: Float, val y: Float, val size: Float = 0.3f, val h: Float = 2.5f, val mat: Mat = Mat.BETON, val tint: Int = -1)

data class Roof(
    val enabled: Boolean = false, val type: RoofType = RoofType.GABLE, val ridgeX: Boolean = true,
    val pitch: Float = 30f, val overhang: Float = 0.4f, val thick: Float = 0.15f, val mat: Mat = Mat.TUILE, val tint: Int = -1
)

sealed class Sel {
    data class W(val id: Long) : Sel()
    data class O(val id: Long) : Sel()
    data class C(val id: Long) : Sel()
}

val FACADES = listOf("Sud" to 0f, "Ouest" to (PI / 2).toFloat(), "Nord" to PI.toFloat(), "Est" to (3 * PI / 2).toFloat())

class Project {
    val walls = mutableStateListOf<Wall>()
    val openings = mutableStateListOf<Opening>()
    val columns = mutableStateListOf<Poteau>()
    var roof by mutableStateOf(Roof())
    var sel by mutableStateOf<Sel?>(null)
    var tplWall by mutableStateOf(Wall(0, 0f, 0f, 0f, 0f))
    var tplCol by mutableStateOf(Poteau(0, 0f, 0f))
    var tplDoor by mutableStateOf(Opening(0, 0, 0.5f, OType.DOOR, 0.9f, 0f, 2.05f, Mat.BOIS))
    var tplWin by mutableStateOf(Opening(0, 0, 0.5f, OType.WINDOW, 1.2f, 0.9f, 1.2f, Mat.PVC))
    private val history = ArrayDeque<Triple<List<Wall>, List<Opening>, List<Poteau>>>()
    private var nextId = 1L

    private fun snapshot() {
        history.addLast(Triple(walls.toList(), openings.toList(), columns.toList()))
        if (history.size > 50) history.removeFirst()
    }

    fun undo() {
        val s = history.removeLastOrNull() ?: return
        walls.clear(); walls.addAll(s.first)
        openings.clear(); openings.addAll(s.second)
        columns.clear(); columns.addAll(s.third)
        sel = null
    }

    fun addWall(w: Wall) { snapshot(); walls.add(w.copy(id = nextId++)) }
    fun addColumn(x: Float, y: Float) {
        val (sx, sy) = snap(x, y); snapshot(); columns.add(tplCol.copy(id = nextId++, x = sx, y = sy))
    }
    fun updateWall(w: Wall) { val i = walls.indexOfFirst { it.id == w.id }; if (i >= 0) walls[i] = w }
    fun updateOpening(o: Opening) { val i = openings.indexOfFirst { it.id == o.id }; if (i >= 0) openings[i] = o }
    fun updateColumn(c: Poteau) { val i = columns.indexOfFirst { it.id == c.id }; if (i >= 0) columns[i] = c }

    fun deleteSel() {
        when (val s = sel) {
            is Sel.W -> { snapshot(); walls.removeAll { it.id == s.id }; openings.removeAll { it.wallId == s.id } }
            is Sel.O -> { snapshot(); openings.removeAll { it.id == s.id } }
            is Sel.C -> { snapshot(); columns.removeAll { it.id == s.id } }
            null -> {}
        }
        sel = null
    }

    fun snap(x: Float, y: Float): Pair<Float, Float> {
        for (w in walls) {
            if (hypot(x - w.ax, y - w.ay) < 0.2f) return w.ax to w.ay
            if (hypot(x - w.bx, y - w.by) < 0.2f) return w.bx to w.by
        }
        return (x * 10).roundToInt() / 10f to (y * 10).roundToInt() / 10f
    }

    fun nearestWall(x: Float, y: Float, maxD: Float): Pair<Wall, Float>? {
        var best: Pair<Wall, Float>? = null
        var bd = maxD
        for (w in walls) {
            val dx = w.bx - w.ax; val dy = w.by - w.ay
            val l2 = (dx * dx + dy * dy).coerceAtLeast(1e-6f)
            val u = (((x - w.ax) * dx + (y - w.ay) * dy) / l2).coerceIn(0f, 1f)
            val d = hypot(x - (w.ax + dx * u), y - (w.ay + dy * u))
            if (d < bd) { bd = d; best = w to u }
        }
        return best
    }

    fun addOpening(x: Float, y: Float, type: OType): Boolean {
        val (wl, t) = nearestWall(x, y, 0.5f) ?: return false
        val tpl = if (type == OType.DOOR) tplDoor else tplWin
        if (wl.len < tpl.w + 0.1f) return false
        val half = tpl.w / 2 / wl.len
        snapshot()
        openings.add(tpl.copy(id = nextId++, wallId = wl.id, t = t.coerceIn(half, 1 - half)))
        return true
    }

    private fun opCenter(op: Opening): Pair<Float, Float>? {
        val wl = walls.firstOrNull { it.id == op.wallId } ?: return null
        return (wl.ax + (wl.bx - wl.ax) * op.t) to (wl.ay + (wl.by - wl.ay) * op.t)
    }

    fun pick(x: Float, y: Float): Sel? {
        openings.firstOrNull { op -> opCenter(op)?.let { hypot(x - it.first, y - it.second) < op.w / 2 } ?: false }?.let { return Sel.O(it.id) }
        columns.firstOrNull { abs(x - it.x) <= it.size / 2 + 0.1f && abs(y - it.y) <= it.size / 2 + 0.1f }?.let { return Sel.C(it.id) }
        nearestWall(x, y, 0.35f)?.let { return Sel.W(it.first.id) }
        return null
    }

    fun erase(x: Float, y: Float) {
        pick(x, y)?.let { sel = it; deleteSel() }
    }

    /** minX, minY, maxX, maxY en mètres (plan). */
    fun bounds(): FloatArray {
        if (walls.isEmpty() && columns.isEmpty()) return floatArrayOf(0f, 0f, 10f, 8f)
        val xs = walls.flatMap { listOf(it.ax, it.bx) } + columns.map { it.x }
        val ys = walls.flatMap { listOf(it.ay, it.by) } + columns.map { it.y }
        return floatArrayOf(xs.min(), ys.min(), xs.max(), ys.max())
    }
}
