package dev.whatsleft.app.people

import androidx.compose.ui.graphics.Color
import kotlin.math.abs

private val ROTTEN = rgb(0xA3AC86)
private val PALE = rgb(0xB4BBA2)
private val SOLES = rgb(0x2E2925)
private val LEATHER = rgb(0x8A6238)
private val STRAPS = rgb(0x5E4025)
private val NIGHT = rgb(0x0D1018)
private val EARTH = rgb(0x2E2216)

/** A small body with a head on it, from the side that [Stance.facing] says. It is 100 wide and 150 high, with the feet at 50, 142. */
internal class Body(private val pen: Pen, private val figure: Figure, private val stance: Stance) {
    private val kind = figure.kind
    private val dead = kind != null
    private val number = figure.number
    private val p = if (kind == Kind.SCREAMER) figure.features.copy(woman = true, hair = Hair.LONG.ordinal) else figure.features
    private val woman = p.woman && kind != Kind.RIOT
    private val step = stance.step
    private val away = stance.facing.away

    /** It is drawn over everything else, also over long hair. */
    private var held: Part? = null

    private val coat: Color
    private val scarf: Color
    private val trousers: Color
    private val skin = if (kind == Kind.SCREAMER || kind == Kind.SLEEPER) PALE else if (dead) ROTTEN else SKINS[p.skin].light
    private val hands = if (Wear.GLOVES in figure.wears) rgb(0xC9A24B) else if (kind == Kind.RIOT) rgb(0x1C2027) else skin
    private val shoes = if (Wear.RUNNING_SHOES in figure.wears || kind == Kind.RUNNER) rgb(0xD8573A) else SOLES

    init {
        val shades = COATS[p.coat]
        coat = when {
            kind == Kind.RUNNER -> rgb(0xDAD6C8)
            kind == Kind.SCREAMER -> rgb(0xD2C9B2)
            kind == Kind.RIOT -> rgb(0x343C48)
            kind == Kind.BLOATER -> rgb(0x9DA873)
            dead -> shades.base.shaded(0.74f)
            Wear.LEATHER_JACKET in figure.wears -> rgb(0x6E4528)
            else -> shades.base
        }
        scarf = if (kind == Kind.RIOT) rgb(0x20252D) else if (dead) shades.second.shaded(0.62f) else shades.second
        val cloth = listOf(0x3B4250, 0x4A4036, 0x54503F, 0x39424A)[p.coat % 4]
        trousers = if (kind == Kind.RUNNER) skin else if (kind == Kind.RIOT) rgb(0x262C35) else rgb(cloth)
    }

    /** How much wider than most. */
    private val wide = (if (woman) -3f else 2f) + listOf(0, 2, 3, -1, -1, 4)[p.head] * (if (woman) 0.4f else 1f) - (if (dead) 1 else 0) + if (kind == Kind.RIOT) 3 else 0

    fun draw() = with(pen) {
        when {
            kind == Kind.CRAWLER -> crawling()
            // Bent forward, and thin.
            kind == Kind.RUNNER -> turned(listOf(0f, 7f, 15f)[stance.facing.turn], 50f, 142f) { moved(50 * 0.12f, wide = 0.88f) { standing() } }
            else -> standing()
        }
    }

    private fun Pen.standing() {
        when (stance.facing) {
            Facing.TOWARD, Facing.AWAY -> straight()
            Facing.SIDE -> fromTheSide()
            Facing.HALF_TOWARD, Facing.HALF_AWAY -> halfTurned()
        }
        held?.invoke(this)
    }

    // ---- Toward you and away

    private fun Pen.straight() {
        leg(42f, step)
        leg(58f, -step)
        if (away) {
            arms()
            torso()
            collar()
            if (figure.pack) {
                shape("M33 74Q50 68 67 74L69 104Q50 109 31 104Z", LEATHER)
                line("M35 84Q50 90 65 84", INK, 2f)
            }
            head()
        } else {
            torso()
            if (figure.pack) line("M36 72L38 98M64 72L62 98", STRAPS, 5f)
            arms()
            collar()
            head()
        }
        if (kind == Kind.SCREAMER) for (side in listOf(-1, 1)) (50 + side * 27).let { x -> hand("M$x 78Q${50 + side * 46} 74 ${50 + side * 27} 50", 50f + side * 27, 48f, 7f) }
        if (kind == Kind.RIOT) shield(if (away) 6f else 64f)
    }

    private fun Pen.leg(x: Float, up: Int) {
        val y = 140f - up.coerceAtLeast(0) * 7
        shape("M${x - 6} 104L${x - 6} ${y - 7}Q${x - 6} $y ${x + 1} ${y}L${x + 6} ${y}L${x + 6} 104Z", trousers)
        shape("M${x - 8} ${y - 6}h15q2 8 -1 8h-14q-3 -4 0 -8z", shoes)
        tint("M${x - 6} ${y - 14}q6 -4 12 1v7h-12z", EARTH, if (dead) 0.7f else 0.4f)
        // The knee is through.
        if (dead && kind != Kind.RIOT && (number + x.toInt()) % 2 == 0) shape("M${x - 4} 116l7 -2l1 8l-5 2z", skin, line = 1.3f)
    }

    /** From the shoulder to a hand. */
    private fun Pen.hand(path: String, x: Float, y: Float, width: Float = 8f) {
        limb(path, skin, width)
        oval(x, y, 4.6f, 4.6f, hands)
    }

    private fun Pen.arms() {
        when {
            kind == Kind.SCREAMER || kind == Kind.SLEEPER -> {}
            !dead -> for (side in listOf(-1, 1)) {
                val x = 50 + side * (26 + wide)
                val swing = -side * step * 4f
                val lift = if (stance.busy) 10 else 0
                val to = x + side * (if (stance.busy) 3 else 1)
                limb("M$x 78Q${x + side * 5} 92 $to ${101 + swing - lift}", coat, 8.5f)
                oval(to, 105 + swing - lift, 4.3f, 4.3f, hands)
                // The right hand is the one that holds it.
                if (side == (if (away) 1 else -1)) tool(to, 105 + swing - lift, if (stance.busy) side * 12f else side * 24f)
            }
            // One of them is gone.
            number % 3 == 1 && kind != Kind.RIOT -> {
                limb("M${22 - wide} 80Q12 86 13 99", skin, 8f)
                line("M${24 - wide} 77Q17 80 16 86", coat, 10f)
                shape("M${72 + wide} 74l8 2 -3 5 4 4 -10 2z", BLOOD)
            }
            else -> for ((index, side) in listOf(-1, 1).withIndex()) {
                val x = 50 + side * (28 + wide)
                limb("M$x 78Q${x + side * 6} 90 ${x - side * (6 - index * 5)} ${102 - index * 8}", if (kind == Kind.RIOT) coat else skin, 8f)
                line("M$x 77Q${x + side * 4} 82 ${x + side * 3} 87", coat, 10f)
            }
        }
    }

    private fun Pen.torso() {
        when (kind) {
            Kind.SLEEPER -> return blanket()
            Kind.SCREAMER -> return gown()
            Kind.BLOATER -> return belly()
            else -> {}
        }
        val shape = if (woman) {
            "M${30 - wide} 74Q50 66 ${70 + wide} 74Q${71 + wide} 84 ${65 + wide} 92Q${70 + wide} 102 ${76 + wide} 116Q50 123 ${24 - wide} 116Q${30 - wide} 102 ${35 - wide} 92Q${29 - wide} 84 ${30 - wide} 74Z"
        } else {
            "M${28 - wide} 74Q50 66 ${72 + wide} 74L${70 + wide} 110Q50 115 ${30 - wide} 110Z"
        }
        val cloth = pathOf(shape)
        shape(cloth, coat)
        inside(cloth) {
            tint("M56 66H90V124H57Q60 96 56 66Z", NIGHT, 0.26f)
            if (!away) line("M50 78V116", coat.shaded(0.62f), 2f)
            if (woman && !away) line("M${35 - wide} 92Q50 97 ${65 + wide} 92", coat.shaded(0.55f), 4.5f)
            worn(50f)
            years()
        }
        shape(cloth, Color.Transparent)
        if (dead && kind != Kind.RIOT) rags()
        if (kind == Kind.RIOT) for (side in listOf(-1, 1)) oval(50f + side * 26, 77f, 9f, 6.5f, rgb(0x56616F))
    }

    /** Nobody has washed anything for a long time. It stays below the colors by which somebody is known. */
    private fun Pen.years() {
        if (kind == Kind.RIOT) tint("M26 100Q40 94 52 104T80 98V126H20V100Z", EARTH, 0.4f) else tint("M18 107Q34 101 46 108T82 103V126H18Z", EARTH, if (dead) 0.75f else 0.42f)
        if (dead) {
            // Each of them bled somewhere else.
            val (x, y) = listOf(36f to 80f, 58f to 84f, 46f to 76f, 64f to 96f)[number % 4]
            tint("M${x - 9} ${y}q6 -9 14 -4q9 2 6 11q-2 8 -8 7l-1 14l-3 -12q-9 0 -8 -16z", BLOOD, 0.88f)
            tint("M${94 - x} 98q7 -4 9 2q0 7 -6 6q-6 -1 -3 -8z", BLOOD, 0.8f)
            tint("M${30 + number % 3 * 9} 72q8 3 7 12q-7 2 -7 -12z", EARTH, 0.6f)
            return
        }
        // A patch that somebody sewed on, and a seam.
        if (Wear.LEATHER_JACKET !in figure.wears && figure.wears.size < 2) {
            val x = if (p.coat % 2 == 0) 34f else 58f
            shape("M$x 96l9 -1l1 9l-9 1z", coat.shaded(0.78f), line = 0.9f)
            line("M${x + 2} 98v5M${x + 7} 97v5", coat.shaded(1.3f), 0.8f)
        }
        tint("M62 78q7 -2 8 5q-4 5 -8 1z", EARTH, 0.4f)
        if (figure.stained > 0) tint("M36 82q7 -6 11 0q2 7 -4 8l-1 7l-2 -7q-6 -1 -4 -8z", BLOOD, 0.85f)
        if (figure.stained > 1) tint("M54 88q8 -4 12 3q1 9 -6 9l-2 9l-2 -9q-7 -3 -2 -12z", BLOOD, 0.85f)
    }

    private fun Pen.rags() {
        // The hem hangs in shreds.
        for ((index, x) in listOf(31f, 42f, 55f, 65f).withIndex()) if ((number + index) % 3 != 0) shape("M$x 109l8 -1l-2 ${10 + (number + index) % 3 * 3}l-3 -5l-2 4z", coat.shaded(0.8f), line = 1.4f)
        shape("M34 110l4 -7 5 6 6 -8 5 8 6 -6 4 6", trousers)
        tint("M38 86q8 -5 11 3q-3 9 -10 6z", BLOOD, 0.9f)
        line("M60 92l7 3M59 97l8 2", BLOOD, 2.5f)
    }

    /** What is worn over the coat, or what a runner and a policeman still wear. [x] is the middle of it. */
    private fun Pen.worn(x: Float) {
        when {
            Wear.POLICE_VEST in figure.wears -> {
                shape("M${x - 21} 66H${x + 21}V106H${x - 21}Z", rgb(0x23272F))
                shape("M${x - 13} 80H${x + 13}V88H${x - 13}Z", rgb(0xF1EBDD), line = 1.2f)
                line("M${x - 21} 97H${x + 21}", rgb(0x4A5464), 3f)
            }
            Wear.COMBAT_VEST in figure.wears -> {
                shape("M${x - 21} 66H${x + 21}V108H${x - 21}Z", rgb(0x4F5A3C))
                for (pocket in listOf(-17f, -5f, 7f)) shape("M${x + pocket} 91h10v12h-10Z", rgb(0x6B7850), line = 1.6f)
                line("M${x - 12} 66V88M${x + 12} 66V88", rgb(0x343C26), 4f)
            }
            Wear.BOARDS in figure.wears -> {
                for (y in listOf(76, 87, 98)) shape("M${x - 26} ${y}L${x + 26} ${y - 2}V${y + 8}L${x - 26} ${y + 10}Z", rgb(0xC49A66))
                line("M${x - 13} 74V110M${x + 13} 74V110", rgb(0x8E8F92), 2.6f)
            }
            Wear.LEATHER_JACKET in figure.wears -> line("M${x - 14} 70L${x - 2} 84V114M${x + 14} 70L${x + 2} 84", rgb(0xB58A5E), 2.4f)
            kind == Kind.RUNNER -> {
                shape("M${x - 13} 83H${x + 13}V101H${x - 13}Z", rgb(0xF4F0E2), line = 1.4f)
                line("M${x - 6} 87V97M${x + 1} 87H${x + 7}L${x + 2} 97", rgb(0xB23A26), 2.8f)
            }
            kind == Kind.RIOT -> {
                shape("M${x - 16} 80H${x + 16}V106H${x - 16}Z", rgb(0x4A5464))
                line("M${x - 16} 93H${x + 16}", INK, 2f)
            }
        }
    }

    /** The one it slept under still hangs on it. */
    private fun Pen.blanket() {
        val cloth = pathOf("M27 73Q50 62 73 73Q93 100 90 127Q80 121 70 131Q60 124 50 132Q40 124 30 131Q20 121 10 127Q7 100 27 73Z")
        shape(cloth, rgb(0xBDB7A3))
        inside(cloth) {
            for ((x, y) in listOf(16 to 90, 42 to 104, 66 to 88)) tint("M$x ${y}h17v17h-17z", rgb(0x7E95A3), 0.8f)
            line("M33 70V132M50 70V132M67 70V132M8 90H92M8 107H92", rgb(0x8D8876), 1.8f)
            tint("M58 60H96V134H60Q64 96 58 60Z", NIGHT, 0.22f)
        }
        shape(cloth, Color.Transparent)
    }

    /** What she wore in bed, down to the ground. */
    private fun Pen.gown() {
        val cloth = pathOf("M33 73Q50 66 67 73L66 92L79 132Q50 139 21 132L34 92Z")
        shape(cloth, coat)
        inside(cloth) {
            tint("M55 60H90V140H58Q60 96 55 60Z", NIGHT, 0.2f)
            tint("M44 78q8 -3 12 4q2 14 -5 26q-9 -8 -7 -30z", BLOOD, 0.75f)
            line("M42 98L36 132M58 98L64 134", coat.shaded(0.7f), 2f)
        }
        shape(cloth, Color.Transparent)
    }

    /** Stretched, and full of boils. */
    private fun Pen.belly() {
        val round = ovalPath(50f, 95f, 42f, 31f)
        shape(round, coat)
        inside(round) {
            tint("M4 60H96V84Q50 64 4 84Z", COATS[p.coat].base.shaded(0.74f), 1f)
            tint("M62 60H96V130H54Q76 98 62 60Z", NIGHT, 0.22f)
            if (!away) oval(46f, 102f, 26f, 18f, rgb(0xBFC48A), line = 0f)
        }
        shape(round, Color.Transparent)
        for ((x, y, size) in listOf(Triple(26f, 92f, 5f), Triple(38f, 111f, 4f), Triple(66f, 104f, 5.5f), Triple(56f, 89f, 3.6f), Triple(76f, 90f, 4f))) {
            oval(x, y, size, size, rgb(0xC9784A), line = 1.4f)
            oval(x - 0.6f, y - 0.6f, size * 0.42f, size * 0.42f, rgb(0xF4DFA8), line = 0f)
        }
    }

    /** What is left of one, held in front. */
    private fun Pen.shield(x: Float) {
        shape("M$x 70Q${x + 15} 64 ${x + 30} 70V122Q${x + 15} 128 $x 122Z", rgb(0x9FB6C9), alpha = 0.92f)
        shape("M${x + 5} 78H${x + 25}V86H${x + 5}Z", rgb(0x20252D), line = 0f)
        line("M${x + 21} 92L${x + 12} 104L${x + 18} 108L${x + 9} 119", rgb(0xE4EEF4), 2f)
    }

    private fun Pen.collar() {
        if (kind == Kind.SCREAMER || kind == Kind.RUNNER) return
        shape("M34 73Q50 86 66 73L68 79Q50 93 32 79Z", scarf)
    }

    // ---- From the side: the legs swing, one arm is in front, and the pack is behind

    private fun Pen.fromTheSide() {
        sideArm(-step, far = true)
        sideLeg(-step, far = true)
        sideLeg(step, far = false)
        moved(17.5f, wide = 0.65f) { torso() }
        moved(16f, wide = 0.68f) { collar() }
        if (figure.pack) {
            shape("M20 78Q20 71 30 72L36 74L35 106L26 107Q18 106 19 96Z", LEATHER)
            line("M37 74Q50 82 44 98", STRAPS, 4f)
        }
        sideArm(step, far = false)
        head()
        if (kind == Kind.SCREAMER) hand("M50 80Q74 82 70 54", 70f, 52f, 7f)
        if (kind == Kind.RIOT) moved(46f, wide = 0.55f) { shield(52f) }
    }

    private fun Pen.sideLeg(swing: Int, far: Boolean) = turned(-swing * 24f, 50f, 104f) {
        shape("M43 102L44 134Q44 140 50 140L56 140L57 102Z", if (far) trousers.shaded(0.7f) else trousers)
        shape("M42 134h15q8 2 7 8h-22z", shoes)
    }

    private fun Pen.sideArm(swing: Int, far: Boolean) {
        if (kind == Kind.SCREAMER || kind == Kind.SLEEPER) return
        if (dead) {
            val y = if (far) 82 else 86
            val to = if (far) 80 else 86 - number % 3 * 4
            limb("M50 78Q64 $y $to ${y + if (far) -2 else 3}", if (kind == Kind.RIOT) coat else skin, 8f)
            return line("M50 78L62 ${y - 1}", coat, 10f)
        }
        val x = if (stance.busy) 74f else 52f + swing * 13
        val y = if (stance.busy) 90f else 103f - abs(swing) * 3
        limb(if (stance.busy) "M50 78Q58 94 $x $y" else "M50 78Q${48 + swing * 4} 92 $x $y", if (far) coat.shaded(0.75f) else coat, 8.5f)
        oval(x + 1, y + 2, 4.3f, 4.3f, hands)
        if (!far) tool(x + 1, y + 2, if (stance.busy) 40f else 62f)
    }

    // ---- Half turned: the near shoulder comes forward, the far one goes behind, and the feet point where they go

    private fun Pen.halfTurned() {
        val by = wide * 0.6f
        val build = pathOf(
            if (woman) {
                val (hem, other) = if (away) 113 to 118 else 117 to 114
                "M${33 - by} 75Q50 67 ${66 + by} 74Q${67 + by} 84 ${62 + by} 92Q${67 + by} 102 ${73 + by} ${hem}Q52 124 ${28 - by} ${other}Q${33 - by} 102 ${37 - by} 92Q${32 - by} 84 ${33 - by} 75Z"
            } else {
                val (hem, other) = if (away) 109 to 112 else 112 to 109
                "M${31 - by} 76Q50 67 ${68 + by} 74L${67 + by} ${hem}Q50 117 ${32 - by} ${other}Z"
            },
        )
        val middle = if (away) 45f else 54f
        val body: Part = {
            if (kind == Kind.SLEEPER || kind == Kind.SCREAMER || kind == Kind.BLOATER) moved(50 * 0.08f, wide = 0.92f) { torso() } else {
                shape(build, coat)
                inside(build) {
                    tint(
                        if (away) "M80 66L${59 + by * 0.5f} 69Q${if (woman) 55 else 58} 92 ${61 + by} 124L82 124Z" else "M${20 - by} 68L${41 - by * 0.5f} 70Q${if (woman) 46 else 43} 92 ${38 - by} 124L20 124Z",
                        NIGHT, 0.3f,
                    )
                    if (!away) line("M58 74Q62 94 59 118", coat.shaded(0.58f), 2.4f)
                    if (woman) line("M${30 - by} ${if (away) 95 else 91}Q52 101 ${72 + by} ${if (away) 91 else 95}", coat.shaded(0.55f), 4.5f)
                    if (dead && kind != Kind.RIOT) moved(1f) { rags() }
                    worn(middle)
                    years()
                }
                shape(build, Color.Transparent)
                if (kind == Kind.RIOT) for (x in listOf(29f, 70f)) oval(x, 77f, 8f, 6.5f, rgb(0x56616F))
            }
        }
        if (away) {
            halfArm(far = true, by)
            halfLeg(43f, 137f, -step, far = true)
            halfLeg(57f, 140f, step, far = false)
            body()
            if (kind != Kind.SCREAMER) shape("M34 73Q46 82 64 74L66 79Q46 89 32 79Z", scarf)
            halfPack(by)
            halfArm(far = false, by)
            head()
            if (kind == Kind.SCREAMER) hand("M70 80Q90 74 78 50", 78f, 48f, 7f)
            if (kind == Kind.RIOT) moved(38f, wide = 0.7f) { shield(56f) }
        } else {
            halfPack(by)
            halfArm(far = true, by)
            halfLeg(57f, 136f, -step, far = true)
            halfLeg(44f, 141f, step, far = false)
            body()
            if (figure.pack) line("M43 74Q46 86 41 100M65 75Q68 86 65 98", STRAPS, 4.5f)
            if (kind != Kind.SCREAMER && kind != Kind.RUNNER) shape("M36 74Q56 87 68 73L69 79Q57 93 34 80Z", scarf)
            halfArm(far = false, by)
            head()
            if (kind == Kind.SCREAMER) {
                hand("M32 78Q18 70 36 52", 36f, 50f, 7f)
                hand("M68 78Q92 72 80 52", 80f, 50f, 7f)
            }
            if (kind == Kind.RIOT) moved(24f, wide = 0.8f) { shield(62f) }
        }
    }

    private fun Pen.halfLeg(x: Float, y: Float, swing: Int, far: Boolean) = turned(-swing * 13f, x, 100f) {
        moved(0f, swing * if (away) -1.5f else 1.5f) {
            shape("M${x - 6} 100L${x - 6} ${y - 4}h12L${x + 6} 100Z", if (far) trousers.shaded(0.74f) else trousers)
            shape("M${x - 7} ${y - 6}h12q9 ${if (away) 0 else 3} 9 ${if (away) 6 else 8}h-21z", if (far) shoes.shaded(0.76f) else shoes)
        }
    }

    private fun Pen.halfArm(far: Boolean, by: Float) {
        if (kind == Kind.SCREAMER || kind == Kind.SLEEPER) return
        val right = far != away
        val x = if (right) 66 + by + (if (away) 1 else 0) else 34 - by - (if (away) 1 else 0)
        val swing = if (far) -step else step
        if (dead) {
            if (far && (away || number % 3 == 1)) return
            val (toX, toY) = if (away) 94 to 80 else if (far) 92 to 88 else 70 to 98
            limb("M$x 80Q${(x + toX) / 2} ${toY + if (away) -2 else 2} $toX $toY", if (kind == Kind.RIOT) coat else skin, 8f)
            return line("M$x 79L${x + (toX - x) * 0.36f} ${80 + (toY - 80) * 0.55f}", coat, 10f)
        }
        val toX = if (stance.busy) (if (away) (if (far) 40f else 84f) else if (far) 82f else 56f) else x + (if (away) 3 else -3) + swing * 8 + if (far) (if (away) -2 else 2) else 0
        val toY = if (stance.busy) (if (away) 88f else 96f) else 104f + swing * (if (away) -2 else 2) - if (far) 3 else 0
        limb("M$x 79Q${x + (if (away) 6 else -6) * (if (far) -0.6f else 1f) + swing * 2} 92 $toX ${toY - 2}", if (far) coat.shaded(0.72f) else coat, 8.5f)
        oval(toX, toY + 1, 4.3f, 4.3f, hands)
        if (!far) tool(toX, toY + 1, if (away) (if (stance.busy) 24f else 40f) else if (stance.busy) 20f else -30f)
    }

    private fun Pen.halfPack(by: Float) {
        if (!figure.pack) return
        if (!away) return shape("M${33 - by} 73Q${22 - by} 71 ${21 - by} 82L${22 - by} 101Q${24 - by} 108 ${36 - by} 107Z", LEATHER)
        shape("M${25 - by} 78Q${26 - by} 72 34 72L55 74Q59 75 59 82L58 103Q57 108 50 108L30 106Q${24 - by} 105 ${24 - by} 98Z", LEATHER)
        line("M${25 - by} 86Q42 92 58 87M50 75Q53 91 50 107", INK, 2f)
    }

    // ---- The head, and what is on it

    private fun Pen.head() {
        val scale = 94f / 280
        moved(3f + (if (dead) number % 2 * 4 - 2 else 0) - 40 * scale, -3 + abs(step) * 1.5f - 36 * scale, scale, scale) {
            val drawn: Part = {
                Face(with(3f), p, stance.facing, figure.mood, dead, screams = kind == Kind.SCREAMER, bare = kind == Kind.RIOT).draw()
                onTheHead()
            }
            if (dead) turned(if (number % 2 == 1) 7f else -8f, 180f, 230f, drawn) else drawn()
        }
    }

    private fun Pen.onTheHead() {
        val front = listOf(180f, 206f, 228f)[stance.facing.turn]
        if (Wear.HEADLAMP in figure.wears || kind == Kind.RUNNER) {
            line("M126 122Q180 ${if (away) 132 else 106} 234 122", INK, 17f)
            line("M126 122Q180 ${if (away) 132 else 106} 234 122", if (dead) rgb(0xB23A26) else rgb(0x3E444E), 10f)
        }
        if (Wear.HEADLAMP in figure.wears && !away) {
            oval(front, 114f, 17f, 15f, rgb(0x2A2E36))
            oval(front, 114f, 10f, 9f, rgb(0xFFE9A8))
        }
        if (kind != Kind.RIOT) return
        if (away) return shape("M114 196C104 84 138 40 180 40C222 40 256 84 246 196Q180 224 114 196Z", rgb(0x20252D))
        shape("M116 206C100 84 138 40 180 40C222 40 260 84 244 206L230 206L228 134Q180 116 ${front - 48} 134L${front - 50} 206Z", rgb(0x20252D))
        shape("M${front - 52} 134Q$front 112 ${minOf(front + 52, 250f)} 134L${minOf(front + 48, 248f)} 204Q$front 222 ${front - 48} 204Z", rgb(0xA8C4D8), alpha = 0.55f)
        line("M${front - 34} 146L${front - 30} 186", Color.White, 6f, 0.7f)
    }

    // ---- On the ground, without legs

    private fun Pen.crawling() {
        val low = 56f
        val behind = if (away) 1 else -1
        val side = stance.facing.turn
        // What it leaves on the floor, and what is left of it.
        val tail = listOf(0f, -24f, -36f)[side]
        val y = if (side == 2) 128f else 122f + behind * (if (away) 8 else 6)
        for (by in listOf(-7, 4)) line("M${50 + tail + by} ${y}l${tail * 0.7f} ${if (side == 2) by / 2 else behind * 14}", BLOOD, 6f, 0.85f)
        oval(50 + tail * 0.55f, y, if (side == 2) 28f else 21f, if (side == 2) 13f else 16f, coat)
        tint("M${44 + tail} ${y - 6}q8 -4 11 4q-3 9 -11 5z", BLOOD, 0.9f)
        val hand = step * 5
        when (side) {
            0 -> for (at in listOf(-1, 1)) hand("M${50 + at * 18} 118Q${50 + at * 40} 116 ${50 + at * 36} ${(if (away) 106 else 138) + at * hand}", 50f + at * 36, (if (away) 104f else 139f) + at * hand)
            1 -> {
                hand("M62 118Q86 ${if (away) 104 else 116} ${90 + hand} ${if (away) 104 else 128}", 91f + hand, if (away) 103f else 129f)
                hand("M38 122Q34 138 ${58 - hand} ${if (away) 126 else 140}", 60f - hand, if (away) 126f else 141f)
            }
            else -> {
                hand("M54 122Q74 122 ${92 + hand} 132", 94f + hand, 133f)
                hand("M48 126Q58 140 ${76 - hand} 139", 78f - hand, 140f)
            }
        }
        moved(listOf(0f, 6f, 12f)[side], low) { head() }
    }

    // ---- What the right hand holds

    /** At a hand, leaning so far to the right. */
    private fun tool(x: Float, y: Float, leaning: Float) {
        val tool = figure.holds ?: return
        held = { tool(tool, x, y, leaning) }
    }

    private fun Pen.tool(tool: Tool, x: Float, y: Float, leaning: Float) {
        moved(x, y) {
            turned(leaning, 0f, 0f) {
                val (steel, wood) = rgb(0xB9C0C6) to rgb(0x9A6B3C)
                when (tool) {
                    Tool.KNIFE -> {
                        shape("M-3 -5L-3 -20Q-2 -27 3 -30L4 -5Z", steel)
                        shape("M-3.5 -6H4.5V7H-3.5Z", rgb(0x3A2D25))
                    }
                    Tool.MACHETE -> {
                        shape("M-3 -5L-5 -34Q-3 -44 6 -46L5 -5Z", steel)
                        shape("M-3.5 -6H5V8H-3.5Z", rgb(0x2C3A2A))
                    }
                    Tool.BAT -> {
                        shape("M-2.500 8L-5.500 -38Q0 -46 5.500 -38L2.500 8Z", rgb(0xC08A4E))
                        shape("M-3.5 -6H3.500V9H-3.5Z", rgb(0x3A2D25), line = 1.4f)
                    }
                    Tool.HAMMER -> {
                        shape("M-2.500 8V-26H2.500V8Z", wood)
                        shape("M-10 -34H7L13 -29L7 -25H-10Z", rgb(0x7F878D))
                    }
                    Tool.CROWBAR -> {
                        line("M0 10V-32Q0 -42 10 -40", INK, 8.6f)
                        line("M0 10V-32Q0 -42 10 -40", rgb(0xB0402C), 5f)
                    }
                    Tool.AXE -> {
                        shape("M-2.500 10V-40H2.500V10Z", wood)
                        shape("M-3 -41H6Q18 -44 20 -34Q19 -24 6 -27H-3Z", rgb(0xC4452E))
                        line("M19 -41Q22 -34 18 -26", rgb(0xDDE3E6), 3f)
                    }
                    Tool.PISTOL -> turned(60f - leaning, 0f, 0f) { shape("M-4 5V-20H4V-4H12V4H3V5Z", rgb(0x4A5058)) }
                    Tool.SHOTGUN -> {
                        shape("M-3 -8V-46H3V-8Z", rgb(0x5A6068))
                        shape("M-4 -4L-5 16H5L4 -26H-4Z", wood)
                    }
                }
                // The fingers go around it.
                oval(0f, 0f, 4.3f, 4.3f, hands)
            }
        }
    }
}
