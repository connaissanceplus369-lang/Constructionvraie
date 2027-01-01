package com.archiplan

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.*
import org.json.JSONArray
import org.json.JSONObject

enum class OType { DOOR, WINDOW }
/** Fonctionnement d'une porte ou d'une fenêtre : un battant, deux battants, coulissant ou fixe (fenêtre seulement). */
enum class OKind(val label: String) { BATTANT("Battant"), DOUBLE("Double (2 battants)"), COULISSANT("Coulissant"), FIXE("Fixe") }
enum class OShape(val label: String) { RECT("Rectangulaire"), ARCH("Cintrée (voûtée)"), ROUND("Ronde") }
enum class Tool(val label: String) {
    SELECT("Sélection"), MOVE("Déplacer"), PAN("Vue"), WALL("Mur"), SLAB("Dalle"), SURFACE("Gazon/Tapis"),
    COLUMN("Poteau"), DOOR("Porte"), WINDOW("Fenêtre"), STAIR("Escalier"), ENTRY("Marches"), DECO("Déco"), ERASE("Gomme"),
    DUPLICATE("Dupliquer"), MEASURE("Règle"), TEXT("Texte"), PEG("Piquet"), TRANSFORM("Transformer"),
    DRAW("Dessin"), TRIM("Ajuster"), BEAM("Poutre"), RAIL("Garde-corps"), TERRAIN("Terrain"), SECTION("Coupe")
}

/** Façons d'aligner plusieurs éléments les uns sur les autres. */
enum class AlignMode(val label: String) {
    LEFT("À gauche"), CENTER_X("Centrés"), RIGHT("À droite"), TOP("En haut"), CENTER_Y("Au milieu"), BOTTOM("En bas")
}
enum class Forme(val label: String) {
    LINE("Ligne libre"), RECT("Rectangle"), SQUARE("Carré"), TRIANGLE("Triangle"), RHOMBUS("Losange"),
    PENTAGON("Pentagone"), HEXAGON("Hexagone"), CIRCLE("Cercle"), L("Forme en L")
}
enum class RoofType(val label: String) { FLAT("Terrasse"), SHED("1 pente"), GABLE("2 pentes"), HIP("4 pentes") }

/** Style d'affichage de la maison en 3D : « Moderne » = murs blancs, bandeaux gris, menuiseries noires, portes en bois sombre. */
enum class HouseStyle(val label: String) { CLASSIC("Classique"), MODERN("Moderne") }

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
class StdOpening(val label: String, val type: OType, val w: Float, val h: Float, val sill: Float, val shape: OShape = OShape.RECT, val kind: OKind = OKind.BATTANT)
val STD_OPENINGS = listOf(
    StdOpening("Porte int. 83×204", OType.DOOR, 0.83f, 2.04f, 0f), StdOpening("Porte SDB/WC 73×204", OType.DOOR, 0.73f, 2.04f, 0f),
    StdOpening("Porte d'entrée 90×215", OType.DOOR, 0.90f, 2.15f, 0f), StdOpening("Porte cintrée 90×230", OType.DOOR, 0.90f, 2.30f, 0f, OShape.ARCH),
    StdOpening("Porte-fenêtre 120×215", OType.WINDOW, 1.20f, 2.15f, 0f), StdOpening("Baie vitrée 240×215", OType.WINDOW, 2.40f, 2.15f, 0f),
    StdOpening("Fenêtre 60×60 (WC)", OType.WINDOW, 0.60f, 0.60f, 1.40f), StdOpening("Fenêtre 90×105", OType.WINDOW, 0.90f, 1.05f, 0.95f),
    StdOpening("Fenêtre 120×120", OType.WINDOW, 1.20f, 1.20f, 0.90f), StdOpening("Fenêtre 140×135", OType.WINDOW, 1.40f, 1.35f, 0.90f),
    StdOpening("Fenêtre cintrée 90×140", OType.WINDOW, 0.90f, 1.40f, 0.90f, OShape.ARCH), StdOpening("Fenêtre ronde Ø60", OType.WINDOW, 0.60f, 0.60f, 1.50f, OShape.ROUND),
    StdOpening("Porte double 160×215", OType.DOOR, 1.60f, 2.15f, 0f, OShape.RECT, OKind.DOUBLE),
    StdOpening("Porte coulissante 200×215", OType.DOOR, 2.00f, 2.15f, 0f, OShape.RECT, OKind.COULISSANT),
    StdOpening("Fenêtre double 140×135", OType.WINDOW, 1.40f, 1.35f, 0.90f, OShape.RECT, OKind.DOUBLE),
    StdOpening("Fenêtre coulissante 180×120", OType.WINDOW, 1.80f, 1.20f, 0.90f, OShape.RECT, OKind.COULISSANT),
    StdOpening("Baie coulissante 300×215", OType.WINDOW, 3.00f, 2.15f, 0f, OShape.RECT, OKind.COULISSANT),
    StdOpening("Fenêtre fixe 100×100", OType.WINDOW, 1.00f, 1.00f, 1.00f, OShape.RECT, OKind.FIXE)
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
    SALON("Salon"), CHAMBRE("Chambre"), CUISINE("Cuisine"), BAIN("Salle d'eau"), JARDIN("Jardin"), EXT("Extérieur"),
    VEH("Véhicules"), LUM("Luminaires"), TOIT("Toit"), FORME("Formes 3D"), MINE("Mes objets")
}

/** Objets de décoration : nom, icône (plan 2D), catégorie, dimensions par défaut (m), rond ou non. */
enum class DecoType(val label: String, val icon: String, val cat: DecoCat, val w: Float, val d: Float, val h: Float, val round: Boolean = false, val z: Float = 0f) {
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
    PARASOL("Parasol", "⛱", DecoCat.EXT, 2.0f, 2.0f, 2.4f, true),
    LOUNGER("Transat", "🏖", DecoCat.EXT, 0.7f, 1.9f, 0.45f),
    BBQ("Barbecue", "🍖", DecoCat.EXT, 0.9f, 0.5f, 0.9f),
    TABLE_EXT("Table de jardin", "🍽", DecoCat.EXT, 1.4f, 0.9f, 0.75f),
    ESC_JARDIN("Escalier de jardin", "🪜", DecoCat.EXT, 1.2f, 1.2f, 0.6f),
    ESC_PERRON("Perron décoratif", "🪜", DecoCat.EXT, 2.4f, 1.0f, 0.45f),
    ESC_ROND("Marches rondes", "🪜", DecoCat.EXT, 1.4f, 1.4f, 0.45f, true),
    ESC_COLIMACON("Escalier décoratif en colimaçon", "🌀", DecoCat.EXT, 1.6f, 1.6f, 2.8f, true),
    BORNE("Borne lumineuse", "🔦", DecoCat.EXT, 0.2f, 0.2f, 0.6f, true),
    CAR("Voiture", "🚗", DecoCat.VEH, 4.5f, 1.8f, 1.5f),
    VAN("Camionnette", "🚐", DecoCat.VEH, 5.2f, 2.0f, 2.1f),
    PICKUP("Pick-up", "🛻", DecoCat.VEH, 5.3f, 1.9f, 1.8f),
    TRUCK("Camion", "🚚", DecoCat.VEH, 8.0f, 2.5f, 3.2f),
    MOTO("Moto", "🏍", DecoCat.VEH, 2.1f, 0.8f, 1.2f),
    BIKE("Vélo", "🚲", DecoCat.VEH, 1.8f, 0.6f, 1.1f),
    LAMP("Lampadaire", "💡", DecoCat.LUM, 0.3f, 0.3f, 2.0f, true),
    FLOORLAMP("Lampe sur pied", "💡", DecoCat.LUM, 0.4f, 0.4f, 1.6f, true),
    TABLELAMP("Lampe de table", "🕯", DecoCat.LUM, 0.25f, 0.25f, 0.45f, true),
    PENDANT("Suspension", "💡", DecoCat.LUM, 0.55f, 0.55f, 0.9f, true, 1.6f),
    CEILING("Plafonnier", "⚪", DecoCat.LUM, 0.5f, 0.5f, 0.1f, true, 2.4f),
    WALLLIGHT("Applique murale", "💡", DecoCat.LUM, 0.2f, 0.12f, 0.25f, false, 1.8f),
    ROOF_WIN("Fenêtre de toit", "▦", DecoCat.TOIT, 0.78f, 1.18f, 0.10f),
    CUBE("Cube", "■", DecoCat.FORME, 1.0f, 1.0f, 1.0f),
    CYL3D("Cylindre", "●", DecoCat.FORME, 1.0f, 1.0f, 1.0f, true),
    SPHERE("Sphère", "●", DecoCat.FORME, 1.0f, 1.0f, 1.0f, true),
    CONE("Cône", "▲", DecoCat.FORME, 1.0f, 1.0f, 1.0f, true),
    PYRAMID("Pyramide", "▲", DecoCat.FORME, 1.0f, 1.0f, 1.0f),
    PRISM("Prisme (toit à deux pentes)", "◭", DecoCat.FORME, 1.0f, 1.0f, 0.6f),
    DOME("Dôme (coque)", "◠", DecoCat.FORME, 3.0f, 3.0f, 1.5f, true),
    VAULT("Voûte (coque)", "◠", DecoCat.FORME, 3.0f, 4.0f, 1.5f),
    CUSTOM("Objet personnel", "◼", DecoCat.MINE, 1.0f, 1.0f, 1.0f)
}

/** Objet posé sur le plan. z : hauteur de pose au-dessus du sol (lampe suspendue, applique…) ; name : nom choisi (vide = nom du type) ; shape : forme d'un objet personnel (0 bloc, 1 cylindre, 2 table). */
data class Deco(val id: Long, val type: DecoType, val x: Float, val y: Float, val w: Float, val d: Float, val h: Float, val rot: Float = 0f, val tint: Int = -1, val lv: Int = 0,
                val z: Float = 0f, val name: String = "", val shape: Int = 0) {
    val label: String get() = name.ifEmpty { type.label }
    val isRound: Boolean get() = if (type == DecoType.CUSTOM) shape == 1 else type.round
}

/** Un objet de la bibliothèque personnelle : un modèle (type), ses dimensions, sa forme et sa couleur. Enregistré une fois, utilisable dans tous les projets. */
data class LibItem(val name: String, val type: DecoType, val w: Float, val d: Float, val h: Float, val shape: Int = 0, val tint: Int = -1, val z: Float = 0f)

val CUSTOM_SHAPES = listOf("Bloc", "Cylindre", "Table")

/** La bibliothèque personnelle de l'utilisateur (« Mes objets »). Le fichier est géré par Store. */
object Library {
    val items = mutableStateListOf<LibItem>()

    fun toJson(): String {
        val a = JSONArray()
        for (it in items) {
            val o = JSONObject()
            o.put("name", it.name); o.put("type", it.type.name)
            o.put("w", it.w.toDouble()); o.put("d", it.d.toDouble()); o.put("h", it.h.toDouble())
            o.put("shape", it.shape); o.put("tint", it.tint); o.put("z", it.z.toDouble())
            a.put(o)
        }
        val root = JSONObject(); root.put("version", 1); root.put("objets", a)
        return root.toString()
    }

    /** Remplace le contenu par celui du texte ; un objet abîmé est ignoré, un texte illisible laisse la bibliothèque vide. */
    fun fromJson(txt: String) {
        items.clear()
        try {
            val a = JSONObject(txt).optJSONArray("objets") ?: return
            for (i in 0 until a.length()) {
                try {
                    val o = a.getJSONObject(i)
                    val t = enumValueOf<DecoType>(o.getString("type"))
                    val nm = o.optString("name", "").trim()
                    if (nm.isEmpty()) continue
                    items.add(LibItem(nm, t, o.fl("w", t.w).coerceIn(0.05f, 30f), o.fl("d", t.d).coerceIn(0.05f, 30f), o.fl("h", t.h).coerceIn(0.02f, 20f),
                        o.optInt("shape", 0).coerceIn(0, 2), o.tn("tint"), o.fl("z", t.z)))
                } catch (e: Exception) { }
            }
        } catch (e: Exception) { items.clear() }
    }

    /** Ajoute un objet (ou remplace celui qui porte le même nom). */
    fun add(it: LibItem) {
        val i = items.indexOfFirst { x -> x.name.equals(it.name, ignoreCase = true) }
        if (i >= 0) items[i] = it else items.add(it)
    }
    fun remove(name: String) { items.removeAll { it.name == name } }
}
/** Polices d'écriture proposées pour les textes (noms de familles de polices du téléphone). */
enum class Police(val label: String, val family: String) {
    SANS("Moderne", "sans-serif"), SERIF("Classique", "serif"), MONO("Technique", "monospace"), CURSIVE("Écriture", "cursive"),
    CASUAL("Décontractée", "casual"), CONDENSED("Étroite", "sans-serif-condensed"), LIGHT("Fine", "sans-serif-light"), BLACK("Épaisse", "sans-serif-black")
}

/**
 * Texte posé sur le plan (nom d'une pièce, « Douche », « Fenêtre »…). x, y : centre du texte (m) ; size : hauteur des lettres (m).
 * lead : le texte est une étiquette, reliée par un trait à la pointe (lx, ly).
 * show : 0 = 2D et 3D, 1 = 2D seulement, 2 = 3D seulement. En 3D : flat = posé à plat, sinon debout face à l'écran ; h3 = hauteur au-dessus du sol (m).
 */
data class Texte(
    val id: Long, val text: String, val x: Float, val y: Float, val size: Float = 0.35f, val police: Police = Police.SANS,
    val color: Int = 0xFF1B2A41.toInt(), val bold: Boolean = true, val italic: Boolean = false, val underline: Boolean = false,
    val rot: Float = 0f, val show: Int = 0, val flat: Boolean = false, val h3: Float = 1.0f, val lv: Int = 0,
    val lead: Boolean = false, val lx: Float = 0f, val ly: Float = 0f
)

/** Fenêtre « Écrire un texte » : id = 0 pour un nouveau texte à poser en (x, y), sinon modification du texte id. */
class TextDlg(val id: Long, val x: Float, val y: Float, val initial: String, val tip: Pair<Float, Float>? = null)

/** Déplace un texte, et la pointe de son étiquette s'il en a une, de (dx, dy). */
fun Texte.shifted(dx: Float, dy: Float): Texte =
    copy(x = x + dx, y = y + dy, lx = if (lead) lx + dx else lx, ly = if (lead) ly + dy else ly)

enum class DKind(val label: String) { POLY("Polyligne"), ARC("Arc"), HATCH("Hachure") }
enum class HatchStyle(val label: String) { DIAG("Diagonale"), CROSS("Croisée"), HORIZ("Horizontale"), VERT("Verticale"), DOTS("Points") }

/**
 * Dessin 2D posé sur le plan (visible en 2D et dans les exports du plan, pas en 3D).
 * POLY : suite de segments (pts) ; closed = le dernier point rejoint le premier.
 * ARC : trois points (départ, passage, arrivée) : l'arc de cercle qui passe par les trois.
 * HATCH : contour fermé rempli de traits (hatch, espacés de spacing mètres) et, si fill != 0, d'une couleur de fond.
 * width : épaisseur du trait ; dash : trait en tirets.
 */
data class Dessin(
    val id: Long, val kind: DKind, val pts: List<Pair<Float, Float>>, val closed: Boolean = false,
    val color: Int = 0xFF1B2A41.toInt(), val width: Float = 2.5f, val dash: Boolean = false,
    val hatch: HatchStyle = HatchStyle.DIAG, val spacing: Float = 0.2f, val fill: Int = 0, val lv: Int = 0
)

/** Points d'un arc de cercle qui part de a, passe par m et arrive en b. Trois points alignés : une simple droite. */
fun arcPoints(a: Pair<Float, Float>, m: Pair<Float, Float>, b: Pair<Float, Float>, steps: Int = 48): List<Pair<Float, Float>> {
    val ax = a.first.toDouble(); val ay = a.second.toDouble()
    val mx = m.first.toDouble(); val my = m.second.toDouble()
    val bx = b.first.toDouble(); val by = b.second.toDouble()
    val d = 2.0 * (ax * (my - by) + mx * (by - ay) + bx * (ay - my))
    if (abs(d) < 1e-6) return listOf(a, b)
    val a2 = ax * ax + ay * ay; val m2 = mx * mx + my * my; val b2 = bx * bx + by * by
    val ux = (a2 * (my - by) + m2 * (by - ay) + b2 * (ay - my)) / d
    val uy = (a2 * (bx - mx) + m2 * (ax - bx) + b2 * (mx - ax)) / d
    val r = hypot(ax - ux, ay - uy)
    val t0 = atan2(ay - uy, ax - ux); val tm = atan2(my - uy, mx - ux); val t1 = atan2(by - uy, bx - ux)
    val tau = 2.0 * PI
    fun norm(t: Double): Double { val q = t % tau; return if (q < 0) q + tau else q }
    val dm = norm(tm - t0); val db = norm(t1 - t0)
    val sweep = if (dm <= db) db else db - tau
    val out = ArrayList<Pair<Float, Float>>(steps + 1)
    for (i in 0..steps) {
        val t = t0 + sweep * i / steps
        out.add((ux + r * cos(t)).toFloat() to (uy + r * sin(t)).toFloat())
    }
    out[0] = a; out[steps] = b
    return out
}

/** Les points qui tracent le dessin à l'écran (un arc est découpé en petits segments). */
fun dessinPts(d: Dessin): List<Pair<Float, Float>> =
    if (d.kind == DKind.ARC && d.pts.size >= 3) arcPoints(d.pts[0], d.pts[1], d.pts[2]) else d.pts

/** Longueur du trait (polyligne, arc) ou périmètre de la hachure, en mètres. */
fun dessinLength(d: Dessin): Float {
    val p = dessinPts(d)
    var l = 0f
    for (i in 0 until p.size - 1) l += hypot(p[i + 1].first - p[i].first, p[i + 1].second - p[i].second)
    if ((d.closed || d.kind == DKind.HATCH) && p.size >= 3) l += hypot(p[0].first - p.last().first, p[0].second - p.last().second)
    return l
}

/** Longueur en mètres, au centimètre près (3,25 m) ou au millimètre près (3,250 m). */
fun fmtM(v: Float, mm: Boolean): String = (if (mm) "%.3f" else "%.2f").format(v) + " m"

/**
 * Piquet de chantier (piquetage) : repère lettré (A, B, C…) planté à l'extrémité d'un mur pour aligner le bâtiment sur le terrain.
 * x, y : position du piquet (m) ; nx, ny : l'extrémité de mur à laquelle il est accroché (free = posé librement, il ne suit plus rien).
 */
data class Piquet(val id: Long, val name: String, val x: Float, val y: Float, val lv: Int = 0, val nx: Float = x, val ny: Float = y, val free: Boolean = false)

/** Fenêtre « Nom du piquet » ouverte (id du piquet à renommer). */
class PegDlg(val id: Long, val initial: String)

/** Distance entre deux piquets (cordeau tendu entre eux). */
class PegSeg(val a: Piquet, val b: Piquet, val len: Float)

/**
 * Axe de construction : droite qui passe au centre des murs, de (x1, y1) à (x2, y2), repérée par une bulle lettrée A, B, C… (ou 1, 2, 3…)
 * à chacune de ses deux extrémités (A–A). Un axe vaut pour tous les niveaux du bâtiment.
 */
data class Axe(val id: Long, val name: String, val x1: Float, val y1: Float, val x2: Float, val y2: Float)

/** Fenêtre « Nom de l'axe » ouverte (id de l'axe à renommer). */
class AxeDlg(val id: Long, val initial: String)

/** Fenêtre « Intervalle » ouverte pour modifier la distance entre deux axes voisins. */
class GapDlg(val aId: Long, val bId: Long)

/**
 * Intervalle entre deux axes voisins et parallèles. d = distance entre axes (axe à axe) ; ta, tb = épaisseur des murs portés par chaque axe ;
 * (lx, ly) = où se pose la cote sur le plan ; (ax, ay) et (bx, by) = les deux bouts de la ligne de cote.
 */
class AxeGap(val a: Axe, val b: Axe, val d: Float, val ta: Float, val tb: Float, val lx: Float, val ly: Float, val ax: Float, val ay: Float, val bx: Float, val by: Float) {
    /** Entre les faces intérieures des deux murs (axe à axe moins la moitié de chaque épaisseur). */
    val inner: Float get() = d - ta / 2 - tb / 2
    /** Hors tout : de la face extérieure d'un mur à la face extérieure de l'autre (axe à axe plus la moitié de chaque épaisseur). */
    val outer: Float get() = d + ta / 2 + tb / 2
}

/** Bulle lettrée d'un axe, posée au-delà d'une de ses extrémités (position en mètres). */
class AxeBubble(val axe: Axe, val x: Float, val y: Float)

/** Dessin des axes : les bulles et les intervalles, placés selon l'échelle de l'écran. */
class AxeLayout(val bubbles: List<AxeBubble>, val gaps: List<AxeGap>)

val TEXT_COLORS = listOf(0xFF1B2A41, 0xFF000000, 0xFF0D2A6B, 0xFF1E88E5, 0xFF2E7D32, 0xFFF9A825, 0xFFE65100, 0xFFC62828, 0xFF6A1B9A, 0xFF6D4C41, 0xFF78909C, 0xFFFFFFFF).map { it.toInt() }
val TEXT_PRESETS = listOf(
    "Salon", "Chambre", "Cuisine", "Douche", "WC", "Salle de bain", "Couloir", "Entrée", "Salle à manger", "Bureau", "Garage",
    "Terrasse", "Balcon", "Cour", "Jardin", "Magasin", "Fenêtre", "Porte", "Escalier", "Véranda", "Buanderie", "Dressing", "Chambre parents", "Chambre enfants"
)

val TINTS = listOf(0xFFFFFFFF, 0xFFF5E6C8, 0xFFE3C9A0, 0xFFD9A441, 0xFFC46B5A, 0xFFA9BFA0, 0xFFB8D0E6, 0xFF9E9E9E, 0xFF4A4F55).map { it.toInt() }

/** Catégories de mur : préréglages (épaisseur, hauteur, matériau, chaînage haut). */
enum class WallCat(val label: String, val t: Float, val h: Float, val mat: Mat, val chainH: Float) {
    PORTEUR("Porteur", 0.20f, 2.8f, Mat.PARPAING, 0.20f),
    CLOISON("Cloison", 0.10f, 2.5f, Mat.ENDUIT, 0f),
    FACADE("Façade", 0.25f, 2.8f, Mat.BRIQUE, 0.20f),
    CLOTURE("Clôture", 0.15f, 2.0f, Mat.PARPAING, 0.15f),
    SOUTENEMENT("Soutènement", 0.30f, 2.0f, Mat.BETON, 0f),
    ACROTERE("Acrotère", 0.15f, 0.6f, Mat.BETON, 0f),
    ALLEGE("Mur d'allège", 0.15f, 1.0f, Mat.PARPAING, 0f),
    TOLE("Clôture tôle", 0.05f, 2.0f, Mat.TOLE, 0f)
}

data class Wall(
    val id: Long, val ax: Float, val ay: Float, val bx: Float, val by: Float,
    val h: Float = 2.5f, val t: Float = 0.2f, val mat: Mat = Mat.ENDUIT, val tint: Int = -1,
    val chainH: Float = 0f, val chainMat: Mat = Mat.BETON,
    val cat: WallCat = WallCat.PORTEUR, val chainBotH: Float = 0f, val chainExtra: Float = 0.03f,
    val chainRound: Boolean = false, val lv: Int = 0,
    /** Pied du mur : hauteur (m) au-dessus du sol de l'étage où il commence. 0 = il part du sol ; sur une dalle surélevée, c'est le dessus de la dalle. h reste la hauteur du HAUT du mur, mesurée depuis le sol de l'étage. */
    val zb: Float = 0f
) { val len: Float get() = hypot(bx - ax, by - ay) }

data class Opening(
    val id: Long, val wallId: Long, val t: Float, val type: OType,
    val w: Float, val sill: Float, val h: Float, val mat: Mat, val tint: Int = -1, val shape: OShape = OShape.RECT,
    val flipSide: Boolean = false, val flipHinge: Boolean = false, val kind: OKind = OKind.BATTANT
)

/** Aperçu d'une pose : kind 0 = trait épais (porte, fenêtre) de (x1,y1) à (x2,y2), épaisseur th ; kind 1 = rectangle centré en (x1,y1) de x2 × y2 (poteau). */
class Ghost(val kind: Int, val x1: Float, val y1: Float, val x2: Float, val y2: Float, val th: Float)

data class Poteau(val id: Long, val x: Float, val y: Float, val size: Float = 0.3f, val depth: Float = 0.3f, val round: Boolean = false, val h: Float = 2.5f, val mat: Mat = Mat.BETON, val tint: Int = -1, val lv: Int = 0)

/** Dalle : polygone (points en m), niveau bas z, épaisseur t. */
/** Genre de dalle : dalle simple, balcon (avec garde-corps), terrasse, ou plafond (qui ne se voit que par dessous). */
enum class SlabSub(val label: String) { DALLE("Dalle"), BALCON("Balcon"), TERRASSE("Terrasse"), PLAFOND("Plafond"), FONDATION("Semelle") }

/** Garnissage d'un garde-corps. */
enum class RailStyle(val label: String) { BARREAUX("Barreaux"), VERRE("Verre"), CABLES("Câbles"), PLEIN("Muret plein") }

/**
 * Dalle : polygone (points en m), niveau bas z, épaisseur t.
 * sub : genre de dalle (balcon, terrasse, plafond) ; rail : hauteur du garde-corps posé tout autour (0 = aucun).
 */
data class Slab(
    val id: Long, val pts: List<Pair<Float, Float>>, val z: Float = 0f, val t: Float = 0.15f, val mat: Mat = Mat.BETON, val tint: Int = -1,
    val name: String = "Dalle", val lv: Int = 0, val sub: SlabSub = SlabSub.DALLE, val rail: Float = 0f, val railStyle: RailStyle = RailStyle.BARREAUX,
    /** Semelle : épaisseur du soubassement monté dessus (0 = aucun) ; tag : « filante », « isolee » ou « radier » pour les semelles posées par « Générer » (vide = dessinée à la main). */
    val soub: Float = 0f, val tag: String = ""
)

/**
 * Réglages d'une dalle quand on change son genre. level : étage de la dalle ; wallTop : hauteur des murs de cet étage (null = 2,50 m).
 * Balcon et terrasse à l'étage : le dessus affleure le plancher (3 cm sous le seuil de la porte). Plafond : il se pose en haut des murs.
 */
/** Calque d'une dalle : les semelles ont le leur (Fondations), les autres dalles celui des dalles. */
fun slabCalque(sl: Slab): Calque = if (sl.sub == SlabSub.FONDATION) Calque.FONDATIONS else Calque.DALLES

fun slabWithSub(sl: Slab, sub: SlabSub, level: Int, wallTop: Float?): Slab {
    val t = when (sub) { SlabSub.DALLE -> 0.15f; SlabSub.BALCON -> 0.15f; SlabSub.TERRASSE -> 0.10f; SlabSub.PLAFOND -> 0.04f; SlabSub.FONDATION -> 0.40f }
    val z = when (sub) {
        SlabSub.FONDATION -> -0.80f
        SlabSub.DALLE -> 0f
        SlabSub.BALCON, SlabSub.TERRASSE -> if (level != 0) -(t - 0.02f) else 0f
        SlabSub.PLAFOND -> (wallTop ?: 2.5f) - t
    }
    val mat = when (sub) { SlabSub.PLAFOND -> Mat.ENDUIT; SlabSub.TERRASSE -> Mat.PIERRE; else -> Mat.BETON }
    return sl.copy(sub = sub, t = t, z = z, mat = mat, tint = -1, rail = if (sub == SlabSub.BALCON) 1.0f else 0f)
}

enum class BarKind(val label: String) { POUTRE("Poutre"), GARDE_CORPS("Garde-corps") }

/** En quoi on peut transformer un dessin (polyligne, arc ou hachure) tracé sur le plan. */
enum class ConvTo(val label: String) {
    MUR("Mur"), POUTRE("Poutre"), GARDE("Garde-corps"), DALLE("Dalle"), BALCON("Balcon"), TERRASSE("Terrasse"),
    PLAFOND("Plafond"), GAZON("Gazon"), POTEAUX("Poteaux");
    /** Les genres qui demandent un contour fermé (surface). */
    val surface: Boolean get() = this == DALLE || this == BALCON || this == TERRASSE || this == PLAFOND || this == GAZON
}

/**
 * Poutre ou garde-corps : un élément droit entre deux points du plan.
 * Poutre : w = largeur, h = hauteur de la section, z = hauteur du dessous au-dessus du plancher de l'étage.
 * Garde-corps : w = grosseur des poteaux (ou épaisseur du muret), h = hauteur, z = hauteur du pied, style = garnissage.
 */
data class Barre(
    val id: Long, val kind: BarKind, val ax: Float, val ay: Float, val bx: Float, val by: Float,
    val w: Float, val h: Float, val z: Float, val mat: Mat, val tint: Int = -1, val style: RailStyle = RailStyle.BARREAUX, val lv: Int = 0
) { val len: Float get() = hypot(bx - ax, by - ay) }

/** Dessous de poutre proposé par défaut (m) : tant qu'il n'est pas changé, il se cale sous le haut des murs de l'étage. */
const val BEAM_Z_AUTO = 2.2f

fun barreDefaults(kind: BarKind): Barre = when (kind) {
    BarKind.POUTRE -> Barre(0, kind, 0f, 0f, 0f, 0f, w = 0.20f, h = 0.30f, z = BEAM_Z_AUTO, mat = Mat.BETON)
    BarKind.GARDE_CORPS -> Barre(0, kind, 0f, 0f, 0f, 0f, w = 0.05f, h = 1.0f, z = 0f, mat = Mat.ACIER, style = RailStyle.BARREAUX)
}

/**
 * Un toit. zone = null : il couvre tout le bâtiment ; sinon (x0, y0, x1, y1) en m : il ne couvre que cette zone,
 * celle des murs choisis (la maison peut ainsi porter plusieurs toits).
 */
data class Roof(
    val enabled: Boolean = false, val type: RoofType = RoofType.GABLE, val ridgeX: Boolean = true,
    val pitch: Float = 30f, val overhang: Float = 0.4f, val thick: Float = 0.15f, val mat: Mat = Mat.TUILE, val tint: Int = -1,
    val zone: List<Float>? = null
)

/** Où un toit se pose : emprise des murs (x0, y0, x1, y1), étage qui le porte, hauteur du dessus des murs et un mur de l'étage (pour la teinte des pignons). */
class RoofGeom(val b: FloatArray, val lv: Int, val zt: Float, val wall: Wall)

sealed class Sel {
    data class W(val id: Long) : Sel()
    data class O(val id: Long) : Sel()
    data class C(val id: Long) : Sel()
    data class S(val id: Long) : Sel()
    data class D(val id: Long) : Sel()
    data class T(val id: Long) : Sel()
    data class L(val id: Long) : Sel()
    data class P(val id: Long) : Sel()
    data class X(val id: Long) : Sel()
    data class G(val id: Long) : Sel()
    data class B(val id: Long) : Sel()
    /** Trait de coupe (coupe A–A). */
    data class K(val id: Long) : Sel()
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

/** Nom d'un niveau du bâtiment : 0 = rez-de-chaussée, négatif = sous-sol, positif = étage. */
fun levelName(k: Int): String = when {
    k < -1 -> "Sous-sol ${-k}"
    k == -1 -> "Sous-sol"
    k == 0 -> "Rez-de-chaussée"
    else -> "Étage $k"
}

/** Calques du plan 2D : chacun se montre, se cache ou se verrouille (ses éléments ne se touchent plus). La 3D montre toujours tout. */
enum class Calque(val label: String, val aide: String) {
    MURS("Murs", "Murs et leurs jonctions"),
    OUVERTURES("Portes et fenêtres", "Ouvertures posées dans les murs"),
    STRUCTURE("Poteaux et poutres", "Poteaux, poutres et garde-corps"),
    DALLES("Dalles et surfaces", "Dalles, balcons, terrasses, plafonds, gazon"),
    ESCALIERS("Escaliers", "Escaliers et marches d'entrée"),
    MOBILIER("Mobilier et objets", "Meubles, sanitaires, arbres, véhicules"),
    TEXTES("Textes", "Textes et étiquettes"),
    DESSINS("Dessins", "Traits, arcs et hachures"),
    COTES("Cotes et règles", "Règles posées, mesures et cotes automatiques"),
    PIQUETS("Piquets et axes", "Piquetage de chantier"),
    COUPES("Traits de coupe", "Traits de coupe A–A avec leur flèche de regard"),
    SURFACES("Surfaces des pièces", "Écrit la surface de chaque pièce sur le plan"),
    REPERES("Repères des ouvertures", "P1, P2… et F1, F2… à côté de chaque porte et fenêtre"),
    FONDATIONS("Fondations", "Semelles, radier et soubassements (sous le niveau du sol)"),
    TERRAIN("Terrain", "Courbes de niveau, plateforme et cotes du terrain")
}

/** Calques cachés dans un nouveau projet : les deux calques de documentation ne s'allument qu'à la demande. */
val CALQUES_CACHES = setOf(Calque.SURFACES, Calque.REPERES, Calque.FONDATIONS)

/** Cartouche technique : ce qui s'écrit dans le bandeau en bas de chaque feuille du dossier. papier : 0 = A4, 1 = A3 ; echelle : 0 = automatique, sinon 1/échelle. */
data class Cartouche(
    val client: String = "", val auteur: String = "", val lieu: String = "",
    val phase: String = "Avant-projet", val indice: String = "A", val papier: Int = 0, val echelle: Int = 0
)

val ECHELLES = listOf(20, 25, 50, 75, 100, 125, 150, 200, 250, 500)
val PHASES = listOf("Esquisse", "Avant-projet", "Permis de construire", "Exécution")

/** Trait de cote affiché sur le plan par l'outil Mètre. */
class MLine(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val label: String)

/**
 * Règle posée sur le plan : une mesure entre deux points, qui reste affichée et que l'on règle en touchant sa valeur.
 * off = écart de la ligne de cote par rapport aux deux points (m, avec son signe : 0 = la ligne passe sur la mesure).
 */
data class Regle(val id: Long, val x1: Float, val y1: Float, val x2: Float, val y2: Float, val lv: Int = 0, val off: Float = 0f) {
    val len: Float get() = hypot(x2 - x1, y2 - y1)
}

/**
 * Fenêtre « Régler la dimension » ouverte. kind : 0 = règle posée (id de la règle), 1 = règle d'un mur choisi (id du mur),
 * 2 = mesure affichée par l'outil Règle (les deux points sont gardés tels qu'ils étaient au toucher).
 */
class RegleDlg(val kind: Int, val id: Long, val x1: Float, val y1: Float, val x2: Float, val y2: Float) {
    val openedAt: Long = System.currentTimeMillis()
}

/** Une mesure dont on peut toucher la valeur : la fenêtre à ouvrir et le centre de sa pastille sur le plan (en m). */
class RegleCible(val dlg: RegleDlg, val cx: Float, val cy: Float)

/**
 * Reconnaît le double toucher : deux touchers propres, rapprochés dans le temps (at, en ms) et dans l'espace (near, en pixels).
 * tap() renvoie vrai pour le second toucher ; un double toucher ne peut pas en suivre un autre tout de suite (il faut deux nouveaux touchers).
 */
class DoubleTouch(private val delaiMs: Long = 320L) {
    private var lastAt = -1L
    private var lastX = 0f
    private var lastY = 0f
    fun tap(at: Long, x: Float, y: Float, near: Float): Boolean {
        val dbl = lastAt >= 0L && at - lastAt <= delaiMs && hypot(x - lastX, y - lastY) <= near
        if (dbl) lastAt = -1L else { lastAt = at; lastX = x; lastY = y }
        return dbl
    }
    fun reset() { lastAt = -1L }
}

/** Outils dont un toucher ne fait rien tout seul : le doigt qui glisse trace (murs, dalles, poutres…). */
val OUTILS_AU_GLISSE = setOf(Tool.WALL, Tool.SLAB, Tool.SURFACE, Tool.BEAM, Tool.RAIL, Tool.TERRAIN)

/** Zone centrale d'un nœud où se rejoignent plusieurs murs (3 ou plus) : à remplir pour que la jonction soit pleine. */
class NodeCap(val lv: Int, val pts: List<Pair<Float, Float>>, val top: Float, val wall: Wall)

private class Snap(val walls: List<Wall>, val openings: List<Opening>, val columns: List<Poteau>, val slabs: List<Slab>, val decos: List<Deco>, val stairs: List<Stair>, val texts: List<Texte> = emptyList(), val pegs: List<Piquet> = emptyList(), val axes: List<Axe> = emptyList(), val drawings: List<Dessin> = emptyList(), val barres: List<Barre> = emptyList(), val regles: List<Regle> = emptyList(), val terrain: Terrain = Terrain(), val coupes: List<Coupe> = emptyList())

class Project {
    val walls = mutableStateListOf<Wall>()
    val openings = mutableStateListOf<Opening>()
    val columns = mutableStateListOf<Poteau>()
    val slabs = mutableStateListOf<Slab>()
    val decos = mutableStateListOf<Deco>()
    val stairs = mutableStateListOf<Stair>()
    val texts = mutableStateListOf<Texte>()
    /** Dessins 2D : polylignes, arcs et hachures (visibles sur le plan et dans ses exports, pas en 3D). */
    val drawings = mutableStateListOf<Dessin>()
    /** Poutres et garde-corps. */
    val barres = mutableStateListOf<Barre>()
    /** Réglages des fondations (hauteur et profondeur des semelles, soubassement). */
    var fond by mutableStateOf(FondSet())
    /** Terrain en relief (grille de points cotés) ; vide tant qu'on ne l'a pas créé. */
    var terrain by mutableStateOf(Terrain())
    /** Vrai quand l'outil Terrain est actif : le plan montre alors les points du maillage et un dégradé de hauteurs (non enregistré). */
    var terrainEdit by mutableStateOf(false)
    /** Outil Terrain : 0 = monter, 1 = descendre, 2 = aplanir, 3 = lisser ; rayon du pinceau (m) et force (m par passage). Non enregistrés. */
    var terrainMode by mutableStateOf(0)
    var terrainRayon by mutableStateOf(3f)
    var terrainForce by mutableStateOf(0.2f)
    var tplBeam by mutableStateOf(barreDefaults(BarKind.POUTRE))
    var tplRail by mutableStateOf(barreDefaults(BarKind.GARDE_CORPS))
    /** Outil Dessin : 0 = polyligne, 1 = arc, 2 = hachure, 3 = étiquette. */
    var drawMode by mutableStateOf(0)
    /** Réglages des prochains dessins (couleur, épaisseur, tirets, hachures…). */
    var tplDraw by mutableStateOf(Dessin(0, DKind.POLY, emptyList()))
    /** Points déjà posés du dessin en cours. */
    var drawPts by mutableStateOf<List<Pair<Float, Float>>>(emptyList())
    /** Étiquette : pointe déjà posée, en attente de l'emplacement du texte. */
    var drawTip by mutableStateOf<Pair<Float, Float>?>(null)
    /** Hachure : false = on trace le contour au doigt ; true = on touche une dalle ou un gazon pour le hachurer. */
    var hatchPick by mutableStateOf(false)
    /** Outil Ajuster : 0 = coin, 1 = prolonger, 2 = couper. */
    var trimMode by mutableStateOf(0)
    /** Ajuster un coin : premier mur touché (et l'endroit touché), en attente du second. */
    var trimFirst by mutableStateOf<Pair<Long, Pair<Float, Float>>?>(null)
    // ---- précision : grille affichée, pas d'accrochage, aimants, cotes au millimètre
    /** Pas de la grille du plan en mètres (0 = pas de grille). */
    var gridStep by mutableStateOf(1f)
    /** Pas d'accrochage en mètres : les points posés tombent sur des multiples de ce pas (0 = libre, au millimètre). */
    var snapStep by mutableStateOf(0.1f)
    var snapEnds by mutableStateOf(true)
    var snapMid by mutableStateOf(false)
    /** Cotes et mesures au millimètre près (3,250 m) au lieu du centimètre (3,25 m). */
    var mmOn by mutableStateOf(false)
    /** Piquets de chantier posés sur le plan (piquetage). */
    val pegs = mutableStateListOf<Piquet>()
    /** Cordeau (trait avec la distance) entre les piquets qui se suivent ; diagonales entre piquets opposés (contrôle d'équerre). */
    var pegLines by mutableStateOf(true)
    var pegDiag by mutableStateOf(true)
    /** Piquets sur l'axe du mur (false) ou sur l'angle extérieur du bâtiment (true). */
    var pegOuter by mutableStateOf(false)
    /** Fenêtre « Nom du piquet » ouverte (null = fermée). */
    var pegDialog by mutableStateOf<PegDlg?>(null)
    /** Axes de construction (lignes d'axe A–A) et réglages de leur affichage. */
    val axes = mutableStateListOf<Axe>()
    /** Noms des axes : 0 = lettres (A, B, C…), 1 = chiffres (1, 2, 3…), 2 = lettres pour les axes verticaux et chiffres pour les horizontaux (comme ArchiCAD). */
    var axeNames by mutableStateOf(0)
    /** Affiche les cotes d'intervalle entre axes sur le plan. */
    var axeDims by mutableStateOf(true)
    /** En modifiant un intervalle : tout ce qui est au-delà de l'axe suit (le bâtiment s'étire). Sinon seuls les murs posés sur l'axe bougent. */
    var axeFollow by mutableStateOf(true)
    var axeDialog by mutableStateOf<AxeDlg?>(null)
    /** Traits de coupe (coupe A–A, B–B…) tracés sur le plan ; la coupe elle-même se calcule à la demande. */
    val coupes = mutableStateListOf<Coupe>()
    /** Premier point d'un trait de coupe, en attente du point d'arrivée. */
    var coupePending by mutableStateOf<Pair<Float, Float>?>(null)
    /** Fenêtre « Nom de la coupe » ouverte (null = fermée). */
    var coupeDialog by mutableStateOf<CoupeDlg?>(null)
    /** Coupe à montrer dans l'onglet Façades : l'écran passe sur cette coupe puis remet cette valeur à 0 (non enregistré). */
    var coupeVoir by mutableStateOf(0L)
    var gapDialog by mutableStateOf<GapDlg?>(null)
    /** Outil Piquet : 0 = piquets, 1 = axes. */
    var pegMode by mutableStateOf(0)
    /** Premier point d'un axe libre, en attente du point d'arrivée. */
    var axePending by mutableStateOf<Pair<Float, Float>?>(null)
    /** Réglages des prochains textes posés (police, taille, couleur, style, affichage 2D/3D). */
    var tplText by mutableStateOf(Texte(0, "", 0f, 0f, flat = true, h3 = 0.2f))
    /** Fenêtre « Écrire un texte » ouverte (null = fermée). */
    var textDialog by mutableStateOf<TextDlg?>(null)
    /** Augmente à chaque texte posé : l'écran en profite pour ouvrir les réglages du texte. */
    var textTick by mutableStateOf(0)
    var tplStair by mutableStateOf(stairDefaults(StairKind.STRAIGHT))
    var tplEntry by mutableStateOf(stairDefaults(StairKind.ENTRY))
    var tplSurf by mutableStateOf(Slab(0, emptyList(), z = 0f, t = 0.04f, mat = Mat.GAZON, name = "Gazon"))
    var tplDeco by mutableStateOf(DecoType.SOFA)
    /** Objet de « Mes objets » choisi pour la prochaine pose (null = objet standard tplDeco). */
    var tplLib by mutableStateOf<LibItem?>(null)
    /** Pose d'une fenêtre : 0 sur un mur, 1 à l'angle de deux murs, 2 dans le toit. */
    var winPose by mutableStateOf(0)
    /** Taille de la prochaine fenêtre de toit (largeur, longueur en m). */
    var roofWin by mutableStateOf(0.78f to 1.18f)
    var roof by mutableStateOf(Roof())
    /** Toits supplémentaires (le toit principal est roof). Chaque toit se pose sur sa zone. */
    var roofs2 by mutableStateOf<List<Roof>>(emptyList())
    /** Toit réglé dans l'onglet Toit : 0 = principal, 1… = les suivants. */
    var roofSel by mutableStateOf(0)
    /** Choix de la zone d'un toit sur le plan : vrai pendant que l'écran attend les murs à couvrir (non enregistré). */
    var roofPick by mutableStateOf(false)
    /** Le toit en cours de choix vient d'être ajouté : si on annule, il est retiré. */
    var roofPickNew by mutableStateOf(false)
    val allRoofs: List<Roof> get() = listOf(roof) + roofs2
    fun roofAt(i: Int): Roof = allRoofs.getOrElse(i) { roof }
    fun setRoofAt(i: Int, r: Roof) {
        if (i <= 0) roof = r
        else if (i - 1 < roofs2.size) roofs2 = roofs2.toMutableList().also { it[i - 1] = r }
    }
    /** Allume ou éteint tous les toits. */
    fun setRoofsEnabled(on: Boolean) { roof = roof.copy(enabled = on); roofs2 = roofs2.map { it.copy(enabled = on) } }
    val roofsOn: Boolean get() = allRoofs.any { it.enabled }
    var style by mutableStateOf(HouseStyle.MODERN)
    var multi by mutableStateOf<List<Sel>>(emptyList())
    var sel: Sel?
        get() = multi.lastOrNull()
        set(v) { multi = if (v == null) emptyList() else listOf(v) }
    var squareOn by mutableStateOf(true)

    // ---- cordeau : ce qu'on pose s'aligne sur l'existant
    /** Le cordeau est tendu : murs, poteaux, portes et fenêtres s'alignent sur ce qui est déjà posé. Réglage du document (enregistré). */
    var cordeau by mutableStateOf(Cordeau.parDefaut)
    /** Traits de guidage du cordeau, montrés sur le plan pendant la pose (non enregistrés). */
    var guides by mutableStateOf<List<Cordeau.Guide>>(emptyList())
    /** Distance d'accroche du cordeau en mètres : l'écran la règle selon le zoom pour qu'elle reste la même au doigt. */
    var cordTol = 0.12f
    /** Aperçu de ce qui va être posé (porte, fenêtre, poteau) pendant que le doigt glisse. */
    var ghost by mutableStateOf<Ghost?>(null)
    /** Rectangle de sélection tendu au doigt (x0, y0, x1, y1 en m) ; null = aucun. */
    var marquee by mutableStateOf<FloatArray?>(null)

    // ---- niveaux du bâtiment
    var level by mutableStateOf(0)
    var lvMin by mutableStateOf(-1)
    var lvMax by mutableStateOf(1)
    var floorH by mutableStateOf(3.0f)
    /** Vue 3D : affiche les niveaux jusqu'à celui-ci (99 = tous). */
    var viewTo by mutableStateOf(99)

    // ---- outil Mètre (mesures affichées sur le plan, non enregistrées)
    var measures by mutableStateOf<List<MLine>>(emptyList())
    var measureInfo by mutableStateOf("")
    var measureMode by mutableStateOf(0)
    private var measurePt: Pair<Float, Float>? = null

    // ---- règles posées (mesures que l'on règle en touchant leur valeur) et cotes sur les murs
    val regles = mutableStateListOf<Regle>()
    /** Premier point d'une règle en cours de pose, en attente du point d'arrivée. */
    var reglePending by mutableStateOf<Pair<Float, Float>?>(null)
    /** Fenêtre « Régler la dimension » ouverte (null = fermée). */
    var regleDialog by mutableStateOf<RegleDlg?>(null)
    /** En réglant une dimension : tout ce qui est au-delà suit (le bâtiment s'étire). */
    var regleFollow by mutableStateOf(true)
    /** Mur dont on a touché la règle (elle ne s'affiche que pour le mur choisi du bout du doigt). */
    var regleSur by mutableStateOf(0L)
    /** Cotes, angles et marques d'angle droit qui s'affichent tout seuls sur les murs : coupés par défaut, les mesures se prennent avec la règle. */
    var cotesAuto by mutableStateOf(false)
    // ---- documentation : calques du plan 2D et cartouche des feuilles (réglages du document, pas des actions à annuler)
    var calquesCaches by mutableStateOf(CALQUES_CACHES)
    var calquesBloques by mutableStateOf<Set<Calque>>(emptySet())
    var cartouche by mutableStateOf(Cartouche())
    fun calqueVisible(c: Calque) = c !in calquesCaches
    /** Un élément ne se touche que si son calque est visible et déverrouillé. */
    fun calqueTouchable(c: Calque) = c !in calquesCaches && c !in calquesBloques
    fun montrerCalque(c: Calque, on: Boolean) { calquesCaches = if (on) calquesCaches - c else calquesCaches + c }
    fun bloquerCalque(c: Calque, on: Boolean) { calquesBloques = if (on) calquesBloques + c else calquesBloques - c }

    /** Donne un nom à une pièce : le texte qui s'y trouve est renommé, sinon un texte est posé au centre de la pièce (« Retour » l'annule). */
    fun nameRoom(lv: Int, cx: Float, cy: Float, textId: Long, name: String) {
        val nm = name.trim('\n', ' ')
        if (nm.isEmpty()) return
        val i = texts.indexOfFirst { it.id == textId }
        if (i >= 0) {
            if (texts[i].text == nm) return
            snapshot(); texts[i] = texts[i].copy(text = nm); return
        }
        snapshot()
        val id = nextId++
        texts.add(tplText.copy(id = id, text = nm, x = cx, y = cy, lv = lv, lead = false, lx = 0f, ly = 0f, show = 0, rot = 0f))
        textTick++
    }

    // ---- verrouillage objet par objet
    /**
     * Objets verrouillés un par un (« W12 » = le mur 12). Un objet verrouillé reste visible et se choisit encore (pour le déverrouiller),
     * mais ne se déplace plus, ne se modifie plus et ne se supprime plus. Réglage du document : il n'est pas dans « Retour ».
     */
    var locks by mutableStateOf<Set<String>>(emptySet())
    /** Message à montrer une fois à l'écran (l'écran l'affiche puis le remet à null). */
    var notice by mutableStateOf<String?>(null)

    fun lockKey(s: Sel): String = when (s) {
        is Sel.W -> "W" + s.id; is Sel.O -> "O" + s.id; is Sel.C -> "C" + s.id; is Sel.S -> "S" + s.id
        is Sel.D -> "D" + s.id; is Sel.T -> "T" + s.id; is Sel.L -> "L" + s.id; is Sel.P -> "P" + s.id
        is Sel.X -> "X" + s.id; is Sel.G -> "G" + s.id; is Sel.B -> "B" + s.id; is Sel.K -> "K" + s.id
    }
    private fun keySel(k: String): Sel? {
        val id = k.drop(1).toLongOrNull() ?: return null
        return when (k.firstOrNull()) {
            'W' -> Sel.W(id); 'O' -> Sel.O(id); 'C' -> Sel.C(id); 'S' -> Sel.S(id); 'D' -> Sel.D(id); 'T' -> Sel.T(id)
            'L' -> Sel.L(id); 'P' -> Sel.P(id); 'X' -> Sel.X(id); 'G' -> Sel.G(id); 'B' -> Sel.B(id); 'K' -> Sel.K(id)
            else -> null
        }
    }
    private fun exists(s: Sel): Boolean = when (s) {
        is Sel.W -> walls.any { it.id == s.id }; is Sel.O -> openings.any { it.id == s.id }; is Sel.C -> columns.any { it.id == s.id }
        is Sel.S -> slabs.any { it.id == s.id }; is Sel.D -> decos.any { it.id == s.id }; is Sel.T -> stairs.any { it.id == s.id }
        is Sel.L -> texts.any { it.id == s.id }; is Sel.P -> pegs.any { it.id == s.id }; is Sel.X -> axes.any { it.id == s.id }
        is Sel.G -> drawings.any { it.id == s.id }; is Sel.B -> barres.any { it.id == s.id }; is Sel.K -> coupes.any { it.id == s.id }
    }
    fun isLocked(s: Sel) = lockKey(s) in locks
    private fun wallLocked(id: Long) = ("W" + id) in locks
    /** Objets verrouillés qui existent encore (les clés d'objets supprimés depuis ne comptent pas). */
    fun lockedList(): List<Sel> = locks.mapNotNull { keySel(it) }.filter { exists(it) }
    fun lockedCount(): Int = lockedList().size
    /** Nombre d'éléments verrouillés parmi ceux qui sont choisis. */
    fun lockedInSel(): Int = multi.count { isLocked(it) }

    /** Verrouille ce qui est choisi. Renvoie le message à montrer. */
    fun lockSel(): String {
        if (multi.isEmpty()) return "Choisissez d'abord ce qu'il faut verrouiller"
        val n = multi.count { !isLocked(it) }
        locks = locks + multi.map { lockKey(it) }
        return when (n) { 0 -> "Déjà verrouillé"; 1 -> "Verrouillé : il ne bougera plus"; else -> "$n éléments verrouillés" }
    }
    /** Déverrouille ce qui est choisi. */
    fun unlockSel(): String {
        if (multi.isEmpty()) return "Choisissez d'abord ce qu'il faut déverrouiller"
        val n = multi.count { isLocked(it) }
        locks = locks - multi.map { lockKey(it) }.toSet()
        return when (n) { 0 -> "Rien n'était verrouillé"; 1 -> "Déverrouillé"; else -> "$n éléments déverrouillés" }
    }
    /** Déverrouille tout le projet. Renvoie le nombre d'éléments libérés. */
    fun unlockAll(): Int { val n = lockedCount(); locks = emptySet(); return n }
    /** Choisit tous les éléments verrouillés du niveau pour les voir (et les déverrouiller). */
    fun selectLocked(): String {
        val l = lockedList().filter { s ->
            when (s) {
                is Sel.W -> walls.any { it.id == s.id && it.lv == level }
                is Sel.O -> openings.any { o -> o.id == s.id && walls.any { it.id == o.wallId && it.lv == level } }
                is Sel.C -> columns.any { it.id == s.id && it.lv == level }
                is Sel.S -> slabs.any { it.id == s.id && it.lv == level }
                is Sel.D -> decos.any { it.id == s.id && it.lv == level }
                is Sel.T -> stairs.any { it.id == s.id && it.lv == level }
                is Sel.L -> texts.any { it.id == s.id && it.lv == level }
                is Sel.P -> pegs.any { it.id == s.id && it.lv == level }
                is Sel.G -> drawings.any { it.id == s.id && it.lv == level }
                is Sel.B -> barres.any { it.id == s.id && it.lv == level }
                else -> true
            }
        }
        multi = l
        return if (l.isEmpty()) "Aucun élément verrouillé sur ce niveau" else "${l.size} élément" + (if (l.size > 1) "s" else "") + " verrouillé" + (if (l.size > 1) "s" else "") + " choisi" + (if (l.size > 1) "s" else "")
    }
    /** Où poser le cadenas d'un élément verrouillé sur le plan du niveau affiché (null = pas sur ce niveau). */
    fun lockAnchor(s: Sel): Pair<Float, Float>? = when (s) {
        is Sel.W -> walls.firstOrNull { it.id == s.id && it.lv == level }?.let { (it.ax + it.bx) / 2 to (it.ay + it.by) / 2 }
        is Sel.O -> openings.firstOrNull { it.id == s.id }?.let { opCenter(it) }
        is Sel.C -> columns.firstOrNull { it.id == s.id && it.lv == level }?.let { it.x to it.y }
        is Sel.S -> slabs.firstOrNull { it.id == s.id && it.lv == level && it.pts.isNotEmpty() }?.let { sl -> sl.pts.map { it.first }.average().toFloat() to sl.pts.map { it.second }.average().toFloat() }
        is Sel.D -> decos.firstOrNull { it.id == s.id && it.lv == level }?.let { it.x to it.y }
        is Sel.T -> stairs.firstOrNull { it.id == s.id && it.lv == level }?.let { it.x to it.y }
        is Sel.L -> texts.firstOrNull { it.id == s.id && it.lv == level }?.let { it.x to it.y }
        is Sel.P -> pegs.firstOrNull { it.id == s.id && it.lv == level }?.let { it.x to it.y }
        is Sel.G -> drawings.firstOrNull { it.id == s.id && it.lv == level }?.let { d -> val q = dessinPts(d); if (q.isEmpty()) null else q.map { it.first }.average().toFloat() to q.map { it.second }.average().toFloat() }
        is Sel.B -> barres.firstOrNull { it.id == s.id && it.lv == level }?.let { (it.ax + it.bx) / 2 to (it.ay + it.by) / 2 }
        is Sel.X -> axes.firstOrNull { it.id == s.id }?.let { (it.x1 + it.x2) / 2 to (it.y1 + it.y2) / 2 }
        is Sel.K -> coupes.firstOrNull { it.id == s.id }?.let { (it.x1 + it.x2) / 2 to (it.y1 + it.y2) / 2 }
    }

    /** Un élément verrouillé ne se modifie pas : message à montrer et refus. */
    private fun editOk(s: Sel): Boolean {
        if (!isLocked(s)) return true
        notice = "Cet élément est verrouillé : déverrouillez-le pour le modifier"
        return false
    }
    // modifications faites depuis les panneaux de réglages : refusées sur un élément verrouillé
    fun editWall(w: Wall) { if (editOk(Sel.W(w.id))) updateWall(w) }
    fun editOpening(o: Opening) { if (editOk(Sel.O(o.id))) updateOpening(o) }
    fun editColumn(c: Poteau) { if (editOk(Sel.C(c.id))) updateColumn(c) }
    fun editSlab(sl: Slab) { if (editOk(Sel.S(sl.id))) updateSlab(sl) }
    fun editDeco(d: Deco) { if (editOk(Sel.D(d.id))) updateDeco(d) }
    fun editStair(st: Stair) { if (editOk(Sel.T(st.id))) updateStair(st) }
    fun editBarre(b: Barre) { if (editOk(Sel.B(b.id))) updateBarre(b) }

    // ---- sélection par zone
    /** Zone : false = le nouveau choix remplace l'ancien ; true = il s'ajoute. */
    var marqueeAdd by mutableStateOf(false)

    /**
     * Choisit tout ce que le rectangle (a)–(b) couvre sur le niveau. Tiré de gauche à droite : seulement ce qui est entièrement dedans.
     * Tiré de droite à gauche : tout ce que le rectangle touche. Les calques cachés ou bloqués ne se choisissent pas. Renvoie le message à montrer.
     */
    fun selectInRect(ax: Float, ay: Float, bx: Float, by: Float, add: Boolean = false): String {
        val crossing = bx < ax
        val r = Zones.rect(ax, ay, bx, by)
        fun hit(pts: List<Pair<Float, Float>>, closed: Boolean) = if (crossing) Zones.touches(r, pts, closed) else Zones.inside(r, pts)
        val found = ArrayList<Sel>()
        val lv = level
        if (calqueTouchable(Calque.MURS)) for (w in walls) if (w.lv == lv && hit(Zones.wallBox(w.ax, w.ay, w.bx, w.by, w.t), true)) found.add(Sel.W(w.id))
        if (calqueTouchable(Calque.OUVERTURES)) for (o in openings) {
            val wl = walls.firstOrNull { it.id == o.wallId && it.lv == lv } ?: continue
            val len = wl.len; if (len < 1e-4f) continue
            val ux = (wl.bx - wl.ax) / len; val uy = (wl.by - wl.ay) / len
            val cx = wl.ax + (wl.bx - wl.ax) * o.t; val cy = wl.ay + (wl.by - wl.ay) * o.t
            if (hit(listOf((cx - ux * o.w / 2) to (cy - uy * o.w / 2), (cx + ux * o.w / 2) to (cy + uy * o.w / 2)), false)) found.add(Sel.O(o.id))
        }
        if (calqueTouchable(Calque.STRUCTURE)) {
            for (c in columns) if (c.lv == lv && hit(Zones.box(c.x, c.y, c.size, c.depth), true)) found.add(Sel.C(c.id))
            for (b in barres) if (b.lv == lv && hit(listOf(b.ax to b.ay, b.bx to b.by), false)) found.add(Sel.B(b.id))
        }
        for (sl in slabs) if (sl.lv == lv && calqueTouchable(slabCalque(sl)) && hit(sl.pts, true)) found.add(Sel.S(sl.id))
        if (calqueTouchable(Calque.MOBILIER)) for (d in decos) if (d.lv == lv && hit(Zones.box(d.x, d.y, d.w, d.d, d.rot), true)) found.add(Sel.D(d.id))
        if (calqueTouchable(Calque.ESCALIERS)) for (st in stairs) if (st.lv == lv) {
            val g = stairGeo(st)
            if (hit(Zones.box(st.x, st.y, g.hu * 2, g.hv * 2, st.rot), true)) found.add(Sel.T(st.id))
        }
        if (calqueTouchable(Calque.TEXTES)) for (t in texts) if (t.lv == lv && hit(listOf(t.x to t.y), false)) found.add(Sel.L(t.id))
        if (calqueTouchable(Calque.PIQUETS)) for (g in pegs) if (g.lv == lv && hit(listOf(g.x to g.y), false)) found.add(Sel.P(g.id))
        if (calqueTouchable(Calque.DESSINS)) for (d in drawings) if (d.lv == lv && hit(dessinPts(d), d.kind == DKind.HATCH || d.closed)) found.add(Sel.G(d.id))
        val res = if (add) (multi + found).distinct() else found
        multi = res
        val n = found.size
        return if (n == 0) (if (crossing) "Rien dans la zone" else "Rien d'entièrement dans la zone : tirez de droite à gauche pour prendre aussi ce que la zone touche")
            else (if (n == 1) "1 élément choisi" else "$n éléments choisis") + (if (crossing) " (la zone touche)" else " (entièrement dans la zone)")
    }

    /** Ajoute / retire un élément de la sélection (null = tout désélectionner). */
    fun toggleSel(s: Sel?) {
        multi = when {
            s == null -> emptyList()
            s in multi -> multi - s
            else -> multi + s
        }
    }

    fun selectAll() {
        multi = walls.filter { it.lv == level }.map { Sel.W(it.id) } + columns.filter { it.lv == level }.map { Sel.C(it.id) } +
            slabs.filter { it.lv == level }.map { Sel.S(it.id) } + decos.filter { it.lv == level }.map { Sel.D(it.id) } +
            stairs.filter { it.lv == level }.map { Sel.T(it.id) } + texts.filter { it.lv == level }.map { Sel.L(it.id) } +
            pegs.filter { it.lv == level }.map { Sel.P(it.id) } + drawings.filter { it.lv == level }.map { Sel.G(it.id) } +
            barres.filter { it.lv == level }.map { Sel.B(it.id) }
    }

    /** Tous les éléments d'un même genre sur le niveau (murs, portes, fenêtres, poteaux, dalles, gazon, objets, escaliers, marches). */
    private fun kindList(tool: Tool): List<Sel> {
        val lv = level
        return when (tool) {
            Tool.WALL -> walls.filter { it.lv == lv }.map { Sel.W(it.id) }
            Tool.DOOR, Tool.WINDOW -> {
                val ty = if (tool == Tool.DOOR) OType.DOOR else OType.WINDOW
                openings.filter { o -> o.type == ty && walls.any { it.id == o.wallId && it.lv == lv } }.map { Sel.O(it.id) }
            }
            Tool.COLUMN -> columns.filter { it.lv == lv }.map { Sel.C(it.id) }
            Tool.SLAB -> slabs.filter { it.lv == lv && it.name == "Dalle" }.map { Sel.S(it.id) }
            Tool.SURFACE -> slabs.filter { it.lv == lv && it.name != "Dalle" }.map { Sel.S(it.id) }
            Tool.DECO -> decos.filter { it.lv == lv }.map { Sel.D(it.id) }
            Tool.STAIR -> stairs.filter { it.lv == lv && !it.kind.entry }.map { Sel.T(it.id) }
            Tool.ENTRY -> stairs.filter { it.lv == lv && it.kind.entry }.map { Sel.T(it.id) }
            Tool.TEXT -> texts.filter { it.lv == lv }.map { Sel.L(it.id) }
            Tool.DRAW -> drawings.filter { it.lv == lv }.map { Sel.G(it.id) }
            Tool.BEAM -> barres.filter { it.lv == lv && it.kind == BarKind.POUTRE }.map { Sel.B(it.id) }
            Tool.RAIL -> barres.filter { it.lv == lv && it.kind == BarKind.GARDE_CORPS }.map { Sel.B(it.id) }
            Tool.PEG -> if (pegMode == 1) axes.map { Sel.X(it.id) } else pegs.filter { it.lv == lv }.map { Sel.P(it.id) }
            Tool.SECTION -> coupes.map { Sel.K(it.id) }
            else -> emptyList()
        }
    }

    /** Choisit d'un coup tous les éléments du genre de l'outil (null = tout le niveau). */
    fun selectKind(tool: Tool?) {
        if (tool == null) selectAll() else multi = kindList(tool)
    }

    fun countKind(tool: Tool?): Int =
        if (tool == null) walls.count { it.lv == level } + columns.count { it.lv == level } + slabs.count { it.lv == level } +
            decos.count { it.lv == level } + stairs.count { it.lv == level } + texts.count { it.lv == level } + pegs.count { it.lv == level } + drawings.count { it.lv == level } + barres.count { it.lv == level }
        else kindList(tool).size
    var tplWall by mutableStateOf(Wall(0, 0f, 0f, 0f, 0f))
    var tplCol by mutableStateOf(Poteau(0, 0f, 0f))
    var tplSlab by mutableStateOf(Slab(0, emptyList()))
    var tplDoor by mutableStateOf(Opening(0, 0, 0.5f, OType.DOOR, 0.9f, 0f, 2.05f, Mat.BOIS))
    var tplWin by mutableStateOf(Opening(0, 0, 0.5f, OType.WINDOW, 1.2f, 0.9f, 1.2f, Mat.PVC))
    private val history = ArrayDeque<Snap>()
    private var nextId = 1L

    private val future = ArrayDeque<Snap>()
    val canRedo: Boolean get() = future.isNotEmpty()

    private fun current() = Snap(walls.toList(), openings.toList(), columns.toList(), slabs.toList(), decos.toList(), stairs.toList(), texts.toList(), pegs.toList(), axes.toList(), drawings.toList(), barres.toList(), regles.toList(), terrain, coupes.toList())

    private var noSnap = false      // vrai pendant une opération qui doit ne laisser qu'un seul « Retour »

    private fun snapshot() {
        if (noSnap) return
        history.addLast(current())
        if (history.size > 50) history.removeFirst()
        future.clear()
    }

    private fun restore(s: Snap) {
        walls.clear(); walls.addAll(s.walls)
        openings.clear(); openings.addAll(s.openings)
        columns.clear(); columns.addAll(s.columns)
        slabs.clear(); slabs.addAll(s.slabs)
        decos.clear(); decos.addAll(s.decos)
        stairs.clear(); stairs.addAll(s.stairs)
        texts.clear(); texts.addAll(s.texts)
        pegs.clear(); pegs.addAll(s.pegs)
        axes.clear(); axes.addAll(s.axes)
        drawings.clear(); drawings.addAll(s.drawings)
        barres.clear(); barres.addAll(s.barres)
        regles.clear(); regles.addAll(s.regles)
        terrain = s.terrain
        coupes.clear(); coupes.addAll(s.coupes)
        sel = null
    }

    /** Retour : annule la dernière modification. */
    fun undo() {
        val s = history.removeLastOrNull() ?: return
        future.addLast(current())
        restore(s)
    }

    /** Rétablir : refait ce que « Retour » vient d'annuler. */
    fun redo() {
        val s = future.removeLastOrNull() ?: return
        history.addLast(current())
        restore(s)
    }

    fun addWall(w: Wall) {
        snapshot(); val id = nextId++; walls.add(w.copy(id = id, lv = level))
        healJunctions(setOf(id), 0.05f); sel = Sel.W(id)
    }
    /**
     * Dessus (m, depuis le sol de l'étage) de la dalle surélevée qui porte le point (x, y), à moins de tol du bord ; 0 s'il n'y en a pas.
     * Une dalle est « surélevée » quand son dessous est à au moins 25 cm du sol de l'étage (posée sur des poteaux, par exemple).
     */
    fun slabTopAt(x: Float, y: Float, lv: Int, tol: Float = 0f): Float {
        var best = 0f
        for (sl in slabs) {
            if (sl.lv != lv || sl.pts.size < 3 || sl.z < 0.25f) continue
            if (sl.sub != SlabSub.DALLE && sl.sub != SlabSub.BALCON && sl.sub != SlabSub.TERRASSE) continue
            if (sl.sub == SlabSub.DALLE && sl.name != "Dalle") continue            // gazon, tapis : décor du sol
            var on = inside(sl.pts, x, y)
            if (!on && tol > 0f) for (i in sl.pts.indices) {
                val a = sl.pts[i]; val b = sl.pts[(i + 1) % sl.pts.size]
                if (segDist(x, y, a.first, a.second, b.first, b.second) <= tol) { on = true; break }
            }
            if (on) best = max(best, sl.z + sl.t)
        }
        return best
    }

    /** Pied qu'aurait ce mur s'il se posait sur la dalle qui le porte (milieu et deux bouts sur la dalle) ; 0 s'il part du sol. */
    fun wallBaseFor(w: Wall): Float {
        val lv = w.lv
        val zm = slabTopAt((w.ax + w.bx) / 2, (w.ay + w.by) / 2, lv, 0.15f)
        val za = slabTopAt(w.ax, w.ay, lv, 0.15f)
        val zz = slabTopAt(w.bx, w.by, lv, 0.15f)
        if (zm <= 0f || za <= 0f || zz <= 0f) return 0f
        return minOf(zm, za, zz)
    }

    /**
     * autoBase : un mur tracé sur une dalle surélevée (posée sur des poteaux, par exemple) prend son pied sur la dalle au lieu de partir du sol :
     * son pied est le dessus de la dalle, et sa hauteur se compte à partir de là.
     */
    fun addWalls(list: List<Wall>, autoBase: Boolean = false) {
        snapshot(); var first = 0L; val ids = HashSet<Long>()
        list.forEachIndexed { i, w0 ->
            val id = nextId++; ids.add(id); if (i == 0) first = id
            var w = w0.copy(id = id, lv = level)
            if (autoBase && w.zb <= 0f) { val b = wallBaseFor(w); if (b > 0f) w = w.copy(zb = b, h = b + w.h) }
            walls.add(w)
        }
        healJunctions(ids, 0.05f)
        sel = if (list.size == 1) Sel.W(first) else null
        regleSur = 0L
    }
    fun addSlab(pts: List<Pair<Float, Float>>) {
        snapshot(); val id = nextId++
        // une semelle se pose toujours au plus bas niveau, sous le sol ; son calque s'allume pour qu'on la voie
        val sl = if (tplSlab.sub == SlabSub.FONDATION) { montrerCalque(Calque.FONDATIONS, true); tplSlab.copy(id = id, pts = pts, lv = Fond.niveau(this), z = -fond.d, t = fond.h, tag = "") } else tplSlab.copy(id = id, pts = pts, lv = level)
        slabs.add(sl); sel = Sel.S(id)
    }
    fun addColumn(x: Float, y: Float) {
        val (sx, sy) = snapG(x, y); snapshot()
        val id = nextId++; columns.add(tplCol.copy(id = id, x = sx, y = sy, lv = level)); sel = Sel.C(id)
    }
    fun updateWall(w: Wall) { val i = walls.indexOfFirst { it.id == w.id }; if (i >= 0) walls[i] = w }
    fun updateOpening(o: Opening) { val i = openings.indexOfFirst { it.id == o.id }; if (i >= 0) openings[i] = o }
    fun updateBarre(b: Barre) { val i = barres.indexOfFirst { it.id == b.id }; if (i >= 0) barres[i] = b }

    /**
     * Pose une poutre ou un garde-corps sur chaque segment du tracé. Un seul « Retour » les retire tous.
     * Une poutre dont le dessous n'a pas été réglé se cale sous le haut des murs de l'étage. Renvoie un message si rien n'est posé.
     */
    fun addBarres(kind: BarKind, segs: List<Pair<Pair<Float, Float>, Pair<Float, Float>>>): String? {
        val tpl = if (kind == BarKind.POUTRE) tplBeam else tplRail
        val ok = segs.filter { hypot(it.second.first - it.first.first, it.second.second - it.first.second) >= 0.1f }
        if (ok.isEmpty()) return "Tracé trop court : tirez au moins 10 cm"
        snapshot()
        val top = walls.filter { it.lv == level }.maxOfOrNull { it.h }
        val z = if (kind == BarKind.POUTRE && abs(tpl.z - BEAM_Z_AUTO) < 0.0001f && top != null) (top - tpl.h).coerceAtLeast(0.5f) else tpl.z
        val ids = ok.map { (a, b) ->
            val id = nextId++
            barres.add(tpl.copy(id = id, ax = a.first, ay = a.second, bx = b.first, by = b.second, z = z, lv = level)); id
        }
        sel = if (ids.size == 1) Sel.B(ids[0]) else null
        return null
    }

    /** Pose une poutre ou un garde-corps sur chaque côté d'un tracé (ligne, ou contour fermé : rectangle, cercle…). */
    fun addBarreShape(kind: BarKind, pts: List<Pair<Float, Float>>, closed: Boolean): String? {
        val segs = ArrayList<Pair<Pair<Float, Float>, Pair<Float, Float>>>()
        for (i in 0 until (if (closed) pts.size else pts.size - 1)) segs.add(pts[i] to pts[(i + 1) % pts.size])
        return addBarres(kind, segs)
    }

    /** Change la longueur d'une poutre ou d'un garde-corps : le point de départ reste en place, l'autre bout avance ou recule. */
    fun resizeBarre(id: Long, newLen: Float) {
        val b = barres.firstOrNull { it.id == id } ?: return
        val l = b.len.coerceAtLeast(1e-4f)
        val nl = newLen.coerceAtLeast(0.1f)
        updateBarre(b.copy(bx = rm(b.ax + (b.bx - b.ax) / l * nl), by = rm(b.ay + (b.by - b.ay) / l * nl)))
    }

    /** Côtés d'une dalle qui portent un garde-corps : tous, sauf ceux qui longent un mur (le côté de la porte du balcon). */
    fun railEdges(sl: Slab): List<Pair<Pair<Float, Float>, Pair<Float, Float>>> {
        if (sl.rail <= 0f || sl.pts.size < 3) return emptyList()
        val out = ArrayList<Pair<Pair<Float, Float>, Pair<Float, Float>>>()
        for (i in sl.pts.indices) {
            val a = sl.pts[i]; val b = sl.pts[(i + 1) % sl.pts.size]
            val l = hypot(b.first - a.first, b.second - a.second)
            if (l < 0.05f) continue
            val mx = (a.first + b.first) / 2; val my = (a.second + b.second) / 2
            val ex = (b.first - a.first) / l; val ey = (b.second - a.second) / l
            val onWall = walls.any { w ->
                w.lv == sl.lv && w.len > 0.05f && segDist(mx, my, w.ax, w.ay, w.bx, w.by) <= w.t / 2 + 0.12f &&
                    abs(ex * (w.by - w.ay) - ey * (w.bx - w.ax)) / w.len < 0.15f
            }
            if (!onWall) out.add(a to b)
        }
        return out
    }

    /** Change le genre de la dalle choisie, ou celui des prochaines dalles (balcon, terrasse, plafond…). */
    fun setSlabSub(sub: SlabSub, id: Long? = null) {
        val wallTop = walls.filter { it.lv == level }.maxOfOrNull { it.h }
        if (id == null) {
            tplSlab = slabWithSub(tplSlab, sub, level, wallTop)
            if (sub == SlabSub.FONDATION) { tplSlab = tplSlab.copy(z = -fond.d, t = fond.h); montrerCalque(Calque.FONDATIONS, true) }
            return
        }
        val sl = slabs.firstOrNull { it.id == id } ?: return
        updateSlab(slabWithSub(sl, sub, sl.lv, walls.filter { it.lv == sl.lv }.maxOfOrNull { it.h }))
    }

    // ---- fondations
    /** Pose les semelles sous les murs porteurs et les poteaux (ou un radier). Celles posées automatiquement avant sont remplacées ; celles dessinées à la main restent. */
    fun genererFondations(radier: Boolean): String {
        val lv0 = Fond.niveau(this)
        if (walls.none { it.lv == lv0 }) return "Dessinez d'abord des murs"
        val neuves = if (radier) Fond.radier(this, fond) else Fond.generer(this, fond)
        if (neuves.isEmpty()) return "Aucun mur porteur : rien à poser"
        snapshot()
        slabs.removeAll { Fond.auto(it) }
        for (s in neuves) slabs.add(s.copy(id = nextId++))
        montrerCalque(Calque.FONDATIONS, true)
        multi = emptyList()
        val nf = neuves.count { it.tag == Fond.FILANTE }; val ni = neuves.count { it.tag == Fond.ISOLEE }
        return if (radier) "Radier posé sous le bâtiment" else
            "$nf semelle${if (nf > 1) "s" else ""} filante${if (nf > 1) "s" else ""}" + (if (ni > 0) " et $ni semelle${if (ni > 1) "s" else ""} isolée${if (ni > 1) "s" else ""}" else "") + " posée${if (nf + ni > 1) "s" else ""}"
    }

    /** Retire toutes les semelles posées automatiquement (celles dessinées à la main restent). */
    fun retirerFondationsAuto(): String {
        val n = slabs.count { Fond.auto(it) }
        if (n == 0) return "Aucune semelle automatique à retirer"
        snapshot(); slabs.removeAll { Fond.auto(it) }; multi = emptyList()
        return "$n semelle${if (n > 1) "s" else ""} retirée${if (n > 1) "s" else ""}"
    }

    /** Hauteur et profondeur des semelles : s'appliquent à toutes les semelles déjà posées (sauf le radier) et aux prochaines. */
    fun reglerFondations(h: Float, d: Float, soub: Boolean) {
        fond = FondSet(h, d, soub)
        for (i in slabs.indices) {
            val s = slabs[i]
            if (s.sub != SlabSub.FONDATION || s.tag == Fond.RADIER) continue
            slabs[i] = s.copy(z = -d, t = h)
        }
        if (tplSlab.sub == SlabSub.FONDATION) tplSlab = tplSlab.copy(z = -d, t = h)
    }

    /** Emprise du bâtiment (murs, poteaux, dalles) : sert à poser la plateforme du terrain. */
    fun emprise(): FloatArray {
        val xs = ArrayList<Float>(); val ys = ArrayList<Float>()
        for (w in walls) { xs.add(w.ax); xs.add(w.bx); ys.add(w.ay); ys.add(w.by) }
        for (c in columns) { xs.add(c.x); ys.add(c.y) }
        for (s in slabs) if (s.sub != SlabSub.FONDATION && s.name == "Dalle") for (q in s.pts) { xs.add(q.first); ys.add(q.second) }
        if (xs.isEmpty()) return bounds()
        return floatArrayOf(xs.min(), ys.min(), xs.max(), ys.max())
    }

    // ---- terrain
    /** Crée un terrain plat autour du bâtiment (6 m de marge). */
    fun terrainCreer(): String {
        snapshot()
        terrain = Terrain.creer(emprise())
        montrerCalque(Calque.TERRAIN, true)
        return "Terrain créé : modelez-le avec le pinceau"
    }
    fun terrainSupprimer() { snapshot(); terrain = Terrain() }
    /** À appeler une fois au début d'un geste de pinceau : tout le geste ne laisse qu'un seul « Retour ». */
    fun terrainDebut() { snapshot() }
    fun terrainPinceau(x: Float, y: Float) { terrain = terrain.pinceau(x, y, terrainRayon, terrainForce, terrainMode) }
    fun terrainPlat() { snapshot(); terrain = terrain.plat(0f) }
    fun terrainPente(cap: Float, pct: Float) { snapshot(); val e = emprise(); terrain = terrain.pente(cap, pct, (e[0] + e[2]) / 2, (e[1] + e[3]) / 2) }
    /** Butte (hauteur positive) ou creux (négative) au centre de la vue. */
    fun terrainButte(hauteur: Float) { snapshot(); terrain = terrain.butte(viewCenter.first, viewCenter.second, terrainRayon * 1.5f, hauteur) }
    fun terrainReglage(platform: Boolean = terrain.platform, platZ: Float = terrain.platZ, margin: Float = terrain.margin, talus: Float = terrain.talus) {
        terrain = terrain.copy(platform = platform, platZ = platZ.coerceIn(-2f, -0.02f), margin = margin.coerceIn(0f, 10f), talus = talus.coerceIn(0.3f, 5f))
    }
    /** Déblai et remblai (m³) du terrassement de la plateforme. */
    fun terrainVolumes(): Pair<Float, Float> = if (terrain.platform) terrain.volumes(emprise()) else 0f to 0f

    fun updateColumn(c: Poteau) { val i = columns.indexOfFirst { it.id == c.id }; if (i >= 0) columns[i] = c }
    fun addSurface(pts: List<Pair<Float, Float>>) { snapshot(); val id = nextId++; slabs.add(tplSurf.copy(id = id, pts = pts, lv = level)); sel = Sel.S(id) }

    /** Garder le dessin quand on le transforme en autre chose (sinon il est remplacé par le résultat). Non enregistré dans le projet. */
    var keepDrawing by mutableStateOf(false)

    /** Un arc coupé en segments égaux : juste assez pour que la corde s'écarte de l'arc de 3 cm au plus (un grand arc donne plus de murs, un petit en donne peu). */
    private fun arcEnSegments(d: Dessin, eps: Float): List<Pair<Float, Float>> {
        val dense = dessinPts(d)
        if (d.pts.size < 3 || dense.size <= 2) return dense
        var len = 0f
        for (i in 0 until dense.size - 1) len += hypot(dense[i + 1].first - dense[i].first, dense[i + 1].second - dense[i].second)
        val a = d.pts[0]; val m = d.pts[1]; val b = d.pts[2]
        val ab = hypot(m.first - a.first, m.second - a.second); val bc = hypot(b.first - m.first, b.second - m.second); val ca = hypot(a.first - b.first, a.second - b.second)
        val aire2 = abs((m.first - a.first) * (b.second - a.second) - (b.first - a.first) * (m.second - a.second))
        val r = ab * bc * ca / (2f * aire2).coerceAtLeast(1e-6f)
        val pas = 2f * kotlin.math.acos((1f - eps / r).coerceIn(-1f, 1f))
        val n = kotlin.math.ceil((len / r) / pas.coerceAtLeast(0.05f)).toInt().coerceIn(2, 48)
        return arcPoints(a, m, b, n)
    }

    /** Contour d'un dessin, prêt à devenir un mur ou une surface : un arc devient quelques segments (écart de 3 cm au plus), les points confondus sont retirés. */
    fun dessinContour(d: Dessin): Pair<List<Pair<Float, Float>>, Boolean> {
        val closed = d.closed || d.kind == DKind.HATCH
        val src = if (d.kind == DKind.ARC) arcEnSegments(d, 0.03f) else d.pts
        val out = ArrayList<Pair<Float, Float>>()
        for (q in src) if (out.isEmpty() || hypot(q.first - out.last().first, q.second - out.last().second) >= 0.01f) out.add(q)
        if (closed && out.size > 1 && hypot(out[0].first - out.last().first, out[0].second - out.last().second) < 0.01f) out.removeAt(out.size - 1)
        return out to closed
    }

    private fun slabModele(to: ConvTo): Slab {
        if (to == ConvTo.GAZON) return tplSurf
        val sub = when (to) { ConvTo.BALCON -> SlabSub.BALCON; ConvTo.TERRASSE -> SlabSub.TERRASSE; ConvTo.PLAFOND -> SlabSub.PLAFOND; else -> SlabSub.DALLE }
        if (tplSlab.sub == sub) return tplSlab
        return slabWithSub(tplSlab, sub, level, walls.filter { it.lv == level }.maxOfOrNull { it.h })
    }

    private fun pluriel(n: Int, un: String, plus: String) = if (n <= 1) "$n $un" else "$n $plus"

    /**
     * Transforme des dessins en mur, poutre, garde-corps, dalle, balcon, terrasse, plafond, gazon ou poteaux, en gardant leur tracé.
     * Un seul « Retour » remet tout comme avant. Un dessin qui ne convient pas (trop court, pas assez de points) reste en place.
     * Les éléments créés sont choisis à la fin, pour pouvoir régler leur épaisseur, leur hauteur, etc.
     */
    fun convertDrawings(ids: Collection<Long>, to: ConvTo): String {
        val ds = drawings.filter { it.id in ids && it.lv == level }
        if (ds.isEmpty()) return "Choisissez d'abord un dessin"
        class Prep(val d: Dessin, val pts: List<Pair<Float, Float>>, val closed: Boolean)
        val bons = ArrayList<Prep>(); var refus = 0
        for (d in ds) {
            val (pts, closed) = dessinContour(d)
            var len = 0f
            for (i in 0 until pts.size - 1) len += hypot(pts[i + 1].first - pts[i].first, pts[i + 1].second - pts[i].second)
            if (closed && pts.size >= 3) len += hypot(pts[0].first - pts.last().first, pts[0].second - pts.last().second)
            val ok = when {
                to.surface -> pts.size >= 3 && polyArea(pts) >= 0.01f
                to == ConvTo.POTEAUX -> pts.isNotEmpty()
                else -> pts.size >= 2 && len >= 0.1f
            }
            if (ok) bons.add(Prep(d, pts, closed || to.surface)) else refus++
        }
        if (bons.isEmpty()) return when {
            to.surface -> "Une surface demande un contour d'au moins trois points : fermez le dessin ou ajoutez des points"
            else -> "Dessin trop court : il faut au moins 10 cm"
        }
        val wB = walls.map { it.id }.toSet(); val bB = barres.map { it.id }.toSet(); val sB = slabs.map { it.id }.toSet(); val cB = columns.map { it.id }.toSet()
        snapshot(); noSnap = true
        try {
            val modele = if (to.surface) slabModele(to) else null
            for (b in bons) when (to) {
                ConvTo.MUR -> {
                    val ws = outlineWalls(b.pts, tplWall, b.closed).filter { it.len >= 0.05f }
                    val nouveaux = HashSet<Long>()
                    for (w in ws) { val id = nextId++; walls.add(w.copy(id = id, lv = level)); nouveaux.add(id) }
                    healJunctions(nouveaux, 0.05f)
                }
                ConvTo.POUTRE -> addBarreShape(BarKind.POUTRE, b.pts, b.closed)
                ConvTo.GARDE -> addBarreShape(BarKind.GARDE_CORPS, b.pts, b.closed)
                ConvTo.POTEAUX -> for (q in b.pts) { val id = nextId++; columns.add(tplCol.copy(id = id, x = q.first, y = q.second, lv = level)) }
                else -> { val id = nextId++; slabs.add(modele!!.copy(id = id, pts = b.pts, lv = level)) }
            }
            if (!keepDrawing) { val faits = bons.map { it.d.id }.toSet(); drawings.removeAll { it.id in faits } }
        } finally { noSnap = false }
        val made = walls.filter { it.id !in wB }.map { Sel.W(it.id) } + barres.filter { it.id !in bB }.map { Sel.B(it.id) } +
            slabs.filter { it.id !in sB }.map { Sel.S(it.id) } + columns.filter { it.id !in cB }.map { Sel.C(it.id) }
        if (made.isEmpty()) { undo(); future.clear(); return "Dessin trop court pour devenir un élément" }
        multi = made
        val n = made.size
        val quoi = when (to) {
            ConvTo.MUR -> pluriel(n, "mur", "murs")
            ConvTo.POUTRE -> pluriel(n, "poutre", "poutres")
            ConvTo.GARDE -> pluriel(n, "garde-corps", "garde-corps")
            ConvTo.POTEAUX -> pluriel(n, "poteau", "poteaux")
            ConvTo.DALLE -> pluriel(n, "dalle", "dalles")
            ConvTo.BALCON -> pluriel(n, "balcon", "balcons")
            ConvTo.TERRASSE -> pluriel(n, "terrasse", "terrasses")
            ConvTo.PLAFOND -> pluriel(n, "plafond", "plafonds")
            ConvTo.GAZON -> pluriel(n, "gazon", "gazons")
        }
        return (if (bons.size == 1) "Dessin transformé en $quoi" else "${bons.size} dessins transformés en $quoi") +
            (if (refus > 0) " · ${pluriel(refus, "dessin laissé", "dessins laissés")} en place (contour trop court)" else "") + ". « Retour » pour annuler."
    }
    /** Étage le plus haut (visible) qui porte des murs : c'est là que s'appuie le toit. */
    fun topWallLevel(): Int = walls.filter { it.lv <= viewTo }.maxOfOrNull { it.lv } ?: 0

    /** Pose l'objet choisi en (x, y). Renvoie un message si la pose est refusée (fenêtre de toit sans toit, par exemple). */
    fun addDeco(x: Float, y: Float, forceType: DecoType? = null): String? {
        val (sx, sy) = if (forceType == DecoType.ROOF_WIN) snap(x, y) else snapG(x, y)
        val li = if (forceType != null) null else tplLib
        val t = forceType ?: li?.type ?: tplDeco
        var rot = 0f
        if (t == DecoType.ROOF_WIN) {
            val pentes = allRoofs.filter { it.enabled && it.type != RoofType.FLAT }
            if (pentes.isEmpty()) return "Une fenêtre de toit se pose sur un toit à pente : activez-le d'abord dans l'onglet Toit"
            if (walls.none { it.lv == level }) return "Dessinez d'abord les murs de la maison"
            val cand = pentes.mapNotNull { r -> roofGeom(r)?.let { g -> Triple(r, g, roofRect(r)!!) } }
            val ici = cand.filter { it.second.lv == level }
            if (ici.isEmpty()) {
                val c0 = cand.firstOrNull()
                return if (c0 != null && c0.first.zone != null) "Passez à l'étage qui porte le toit (" + levelName(c0.second.lv) + ") pour poser une fenêtre de toit"
                else "Passez au dernier étage (" + levelName(topWallLevel()) + ") pour poser une fenêtre de toit"
            }
            val sur = ici.firstOrNull { sx >= it.third[0] && sx <= it.third[2] && sy >= it.third[1] && sy <= it.third[3] }
                ?: return "Touchez l'intérieur du toit, au-dessus de la maison"
            rot = if (sur.first.ridgeX) 0f else 90f
        }
        snapshot()
        val id = nextId++
        decos.add(
            if (li != null) Deco(id, t, sx, sy, li.w, li.d, li.h, rot, li.tint, level, li.z, li.name, li.shape)
            else if (t == DecoType.ROOF_WIN) Deco(id, t, sx, sy, roofWin.first, roofWin.second, t.h, rot, -1, level, 0f)
            else Deco(id, t, sx, sy, t.w, t.d, t.h, 0f, -1, level, t.z)
        )
        sel = Sel.D(id)
        return null
    }

    /** Rectangle (xmin, ymin, xmax, ymax) des murs d'un niveau. */
    private fun levelBounds(lv: Int): FloatArray {
        val ws = walls.filter { it.lv == lv }
        if (ws.isEmpty()) return floatArrayOf(0f, 0f, 0f, 0f)
        return floatArrayOf(ws.minOf { min(it.ax, it.bx) }, ws.minOf { min(it.ay, it.by) }, ws.maxOf { max(it.ax, it.bx) }, ws.maxOf { max(it.ay, it.by) })
    }
    /**
     * Où se pose le toit r. Sans zone : sur le dernier étage visible (all = vrai : sur le dernier étage, quelle que soit la vue 3D).
     * Avec zone : sur les murs qui sont dans la zone, à l'étage le plus haut où il y en a. Null s'il n'y a pas de mur pour le porter.
     */
    fun roofGeom(r: Roof, all: Boolean = false): RoofGeom? {
        val maxLv = if (all) Int.MAX_VALUE else viewTo
        val z = r.zone
        if (z == null) {
            val tl = walls.filter { it.lv <= maxLv }.maxOfOrNull { it.lv } ?: return null
            val tw = walls.filter { it.lv == tl }
            if (tw.isEmpty()) return null
            return RoofGeom(levelBounds(tl), tl, tl * floorH + tw.maxOf { it.h }, tw.first())
        }
        if (z.size < 4) return null
        val m = 0.15f
        val inZ = walls.filter { it.lv <= maxLv && it.ax >= z[0] - m && it.bx >= z[0] - m && it.ax <= z[2] + m && it.bx <= z[2] + m && it.ay >= z[1] - m && it.by >= z[1] - m && it.ay <= z[3] + m && it.by <= z[3] + m }
        if (inZ.isEmpty()) return null
        val tl = inZ.maxOf { it.lv }
        val tw = inZ.filter { it.lv == tl }
        return RoofGeom(floatArrayOf(z[0], z[1], z[2], z[3]), tl, tl * floorH + tw.maxOf { it.h }, tw.first())
    }

    /** Emprise du toit r avec son débord (x0, y0, x1, y1), ou null s'il n'a pas de mur pour le porter. */
    fun roofRect(r: Roof, all: Boolean = false): FloatArray? {
        val g = roofGeom(r, all) ?: return null
        val o = r.overhang
        return floatArrayOf(g.b[0] - o, g.b[1] - o, g.b[2] + o, g.b[3] + o)
    }

    /** Emprise (x0, y0, x1, y1) des murs choisis, ou null si aucun mur n'est choisi. */
    fun selectedWallsZone(): List<Float>? {
        val ws = multi.filterIsInstance<Sel.W>().mapNotNull { s -> walls.firstOrNull { it.id == s.id } }
        if (ws.isEmpty()) return null
        return listOf(ws.minOf { min(it.ax, it.bx) }, ws.minOf { min(it.ay, it.by) }, ws.maxOf { max(it.ax, it.bx) }, ws.maxOf { max(it.ay, it.by) })
    }

    /**
     * Pose un toit sur les murs choisis. Le premier toit qui n'est pas encore posé quelque part (éteint, ou qui couvre tout) prend cette zone ;
     * sinon un nouveau toit, de même style que le dernier, est ajouté. Renvoie le message à montrer.
     */
    fun roofOnSelection(): String {
        val z = selectedWallsZone() ?: return "Choisissez d'abord les murs qui portent le toit"
        if (z[2] - z[0] < 0.3f || z[3] - z[1] < 0.3f) return "Zone trop petite pour un toit : choisissez des murs qui forment un volume"
        val list = allRoofs
        val i = list.indexOfFirst { !it.enabled || it.zone == null }
        val idx: Int
        if (i >= 0) { setRoofAt(i, list[i].copy(enabled = true, zone = z)); idx = i }
        else { roofs2 = roofs2 + list.last().copy(enabled = true, zone = z); idx = allRoofs.size - 1 }
        roofSel = idx
        return if (allRoofs.size == 1) "Toit posé sur les murs choisis" else "Toit " + (idx + 1) + " posé sur les murs choisis"
    }

    /** Ajoute un toit (même style que le toit choisi) dont la zone reste à désigner. */
    fun addRoof() {
        roofs2 = roofs2 + allRoofs.last().copy(enabled = true, zone = null)
        roofSel = allRoofs.size - 1
    }

    /** Retire le toit n (le toit principal est seulement éteint, remis à zéro). */
    fun removeRoof(n: Int) {
        if (n <= 0) { if (roofs2.isEmpty()) roof = roof.copy(enabled = false, zone = null) else { roof = roofs2.first(); roofs2 = roofs2.drop(1) } }
        else if (n - 1 < roofs2.size) roofs2 = roofs2.filterIndexed { k, _ -> k != n - 1 }
        roofSel = roofSel.coerceIn(0, allRoofs.size - 1)
    }

    /** Valide le choix de zone fait sur le plan : le toit en cours prend la zone des murs choisis. */
    fun roofPickApply(): String {
        val z = selectedWallsZone() ?: return "Choisissez d'abord les murs qui portent ce toit (touchez-les, ou tendez une zone sur le plan)"
        if (z[2] - z[0] < 0.3f || z[3] - z[1] < 0.3f) return "Zone trop petite pour un toit : choisissez des murs qui forment un volume"
        setRoofAt(roofSel, roofAt(roofSel).copy(enabled = true, zone = z))
        roofPick = false; roofPickNew = false
        multi = emptyList()
        return "Toit posé sur les murs choisis"
    }

    /** Abandonne le choix de zone ; un toit tout juste ajouté est retiré. */
    fun roofPickCancel() {
        if (roofPickNew && roofSel > 0) removeRoof(roofSel)
        roofPick = false; roofPickNew = false
    }

    fun updateDeco(d: Deco) { val i = decos.indexOfFirst { it.id == d.id }; if (i >= 0) decos[i] = d }
    fun duplicateDeco(id: Long) {
        val d = decos.firstOrNull { it.id == id } ?: return
        snapshot(); val nid = nextId++
        decos.add(d.copy(id = nid, x = d.x + 0.5f, y = d.y + 0.5f)); sel = Sel.D(nid)
    }
    // ---- textes
    fun updateText(t: Texte) { val i = texts.indexOfFirst { it.id == t.id }; if (i >= 0) texts[i] = t }

    /** Pose un texte au point touché, avec les réglages en cours (police, taille, couleur…). */
    fun addText(x: Float, y: Float, text: String, tip: Pair<Float, Float>? = null): Long {
        val clean = text.trim('\n', ' ')
        if (clean.isEmpty()) return 0L
        snapshot()
        val id = nextId++
        val rx = (x * 20).roundToInt() / 20f; val ry = (y * 20).roundToInt() / 20f
        texts.add(if (tip != null) tplText.copy(id = id, text = clean, x = rx, y = ry, lv = level, lead = true, lx = tip.first, ly = tip.second, show = 1)
            else tplText.copy(id = id, text = clean, x = rx, y = ry, lv = level, lead = false, lx = 0f, ly = 0f))
        tplText = tplText.copy(text = clean)
        sel = Sel.L(id); textTick++
        return id
    }

    /** Change le contenu d'un texte (une seule action « Retour » par modification). */
    fun setTextContent(id: Long, text: String) {
        val t = texts.firstOrNull { it.id == id } ?: return
        val clean = text.trim('\n', ' ')
        if (clean.isEmpty() || clean == t.text) return
        snapshot(); updateText(t.copy(text = clean)); tplText = tplText.copy(text = clean)
    }

    /** Change l'aspect d'un texte posé (police, taille, couleur…) et le retient pour les prochains textes. */
    fun styleText(n: Texte) { updateText(n); tplText = n.copy(id = 0L, x = 0f, y = 0f, lv = 0, lead = false, lx = 0f, ly = 0f) }

    /** Valide la fenêtre de saisie d'un texte déjà posé : contenu et aspect en une seule action « Retour ». */
    fun editText(id: Long, text: String, style: Texte) {
        val t = texts.firstOrNull { it.id == id } ?: return
        val clean = text.trim('\n', ' ')
        if (clean.isEmpty()) return
        val n = t.copy(text = clean, police = style.police, color = style.color, bold = style.bold, italic = style.italic, underline = style.underline)
        if (n == t) return
        snapshot(); updateText(n); styleText(n)
    }

    /** Un appui sur le plan avec l'outil Texte : choisit le texte touché, sinon ouvre la fenêtre pour en écrire un nouveau. */
    fun textTap(x: Float, y: Float) {
        val hit = texts.lastOrNull { it.lv == level && textHit(it, x, y, 0.15f) }
        if (hit != null) {
            if (sel == Sel.L(hit.id)) textDialog = TextDlg(hit.id, hit.x, hit.y, hit.text)
            else { sel = Sel.L(hit.id); textTick++ }
        } else {
            textDialog = TextDlg(0L, x, y, "")
        }
    }

    private fun textHit(t: Texte, x: Float, y: Float, pad: Float): Boolean {
        val b = Render.textBox(t)
        val r = -Math.toRadians(t.rot.toDouble())
        val dx = x - t.x; val dy = y - t.y
        val u = dx * cos(r).toFloat() - dy * sin(r).toFloat()
        val v = dx * sin(r).toFloat() + dy * cos(r).toFloat()
        return abs(u) <= b[0] / 2 + pad && abs(v) <= b[1] / 2 + pad
    }

    // ---- piquetage : piquets lettrés (A, B, C…) aux extrémités des murs, distances et contrôle d'équerre
    fun updatePeg(g: Piquet) { val i = pegs.indexOfFirst { it.id == g.id }; if (i >= 0) pegs[i] = g }

    /** Piquets du niveau affiché, dans l'ordre où ils ont été posés (A, B, C…). */
    fun pegList(lv: Int = level): List<Piquet> = pegs.filter { it.lv == lv }

    /** Lettre d'un rang : A… Z, puis AA, AB… */
    fun pegLetter(i: Int): String {
        var n = i; var r = ""
        do { r = ('A' + n % 26).toString() + r; n = n / 26 - 1 } while (n >= 0)
        return r
    }

    /** Première lettre libre sur le niveau. */
    fun nextPegName(): String {
        val used = pegList().map { it.name.uppercase() }.toSet()
        var i = 0
        while (pegLetter(i) in used) i++
        return pegLetter(i)
    }

    /** Extrémité de mur la plus proche du point (rayon tol, en mètres) sur le niveau affiché. */
    fun wallEndNear(x: Float, y: Float, tol: Float): Pair<Float, Float>? {
        var best: Pair<Float, Float>? = null; var bd = tol
        for (w in walls) {
            if (w.lv != level) continue
            for (q in listOf(w.ax to w.ay, w.bx to w.by)) {
                val d = hypot(x - q.first, y - q.second)
                if (d < bd) { bd = d; best = q }
            }
        }
        return best
    }

    private fun onWallInside(w: Wall, x: Float, y: Float): Boolean {
        val dx = w.bx - w.ax; val dy = w.by - w.ay
        val l2 = (dx * dx + dy * dy).coerceAtLeast(1e-6f)
        val u = ((x - w.ax) * dx + (y - w.ay) * dy) / l2
        val d = hypot(x - (w.ax + dx * u), y - (w.ay + dy * u))
        return u > 0.001f && u < 0.999f && d < 0.05f && hypot(x - w.ax, y - w.ay) > 0.05f && hypot(x - w.bx, y - w.by) > 0.05f
    }

    /** Où planter le piquet pour l'angle (nx, ny) : sur l'axe du mur, ou sur l'angle extérieur du bâtiment selon pegOuter. */
    fun pegPoint(nx: Float, ny: Float, lv: Int): Pair<Float, Float> {
        if (!pegOuter) return nx to ny
        val ws = walls.filter { it.lv == lv }
        if (ws.any { onWallInside(it, nx, ny) }) return nx to ny
        val inc = ws.filter { hypot(it.ax - nx, it.ay - ny) < 0.05f || hypot(it.bx - nx, it.by - ny) < 0.05f }
        if (inc.size != 2) return nx to ny
        // centre du bâtiment : moyenne des extrémités de murs
        var cx = 0f; var cy = 0f; var n = 0
        for (w in ws) { cx += w.ax + w.bx; cy += w.ay + w.by; n += 2 }
        if (n == 0) return nx to ny
        cx /= n; cy /= n
        val ox = nx - cx; val oy = ny - cy
        val dirs = ArrayList<FloatArray>()      // [px, py, dx, dy] : droite décalée vers l'extérieur
        for (w in inc) {
            val atA = hypot(w.ax - nx, w.ay - ny) < 0.05f
            var dx = if (atA) w.bx - w.ax else w.ax - w.bx
            var dy = if (atA) w.by - w.ay else w.ay - w.by
            val l = hypot(dx, dy).coerceAtLeast(1e-6f); dx /= l; dy /= l
            var vx = -dy; var vy = dx
            if (vx * ox + vy * oy < 0f) { vx = -vx; vy = -vy }
            dirs.add(floatArrayOf(nx + vx * w.t / 2, ny + vy * w.t / 2, dx, dy))
        }
        val a = dirs[0]; val b = dirs[1]
        val det = a[2] * (-b[3]) - a[3] * (-b[2])
        if (abs(det) < 0.05f) return nx to ny
        val rx = b[0] - a[0]; val ry = b[1] - a[1]
        val sA = (rx * (-b[3]) - ry * (-b[2])) / det
        return (a[0] + a[2] * sA) to (a[1] + a[3] * sA)
    }

    /** Appui avec l'outil Piquet : choisit le piquet touché (un second appui le renomme) ; sinon plante un piquet à l'extrémité de mur la plus proche, ou à l'endroit touché. */
    fun pegTap(x: Float, y: Float, tol: Float) {
        val hit = pegs.lastOrNull { it.lv == level && hypot(x - it.x, y - it.y) <= max(0.25f, tol * 0.7f) }
        if (hit != null) {
            if (sel == Sel.P(hit.id)) pegDialog = PegDlg(hit.id, hit.name) else sel = Sel.P(hit.id)
            return
        }
        val node = wallEndNear(x, y, tol)
        snapshot()
        val id = nextId++
        if (node != null) {
            val pt = pegPoint(node.first, node.second, level)
            pegs.add(Piquet(id, nextPegName(), pt.first, pt.second, level, node.first, node.second, false))
        } else {
            val pt = snap(x, y)
            pegs.add(Piquet(id, nextPegName(), pt.first, pt.second, level, pt.first, pt.second, true))
        }
        sel = Sel.P(id)
    }

    /** Murs qui se rejoignent en angle (ou bout libre) : les points à piquer, dans l'ordre du tour du bâtiment en partant d'en haut à gauche. */
    fun cornerNodes(): List<Pair<Float, Float>> {
        val ws = walls.filter { it.lv == level }
        if (ws.isEmpty()) return emptyList()
        val pts = ArrayList<Pair<Float, Float>>()
        for (w in ws) for (q in listOf(w.ax to w.ay, w.bx to w.by)) if (pts.none { hypot(it.first - q.first, it.second - q.second) < 0.05f }) pts.add(q)
        val res = ArrayList<Pair<Float, Float>>()
        for (q in pts) {
            if (ws.any { onWallInside(it, q.first, q.second) }) continue          // mur qui s'appuie sur un autre : ce n'est pas un angle
            val dirs = ArrayList<Double>()
            for (w in ws) {
                if (hypot(w.ax - q.first, w.ay - q.second) < 0.05f) dirs.add(atan2((w.by - w.ay).toDouble(), (w.bx - w.ax).toDouble()))
                else if (hypot(w.bx - q.first, w.by - q.second) < 0.05f) dirs.add(atan2((w.ay - w.by).toDouble(), (w.ax - w.bx).toDouble()))
            }
            // deux murs dans le prolongement l'un de l'autre : mur droit ou jonction en T / en croix, ce n'est pas un angle
            var straight = false
            for (i in dirs.indices) for (j in i + 1 until dirs.size) {
                var d = abs(dirs[i] - dirs[j]) % (2 * PI); if (d > PI) d = 2 * PI - d
                if (abs(d - PI) < 0.03) straight = true
            }
            if (straight) continue
            res.add(q)
        }
        if (res.size < 2) return res
        val cx = res.map { it.first }.average().toFloat(); val cy = res.map { it.second }.average().toFloat()
        val sorted = res.sortedBy { atan2((it.second - cy).toDouble(), (it.first - cx).toDouble()) }
        val start = sorted.indices.minByOrNull { sorted[it].first + sorted[it].second } ?: 0
        return sorted.drop(start) + sorted.take(start)
    }

    /** Pique d'un coup tous les angles des murs du niveau (A, B, C… en faisant le tour du bâtiment). Retourne le nombre de piquets posés. */
    fun pegAllCorners(): Int {
        val nodes = cornerNodes().filter { q -> pegs.none { it.lv == level && hypot(it.nx - q.first, it.ny - q.second) < 0.05f } }
        if (nodes.isEmpty()) return 0
        snapshot()
        for (q in nodes) {
            val pt = pegPoint(q.first, q.second, level)
            pegs.add(Piquet(nextId++, nextPegName(), pt.first, pt.second, level, q.first, q.second, false))
        }
        multi = emptyList()
        return nodes.size
    }

    /** Choisit où se plantent les piquets (axe du mur ou angle extérieur) et replace ceux qui sont accrochés à un mur. */
    fun choosePegOuter(v: Boolean) {
        if (pegOuter == v) return
        snapshot()
        pegOuter = v
        for (g in pegs.toList()) if (!g.free) { val pt = pegPoint(g.nx, g.ny, g.lv); updatePeg(g.copy(x = pt.first, y = pt.second)) }
    }

    fun renamePeg(id: Long, name: String) {
        val g = pegs.firstOrNull { it.id == id } ?: return
        val clean = name.trim().take(6)
        if (clean.isEmpty() || clean == g.name) return
        snapshot(); updatePeg(g.copy(name = clean))
    }

    /** Retire tous les piquets du niveau affiché. */
    fun clearPegs(): Int {
        val n = pegs.count { it.lv == level }
        if (n == 0) return 0
        snapshot(); pegs.removeAll { it.lv == level }; multi = emptyList()
        return n
    }

    private fun pdist(a: Piquet, b: Piquet) = hypot(a.x - b.x, a.y - b.y)

    /** Distances entre piquets qui se suivent (le dernier rejoint le premier s'il y en a au moins 3). */
    fun pegSegments(): List<PegSeg> {
        val l = pegList(); val n = l.size
        if (n < 2) return emptyList()
        return (0 until (if (n >= 3) n else 1)).map { PegSeg(l[it], l[(it + 1) % n], pdist(l[it], l[(it + 1) % n])) }
    }

    /** Diagonales (A–C et B–D) : seulement pour 4 piquets, comme sur un chantier pour vérifier l'équerre. */
    fun pegDiagonals(): List<PegSeg> {
        val l = pegList()
        if (l.size != 4) return emptyList()
        return listOf(PegSeg(l[0], l[2], pdist(l[0], l[2])), PegSeg(l[1], l[3], pdist(l[1], l[3])))
    }

    /** Angle intérieur au piquet n°i (degrés), entre les deux piquets voisins. */
    fun pegAngle(i: Int): Float? {
        val l = pegList(); val n = l.size
        if (n < 3 || i !in 0 until n) return null
        val a = l[(i + n - 1) % n]; val g = l[i]; val b = l[(i + 1) % n]
        val ux = a.x - g.x; val uy = a.y - g.y; val vx = b.x - g.x; val vy = b.y - g.y
        val lu = hypot(ux, uy); val lv = hypot(vx, vy)
        if (lu < 1e-4f || lv < 1e-4f) return null
        val cs = ((ux * vx + uy * vy) / (lu * lv)).coerceIn(-1f, 1f)
        return Math.toDegrees(acos(cs).toDouble()).toFloat()
    }

    /** Contrôle d'équerre pour 4 piquets : les deux diagonales doivent être égales. Texte clair pour l'utilisateur (null s'il n'y a pas 4 piquets). */
    fun pegSquareReport(): String? {
        val l = pegList()
        if (l.size != 4) return null
        val d = pegDiagonals()
        val diff = abs(d[0].len - d[1].len)
        val opp = abs(pdist(l[0], l[1]) - pdist(l[2], l[3])) < 0.01f && abs(pdist(l[1], l[2]) - pdist(l[3], l[0])) < 0.01f
        return when {
            diff <= 0.01f && opp -> "Les deux diagonales sont égales (%.2f m) : le bâtiment est d'équerre.".format(d[0].len)
            diff <= 0.01f -> "Les diagonales sont égales, mais les côtés opposés ne le sont pas : vérifiez les longueurs."
            else -> "Écart de %d cm entre les diagonales : le bâtiment n'est pas d'équerre, à corriger.".format((diff * 100).roundToInt())
        }
    }


    // ---- axes de construction (lignes d'axe A–A, B–B…) : au centre des murs, l'intervalle entre deux axes se calcule tout seul

    /** Direction (unitaire, toujours tournée vers la droite ou vers le bas) d'un axe. */
    private fun axeDir(a: Axe): FloatArray {
        var dx = a.x2 - a.x1; var dy = a.y2 - a.y1
        val l = hypot(dx, dy).coerceAtLeast(1e-6f); dx /= l; dy /= l
        if (dx < -1e-4f || (abs(dx) <= 1e-4f && dy < 0f)) { dx = -dx; dy = -dy }
        return floatArrayOf(dx, dy)
    }

    /** Direction « en travers » d'un axe, toujours tournée vers la droite ou vers le bas : les axes se rangent de gauche à droite, de haut en bas. */
    private fun axeNorm(d: FloatArray): FloatArray {
        var nx = -d[1]; var ny = d[0]
        if (nx < -1e-4f || (abs(nx) <= 1e-4f && ny < 0f)) { nx = -nx; ny = -ny }
        return floatArrayOf(nx, ny)
    }

    /** Position de l'axe en travers de sa direction (sert à ranger les axes parallèles dans l'ordre et à mesurer l'intervalle). */
    private fun axeOffset(a: Axe): Float { val n = axeNorm(axeDir(a)); return a.x1 * n[0] + a.y1 * n[1] }

    private class AxeGroup(val ux: Float, val uy: Float, val list: List<Axe>)

    /** Axes parallèles rangés ensemble, du premier au dernier dans le sens de la largeur. */
    private fun axeGroups(): List<AxeGroup> {
        val dirs = ArrayList<FloatArray>(); val lists = ArrayList<ArrayList<Axe>>()
        for (a in axes) {
            val d = axeDir(a)
            var k = dirs.indexOfFirst { abs(it[0] * d[1] - it[1] * d[0]) < 0.02f }
            if (k < 0) { dirs.add(d); lists.add(ArrayList()); k = dirs.size - 1 }
            lists[k].add(a)
        }
        return dirs.indices.map { i -> AxeGroup(dirs[i][0], dirs[i][1], lists[i].sortedBy { axeOffset(it) }) }
    }

    /** Épaisseur des murs posés sur l'axe (la plus grande), 0 si aucun mur n'est dessus : 10, 15 ou 20 cm de brique, par exemple. */
    fun axeThickness(a: Axe): Float {
        val d = axeDir(a); val nx = -d[1]; val ny = d[0]
        val o = a.x1 * nx + a.y1 * ny
        val s1 = a.x1 * d[0] + a.y1 * d[1]; val s2 = a.x2 * d[0] + a.y2 * d[1]
        val lo = min(s1, s2) - 0.05f; val hi = max(s1, s2) + 0.05f
        var t = 0f
        for (w in walls) {
            val l = w.len
            if (l < 0.05f) continue
            val wx = (w.bx - w.ax) / l; val wy = (w.by - w.ay) / l
            if (abs(wx * d[1] - wy * d[0]) > 0.02f) continue
            if (abs(w.ax * nx + w.ay * ny - o) > 0.03f) continue
            val w1 = w.ax * d[0] + w.ay * d[1]; val w2 = w.bx * d[0] + w.by * d[1]
            if (max(w1, w2) < lo || min(w1, w2) > hi) continue
            t = max(t, w.t)
        }
        return t
    }

    /**
     * Place les bulles des axes (au-delà de chaque extrémité) et les intervalles entre axes voisins (chaîne de cotes au-delà des bulles).
     * su = pixels par mètre divisés par l'unité de dessin de l'écran : les distances en pixels deviennent des mètres.
     */
    fun axeLayout(su: Float): AxeLayout {
        val ext = 54f / su; val ch = 104f / su
        val bubbles = ArrayList<AxeBubble>(); val gaps = ArrayList<AxeGap>()
        for (g in axeGroups()) {
            val ux = g.ux; val uy = g.uy
            val gn = axeNorm(floatArrayOf(ux, uy)); val nx = gn[0]; val ny = gn[1]
            var lo = Float.MAX_VALUE
            for (a in g.list) {
                val s1 = a.x1 * ux + a.y1 * uy; val s2 = a.x2 * ux + a.y2 * uy
                val sa = min(s1, s2); val sb = max(s1, s2)
                val o = a.x1 * nx + a.y1 * ny
                bubbles.add(AxeBubble(a, ux * (sa - ext) + nx * o, uy * (sa - ext) + ny * o))
                bubbles.add(AxeBubble(a, ux * (sb + ext) + nx * o, uy * (sb + ext) + ny * o))
                lo = min(lo, sa)
            }
            val sc = lo - ext - ch
            for (i in 0 until g.list.size - 1) {
                val a = g.list[i]; val b = g.list[i + 1]
                val oa = a.x1 * nx + a.y1 * ny; val ob = b.x1 * nx + b.y1 * ny
                val d = ob - oa
                if (d < 0.02f) continue
                gaps.add(AxeGap(
                    a, b, d, axeThickness(a), axeThickness(b),
                    ux * sc + nx * (oa + ob) / 2, uy * sc + ny * (oa + ob) / 2,
                    ux * sc + nx * oa, uy * sc + ny * oa, ux * sc + nx * ob, uy * sc + ny * ob))
            }
        }
        return AxeLayout(bubbles, gaps)
    }

    /** Intervalles entre axes voisins (distance axe à axe, entre faces intérieures, hors tout). */
    fun axeGaps(): List<AxeGap> = axeLayout(60f).gaps

    /** Prochain nom libre pour un axe : A, B, C… / 1, 2, 3… selon le réglage des noms. */
    fun axeNextName(horizontal: Boolean): String {
        val used = axes.map { it.name.uppercase() }.toSet()
        fun first(gen: (Int) -> String): String { var i = 0; while (gen(i).uppercase() in used) i++; return gen(i) }
        return when {
            axeNames == 1 || (axeNames == 2 && horizontal) -> first { (it + 1).toString() }
            else -> first { pegLetter(it) }
        }
    }

    private fun axeCreate(x1: Float, y1: Float, x2: Float, y2: Float): Axe {
        val a = Axe(nextId++, axeNextName(abs(x2 - x1) >= abs(y2 - y1)), x1, y1, x2, y2)
        axes.add(a)
        return a
    }

    /** L'axe d'un mur : la ligne qui passe au centre de ce mur et de tous les murs dans son prolongement. Renvoie l'axe et s'il vient d'être créé. */
    private fun axeOnWall(w: Wall): Pair<Axe, Boolean> {
        val l = w.len.coerceAtLeast(1e-4f)
        var ux = (w.bx - w.ax) / l; var uy = (w.by - w.ay) / l
        if (ux < -1e-4f || (abs(ux) <= 1e-4f && uy < 0f)) { ux = -ux; uy = -uy }
        val wn = axeNorm(floatArrayOf(ux, uy)); val nx = wn[0]; val ny = wn[1]
        val o = w.ax * nx + w.ay * ny
        var lo = min(w.ax * ux + w.ay * uy, w.bx * ux + w.by * uy)
        var hi = max(w.ax * ux + w.ay * uy, w.bx * ux + w.by * uy)
        var changed = true
        while (changed) {
            changed = false
            for (v in walls) {
                if (v.lv != w.lv || v.len < 0.05f) continue
                val vx = (v.bx - v.ax) / v.len; val vy = (v.by - v.ay) / v.len
                if (abs(vx * uy - vy * ux) > 0.02f) continue
                if (abs(v.ax * nx + v.ay * ny - o) > 0.03f) continue
                val s1 = v.ax * ux + v.ay * uy; val s2 = v.bx * ux + v.by * uy
                val a = min(s1, s2); val b = max(s1, s2)
                if (a > hi + 0.06f || b < lo - 0.06f) continue
                if (a < lo - 1e-4f) { lo = a; changed = true }
                if (b > hi + 1e-4f) { hi = b; changed = true }
            }
        }
        for (a in axes) {
            val d = axeDir(a)
            if (abs(d[0] * uy - d[1] * ux) > 0.02f) continue
            if (abs(axeOffset(a) - o) > 0.03f) continue
            val s1 = a.x1 * ux + a.y1 * uy; val s2 = a.x2 * ux + a.y2 * uy
            if (max(s1, s2) < lo - 0.06f || min(s1, s2) > hi + 0.06f) continue
            return a to false
        }
        return axeCreate(ux * lo + nx * o, uy * lo + ny * o, ux * hi + nx * o, uy * hi + ny * o) to true
    }

    private fun axeSegDist(x: Float, y: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x2 - x1; val dy = y2 - y1
        val l2 = (dx * dx + dy * dy).coerceAtLeast(1e-6f)
        val t = (((x - x1) * dx + (y - y1) * dy) / l2).coerceIn(0f, 1f)
        return hypot(x - (x1 + dx * t), y - (y1 + dy * t))
    }

    /** Axe touché en (x, y) : sa bulle ou sa ligne. */
    fun axeSelAt(x: Float, y: Float, su: Float): Sel? {
        val lay = axeLayout(su)
        val r = 20f / su
        lay.bubbles.lastOrNull { hypot(x - it.x, y - it.y) <= r }?.let { return Sel.X(it.axe.id) }
        val rl = max(0.12f, 12f / su)
        var best: Axe? = null; var bd = rl
        for (a in axes) {
            val d = axeSegDist(x, y, a.x1, a.y1, a.x2, a.y2)
            if (d < bd) { bd = d; best = a }
        }
        return best?.let { Sel.X(it.id) }
    }

    /**
     * Appui avec l'outil Piquet en mode Axes : touche une cote pour changer l'intervalle, un axe pour le choisir (un second appui le renomme),
     * un mur pour tirer son axe, ou deux points dans le vide pour tracer un axe libre. Renvoie un message à afficher, ou null.
     */
    fun axeTap(x: Float, y: Float, tol: Float, su: Float): String? {
        val pend = axePending
        if (pend != null) {
            axePending = null
            val e = snap(x, y)
            var ex = e.first; var ey = e.second
            if (abs(ex - pend.first) < 0.15f) ex = pend.first
            if (abs(ey - pend.second) < 0.15f) ey = pend.second
            if (hypot(ex - pend.first, ey - pend.second) < 0.3f) return "Axe annulé : le point d'arrivée est trop près du départ"
            snapshot()
            sel = Sel.X(axeCreate(pend.first, pend.second, ex, ey).id)
            return null
        }
        if (axeDims) {
            val gh = axeLayout(su).gaps.firstOrNull { abs(x - it.lx) <= 46f / su && abs(y - it.ly) <= 17f / su }
            if (gh != null) { gapDialog = GapDlg(gh.a.id, gh.b.id); return null }
        }
        val hit = axeSelAt(x, y, su)
        if (hit is Sel.X) {
            if (sel == hit) axes.firstOrNull { it.id == hit.id }?.let { axeDialog = AxeDlg(it.id, it.name) } else sel = hit
            return null
        }
        val near = nearestWall(x, y, tol)
        if (near != null) {
            snapshot()
            val r = axeOnWall(near.first)
            if (!r.second) history.removeLastOrNull()
            sel = Sel.X(r.first.id)
            return null
        }
        axePending = snap(x, y)
        return "Touchez le point d'arrivée de l'axe"
    }

    /** Tire d'un coup l'axe de chaque mur du niveau (axes verticaux de gauche à droite, puis horizontaux de haut en bas). Renvoie le nombre d'axes créés. */
    fun axeAllWalls(): Int {
        val ws = walls.filter { it.lv == level && it.len > 0.3f }
        if (ws.isEmpty()) return 0
        val before = axes.size
        snapshot()
        val vertical = ws.filter { abs(it.bx - it.ax) < abs(it.by - it.ay) }.sortedBy { (it.ax + it.bx) / 2 }
        val horizontal = ws.filter { abs(it.bx - it.ax) >= abs(it.by - it.ay) }.sortedBy { (it.ay + it.by) / 2 }
        for (w in vertical + horizontal) axeOnWall(w)
        if (axes.size == before) { history.removeLastOrNull(); return 0 }
        multi = emptyList()
        return axes.size - before
    }

    fun selectAxes() { multi = axes.map { Sel.X(it.id) } }

    /** Retire tous les axes. Renvoie leur nombre. */
    fun clearAxes(): Int {
        val n = axes.size
        if (n == 0) return 0
        snapshot(); axes.clear(); multi = emptyList(); axePending = null
        return n
    }

    fun renameAxe(id: Long, name: String) {
        val a = axes.firstOrNull { it.id == id } ?: return
        val clean = name.trim().take(4)
        if (clean.isEmpty() || clean == a.name) return
        snapshot()
        val i = axes.indexOfFirst { it.id == id }
        axes[i] = a.copy(name = clean)
    }

    // ---- traits de coupe (coupe A–A) : deux points sur le plan ; le regard se porte sur un côté du trait, une flèche l'indique
    /** Prochain nom libre pour une coupe : A, B, C… */
    fun coupeNextName(): String {
        val used = coupes.map { it.nom.uppercase() }.toSet()
        var i = 0; while (pegLetter(i).uppercase() in used) i++
        return pegLetter(i)
    }

    /**
     * Où se dessinent, à l'écran, les bulles et les flèches d'un trait de coupe (su = échelle de l'écran).
     * Renvoie : bulle du départ (x, y), bulle de l'arrivée (x, y), pointe de la flèche au départ (x, y), pointe de la flèche à l'arrivée (x, y), direction du regard (x, y).
     */
    fun coupeGeo(k: Coupe, su: Float): FloatArray {
        val l = k.len.coerceAtLeast(1e-4f)
        val dx = (k.x2 - k.x1) / l; val dy = (k.y2 - k.y1) / l
        val sg = if (k.sens >= 0) 1f else -1f
        val vx = -dy * sg; val vy = dx * sg
        val ext = 20f / su; val fl = 34f / su
        return floatArrayOf(
            k.x1 - dx * ext, k.y1 - dy * ext, k.x2 + dx * ext, k.y2 + dy * ext,
            k.x1 + vx * fl, k.y1 + vy * fl, k.x2 + vx * fl, k.y2 + vy * fl, vx, vy
        )
    }

    private fun coupeCreate(x1: Float, y1: Float, x2: Float, y2: Float): Coupe {
        val k = Coupe(nextId++, coupeNextName(), x1, y1, x2, y2, -1)
        coupes.add(k)
        montrerCalque(Calque.COUPES, true)
        return k
    }

    /** Trait de coupe touché en (x, y) : sa bulle, sa flèche ou sa ligne. */
    fun coupeSelAt(x: Float, y: Float, su: Float): Sel? {
        if (!calqueTouchable(Calque.COUPES)) return null
        val r = 20f / su
        for (k in coupes.reversed()) {
            val g = coupeGeo(k, su)
            if (hypot(x - g[0], y - g[1]) <= r || hypot(x - g[2], y - g[3]) <= r || hypot(x - g[4], y - g[5]) <= r * 0.7f || hypot(x - g[6], y - g[7]) <= r * 0.7f) return Sel.K(k.id)
        }
        val rl = max(0.12f, 12f / su)
        var best: Coupe? = null; var bd = rl
        for (k in coupes) {
            val d = axeSegDist(x, y, k.x1, k.y1, k.x2, k.y2)
            if (d < bd) { bd = d; best = k }
        }
        return best?.let { Sel.K(it.id) }
    }

    /**
     * Appui avec l'outil Coupe : deux points posent un trait de coupe ; toucher un trait existant le choisit (un second appui le renomme).
     * Renvoie un message à afficher, ou null.
     */
    fun coupeTap(x: Float, y: Float, su: Float): String? {
        val pend = coupePending
        if (pend != null) {
            coupePending = null
            val e = snap(x, y)
            var ex = e.first; var ey = e.second
            if (abs(ex - pend.first) < 0.15f) ex = pend.first
            if (abs(ey - pend.second) < 0.15f) ey = pend.second
            if (hypot(ex - pend.first, ey - pend.second) < 0.5f) return "Coupe annulée : le point d'arrivée est trop près du départ"
            snapshot()
            sel = Sel.K(coupeCreate(pend.first, pend.second, ex, ey).id)
            return null
        }
        val hit = coupeSelAt(x, y, su)
        if (hit is Sel.K) {
            if (sel == hit) coupes.firstOrNull { it.id == hit.id }?.let { coupeDialog = CoupeDlg(it.id, it.nom) } else sel = hit
            return null
        }
        coupePending = snap(x, y)
        return "Touchez le point d'arrivée du trait de coupe"
    }

    fun renameCoupe(id: Long, nom: String) {
        val k = coupes.firstOrNull { it.id == id } ?: return
        val clean = nom.trim().take(3)
        if (clean.isEmpty() || clean == k.nom) return
        snapshot()
        coupes[coupes.indexOfFirst { it.id == id }] = k.copy(nom = clean)
    }

    /** Change le côté regardé : la flèche passe de l'autre côté du trait. */
    fun coupeFlip(id: Long) {
        val i = coupes.indexOfFirst { it.id == id }
        if (i < 0) return
        snapshot()
        coupes[i] = coupes[i].copy(sens = -coupes[i].sens)
    }

    /** Allonge (ou raccourcit, si d est négatif) le trait de d mètres à chaque bout, sans descendre sous 1 m. */
    fun coupeAllonger(id: Long, d: Float) {
        val i = coupes.indexOfFirst { it.id == id }
        if (i < 0) return
        val k = coupes[i]
        val l = k.len
        if (l + 2 * d < 1f) return
        val ux = (k.x2 - k.x1) / l; val uy = (k.y2 - k.y1) / l
        snapshot()
        coupes[i] = k.copy(x1 = rm(k.x1 - ux * d), y1 = rm(k.y1 - uy * d), x2 = rm(k.x2 + ux * d), y2 = rm(k.y2 + uy * d))
    }

    private fun nudgeCoupe(dx: Float, dy: Float) {
        val sk = multi.firstOrNull { it is Sel.K } as? Sel.K ?: return
        val i = coupes.indexOfFirst { it.id == sk.id }
        if (i < 0) return
        snapshot()
        val k = coupes[i]
        coupes[i] = k.copy(x1 = rm(k.x1 + dx), y1 = rm(k.y1 + dy), x2 = rm(k.x2 + dx), y2 = rm(k.y2 + dy))
    }

    /** Propose deux coupes (dans la longueur et dans la largeur) quand le bâtiment n'en a pas encore. Renvoie le nombre de coupes ajoutées. */
    fun coupesAuto(): Int {
        val props = Coupes.propositions(this)
        if (props.isEmpty()) return 0
        snapshot()
        var n = 0
        for (k in props) { coupeCreate(k.x1, k.y1, k.x2, k.y2); n++ }
        multi = emptyList()
        return n
    }

    /** Retire tous les traits de coupe. Renvoie leur nombre. */
    fun clearCoupes(): Int {
        val n = coupes.size
        if (n == 0) return 0
        snapshot(); coupes.clear(); multi = emptyList(); coupePending = null
        return n
    }

    /** Choisit le mode de l'outil Piquet : 0 = piquets, 1 = axes. */
    fun choosePegMode(m: Int) {
        if (pegMode == m) return
        pegMode = m; axePending = null; multi = emptyList()
    }

    /** Choisit comment se nomment les axes (lettres, chiffres, ou les deux) et renomme ceux qui existent déjà. */
    fun chooseAxeNames(v: Int) {
        if (axeNames == v || axes.isEmpty()) { axeNames = v; return }
        snapshot()
        axeNames = v
        val old = axes.toList()
        axes.clear()
        // renommage dans l'ordre habituel : verticaux de gauche à droite, puis horizontaux de haut en bas
        val vert = old.filter { val d = axeDir(it); abs(d[0]) < abs(d[1]) }.sortedBy { axeOffset(it) }
        val hor = old.filter { val d = axeDir(it); abs(d[0]) >= abs(d[1]) }.sortedBy { axeOffset(it) }
        for (a in vert + hor) axes.add(a.copy(name = axeNextName(abs(a.x2 - a.x1) >= abs(a.y2 - a.y1))))
        axes.sortBy { a -> old.indexOfFirst { it.id == a.id } }
    }

    /**
     * Étire le bâtiment : tout point situé au-delà de la droite (n·P ≥ seuil) glisse de delta le long de n (murs, poteaux, dalles, objets, escaliers,
     * textes, piquets, axes, sur tous les niveaux). onlyOn : seuls les points exactement sur la droite bougent (le reste s'étire).
     */
    private fun stretchAlong(nx: Float, ny: Float, thr: Float, delta: Float, onlyOn: Boolean) {
        fun moves(px: Float, py: Float): Boolean { val o = px * nx + py * ny; return if (onlyOn) abs(o - thr) <= 0.02f else o >= thr - 0.02f }
        fun mx(px: Float, py: Float) = if (moves(px, py)) px + nx * delta else px
        fun my(px: Float, py: Float) = if (moves(px, py)) py + ny * delta else py
        for (i in walls.indices) { val w = walls[i]; walls[i] = w.copy(ax = mx(w.ax, w.ay), ay = my(w.ax, w.ay), bx = mx(w.bx, w.by), by = my(w.bx, w.by)) }
        for (i in columns.indices) { val c = columns[i]; columns[i] = c.copy(x = mx(c.x, c.y), y = my(c.x, c.y)) }
        for (i in decos.indices) { val d = decos[i]; decos[i] = d.copy(x = mx(d.x, d.y), y = my(d.x, d.y)) }
        for (i in stairs.indices) { val st = stairs[i]; stairs[i] = st.copy(x = mx(st.x, st.y), y = my(st.x, st.y)) }
        for (i in texts.indices) {
            val t = texts[i]
            texts[i] = t.copy(x = mx(t.x, t.y), y = my(t.x, t.y), lx = if (t.lead) mx(t.lx, t.ly) else t.lx, ly = if (t.lead) my(t.lx, t.ly) else t.ly)
        }
        for (i in drawings.indices) { val d = drawings[i]; drawings[i] = d.copy(pts = d.pts.map { q -> mx(q.first, q.second) to my(q.first, q.second) }) }
        for (i in barres.indices) { val b = barres[i]; barres[i] = b.copy(ax = mx(b.ax, b.ay), ay = my(b.ax, b.ay), bx = mx(b.bx, b.by), by = my(b.bx, b.by)) }
        for (i in slabs.indices) { val sl = slabs[i]; slabs[i] = sl.copy(pts = sl.pts.map { q -> mx(q.first, q.second) to my(q.first, q.second) }) }
        for (i in regles.indices) { val r = regles[i]; regles[i] = r.copy(x1 = mx(r.x1, r.y1), y1 = my(r.x1, r.y1), x2 = mx(r.x2, r.y2), y2 = my(r.x2, r.y2)) }
        for (i in axes.indices) { val a = axes[i]; axes[i] = a.copy(x1 = mx(a.x1, a.y1), y1 = my(a.x1, a.y1), x2 = mx(a.x2, a.y2), y2 = my(a.x2, a.y2)) }
        for (i in pegs.indices) {
            val g = pegs[i]
            if (g.free) {
                val px = mx(g.x, g.y); val py = my(g.x, g.y)
                pegs[i] = g.copy(x = px, y = py, nx = px, ny = py)
            } else {
                val qx = mx(g.nx, g.ny); val qy = my(g.nx, g.ny)
                val pt = pegPoint(qx, qy, g.lv)
                pegs[i] = g.copy(x = pt.first, y = pt.second, nx = qx, ny = qy)
            }
        }
    }

    /**
     * Change l'intervalle entre deux axes voisins : le second axe (et les murs qui sont dessus) glisse ; avec « tout ce qui est au-delà suit »,
     * le reste du bâtiment glisse aussi. basis : 0 = valeur axe à axe, 1 = entre faces intérieures, 2 = hors tout. Renvoie un message pour l'écran.
     */
    fun setAxeGap(aId: Long, bId: Long, value: Float, basis: Int): String {
        val g = axeGaps().firstOrNull { it.a.id == aId && it.b.id == bId } ?: return "Cet intervalle n'existe plus"
        val nd = when (basis) { 1 -> value + g.ta / 2 + g.tb / 2; 2 -> value - g.ta / 2 - g.tb / 2; else -> value }
        if (nd < 0.1f || nd > 200f) return "Intervalle impossible : choisissez une autre mesure"
        val delta = nd - g.d
        if (abs(delta) < 0.0005f) return "L'intervalle ne change pas"
        val gn = axeNorm(axeDir(g.b))
        snapshot()
        stretchAlong(gn[0], gn[1], axeOffset(g.b), delta, !axeFollow)
        return "Intervalle %s – %s : %.2f m d'axe en axe. Les murs ont suivi.".format(g.a.name, g.b.name, nd)
    }

    /** Flèches du panneau : glisse l'axe choisi en travers de lui-même, les murs suivent. */
    private fun nudgeAxe(dx: Float, dy: Float) {
        val sx = multi.firstOrNull { it is Sel.X } as? Sel.X ?: return
        val a = axes.firstOrNull { it.id == sx.id } ?: return
        val gn = axeNorm(axeDir(a)); val nx = gn[0]; val ny = gn[1]
        val delta = dx * nx + dy * ny
        if (abs(delta) < 1e-4f) return
        snapshot()
        stretchAlong(nx, ny, axeOffset(a), delta, !axeFollow)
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
        val rise = if (!entry && tpl.rise == stairDefaults(tpl.kind).rise) floorH else tpl.rise
        stairs.add(tpl.copy(id = id, x = cx, y = cy, rot = rot, rise = rise, lv = level)); sel = Sel.T(id)
    }

    /** Un point libre, à droite de ce qui existe déjà, pour ajouter un plan sans le superposer. */
    fun freeOrigin(): Pair<Float, Float> {
        if (walls.isEmpty() && columns.isEmpty() && slabs.isEmpty() && decos.isEmpty() && stairs.isEmpty() && texts.isEmpty() && drawings.isEmpty() && barres.isEmpty()) return 1f to 1f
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
            val modern = style == HouseStyle.MODERN
            walls.add(Wall(id, w.ax, w.ay, w.bx, w.by, h = cat.h, t = w.t, mat = if (modern) Mat.ENDUIT else cat.mat,
                chainH = cat.chainH, cat = cat, chainExtra = if (modern) 0.10f else 0.03f, lv = level))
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
        for (c in b.columns) columns.add(Poteau(nextId++, c.x, c.y, c.size, c.depth, c.round, 2.8f, Mat.BETON, lv = level))
        var nf = 0
        for (d in b.decos) {
            val t = try { DecoType.valueOf(d.type) } catch (e: Exception) { continue }
            decos.add(Deco(nextId++, t, d.x, d.y, d.w, d.d, t.h, d.rot, lv = level)); nf++
        }
        // style moderne : le toit prévu par défaut est une terrasse en béton (activable depuis l'onglet « Vue 3D »)
        if (style == HouseStyle.MODERN && !roof.enabled && roof.type == RoofType.GABLE && roof.mat == Mat.TUILE) {
            roof = roof.copy(type = RoofType.FLAT, mat = Mat.BETON, overhang = 0.25f, thick = 0.2f)
        }
        healJunctions(ids.toSet(), 0.12f)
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
        val all = multi
        if (all.isEmpty()) return
        // un élément verrouillé ne se supprime pas ; un mur non plus tant qu'une de ses portes ou fenêtres est verrouillée
        val blocked = all.filter { s -> isLocked(s) || (s is Sel.W && openings.any { o -> o.wallId == s.id && ("O" + o.id) in locks }) }
        if (blocked.isNotEmpty()) notice = if (blocked.size == 1) "Cet élément est verrouillé : il n'a pas été supprimé" else "${blocked.size} éléments verrouillés n'ont pas été supprimés"
        val list = all.filter { it !in blocked }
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
                is Sel.L -> { texts.removeAll { it.id == s.id } }
                is Sel.P -> { pegs.removeAll { it.id == s.id } }
                is Sel.X -> { axes.removeAll { it.id == s.id } }
                is Sel.G -> { drawings.removeAll { it.id == s.id } }
                is Sel.B -> { barres.removeAll { it.id == s.id } }
                is Sel.K -> { coupes.removeAll { it.id == s.id } }
            }
        }
        multi = blocked
    }

    /** Arrondit une longueur au pas d'accrochage choisi (0 = libre : au millimètre). */
    fun snapRound(v: Float): Float { val st = snapStep; return if (st <= 0f) rm(v) else rm((v / st).roundToInt() * st) }

    /** Accroche un point : aux bouts des murs (et à leur milieu si choisi), sinon sur le pas d'accrochage. */
    fun snap(x: Float, y: Float): Pair<Float, Float> {
        if (snapEnds) for (w in walls) {
            if (w.lv != level && w.lv != level - 1) continue
            if (hypot(x - w.ax, y - w.ay) < 0.2f) return w.ax to w.ay
            if (hypot(x - w.bx, y - w.by) < 0.2f) return w.bx to w.by
        }
        if (snapMid) for (w in walls) {
            if (w.lv != level) continue
            val mx = (w.ax + w.bx) / 2; val my = (w.ay + w.by) / 2
            if (hypot(x - mx, y - my) < 0.2f) return rm(mx) to rm(my)
        }
        return snapRound(x) to snapRound(y)
    }

    /**
     * Comme snap, mais le cordeau (s'il est tendu) aligne aussi le point sur les murs, poteaux, portes et fenêtres déjà posés.
     * Les traits de guidage sont gardés dans guides pour être dessinés sur le plan.
     */
    fun snapG(x: Float, y: Float): Pair<Float, Float> {
        val base = snap(x, y)
        if (!cordeau) { if (guides.isNotEmpty()) guides = emptyList(); return base }
        val onEnd = walls.any { (it.lv == level || it.lv == level - 1) && (hypot(base.first - it.ax, base.second - it.ay) < 0.001f || hypot(base.first - it.bx, base.second - it.by) < 0.001f) }
        if (onEnd) { guides = emptyList(); return base }
        val rs = Cordeau.refs(this)
        val r = Cordeau.align(rs, x, y, cordTol)
        val nx = if (r.alignX) r.x else base.first
        val ny = if (r.alignY) r.y else base.second
        // le point posé sur la grille tombe peut-être exactement sur un alignement : on le montre aussi
        val f = Cordeau.align(rs, nx, ny, 0.004f)
        guides = f.guides
        return nx to ny
    }

    /** Efface l'aperçu de pose et les traits du cordeau. */
    fun endPreview() { ghost = null; if (guides.isNotEmpty()) guides = emptyList() }

    /** Aperçu d'une porte ou d'une fenêtre pendant que le doigt glisse : où elle se posera, et les traits du cordeau. */
    fun previewOpening(x: Float, y: Float, type: OType) {
        val s = openingSpot(x, y, type)
        if (s == null) { ghost = null; if (guides.isNotEmpty()) guides = emptyList(); return }
        val wl = s.first; val t = s.second
        val w = (if (type == OType.DOOR) tplDoor else tplWin).w
        val len = wl.len
        val ux = (wl.bx - wl.ax) / len; val uy = (wl.by - wl.ay) / len
        val cx = wl.ax + (wl.bx - wl.ax) * t; val cy = wl.ay + (wl.by - wl.ay) * t
        ghost = Ghost(0, cx - ux * w / 2, cy - uy * w / 2, cx + ux * w / 2, cy + uy * w / 2, wl.t)
        guides = s.third
    }

    /** Aperçu d'un poteau pendant que le doigt glisse. */
    fun previewColumn(x: Float, y: Float) {
        val (sx, sy) = snapG(x, y)
        ghost = Ghost(1, sx, sy, tplCol.size, tplCol.depth, 0f)
    }

    fun nearestWall(x: Float, y: Float, maxD: Float): Pair<Wall, Float>? {
        var best: Pair<Wall, Float>? = null
        var bd = maxD
        for (w in walls) {
            if (w.lv != level) continue
            val dx = w.bx - w.ax; val dy = w.by - w.ay
            val l2 = (dx * dx + dy * dy).coerceAtLeast(1e-6f)
            val u = (((x - w.ax) * dx + (y - w.ay) * dy) / l2).coerceIn(0f, 1f)
            val d = hypot(x - (w.ax + dx * u), y - (w.ay + dy * u))
            if (d < bd) { bd = d; best = w to u }
        }
        return best
    }

    fun nearEndpoint(x: Float, y: Float) = walls.any { it.lv == level && (hypot(x - it.ax, y - it.ay) < 0.2f || hypot(x - it.bx, y - it.by) < 0.2f) }

    /** Murs (autres que exceptId) ayant une extrémité en (px,py) ; Boolean = true si c'est leur départ A. */
    fun linkedAt(px: Float, py: Float, exceptId: Long): List<Pair<Wall, Boolean>> {
        val r = ArrayList<Pair<Wall, Boolean>>()
        val lv0 = walls.firstOrNull { it.id == exceptId }?.lv ?: level
        for (o in walls) {
            if (o.id == exceptId || o.lv != lv0) continue
            if (hypot(o.ax - px, o.ay - py) < 0.02f) r.add(o to true)
            else if (hypot(o.bx - px, o.by - py) < 0.02f) r.add(o to false)
        }
        return r
    }

    /** Déplace une extrémité d'un mur (atB = fin) ; les murs reliés à ce coin suivent. */
    fun moveEnd(id: Long, atB: Boolean, nx: Float, ny: Float) {
        val w = walls.firstOrNull { it.id == id } ?: return
        if (!editOk(Sel.W(id))) return
        val px = if (atB) w.bx else w.ax; val py = if (atB) w.by else w.ay
        for ((o, isA) in linkedAt(px, py, id)) updateWall(if (isA) o.copy(ax = nx, ay = ny) else o.copy(bx = nx, by = ny))
        updateWall(if (atB) w.copy(bx = nx, by = ny) else w.copy(ax = nx, ay = ny))
    }

    private fun endNeighbor(w: Wall, atEnd: Boolean): Pair<Wall, Boolean>? {
        val vx = if (atEnd) w.bx else w.ax; val vy = if (atEnd) w.by else w.ay
        var found: Pair<Wall, Boolean>? = null; var count = 0
        for (o in walls) {
            if (o.id == w.id || o.lv != w.lv) continue
            if (hypot(o.ax - vx, o.ay - vy) < 0.02f) { count++; found = o to true }
            else if (hypot(o.bx - vx, o.by - vy) < 0.02f) { count++; found = o to false }
        }
        return if (count == 1) found else null
    }

    // ------------------------------------------------------------------ jonctions de murs
    private class Arm(val w: Wall, val atEnd: Boolean, val ux: Float, val uy: Float, val hw: Float) { val ang = atan2(uy, ux) }

    /** Géométrie d'un nœud : bras triés par angle ; tl[k] / sr[k] = départ du bord gauche / droit du bras k (m, depuis le nœud). */
    private class NodeGeo(val arms: List<Arm>, val tl: FloatArray, val sr: FloatArray, val vx: Float, val vy: Float)

    private fun armsAt(vx: Float, vy: Float, lv: Int): List<Arm> {
        val out = ArrayList<Arm>()
        for (o in walls) {
            if (o.lv != lv) continue
            val l = o.len
            if (l < 1e-3f) continue
            if (hypot(o.ax - vx, o.ay - vy) < 0.02f) out.add(Arm(o, false, (o.bx - o.ax) / l, (o.by - o.ay) / l, o.t / 2))
            else if (hypot(o.bx - vx, o.by - vy) < 0.02f) out.add(Arm(o, true, (o.ax - o.bx) / l, (o.ay - o.by) / l, o.t / 2))
        }
        return out
    }

    private fun nodeGeo(vx: Float, vy: Float, lv: Int): NodeGeo? {
        val arms = armsAt(vx, vy, lv).sortedBy { it.ang }
        val n = arms.size
        if (n < 2) return null
        val tl = FloatArray(n); val sr = FloatArray(n)
        for (i in 0 until n) {
            val j = (i + 1) % n
            val a = arms[i]; val b = arms[j]
            val cr = a.ux * b.uy - a.uy * b.ux
            var t = 0f; var s = 0f
            if (abs(cr) >= 0.05f) {
                val rx = -((-a.uy) * a.hw + (-b.uy) * b.hw)
                val ry = -(a.ux * a.hw + b.ux * b.hw)
                val det = -cr
                t = (-rx * b.uy + b.ux * ry) / det
                s = (a.ux * ry - a.uy * rx) / det
                val lim = 4 * (a.hw + b.hw)
                if (abs(t) > lim || abs(s) > lim) { t = 0f; s = 0f }
            }
            tl[i] = t; sr[j] = s
        }
        return NodeGeo(arms, tl, sr, vx, vy)
    }

    /** Vrai si le bout du mur ne touche aucun autre mur (bout libre : il faut un chant fermé). */
    fun endFree(w: Wall, atEnd: Boolean): Boolean {
        val vx = if (atEnd) w.bx else w.ax; val vy = if (atEnd) w.by else w.ay
        return armsAt(vx, vy, w.lv).size < 2
    }

    /** Vrai si, à ce bout, le mur se prolonge tout droit dans un autre mur (mur « hôte » d'un T ou d'un croisement). */
    fun isThrough(w: Wall, atEnd: Boolean): Boolean {
        val vx = if (atEnd) w.bx else w.ax; val vy = if (atEnd) w.by else w.ay
        val g = armsAt(vx, vy, w.lv)
        if (g.size < 3) return false
        val me = g.firstOrNull { it.w.id == w.id && it.atEnd == atEnd } ?: return false
        return g.any { it !== me && it.ux * me.ux + it.uy * me.uy < -0.97f }
    }

    /**
     * Coupes aux jonctions : [début gauche, début droite, fin gauche, fin droite] le long du mur (m).
     * Gère les coins, les T, les croisements et tous les nœuds à plusieurs murs.
     */
    fun ends(w: Wall): FloatArray {
        val res = floatArrayOf(0f, 0f, 0f, 0f)
        if (w.len < 1e-3f) return res
        for (end in 0..1) {
            val vx = if (end == 0) w.ax else w.bx; val vy = if (end == 0) w.ay else w.by
            val g = nodeGeo(vx, vy, w.lv) ?: continue
            val k = g.arms.indexOfFirst { it.w.id == w.id && it.atEnd == (end == 1) }
            if (k < 0) continue
            if (end == 0) { res[0] = g.tl[k]; res[1] = g.sr[k] } else { res[3] = -g.tl[k]; res[2] = -g.sr[k] }
        }
        return res
    }

    /** Pièces fermées d'un niveau (polygones suivant l'axe des murs) : sert à poser les planchers. */
    fun rooms(lv: Int): List<List<Pair<Float, Float>>> {
        val nodes = ArrayList<Pair<Float, Float>>()
        fun nodeOf(x: Float, y: Float): Int {
            val i = nodes.indexOfFirst { hypot(it.first - x, it.second - y) < 0.02f }
            if (i >= 0) return i
            nodes.add(x to y); return nodes.size - 1
        }
        val edges = ArrayList<IntArray>()
        for (w in walls) {
            if (w.lv != lv || w.len < 1e-3f) continue
            val a = nodeOf(w.ax, w.ay); val b = nodeOf(w.bx, w.by)
            if (a != b) edges.add(intArrayOf(a, b))
        }
        val nh = edges.size * 2
        if (nh < 6) return emptyList()
        fun from(h: Int) = if (h % 2 == 0) edges[h / 2][0] else edges[h / 2][1]
        fun to(h: Int) = if (h % 2 == 0) edges[h / 2][1] else edges[h / 2][0]
        fun ang(h: Int): Float { val a = nodes[from(h)]; val b = nodes[to(h)]; return atan2(b.second - a.second, b.first - a.first) }
        val outs = Array(nodes.size) { ArrayList<Int>() }
        for (h in 0 until nh) outs[from(h)].add(h)
        for (l in outs) l.sortBy { ang(it) }
        val next = IntArray(nh)
        for (h in 0 until nh) {
            val l = outs[to(h)]
            val i = l.indexOf(h xor 1)
            next[h] = l[(i - 1 + l.size) % l.size]
        }
        val seen = BooleanArray(nh)
        val res = ArrayList<List<Pair<Float, Float>>>()
        for (h0 in 0 until nh) {
            if (seen[h0]) continue
            val pts = ArrayList<Pair<Float, Float>>()
            var h = h0; var guard = 0
            while (!seen[h] && guard++ < nh + 2) { seen[h] = true; pts.add(nodes[from(h)]); h = next[h] }
            if (h != h0 || pts.size < 3) continue
            var a = 0f
            for (i in pts.indices) { val j = (i + 1) % pts.size; a += pts[i].first * pts[j].second - pts[j].first * pts[i].second }
            if (a / 2 > 0.3f) res.add(pts)
        }
        return res
    }

    /** Zones pleines au centre des nœuds de 3 murs ou plus (T, croix) d'un niveau. */
    fun nodeCaps(lv: Int): List<NodeCap> {
        val out = ArrayList<NodeCap>()
        val seen = ArrayList<Pair<Float, Float>>()
        for (w in walls) {
            if (w.lv != lv || w.len < 1e-3f) continue
            for (end in 0..1) {
                val vx = if (end == 0) w.ax else w.bx; val vy = if (end == 0) w.ay else w.by
                if (seen.any { hypot(it.first - vx, it.second - vy) < 0.02f }) continue
                seen.add(vx to vy)
                val g = nodeGeo(vx, vy, lv) ?: continue
                val raw = ArrayList<Pair<Float, Float>>()
                for ((k, a) in g.arms.withIndex()) {
                    val nx = -a.uy; val ny = a.ux
                    raw.add((vx - nx * a.hw + a.ux * g.sr[k]) to (vy - ny * a.hw + a.uy * g.sr[k]))
                    raw.add((vx + nx * a.hw + a.ux * g.tl[k]) to (vy + ny * a.hw + a.uy * g.tl[k]))
                }
                val pts = ArrayList<Pair<Float, Float>>()
                for (q in raw) if (pts.isEmpty() || hypot(q.first - pts.last().first, q.second - pts.last().second) > 1e-3f) pts.add(q)
                while (pts.size > 1 && hypot(pts.first().first - pts.last().first, pts.first().second - pts.last().second) <= 1e-3f) pts.removeAt(pts.size - 1)
                if (pts.size < 3 || polyArea(pts) < 1e-3f) continue
                val top = g.arms.maxByOrNull { it.w.h }!!.w
                out.add(NodeCap(lv, pts, top.h, top))
            }
        }
        return out
    }

    /** Coupe un mur en deux au point (px,py) (sur son axe) ; les portes et fenêtres suivent. Retourne l'identifiant du second morceau. */
    private fun splitWallAt(id: Long, px: Float, py: Float): Long {
        val w = walls.firstOrNull { it.id == id } ?: return -1L
        val l = w.len.coerceAtLeast(1e-4f)
        val d = (((px - w.ax) * (w.bx - w.ax) + (py - w.ay) * (w.by - w.ay)) / l).coerceIn(0.01f, l - 0.01f)
        val first = w.copy(bx = px, by = py)
        val second = w.copy(id = nextId++, ax = px, ay = py)
        updateWall(first); walls.add(second)
        if (("W" + id) in locks) locks = locks + ("W" + second.id)
        for (o in openings.toList()) {
            if (o.wallId != id) continue
            val pos = o.t * l
            val onFirst = pos <= d
            val newLen = (if (onFirst) d else l - d).coerceAtLeast(1e-3f)
            val half = o.w / 2 / newLen
            if (half > 0.5f) { openings.remove(o); continue }
            val nt = (if (onFirst) pos / d else (pos - d) / (l - d)).coerceIn(half, 1 - half)
            updateOpening(if (onFirst) o.copy(t = nt) else o.copy(wallId = second.id, t = nt))
        }
        return second.id
    }

    /**
     * Relie les murs d'un même niveau : un bout posé sur un autre mur le coupe en deux (T),
     * deux murs qui se croisent sont coupés à leur croisement. ids = murs à traiter (null = tous).
     * Retourne le nombre de jonctions créées.
     */
    fun healJunctions(ids: Set<Long>? = null, snap: Float = 0.03f): Int {
        var n = 0
        var guard = 0
        while (guard++ < 300) { if (!healOnce(ids, snap)) break; n++ }
        return n
    }

    private fun healOnce(ids: Set<Long>?, snap: Float): Boolean {
        val list = walls.toList()
        for (a in list) {
            if (ids != null && a.id !in ids) continue
            if (isLocked(Sel.W(a.id))) continue          // un mur verrouillé ne bouge pas, même d'un centimètre
            val al = a.len
            if (al < 0.05f) continue
            for (end in 0..1) {
                val px = if (end == 0) a.ax else a.bx; val py = if (end == 0) a.ay else a.by
                if (armsAt(px, py, a.lv).size >= 2) continue
                val dax = (a.bx - a.ax) / al; val day = (a.by - a.ay) / al
                for (b in list) {
                    if (b.id == a.id || b.lv != a.lv) continue
                    val bl = b.len
                    if (bl < 0.1f) continue
                    val bx = (b.bx - b.ax) / bl; val by = (b.by - b.ay) / bl
                    if (abs(dax * by - day * bx) < 0.1f) continue
                    val s = (px - b.ax) * bx + (py - b.ay) * by
                    if (s < 0.05f || s > bl - 0.05f) continue
                    val d = abs(-(px - b.ax) * by + (py - b.ay) * bx)
                    val tol = if (ids != null) max(snap, b.t / 2 + 0.02f) else snap
                    if (d > tol) continue
                    val qx = b.ax + bx * s; val qy = b.ay + by * s
                    if (d > 0.0005f) updateWall(if (end == 1) a.copy(bx = qx, by = qy) else a.copy(ax = qx, ay = qy))
                    splitWallAt(b.id, qx, qy)
                    return true
                }
            }
        }
        for (i in list.indices) for (j in i + 1 until list.size) {
            val a = list[i]; val b = list[j]
            if (a.lv != b.lv) continue
            if (ids != null && a.id !in ids && b.id !in ids) continue
            val al = a.len; val bl = b.len
            if (al < 0.1f || bl < 0.1f) continue
            val dax = (a.bx - a.ax) / al; val day = (a.by - a.ay) / al
            val dbx = (b.bx - b.ax) / bl; val dby = (b.by - b.ay) / bl
            val cr = dax * dby - day * dbx
            if (abs(cr) < 0.1f) continue
            val t = ((b.ax - a.ax) * dby - (b.ay - a.ay) * dbx) / cr
            val u = ((b.ax - a.ax) * day - (b.ay - a.ay) * dax) / cr
            if (t < 0.05f || t > al - 0.05f || u < 0.05f || u > bl - 0.05f) continue
            val ix = a.ax + dax * t; val iy = a.ay + day * t
            splitWallAt(a.id, ix, iy); splitWallAt(b.id, ix, iy)
            return true
        }
        return false
    }

    private fun moveB(w: Wall, nx: Float, ny: Float) {
        for (o in walls.toList()) {
            if (o.id == w.id || o.lv != w.lv) continue
            if (hypot(o.ax - w.bx, o.ay - w.by) < 0.01f) updateWall(o.copy(ax = nx, ay = ny))
            else if (hypot(o.bx - w.bx, o.by - w.by) < 0.01f) updateWall(o.copy(bx = nx, by = ny))
        }
        updateWall(w.copy(bx = nx, by = ny))
    }

    /**
     * Change la longueur d'un mur. side : 0 = on tire la fin B, 1 = on tire le début A, 2 = des deux côtés (le centre ne bouge pas).
     * Les portes et fenêtres gardent leur place sur le mur.
     */
    fun setWallLength(id: Long, newLen: Float, side: Int = 0) {
        val w = walls.firstOrNull { it.id == id } ?: return
        if (!editOk(Sel.W(id))) return
        val l = w.len.coerceAtLeast(1e-4f)
        val nl = newLen.coerceAtLeast(0.1f)
        val ux = (w.bx - w.ax) / l; val uy = (w.by - w.ay) / l
        val grow = nl - l
        val shiftA = when (side) { 1 -> grow; 2 -> grow / 2; else -> 0f }
        val ops = openings.filter { it.wallId == id }.map { it to it.t * l }
        when (side) {
            1 -> moveWallEnd(id, false, w.bx - ux * nl, w.by - uy * nl)
            2 -> {
                moveWallEnd(id, false, w.ax - ux * grow / 2, w.ay - uy * grow / 2)
                moveWallEnd(id, true, w.bx + ux * grow / 2, w.by + uy * grow / 2)
            }
            else -> moveB(w, w.ax + ux * nl, w.ay + uy * nl)
        }
        for ((o, pos) in ops) {
            val half = o.w / 2 / nl
            updateOpening(o.copy(t = ((pos + shiftA) / nl).coerceIn(half, (1 - half).coerceAtLeast(half))))
        }
    }

    /** Intitulés « gauche / droite » (ou « haut / bas ») des deux bouts d'un mur, selon son orientation sur le plan. */
    fun sideNames(w: Wall): Triple<String, String, Boolean> {
        val horiz = abs(w.bx - w.ax) >= abs(w.by - w.ay)
        val aFirst = if (horiz) w.ax <= w.bx else w.ay <= w.by
        val n1 = if (horiz) "Gauche" else "Haut"; val n2 = if (horiz) "Droite" else "Bas"
        return Triple(n1, n2, aFirst)
    }

    /** Angle du mur en degrés (0..360), 0 = vers la droite, 90 = vers le bas. */
    fun wallAngle(w: Wall): Float {
        val a = Math.toDegrees(atan2((w.by - w.ay).toDouble(), (w.bx - w.ax).toDouble())).toFloat()
        return ((a % 360f) + 360f) % 360f
    }

    fun setWallAngle(id: Long, deg: Float) {
        val w = walls.firstOrNull { it.id == id } ?: return
        if (!editOk(Sel.W(id))) return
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
        if (!editOk(Sel.W(id))) return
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
            if (o.id == n.id || o.id == w.id || o.lv != w.lv) continue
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
            if (o.id == w.id || o.lv != w.lv) continue
            if (hypot(o.ax - ox, o.ay - oy) < 0.01f) updateWall(o.copy(ax = nx, ay = ny))
            else if (hypot(o.bx - ox, o.by - oy) < 0.01f) updateWall(o.copy(bx = nx, by = ny))
        }
        updateWall(if (atEnd) w.copy(bx = nx, by = ny) else w.copy(ax = nx, ay = ny))
    }

    /** Joint deux murs : coin (prolongés ou raccourcis à leur intersection), T, ou raccord bout à bout. */
    fun joinWalls(idA: Long, idB: Long): String {
        val a = walls.firstOrNull { it.id == idA } ?: return "Mur introuvable"
        val b = walls.firstOrNull { it.id == idB } ?: return "Mur introuvable"
        if (isLocked(Sel.W(idA)) || isLocked(Sel.W(idB))) return "Un des murs est verrouillé : déverrouillez-le d'abord"
        val ad = a.len; val bd = b.len
        if (ad < 1e-3f || bd < 1e-3f) return "Mur trop court"
        if (a.lv != b.lv) return "Les deux murs doivent être sur le même niveau"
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
        snapshot()
        if (aInside && bInside) {
            val n = healJunctions(setOf(idA, idB))
            return if (n > 0) "Murs joints au croisement" else "Les murs sont déjà joints"
        }
        if (!aInside) moveWallEnd(idA, t > ad / 2, ix, iy)
        if (!bInside) moveWallEnd(idB, u > bd / 2, ix, iy)
        if (aInside || bInside) healJunctions(setOf(idA, idB))
        return if (aInside || bInside) "Murs joints en T" else "Murs joints au coin"
    }

    /** Coupe un mur en deux à une mesure (depuis le début A ou depuis la fin B). */
    fun cutWall(id: Long, dist: Float, fromEnd: Boolean): String {
        val w = walls.firstOrNull { it.id == id } ?: return "Mur introuvable"
        if (isLocked(Sel.W(id))) return "Ce mur est verrouillé : déverrouillez-le pour le couper"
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
    fun joints(lv: Int = level): List<Joint> {
        val out = ArrayList<Joint>()
        for (w in walls) {
            if (w.lv != lv) continue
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
        val len10 = snapRound(len).coerceAtLeast(max(snapStep, 0.01f))
        for (o in walls) {
            if (o.lv != level) continue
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
            if (w.lv != level) continue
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
        val targets = slabs.filter { it.lv == level && (it.name != "Dalle") == surfaces }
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
            if (w.lv != 0) o.put("lv", w.lv)
            if (w.zb > 0f) o.put("zb", w.zb.toDouble())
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
            if (op.kind != OKind.BATTANT) o.put("kind", op.kind.name)
            oa.put(o)
        }
        root.put("openings", oa)
        val ca = JSONArray()
        for (c in columns) {
            val o = JSONObject()
            o.put("id", c.id); o.put("x", c.x.toDouble()); o.put("y", c.y.toDouble())
            o.put("size", c.size.toDouble()); o.put("depth", c.depth.toDouble()); o.put("round", c.round)
            o.put("h", c.h.toDouble()); o.put("mat", c.mat.name); o.put("tint", c.tint)
            if (c.lv != 0) o.put("lv", c.lv)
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
            if (sl.sub != SlabSub.DALLE) o.put("sub", sl.sub.name)
            if (sl.soub > 0f) o.put("soub", sl.soub.toDouble())
            if (sl.tag.isNotEmpty()) o.put("tag", sl.tag)
            if (sl.rail > 0f) { o.put("rail", sl.rail.toDouble()); o.put("railStyle", sl.railStyle.name) }
            if (sl.lv != 0) o.put("lv", sl.lv)
            sa.put(o)
        }
        root.put("slabs", sa)
        val da = JSONArray()
        for (dc in decos) {
            val o = JSONObject()
            o.put("id", dc.id); o.put("type", dc.type.name); o.put("x", dc.x.toDouble()); o.put("y", dc.y.toDouble())
            o.put("w", dc.w.toDouble()); o.put("d", dc.d.toDouble()); o.put("h", dc.h.toDouble()); o.put("rot", dc.rot.toDouble()); o.put("tint", dc.tint)
            if (dc.lv != 0) o.put("lv", dc.lv)
            if (dc.z != 0f) o.put("z", dc.z.toDouble())
            if (dc.name.isNotEmpty()) o.put("name", dc.name)
            if (dc.shape != 0) o.put("shape", dc.shape)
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
            if (st.lv != 0) o.put("lv", st.lv)
            ta.put(o)
        }
        root.put("stairs", ta)
        val xa = JSONArray()
        for (tx in texts) {
            val o = JSONObject()
            o.put("id", tx.id); o.put("text", tx.text); o.put("x", tx.x.toDouble()); o.put("y", tx.y.toDouble())
            o.put("size", tx.size.toDouble()); o.put("font", tx.police.name); o.put("color", tx.color)
            o.put("bold", tx.bold); o.put("italic", tx.italic); o.put("underline", tx.underline)
            o.put("rot", tx.rot.toDouble()); o.put("show", tx.show); o.put("flat", tx.flat); o.put("h3", tx.h3.toDouble())
            if (tx.lead) { o.put("lead", true); o.put("lx", tx.lx.toDouble()); o.put("ly", tx.ly.toDouble()) }
            if (tx.lv != 0) o.put("lv", tx.lv)
            xa.put(o)
        }
        root.put("texts", xa)
        val da2 = JSONArray()
        for (dr in drawings) {
            val o = JSONObject()
            o.put("id", dr.id); o.put("kind", dr.kind.name)
            val flat = JSONArray(); for (q in dr.pts) { flat.put(q.first.toDouble()); flat.put(q.second.toDouble()) }
            o.put("pts", flat); o.put("closed", dr.closed); o.put("color", dr.color); o.put("width", dr.width.toDouble())
            o.put("dash", dr.dash); o.put("hatch", dr.hatch.name); o.put("spacing", dr.spacing.toDouble()); o.put("fill", dr.fill)
            if (dr.lv != 0) o.put("lv", dr.lv)
            da2.put(o)
        }
        root.put("drawings", da2)
        val ba = JSONArray()
        for (b in barres) {
            val o = JSONObject()
            o.put("id", b.id); o.put("kind", b.kind.name)
            o.put("ax", b.ax.toDouble()); o.put("ay", b.ay.toDouble()); o.put("bx", b.bx.toDouble()); o.put("by", b.by.toDouble())
            o.put("w", b.w.toDouble()); o.put("h", b.h.toDouble()); o.put("z", b.z.toDouble())
            o.put("mat", b.mat.name); o.put("tint", b.tint); o.put("style", b.style.name)
            if (b.lv != 0) o.put("lv", b.lv)
            ba.put(o)
        }
        root.put("barres", ba)
        val pa = JSONArray()
        for (pg in pegs) {
            val o = JSONObject()
            o.put("id", pg.id); o.put("name", pg.name); o.put("x", pg.x.toDouble()); o.put("y", pg.y.toDouble())
            o.put("nx", pg.nx.toDouble()); o.put("ny", pg.ny.toDouble()); o.put("free", pg.free)
            if (pg.lv != 0) o.put("lv", pg.lv)
            pa.put(o)
        }
        root.put("pegs", pa)
        val xa2 = JSONArray()
        for (ax in axes) {
            val o = JSONObject()
            o.put("id", ax.id); o.put("name", ax.name)
            o.put("x1", ax.x1.toDouble()); o.put("y1", ax.y1.toDouble()); o.put("x2", ax.x2.toDouble()); o.put("y2", ax.y2.toDouble())
            xa2.put(o)
        }
        root.put("axes", xa2)
        val cpa = JSONArray()
        for (k in coupes) {
            val o = JSONObject()
            o.put("id", k.id); o.put("nom", k.nom)
            o.put("x1", k.x1.toDouble()); o.put("y1", k.y1.toDouble()); o.put("x2", k.x2.toDouble()); o.put("y2", k.y2.toDouble()); o.put("sens", k.sens)
            cpa.put(o)
        }
        root.put("coupes", cpa)
        val rga = JSONArray()
        for (r in regles) {
            val o = JSONObject()
            o.put("id", r.id); o.put("x1", r.x1.toDouble()); o.put("y1", r.y1.toDouble()); o.put("x2", r.x2.toDouble()); o.put("y2", r.y2.toDouble())
            o.put("off", r.off.toDouble())
            if (r.lv != 0) o.put("lv", r.lv)
            rga.put(o)
        }
        root.put("regles", rga)
        root.put("cotesAuto", cotesAuto); root.put("regleFollow", regleFollow)
        root.put("calquesCaches", calquesCaches.joinToString(",") { it.name })
        root.put("calquesBloques", calquesBloques.joinToString(",") { it.name })
        val ctj = JSONObject()
        ctj.put("client", cartouche.client); ctj.put("auteur", cartouche.auteur); ctj.put("lieu", cartouche.lieu)
        ctj.put("phase", cartouche.phase); ctj.put("indice", cartouche.indice); ctj.put("papier", cartouche.papier); ctj.put("echelle", cartouche.echelle)
        root.put("cartouche", ctj)
        root.put("axeNames", axeNames); root.put("axeDims", axeDims); root.put("axeFollow", axeFollow)
        root.put("pegLines", pegLines); root.put("pegDiag", pegDiag); root.put("pegOuter", pegOuter)
        root.put("gridStep", gridStep.toDouble()); root.put("snapStep", snapStep.toDouble()); root.put("snapEnds", snapEnds)
        root.put("snapMid", snapMid); root.put("mmOn", mmOn)
        root.put("cordeau", cordeau)
        val lka = JSONArray(); for (k in lockedList().map { lockKey(it) }) lka.put(k)
        root.put("locks", lka)
        fun roofJson(rf: Roof): JSONObject {
            val r = JSONObject()
            r.put("enabled", rf.enabled); r.put("type", rf.type.name); r.put("ridgeX", rf.ridgeX)
            r.put("pitch", rf.pitch.toDouble()); r.put("overhang", rf.overhang.toDouble()); r.put("thick", rf.thick.toDouble())
            r.put("mat", rf.mat.name); r.put("tint", rf.tint)
            rf.zone?.let { z -> val za = JSONArray(); for (v in z) za.put(v.toDouble()); r.put("zone", za) }
            return r
        }
        root.put("roof", roofJson(roof))
        if (roofs2.isNotEmpty()) { val ra = JSONArray(); for (rf in roofs2) ra.put(roofJson(rf)); root.put("roofsMore", ra) }
        root.put("style", style.name)
        root.put("level", level); root.put("lvMin", lvMin); root.put("lvMax", lvMax); root.put("floorH", floorH.toDouble())
        root.put("fondH", fond.h.toDouble()); root.put("fondD", fond.d.toDouble()); root.put("fondSoub", fond.soub)
        if (terrain.on) root.put("terrain", terrain.toJson())
        return root.toString()
    }

    fun fromJson(txt: String) {
        val root = JSONObject(txt)
        walls.clear(); openings.clear(); columns.clear(); slabs.clear(); decos.clear(); stairs.clear(); texts.clear(); pegs.clear(); axes.clear(); coupes.clear(); regles.clear(); drawings.clear(); barres.clear(); drawPts = emptyList(); drawTip = null; trimFirst = null; axePending = null; coupePending = null; coupeVoir = 0L; pegMode = 0; history.clear(); future.clear(); multi = emptyList()
        var maxId = 0L
        root.optJSONArray("walls")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                walls.add(Wall(
                    id = o.getLong("id"), ax = o.fl("ax", 0f), ay = o.fl("ay", 0f), bx = o.fl("bx", 0f), by = o.fl("by", 0f),
                    h = o.fl("h", 2.5f), t = o.fl("t", 0.2f), mat = o.enm("mat", Mat.ENDUIT), tint = o.tn("tint"),
                    chainH = o.fl("chainH", 0f), chainMat = o.enm("chainMat", Mat.BETON), cat = o.enm("cat", WallCat.PORTEUR),
                    chainBotH = o.fl("chainBotH", 0f), chainExtra = o.fl("chainExtra", 0.03f),
                    chainRound = o.optBoolean("chainRound", false), lv = o.optInt("lv", 0), zb = o.fl("zb", 0f)))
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
                    flipSide = o.optBoolean("flipSide", false), flipHinge = o.optBoolean("flipHinge", false), kind = o.enm("kind", OKind.BATTANT)))
                maxId = max(maxId, o.getLong("id"))
            }
        }
        root.optJSONArray("columns")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                columns.add(Poteau(
                    id = o.getLong("id"), x = o.fl("x", 0f), y = o.fl("y", 0f), size = o.fl("size", 0.3f), depth = o.fl("depth", 0.3f),
                    round = o.optBoolean("round", false), h = o.fl("h", 2.5f), mat = o.enm("mat", Mat.BETON), tint = o.tn("tint"), lv = o.optInt("lv", 0)))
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
                    mat = o.enm("mat", Mat.BETON), tint = o.tn("tint"), name = o.optString("name", "Dalle"), lv = o.optInt("lv", 0),
                    sub = o.enm("sub", SlabSub.DALLE), rail = o.fl("rail", 0f).coerceIn(0f, 2.5f), railStyle = o.enm("railStyle", RailStyle.BARREAUX),
                    soub = o.fl("soub", 0f).coerceIn(0f, 2f), tag = o.optString("tag", "")))
                maxId = max(maxId, o.getLong("id"))
            }
        }
        root.optJSONArray("decos")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val t = o.enm("type", DecoType.SOFA)
                decos.add(Deco(
                    id = o.getLong("id"), type = t, x = o.fl("x", 0f), y = o.fl("y", 0f),
                    w = o.fl("w", t.w), d = o.fl("d", t.d), h = o.fl("h", t.h), rot = o.fl("rot", 0f), tint = o.tn("tint"), lv = o.optInt("lv", 0),
                    z = o.fl("z", t.z), name = o.optString("name", ""), shape = o.optInt("shape", 0).coerceIn(0, 2)))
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
                    mat = o.enm("mat", Mat.BETON), tint = o.tn("tint"), lv = o.optInt("lv", 0)))
                maxId = max(maxId, o.getLong("id"))
            }
        }
        root.optJSONArray("texts")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                texts.add(Texte(
                    id = o.getLong("id"), text = o.optString("text", ""), x = o.fl("x", 0f), y = o.fl("y", 0f),
                    size = o.fl("size", 0.35f).coerceIn(0.05f, 5f), police = o.enm("font", Police.SANS),
                    color = if (o.has("color")) o.getInt("color") else 0xFF1B2A41.toInt(),
                    bold = o.optBoolean("bold", true), italic = o.optBoolean("italic", false), underline = o.optBoolean("underline", false),
                    rot = o.fl("rot", 0f), show = o.optInt("show", 0).coerceIn(0, 2), flat = o.optBoolean("flat", false),
                    h3 = o.fl("h3", 1f).coerceIn(0f, 12f), lv = o.optInt("lv", 0),
                    lead = o.optBoolean("lead", false), lx = o.fl("lx", 0f), ly = o.fl("ly", 0f)))
                maxId = max(maxId, o.getLong("id"))
            }
        }
        root.optJSONArray("drawings")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val fl = o.optJSONArray("pts") ?: continue
                val pl = ArrayList<Pair<Float, Float>>()
                var k = 0
                while (k + 1 < fl.length()) { pl.add(fl.getDouble(k).toFloat() to fl.getDouble(k + 1).toFloat()); k += 2 }
                val kind = o.enm("kind", DKind.POLY)
                if (pl.size < 2) continue
                drawings.add(Dessin(
                    id = o.getLong("id"), kind = kind, pts = pl, closed = o.optBoolean("closed", false),
                    color = if (o.has("color")) o.getInt("color") else 0xFF1B2A41.toInt(), width = o.fl("width", 2.5f).coerceIn(0.5f, 12f),
                    dash = o.optBoolean("dash", false), hatch = o.enm("hatch", HatchStyle.DIAG), spacing = o.fl("spacing", 0.2f).coerceIn(0.02f, 5f),
                    fill = if (o.has("fill")) o.getInt("fill") else 0, lv = o.optInt("lv", 0)))
                maxId = max(maxId, o.getLong("id"))
            }
        }
        root.optJSONArray("barres")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val kind = o.enm("kind", BarKind.POUTRE)
                val dflt = barreDefaults(kind)
                val b = Barre(
                    id = o.getLong("id"), kind = kind, ax = o.fl("ax", 0f), ay = o.fl("ay", 0f), bx = o.fl("bx", 0f), by = o.fl("by", 0f),
                    w = o.fl("w", dflt.w).coerceIn(0.01f, 2f), h = o.fl("h", dflt.h).coerceIn(0.02f, 4f), z = o.fl("z", dflt.z).coerceIn(-1f, 12f),
                    mat = o.enm("mat", dflt.mat), tint = o.tn("tint"), style = o.enm("style", RailStyle.BARREAUX), lv = o.optInt("lv", 0))
                if (b.len < 0.01f) continue
                barres.add(b)
                maxId = max(maxId, o.getLong("id"))
            }
        }
        root.optJSONArray("pegs")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val px = o.fl("x", 0f); val py = o.fl("y", 0f)
                pegs.add(Piquet(
                    id = o.getLong("id"), name = o.optString("name", "?"), x = px, y = py, lv = o.optInt("lv", 0),
                    nx = o.fl("nx", px), ny = o.fl("ny", py), free = o.optBoolean("free", false)))
                maxId = max(maxId, o.getLong("id"))
            }
        }
        root.optJSONArray("axes")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                axes.add(Axe(o.getLong("id"), o.optString("name", "?"), o.fl("x1", 0f), o.fl("y1", 0f), o.fl("x2", 0f), o.fl("y2", 0f)))
                maxId = max(maxId, o.getLong("id"))
            }
        }
        root.optJSONArray("coupes")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                coupes.add(Coupe(o.getLong("id"), o.optString("nom", "?"), o.fl("x1", 0f), o.fl("y1", 0f), o.fl("x2", 0f), o.fl("y2", 0f), if (o.optInt("sens", -1) >= 0) 1 else -1))
                maxId = max(maxId, o.getLong("id"))
            }
        }
        root.optJSONArray("regles")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                regles.add(Regle(o.getLong("id"), o.fl("x1", 0f), o.fl("y1", 0f), o.fl("x2", 0f), o.fl("y2", 0f), o.optInt("lv", 0), o.fl("off", 0f)))
                maxId = max(maxId, o.getLong("id"))
            }
        }
        cotesAuto = root.optBoolean("cotesAuto", false); regleFollow = root.optBoolean("regleFollow", true)
        fun calqueSet(k: String): Set<Calque> = root.optString(k, "").split(',').mapNotNull { n -> Calque.values().firstOrNull { it.name == n.trim() } }.toSet()
        calquesCaches = if (root.has("calquesCaches")) calqueSet("calquesCaches") else CALQUES_CACHES
        calquesBloques = calqueSet("calquesBloques")
        cartouche = root.optJSONObject("cartouche")?.let { o ->
            Cartouche(o.optString("client", ""), o.optString("auteur", ""), o.optString("lieu", ""), o.optString("phase", "Avant-projet"),
                o.optString("indice", "A"), o.optInt("papier", 0).coerceIn(0, 1), o.optInt("echelle", 0).let { if (it in ECHELLES) it else 0 })
        } ?: Cartouche()
        axeNames = root.optInt("axeNames", 0).coerceIn(0, 2); axeDims = root.optBoolean("axeDims", true); axeFollow = root.optBoolean("axeFollow", true)
        pegLines = root.optBoolean("pegLines", true); pegDiag = root.optBoolean("pegDiag", true); pegOuter = root.optBoolean("pegOuter", false)
        gridStep = root.fl("gridStep", 1f).coerceIn(0f, 10f); snapStep = root.fl("snapStep", 0.1f).coerceIn(0f, 10f)
        snapEnds = root.optBoolean("snapEnds", true); snapMid = root.optBoolean("snapMid", false); mmOn = root.optBoolean("mmOn", false)
        cordeau = root.optBoolean("cordeau", true)
        locks = root.optJSONArray("locks")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet()
        fun roofRead(r: JSONObject) = Roof(
            enabled = r.optBoolean("enabled", false), type = r.enm("type", RoofType.GABLE), ridgeX = r.optBoolean("ridgeX", true),
            pitch = r.fl("pitch", 30f), overhang = r.fl("overhang", 0.4f), thick = r.fl("thick", 0.15f),
            mat = r.enm("mat", Mat.TUILE), tint = r.tn("tint"),
            zone = r.optJSONArray("zone")?.let { za -> if (za.length() >= 4) (0 until 4).map { za.getDouble(it).toFloat() } else null })
        roof = root.optJSONObject("roof")?.let { roofRead(it) } ?: Roof()
        roofs2 = root.optJSONArray("roofsMore")?.let { ra -> (0 until ra.length()).map { roofRead(ra.getJSONObject(it)) } } ?: emptyList()
        roofSel = 0; roofPick = false; roofPickNew = false
        style = root.enm("style", HouseStyle.MODERN)
        fond = FondSet(root.fl("fondH", 0.40f).coerceIn(0.2f, 1.5f), root.fl("fondD", 0.80f).coerceIn(0.3f, 3f), root.optBoolean("fondSoub", true))
        terrain = root.optJSONObject("terrain")?.let { Terrain.fromJson(it) } ?: Terrain()
        terrainEdit = false
        nextId = max(root.optLong("nextId", 1L), maxId + 1)
        floorH = root.fl("floorH", 3.0f).coerceIn(2.2f, 5f)
        lvMin = root.optInt("lvMin", -1); lvMax = root.optInt("lvMax", 1)
        val used = walls.map { it.lv } + columns.map { it.lv } + slabs.map { it.lv } + decos.map { it.lv } + stairs.map { it.lv } + texts.map { it.lv } + pegs.map { it.lv } + drawings.map { it.lv } + barres.map { it.lv }
        if (used.isNotEmpty()) { lvMin = min(lvMin, used.min()); lvMax = max(lvMax, used.max()) }
        lvMin = lvMin.coerceIn(-3, 0); lvMax = lvMax.coerceIn(0, 9)
        level = root.optInt("level", 0).coerceIn(lvMin, lvMax)
        viewTo = 99; measures = emptyList(); measureInfo = ""; measurePt = null; reglePending = null; regleDialog = null; regleSur = 0L
        healJunctions()
    }

    /** Où se poserait une porte ou une fenêtre touchée en (x, y) : le mur, la position t sur ce mur (alignée par le cordeau s'il est tendu) et les traits de guidage. */
    private fun openingSpot(x: Float, y: Float, type: OType): Triple<Wall, Float, List<Cordeau.Guide>>? {
        val (wl, t0) = nearestWall(x, y, 0.5f) ?: return null
        val tpl = if (type == OType.DOOR) tplDoor else tplWin
        if (wl.len < tpl.w + 0.1f) return null
        val half = tpl.w / 2 / wl.len
        var t = t0.coerceIn(half, 1 - half)
        var g: List<Cordeau.Guide> = emptyList()
        if (cordeau) { val r = Cordeau.alignOpening(this, wl, t, tpl.w, maxOf(cordTol, 0.1f)); t = r.first; g = r.second }
        return Triple(wl, t, g)
    }

    fun addOpening(x: Float, y: Float, type: OType): Boolean {
        val (wl, t, g) = openingSpot(x, y, type) ?: return false
        val tpl = if (type == OType.DOOR) tplDoor else tplWin
        snapshot()
        val id = nextId++
        openings.add(tpl.copy(id = id, wallId = wl.id, t = t))
        sel = Sel.O(id)
        guides = g
        return true
    }

    /**
     * Fenêtre d'angle : touchez près d'un coin où deux murs se rejoignent. Une fenêtre est posée sur chacun des deux murs,
     * collée au coin (il ne reste que l'épaisseur du poteau d'angle). Renvoie le message à montrer.
     */
    fun addCornerWindow(x: Float, y: Float): String {
        val js = joints()
        var best: Joint? = null; var bd = 0.9f
        for (j in js) { val d = hypot(x - j.x, y - j.y); if (d < bd) { bd = d; best = j } }
        val j = best ?: return "Touchez près d'un angle où deux murs se rejoignent"
        val wa = walls.firstOrNull { it.id == j.idA } ?: return "Touchez près d'un angle où deux murs se rejoignent"
        val wb = walls.firstOrNull { it.id == j.idB } ?: return "Touchez près d'un angle où deux murs se rejoignent"
        val ang = Math.toRadians(j.angle.toDouble())
        if (j.angle < 30f || j.angle > 150f) return "Ces deux murs sont presque alignés : ce n'est pas un angle"
        val sn = abs(sin(ang)).toFloat().coerceAtLeast(0.2f); val tn = abs(tan(ang)).toFloat().coerceAtLeast(0.2f)
        // distance du coin, le long du mur w, où les deux faces de l'autre mur sont dégagées (+ 4 cm de jeu)
        fun gapOn(w: Wall, other: Wall) = other.t / 2f / sn + w.t / 2f / tn + 0.04f
        val tpl = tplWin
        val ga = gapOn(wa, wb); val gb = gapOn(wb, wa)
        val wA = min(tpl.w, wa.len - ga - 0.15f); val wB = min(tpl.w, wb.len - gb - 0.15f)
        if (wA < 0.4f || wB < 0.4f) return "Un des deux murs est trop court pour une fenêtre d'angle"
        fun tFor(w: Wall, gap: Float, width: Float): Float {
            val atStart = hypot(w.ax - j.x, w.ay - j.y) < 0.02f
            val c = (gap + width / 2f) / w.len
            return if (atStart) c else 1f - c
        }
        snapshot()
        val ia = nextId++; val ib = nextId++
        openings.add(tpl.copy(id = ia, wallId = wa.id, t = tFor(wa, ga, wA), w = wA, type = OType.WINDOW))
        openings.add(tpl.copy(id = ib, wallId = wb.id, t = tFor(wb, gb, wB), w = wB, type = OType.WINDOW))
        sel = Sel.O(ia)
        return "Fenêtre d'angle posée : une fenêtre sur chaque mur, collées à l'angle"
    }

    private fun opCenter(op: Opening): Pair<Float, Float>? {
        val wl = walls.firstOrNull { it.id == op.wallId && it.lv == level } ?: return null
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

    /** only : si un outil est donné, on ne touche que les éléments de son genre (ex. WINDOW = seulement les fenêtres). */
    fun pick(x: Float, y: Float, wallR: Float = 0.35f, only: Tool? = null): Sel? {
        if (only == null || only == Tool.PEG) {
            val r = if (only == Tool.PEG) max(wallR, 0.3f) else 0.2f
            pegs.lastOrNull { calqueTouchable(Calque.PIQUETS) && it.lv == level && hypot(x - it.x, y - it.y) <= r }?.let { return Sel.P(it.id) }
            if (only == Tool.PEG) return null
        }
        if (only == null || only == Tool.TEXT) {
            texts.lastOrNull { calqueTouchable(Calque.TEXTES) && it.lv == level && textHit(it, x, y, 0.12f) }?.let { return Sel.L(it.id) }
            if (only == Tool.TEXT) return null
        }
        if (only == null || only == Tool.DRAW) {
            drawings.lastOrNull { calqueTouchable(Calque.DESSINS) && it.lv == level && it.kind != DKind.HATCH && dessinHit(it, x, y, 0.12f) }?.let { return Sel.G(it.id) }
            if (only == Tool.DRAW) return drawings.lastOrNull { calqueTouchable(Calque.DESSINS) && it.lv == level && it.kind == DKind.HATCH && dessinHit(it, x, y, 0.12f) }?.let { Sel.G(it.id) }
        }
        if (only == Tool.BEAM || only == Tool.RAIL) {
            return barres.lastOrNull { calqueTouchable(Calque.STRUCTURE) && it.lv == level && (only == Tool.BEAM) == (it.kind == BarKind.POUTRE) && segDist(x, y, it.ax, it.ay, it.bx, it.by) <= max(it.w / 2, 0.1f) + max(0.1f, wallR - 0.25f) }?.let { Sel.B(it.id) }
        }
        if (only == null || only == Tool.DOOR || only == Tool.WINDOW) {
            openings.firstOrNull { op ->
                calqueTouchable(Calque.OUVERTURES) &&
                    (only == null || (only == Tool.DOOR) == (op.type == OType.DOOR)) &&
                    (opCenter(op)?.let { hypot(x - it.first, y - it.second) < max(op.w / 2, if (only == null) 0f else 0.3f) } ?: false)
            }?.let { return Sel.O(it.id) }
        }
        if (only == null || only == Tool.COLUMN) {
            columns.firstOrNull { calqueTouchable(Calque.STRUCTURE) && it.lv == level && abs(x - it.x) <= it.size / 2 + 0.1f && abs(y - it.y) <= it.depth / 2 + 0.1f }?.let { return Sel.C(it.id) }
        }
        if (only != null && only != Tool.DECO && only != Tool.STAIR && only != Tool.ENTRY) {
            if (only == Tool.WALL) return if (!calqueTouchable(Calque.MURS)) null else nearestWall(x, y, wallR)?.let { Sel.W(it.first.id) }
            if (only == Tool.SLAB || only == Tool.SURFACE) {
                return slabs.lastOrNull { calqueTouchable(slabCalque(it)) && it.lv == level && (only == Tool.SURFACE) == (it.name != "Dalle") && inside(it.pts, x, y) }?.let { Sel.S(it.id) }
            }
            if (only == Tool.COLUMN || only == Tool.DOOR || only == Tool.WINDOW) return null
        }
        decos.lastOrNull { d ->
            if (only != null && only != Tool.DECO) return@lastOrNull false
            if (d.lv != level || !calqueTouchable(Calque.MOBILIER)) return@lastOrNull false
            val r = -Math.toRadians(d.rot.toDouble())
            val dx = x - d.x; val dy = y - d.y
            val u = dx * cos(r).toFloat() - dy * sin(r).toFloat()
            val v = dx * sin(r).toFloat() + dy * cos(r).toFloat()
            abs(u) <= d.w / 2 + 0.05f && abs(v) <= d.d / 2 + 0.05f
        }?.let { return Sel.D(it.id) }
        stairs.lastOrNull { st ->
            if (st.lv != level || !calqueTouchable(Calque.ESCALIERS)) return@lastOrNull false
            if (only != null && (only != Tool.STAIR && only != Tool.ENTRY || (only == Tool.ENTRY) != st.kind.entry)) return@lastOrNull false
            val g = stairGeo(st)
            val r = -Math.toRadians(st.rot.toDouble())
            val dx = x - st.x; val dy = y - st.y
            val u = dx * cos(r).toFloat() - dy * sin(r).toFloat()
            val v = dx * sin(r).toFloat() + dy * cos(r).toFloat()
            abs(u) <= g.hu + 0.05f && abs(v) <= g.hv + 0.05f
        }?.let { return Sel.T(it.id) }
        if (only != null) return null
        if (calqueTouchable(Calque.MURS)) nearestWall(x, y, wallR)?.let { return Sel.W(it.first.id) }
        barres.lastOrNull { calqueTouchable(Calque.STRUCTURE) && it.lv == level && segDist(x, y, it.ax, it.ay, it.bx, it.by) <= max(it.w / 2, 0.1f) + 0.1f }?.let { return Sel.B(it.id) }
        slabs.lastOrNull { calqueTouchable(slabCalque(it)) && it.lv == level && inside(it.pts, x, y) }?.let { return Sel.S(it.id) }
        drawings.lastOrNull { calqueTouchable(Calque.DESSINS) && it.lv == level && it.kind == DKind.HATCH && dessinHit(it, x, y, 0.05f) }?.let { return Sel.G(it.id) }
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
    private var mvText: Texte? = null
    private var mvDraw: Dessin? = null
    private var mvBarre: Barre? = null
    private var mvPeg: Piquet? = null

    private var mvFixed: Pair<Float, Float>? = null

    /** Si vrai : en déplaçant un mur entier (ou un groupe), les murs reliés par un bout le suivent (ils s'étirent). Sinon ils restent en place. */
    var followLinked by mutableStateOf(false)

    // déplacement de plusieurs éléments choisis à la fois (ou d'un mur entier avec les murs reliés)
    private var mvGroup = false
    private var gWalls: List<Wall> = emptyList()
    private var gCols: List<Poteau> = emptyList()
    private var gSlabs: List<Slab> = emptyList()
    private var gDecos: List<Deco> = emptyList()
    private var gStairs: List<Stair> = emptyList()
    private var gTexts: List<Texte> = emptyList()
    private var gDraws: List<Dessin> = emptyList()
    private var gBarres: List<Barre> = emptyList()
    private var gPegs: List<Piquet> = emptyList()
    private var gOps: List<Opening> = emptyList()
    private var gLinked: List<Pair<Wall, Boolean>> = emptyList()

    private fun beginGroup(x: Float, y: Float) {
        snapshot()
        mvStart = x to y; mvFixed = null
        mvWall = null; mvCol = null; mvOp = null; mvSlab = null; mvDeco = null; mvStair = null; mvText = null; mvPeg = null; mvDraw = null; mvBarre = null; mvLinked = emptyList(); mvMode = 0
        val cur = multi.filter { !isLocked(it) }
        gWalls = cur.filterIsInstance<Sel.W>().mapNotNull { s -> walls.firstOrNull { it.id == s.id } }
        val wid = gWalls.map { it.id }.toSet()
        gCols = cur.filterIsInstance<Sel.C>().mapNotNull { s -> columns.firstOrNull { it.id == s.id } }
        gSlabs = cur.filterIsInstance<Sel.S>().mapNotNull { s -> slabs.firstOrNull { it.id == s.id } }
        gDecos = cur.filterIsInstance<Sel.D>().mapNotNull { s -> decos.firstOrNull { it.id == s.id } }
        gStairs = cur.filterIsInstance<Sel.T>().mapNotNull { s -> stairs.firstOrNull { it.id == s.id } }
        gTexts = cur.filterIsInstance<Sel.L>().mapNotNull { s -> texts.firstOrNull { it.id == s.id } }
        gPegs = cur.filterIsInstance<Sel.P>().mapNotNull { s -> pegs.firstOrNull { it.id == s.id } }
        gDraws = cur.filterIsInstance<Sel.G>().mapNotNull { s -> drawings.firstOrNull { it.id == s.id } }
        gBarres = cur.filterIsInstance<Sel.B>().mapNotNull { s -> barres.firstOrNull { it.id == s.id } }
        // une porte ou une fenêtre dont le mur est aussi choisi suit son mur ; sinon elle glisse le long de son mur
        gOps = cur.filterIsInstance<Sel.O>().mapNotNull { s -> openings.firstOrNull { it.id == s.id } }.filter { it.wallId !in wid }
        val linked = ArrayList<Pair<Wall, Boolean>>()
        if (followLinked) {
            for (w in gWalls) for (o in walls) {
                if (o.id in wid || o.lv != w.lv || wallLocked(o.id)) continue
                for ((px, py) in listOf(w.ax to w.ay, w.bx to w.by)) {
                    if (hypot(o.ax - px, o.ay - py) < 0.01f) linked.add(o to true)
                    if (hypot(o.bx - px, o.by - py) < 0.01f) linked.add(o to false)
                }
            }
        }
        gLinked = linked.distinctBy { it.first.id to it.second }
        mvGroup = true
    }

    private fun applyGroup(dx: Float, dy: Float) {
        for (w in gWalls) updateWall(w.copy(ax = w.ax + dx, ay = w.ay + dy, bx = w.bx + dx, by = w.by + dy))
        for (c in gCols) updateColumn(c.copy(x = c.x + dx, y = c.y + dy))
        for (d in gDecos) updateDeco(d.copy(x = d.x + dx, y = d.y + dy))
        for (st in gStairs) updateStair(st.copy(x = st.x + dx, y = st.y + dy))
        for (tx in gTexts) updateText(tx.shifted(dx, dy))
        for (dr in gDraws) updateDessin(dr.copy(pts = dr.pts.map { (it.first + dx) to (it.second + dy) }))
        for (b in gBarres) updateBarre(b.copy(ax = b.ax + dx, ay = b.ay + dy, bx = b.bx + dx, by = b.by + dy))
        for (pg in gPegs) updatePeg(pg.copy(x = pg.x + dx, y = pg.y + dy, free = true))
        for (sl in gSlabs) updateSlab(sl.copy(pts = sl.pts.map { (it.first + dx) to (it.second + dy) }))
        for (o in gOps) {
            val wl = walls.firstOrNull { it.id == o.wallId } ?: continue
            val ex = wl.bx - wl.ax; val ey = wl.by - wl.ay
            val l2 = (ex * ex + ey * ey).coerceAtLeast(1e-6f)
            val half = o.w / 2 / wl.len.coerceAtLeast(1e-4f)
            updateOpening(o.copy(t = (o.t + (dx * ex + dy * ey) / l2).coerceIn(half, (1 - half).coerceAtLeast(half))))
        }
        for ((o, isA) in gLinked) {
            val cur = walls.firstOrNull { it.id == o.id } ?: continue
            updateWall(if (isA) cur.copy(ax = o.ax + dx, ay = o.ay + dy) else cur.copy(bx = o.bx + dx, by = o.by + dy))
        }
    }

    /** Déplace exactement la sélection de (dx, dy) mètres (flèches du panneau). */
    fun nudge(dx: Float, dy: Float) {
        if (multi.isEmpty()) return
        if (multi.all { isLocked(it) }) { notice = "Ce qui est choisi est verrouillé : déverrouillez-le pour le déplacer"; return }
        if (multi.any { it is Sel.X }) { nudgeAxe(dx, dy); return }
        if (multi.any { it is Sel.K }) { nudgeCoupe(dx, dy); return }
        beginGroup(0f, 0f)
        applyGroup(dx, dy)
        moveFinish()
    }

    /** grab : rayon (m) dans lequel on saisit une extrémité de mur au doigt. Une extrémité du mur déjà choisi est saisie en priorité. */
    fun moveBegin(x: Float, y: Float, grab: Float = 0.3f): Boolean {
        var s: Sel? = null
        val cur = sel
        // plusieurs éléments choisis : en touchant l'un d'eux, tous se déplacent ensemble. À côté, rien ne bouge.
        if (multi.size >= 2) {
            val hit = pick(x, y, max(0.35f, grab))
            val inGroup = hit != null && (hit in multi ||
                (hit is Sel.O && (openings.firstOrNull { it.id == hit.id }?.let { o -> Sel.W(o.wallId) in multi } ?: false)))
            if (inGroup && multi.all { isLocked(it) }) { notice = "Ce qui est choisi est verrouillé : déverrouillez-le pour le déplacer"; return false }
            if (inGroup) { beginGroup(x, y); return true }
            return false          // à côté du groupe : rien ne bouge (pour changer de sélection, touchez avec l'outil Choisir)
        }
        if (cur is Sel.W) {
            val cw = walls.firstOrNull { it.id == cur.id && it.lv == level }
            if (cw != null && (hypot(x - cw.ax, y - cw.ay) < grab || hypot(x - cw.bx, y - cw.by) < grab)) s = cur
        }
        if (cur is Sel.B) {
            val cb = barres.firstOrNull { it.id == cur.id && it.lv == level }
            if (cb != null && (hypot(x - cb.ax, y - cb.ay) < grab || hypot(x - cb.bx, y - cb.by) < grab)) s = cur
        }
        if (s == null) s = pick(x, y, max(0.35f, grab)) ?: return false
        if (isLocked(s)) { notice = "Cet élément est verrouillé : déverrouillez-le pour le déplacer"; return false }
        // un mur pris par le milieu, avec « murs reliés suivent » : il se déplace comme un groupe d'un seul mur
        if (s is Sel.W && followLinked) {
            val fw = walls.firstOrNull { it.id == s.id }
            if (fw != null && hypot(x - fw.ax, y - fw.ay) >= grab && hypot(x - fw.bx, y - fw.by) >= grab) {
                multi = listOf(s); beginGroup(x, y); return true
            }
        }
        snapshot(); sel = s; mvStart = x to y; mvFixed = null; mvGroup = false
        mvWall = null; mvCol = null; mvOp = null; mvSlab = null; mvDeco = null; mvStair = null; mvText = null; mvPeg = null; mvDraw = null; mvBarre = null; mvLinked = emptyList(); mvMode = 0
        when (s) {
            is Sel.W -> {
                val w = walls.first { it.id == s.id }; mvWall = w
                val da = hypot(x - w.ax, y - w.ay); val db = hypot(x - w.bx, y - w.by)
                mvMode = when {
                    da < grab && da <= db -> 1
                    db < grab -> 2
                    else -> 0
                }
                if (mvMode != 0) mvFixed = if (mvMode == 1) w.bx to w.by else w.ax to w.ay
                if (mvMode != 0) {
                    val px = if (mvMode == 1) w.ax else w.bx
                    val py = if (mvMode == 1) w.ay else w.by
                    val linked = ArrayList<Pair<Wall, Boolean>>()
                    for (o in walls) {
                        if (o.id == w.id || o.lv != w.lv || wallLocked(o.id)) continue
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
            is Sel.L -> mvText = texts.first { it.id == s.id }
            is Sel.P -> mvPeg = pegs.first { it.id == s.id }
            is Sel.G -> mvDraw = drawings.first { it.id == s.id }
            is Sel.B -> {
                val b = barres.first { it.id == s.id }; mvBarre = b
                val da = hypot(x - b.ax, y - b.ay); val db = hypot(x - b.bx, y - b.by)
                mvMode = when { da < grab && da <= db -> 1; db < grab -> 2; else -> 0 }
            }
            is Sel.X -> {}
            is Sel.K -> {}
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
        var dx = snapRound(x - mvStart.first)
        var dy = snapRound(y - mvStart.second)
        if (mvGroup) { applyGroup(dx, dy); return }
        mvWall?.let { w ->
            if (mvMode != 0) {
                // on tire une extrémité : aimantée aux autres coins et dans le prolongement du mur (pour allonger ou raccourcir droit)
                val ex = if (mvMode == 1) w.ax else w.bx; val ey = if (mvMode == 1) w.ay else w.by
                var tx = ex + dx; var ty = ey + dy
                val fx = mvFixed?.first ?: ex; val fy = mvFixed?.second ?: ey
                val l0 = hypot(ex - fx, ey - fy)
                var snapped = false
                for (o in walls) {
                    if (o.id == w.id || o.lv != w.lv) continue
                    if (hypot(tx - o.ax, ty - o.ay) < 0.15f) { tx = o.ax; ty = o.ay; snapped = true; break }
                    if (hypot(tx - o.bx, ty - o.by) < 0.15f) { tx = o.bx; ty = o.by; snapped = true; break }
                }
                if (!snapped && l0 > 0.01f) {
                    val ux = (ex - fx) / l0; val uy = (ey - fy) / l0
                    val vx = tx - fx; val vy = ty - fy
                    val along = vx * ux + vy * uy
                    val perp = abs(vx * uy - vy * ux)
                    if (perp < 0.12f) {
                        val al = (along * 10).roundToInt() / 10f
                        tx = fx + ux * al; ty = fy + uy * al
                    }
                }
                dx = tx - ex; dy = ty - ey
            }
            when (mvMode) {
                0 -> updateWall(w.copy(ax = w.ax + dx, ay = w.ay + dy, bx = w.bx + dx, by = w.by + dy))
                1 -> { updateWall(w.copy(ax = w.ax + dx, ay = w.ay + dy)); relink(dx, dy) }
                else -> { updateWall(w.copy(bx = w.bx + dx, by = w.by + dy)); relink(dx, dy) }
            }
        }
        mvCol?.let { updateColumn(it.copy(x = it.x + dx, y = it.y + dy)) }
        mvDeco?.let { updateDeco(it.copy(x = it.x + dx, y = it.y + dy)) }
        mvStair?.let { updateStair(it.copy(x = it.x + dx, y = it.y + dy)) }
        mvText?.let { updateText(it.shifted(dx, dy)) }
        mvDraw?.let { d -> updateDessin(d.copy(pts = d.pts.map { (it.first + dx) to (it.second + dy) })) }
        mvBarre?.let { b ->
            // on tire une extrémité : elle s'aimante aux bouts de murs voisins ; sinon on déplace tout l'élément
            if (mvMode == 0) updateBarre(b.copy(ax = b.ax + dx, ay = b.ay + dy, bx = b.bx + dx, by = b.by + dy))
            else {
                val ex = if (mvMode == 1) b.ax else b.bx; val ey = if (mvMode == 1) b.ay else b.by
                var tx = ex + dx; var ty = ey + dy
                for (o in walls) {
                    if (o.lv != b.lv) continue
                    if (hypot(tx - o.ax, ty - o.ay) < 0.15f) { tx = o.ax; ty = o.ay; break }
                    if (hypot(tx - o.bx, ty - o.by) < 0.15f) { tx = o.bx; ty = o.by; break }
                }
                if (mvMode == 1) updateBarre(b.copy(ax = tx, ay = ty)) else updateBarre(b.copy(bx = tx, by = ty))
            }
        }
        mvPeg?.let { updatePeg(it.copy(x = it.x + dx, y = it.y + dy, free = true)) }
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

    /** Fin d'un déplacement : un mur posé contre un autre s'y joint (T, croisement). */
    fun moveFinish() {
        val ids = HashSet<Long>()
        if (mvGroup) { for (w in gWalls) ids.add(w.id); for ((o, _) in gLinked) ids.add(o.id) }
        mvWall?.let { ids.add(it.id) }
        for ((o, _) in mvLinked) ids.add(o.id)
        mvGroup = false
        if (ids.isNotEmpty()) healJunctions(ids, 0.05f)
    }

    // ---------------------------------------------------------------- niveaux du bâtiment
    fun selectLevel(k: Int) {
        level = k.coerceIn(lvMin, lvMax)
        multi = emptyList(); clearMeasures()
    }

    fun levelCount(k: Int): Int =
        walls.count { it.lv == k } + columns.count { it.lv == k } + slabs.count { it.lv == k } + decos.count { it.lv == k } + stairs.count { it.lv == k } + texts.count { it.lv == k } + pegs.count { it.lv == k } + drawings.count { it.lv == k } + barres.count { it.lv == k }

    fun addLevelUp(): String {
        if (lvMax >= 9) return "Nombre maximum d'étages atteint"
        lvMax++; selectLevel(lvMax); return levelName(lvMax) + " ajouté"
    }

    fun addLevelDown(): String {
        if (lvMin <= -3) return "Nombre maximum de sous-sols atteint"
        lvMin--; selectLevel(lvMin); return levelName(lvMin) + " ajouté"
    }

    /** On ne peut retirer que le niveau le plus haut (étage) ou le plus bas (sous-sol), et seulement s'il est vide. */
    fun canRemoveLevel(k: Int): Boolean = ((k == lvMax && k > 0) || (k == lvMin && k < 0)) && levelCount(k) == 0

    fun removeLevel(k: Int): String {
        if (!canRemoveLevel(k)) return "Ce niveau contient des éléments ou ne peut pas être retiré"
        if (k > 0) lvMax-- else lvMin++
        selectLevel(if (k > 0) k - 1 else k + 1)
        return levelName(k) + " retiré"
    }

    // ---------------------------------------------------------------- dessins 2D : polyligne, arc, hachure, étiquette
    fun updateDessin(d: Dessin) { val i = drawings.indexOfFirst { it.id == d.id }; if (i >= 0) drawings[i] = d }

    /** Change l'aspect d'un dessin posé (couleur, épaisseur, tirets, hachures…) et le retient pour les prochains. */
    fun styleDessin(n: Dessin) { updateDessin(n); tplDraw = n.copy(id = 0L, pts = emptyList(), lv = 0, closed = false) }

    private fun segDist(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax; val dy = by - ay
        val l2 = dx * dx + dy * dy
        val u = if (l2 < 1e-9f) 0f else (((px - ax) * dx + (py - ay) * dy) / l2).coerceIn(0f, 1f)
        return hypot(px - (ax + dx * u), py - (ay + dy * u))
    }

    /** Vrai si le point touché est sur le trait du dessin (à r mètres près) ou, pour une hachure, dans son contour. */
    private fun dessinHit(d: Dessin, x: Float, y: Float, r: Float): Boolean {
        val q = dessinPts(d)
        if (q.size < 2) return false
        if (d.kind == DKind.HATCH) return q.size >= 3 && inside(q, x, y)
        val n = if (d.closed) q.size else q.size - 1
        for (i in 0 until n) {
            val a = q[i]; val b = q[(i + 1) % q.size]
            if (segDist(x, y, a.first, a.second, b.first, b.second) <= r) return true
        }
        return false
    }

    /** Un appui sur le plan avec l'outil Dessin. Retourne un message à afficher, ou null. */
    fun drawTap(x: Float, y: Float): String? {
        val q = snap(x, y)
        if (drawPts.isEmpty() && drawTip == null && sel is Sel.G) sel = null
        when (drawMode) {
            0, 2 -> {
                if (drawMode == 2 && hatchPick && drawPts.isEmpty()) {
                    val sl = slabs.lastOrNull { it.lv == level && it.pts.size >= 3 && inside(it.pts, x, y) }
                        ?: return "Touchez l'intérieur d'une dalle ou d'un gazon (ou passez en « Contour libre »)"
                    snapshot()
                    val id = nextId++
                    drawings.add(tplDraw.copy(id = id, kind = DKind.HATCH, pts = sl.pts, closed = true, lv = level)); sel = Sel.G(id)
                    return "Hachure posée sur « ${sl.name} »"
                }
                val first = drawPts.firstOrNull()
                if (drawPts.size >= 3 && first != null && hypot(q.first - first.first, q.second - first.second) < 0.15f) return drawFinish(true)
                val last = drawPts.lastOrNull()
                if (last != null && hypot(q.first - last.first, q.second - last.second) < 0.01f) return null
                drawPts = drawPts + q
                return if (drawMode == 2 && drawPts.size < 3) "Posez au moins trois points, puis « Terminer »" else null
            }
            1 -> {
                val last = drawPts.lastOrNull()
                if (last != null && hypot(q.first - last.first, q.second - last.second) < 0.01f) return null
                drawPts = drawPts + q
                return when (drawPts.size) { 1 -> "Départ posé : touchez un point de passage"; 2 -> "Touchez le point d'arrivée"; else -> drawFinish(false) }
            }
            else -> {
                val tip = drawTip
                if (tip == null) { drawTip = q; return "Pointe posée : touchez l'endroit où écrire le texte" }
                drawTip = null
                val rx = (x * 20).roundToInt() / 20f; val ry = (y * 20).roundToInt() / 20f
                textDialog = TextDlg(0L, rx, ry, "", tip)
                return null
            }
        }
    }

    /** Valide le dessin en cours (polyligne, arc ou hachure). close = la polyligne revient à son premier point. */
    fun drawFinish(close: Boolean = false): String {
        val pts = drawPts
        when (drawMode) {
            0 -> if (pts.size < 2) return "Posez au moins deux points"
            1 -> if (pts.size < 3) return "Un arc demande trois points : départ, passage, arrivée"
            2 -> if (pts.size < 3) return "Une hachure demande au moins trois points"
            else -> return "Touchez la pointe de l'étiquette, puis l'endroit du texte"
        }
        snapshot()
        val id = nextId++
        val kind = DKind.values()[drawMode]
        val d = tplDraw.copy(id = id, kind = kind, pts = pts, closed = close || kind == DKind.HATCH, lv = level)
        drawings.add(d)
        drawPts = emptyList(); sel = Sel.G(id)
        return when (kind) {
            DKind.POLY -> "Polyligne posée : " + fmtM(dessinLength(d), mmOn)
            DKind.ARC -> "Arc posé : " + fmtM(dessinLength(d), mmOn)
            DKind.HATCH -> "Hachure posée : %.2f m²".format(polyArea(pts))
        }
    }

    /** Change de forme de dessin (polyligne, arc, hachure, étiquette) : le tracé commencé est abandonné. */
    fun chooseDrawMode(i: Int) { drawMode = i.coerceIn(0, 3); drawCancel(); if (sel is Sel.G) sel = null }

    /** Efface le dernier point posé (ou la pointe de l'étiquette). */
    fun drawBack() { if (drawPts.isNotEmpty()) drawPts = drawPts.dropLast(1) else drawTip = null }
    fun drawCancel() { drawPts = emptyList(); drawTip = null }

    // ---------------------------------------------------------------- ajuster : coin, prolonger, couper
    private fun lineInter(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float, dx: Float, dy: Float): Pair<Float, Float>? {
        val r1 = bx - ax; val r2 = by - ay; val s1 = dx - cx; val s2 = dy - cy
        val den = r1 * s2 - r2 * s1
        if (abs(den) < 1e-6f) return null
        val t = ((cx - ax) * s2 - (cy - ay) * s1) / den
        return (ax + r1 * t) to (ay + r2 * t)
    }

    /** Où se trouve le point (px, py) le long du mur, de 0 (bout A) à 1 (bout B) ; hors du mur : moins de 0 ou plus de 1. */
    private fun alongWall(w: Wall, px: Float, py: Float): Float {
        val l2 = (w.len * w.len).coerceAtLeast(1e-6f)
        return ((px - w.ax) * (w.bx - w.ax) + (py - w.ay) * (w.by - w.ay)) / l2
    }

    private fun openingName(o: Opening) = if (o.type == OType.DOOR) "porte" else "fenêtre"

    /**
     * Change les bouts d'un mur sans bouger ses portes et fenêtres. Retourne un message si l'une d'elles sortirait du mur
     * (rien n'est alors changé). apply = false : on vérifie seulement.
     */
    private fun retarget(w: Wall, nax: Float, nay: Float, nbx: Float, nby: Float, apply: Boolean): String? {
        val nl = hypot(nbx - nax, nby - nay)
        if (nl < 0.1f) return "Le mur serait trop court (moins de 10 cm)"
        if ((nbx - nax) * (w.bx - w.ax) + (nby - nay) * (w.by - w.ay) <= 0f) return "Ce mur se retournerait : touchez l'autre côté"
        val ux = (nbx - nax) / nl; val uy = (nby - nay) / nl
        val moved = ArrayList<Opening>()
        for (o in openings) {
            if (o.wallId != w.id) continue
            val px = w.ax + (w.bx - w.ax) * o.t; val py = w.ay + (w.by - w.ay) * o.t
            val pos = (px - nax) * ux + (py - nay) * uy
            if (pos - o.w / 2 < -0.003f || pos + o.w / 2 > nl + 0.003f)
                return "Une ${openingName(o)} se trouve sur la partie à retirer : déplacez-la d'abord"
            moved.add(o.copy(t = pos / nl))
        }
        if (apply) {
            updateWall(w.copy(ax = rm(nax), ay = rm(nay), bx = rm(nbx), by = rm(nby)))
            for (o in moved) updateOpening(o)
        }
        return null
    }

    /**
     * Remplace un mur par des morceaux (début et fin en mètres le long du mur). Les portes et fenêtres suivent le morceau qui les
     * contient. Retourne un message (rien n'est changé) si l'une d'elles serait coupée ou retirée, sinon les identifiants des morceaux.
     */
    private fun rebuildWall(w: Wall, pieces: List<Pair<Float, Float>>): Pair<String?, List<Long>> {
        val l = w.len
        if (l < 1e-3f || pieces.isEmpty()) return "Ce mur est trop court" to emptyList()
        val ux = (w.bx - w.ax) / l; val uy = (w.by - w.ay) / l
        val plan = ArrayList<Triple<Opening, Int, Float>>()
        for (o in openings) {
            if (o.wallId != w.id) continue
            val c = o.t * l
            val k = pieces.indexOfFirst { c - o.w / 2 >= it.first - 0.003f && c + o.w / 2 <= it.second + 0.003f }
            if (k < 0) return "La ${openingName(o)} serait coupée ou retirée : déplacez-la d'abord" to emptyList()
            plan.add(Triple(o, k, c - pieces[k].first))
        }
        snapshot()
        val ids = pieces.indices.map { k -> if (k == 0) w.id else nextId++ }
        for ((k, pc) in pieces.withIndex()) {
            val piece = w.copy(id = ids[k], ax = rm(w.ax + ux * pc.first), ay = rm(w.ay + uy * pc.first), bx = rm(w.ax + ux * pc.second), by = rm(w.ay + uy * pc.second))
            if (k == 0) updateWall(piece) else walls.add(piece)
        }
        for ((o, k, off) in plan) {
            val plen = (pieces[k].second - pieces[k].first).coerceAtLeast(1e-4f)
            val half = o.w / 2 / plen
            updateOpening(o.copy(wallId = ids[k], t = (off / plen).coerceIn(half, (1 - half).coerceAtLeast(half))))
        }
        return null to ids
    }

    /** Prolonge ou raccourcit deux murs jusqu'à leur point de rencontre ; on garde la partie touchée de chaque mur. */
    private fun trimCorner(w1: Wall, p1: Pair<Float, Float>, w2: Wall, p2: Pair<Float, Float>): String {
        val i = lineInter(w1.ax, w1.ay, w1.bx, w1.by, w2.ax, w2.ay, w2.bx, w2.by)
            ?: return "Ces deux murs sont parallèles : ils ne se rejoignent jamais"
        fun newEnds(w: Wall, p: Pair<Float, Float>): FloatArray =
            if (alongWall(w, i.first, i.second) >= alongWall(w, p.first, p.second)) floatArrayOf(w.ax, w.ay, i.first, i.second)
            else floatArrayOf(i.first, i.second, w.bx, w.by)
        val e1 = newEnds(w1, p1); val e2 = newEnds(w2, p2)
        retarget(w1, e1[0], e1[1], e1[2], e1[3], false)?.let { return it }
        retarget(w2, e2[0], e2[1], e2[2], e2[3], false)?.let { return it }
        snapshot()
        retarget(w1, e1[0], e1[1], e1[2], e1[3], true); retarget(w2, e2[0], e2[1], e2[2], e2[3], true)
        healJunctions(setOf(w1.id, w2.id), 0.05f)
        multi = listOf(Sel.W(w1.id), Sel.W(w2.id))
        return "Coin ajusté : les deux murs se rejoignent"
    }

    /** Un appui sur le plan avec l'outil Ajuster. Retourne le message à afficher. */
    fun trimTap(x: Float, y: Float): String {
        val hit = nearestWall(x, y, 0.4f)
        if (hit != null && isLocked(Sel.W(hit.first.id))) return "Ce mur est verrouillé : déverrouillez-le pour l'ajuster"
        when (trimMode) {
            0 -> {
                val w = hit?.first ?: return "Touchez un mur (du côté à garder)"
                val first = trimFirst
                val w1 = if (first != null) walls.firstOrNull { it.id == first.first } else null
                if (first == null || w1 == null || w1.lv != level) {
                    trimFirst = w.id to (x to y); multi = listOf(Sel.W(w.id))
                    return "Premier mur choisi : touchez maintenant le second mur, du côté à garder"
                }
                if (w1.id == w.id) { trimFirst = w.id to (x to y); return "Touchez un autre mur pour former le coin" }
                trimFirst = null
                return trimCorner(w1, first.second, w, x to y)
            }
            1 -> {
                val w = hit?.first ?: return "Touchez le bout du mur à prolonger"
                val atB = hypot(x - w.bx, y - w.by) < hypot(x - w.ax, y - w.ay)
                val l = w.len.coerceAtLeast(1e-4f)
                val px = if (atB) w.bx else w.ax; val py = if (atB) w.by else w.ay
                val dx = (if (atB) w.bx - w.ax else w.ax - w.bx) / l; val dy = (if (atB) w.by - w.ay else w.ay - w.by) / l
                var best: Pair<Float, Float>? = null; var bd = 60f
                for (o in walls) {
                    if (o.id == w.id || o.lv != w.lv) continue
                    val c = lineInter(px, py, px + dx, py + dy, o.ax, o.ay, o.bx, o.by) ?: continue
                    val d = (c.first - px) * dx + (c.second - py) * dy
                    if (d < 0.02f || d > bd) continue
                    val u = alongWall(o, c.first, c.second)
                    if (u < -0.001f || u > 1.001f) continue
                    bd = d; best = c
                }
                val c = best ?: return "Aucun mur dans le prolongement de ce bout"
                val err = if (atB) retarget(w, w.ax, w.ay, c.first, c.second, false) else retarget(w, c.first, c.second, w.bx, w.by, false)
                if (err != null) return err
                snapshot()
                if (atB) retarget(w, w.ax, w.ay, c.first, c.second, true) else retarget(w, c.first, c.second, w.bx, w.by, true)
                healJunctions(setOf(w.id), 0.05f)
                multi = listOf(Sel.W(w.id))
                return "Mur prolongé de " + fmtM(bd, mmOn) + " jusqu'au mur voisin"
            }
            else -> {
                val (w, u) = hit ?: return "Touchez le mur à couper"
                val l = w.len
                val cut = (((u * l) * 20f).roundToInt() / 20f)
                if (cut < 0.1f || cut > l - 0.1f) return "Touchez plus loin du bout : chaque partie doit faire au moins 10 cm"
                val (err, ids) = rebuildWall(w, listOf(0f to cut, cut to l))
                if (err != null) return err
                healJunctions(ids.toSet(), 0.03f)
                multi = ids.map { Sel.W(it) }
                return "Mur coupé : " + fmtM(cut, mmOn) + " + " + fmtM(l - cut, mmOn)
            }
        }
    }

    // ---------------------------------------------------------------- copier / dupliquer
    /**
     * Copie la sélection (murs avec leurs portes et fenêtres, poteaux, dalles, objets, escaliers).
     * count copies, chacune décalée de (dx, dy) mètres de plus que la précédente ; toLevel = niveau de destination.
     */
    fun duplicateSelection(dx: Float, dy: Float, count: Int = 1, toLevel: Int = level): String {
        val src = multi
        if (src.isEmpty()) return "Touchez d'abord ce qu'il faut copier"
        if (src.all { it is Sel.O }) return "Une porte ou une fenêtre se copie avec son mur : choisissez le mur"
        snapshot()
        val made = ArrayList<Sel>(); val newWalls = HashSet<Long>()
        val n = count.coerceIn(1, 20)
        for (k in 1..n) {
            val ox = dx * k; val oy = dy * k
            val idMap = HashMap<Long, Long>()
            for (sl in src) {
                when (sl) {
                    is Sel.W -> walls.firstOrNull { it.id == sl.id }?.let { w ->
                        val nid = nextId++; idMap[w.id] = nid; newWalls.add(nid)
                        walls.add(w.copy(id = nid, ax = w.ax + ox, ay = w.ay + oy, bx = w.bx + ox, by = w.by + oy, lv = toLevel)); made.add(Sel.W(nid))
                    }
                    is Sel.C -> columns.firstOrNull { it.id == sl.id }?.let { c ->
                        val nid = nextId++; columns.add(c.copy(id = nid, x = c.x + ox, y = c.y + oy, lv = toLevel)); made.add(Sel.C(nid))
                    }
                    is Sel.S -> slabs.firstOrNull { it.id == sl.id }?.let { b ->
                        val nid = nextId++; slabs.add(b.copy(id = nid, pts = b.pts.map { (it.first + ox) to (it.second + oy) }, lv = toLevel)); made.add(Sel.S(nid))
                    }
                    is Sel.D -> decos.firstOrNull { it.id == sl.id }?.let { d ->
                        val nid = nextId++; decos.add(d.copy(id = nid, x = d.x + ox, y = d.y + oy, lv = toLevel)); made.add(Sel.D(nid))
                    }
                    is Sel.T -> stairs.firstOrNull { it.id == sl.id }?.let { t ->
                        val nid = nextId++; stairs.add(t.copy(id = nid, x = t.x + ox, y = t.y + oy, lv = toLevel)); made.add(Sel.T(nid))
                    }
                    is Sel.L -> texts.firstOrNull { it.id == sl.id }?.let { t ->
                        val nid = nextId++; texts.add(t.shifted(ox, oy).copy(id = nid, lv = toLevel)); made.add(Sel.L(nid))
                    }
                    is Sel.G -> drawings.firstOrNull { it.id == sl.id }?.let { d ->
                        val nid = nextId++; drawings.add(d.copy(id = nid, pts = d.pts.map { (it.first + ox) to (it.second + oy) }, lv = toLevel)); made.add(Sel.G(nid))
                    }
                    is Sel.B -> barres.firstOrNull { it.id == sl.id }?.let { b ->
                        val nid = nextId++; barres.add(b.copy(id = nid, ax = b.ax + ox, ay = b.ay + oy, bx = b.bx + ox, by = b.by + oy, lv = toLevel)); made.add(Sel.B(nid))
                    }
                    is Sel.P -> {}
                    is Sel.X -> {}
                    is Sel.K -> {}
                    is Sel.O -> {}
                }
            }
            for (o in openings.toList()) {
                val nw = idMap[o.wallId] ?: continue
                openings.add(o.copy(id = nextId++, wallId = nw))
            }
        }
        if (newWalls.isNotEmpty() && (dx != 0f || dy != 0f || toLevel != level)) healJunctions(newWalls, 0.03f)
        multi = made
        return if (n == 1) "Copie créée" else "$n copies créées"
    }

    // ---------------------------------------------------------------- transformations : rotation, symétrie, décalage, alignement, division
    private fun rm(v: Float) = (v * 1000).roundToInt() / 1000f
    private fun normDeg(a: Float): Float { var r = a % 360f; if (r < 0f) r += 360f; if (r >= 359.995f) r = 0f; return r }

    /** Éléments que l'on peut tourner ou retourner (les portes et fenêtres suivent leur mur ; les axes ne se transforment pas). */
    private fun transformable(): List<Sel> = multi.filter { it !is Sel.O && it !is Sel.X && it !is Sel.K && !isLocked(it) }

    /** Rectangle (xmin, ymin, xmax, ymax) qui contient les points de la sélection, ou null si rien n'est choisi. */
    fun selBounds(): FloatArray? {
        var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
        var n = 0
        fun add(x: Float, y: Float) { x0 = min(x0, x); y0 = min(y0, y); x1 = max(x1, x); y1 = max(y1, y); n++ }
        for (s in transformable()) when (s) {
            is Sel.W -> walls.firstOrNull { it.id == s.id }?.let { add(it.ax, it.ay); add(it.bx, it.by) }
            is Sel.C -> columns.firstOrNull { it.id == s.id }?.let { add(it.x, it.y) }
            is Sel.S -> slabs.firstOrNull { it.id == s.id }?.let { b -> for (q in b.pts) add(q.first, q.second) }
            is Sel.D -> decos.firstOrNull { it.id == s.id }?.let { add(it.x, it.y) }
            is Sel.T -> stairs.firstOrNull { it.id == s.id }?.let { add(it.x, it.y) }
            is Sel.L -> texts.firstOrNull { it.id == s.id }?.let { add(it.x, it.y); if (it.lead) add(it.lx, it.ly) }
            is Sel.G -> drawings.firstOrNull { it.id == s.id }?.let { d -> for (q in dessinPts(d)) add(q.first, q.second) }
            is Sel.B -> barres.firstOrNull { it.id == s.id }?.let { add(it.ax, it.ay); add(it.bx, it.by) }
            is Sel.P -> pegs.firstOrNull { it.id == s.id }?.let { add(it.x, it.y) }
            else -> {}
        }
        return if (n == 0) null else floatArrayOf(x0, y0, x1, y1)
    }

    /**
     * Applique à toute la sélection une transformation du plan (rotation ou symétrie).
     * map : nouvelle position d'un point ; rotDeco / rotText : nouvel angle (degrés) ; mirrored : la transformation retourne le dessin
     * (les portes et fenêtres changent de côté, les escaliers changent de sens) ; swapCols : les poteaux se tournent d'un quart de tour.
     */
    private fun mapSelection(map: (Float, Float) -> Pair<Float, Float>, rotDeco: (Float) -> Float, rotText: (Float) -> Float, mirrored: Boolean, swapCols: Boolean) {
        val wallIds = HashSet<Long>()
        for (s in transformable()) when (s) {
            is Sel.W -> walls.firstOrNull { it.id == s.id }?.let { w ->
                val a = map(w.ax, w.ay); val b = map(w.bx, w.by)
                updateWall(w.copy(ax = rm(a.first), ay = rm(a.second), bx = rm(b.first), by = rm(b.second))); wallIds.add(w.id)
            }
            is Sel.C -> columns.firstOrNull { it.id == s.id }?.let { c ->
                val q = map(c.x, c.y)
                updateColumn(c.copy(x = rm(q.first), y = rm(q.second), size = if (swapCols) c.depth else c.size, depth = if (swapCols) c.size else c.depth))
            }
            is Sel.S -> slabs.firstOrNull { it.id == s.id }?.let { b ->
                updateSlab(b.copy(pts = b.pts.map { q -> map(q.first, q.second).let { rm(it.first) to rm(it.second) } }))
            }
            is Sel.D -> decos.firstOrNull { it.id == s.id }?.let { d ->
                val q = map(d.x, d.y)
                updateDeco(d.copy(x = rm(q.first), y = rm(q.second), rot = normDeg(rotDeco(d.rot))))
            }
            is Sel.T -> stairs.firstOrNull { it.id == s.id }?.let { t ->
                val q = map(t.x, t.y)
                updateStair(t.copy(x = rm(q.first), y = rm(q.second), rot = normDeg(rotDeco(t.rot)), mirror = if (mirrored) !t.mirror else t.mirror))
            }
            is Sel.L -> texts.firstOrNull { it.id == s.id }?.let { t ->
                val q = map(t.x, t.y)
                val ld = if (t.lead) map(t.lx, t.ly) else (t.lx to t.ly)
                updateText(t.copy(x = rm(q.first), y = rm(q.second), rot = normDeg(rotText(t.rot)), lx = rm(ld.first), ly = rm(ld.second)))
            }
            is Sel.G -> drawings.firstOrNull { it.id == s.id }?.let { d ->
                updateDessin(d.copy(pts = d.pts.map { q -> map(q.first, q.second).let { rm(it.first) to rm(it.second) } }))
            }
            is Sel.B -> barres.firstOrNull { it.id == s.id }?.let { b ->
                val a = map(b.ax, b.ay); val e = map(b.bx, b.by)
                updateBarre(b.copy(ax = rm(a.first), ay = rm(a.second), bx = rm(e.first), by = rm(e.second)))
            }
            is Sel.P -> pegs.firstOrNull { it.id == s.id }?.let { g ->
                val q = map(g.x, g.y); val a = map(g.nx, g.ny)
                updatePeg(g.copy(x = rm(q.first), y = rm(q.second), nx = rm(a.first), ny = rm(a.second), free = true))
            }
            else -> {}
        }
        if (mirrored) for (o in openings.toList()) if (o.wallId in wallIds) updateOpening(o.copy(flipSide = !o.flipSide))
        if (wallIds.isNotEmpty()) healJunctions(wallIds, 0.03f)
    }

    /** Tourne la sélection autour de son centre. deg > 0 : dans le sens des aiguilles d'une montre (comme à l'écran). */
    fun rotateSel(deg: Float): String {
        val b = selBounds() ?: return if (multi.any { isLocked(it) }) "Les éléments choisis sont verrouillés : déverrouillez-les d'abord" else if (multi.any { it is Sel.X || it is Sel.K }) "Les axes et les traits de coupe ne se tournent pas" else "Touchez d'abord ce qu'il faut tourner"
        val d = deg % 360f
        if (abs(d) < 0.01f) return "Entrez un angle (par exemple 90)"
        val cx = (b[0] + b[2]) / 2; val cy = (b[1] + b[3]) / 2
        val th = Math.toRadians(d.toDouble()); val c = cos(th).toFloat(); val sn = sin(th).toFloat()
        val q = d / 90f
        val quarter = abs(q - q.roundToInt()) < 0.001f && q.roundToInt() % 2 != 0
        snapshot()
        mapSelection(
            { x, y -> val dx = x - cx; val dy = y - cy; (cx + dx * c - dy * sn) to (cy + dx * sn + dy * c) },
            { it + d }, { it + d }, false, quarter)
        val hasCol = transformable().any { it is Sel.C }
        return "Tourné de %s°".format(if (d == d.roundToInt().toFloat()) d.roundToInt().toString() else "%.1f".format(d)) +
            (if (hasCol && !quarter) " (les poteaux restent droits : seule leur place tourne)" else "")
    }

    /** Retourne la sélection comme dans un miroir. leftRight = vrai : le gauche passe à droite ; faux : le haut passe en bas. */
    fun mirrorSel(leftRight: Boolean): String {
        val b = selBounds() ?: return if (multi.any { isLocked(it) }) "Les éléments choisis sont verrouillés : déverrouillez-les d'abord" else if (multi.any { it is Sel.X || it is Sel.K }) "Les axes et les traits de coupe ne se retournent pas" else "Touchez d'abord ce qu'il faut retourner"
        val cx = (b[0] + b[2]) / 2; val cy = (b[1] + b[3]) / 2
        snapshot()
        if (leftRight) mapSelection({ x, y -> (2 * cx - x) to y }, { -it }, { -it }, true, false)
        else mapSelection({ x, y -> x to (2 * cy - y) }, { 180f - it }, { -it }, true, false)
        return if (leftRight) "Retourné : gauche et droite échangés" else "Retourné : haut et bas échangés"
    }

    /**
     * Copie parallèle des murs choisis, à la distance dist (m), du côté de la direction (dirX, dirY) : (0,-1) haut, (0,1) bas, (-1,0) gauche, (1,0) droite.
     * Les murs presque parallèles à la direction ne peuvent pas être décalés de ce côté : ils sont ignorés.
     */
    fun offsetWalls(dist: Float, dirX: Int, dirY: Int): String {
        val ws = multi.filterIsInstance<Sel.W>().mapNotNull { s -> walls.firstOrNull { it.id == s.id } }
        if (ws.isEmpty()) return "Choisissez au moins un mur à décaler"
        if (dist < 0.01f) return "Entrez la distance du décalage"
        val dl = hypot(dirX.toFloat(), dirY.toFloat())
        if (dl < 0.5f) return "Choisissez une direction"
        val ux = dirX / dl; val uy = dirY / dl
        val plan = ArrayList<Wall>(); var skipped = 0
        for (w in ws) {
            val l = w.len
            if (l < 1e-3f) continue
            val dx = (w.bx - w.ax) / l; val dy = (w.by - w.ay) / l
            var nx = -dy; var ny = dx
            val sd = nx * ux + ny * uy
            if (abs(sd) < 0.3f) { skipped++; continue }
            if (sd < 0f) { nx = -nx; ny = -ny }
            plan.add(w.copy(ax = rm(w.ax + nx * dist), ay = rm(w.ay + ny * dist), bx = rm(w.bx + nx * dist), by = rm(w.by + ny * dist)))
        }
        if (plan.isEmpty()) return "Ces murs sont dans le sens de la direction choisie : prenez une autre direction pour les décaler"
        snapshot()
        val made = ArrayList<Sel>(); val ids = HashSet<Long>()
        for (w in plan) { val nid = nextId++; walls.add(w.copy(id = nid)); made.add(Sel.W(nid)); ids.add(nid) }
        healJunctions(ids, 0.03f)
        multi = made
        val base = if (plan.size == 1) "Mur décalé de %.2f m".format(dist) else "${plan.size} murs décalés de %.2f m".format(dist)
        return if (skipped > 0) "$base ($skipped ignoré${if (skipped > 1) "s" else ""} : dans le sens de la direction)" else base
    }

    /** Rectangle (xmin, ymin, xmax, ymax) qui contient tout l'élément, épaisseur et taille comprises. */
    private fun extentOf(s: Sel): FloatArray? = when (s) {
        is Sel.W -> walls.firstOrNull { it.id == s.id }?.let { w ->
            val l = w.len.coerceAtLeast(1e-4f)
            val nx = -(w.by - w.ay) / l * w.t / 2; val ny = (w.bx - w.ax) / l * w.t / 2
            val xs = floatArrayOf(w.ax + nx, w.ax - nx, w.bx + nx, w.bx - nx); val ys = floatArrayOf(w.ay + ny, w.ay - ny, w.by + ny, w.by - ny)
            floatArrayOf(xs.min(), ys.min(), xs.max(), ys.max())
        }
        is Sel.C -> columns.firstOrNull { it.id == s.id }?.let { floatArrayOf(it.x - it.size / 2, it.y - it.depth / 2, it.x + it.size / 2, it.y + it.depth / 2) }
        is Sel.S -> slabs.firstOrNull { it.id == s.id }?.let { b ->
            floatArrayOf(b.pts.minOf { it.first }, b.pts.minOf { it.second }, b.pts.maxOf { it.first }, b.pts.maxOf { it.second })
        }
        is Sel.D -> decos.firstOrNull { it.id == s.id }?.let { d ->
            val r = Math.toRadians(d.rot.toDouble()); val c = abs(cos(r)).toFloat(); val sn = abs(sin(r)).toFloat()
            val hx = (d.w * c + d.d * sn) / 2; val hy = (d.w * sn + d.d * c) / 2
            floatArrayOf(d.x - hx, d.y - hy, d.x + hx, d.y + hy)
        }
        is Sel.T -> stairs.firstOrNull { it.id == s.id }?.let { t ->
            val g = stairGeo(t)
            val r = Math.toRadians(t.rot.toDouble()); val c = abs(cos(r)).toFloat(); val sn = abs(sin(r)).toFloat()
            val hx = g.hu * c + g.hv * sn; val hy = g.hu * sn + g.hv * c
            floatArrayOf(t.x - hx, t.y - hy, t.x + hx, t.y + hy)
        }
        is Sel.L -> texts.firstOrNull { it.id == s.id }?.let { floatArrayOf(it.x, it.y, it.x, it.y) }
        is Sel.P -> pegs.firstOrNull { it.id == s.id }?.let { floatArrayOf(it.x, it.y, it.x, it.y) }
        is Sel.B -> barres.firstOrNull { it.id == s.id }?.let { b ->
            val l = b.len.coerceAtLeast(1e-4f)
            val nx = -(b.by - b.ay) / l * b.w / 2; val ny = (b.bx - b.ax) / l * b.w / 2
            val xs = floatArrayOf(b.ax + nx, b.ax - nx, b.bx + nx, b.bx - nx); val ys = floatArrayOf(b.ay + ny, b.ay - ny, b.by + ny, b.by - ny)
            floatArrayOf(xs.min(), ys.min(), xs.max(), ys.max())
        }
        is Sel.G -> drawings.firstOrNull { it.id == s.id }?.let { d ->
            val p = dessinPts(d); floatArrayOf(p.minOf { it.first }, p.minOf { it.second }, p.maxOf { it.first }, p.maxOf { it.second })
        }
        else -> null
    }

    private fun shiftOne(s: Sel, dx: Float, dy: Float) {
        when (s) {
            is Sel.W -> walls.firstOrNull { it.id == s.id }?.let { updateWall(it.copy(ax = rm(it.ax + dx), ay = rm(it.ay + dy), bx = rm(it.bx + dx), by = rm(it.by + dy))) }
            is Sel.C -> columns.firstOrNull { it.id == s.id }?.let { updateColumn(it.copy(x = rm(it.x + dx), y = rm(it.y + dy))) }
            is Sel.S -> slabs.firstOrNull { it.id == s.id }?.let { b -> updateSlab(b.copy(pts = b.pts.map { rm(it.first + dx) to rm(it.second + dy) })) }
            is Sel.D -> decos.firstOrNull { it.id == s.id }?.let { updateDeco(it.copy(x = rm(it.x + dx), y = rm(it.y + dy))) }
            is Sel.T -> stairs.firstOrNull { it.id == s.id }?.let { updateStair(it.copy(x = rm(it.x + dx), y = rm(it.y + dy))) }
            is Sel.L -> texts.firstOrNull { it.id == s.id }?.let { t -> updateText(t.shifted(dx, dy).let { n -> n.copy(x = rm(n.x), y = rm(n.y)) }) }
            is Sel.G -> drawings.firstOrNull { it.id == s.id }?.let { d -> updateDessin(d.copy(pts = d.pts.map { rm(it.first + dx) to rm(it.second + dy) })) }
            is Sel.B -> barres.firstOrNull { it.id == s.id }?.let { b -> updateBarre(b.copy(ax = rm(b.ax + dx), ay = rm(b.ay + dy), bx = rm(b.bx + dx), by = rm(b.by + dy))) }
            is Sel.P -> pegs.firstOrNull { it.id == s.id }?.let { updatePeg(it.copy(x = rm(it.x + dx), y = rm(it.y + dy), free = true)) }
            else -> {}
        }
    }

    /** Aligne les éléments choisis sur le bord (ou le centre) de l'ensemble qu'ils forment. */
    fun alignSel(mode: AlignMode): String {
        val ext = transformable().mapNotNull { s -> extentOf(s)?.let { s to it } }
        if (ext.size < 2) return "Choisissez au moins deux éléments à aligner (touchez-les avec « Choisir »)"
        val x0 = ext.minOf { it.second[0] }; val y0 = ext.minOf { it.second[1] }
        val x1 = ext.maxOf { it.second[2] }; val y1 = ext.maxOf { it.second[3] }
        val moves = ArrayList<Triple<Sel, Float, Float>>()
        for ((s, e) in ext) {
            var dx = 0f; var dy = 0f
            when (mode) {
                AlignMode.LEFT -> dx = x0 - e[0]
                AlignMode.RIGHT -> dx = x1 - e[2]
                AlignMode.CENTER_X -> dx = (x0 + x1) / 2 - (e[0] + e[2]) / 2
                AlignMode.TOP -> dy = y0 - e[1]
                AlignMode.BOTTOM -> dy = y1 - e[3]
                AlignMode.CENTER_Y -> dy = (y0 + y1) / 2 - (e[1] + e[3]) / 2
            }
            if (abs(dx) > 0.0005f || abs(dy) > 0.0005f) moves.add(Triple(s, dx, dy))
        }
        if (moves.isEmpty()) return "Ces éléments sont déjà alignés"
        snapshot()
        val wallIds = HashSet<Long>()
        for ((s, dx, dy) in moves) { shiftOne(s, dx, dy); if (s is Sel.W) wallIds.add(s.id) }
        if (wallIds.isNotEmpty()) healJunctions(wallIds, 0.03f)
        return "${moves.size} élément${if (moves.size > 1) "s" else ""} aligné${if (moves.size > 1) "s" else ""} : ${mode.label.lowercase()}"
    }

    /** Coupe chaque mur choisi en n parties égales. Refuse de couper une porte ou une fenêtre en deux. */
    fun divideWalls(n: Int): String {
        val allW = multi.filterIsInstance<Sel.W>().mapNotNull { s -> walls.firstOrNull { it.id == s.id } }
        val ws = allW.filter { !isLocked(Sel.W(it.id)) }
        if (ws.isEmpty()) return if (allW.isNotEmpty()) "Les murs choisis sont verrouillés : déverrouillez-les d'abord" else "Choisissez le mur à diviser"
        if (n < 2) return "Choisissez au moins 2 parties"
        val parts = n.coerceAtMost(20)
        for (w in ws) {
            val l = w.len
            if (l / parts < 0.1f) return "Ce mur est trop court pour être coupé en $parts parties (chaque partie ferait moins de 10 cm)"
            for (o in openings) {
                if (o.wallId != w.id) continue
                val a = o.t * l - o.w / 2; val b = o.t * l + o.w / 2
                for (k in 1 until parts) {
                    val c = l * k / parts
                    if (c > a + 0.005f && c < b - 0.005f)
                        return "La ${if (o.type == OType.DOOR) "porte" else "fenêtre"} serait coupée en deux : déplacez-la, ou choisissez un autre nombre de parties"
                }
            }
        }
        snapshot()
        val made = ArrayList<Sel>()
        for (w in ws) {
            val l = w.len
            val px = FloatArray(parts + 1) { k -> if (k == 0) w.ax else if (k == parts) w.bx else rm(w.ax + (w.bx - w.ax) * k / parts) }
            val py = FloatArray(parts + 1) { k -> if (k == 0) w.ay else if (k == parts) w.by else rm(w.ay + (w.by - w.ay) * k / parts) }
            val ids = LongArray(parts) { k -> if (k == 0) w.id else nextId++ }
            for (k in 0 until parts) {
                val piece = w.copy(id = ids[k], ax = px[k], ay = py[k], bx = px[k + 1], by = py[k + 1])
                if (k == 0) updateWall(piece) else walls.add(piece)
            }
            for (o in openings.toList()) {
                if (o.wallId != w.id) continue
                val pos = o.t * l
                val k = (pos / (l / parts)).toInt().coerceIn(0, parts - 1)
                val plen = hypot(px[k + 1] - px[k], py[k + 1] - py[k]).coerceAtLeast(1e-4f)
                val half = o.w / 2 / plen
                updateOpening(o.copy(wallId = ids[k], t = ((pos - k * (l / parts)) / plen).coerceIn(half, (1 - half).coerceAtLeast(half))))
            }
            for (id in ids) made.add(Sel.W(id))
        }
        multi = made
        return if (ws.size == 1) "Mur coupé en $parts parties égales" else "${ws.size} murs coupés en $parts parties égales"
    }

    /** Copie la sélection (ou tout le niveau si rien n'est choisi) vers un autre niveau, à la même place. */
    fun copyToLevel(k: Int): String {
        if (k == level) return "Choisissez un autre niveau"
        if (multi.isEmpty()) selectAll()
        if (multi.isEmpty()) return "Ce niveau est vide : rien à copier"
        val r = duplicateSelection(0f, 0f, 1, k)
        level = k
        return "$r vers ${levelName(k)}"
    }

    // ---------------------------------------------------------------- mètre
    fun clearMeasures() { measures = emptyList(); measureInfo = ""; measurePt = null; reglePending = null }

    private fun wallQuad(w: Wall): FloatArray {
        val en = ends(w)
        val l = w.len.coerceAtLeast(1e-4f)
        val dx = (w.bx - w.ax) / l; val dy = (w.by - w.ay) / l
        val nx = -dy * w.t / 2; val ny = dx * w.t / 2
        return floatArrayOf(
            w.ax + dx * en[0] + nx, w.ay + dy * en[0] + ny, w.ax + dx * (l + en[2]) + nx, w.ay + dy * (l + en[2]) + ny,
            w.ax + dx * (l + en[3]) - nx, w.ay + dy * (l + en[3]) - ny, w.ax + dx * en[1] - nx, w.ay + dy * en[1] - ny)
    }

    /** Distance jusqu'au premier mur du niveau dans la direction (rx, ry), ou null s'il n'y en a pas. */
    private fun rayToWall(x: Float, y: Float, rx: Float, ry: Float): Float? {
        var best: Float? = null
        for (w in walls) {
            if (w.lv != level || w.len < 1e-3f) continue
            val q = wallQuad(w)
            for (i in 0 until 4) {
                val j = (i + 1) % 4
                val ax = q[2 * i]; val ay = q[2 * i + 1]
                val ex = q[2 * j] - ax; val ey = q[2 * j + 1] - ay
                val den = rx * ey - ry * ex
                if (abs(den) < 1e-6f) continue
                val u = ((ax - x) * ey - (ay - y) * ex) / den
                val t = ((ax - x) * ry - (ay - y) * rx) / den
                if (u > 1e-4f && t >= 0f && t <= 1f && (best == null || u < best!!)) best = u
            }
        }
        return best
    }

    /** +1 si l'extérieur du bâtiment est du côté gauche du mur (sens A→B), -1 à droite, 0 si on ne peut pas savoir. */
    fun outsideSide(w: Wall): Int {
        val l = w.len
        if (l < 1e-3f) return 0
        val dx = (w.bx - w.ax) / l; val dy = (w.by - w.ay) / l
        val nx = -dy; val ny = dx
        val mx = (w.ax + w.bx) / 2; val my = (w.ay + w.by) / 2
        fun hits(sg: Int): Int {
            val rx = nx * sg; val ry = ny * sg
            val ox = mx + rx * (w.t / 2 + 0.05f); val oy = my + ry * (w.t / 2 + 0.05f)
            var n = 0
            for (o in walls) {
                if (o.id == w.id || o.lv != w.lv || o.cat == WallCat.CLOTURE || o.cat == WallCat.TOLE) continue
                val ex = o.bx - o.ax; val ey = o.by - o.ay
                val den = rx * ey - ry * ex
                if (abs(den) < 1e-5f) continue
                val u = ((o.ax - ox) * ey - (o.ay - oy) * ex) / den
                val t = ((o.ax - ox) * ry - (o.ay - oy) * rx) / den
                if (u > 0f && t >= 0f && t <= 1f) n++
            }
            return n
        }
        val h1 = hits(1); val h2 = hits(-1)
        return when { h1 == 0 && h2 > 0 -> 1; h2 == 0 && h1 > 0 -> -1; else -> 0 }
    }

    /** Touche avec l'outil Mètre. Mode 0 : mètre automatique (pièce ou mur). Mode 1 : distance entre deux points. */
    fun measureTap(x: Float, y: Float) {
        val f = if (mmOn) "%.3f" else "%.2f"
        if (measureMode == 1) {
            val (sx, sy) = snap(x, y)
            val a = measurePt
            if (a == null) {
                measurePt = sx to sy
                measures = listOf(MLine(sx, sy, sx, sy, ""))
                measureInfo = "Point de départ posé : touchez le point d'arrivée"
            } else {
                val d = hypot(sx - a.first, sy - a.second)
                measures = listOf(MLine(a.first, a.second, sx, sy, "${f} m".format(d)))
                measureInfo = "Distance ${f} m  ·  horizontale ${f} m  ·  verticale ${f} m".format(d, abs(sx - a.first), abs(sy - a.second))
                measurePt = null
            }
            return
        }
        measurePt = null
        // sur un mur : ses mesures
        val nw = nearestWall(x, y, 0.6f)
        if (nw != null) {
            val w = nw.first
            val l = w.len.coerceAtLeast(1e-4f)
            val dx = (w.bx - w.ax) / l; val dy = (w.by - w.ay) / l
            val dist = abs(-(x - w.ax) * dy + (y - w.ay) * dx)
            if (dist <= w.t / 2 + 0.12f) {
                val en = ends(w)
                val front = (l + en[2]) - en[0]; val back = (l + en[3]) - en[1]
                val os = outsideSide(w)
                val txt = if (abs(front - back) < 0.005f) "face ${f} m".format(front)
                    else if (os != 0) { val ext = if (os == 1) front else back; val inn = if (os == 1) back else front; "extérieur ${f} m  ·  intérieur ${f} m".format(ext, inn) }
                    else "faces ${f} m et ${f} m".format(max(front, back), min(front, back))
                measures = listOf(MLine(w.ax, w.ay, w.bx, w.by, "${f} m".format(l)))
                measureInfo = "Mur : axe ${f} m  ·  %s  ·  épaisseur %d cm  ·  hauteur ${f} m".format(l, txt, (w.t * 100).roundToInt(), w.h - w.zb)
                return
            }
        }
        // dans une pièce : largeur et longueur
        val dl = rayToWall(x, y, -1f, 0f); val dr = rayToWall(x, y, 1f, 0f)
        val du = rayToWall(x, y, 0f, -1f); val dd = rayToWall(x, y, 0f, 1f)
        val lines = ArrayList<MLine>()
        var wd: Float? = null; var ln: Float? = null
        if (dl != null && dr != null) { wd = dl + dr; lines.add(MLine(x - dl, y, x + dr, y, "${f} m".format(wd))) }
        if (du != null && dd != null) { ln = du + dd; lines.add(MLine(x, y - du, x, y + dd, "${f} m".format(ln))) }
        if (lines.isEmpty()) { measures = emptyList(); measureInfo = "Aucun mur autour de ce point : touchez à l'intérieur d'une pièce ou sur un mur"; return }
        measures = lines
        measureInfo = if (wd != null && ln != null) "Pièce : largeur ${f} m  ×  longueur ${f} m  ·  environ %.1f m²".format(wd, ln, wd * ln)
            else if (wd != null) "Largeur ${f} m (pièce ouverte dans l'autre sens)".format(wd)
            else "Longueur ${f} m (pièce ouverte dans l'autre sens)".format(ln)
    }

    // ---------------------------------------------------------------- règles : mesures posées sur le plan, que l'on règle en touchant leur valeur
    /** Géométrie d'affichage d'une règle : [ax, ay, bx, by] = ligne de cote (décalée de off), [mx, my] = son milieu (pastille), [nx, ny] = sens du décalage. */
    fun regleGeo(x1: Float, y1: Float, x2: Float, y2: Float, off: Float): FloatArray {
        val l = hypot(x2 - x1, y2 - y1).coerceAtLeast(1e-4f)
        val nx = -(y2 - y1) / l; val ny = (x2 - x1) / l
        val ax = x1 + nx * off; val ay = y1 + ny * off; val bx = x2 + nx * off; val by = y2 + ny * off
        return floatArrayOf(ax, ay, bx, by, (ax + bx) / 2, (ay + by) / 2, nx, ny)
    }

    /** +1 ou -1 : le côté de la mesure qui s'éloigne du centre du plan (la ligne de cote se pose de ce côté, hors du bâtiment). */
    private fun sideAwayFromCentre(x1: Float, y1: Float, x2: Float, y2: Float): Int {
        val b = bounds()
        val l = hypot(x2 - x1, y2 - y1).coerceAtLeast(1e-4f)
        val nx = -(y2 - y1) / l; val ny = (x2 - x1) / l
        val mx = (x1 + x2) / 2; val my = (y1 + y2) / 2
        return if ((mx - (b[0] + b[2]) / 2) * nx + (my - (b[1] + b[3]) / 2) * ny >= 0f) 1 else -1
    }

    /** Écart de la ligne de cote d'un mur choisi : côté extérieur du bâtiment, à 40 cm de la face du mur. */
    fun wallRegleOff(w: Wall): Float {
        val s = outsideSide(w)
        val side = if (s != 0) s else sideAwayFromCentre(w.ax, w.ay, w.bx, w.by)
        return side * (w.t / 2 + 0.4f)
    }

    /** Une règle posée à l'intérieur d'une pièce suit la mesure ; ailleurs (le long d'un mur, hors du bâtiment) sa ligne de cote se pose en dehors. */
    private fun regleOffDefaut(x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val mx = (x1 + x2) / 2; val my = (y1 + y2) / 2
        val surMur = walls.any { it.lv == level && segDist(mx, my, it.ax, it.ay, it.bx, it.by) <= it.t / 2 + 0.03f }
        val ferme = rayToWall(mx, my, -1f, 0f) != null && rayToWall(mx, my, 1f, 0f) != null &&
            rayToWall(mx, my, 0f, -1f) != null && rayToWall(mx, my, 0f, 1f) != null
        return if (!surMur && ferme) 0f else sideAwayFromCentre(x1, y1, x2, y2) * 0.6f
    }

    /**
     * Les mesures dont on peut toucher la valeur pour la régler : les règles posées du niveau, la règle du mur choisi (quand on l'a touché,
     * et si les cotes automatiques sont coupées) et, avec l'outil Règle, les mesures qu'il affiche.
     */
    fun regleCibles(avecMesures: Boolean): List<RegleCible> {
        val res = ArrayList<RegleCible>()
        for (r in regles) {
            if (r.lv != level) continue
            val g = regleGeo(r.x1, r.y1, r.x2, r.y2, r.off)
            res.add(RegleCible(RegleDlg(0, r.id, r.x1, r.y1, r.x2, r.y2), g[4], g[5]))
        }
        if (!cotesAuto) {
            val one = multi.singleOrNull() as? Sel.W
            val w = if (one != null && one.id == regleSur) walls.firstOrNull { it.id == one.id && it.lv == level } else null
            if (w != null && w.len >= 0.05f) {
                val g = regleGeo(w.ax, w.ay, w.bx, w.by, wallRegleOff(w))
                res.add(RegleCible(RegleDlg(1, w.id, w.ax, w.ay, w.bx, w.by), g[4], g[5]))
            }
        }
        if (avecMesures) {
            val fr = if (measures.size >= 2) 0.28f else 0.5f
            for (m in measures) {
                if (m.label.isEmpty() || hypot(m.x2 - m.x1, m.y2 - m.y1) < 0.05f) continue
                res.add(RegleCible(RegleDlg(2, 0L, m.x1, m.y1, m.x2, m.y2), m.x1 + (m.x2 - m.x1) * fr, m.y1 + (m.y2 - m.y1) * fr))
            }
        }
        return res
    }

    /** Les deux points et l'écart de la mesure d'une fenêtre (une règle posée est relue à jour) : [x1, y1, x2, y2, off], ou null si elle n'existe plus. */
    fun regleDe(d: RegleDlg): FloatArray? =
        if (d.kind == 0) regles.firstOrNull { it.id == d.id }?.let { floatArrayOf(it.x1, it.y1, it.x2, it.y2, it.off) }
        else floatArrayOf(d.x1, d.y1, d.x2, d.y2, 0f)

    /** Accroche un point de règle : coins et bouts des murs, poteaux ; sinon le pas d'accrochage habituel. tol en mètres. */
    fun regleSnap(x: Float, y: Float, tol: Float): Pair<Float, Float> {
        var best: Pair<Float, Float>? = null
        var bd = tol
        fun test(px: Float, py: Float) { val d = hypot(x - px, y - py); if (d < bd) { bd = d; best = px to py } }
        for (w in walls) {
            if (w.lv != level) continue
            test(w.ax, w.ay); test(w.bx, w.by)
            val q = wallQuad(w)
            for (i in 0 until 4) test(q[2 * i], q[2 * i + 1])
        }
        for (c in columns) {
            if (c.lv != level) continue
            test(c.x, c.y)
            test(c.x - c.size / 2, c.y - c.depth / 2); test(c.x + c.size / 2, c.y - c.depth / 2)
            test(c.x + c.size / 2, c.y + c.depth / 2); test(c.x - c.size / 2, c.y + c.depth / 2)
        }
        return best ?: snap(x, y)
    }

    /** Outil Règle, mode « poser » : un premier toucher pose le départ, le second l'arrivée ; la règle reste sur le plan. Renvoie un message si rien n'est posé. */
    fun reglePose(x: Float, y: Float, tol: Float): String? {
        val (px, py) = regleSnap(x, y, tol)
        val a = reglePending
        if (a == null) {
            reglePending = px to py
            measureInfo = "Point de départ posé : touchez le point d'arrivée"
            return null
        }
        val d = hypot(px - a.first, py - a.second)
        if (d < 0.05f) return "Les deux points sont trop proches : touchez un autre endroit"
        snapshot()
        val id = nextId++
        regles.add(Regle(id, a.first, a.second, px, py, level, regleOffDefaut(a.first, a.second, px, py)))
        reglePending = null
        val f = if (mmOn) "%.3f" else "%.2f"
        measureInfo = "Règle ${f} m  ·  horizontale ${f} m  ·  verticale ${f} m  ·  touchez la mesure pour la régler".format(d, abs(px - a.first), abs(py - a.second))
        return null
    }

    /** Place la ligne de cote d'une règle : sur la mesure (0) ou d'un côté (+) ou de l'autre (-). */
    fun regleOff(id: Long, off: Float) {
        val i = regles.indexOfFirst { it.id == id }
        if (i < 0 || abs(regles[i].off - off) < 1e-4f) return
        snapshot(); regles[i] = regles[i].copy(off = off)
    }

    fun deleteRegle(id: Long) {
        if (regles.none { it.id == id }) return
        snapshot(); regles.removeAll { it.id == id }
    }

    /** Retire les règles du niveau affiché. Renvoie leur nombre. */
    fun clearRegles(): Int {
        val n = regles.count { it.lv == level }
        if (n == 0) return 0
        snapshot(); regles.removeAll { it.lv == level }
        return n
    }

    /**
     * Règle la dimension d'une règle ou d'une mesure : la partie du plan située au-delà de l'un des deux bouts glisse pour que la mesure vaille value.
     * keepStart : le point de départ reste en place (c'est le côté de l'arrivée qui bouge) ; sinon c'est l'inverse.
     * follow : tout ce qui est au-delà suit ; sinon seuls les murs posés exactement sur le bout qui bouge le suivent (le reste s'étire).
     */
    fun applyRegle(d: RegleDlg, value: Float, keepStart: Boolean, follow: Boolean): String {
        val g = regleDe(d) ?: return "Cette règle n'existe plus"
        val x1 = g[0]; val y1 = g[1]; val x2 = g[2]; val y2 = g[3]
        val len = hypot(x2 - x1, y2 - y1)
        if (len < 0.05f) return "Cette mesure est trop courte pour être réglée"
        if (value < 0.1f || value > 500f) return "Dimension impossible : choisissez une autre mesure"
        val delta = value - len
        if (abs(delta) < 0.0005f) return "La dimension ne change pas"
        val ux = (x2 - x1) / len; val uy = (y2 - y1) / len
        regleFollow = follow
        snapshot()
        if (keepStart) stretchAlong(ux, uy, ux * x2 + uy * y2, delta, !follow)
        else stretchAlong(-ux, -uy, -(ux * x1 + uy * y1), delta, !follow)
        measures = emptyList(); measureInfo = ""
        return if (follow) "Dimension réglée à ${fmtM(value, mmOn)}. Les murs et tout ce qui est au-delà ont suivi."
        else "Dimension réglée à ${fmtM(value, mmOn)}. Seuls les murs posés sur cette ligne ont suivi."
    }

    /** Après un toucher qui choisit : la règle du mur ne s'affiche que si l'on a soi-même touché ce mur (jamais juste après l'avoir tracé). */
    fun noteTap() { regleSur = (multi.singleOrNull() as? Sel.W)?.id ?: 0L }

    /**
     * Un toucher qui choisit : ajoute ou retire l'élément touché. Si c'est le mur déjà choisi (par exemple celui qu'on vient de tracer) dont la règle
     * n'est pas encore affichée, le toucher affiche sa règle au lieu de le retirer ; un second toucher le retire.
     */
    fun toggleTouch(s: Sel?) {
        if (s is Sel.W && !cotesAuto && multi.singleOrNull() == s && regleSur != s.id) { regleSur = s.id; return }
        toggleSel(s); noteTap()
    }

    /** Vrai tant qu'un geste en plusieurs touchers est commencé (tracé, axe, ajustement, règle) : un double toucher ne doit pas le casser. */
    fun gestureBusy(): Boolean = drawPts.isNotEmpty() || axePending != null || trimFirst != null || reglePending != null || measurePt != null

    /** L'outil qui correspond à un élément : le toucher deux fois dessus choisit cet outil. */
    fun toolFor(s: Sel): Tool? = when (s) {
        is Sel.W -> Tool.WALL
        is Sel.O -> if (openings.firstOrNull { it.id == s.id }?.type == OType.DOOR) Tool.DOOR else Tool.WINDOW
        is Sel.C -> Tool.COLUMN
        is Sel.S -> slabs.firstOrNull { it.id == s.id }?.let { if (it.name != "Dalle") Tool.SURFACE else Tool.SLAB }
        is Sel.D -> Tool.DECO
        is Sel.T -> if (stairs.firstOrNull { it.id == s.id }?.kind?.entry == true) Tool.ENTRY else Tool.STAIR
        is Sel.L -> Tool.TEXT
        is Sel.P -> Tool.PEG
        is Sel.X -> Tool.PEG
        is Sel.K -> Tool.SECTION
        is Sel.G -> Tool.DRAW
        is Sel.B -> if (barres.firstOrNull { it.id == s.id }?.kind == BarKind.GARDE_CORPS) Tool.RAIL else Tool.BEAM
    }

    /** Choisit seul cet élément et règle ce qu'il faut pour que son outil le montre (piquet ou axe, genre de dalle, règle du mur). */
    fun selectForTool(s: Sel) {
        multi = listOf(s)
        regleSur = if (s is Sel.W) s.id else 0L
        if (s is Sel.X) pegMode = 1 else if (s is Sel.P) pegMode = 0
        if (s is Sel.S) slabs.firstOrNull { it.id == s.id }?.let { if (it.name == "Dalle") setSlabSub(it.sub) }
    }

    /** minX, minY, maxX, maxY en mètres (plan). */
    fun bounds(): FloatArray {
        val xs = ArrayList<Float>(); val ys = ArrayList<Float>()
        for (w in walls) { xs.add(w.ax); xs.add(w.bx); ys.add(w.ay); ys.add(w.by) }
        for (c in columns) { xs.add(c.x); ys.add(c.y) }
        // les semelles sont enterrées : elles ne changent pas le cadrage du bâtiment (sauf s'il n'y a rien d'autre)
        for (s in slabs) if (s.sub != SlabSub.FONDATION || (walls.isEmpty() && columns.isEmpty())) for (p in s.pts) { xs.add(p.first); ys.add(p.second) }
        for (d in decos) { xs.add(d.x - d.w / 2); xs.add(d.x + d.w / 2); ys.add(d.y - d.d / 2); ys.add(d.y + d.d / 2) }
        for (st in stairs) {
            val g = stairGeo(st); val r = Math.toRadians(st.rot.toDouble()); val cr = cos(r).toFloat(); val sr = sin(r).toFloat()
            for (a in listOf(-1f, 1f)) for (b in listOf(-1f, 1f)) {
                val u = a * g.hu; val v = b * g.hv
                xs.add(st.x + u * cr - v * sr); ys.add(st.y + u * sr + v * cr)
            }
        }
        for (d in drawings) for (q in dessinPts(d)) { xs.add(q.first); ys.add(q.second) }
        for (b in barres) { xs.add(b.ax); xs.add(b.bx); ys.add(b.ay); ys.add(b.by) }
        for (r in regles) {
            val g = regleGeo(r.x1, r.y1, r.x2, r.y2, r.off)
            xs.add(r.x1); xs.add(r.x2); ys.add(r.y1); ys.add(r.y2); xs.add(g[0]); xs.add(g[2]); ys.add(g[1]); ys.add(g[3])
        }
        if (xs.isEmpty() && axes.isEmpty() && coupes.isEmpty()) return floatArrayOf(0f, 0f, 10f, 8f)
        if (axes.isEmpty() && coupes.isNotEmpty()) {
            // les traits de coupe dépassent le bâtiment et portent leurs bulles : on leur garde de la place
            for (k in coupes) { xs.add(k.x1); xs.add(k.x2); ys.add(k.y1); ys.add(k.y2) }
            return floatArrayOf(xs.min() - 0.9f, ys.min() - 0.9f, xs.max() + 0.9f, ys.max() + 0.9f)
        }
        if (axes.isNotEmpty()) {
            // les bulles et les cotes des axes se posent autour du bâtiment : on leur garde de la place
            for (a in axes) { xs.add(a.x1); xs.add(a.x2); ys.add(a.y1); ys.add(a.y2) }
            for (k in coupes) { xs.add(k.x1); xs.add(k.x2); ys.add(k.y1); ys.add(k.y2) }
            return floatArrayOf(xs.min() - 1.5f, ys.min() - 1.5f, xs.max() + 1.2f, ys.max() + 1.2f)
        }
        return floatArrayOf(xs.min(), ys.min(), xs.max(), ys.max())
    }
}
