package dev.whatsleft.app.people

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import dev.whatsleft.model.Features
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** How somebody feels. It moves the brows and the mouth, and opens the eyes. */
enum class Mood(val brow: Float, val inner: Float, val open: Float, val mouth: Float) {
    CALM(0f, -1f, 1f, 9f), WARY(3f, 5f, 0.88f, -2f), AFRAID(-4f, -8f, 1.18f, -5f),

    /** Not awake, with the eyes shut. */
    OUT(0f, -3f, 0f, -3f),
}

/** Which way somebody looks. Left is the mirror image of right. [turn] counts from 0, straight at you or away, to 2 for the side. */
internal enum class Facing(val turn: Int, val away: Boolean) { TOWARD(0, false), HALF_TOWARD(1, false), SIDE(2, false), HALF_AWAY(1, true), AWAY(0, true) }

/** The dead have the same faces, but for the color of the skin, the eyes and the mouth. */
private val ROT = Skin(rgb(0xA6AA8C), rgb(0x696F55), rgb(0x5E2A22))
private val DUSTY = Shades(rgb(0x4A463A), rgb(0x6B6653))
private val EYEBALL = rgb(0xE6E4CC)
internal val BLOOD = rgb(0x7D1E14)

/**
 * A head, about 160 wide around 180, 160. Eyes, brows, nose and mouth sit on a round head, and one angle moves them. [screams] opens the mouth
 * of one of the dead as far as it goes.
 */
internal class Face(private val pen: Pen, features: Features, private val facing: Facing, private val mood: Mood, private val dead: Boolean, private val screams: Boolean = false, /** Under a helmet. */ private val bare: Boolean = false) {
    private val p = if (dead) features.copy(extra = 0, age = max(1, features.age)) else features
    private val turn = facing.turn
    private val woman = p.woman
    private val hair = if (bare) Hair.SHAVED else Hair.entries[p.hair]
    private val extra = Extra.entries[p.extra]
    private val beard = Beard.entries[p.beard]
    private val skin = if (dead) ROT else SKINS[p.skin]
    private val hairColor = if (dead) DUSTY else HAIR_COLORS[p.hairColor]
    private val scarf = COATS[p.coat].second

    // Jaw, neck, brows, eyes, nose and lips are a little different for a woman and for a man.
    private val cheek: Float
    private val jaw: Float
    private val low: Float
    private val chin: Float

    init {
        val head = HEADS[p.head]
        cheek = head.cheek - if (woman) 1.5f else 0f
        jaw = head.jaw + if (woman) -max(0f, (head.jaw - 41) * 0.6f) else 3f
        low = head.low + if (woman) -8 else 3
        chin = head.chin * if (woman) 0.92f else 1.12f
    }

    private val stretch = cheek / 52
    private val left = 180 - cheek
    private val right = 180 + cheek
    private val profile = turn == 2 && !facing.away

    private val outline = pathOf(
        when {
            profile -> "M$left 146C$left 186 160 214 ${196 - chin} ${low - 5}Q196 ${low + 6} ${196 + chin * 0.7f} ${low - 4}C${right - 6} ${low - 14} ${right - 3} 200 $right 150C${right + 3} 64 ${left - 3} 64 $left 146Z"
            turn > 0 && !facing.away ->
                "M$left 146C${left - 1} 184 ${181 - jaw} 214 ${185 - chin} ${low - 4}Q185 ${low + 7} ${185 + chin} ${low - 4}C${185 + jaw} 214 ${right + 1} 184 $right 146C${right + 3} 64 ${left - 3} 64 $left 146Z"
            else -> "M$left 146C${left - 1} 184 ${177 - jaw} 214 ${180 - chin} ${low - 4}Q180 ${low + 7} ${180 + chin} ${low - 4}C${183 + jaw} 214 ${right + 1} 184 $right 146C${right + 3} 64 ${left - 3} 64 $left 146Z"
        },
    )
    private val whole = if (profile) outline and ovalPath(166f, 130f, cheek, 62f) else outline
    private val style = Hairstyle(hair, hairColor.base, hairColor.second, scarf) { whole }

    fun draw() = with(pen) { if (facing.away) behind() else ahead() }

    /** The hair is drawn for one width of the head. */
    private fun Pen.fitted(part: Part?) = part?.let { moved(180 - 180 * stretch, wide = stretch) { it() } }

    private fun Pen.ears() {
        oval(left - 1, 174f, 9f, 14f, skin.light)
        oval(right + 1, 174f, 9f, 14f, skin.dark)
    }

    private fun Pen.behind() {
        val cloth = when (hair) {
            Hair.BEANIE, Hair.HEADSCARF -> scarf
            Hair.BALD -> skin.light
            Hair.SHAVED -> skin.dark
            else -> hairColor.base
        }
        val half = turn > 0
        shape("M160 214L160 ${low + 34}L200 ${low + 34}L200 214Z", skin.dark)
        if (style.ears && !half) ears()
        shape(outline, skin.light)
        if (half) shape("M${right - 1} 176q9 10 0 16", skin.light)
        val narrow = if (half) 0.86f else 1f
        moved((left - 3) * (1 - narrow), wide = narrow) {
            shape(
                "M${left - 3} 150C${left - 7} 92 ${left + 14} 59 180 59C${right - 14} 59 ${right + 7} 92 ${right + 3} 150C${right + 2} 200 ${174 + jaw} 222 180 224C${186 - jaw} 222 ${left - 2} 200 ${left - 3} 150Z",
                cloth,
            )
        }
        if (style.ears && half) oval(180 + cheek * 0.62f, 176f, 8f, 13f, skin.light)
        if (half) moved(-7f) { fitted(style.ahead.behind) } else fitted(style.ahead.behind)
        style.curlsBehind?.let { moved(if (half) -8f else 0f) { it() } }
        if (hair == Hair.BEANIE) (right + if (half) 0 else 8).let { shape("M${left - 8} 116Q180 134 $it 116L$it 138Q180 158 ${left - 8} 138Z", scarf) }
    }

    private fun Pen.ahead() {
        val view = when (turn) {
            0 -> style.ahead
            1 -> style.half
            else -> style.profile(low)
        }
        fitted(view.behind)
        val neck = if (woman) 5 else -3
        shape("M${160 + neck} 224L${160 + neck} ${low + 34}L${200 - neck} ${low + 34}L${200 - neck} 224Z", skin.dark)
        if (style.ears && turn == 0) ears()
        if (profile) oval(166f, 130f, cheek, 62f, skin.light)
        shape(outline, skin.light)
        if (profile) oval(166f, 130f, cheek - 2, 60f, skin.light, line = 0f)
        inside(whole) {
            tint("M250 90V280H176C204 232 214 196 208 158C204 130 210 112 218 96Z", skin.dark, 0.6f)
            onTheHead(148f) { oval(148f, 190f, 12f, 6f, skin.lips, line = 0f, alpha = 0.22f) }
            if (!profile) onTheHead(180f) { wrinkles() }
            if (beard == Beard.STUBBLE) stubble()
        }
        nose()
        when (beard) {
            Beard.NONE, Beard.STUBBLE -> {}
            Beard.MUSTACHE -> onTheLips { shape("M180 206Q166 200 154 214Q168 216 180 212Q192 216 206 214Q194 200 180 206Z", beardColor) }
            Beard.GOATEE -> onTheLips {
                shape("M164 208Q180 200 196 208L198 224Q196 ${low + 10} 180 ${low + 12}Q164 ${low + 10} 162 224Z M170 214Q180 209 190 214L189 224Q180 228 171 224Z", beardColor, holes = true)
            }
            Beard.SHORT, Beard.FULL -> fullBeard()
        }
        onTheLips { if (dead) deadMouth() else mouth() }
        if (dead) inside(whole) { bitten() }
        for (side in listOf(-1, 1)) onTheHead(180 + side * 26 * sqrt(stretch)) {
            if (dead) deadEye(side) else eye(side)
            brow(side)
        }
        extras()
        if (turn > 0) {
            if (style.thin) inside(whole) { fitted(view.side) } else fitted(view.side)
            fitted(view.top)
            if (style.ears) {
                oval(if (turn == 1) 180 - cheek * 0.78f else 169f, 175f, 9f, 14f, skin.light)
                if (extra == Extra.EARRING) earring(if (turn == 1) 180 - cheek * 0.8f else 168f)
            }
        }
        if (hair == Hair.SHAVED) view.front?.invoke(this) else fitted(view.front)
    }

    /** Goes around with the head, and gets narrower toward its edge. [at] is where the middle of it is from the front. */
    private fun Pen.onTheHead(at: Float, draw: Part) {
        if (turn == 0) return draw()
        val round = cheek * 0.97f
        val from = asin(((at - 180) / round).coerceIn(-1f, 1f))
        val angle = from + (if (turn == 1) 32 else 80) * PI.toFloat() / 180
        if (cos(angle) < 0.15f) return
        val narrow = min(1.08f, cos(angle) / cos(from))
        moved(180 + round * sin(angle) - at * narrow, wide = narrow, draw = draw)
    }

    private fun Pen.onTheLips(draw: Part) = when (turn) {
        0 -> draw()
        1 -> onTheHead(180f, draw)
        else -> inside(pathOf("M60 150H${170 + cheek}V310H60Z")) { moved(right - 14 - 180 * 0.6f, wide = 0.6f, draw = draw) }
    }

    private fun Pen.wrinkles() {
        if (p.age > 1) {
            line("M152 122Q180 116 206 122M156 131Q180 126 202 131", skin.dark, 2f, 0.75f)
            line("M160 198Q152 208 152 218M200 198Q208 208 208 218", skin.dark, 2.4f, 0.8f)
        }
        if (p.age > 2) line("M140 206q4 14 14 22M220 206q-4 14 -14 22", skin.dark, 2f, 0.6f)
    }

    private val beardColor = if (p.age > 2) rgb(0xA9A59C) else hairColor.base

    /** Where a point of the lips goes when the head turns. */
    private fun lip(x: Int): Float = min(right - 3, 180 + listOf(0, 24, 34)[turn] + (x - 180) * listOf(1f, 0.85f, 0.5f)[turn])

    private fun Pen.stubble() = tint(
        "M$left 176C$left 200 ${180 - jaw} 222 ${180 - chin} ${low - 3}Q180 ${low + 6} ${180 + chin} ${low - 3}C${180 + jaw} 222 $right 200 $right 176Q${right - 14} 206 ${lip(200)} 206Q${lip(180)} 200 ${lip(160)} 206Q${left + 14} 206 $left 176Z",
        beardColor, 0.34f,
    )

    private fun Pen.fullBeard() {
        val (side, middle) = if (beard == Beard.FULL) low + 22 to low + 40 else low + 4 to low + 14
        shape(
            "M$left 162C${left - 3} 200 ${174 - jaw} 226 ${176 - chin} ${side}Q180 $middle ${184 + chin} ${side}C${186 + jaw} 226 ${right + 3} 200 $right 162Q${right - 8} 200 ${lip(202)} 204Q${lip(180)} 196 ${lip(158)} 204Q${left + 8} 200 $left 162Z" +
                "M${lip(163)} 213Q${lip(180)} 207 ${lip(197)} 213Q${lip(196)} 228 ${lip(180)} 229Q${lip(164)} 228 ${lip(163)} 213Z",
            beardColor, holes = true,
        )
    }

    private fun Pen.nose() {
        if (!profile) return onTheHead(180f) { if (woman) moved(27f, 30f, 0.85f, 0.85f) { line(NOSES[p.nose], skin.dark, 2.8f) } else line(NOSES[p.nose], skin.dark, 2.8f) }
        val (bridge, tip) = if (woman) right + 9 to right + 12 else right + 13 to right + 16
        tint("M${right - 2} 158Q$bridge 184 $tip 193Q${right + 6} 202 ${right - 5} 199Z", skin.light, 1f)
        line("M${right - 1} 156Q$bridge 184 $tip 193Q${right + 6} 202 ${right - 6} 199", INK, 3f)
    }

    private fun Pen.eye(side: Int) {
        val eyes = EYES[p.eyes]
        val x = 180 + side * 26 * sqrt(stretch)
        val y = 167f
        val open = eyes.open * mood.open * if (woman) 1.26f else 0.94f
        val tilt = -eyes.tilt * side
        val inner = x - side * eyes.wide
        val outer = x + side * eyes.wide
        if (mood == Mood.OUT) {
            line("M$inner ${y - 1}Q$x ${y + 9} $outer ${y + tilt - 1}", INK, 3.5f)
            if (woman) for (share in listOf(0.35f, 0.75f)) line("M${x + side * eyes.wide * share} ${y + 4 - share * 3}l${side * 3} 5", INK, 2f)
            return
        }
        val look = if (mood == Mood.WARY) 3 else 0
        tint("M$inner ${y + 1}Q$x ${y - open * 1.5f} $outer ${y + tilt}Q$x ${y + open} $inner ${y + 1}Z", rgb(0xEFE4D2), 1f)
        oval(x + look, y - 1.5f, 6.5f, 6.5f, EYE_COLORS[p.eyeColor], line = 1.5f)
        oval(x + look, y - 1.5f, 3f, 3f, INK, line = 0f)
        oval(x + look - 2.5f, y - 4.5f, 1.7f, 1.7f, rgb(0xFFF3D6), line = 0f)
        line("M$inner ${y + 1}Q$x ${y - open * 1.6f} ${outer + side} ${y + tilt}", INK, if (eyes.hooded) 4.6f else 3.5f)
        // Lashes.
        if (woman) shape(
            "M${x + side * eyes.wide * 0.35f} ${y - open * 0.86f}Q${x + side * eyes.wide * 0.75f} ${y - open * 0.62f} ${outer + side} ${y + tilt}L${outer + side * 6} ${y + tilt - 6}Q${x + side * eyes.wide * 0.85f} ${y - open * 0.85f} ${x + side * eyes.wide * 0.35f} ${y - open * 0.86f}Z",
            INK, line = 1f,
        )
        if (eyes.hooded) line("M${inner + side * 2} ${y - 8}Q$x ${y - open * 2.3f} $outer ${y - 6}", skin.dark, 2f)
        if (p.age > 0) line("M${x - 10} ${y + open * 0.4f + 6}Q$x ${y + open * 0.4f + 10 + p.age} ${x + 10} ${y + open * 0.4f + 5}", skin.dark, 1.2f + p.age * 0.4f, 0.7f)
        if (p.age > 1) line("M${outer + side * 3} ${y - 2}l${side * 8} -4M${outer + side * 3} ${y + 3}l${side * 8} 2", skin.dark, 1.7f, 0.8f)
    }

    /** What they ate, and what they lie in. The eyes stay free, because they say where it looks. */
    private fun Pen.bitten() {
        onTheLips {
            tint("M150 208Q164 198 180 206Q198 196 210 210Q216 232 200 240L197 258L190 241Q180 250 172 242L168 262L162 240Q146 232 150 208Z", BLOOD, 0.72f)
        }
        val side = if (p.hair % 2 == 0) 1 else -1
        onTheHead(180f + side * 34) {
            tint("M${180 + side * 34} 118q14 2 12 16q-2 10 -8 8l-2 20l-5 -19q-12 -4 -8 -18q3 -8 11 -7z", BLOOD, 0.8f)
            tint("M${180 - side * 46} 180q12 -5 16 6q-2 12 -12 9q-10 -3 -4 -15z", rgb(0x2E2216), 0.45f)
        }
    }

    private fun Pen.deadEye(side: Int) {
        val x = 180 + side * 26 * sqrt(stretch)
        oval(x, 168f, 19f, 14f, rgb(0x3C4030), line = 0f, alpha = 0.75f)
        oval(x, 167f, 12f, 8f + side, EYEBALL)
        oval(x + side * 2, 168f, 3.2f, 3.2f, rgb(0x8A2A1E), line = 0f)
    }

    private fun Pen.brow(side: Int) {
        val brows = BROWS[p.brows]
        val x = 180 + side * 27 * sqrt(stretch)
        val y = 147 + (if (dead) 2f else mood.brow) - if (woman) 4f else -1.5f
        val inner = if (dead) -3f else mood.inner
        val arch = (if (woman) min(-3f, brows.arch) else brows.arch) * 0.6f + if (mood == Mood.AFRAID && !dead) 2 else 0
        val color = if (p.age == 3) rgb(0x8E8A82) else if (hair == Hair.BALD || hair == Hair.HEADSCARF || p.hairColor == BLOND || p.hairColor == WHITE) skin.dark else hairColor.base
        line("M${x - side * 16} ${y + inner * 0.6f + 1}Q$x ${y - 7 + arch} ${x + side * 17} ${y + 1 + if (inner < -4) 7 else 0}", color, if (woman) min(5f, brows.thick * 0.7f) else max(5f, brows.thick * 1.15f))
    }

    private fun Pen.mouth() {
        val mouth = MOUTHS[p.mouth]
        val y = 218f
        val wide = mouth.wide * if (woman) 0.9f else 1f
        val curve = mood.mouth
        val corner = y - if (curve > 0) 3 else 0
        val other = y - (if (curve > 0) 4 else 0) + if (mood == Mood.WARY) 1.5f else 0f
        if (woman) {
            val (side, up, down) = Triple(y + curve * 0.3f - 0.5f, y - 7, y + 10 + mouth.full * 0.8f)
            shape(
                "M${180 - wide * 0.86f} ${side}Q${180 - wide * 0.35f} $up 180 ${y - 4}Q${180 + wide * 0.35f} $up ${180 + wide * 0.86f} ${side}Q${180 + wide * 0.5f} $down 180 ${down + 1}Q${180 - wide * 0.5f} $down ${180 - wide * 0.86f} ${side}Z",
                skin.lips, line = 1.5f, alpha = 0.9f, edge = skin.lips,
            )
        }
        line("M${180 - wide} ${corner}Q180 ${y + curve} ${180 + wide} $other", if (woman) skin.dark else skin.lips, if (woman) 2.4f else 3.4f)
        if (woman) return
        if (mouth.full > 0) {
            val (from, to) = 180 - wide * 0.7f to 180 + wide * 0.7f
            tint("M$from ${y + curve * 0.4f + 3}Q180 ${y + curve * 0.6f + 6 + mouth.full * 1.3f} $to ${y + curve * 0.4f + 3}Q180 ${y + curve * 0.6f + 4} $from ${y + curve * 0.4f + 3}Z", skin.lips, 0.55f)
        } else {
            line("M172 ${y + 11}Q180 ${y + 14} 188 ${y + 11}", skin.dark, 2f)
        }
    }

    private fun Pen.deadMouth() {
        val y = 218
        if (screams) {
            shape("M158 ${y - 12}Q180 ${y - 24} 202 ${y - 12}Q210 ${y + 22} 181 ${y + 30}Q150 ${y + 22} 158 ${y - 12}Z", rgb(0x240A08))
            shape("M164 ${y - 14}l3 7 5 -8 4 8 4 -9 5 9 4 -8 5 8 3 -7", rgb(0xD9D2B0), line = 1.5f)
            tint("M166 ${y + 20}Q180 ${y + 4} 194 ${y + 20}Q181 ${y + 28} 166 ${y + 20}Z", rgb(0x8E3A30), 1f)
            return
        }
        shape("M158 ${y - 3}Q180 ${y - 10} 201 ${y - 1}Q203 ${y + 14} 181 ${y + 17}Q160 ${y + 15} 158 ${y - 3}Z", rgb(0x3A1512))
        shape("M165 ${y - 4}l3 6 4 -7 4 7 4 -8 4 8 5 -7 3 6", rgb(0xD9D2B0), line = 1.5f)
        line("M186 ${y + 14}q3 12 -1 24M168 ${y + 13}q-3 8 0 14", BLOOD, 5f)
        shape("M205 126q12 8 9 24l-8 -4q1 -10 -5 -14z", BLOOD)
    }

    private fun Pen.earring(x: Float) = line("M${x - 5} 192a5 5 0 1 1 10 0a5 5 0 1 1 -10 0", rgb(0xD9A93C), 3f)

    private fun Pen.lens(x: Float, wide: Float) {
        val frame = "M${x + 13} 150H${x + wide - 13}Q${x + wide} 150 ${x + wide} 163V170Q${x + wide} 183 ${x + wide - 13} 183H${x + 13}Q$x 183 $x 170V163Q$x 150 ${x + 13} 150Z"
        tint(frame, rgb(0xCFE0E6), 0.2f)
        line(frame, INK, 3.4f)
    }

    private fun Pen.extras() {
        when (extra) {
            Extra.NOTHING -> {}
            Extra.EARRING -> if (turn == 0 && style.ears) earring(left - 4)
            Extra.DIRT -> if (turn == 0) line("M141 198l7 6M148 196l5 5M206 200l10 -5M209 206l8 -3M168 118l12 -3M172 124l9 -2", rgb(0x4E382C), 2.5f, 0.6f)
            Extra.FRECKLES -> onTheHead(180f) { for ((x, y) in FRECKLES) oval(x, y, 1.9f, 1.9f, skin.dark, line = 0f, alpha = 0.8f) }
            Extra.SCAR -> onTheHead(204f) {
                line("M208 140L200 196", skin.lips, 4f)
                line("M201 150l9 3M199 164l9 3M197 180l9 3", skin.lips, 2.2f)
            }
            Extra.PLASTER -> onTheHead(150f) {
                turned(-18f, 150f, 196f) {
                    shape("M140 189H160Q164 189 164 193V197Q164 201 160 201H140Q136 201 136 197V193Q136 189 140 189Z", rgb(0xE9D3B0), line = 2f)
                    line("M146 189v12M154 189v12", rgb(0xB79A70), 1.5f)
                }
            }
            Extra.GLASSES -> if (turn == 0) {
                lens(133f, 41f)
                lens(186f, 41f)
                line("M174 164q6 -5 12 0M133 162l${45 - cheek} -4M227 162l${cheek - 45} -4", INK, 3.4f)
            } else {
                for (x in listOf(154f, 206f)) onTheHead(x) { lens(x - 20, 40f) }
                line(if (turn == 2) "M198 164L176 166" else "M174 163L148 166", INK, 3.4f)
            }
        }
    }

    private companion object {
        const val BLOND = 4
        const val WHITE = 7
        val FRECKLES = listOf(146f to 186f, 154f to 190f, 150f to 196f, 162f to 187f, 200f to 187f, 208f to 190f, 214f to 186f, 205f to 196f)
    }
}

/** Only the face, straight on, as large as it fits. */
internal fun DrawScope.portrait(figure: Figure, side: Float = size.minDimension, dead: Boolean = false) {
    val scale = side / 190f
    withTransform({
        translate(side / 2 - 180 * scale, side / 2 - 150 * scale)
        scale(scale, scale, Offset.Zero)
    }) { Face(Pen(this, 3f), figure.features, Facing.TOWARD, figure.mood, dead).draw() }
}
