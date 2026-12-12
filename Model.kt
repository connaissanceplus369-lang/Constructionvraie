package com.archiplan

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.*

enum class OType { DOOR, WINDOW }
enum class Tool(val label: String) {
    SELECT("Sélection"), MOVE("Déplacer"), PAN("Vue"), WALL("Mur"), SLAB("Dalle"),
    COLUMN("Poteau"), DOOR("Porte"), WINDOW("Fenêtre"), ERASE("Gomme")
}
enum class Forme(val label: String) {
    LINE("Ligne libre"), RECT("Rectangle"), SQUARE("Carré"), TRIANGLE("Triangle"), RHOMBUS("Losange"),
    PENTAGON("Pentagone"), HEXAGON("Hexagone"), CIRCLE("Cercle"), L("Forme en L")
}
enum class RoofType(val label: String) { FLAT("Terrasse"), SHED("1 pente"), GABLE("2 pentes"), HIP("4 pentes") }

/** tileM = taille réelle (m) d'une tuile de texture. */
enum class Mat(val label: String, val base: Int, val tileM: Float) {
    BRIQUE("Brique", 0xFFB0502F.toInt(), 0.6f), PARPAING("Parpaing", 0xFF9A9A98.toInt(), 1f),
    BETON("Béton", 0xFFA8A8A4.toInt(), 1f), PIERRE("Pierre", 0xFFC8BBA0.toInt(), 1f),
    BOIS("Bois", 0xFFB27B45.toInt(), 0.5f), ENDUIT("Enduit", 0xFFF0EBE0.toInt(), 1f),
    TUILE("Tuile", 0xFFB5532F.toInt(), 0.6f), ARDOISE("Ardoise", 0xFF4A525A.toInt(), 0.6f),
    TOLE("Tôle ondulée", 0xFF9AA3A8.toInt(), 0.5f), BAC_ACIER("Bac acier", 0xFF8A9BA8.toInt(), 0.5f), ACIER("Acier", 0xFF6B747C.toInt(), 0.5f),
    PVC("PVC", 0xFFF4F4F2.toInt(), 1f), ALU("Aluminium", 0xFF8C9399.toInt(), 0.5f)
}
val WALL_MATS = listOf(Mat.ENDUIT, Mat.BRIQUE, Mat.PARPAING, Mat.BETON, Mat.PIERRE, Mat.BOIS, Mat.TOLE)
val STRUCT_MATS = listOf(Mat.BETON, Mat.BOIS, Mat.ACIER, Mat.PIERRE, Mat.BRIQUE)
val SLAB_MATS = listOf(Mat.BETON, Mat.BOIS, Mat.PIERRE, Mat.BRIQUE, Mat.ACIER)
val ROOF_MATS = listOf(Mat.TUILE, Mat.ARDOISE, Mat.TOLE, Mat.BAC_ACIER, Mat.BETON, Mat.BOIS)
val FRAME_MATS = listOf(Mat.BOIS, Mat.PVC, Mat.ALU, Mat.ACIER)
val TINTS = listOf(0xFFFFFFFF, 0xFFF5E6C8, 0xFFE3C9A0, 0xFFD9A441, 0xFFC46B5A, 0xFFA9BFA0, 0xFFB8D0E6, 0xFF9E9E9E, 0xFF4A4F55).map { it.toInt() }

/** Catégories de mur : préréglages (épaisseur, hauteur, matériau, chaînage haut). */
enum class WallCat(val label: String, val t: Float, val h: Float, val mat: Mat, val chainH: Float) {
    PORTEUR("Porteur", 0.20f, 2.8f, Mat.PARPAING, 0.20f),
    CLOISON("Cloison", 0.10f, 2.5f, Mat.ENDUIT, 0f),
    FACADE("Façade", 0.25f, 2.8f, Mat.BRIQUE, 0.20f),
    CLOTURE("Clôture", 0.15f, 2.0f, Mat.PARPAING, 0.15f),
    SOUTENEMENT("Soutènement", 0.30f, 2.0f, Mat.BETON, 0f),
    ACROTERE("Acrotère", 0.15f, 0.6f, Mat.BETON, 0f),
    TOLE("Clôture tôle", 0.05f, 2.0f, Mat.TOLE, 0f)
}

data class Wall(
    val id: Long, val ax: Float, val ay: Float, val bx: Float, val by: Float,
    val h: Float = 2.5f, val t: Float = 0.2f, val mat: Mat = Mat.ENDUIT, val tint: Int = -1,
    val chainH: Float = 0f, val chainMat: Mat = Mat.BETON,
    val cat: WallCat = WallCat.PORTEUR, val chainBotH: Float = 0f, val chainExtra: Float = 0.03f
) { val len: Float get() = hypot(bx - ax, by - ay) }

data class Opening(
    val id: Long, val wallId: Long, val t: Float, val type: OType,
    val w: Float, val sill: Float, val h: Float, val mat: Mat, val tint: Int = -1
)

data class Poteau(val id: Long, val x: Float, val y: Float, val size: Float = 0.3f, val depth: Float = 0.3f, val round: Boolean = false, val h: Float = 2.5f, val mat: Mat = Mat.BETON, val tint: Int = -1)

/** Dalle : polygone (points en m), niveau bas z, épaisseur t. */
data class Slab(val id: Long, val pts: List<Pair<Float, Float>>, val z: Float = 0f, val t: Float = 0.15f, val mat: Mat = Mat.BETON, val tint: Int = -1)

data class Roof(
    val enabled: Boolean = false, val type: RoofType = RoofType.GABLE, val ridgeX: Boolean = true,
    val pitch: Float = 30f, val overhang: Float = 0.4f, val thick: Float = 0.15f, val mat: Mat = Mat.TUILE, val tint: Int = -1
)

sealed class Sel {
    data class W(val id: Long) : Sel()
    data class O(val id: Long) : Sel()
    data class C(val id: Long) : Sel()
    data class S(val id: Long) : Sel()
}

val FACADES = listOf("Sud" to 0f, "Ouest" to (PI / 2).toFloat(), "Nord" to PI.toFloat(), "Est" to (3 * PI / 2).toFloat())

private fun r2(v: Float) = (v * 100).roundToInt() / 100f

/** Points de la forme inscrite dans le rectangle défini par les deux coins tracés au doigt. */
fun formePoints(f: Forme, ax: Float, ay: Float, bx: Float, by: Float): List<Pair<Float, Float>> {
    var x1 = bx; var y1 = by
    if (f == Forme.SQUARE) {
        val s = max(abs(bx - ax), abs(by - ay))
        x1 = ax + (if (bx >= ax) s else -s); y1 = ay + (if (by >= ay) s else -s)
    }
    val x0 = min(ax, x1); val xe = max(ax, x1); val y0 = min(ay, y1); val ye = max(ay, y1)
    val cx = (x0 + xe) / 2; val cy = (y0 + ye) / 2; val rx = (xe - x0) / 2; val ry = (ye - y0) / 2
    fun poly(n: Int): List<Pair<Float, Float>> = (0 until n).map { k ->
        val a = -PI / 2 + 2 * PI * k / n
        r2(cx + rx * cos(a).toFloat()) to r2(cy + ry * sin(a).toFloat())
    }
    return when (f) {
        Forme.LINE -> listOf(ax to ay, bx to by)
        Forme.RECT, Forme.SQUARE -> listOf(x0 to y0, xe to y0, xe to ye, x0 to ye)
        Forme.TRIANGLE -> listOf(cx to y0, xe to ye, x0 to ye)
        Forme.RHOMBUS -> listOf(cx to y0, xe to cy, cx to ye, x0 to cy)
        Forme.PENTAGON -> poly(5)
        Forme.HEXAGON -> poly(6)
        Forme.CIRCLE -> poly(20)
        Forme.L -> listOf(x0 to y0, cx to y0, cx to cy, xe to cy, xe to ye, x0 to ye)
    }
}

fun polyArea(pts: List<Pair<Float, Float>>): Float {
    var a = 0f
    for (i in pts.indices) { val j = (i + 1) % pts.size; a += pts[i].first * pts[j].second - pts[j].first * pts[i].second }
    return abs(a) / 2
}

private class Snap(val walls: List<Wall>, val openings: List<Opening>, val columns: List<Poteau>, val slabs: List<Slab>)

class Project {
    val walls = mutableStateListOf<Wall>()
    val openings = mutableStateListOf<Opening>()
    val columns = mutableStateListOf<Poteau>()
    val slabs = mutableStateListOf<Slab>()
    var roof by mutableStateOf(Roof())
    var sel by mutableStateOf<Sel?>(null)
    var tplWall by mutableStateOf(Wall(0, 0f, 0f, 0f, 0f))
    var tplCol by mutableStateOf(Poteau(0, 0f, 0f))
    var tplSlab by mutableStateOf(Slab(0, emptyList()))
    var tplDoor by mutableStateOf(Opening(0, 0, 0.5f, OType.DOOR, 0.9f, 0f, 2.05f, Mat.BOIS))
    var tplWin by mutableStateOf(Opening(0, 0, 0.5f, OType.WINDOW, 1.2f, 0.9f, 1.2f, Mat.PVC))
    private val history = ArrayDeque<Snap>()
    private var nextId = 1L

    private fun snapshot() {
        history.addLast(Snap(walls.toList(), openings.toList(), columns.toList(), slabs.toList()))
        if (history.size > 50) history.removeFirst()
    }

    fun undo() {
        val s = history.removeLastOrNull() ?: return
        walls.clear(); walls.addAll(s.walls)
        openings.clear(); openings.addAll(s.openings)
        columns.clear(); columns.addAll(s.columns)
        slabs.clear(); slabs.addAll(s.slabs)
        sel = null
    }

    fun addWall(w: Wall) { snapshot(); walls.add(w.copy(id = nextId++)) }
    fun addWalls(list: List<Wall>) { snapshot(); list.forEach { walls.add(it.copy(id = nextId++)) } }
    fun addSlab(pts: List<Pair<Float, Float>>) { snapshot(); slabs.add(tplSlab.copy(id = nextId++, pts = pts)) }
    fun addColumn(x: Float, y: Float) {
        val (sx, sy) = snap(x, y); snapshot(); columns.add(tplCol.copy(id = nextId++, x = sx, y = sy))
    }
    fun updateWall(w: Wall) { val i = walls.indexOfFirst { it.id == w.id }; if (i >= 0) walls[i] = w }
    fun updateOpening(o: Opening) { val i = openings.indexOfFirst { it.id == o.id }; if (i >= 0) openings[i] = o }
    fun updateColumn(c: Poteau) { val i = columns.indexOfFirst { it.id == c.id }; if (i >= 0) columns[i] = c }
    fun updateSlab(s: Slab) { val i = slabs.indexOfFirst { it.id == s.id }; if (i >= 0) slabs[i] = s }

    fun deleteSel() {
        when (val s = sel) {
            is Sel.W -> { snapshot(); walls.removeAll { it.id == s.id }; openings.removeAll { it.wallId == s.id } }
            is Sel.O -> { snapshot(); openings.removeAll { it.id == s.id } }
            is Sel.C -> { snapshot(); columns.removeAll { it.id == s.id } }
            is Sel.S -> { snapshot(); slabs.removeAll { it.id == s.id } }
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

    fun setWallLength(id: Long, newLen: Float) {
        val w = walls.firstOrNull { it.id == id } ?: return
        val l = w.len.coerceAtLeast(1e-4f)
        val nx = w.ax + (w.bx - w.ax) / l * newLen
        val ny = w.ay + (w.by - w.ay) / l * newLen
        for (o in walls.toList()) {
            if (o.id == w.id) continue
            if (hypot(o.ax - w.bx, o.ay - w.by) < 0.01f) updateWall(o.copy(ax = nx, ay = ny))
            else if (hypot(o.bx - w.bx, o.by - w.by) < 0.01f) updateWall(o.copy(bx = nx, by = ny))
        }
        updateWall(w.copy(bx = nx, by = ny))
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

    private fun inside(pts: List<Pair<Float, Float>>, x: Float, y: Float): Boolean {
        var c = false; var j = pts.size - 1
        for (i in pts.indices) {
            val xi = pts[i].first; val yi = pts[i].second; val xj = pts[j].first; val yj = pts[j].second
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) c = !c
            j = i
        }
        return c
    }

    fun pick(x: Float, y: Float): Sel? {
        openings.firstOrNull { op -> opCenter(op)?.let { hypot(x - it.first, y - it.second) < op.w / 2 } ?: false }?.let { return Sel.O(it.id) }
        columns.firstOrNull { abs(x - it.x) <= it.size / 2 + 0.1f && abs(y - it.y) <= it.depth / 2 + 0.1f }?.let { return Sel.C(it.id) }
        nearestWall(x, y, 0.35f)?.let { return Sel.W(it.first.id) }
        slabs.lastOrNull { inside(it.pts, x, y) }?.let { return Sel.S(it.id) }
        return null
    }

    fun erase(x: Float, y: Float) {
        pick(x, y)?.let { sel = it; deleteSel() }
    }

    // ---- déplacement d'éléments ----
    private var mvStart = 0f to 0f
    private var mvWall: Wall? = null
    private var mvMode = 0
    private var mvLinked: List<Pair<Wall, Boolean>> = emptyList()
    private var mvCol: Poteau? = null
    private var mvOp: Opening? = null
    private var mvSlab: Slab? = null

    fun moveBegin(x: Float, y: Float): Boolean {
        val s = pick(x, y) ?: return false
        snapshot(); sel = s; mvStart = x to y
        mvWall = null; mvCol = null; mvOp = null; mvSlab = null; mvLinked = emptyList(); mvMode = 0
        when (s) {
            is Sel.W -> {
                val w = walls.first { it.id == s.id }; mvWall = w
                mvMode = when {
                    hypot(x - w.ax, y - w.ay) < 0.3f -> 1
                    hypot(x - w.bx, y - w.by) < 0.3f -> 2
                    else -> 0
                }
                if (mvMode != 0) {
                    val px = if (mvMode == 1) w.ax else w.bx
                    val py = if (mvMode == 1) w.ay else w.by
                    val linked = ArrayList<Pair<Wall, Boolean>>()
                    for (o in walls) {
                        if (o.id == w.id) continue
                        if (hypot(o.ax - px, o.ay - py) < 0.01f) linked.add(o to true)
                        if (hypot(o.bx - px, o.by - py) < 0.01f) linked.add(o to false)
                    }
                    mvLinked = linked
                }
            }
            is Sel.C -> mvCol = columns.first { it.id == s.id }
            is Sel.O -> mvOp = openings.first { it.id == s.id }
            is Sel.S -> mvSlab = slabs.first { it.id == s.id }
        }
        return true
    }

    private fun relink(dx: Float, dy: Float) {
        for ((o, isA) in mvLinked) {
            val cur = walls.firstOrNull { it.id == o.id } ?: continue
            updateWall(if (isA) cur.copy(ax = o.ax + dx, ay = o.ay + dy) else cur.copy(bx = o.bx + dx, by = o.by + dy))
        }
    }

    fun moveTo(x: Float, y: Float) {
        val dx = ((x - mvStart.first) * 10).roundToInt() / 10f
        val dy = ((y - mvStart.second) * 10).roundToInt() / 10f
        mvWall?.let { w ->
            when (mvMode) {
                0 -> updateWall(w.copy(ax = w.ax + dx, ay = w.ay + dy, bx = w.bx + dx, by = w.by + dy))
                1 -> { updateWall(w.copy(ax = w.ax + dx, ay = w.ay + dy)); relink(dx, dy) }
                else -> { updateWall(w.copy(bx = w.bx + dx, by = w.by + dy)); relink(dx, dy) }
            }
        }
        mvCol?.let { updateColumn(it.copy(x = it.x + dx, y = it.y + dy)) }
        mvSlab?.let { s -> updateSlab(s.copy(pts = s.pts.map { (it.first + dx) to (it.second + dy) })) }
        mvOp?.let { o ->
            val wl = walls.firstOrNull { it.id == o.wallId } ?: return
            val ex = wl.bx - wl.ax; val ey = wl.by - wl.ay
            val l2 = (ex * ex + ey * ey).coerceAtLeast(1e-6f)
            val u = ((x - wl.ax) * ex + (y - wl.ay) * ey) / l2
            val half = o.w / 2 / wl.len.coerceAtLeast(1e-4f)
            updateOpening(o.copy(t = u.coerceIn(half, (1 - half).coerceAtLeast(half))))
        }
    }

    /** minX, minY, maxX, maxY en mètres (plan). */
    fun bounds(): FloatArray {
        val xs = ArrayList<Float>(); val ys = ArrayList<Float>()
        for (w in walls) { xs.add(w.ax); xs.add(w.bx); ys.add(w.ay); ys.add(w.by) }
        for (c in columns) { xs.add(c.x); ys.add(c.y) }
        for (s in slabs) for (p in s.pts) { xs.add(p.first); ys.add(p.second) }
        if (xs.isEmpty()) return floatArrayOf(0f, 0f, 10f, 8f)
        return floatArrayOf(xs.min(), ys.min(), xs.max(), ys.max())
    }
}
