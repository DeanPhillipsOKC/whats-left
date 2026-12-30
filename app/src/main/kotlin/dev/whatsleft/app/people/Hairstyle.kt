package dev.whatsleft.app.people

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Hair, drawn for a head that is 52 wide. It is stretched to fit. */
internal class Hairstyle(private val hair: Hair, private val color: Color, private val shine: Color, private val scarf: Color, /** Everything that shows of the head. */ private val head: () -> Path) {
    /** How it falls on one of the views: [behind] the face, over the [side] of the head, on [top], and in [front]. */
    class View(val behind: Part? = null, val front: Part? = null, val side: Part? = null, val top: Part? = null)

    /** Whether the ears show. */
    val ears = hair !in COVERED

    /** Short enough for the skin to show through. */
    val thin = hair == Hair.SHAVED || hair == Hair.UNDERCUT

    /** How far down it goes. */
    private val long = when (hair) {
        Hair.BOB -> 262
        Hair.WAVES -> 288
        Hair.LONG -> 334
        Hair.LOCS -> 282
        else -> null
    }

    private fun lock(path: String, fill: Color = color): Part = { shape(path, fill) }
    private fun strand(path: String, width: Float = 2.5f): Part = { line(path, shine, width, 0.85f) }
    private fun shadow(path: String): Part = { tint(path, color, 0.52f) }
    private fun cap(y: Int = 150, brow: Int = 112) = "M122 ${y}C114 84 146 60 180 60C214 60 246 84 238 ${y}C234 130 228 ${brow + 8} 212 ${brow}C194 ${brow - 7} 162 ${brow - 7} 146 ${brow}C132 ${brow + 7} 126 130 122 ${y}Z"

    private fun blob(balls: List<Triple<Float, Float, Float>>): Part = {
        for ((x, y, radius) in balls) oval(x, y, radius, radius, color)
        for ((x, y, radius) in balls) oval(x, y, radius - 1.5f, radius - 1.5f, color, line = 0f)
    }

    private fun curls(balls: List<Triple<Float, Float, Float>>): Part = blob(balls) + {
        balls.forEachIndexed { index, (x, y, radius) -> if (index % 2 == 0) line("M${x - radius * 0.5f} ${y}q${radius * 0.4f} ${-radius * 0.7f} ${radius * 0.9f} ${-radius * 0.1f}", shine, 2.5f, 0.85f) }
    }

    private fun ring(wide: Int, y: Int, radius: Float, from: Int, to: Int, count: Int) = List(count) { index ->
        val angle = (from + (to - from) * index / (count - 1f)) * PI.toFloat() / 180
        Triple(180 + cos(angle) * wide, y + sin(angle) * wide * 0.95f, radius)
    }

    private fun balls(radius: Int, vararg at: Pair<Int, Int>) = at.map { (x, y) -> Triple(x.toFloat(), y.toFloat(), radius.toFloat()) }

    private fun clipped(path: String): Part = { inside(head()) { tint(path, color, if (hair == Hair.SHAVED) 0.55f else 0.5f) } }

    private fun braid(x: Float, y: Int, by: Float): Part = { repeat(7) { oval(x + by * it, y + it * 18f, 12f, 12f, color) } }

    val ahead: View = when (hair) {
        Hair.BALD -> View()
        Hair.SHAVED -> View(front = clipped("M100 40H260V160C236 134 232 116 212 112Q180 104 148 112C128 116 124 134 100 160Z"))
        Hair.SHORT -> View(front = lock(cap(152, 113)) + strand("M150 82Q180 66 212 84M142 98Q160 80 184 78"))
        Hair.SIDE_PART -> View(
            front = lock("M122 152C112 82 148 56 186 58C222 60 246 84 238 152C234 132 228 120 216 116C190 118 168 108 154 88C148 106 134 118 122 152Z") + strand("M156 86Q184 68 214 80M160 92Q190 104 222 108"),
        )
        Hair.CURLS -> View(front = curls(ring(50, 122, 17f, 172, 368, 10) + balls(17, 156 to 84, 180 to 78, 204 to 84) + balls(15, 142 to 100, 218 to 100)))
        Hair.AFRO -> View(behind = blob(balls(86, 180 to 118)), front = lock(cap(150, 110)) + strand("M128 74Q150 48 182 46M210 52Q236 66 246 92M112 128Q106 106 116 88", 3f))
        Hair.UNDERCUT -> View(
            front = clipped("M100 40H260V164C236 140 232 118 212 114Q180 104 148 114C128 118 124 140 100 164Z") +
                lock("M138 108C132 70 160 46 194 50C226 52 236 78 224 108C206 92 166 104 138 108Z") + strand("M150 90Q176 64 210 66M168 96Q190 84 216 88"),
        )
        Hair.BOB -> View(
            behind = lock("M112 168C98 92 134 58 182 58C232 58 262 96 248 172C256 214 250 250 238 268L122 268C108 244 104 206 112 168Z"),
            front = lock("M182 72C150 78 130 104 124 178C112 150 110 92 150 70C190 48 250 66 246 128C246 150 242 166 238 180C234 134 216 96 182 72Z") + strand("M182 74C160 86 146 104 138 128M186 76C208 88 226 110 232 140"),
        )
        Hair.LONG -> View(
            behind = lock("M112 160C98 88 134 54 182 54C232 54 264 92 250 164C262 220 264 290 256 336L104 336C94 290 100 214 112 160Z"),
            front = lock("M176 68C146 78 128 110 124 176C108 150 110 88 150 66C192 46 252 64 246 132C246 150 243 164 239 176C234 132 214 92 176 68Z") +
                strand("M174 72C156 86 142 106 136 134M182 74C208 88 226 112 232 144M116 200Q108 260 114 320M246 200Q254 260 248 320"),
        )
        Hair.WAVES -> View(
            behind = lock("M114 150C98 90 134 56 182 56C232 56 262 94 246 150C270 172 246 194 260 218C272 246 248 262 252 288L108 288C112 262 90 246 100 218C114 194 90 172 114 150Z"),
            front = lock("M196 70C160 76 132 104 124 170C108 146 112 88 152 66C196 46 252 68 244 136C244 152 242 162 238 172C236 136 224 96 196 70Z") +
                strand("M192 74C164 84 146 106 138 132M200 78Q224 100 231 136M108 214q-6 22 8 40M250 214q8 22 -6 40"),
        )
        Hair.BUN -> View(behind = lock("M154 62a27 25 0 1 1 52 0z") + strand("M166 50q14 -14 30 -3"), front = lock(cap(156, 108)) + strand("M144 112Q156 78 178 66M216 112Q204 78 184 66M180 64V100"))
        Hair.PONYTAIL -> View(
            behind = lock("M214 88C262 92 276 150 262 206C258 236 268 258 256 282C234 262 232 220 236 182C238 148 228 118 206 104Z"),
            front = lock(cap(156, 109)) + strand("M140 116Q164 78 214 84M150 122Q176 92 224 100"),
        )
        Hair.LOCS -> View(
            behind = {
                listOf(-62, -50, -38, 38, 50, 62).forEachIndexed { index, x ->
                    val (near, far) = 180 + x * 1.12f to 180 + x * 1.08f
                    shape("M${180 + x - 8} 120Q${near - 9} 200 ${far - 7} ${276 + index % 2 * 18}q8 9 15 0Q${near + 8} 200 ${180 + x + 9} 118Z", color)
                }
            },
            front = lock(cap(158, 108)) + { for (x in listOf(-44, -24, 0, 24, 44)) line("M${180 + x * 0.3f} 64Q${180 + x} 78 ${180 + x * 1.12f} 118", shine, 3f, 0.85f) },
        )
        Hair.BRAIDS -> View(behind = braid(118f, 206, -1.5f) + braid(242f, 206, 1.5f), front = lock(cap(188, 108)) + strand("M180 62V98M172 66Q146 82 134 118M188 66Q214 82 226 118"))
        Hair.BEANIE -> View(
            behind = lock("M122 150Q112 190 122 226L142 226L138 150ZM238 150Q248 190 238 226L218 226L222 150Z"),
            front = lock("M124 118C116 50 150 32 180 32C210 32 244 50 236 118Z", scarf) + lock("M118 104Q180 84 242 104L243 128Q180 108 117 128Z", scarf) +
                { line("M134 104l1 17M150 100l0 17M166 97l0 17M182 97v17M198 97v17M214 100v17M229 104l-1 17", INK, 2f, 0.5f) },
        )
        Hair.HEADSCARF -> View(
            behind = lock("M110 170C96 84 136 50 180 50C226 50 264 84 250 170C258 232 262 280 246 318L114 318C98 280 102 232 110 170Z", scarf),
            front = {
                shape(
                    "M112 168C100 88 138 54 180 54C222 54 260 88 248 168C252 216 238 262 206 284L154 284C122 262 108 216 112 168ZM130 150C128 192 142 224 164 241Q180 250 196 241C218 224 232 192 230 150C228 108 132 108 130 150Z",
                    scarf, holes = true,
                )
                line("M124 122Q136 78 176 66M238 210Q226 252 196 274M116 200Q126 244 156 270", Color.White, 2.5f, 0.28f)
            },
        )
    }

    /** Half turned to the right. */
    val half: View get() {
        val short = "M119 118C116 148 120 178 132 192L147 186C140 170 150 156 151 144C152 128 156 118 166 108L146 80Z"
        fun over(path: String) = if (thin) shadow(path) else lock(path)
        return View(
            behind = when (hair) {
                Hair.PONYTAIL -> mirrored(ahead.behind, 364f)
                Hair.BUN -> shifted(ahead.behind, -12f)
                Hair.AFRO -> shifted(ahead.behind, -7f)
                else -> ahead.behind
            },
            front = when (hair) {
                Hair.SHAVED, Hair.BALD -> null
                Hair.HEADSCARF, Hair.BEANIE, Hair.AFRO -> ahead.front
                else -> shifted(ahead.front, 23.8f, wide = 0.9f)
            },
            side = when (hair) {
                Hair.BALD, Hair.HEADSCARF -> null
                Hair.BEANIE -> lock("M119 118C116 148 120 184 126 214L148 206C142 170 150 150 152 124Z")
                Hair.SHAVED -> over("M119 118C116 148 120 178 132 192L147 186C140 170 150 156 151 144C152 128 158 114 178 108Q210 102 236 120C234 84 214 58 180 58C146 58 120 82 119 118Z")
                else -> over(if (long == null) short else "M120 116C110 160 106 206 112 ${long - 30}Q128 ${long - 18} 142 ${long - 34}C138 200 148 156 164 104L146 80Z")
            },
        )
    }

    /** From the right side. Most of it is over the side of the head then. [chin] is how far down the face goes. */
    fun profile(chin: Float): View {
        val short = "M233 124C236 84 214 57 178 57C136 57 109 86 112 130C113 156 121 180 134 198L158 190C153 174 160 160 170 156C184 156 190 150 193 138C198 120 220 114 233 124Z"
        val over = if (thin) shadow(short) else lock(short)
        return when (hair) {
            Hair.BALD -> View()
            Hair.CURLS -> View(side = curls(ring(54, 124, 17f, 300, 146, 8) + balls(17, 196 to 84) + balls(18, 168 to 86, 142 to 104) + balls(17, 136 to 136, 152 to 120)))
            Hair.UNDERCUT -> View(side = over, top = lock("M150 104C136 68 164 47 196 50C232 50 246 78 234 108C214 92 180 94 150 104Z") + strand("M160 88Q190 64 222 72"))
            Hair.BUN -> View(behind = shifted(ahead.behind, -44f), side = over)
            Hair.PONYTAIL -> View(behind = mirrored(ahead.behind, 352f), side = over)
            Hair.AFRO -> View(behind = blob(balls(82, 166 to 116)), side = over)
            Hair.BRAIDS -> View(side = over + braid(146f, 200, -1.5f))
            Hair.BEANIE -> View(
                side = lock("M114 118C112 160 118 196 126 222L152 214C150 180 166 160 176 122Z") + lock("M116 118C108 50 146 32 178 32C214 32 242 56 238 116Z", scarf) +
                    lock("M110 104Q178 88 242 106L242 128Q178 110 110 128Z", scarf) + { line("M130 102v18M152 98v18M174 97v17M196 98v17M218 101v18", INK, 2f, 0.5f) },
            )
            Hair.HEADSCARF -> View(
                side = lock("M231 118C226 74 208 52 176 52C130 52 106 90 110 160C106 230 100 280 110 318L240 318C234 290 218 268 206 ${chin + 8}C186 226 184 180 196 146C202 126 218 116 231 118Z", scarf) +
                    { line("M206 74Q160 90 150 170T160 290", Color.White, 2.5f, 0.28f) },
            )
            else -> View(
                behind = null,
                side = if (long == null) over else lock("M233 122C236 84 214 56 178 56C132 56 104 90 107 142C101 196 98 240 102 ${long}Q134 ${long + 8} 166 ${long - 4}C178 226 176 178 193 140C200 120 220 112 233 122Z") +
                    strand("M178 64C140 74 122 120 120 ${long - 40}M196 70C160 92 148 140 146 ${long - 30}", 3f),
            )
        }
    }

    /** What only shows from behind. */
    val curlsBehind: Part? get() = if (hair != Hair.CURLS) null else curls(
        ring(50, 122, 17f, 150, 390, 13) + balls(20, 150 to 96) + balls(22, 180 to 82) + balls(20, 210 to 96) + balls(27, 180 to 112) + balls(22, 160 to 130, 198 to 130) + balls(20, 180 to 160) + balls(16, 146 to 160, 214 to 160),
    )

    private fun shifted(part: Part?, by: Float, wide: Float = 1f): Part? = if (part == null) null else ({ moved(by, wide = wide, draw = part) })

    private fun mirrored(part: Part?, around: Float) = shifted(part, around, wide = -1f)

    private companion object {
        val COVERED = setOf(Hair.BOB, Hair.LONG, Hair.WAVES, Hair.LOCS, Hair.HEADSCARF)
    }
}
