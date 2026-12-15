package com.archiplan

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.*
import org.json.JSONArray
import org.json.JSONObject

enum class OType { DOOR, WINDOW }
enum class OShape(val label: String) { RECT("Rectangulaire"), ARCH("Cintrée (voûtée)"), ROUND("Ronde") }
enum class Tool(val label: String) {
    SELECT("Sélection"), MOVE("Déplacer"), PAN("Vue"), WALL("Mur"), SLAB("Dalle"), SURFACE("Gazon/Tapis"),
    COLUMN("Poteau"), DOOR("Porte"), WINDOW("Fenêtre"), STAIR("Escalier"), ENTRY("Marches"), DECO("Déco"), ERASE("Gomme")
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
    PVC("PVC", 0xFFF4F4F2.toInt(), 1f), ALU("Aluminium", 0xFF8C9399.toInt(), 0.5f),
    GAZON("Gazon", 0xFF4C9A3A.toInt(), 0.5f), TAPIS("Tapis", 0xFFB5543A.toInt(), 1f), CARRELAGE("Carrelage", 0xFFE0DCD2.toInt(), 0.8f),
    PARQUET("Parquet", 0xFFC49A6C.toInt(), 0.6f), GRAVIER("Gravier", 0xFFB9B2A5.toInt(), 0.5f), PAVES("Pavés", 0xFFA09A92.toInt(), 0.6f),
    EAU("Eau", 0xFF3FA7D6.toInt(), 1f)
}
val WALL_MATS = listOf(Mat.ENDUIT, Mat.BRIQUE, Mat.PARPAING, Mat.BETON, Mat.PIERRE, Mat.BOIS, Mat.TOLE)
val STRUCT_MATS = listOf(Mat.BETON, Mat.BOIS, Mat.ACIER, Mat.PIERRE, Mat.BRIQUE)
val SLAB_MATS = listOf(Mat.BETON, Mat.BOIS, Mat.PIERRE, Mat.BRIQUE, Mat.ACIER)
val ROOF_MATS = listOf(Mat.TUILE, Mat.ARDOISE, Mat.TOLE, Mat.BAC_ACIER, Mat.BETON, Mat.BOIS)
val FRAME_MATS = listOf(Mat.BOIS, Mat.PVC, Mat.ALU, Mat.ACIER)

/** Dimensions courantes (normes usuelles, en m) pour les portes et fenêtres. */
class StdOpening(val label: String, val type: OType, val w: Float, val h: Float, val sill: Float, val shape: OShape = OShape.RECT)
val STD_OPENINGS = listOf(
    StdOpening("Porte int. 83×204", OType.DOOR, 0.83f, 2.04f, 0f), StdOpening("Porte SDB/WC 73×204", OType.DOOR, 0.73f, 2.04f, 0f),
    StdOpening("Porte d'entrée 90×215", OType.DOOR, 0.90f, 2.15f, 0f), StdOpening("Porte cintrée 90×230", OType.DOOR, 0.90f, 2.30f, 0f, OShape.ARCH),
    StdOpening("Porte-fenêtre 120×215", OType.WINDOW, 1.20f, 2.15f, 0f), StdOpening("Baie vitrée 240×215", OType.WINDOW, 2.40f, 2.15f, 0f),
    StdOpening("Fenêtre 60×60 (WC)", OType.WINDOW, 0.60f, 0.60f, 1.40f), StdOpening("Fenêtre 90×105", OType.WINDOW, 0.90f, 1.05f, 0.95f),
    StdOpening("Fenêtre 120×120", OType.WINDOW, 1.20f, 1.20f, 0.90f), StdOpening("Fenêtre 140×135", OType.WINDOW, 1.40f, 1.35f, 0.90f),
    StdOpening("Fenêtre cintrée 90×140", OType.WINDOW, 0.90f, 1.40f, 0.90f, OShape.ARCH), StdOpening("Fenêtre ronde Ø60", OType.WINDOW, 0.60f, 0.60f, 1.50f, OShape.ROUND)
)
val SURF_MATS = listOf(Mat.GAZON, Mat.TAPIS, Mat.CARRELAGE, Mat.PARQUET, Mat.GRAVIER, Mat.PAVES, Mat.EAU, Mat.BETON)

/** Surfaces décoratives (posées comme des dalles très fines). */
class SurfPreset(val label: String, val mat: Mat, val t: Float, val z: Float)
val SURF_PRESETS = listOf(
    SurfPreset("Gazon", Mat.GAZON, 0.04f, 0f), SurfPreset("Tapis", Mat.TAPIS, 0.02f, 0f),
    SurfPreset("Carrelage", Mat.CARRELAGE, 0.02f, 0f), SurfPreset("Parquet", Mat.PARQUET, 0.02f, 0f),
    SurfPreset("Gravier", Mat.GRAVIER, 0.04f, 0f), SurfPreset("Pavés / terrasse", Mat.PAVES, 0.05f, 0f),
    SurfPreset("Piscine / eau", Mat.EAU, 0.03f, 0f)
)

enum class DecoCat(val label: String) {
    SALON("Salon"), CHAMBRE("Chambre"), CUISINE("Cuisine"), BAIN("Salle d'eau"), JARDIN("Jardin"), EXT("Extérieur")
}

/** Objets de décoration : nom, icône (plan 2D), catégorie, dimensions par défaut (m), rond ou non. */
enum class DecoType(val label: String, val icon: String, val cat: DecoCat, val w: Float, val d: Float, val h: Float, val round: Boolean = false) {
    SOFA("Canapé", "🛋", DecoCat.SALON, 2.0f, 0.9f, 0.85f),
    ARMCHAIR("Fauteuil", "💺", DecoCat.SALON, 0.85f, 0.85f, 0.85f),
    COFFEE_TABLE("Table basse", "▭", DecoCat.SALON, 1.0f, 0.6f, 0.4f),
    TV_UNIT("Meuble TV", "📺", DecoCat.SALON, 1.6f, 0.4f, 0.5f),
    SHELF("Bibliothèque", "📚", DecoCat.SALON, 0.9f, 0.3f, 1.9f),
    DINING("Table à manger", "🍽", DecoCat.SALON, 1.6f, 0.9f, 0.75f),
    CHAIR("Chaise", "💺", DecoCat.SALON, 0.45f, 0.45f, 0.9f),
    BED2("Lit double", "🛏", DecoCat.CHAMBRE, 1.6f, 2.0f, 0.55f),
    BED1("Lit simple", "🛏", DecoCat.CHAMBRE, 0.9f, 2.0f, 0.5f),
    WARDROBE("Armoire", "🚪", DecoCat.CHAMBRE, 1.2f, 0.6f, 2.0f),
    NIGHT("Chevet", "▫", DecoCat.CHAMBRE, 0.45f, 0.4f, 0.5f),
    DESK("Bureau", "🖥", DecoCat.CHAMBRE, 1.4f, 0.7f, 0.75f),
    COUNTER("Plan de travail", "🍳", DecoCat.CUISINE, 2.4f, 0.6f, 0.9f),
    ISLAND("Îlot central", "▭", DecoCat.CUISINE, 1.8f, 0.9f, 0.9f),
    FRIDGE("Réfrigérateur", "🧊", DecoCat.CUISINE, 0.7f, 0.7f, 1.8f),
    STOVE("Cuisinière", "🔥", DecoCat.CUISINE, 0.6f, 0.6f, 0.9f),
    BATH("Baignoire", "🛁", DecoCat.BAIN, 1.7f, 0.75f, 0.55f),
    SHOWER("Douche", "🚿", DecoCat.BAIN, 0.9f, 0.9f, 2.0f),
    WC("WC", "🚽", DecoCat.BAIN, 0.4f, 0.7f, 0.75f),
    BASIN("Lavabo", "🚰", DecoCat.BAIN, 0.6f, 0.5f, 0.85f),
    TREE("Arbre", "🌳", DecoCat.JARDIN, 2.5f, 2.5f, 4.0f, true),
    PALM("Palmier", "🌴", DecoCat.JARDIN, 2.0f, 2.0f, 4.5f, true),
    BUSH("Buisson", "🌿", DecoCat.JARDIN, 1.0f, 1.0f, 0.9f, true),
    HEDGE("Haie", "🌿", DecoCat.JARDIN, 2.0f, 0.6f, 1.2f),
    FLOWERS("Massif de fleurs", "🌷", DecoCat.JARDIN, 1.5f, 0.8f, 0.3f),
    POT("Pot de fleurs", "🌷", DecoCat.JARDIN, 0.4f, 0.4f, 0.5f, true),
    CAR("Voiture", "🚗", DecoCat.EXT, 4.5f, 1.8f, 1.5f),
    PARASOL("Parasol", "⛱", DecoCat.EXT, 2.0f, 2.0f, 2.4f, true),
    LOUNGER("Transat", "🏖", DecoCat.EXT, 0.7f, 1.9f, 0.45f),
    BBQ("Barbecue", "🍖", DecoCat.EXT, 0.9f, 0.5f, 0.9f),
    TABLE_EXT("Table de jardin", "🍽", DecoCat.EXT, 1.4f, 0.9f, 0.75f),
    LAMP("Lampadaire", "💡", DecoCat.EXT, 0.3f, 0.3f, 2.0f, true)
}

data class Deco(val id: Long, val type: DecoType, val x: Float, val y: Float, val w: Float, val d: Float, val h: Float, val rot: Float = 0f, val tint: Int = -1)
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
    val cat: WallCat = WallCat.PORTEUR, val chainBotH: Float = 0f, val chainExtra: Float = 0.03f,
    val chainRound: Boolean = false
) { val len: Float get() = hypot(bx - ax, by - ay) }

data class Opening(
    val id: Long, val wallId: Long, val t: Float, val type: OType,
    val w: Float, val sill: Float, val h: Float, val mat: Mat, val tint: Int = -1, val shape: OShape = OShape.RECT,
    val flipSide: Boolean = false, val flipHinge: Boolean = false
)

data class Poteau(val id: Long, val x: Float, val y: Float, val size: Float = 0.3f, val depth: Float = 0.3f, val round: Boolean = false, val h: Float = 2.5f, val mat: Mat = Mat.BETON, val tint: Int = -1)

/** Dalle : polygone (points en m), niveau bas z, épaisseur t. */
data class Slab(val id: Long, val pts: List<Pair<Float, Float>>, val z: Float = 0f, val t: Float = 0.15f, val mat: Mat = Mat.BETON, val tint: Int = -1, val name: String = "Dalle")

data class Roof(
    val enabled: Boolean = false, val type: RoofType = RoofType.GABLE, val ridgeX: Boolean = true,
    val pitch: Float = 30f, val overhang: Float = 0.4f, val thick: Float = 0.15f, val mat: Mat = Mat.TUILE, val tint: Int = -1
)

sealed class Sel {
    data class W(val id: Long) : Sel()
    data class O(val id: Long) : Sel()
    data class C(val id: Long) : Sel()
    data class S(val id: Long) : Sel()
    data class D(val id: Long) : Sel()
    data class T(val id: Long) : Sel()
}

val FACADES = listOf("Sud" to 0f, "Ouest" to (PI / 2).toFloat(), "Nord" to PI.toFloat(), "Est" to (3 * PI / 2).toFloat())

private inline fun <reified E : Enum<E>> JSONObject.enm(k: String, d: E): E =
    try { enumValueOf<E>(getString(k)) } catch (e: Exception) { d }
private fun JSONObject.fl(k: String, d: Float): Float = if (has(k)) getDouble(k).toFloat() else d
private fun JSONObject.tn(k: String): Int = if (has(k)) getInt(k) else -1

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

private class Snap(val walls: List<Wall>, val openings: List<Opening>, val columns: List<Poteau>, val slabs: List<Slab>, val decos: List<Deco>, val stairs: List<Stair>)

class Project {
    val walls = mutableStateListOf<Wall>()
    val openings = mutableStateListOf<Opening>()
    val columns = mutableStateListOf<Poteau>()
    val slabs = mutableStateListOf<Slab>()
    val decos = mutableStateListOf<Deco>()
    val stairs = mutableStateListOf<Stair>()
    var tplStair by mutableStateOf(stairDefaults(StairKind.STRAIGHT))
    var tplEntry by mutableStateOf(stairDefaults(StairKind.ENTRY))
    var tplSurf by mutableStateOf(Slab(0, emptyList(), z = 0f, t = 0.04f, mat = Mat.GAZON, name = "Gazon"))
    var tplDeco by mutableStateOf(DecoType.SOFA)
    var roof by mutableStateOf(Roof())
    var multi by mutableStateOf<List<Sel>>(emptyList())
    var sel: Sel?
        get() = multi.lastOrNull()
        set(v) { multi = if (v == null) emptyList() else listOf(v) }
    var squareOn by mutableStateOf(true)

    /** Ajoute / retire un élément de la sélection (null = tout désélectionner). */
    fun toggleSel(s: Sel?) {
        multi = when {
            s == null -> emptyList()
            s in multi -> multi - s
            else -> multi + s
        }
    }

    fun selectAll() {
        multi = walls.map { Sel.W(it.id) } + columns.map { Sel.C(it.id) } + slabs.map { Sel.S(it.id) } + decos.map { Sel.D(it.id) } + stairs.map { Sel.T(it.id) }
    }
    var tplWall by mutableStateOf(Wall(0, 0f, 0f, 0f, 0f))
    var tplCol by mutableStateOf(Poteau(0, 0f, 0f))
    var tplSlab by mutableStateOf(Slab(0, emptyList()))
    var tplDoor by mutableStateOf(Opening(0, 0, 0.5f, OType.DOOR, 0.9f, 0f, 2.05f, Mat.BOIS))
    var tplWin by mutableStateOf(Opening(0, 0, 0.5f, OType.WINDOW, 1.2f, 0.9f, 1.2f, Mat.PVC))
    private val history = ArrayDeque<Snap>()
    private var nextId = 1L

    private fun snapshot() {
        history.addLast(Snap(walls.toList(), openings.toList(), columns.toList(), slabs.toList(), decos.toList(), stairs.toList()))
        if (history.size > 50) history.removeFirst()
    }

    fun undo() {
        val s = history.removeLastOrNull() ?: return
        walls.clear(); walls.addAll(s.walls)
        openings.clear(); openings.addAll(s.openings)
        columns.clear(); columns.addAll(s.columns)
        slabs.clear(); slabs.addAll(s.slabs)
        decos.clear(); decos.addAll(s.decos)
        stairs.clear(); stairs.addAll(s.stairs)
        sel = null
    }

    fun addWall(w: Wall) { snapshot(); val id = nextId++; walls.add(w.copy(id = id)); sel = Sel.W(id) }
    fun addWalls(list: List<Wall>) {
        snapshot(); var first = 0L
        list.forEachIndexed { i, w -> val id = nextId++; if (i == 0) first = id; walls.add(w.copy(id = id)) }
        sel = if (list.size == 1) Sel.W(first) else null
    }
    fun addSlab(pts: List<Pair<Float, Float>>) { snapshot(); val id = nextId++; slabs.add(tplSlab.copy(id = id, pts = pts)); sel = Sel.S(id) }
    fun addColumn(x: Float, y: Float) {
        val (sx, sy) = snap(x, y); snapshot()
        val id = nextId++; columns.add(tplCol.copy(id = id, x = sx, y = sy)); sel = Sel.C(id)
    }
    fun updateWall(w: Wall) { val i = walls.indexOfFirst { it.id == w.id }; if (i >= 0) walls[i] = w }
    fun updateOpening(o: Opening) { val i = openings.indexOfFirst { it.id == o.id }; if (i >= 0) openings[i] = o }
    fun updateColumn(c: Poteau) { val i = columns.indexOfFirst { it.id == c.id }; if (i >= 0) columns[i] = c }
    fun addSurface(pts: List<Pair<Float, Float>>) { snapshot(); val id = nextId++; slabs.add(tplSurf.copy(id = id, pts = pts)); sel = Sel.S(id) }
    fun addDeco(x: Float, y: Float) {
        val (sx, sy) = snap(x, y); snapshot()
        val id = nextId++; val t = tplDeco
        decos.add(Deco(id, t, sx, sy, t.w, t.d, t.h)); sel = Sel.D(id)
    }
    fun updateDeco(d: Deco) { val i = decos.indexOfFirst { it.id == d.id }; if (i >= 0) decos[i] = d }
    fun duplicateDeco(id: Long) {
        val d = decos.firstOrNull { it.id == id } ?: return
        snapshot(); val nid = nextId++
        decos.add(d.copy(id = nid, x = d.x + 0.5f, y = d.y + 0.5f)); sel = Sel.D(nid)
    }
    fun updateStair(st: Stair) { val i = stairs.indexOfFirst { it.id == st.id }; if (i >= 0) stairs[i] = st }

    /** Pose un escalier ; les marches d'entrée se calent toutes seules contre le mur touché (devant la porte la plus proche). */
    fun addStair(x: Float, y: Float, entry: Boolean) {
        val tpl = if (entry) tplEntry else tplStair
        val geo = stairGeo(tpl)
        var cx = (x * 10).roundToInt() / 10f; var cy = (y * 10).roundToInt() / 10f; var rot = tpl.rot
        val near = if (tpl.kind.entry) nearestWall(x, y, 1.6f) else null
        if (near != null) {
            val wl = near.first
            val l = wl.len.coerceAtLeast(1e-3f)
            val dx = (wl.bx - wl.ax) / l; val dy = (wl.by - wl.ay) / l
            var pos = near.second * l
            var bestD = 1.0f
            for (o in openings) {
                if (o.wallId != wl.id || o.type != OType.DOOR) continue
                val dd = abs(o.t * l - pos)
                if (dd < bestD) { bestD = dd; pos = o.t * l }
            }
            val qx = wl.ax + dx * pos; val qy = wl.ay + dy * pos
            val side = if ((x - qx) * -dy + (y - qy) * dx >= 0f) 1f else -1f
            val ox = -dy * side; val oy = dx * side
            rot = Math.toDegrees(atan2((-ox).toDouble(), oy.toDouble())).toFloat()
            val dist = wl.t / 2 + geo.hv
            cx = qx + ox * dist; cy = qy + oy * dist
        }
        snapshot()
        val id = nextId++
        stairs.add(tpl.copy(id = id, x = cx, y = cy, rot = rot)); sel = Sel.T(id)
    }

    /** Un point libre, à droite de ce qui existe déjà, pour ajouter un plan sans le superposer. */
    fun freeOrigin(): Pair<Float, Float> {
        if (walls.isEmpty() && columns.isEmpty() && slabs.isEmpty() && decos.isEmpty() && stairs.isEmpty()) return 1f to 1f
        val b = bounds()
        return (b[2] + 3f) to b[1]
    }

    /** Ajoute au projet un plan reconnu sur une image. Une seule action « Retour » l'annule en entier. Retourne un résumé. */
    fun addBuilt(b: BuiltPlan): String {
        snapshot()
        val ids = ArrayList<Long>(); val lens = ArrayList<Float>()
        for (w in b.walls) {
            val cat = if (w.t <= 0.12f) WallCat.CLOISON else WallCat.PORTEUR
            val id = nextId++; ids.add(id)
            lens.add(hypot(w.bx - w.ax, w.by - w.ay))
            walls.add(Wall(id, w.ax, w.ay, w.bx, w.by, h = cat.h, t = w.t, mat = cat.mat, chainH = cat.chainH, cat = cat))
        }
        var nd = 0; var nw = 0
        for (o in b.openings) {
            val wid = ids.getOrNull(o.wall) ?: continue
            val l = lens[o.wall]
            if (l < o.w + 0.1f) continue
            val half = o.w / 2 / l
            val id = nextId++
            val t = o.t.coerceIn(half, 1 - half)
            if (o.window) {
                val big = o.w >= 2.0f
                openings.add(Opening(id, wid, t, OType.WINDOW, o.w, if (big) 0f else 0.9f, if (big) 2.15f else 1.2f, Mat.PVC)); nw++
            } else {
                openings.add(Opening(id, wid, t, OType.DOOR, o.w, 0f, if (o.w > 1.5f) 2.15f else 2.05f, Mat.BOIS)); nd++
            }
        }
        for (c in b.columns) columns.add(Poteau(nextId++, c.x, c.y, c.size, c.depth, c.round, 2.8f, Mat.BETON))
        var nf = 0
        for (d in b.decos) {
            val t = try { DecoType.valueOf(d.type) } catch (e: Exception) { continue }
            decos.add(Deco(nextId++, t, d.x, d.y, d.w, d.d, t.h, d.rot)); nf++
        }
        multi = emptyList()
        val parts = ArrayList<String>()
        parts.add("${b.walls.size} mur(s)")
        if (nd > 0) parts.add("$nd porte(s)")
        if (nw > 0) parts.add("$nw fenêtre(s)")
        if (b.columns.isNotEmpty()) parts.add("${b.columns.size} poteau(x)")
        if (nf > 0) parts.add("$nf meuble(s)")
        return "Plan ajouté : " + parts.joinToString(", ")
    }

    fun updateSlab(s: Slab) { val i = slabs.indexOfFirst { it.id == s.id }; if (i >= 0) slabs[i] = s }

    fun deleteSel() {
        val list = multi
        if (list.isEmpty()) return
        snapshot()
        for (s in list) {
            when (s) {
                is Sel.W -> { walls.removeAll { it.id == s.id }; openings.removeAll { it.wallId == s.id } }
                is Sel.O -> { openings.removeAll { it.id == s.id } }
                is Sel.C -> { columns.removeAll { it.id == s.id } }
                is Sel.S -> { slabs.removeAll { it.id == s.id } }
                is Sel.D -> { decos.removeAll { it.id == s.id } }
                is Sel.T -> { stairs.removeAll { it.id == s.id } }
            }
        }
        multi = emptyList()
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

    fun nearEndpoint(x: Float, y: Float) = walls.any { hypot(x - it.ax, y - it.ay) < 0.2f || hypot(x - it.bx, y - it.by) < 0.2f }

    /** Murs (autres que exceptId) ayant une extrémité en (px,py) ; Boolean = true si c'est leur départ A. */
    fun linkedAt(px: Float, py: Float, exceptId: Long): List<Pair<Wall, Boolean>> {
        val r = ArrayList<Pair<Wall, Boolean>>()
        for (o in walls) {
            if (o.id == exceptId) continue
            if (hypot(o.ax - px, o.ay - py) < 0.02f) r.add(o to true)
            else if (hypot(o.bx - px, o.by - py) < 0.02f) r.add(o to false)
        }
        return r
    }

    /** Déplace une extrémité d'un mur (atB = fin) ; les murs reliés à ce coin suivent. */
    fun moveEnd(id: Long, atB: Boolean, nx: Float, ny: Float) {
        val w = walls.firstOrNull { it.id == id } ?: return
        val px = if (atB) w.bx else w.ax; val py = if (atB) w.by else w.ay
        for ((o, isA) in linkedAt(px, py, id)) updateWall(if (isA) o.copy(ax = nx, ay = ny) else o.copy(bx = nx, by = ny))
        updateWall(if (atB) w.copy(bx = nx, by = ny) else w.copy(ax = nx, ay = ny))
    }

    private fun endNeighbor(w: Wall, atEnd: Boolean): Pair<Wall, Boolean>? {
        val vx = if (atEnd) w.bx else w.ax; val vy = if (atEnd) w.by else w.ay
        var found: Pair<Wall, Boolean>? = null; var count = 0
        for (o in walls) {
            if (o.id == w.id) continue
            if (hypot(o.ax - vx, o.ay - vy) < 0.02f) { count++; found = o to true }
            else if (hypot(o.bx - vx, o.by - vy) < 0.02f) { count++; found = o to false }
        }
        return if (count == 1) found else null
    }

    /** Coupe d'onglet aux coins : [décalage début gauche, début droite, fin gauche, fin droite] le long du mur (m). */
    fun ends(w: Wall): FloatArray {
        val res = floatArrayOf(0f, 0f, 0f, 0f)
        val l = w.len
        if (l < 1e-3f) return res
        val dx = (w.bx - w.ax) / l; val dy = (w.by - w.ay) / l
        val hw = w.t / 2
        for (end in 0..1) {
            val vx = if (end == 0) w.ax else w.bx; val vy = if (end == 0) w.ay else w.by
            val nb = endNeighbor(w, end == 1) ?: continue
            val n = nb.first; val nAtStart = nb.second
            val ol = n.len
            if (ol < 1e-3f) continue
            val ndx = (n.bx - n.ax) / ol; val ndy = (n.by - n.ay) / ol
            val ux = if (end == 0) dx else -dx; val uy = if (end == 0) dy else -dy
            val vdx = if (nAtStart) ndx else -ndx; val vdy = if (nAtStart) ndy else -ndy
            val nwx = -dy; val nwy = dx
            val nnx = -ndy; val nny = ndx
            val cr = dx * ndy - dy * ndx
            if (abs(cr) < 0.05f) continue
            val hn = n.t / 2
            val towardW = if (nwx * vdx + nwy * vdy >= 0) 1f else -1f
            val towardN = if (nnx * ux + nny * uy >= 0) 1f else -1f
            for (side in 0..1) {
                val sW = if (side == 0) 1f else -1f
                val sN = if (sW == towardW) towardN else -towardN
                val p1x = vx + sW * hw * nwx; val p1y = vy + sW * hw * nwy
                val p2x = vx + sN * hn * nnx; val p2y = vy + sN * hn * nny
                val a = ((p2x - p1x) * ndy - (p2y - p1y) * ndx) / cr
                if (abs(a) > 4 * (hw + hn)) continue
                res[if (end == 0) side else 2 + side] = a
            }
        }
        return res
    }

    private fun moveB(w: Wall, nx: Float, ny: Float) {
        for (o in walls.toList()) {
            if (o.id == w.id) continue
            if (hypot(o.ax - w.bx, o.ay - w.by) < 0.01f) updateWall(o.copy(ax = nx, ay = ny))
            else if (hypot(o.bx - w.bx, o.by - w.by) < 0.01f) updateWall(o.copy(bx = nx, by = ny))
        }
        updateWall(w.copy(bx = nx, by = ny))
    }

    fun setWallLength(id: Long, newLen: Float) {
        val w = walls.firstOrNull { it.id == id } ?: return
        val l = w.len.coerceAtLeast(1e-4f)
        moveB(w, w.ax + (w.bx - w.ax) / l * newLen, w.ay + (w.by - w.ay) / l * newLen)
    }

    /** Angle du mur en degrés (0..360), 0 = vers la droite, 90 = vers le bas. */
    fun wallAngle(w: Wall): Float {
        val a = Math.toDegrees(atan2((w.by - w.ay).toDouble(), (w.bx - w.ax).toDouble())).toFloat()
        return ((a % 360f) + 360f) % 360f
    }

    fun setWallAngle(id: Long, deg: Float) {
        val w = walls.firstOrNull { it.id == id } ?: return
        val r = Math.toRadians(deg.toDouble())
        moveB(w, w.ax + w.len * cos(r).toFloat(), w.ay + w.len * sin(r).toFloat())
    }

    class CornerInfo(val atEnd: Boolean, val angle: Float)

    /** Angles (0..180°) entre ce mur et son voisin à chaque extrémité où un seul mur le rejoint. */
    fun cornerAngles(w: Wall): List<CornerInfo> {
        val out = ArrayList<CornerInfo>()
        for (atEnd in listOf(false, true)) {
            val nb = endNeighbor(w, atEnd) ?: continue
            val n = nb.first
            val l = w.len; val ol = n.len
            if (l < 1e-3f || ol < 1e-3f) continue
            val ux = (if (atEnd) w.ax - w.bx else w.bx - w.ax) / l
            val uy = (if (atEnd) w.ay - w.by else w.by - w.ay) / l
            val vx = (if (nb.second) n.bx - n.ax else n.ax - n.bx) / ol
            val vy = (if (nb.second) n.by - n.ay else n.ay - n.by) / ol
            val dot = (ux * vx + uy * vy).coerceIn(-1f, 1f)
            out.add(CornerInfo(atEnd, Math.toDegrees(acos(dot).toDouble()).toFloat()))
        }
        return out
    }

    /** Fait pivoter le mur voisin autour du coin pour obtenir l'angle voulu. */
    fun setCornerAngle(id: Long, atEnd: Boolean, deg: Float) {
        val w = walls.firstOrNull { it.id == id } ?: return
        val nb = endNeighbor(w, atEnd) ?: return
        val n = nb.first; val nStart = nb.second
        val l = w.len; val ol = n.len
        if (l < 1e-3f || ol < 1e-3f) return
        val vx0 = if (atEnd) w.bx else w.ax; val vy0 = if (atEnd) w.by else w.ay
        val ux = (if (atEnd) w.ax - w.bx else w.bx - w.ax) / l
        val uy = (if (atEnd) w.ay - w.by else w.by - w.ay) / l
        val ox = if (nStart) n.bx else n.ax; val oy = if (nStart) n.by else n.ay
        val cr = ux * (oy - vy0) - uy * (ox - vx0)
        val th = Math.toRadians(deg.toDouble()).toFloat() * (if (cr >= 0f) 1f else -1f)
        val c = cos(th); val s = sin(th)
        val fx = vx0 + (ux * c - uy * s) * ol; val fy = vy0 + (ux * s + uy * c) * ol
        for (o in walls.toList()) {
            if (o.id == n.id || o.id == w.id) continue
            if (hypot(o.ax - ox, o.ay - oy) < 0.02f) updateWall(o.copy(ax = fx, ay = fy))
            else if (hypot(o.bx - ox, o.by - oy) < 0.02f) updateWall(o.copy(bx = fx, by = fy))
        }
        updateWall(if (nStart) n.copy(bx = fx, by = fy) else n.copy(ax = fx, ay = fy))
    }

    var viewCenter: Pair<Float, Float> = 5f to 4f

    fun outlineWalls(pts: List<Pair<Float, Float>>, base: Wall, closed: Boolean): List<Wall> {
        val res = ArrayList<Wall>()
        for (i in 0 until (if (closed) pts.size else pts.size - 1)) {
            val a = pts[i]; val b = pts[(i + 1) % pts.size]
            res.add(base.copy(id = 0, ax = a.first, ay = a.second, bx = b.first, by = b.second))
        }
        return res
    }

    private fun moveWallEnd(id: Long, atEnd: Boolean, nx: Float, ny: Float) {
        val w = walls.firstOrNull { it.id == id } ?: return
        val ox = if (atEnd) w.bx else w.ax; val oy = if (atEnd) w.by else w.ay
        for (o in walls.toList()) {
            if (o.id == w.id) continue
            if (hypot(o.ax - ox, o.ay - oy) < 0.01f) updateWall(o.copy(ax = nx, ay = ny))
            else if (hypot(o.bx - ox, o.by - oy) < 0.01f) updateWall(o.copy(bx = nx, by = ny))
        }
        updateWall(if (atEnd) w.copy(bx = nx, by = ny) else w.copy(ax = nx, ay = ny))
    }

    /** Joint deux murs : coin (prolongés ou raccourcis à leur intersection), T, ou raccord bout à bout. */
    fun joinWalls(idA: Long, idB: Long): String {
        val a = walls.firstOrNull { it.id == idA } ?: return "Mur introuvable"
        val b = walls.firstOrNull { it.id == idB } ?: return "Mur introuvable"
        val ad = a.len; val bd = b.len
        if (ad < 1e-3f || bd < 1e-3f) return "Mur trop court"
        val dax = (a.bx - a.ax) / ad; val day = (a.by - a.ay) / ad
        val dbx = (b.bx - b.ax) / bd; val dby = (b.by - b.ay) / bd
        val cr = dax * dby - day * dbx
        if (abs(cr) < 0.02f) {
            var best = Float.MAX_VALUE; var bi = 0; var bj = 0
            for (i in 0..1) for (j in 0..1) {
                val px = if (i == 0) a.ax else a.bx; val py = if (i == 0) a.ay else a.by
                val qx = if (j == 0) b.ax else b.bx; val qy = if (j == 0) b.ay else b.by
                val d = hypot(px - qx, py - qy)
                if (d < best) { best = d; bi = i; bj = j }
            }
            snapshot()
            moveWallEnd(idB, bj == 1, if (bi == 0) a.ax else a.bx, if (bi == 0) a.ay else a.by)
            return "Murs raccordés bout à bout"
        }
        val t = ((b.ax - a.ax) * dby - (b.ay - a.ay) * dbx) / cr
        val u = ((b.ax - a.ax) * day - (b.ay - a.ay) * dax) / cr
        val ix = a.ax + dax * t; val iy = a.ay + day * t
        val aInside = t > 0.05f && t < ad - 0.05f
        val bInside = u > 0.05f && u < bd - 0.05f
        if (aInside && bInside) return "Les murs se croisent au milieu : rien à joindre"
        snapshot()
        if (!aInside) moveWallEnd(idA, t > ad / 2, ix, iy)
        if (!bInside) moveWallEnd(idB, u > bd / 2, ix, iy)
        return if (aInside || bInside) "Murs joints en T" else "Murs joints au coin"
    }

    /** Coupe un mur en deux à une mesure (depuis le début A ou depuis la fin B). */
    fun cutWall(id: Long, dist: Float, fromEnd: Boolean): String {
        val w = walls.firstOrNull { it.id == id } ?: return "Mur introuvable"
        val l = w.len
        val d = if (fromEnd) l - dist else dist
        if (d < 0.1f || d > l - 0.1f) return "Mesure hors du mur (0 à %.2f m)".format(l)
        snapshot()
        val k = d / l
        val cx = r2(w.ax + (w.bx - w.ax) * k); val cy = r2(w.ay + (w.by - w.ay) * k)
        val first = w.copy(bx = cx, by = cy)
        val second = w.copy(id = nextId++, ax = cx, ay = cy)
        updateWall(first); walls.add(second)
        for (o in openings.toList()) {
            if (o.wallId != id) continue
            val pos = o.t * l
            val onFirst = pos <= d
            val newLen = if (onFirst) d else l - d
            val half = o.w / 2 / newLen
            if (half > 0.5f) { openings.remove(o); continue }
            val nt = (if (onFirst) pos / d else (pos - d) / (l - d)).coerceIn(half, 1 - half)
            updateOpening(if (onFirst) o.copy(t = nt) else o.copy(wallId = second.id, t = nt))
        }
        multi = listOf(Sel.W(first.id))
        return "Mur coupé : %.2f m + %.2f m".format(d, l - d)
    }

    private fun clipHalf(pts: List<Pair<Float, Float>>, vertical: Boolean, c: Float, keepLess: Boolean): List<Pair<Float, Float>> {
        fun ins(p: Pair<Float, Float>): Boolean {
            val v = if (vertical) p.first else p.second
            return if (keepLess) v <= c + 1e-4f else v >= c - 1e-4f
        }
        fun inter(a: Pair<Float, Float>, b: Pair<Float, Float>): Pair<Float, Float> {
            return if (vertical) {
                val t = (c - a.first) / (b.first - a.first)
                c to (a.second + (b.second - a.second) * t)
            } else {
                val t = (c - a.second) / (b.second - a.second)
                (a.first + (b.first - a.first) * t) to c
            }
        }
        val out = ArrayList<Pair<Float, Float>>()
        for (i in pts.indices) {
            val cur = pts[i]; val prev = pts[(i + pts.size - 1) % pts.size]
            val ci = ins(cur); val pi = ins(prev)
            if (ci) { if (!pi) out.add(inter(prev, cur)); out.add(cur) } else if (pi) out.add(inter(prev, cur))
        }
        return out.map { r2(it.first) to r2(it.second) }
    }

    /** Coupe une dalle en deux : ligne verticale (depuis la gauche) ou horizontale (depuis le haut). */
    fun cutSlab(id: Long, dist: Float, vertical: Boolean): String {
        val sl = slabs.firstOrNull { it.id == id } ?: return "Dalle introuvable"
        val lo = if (vertical) sl.pts.minOf { it.first } else sl.pts.minOf { it.second }
        val hi = if (vertical) sl.pts.maxOf { it.first } else sl.pts.maxOf { it.second }
        val c = lo + dist
        if (dist < 0.1f || c > hi - 0.1f) return "Mesure hors de la dalle (0 à %.2f m)".format(hi - lo)
        val a = clipHalf(sl.pts, vertical, c, true)
        val b = clipHalf(sl.pts, vertical, c, false)
        if (a.size < 3 || b.size < 3) return "Coupe impossible"
        snapshot()
        val i = slabs.indexOfFirst { it.id == id }
        slabs[i] = sl.copy(pts = a)
        slabs.add(sl.copy(id = nextId++, pts = b))
        multi = listOf(Sel.S(id))
        return "Dalle coupée à %.2f m".format(dist)
    }

    class Joint(val x: Float, val y: Float, val ux: Float, val uy: Float, val vx: Float, val vy: Float, val angle: Float, val idA: Long, val idB: Long)

    /** Tous les coins où exactement deux murs se rejoignent (une fois par coin). */
    fun joints(): List<Joint> {
        val out = ArrayList<Joint>()
        for (w in walls) {
            for (atEnd in listOf(false, true)) {
                val nb = endNeighbor(w, atEnd) ?: continue
                val n = nb.first
                if (n.id < w.id) continue
                val l = w.len; val ol = n.len
                if (l < 1e-3f || ol < 1e-3f) continue
                val ux = (if (atEnd) w.ax - w.bx else w.bx - w.ax) / l
                val uy = (if (atEnd) w.ay - w.by else w.by - w.ay) / l
                val vx = (if (nb.second) n.bx - n.ax else n.ax - n.bx) / ol
                val vy = (if (nb.second) n.by - n.ay else n.ay - n.by) / ol
                val ang = Math.toDegrees(acos((ux * vx + uy * vy).coerceIn(-1f, 1f).toDouble())).toFloat()
                out.add(Joint(if (atEnd) w.bx else w.ax, if (atEnd) w.by else w.ay, ux, uy, vx, vy, ang, w.id, n.id))
            }
        }
        return out
    }

    /** Équerre auto : si on part d'un coin existant, aimante le tracé à 90° (ou dans le prolongement). */
    fun squareSnap(ax: Float, ay: Float, x: Float, y: Float): Triple<Float, Float, Boolean>? {
        val dx = x - ax; val dy = y - ay
        val len = hypot(dx, dy)
        if (len < 0.3f) return null
        val len10 = ((len * 10).roundToInt() / 10f).coerceAtLeast(0.1f)
        for (o in walls) {
            val atA = hypot(o.ax - ax, o.ay - ay) < 0.02f
            val atB = hypot(o.bx - ax, o.by - ay) < 0.02f
            if (!atA && !atB) continue
            val l = o.len
            if (l < 1e-3f) continue
            var nx = (o.bx - o.ax) / l; var ny = (o.by - o.ay) / l
            if (atB) { nx = -nx; ny = -ny }
            val dot = (dx * nx + dy * ny) / len
            if (abs(dot) < 0.12f) {
                val sgn = if (dx * -ny + dy * nx >= 0f) 1f else -1f
                return Triple(ax + sgn * -ny * len10, ay + sgn * nx * len10, true)
            }
            if (abs(dot) > 0.993f) {
                val sgn = if (dot >= 0f) 1f else -1f
                return Triple(ax + sgn * nx * len10, ay + sgn * ny * len10, false)
            }
        }
        return null
    }

    // ---- Ajouter / Soustraire ----
    var subtractOn by mutableStateOf(false)

    private fun segParam(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float, dx: Float, dy: Float): Float? {
        val rx = bx - ax; val ry = by - ay; val sx = dx - cx; val sy = dy - cy
        val den = rx * sy - ry * sx
        if (abs(den) < 1e-9f) return null
        val qx = cx - ax; val qy = cy - ay
        val t = (qx * sy - qy * sx) / den
        val u = (qx * ry - qy * rx) / den
        return if (t > 0f && t < 1f && u >= 0f && u <= 1f) t else null
    }

    /** Retire des murs la partie qui se trouve dans la forme (démolition) ; les ouvertures suivent ou disparaissent. */
    fun subtractFromWalls(pts: List<Pair<Float, Float>>): String {
        if (pts.size < 3) return "Forme invalide"
        snapshot()
        var changed = 0
        for (w in walls.toList()) {
            val l = w.len
            if (l < 1e-3f) continue
            val ts = ArrayList<Float>(); ts.add(0f); ts.add(1f)
            for (i in pts.indices) {
                val a = pts[i]; val b = pts[(i + 1) % pts.size]
                segParam(w.ax, w.ay, w.bx, w.by, a.first, a.second, b.first, b.second)?.let { ts.add(it) }
            }
            ts.sort()
            val keep = ArrayList<Pair<Float, Float>>()
            for (i in 0 until ts.size - 1) {
                val t0 = ts[i]; val t1 = ts[i + 1]
                if (t1 - t0 < 1e-4f) continue
                val tm = (t0 + t1) / 2
                if (!inside(pts, w.ax + (w.bx - w.ax) * tm, w.ay + (w.by - w.ay) * tm)) keep.add(t0 to t1)
            }
            val merged = ArrayList<Pair<Float, Float>>()
            for (k in keep) {
                if (merged.isNotEmpty() && abs(merged[merged.size - 1].second - k.first) < 1e-4f) merged[merged.size - 1] = merged[merged.size - 1].first to k.second
                else merged.add(k)
            }
            if (merged.size == 1 && merged[0].first < 1e-4f && merged[0].second > 1f - 1e-4f) continue
            changed++
            val ids = ArrayList<Long>()
            walls.removeAll { it.id == w.id }
            for ((idx, seg) in merged.withIndex()) {
                val nid = if (idx == 0) w.id else nextId++
                ids.add(nid)
                walls.add(w.copy(id = nid,
                    ax = r2(w.ax + (w.bx - w.ax) * seg.first), ay = r2(w.ay + (w.by - w.ay) * seg.first),
                    bx = r2(w.ax + (w.bx - w.ax) * seg.second), by = r2(w.ay + (w.by - w.ay) * seg.second)))
            }
            for (o in openings.toList()) {
                if (o.wallId != w.id) continue
                val half = o.w / 2 / l
                var placed = false
                for ((idx, seg) in merged.withIndex()) {
                    if (o.t - half >= seg.first - 1e-4f && o.t + half <= seg.second + 1e-4f) {
                        updateOpening(o.copy(wallId = ids[idx], t = ((o.t - seg.first) / (seg.second - seg.first)).coerceIn(0.01f, 0.99f)))
                        placed = true; break
                    }
                }
                if (!placed) openings.remove(o)
            }
        }
        if (changed == 0) { history.removeLast(); return "La forme ne touche aucun mur" }
        multi = emptyList()
        return "$changed mur(s) modifié(s) : partie dans la forme retirée"
    }

    private fun isConvex(p: List<Pair<Float, Float>>): Boolean {
        var sign = 0
        for (i in p.indices) {
            val a = p[i]; val b = p[(i + 1) % p.size]; val c = p[(i + 2) % p.size]
            val cr = (b.first - a.first) * (c.second - b.second) - (b.second - a.second) * (c.first - b.first)
            if (abs(cr) < 1e-6f) continue
            val sg = if (cr > 0) 1 else -1
            if (sign == 0) sign = sg else if (sg != sign) return false
        }
        return true
    }

    private fun earClip(p: List<Pair<Float, Float>>): List<List<Pair<Float, Float>>> {
        val n = p.size
        if (n < 3) return emptyList()
        val idx = (0 until n).toMutableList()
        if (polyAreaSigned(p) < 0) idx.reverse()
        val out = ArrayList<List<Pair<Float, Float>>>()
        var guard = 0
        while (idx.size > 3 && guard++ < 2000) {
            var clipped = false
            for (k in idx.indices) {
                val a = idx[(k + idx.size - 1) % idx.size]; val b = idx[k]; val c = idx[(k + 1) % idx.size]
                val cr = (p[b].first - p[a].first) * (p[c].second - p[a].second) - (p[b].second - p[a].second) * (p[c].first - p[a].first)
                if (cr <= 1e-6f) continue
                var hit = false
                for (m in idx) {
                    if (m == a || m == b || m == c) continue
                    if (inside(listOf(p[a], p[b], p[c]), p[m].first, p[m].second)) { hit = true; break }
                }
                if (hit) continue
                out.add(listOf(p[a], p[b], p[c])); idx.removeAt(k); clipped = true; break
            }
            if (!clipped) break
        }
        if (idx.size == 3) out.add(listOf(p[idx[0]], p[idx[1]], p[idx[2]]))
        return out
    }

    private fun polyAreaSigned(p: List<Pair<Float, Float>>): Float {
        var a = 0f
        for (i in p.indices) { val j = (i + 1) % p.size; a += p[i].first * p[j].second - p[j].first * p[i].second }
        return a / 2
    }

    /** Découpe un polygone par la droite (a→b) : garde le côté intérieur (gauche) ou extérieur. */
    private fun clipSide(poly: List<Pair<Float, Float>>, a: Pair<Float, Float>, b: Pair<Float, Float>, keepInside: Boolean): List<Pair<Float, Float>> {
        fun f(p: Pair<Float, Float>) = (b.first - a.first) * (p.second - a.second) - (b.second - a.second) * (p.first - a.first)
        val out = ArrayList<Pair<Float, Float>>()
        for (i in poly.indices) {
            val cur = poly[i]; val prev = poly[(i + poly.size - 1) % poly.size]
            val fc = if (keepInside) f(cur) else -f(cur)
            val fp = if (keepInside) f(prev) else -f(prev)
            if (fc >= 0f) {
                if (fp < 0f) { val t = fp / (fp - fc); out.add((prev.first + (cur.first - prev.first) * t) to (prev.second + (cur.second - prev.second) * t)) }
                out.add(cur)
            } else if (fp >= 0f) {
                val t = fp / (fp - fc); out.add((prev.first + (cur.first - prev.first) * t) to (prev.second + (cur.second - prev.second) * t))
            }
        }
        return out
    }

    private fun diffConvex(subject: List<Pair<Float, Float>>, clipIn: List<Pair<Float, Float>>): List<List<Pair<Float, Float>>> {
        val clip = if (polyAreaSigned(clipIn) < 0) clipIn.reversed() else clipIn
        var rest = subject
        val pieces = ArrayList<List<Pair<Float, Float>>>()
        for (i in clip.indices) {
            if (rest.size < 3) break
            val a = clip[i]; val b = clip[(i + 1) % clip.size]
            val outside = clipSide(rest, a, b, false)
            if (outside.size >= 3 && polyArea(outside) > 1e-3f) pieces.add(outside)
            rest = clipSide(rest, a, b, true)
        }
        return pieces
    }

    /** Retire une forme des dalles (ou des surfaces gazon/tapis si surfaces = true). */
    fun subtractFromSlabs(pts: List<Pair<Float, Float>>, surfaces: Boolean): String {
        if (pts.size < 3) return "Forme invalide"
        val parts = if (isConvex(pts)) listOf(pts) else earClip(pts)
        val targets = slabs.filter { (it.name != "Dalle") == surfaces }
        if (parts.isEmpty() || targets.isEmpty()) return "Rien à soustraire"
        snapshot()
        var changed = 0
        for (sl in targets) {
            var pieces: List<List<Pair<Float, Float>>> = listOf(sl.pts)
            for (part in parts) {
                val next = ArrayList<List<Pair<Float, Float>>>()
                for (pc in pieces) next.addAll(diffConvex(pc, part))
                pieces = next
            }
            val a1 = pieces.fold(0f) { acc, pc -> acc + polyArea(pc) }
            if (abs(polyArea(sl.pts) - a1) < 1e-3f) continue
            changed++
            val i = slabs.indexOfFirst { it.id == sl.id }
            if (i >= 0) slabs.removeAt(i)
            pieces.filter { it.size >= 3 && polyArea(it) > 0.01f }.forEachIndexed { k, pc ->
                val rounded = pc.map { r2(it.first) to r2(it.second) }
                slabs.add(if (k == 0) sl.copy(pts = rounded) else sl.copy(id = nextId++, pts = rounded))
            }
        }
        if (changed == 0) { history.removeLast(); return "La forme ne touche aucune surface" }
        multi = emptyList()
        return "$changed élément(s) découpé(s)"
    }

    /** Longueur (X) et largeur (Y) d'une dalle ou surface : redimensionne depuis le coin haut-gauche. */
    fun resizeSlab(id: Long, newW: Float?, newD: Float?) {
        val sl = slabs.firstOrNull { it.id == id } ?: return
        val x0 = sl.pts.minOf { it.first }; val y0 = sl.pts.minOf { it.second }
        val w0 = (sl.pts.maxOf { it.first } - x0).coerceAtLeast(0.01f); val d0 = (sl.pts.maxOf { it.second } - y0).coerceAtLeast(0.01f)
        val kx = if (newW != null && newW > 0.05f) newW / w0 else 1f
        val ky = if (newD != null && newD > 0.05f) newD / d0 else 1f
        updateSlab(sl.copy(pts = sl.pts.map { (x0 + (it.first - x0) * kx) to (y0 + (it.second - y0) * ky) }))
    }

    // ---- sauvegarde / chargement (JSON) ----
    fun toJson(): String {
        val root = JSONObject()
        root.put("version", 1)
        root.put("nextId", nextId)
        val wa = JSONArray()
        for (w in walls) {
            val o = JSONObject()
            o.put("id", w.id); o.put("ax", w.ax.toDouble()); o.put("ay", w.ay.toDouble())
            o.put("bx", w.bx.toDouble()); o.put("by", w.by.toDouble())
            o.put("h", w.h.toDouble()); o.put("t", w.t.toDouble()); o.put("mat", w.mat.name); o.put("tint", w.tint)
            o.put("chainH", w.chainH.toDouble()); o.put("chainMat", w.chainMat.name); o.put("cat", w.cat.name)
            o.put("chainBotH", w.chainBotH.toDouble()); o.put("chainExtra", w.chainExtra.toDouble()); o.put("chainRound", w.chainRound)
            wa.put(o)
        }
        root.put("walls", wa)
        val oa = JSONArray()
        for (op in openings) {
            val o = JSONObject()
            o.put("id", op.id); o.put("wallId", op.wallId); o.put("t", op.t.toDouble()); o.put("type", op.type.name)
            o.put("w", op.w.toDouble()); o.put("sill", op.sill.toDouble()); o.put("h", op.h.toDouble())
            o.put("mat", op.mat.name); o.put("tint", op.tint); o.put("shape", op.shape.name)
            o.put("flipSide", op.flipSide); o.put("flipHinge", op.flipHinge)
            oa.put(o)
        }
        root.put("openings", oa)
        val ca = JSONArray()
        for (c in columns) {
            val o = JSONObject()
            o.put("id", c.id); o.put("x", c.x.toDouble()); o.put("y", c.y.toDouble())
            o.put("size", c.size.toDouble()); o.put("depth", c.depth.toDouble()); o.put("round", c.round)
            o.put("h", c.h.toDouble()); o.put("mat", c.mat.name); o.put("tint", c.tint)
            ca.put(o)
        }
        root.put("columns", ca)
        val sa = JSONArray()
        for (sl in slabs) {
            val o = JSONObject()
            val pa = JSONArray()
            for (pt in sl.pts) { pa.put(pt.first.toDouble()); pa.put(pt.second.toDouble()) }
            o.put("id", sl.id); o.put("pts", pa); o.put("z", sl.z.toDouble()); o.put("t", sl.t.toDouble())
            o.put("mat", sl.mat.name); o.put("tint", sl.tint); o.put("name", sl.name)
            sa.put(o)
        }
        root.put("slabs", sa)
        val da = JSONArray()
        for (dc in decos) {
            val o = JSONObject()
            o.put("id", dc.id); o.put("type", dc.type.name); o.put("x", dc.x.toDouble()); o.put("y", dc.y.toDouble())
            o.put("w", dc.w.toDouble()); o.put("d", dc.d.toDouble()); o.put("h", dc.h.toDouble()); o.put("rot", dc.rot.toDouble()); o.put("tint", dc.tint)
            da.put(o)
        }
        root.put("decos", da)
        val ta = JSONArray()
        for (st in stairs) {
            val o = JSONObject()
            o.put("id", st.id); o.put("kind", st.kind.name); o.put("x", st.x.toDouble()); o.put("y", st.y.toDouble()); o.put("rot", st.rot.toDouble())
            o.put("w", st.w.toDouble()); o.put("steps", st.steps); o.put("tread", st.tread.toDouble()); o.put("rise", st.rise.toDouble())
            o.put("landing", st.landing.toDouble()); o.put("mirror", st.mirror); o.put("rail", st.rail)
            o.put("mat", st.mat.name); o.put("tint", st.tint)
            ta.put(o)
        }
        root.put("stairs", ta)
        val r = JSONObject()
        r.put("enabled", roof.enabled); r.put("type", roof.type.name); r.put("ridgeX", roof.ridgeX)
        r.put("pitch", roof.pitch.toDouble()); r.put("overhang", roof.overhang.toDouble()); r.put("thick", roof.thick.toDouble())
        r.put("mat", roof.mat.name); r.put("tint", roof.tint)
        root.put("roof", r)
        return root.toString()
    }

    fun fromJson(txt: String) {
        val root = JSONObject(txt)
        walls.clear(); openings.clear(); columns.clear(); slabs.clear(); decos.clear(); stairs.clear(); history.clear(); multi = emptyList()
        var maxId = 0L
        root.optJSONArray("walls")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                walls.add(Wall(
                    id = o.getLong("id"), ax = o.fl("ax", 0f), ay = o.fl("ay", 0f), bx = o.fl("bx", 0f), by = o.fl("by", 0f),
                    h = o.fl("h", 2.5f), t = o.fl("t", 0.2f), mat = o.enm("mat", Mat.ENDUIT), tint = o.tn("tint"),
                    chainH = o.fl("chainH", 0f), chainMat = o.enm("chainMat", Mat.BETON), cat = o.enm("cat", WallCat.PORTEUR),
                    chainBotH = o.fl("chainBotH", 0f), chainExtra = o.fl("chainExtra", 0.03f),
                    chainRound = o.optBoolean("chainRound", false)))
                maxId = max(maxId, o.getLong("id"))
            }
        }
        root.optJSONArray("openings")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                openings.add(Opening(
                    id = o.getLong("id"), wallId = o.getLong("wallId"), t = o.fl("t", 0.5f), type = o.enm("type", OType.DOOR),
                    w = o.fl("w", 0.9f), sill = o.fl("sill", 0f), h = o.fl("h", 2.05f), mat = o.enm("mat", Mat.BOIS), tint = o.tn("tint"),
                    shape = o.enm("shape", OShape.RECT),
                    flipSide = o.optBoolean("flipSide", false), flipHinge = o.optBoolean("flipHinge", false)))
                maxId = max(maxId, o.getLong("id"))
            }
        }
        root.optJSONArray("columns")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                columns.add(Poteau(
                    id = o.getLong("id"), x = o.fl("x", 0f), y = o.fl("y", 0f), size = o.fl("size", 0.3f), depth = o.fl("depth", 0.3f),
                    round = o.optBoolean("round", false), h = o.fl("h", 2.5f), mat = o.enm("mat", Mat.BETON), tint = o.tn("tint")))
                maxId = max(maxId, o.getLong("id"))
            }
        }
        root.optJSONArray("slabs")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val pa = o.getJSONArray("pts")
                val pts = ArrayList<Pair<Float, Float>>()
                var k = 0
                while (k + 1 < pa.length()) { pts.add(pa.getDouble(k).toFloat() to pa.getDouble(k + 1).toFloat()); k += 2 }
                slabs.add(Slab(
                    id = o.getLong("id"), pts = pts, z = o.fl("z", 0f), t = o.fl("t", 0.15f),
                    mat = o.enm("mat", Mat.BETON), tint = o.tn("tint"), name = o.optString("name", "Dalle")))
                maxId = max(maxId, o.getLong("id"))
            }
        }
        root.optJSONArray("decos")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val t = o.enm("type", DecoType.SOFA)
                decos.add(Deco(
                    id = o.getLong("id"), type = t, x = o.fl("x", 0f), y = o.fl("y", 0f),
                    w = o.fl("w", t.w), d = o.fl("d", t.d), h = o.fl("h", t.h), rot = o.fl("rot", 0f), tint = o.tn("tint")))
                maxId = max(maxId, o.getLong("id"))
            }
        }
        root.optJSONArray("stairs")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val k = o.enm("kind", StairKind.STRAIGHT)
                val df = stairDefaults(k)
                stairs.add(Stair(
                    id = o.getLong("id"), kind = k, x = o.fl("x", 0f), y = o.fl("y", 0f), rot = o.fl("rot", 0f),
                    w = o.fl("w", df.w), steps = o.optInt("steps", df.steps).coerceIn(1, 60), tread = o.fl("tread", df.tread), rise = o.fl("rise", df.rise),
                    landing = o.fl("landing", df.landing), mirror = o.optBoolean("mirror", false), rail = o.optBoolean("rail", df.rail),
                    mat = o.enm("mat", Mat.BETON), tint = o.tn("tint")))
                maxId = max(maxId, o.getLong("id"))
            }
        }
        root.optJSONObject("roof")?.let { r ->
            roof = Roof(
                enabled = r.optBoolean("enabled", false), type = r.enm("type", RoofType.GABLE), ridgeX = r.optBoolean("ridgeX", true),
                pitch = r.fl("pitch", 30f), overhang = r.fl("overhang", 0.4f), thick = r.fl("thick", 0.15f),
                mat = r.enm("mat", Mat.TUILE), tint = r.tn("tint"))
        }
        nextId = max(root.optLong("nextId", 1L), maxId + 1)
    }

    fun addOpening(x: Float, y: Float, type: OType): Boolean {
        val (wl, t) = nearestWall(x, y, 0.5f) ?: return false
        val tpl = if (type == OType.DOOR) tplDoor else tplWin
        if (wl.len < tpl.w + 0.1f) return false
        val half = tpl.w / 2 / wl.len
        snapshot()
        val id = nextId++
        openings.add(tpl.copy(id = id, wallId = wl.id, t = t.coerceIn(half, 1 - half)))
        sel = Sel.O(id)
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
        decos.lastOrNull { d ->
            val r = -Math.toRadians(d.rot.toDouble())
            val dx = x - d.x; val dy = y - d.y
            val u = dx * cos(r).toFloat() - dy * sin(r).toFloat()
            val v = dx * sin(r).toFloat() + dy * cos(r).toFloat()
            abs(u) <= d.w / 2 + 0.05f && abs(v) <= d.d / 2 + 0.05f
        }?.let { return Sel.D(it.id) }
        stairs.lastOrNull { st ->
            val g = stairGeo(st)
            val r = -Math.toRadians(st.rot.toDouble())
            val dx = x - st.x; val dy = y - st.y
            val u = dx * cos(r).toFloat() - dy * sin(r).toFloat()
            val v = dx * sin(r).toFloat() + dy * cos(r).toFloat()
            abs(u) <= g.hu + 0.05f && abs(v) <= g.hv + 0.05f
        }?.let { return Sel.T(it.id) }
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
    private var mvDeco: Deco? = null
    private var mvStair: Stair? = null

    fun moveBegin(x: Float, y: Float): Boolean {
        val s = pick(x, y) ?: return false
        snapshot(); sel = s; mvStart = x to y
        mvWall = null; mvCol = null; mvOp = null; mvSlab = null; mvDeco = null; mvStair = null; mvLinked = emptyList(); mvMode = 0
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
            is Sel.D -> mvDeco = decos.first { it.id == s.id }
            is Sel.T -> mvStair = stairs.first { it.id == s.id }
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
        mvDeco?.let { updateDeco(it.copy(x = it.x + dx, y = it.y + dy)) }
        mvStair?.let { updateStair(it.copy(x = it.x + dx, y = it.y + dy)) }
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
        for (d in decos) { xs.add(d.x - d.w / 2); xs.add(d.x + d.w / 2); ys.add(d.y - d.d / 2); ys.add(d.y + d.d / 2) }
        for (st in stairs) {
            val g = stairGeo(st); val r = Math.toRadians(st.rot.toDouble()); val cr = cos(r).toFloat(); val sr = sin(r).toFloat()
            for (a in listOf(-1f, 1f)) for (b in listOf(-1f, 1f)) {
                val u = a * g.hu; val v = b * g.hv
                xs.add(st.x + u * cr - v * sr); ys.add(st.y + u * sr + v * cr)
            }
        }
        if (xs.isEmpty()) return floatArrayOf(0f, 0f, 10f, 8f)
        return floatArrayOf(xs.min(), ys.min(), xs.max(), ys.max())
    }
}
