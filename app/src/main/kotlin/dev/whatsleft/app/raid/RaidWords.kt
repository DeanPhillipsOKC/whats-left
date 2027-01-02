package dev.whatsleft.app.raid

import dev.whatsleft.content.Alarm
import dev.whatsleft.content.Bell
import dev.whatsleft.content.Bench
import dev.whatsleft.content.Cellar
import dev.whatsleft.content.Crane
import dev.whatsleft.content.Dominoes
import dev.whatsleft.content.Glass
import dev.whatsleft.content.Loft
import dev.whatsleft.content.ThickWalls
import dev.whatsleft.content.Vault
import dev.whatsleft.content.FightRules
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Gas
import dev.whatsleft.content.ItemType
import dev.whatsleft.content.Lever
import dev.whatsleft.content.Product
import dev.whatsleft.content.Recipe
import dev.whatsleft.content.Skill
import dev.whatsleft.content.SleepingWard
import dev.whatsleft.engine.SharedEvent
import dev.whatsleft.engine.Step
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.gear.GearEvent
import dev.whatsleft.engine.home.HomeEvent
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.engine.indoors.Interruption
import dev.whatsleft.engine.indoors.Line
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.raid.inSight
import dev.whatsleft.model.Door
import dev.whatsleft.model.DoorState
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.LeftPack
import dev.whatsleft.model.Mood
import dev.whatsleft.model.Noise
import dev.whatsleft.model.Order
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.Sound
import dev.whatsleft.model.Stats
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.SurvivorId

internal fun turns(count: Int) = if (count == 1) "1 turn" else "$count turns"

internal fun givesBack(health: Int, energy: Int): String = listOfNotNull(
    if (health > 0) "+$health health" else null,
    if (energy > 0) "+$energy energy" else null,
).joinToString()

/** Every skill learned, with how often, or null without any. */
internal fun GameContent.learned(survivor: Survivor): String? = survivor.skills.groupingBy { it }.eachCount()
    .map { (skill, times) -> skills.getValue(skill).name + if (times > 1) " ×$times" else "" }
    .joinToString().ifEmpty { null }

/** What learning it once more changes. */
internal fun GameContent.doesWhat(skill: Skill): String = with(skill) {
    listOfNotNull(
        if (stats.strength > 0) "Strikes do ${stats.strength * rules.stats.damagePerStrength} more damage" else null,
        if (stats.aim > 0) "${stats.aim * rules.stats.chancePerAim}% more likely to hit" else null,
        if (stats.stealth > 0) "${stats.stealth * rules.stats.quieterPercentPerStealth}% less noise, better surprises" else null,
        if (health > 0) "$health more health" else null,
        if (energy > 0) "$energy more energy" else null,
        if (packSlots > 0) "Room for $packSlots more" else null,
        if (sleep > 0) "$sleep more health from sleep" else null,
        if (slipPast > 0) "The dead can’t hold you" else null,
        if (quickerSearch > 0) "Slow searches take ${turns(quickerSearch)} less" else null,
    ).joinToString()
}

internal fun raises(wear: Stats): String = listOf("strength" to wear.strength, "aim" to wear.aim, "stealth" to wear.stealth)
    .filter { (_, points) -> points > 0 }
    .joinToString(postfix = " while worn") { (name, points) -> "+$points $name" }

internal fun GameContent.nameOf(stack: ItemStack): String =
    items.getValue(stack.item).name + if (stack.count > 1) " ×${stack.count}" else ""

/** Short enough for a button: "Box of nails" is "nails". */
internal fun GameContent.partsOf(recipe: Recipe): String = recipe.uses.joinToString { part ->
    val name = items.getValue(part.item).name.substringAfterLast(" of ").lowercase()
    if (part.count > 1) "$name ×${part.count}" else name
}

/** Every recipe that uses up [item], with what else it needs. Empty when there is none. */
internal fun GameContent.recipesWith(item: ItemType): String =
    recipes.values.filter { it.uses.any { part -> part.item == item.id } }.joinToString(" ") { recipe ->
        val tools = recipe.tools.map { items.getValue(it).name.lowercase() }
        "${recipe.name}: ${partsOf(recipe)}${if (tools.isEmpty()) "" else ", and a ${tools.joinToString(" or ")}"}."
    }

internal val EnemyKind.title: String
    get() = when (this) {
        EnemyKind.SHAMBLER -> "Shambler"
        EnemyKind.SLEEPER -> "Sleeper"
        EnemyKind.RUNNER -> "Runner"
        EnemyKind.SCREAMER -> "Screamer"
        EnemyKind.RIOT_DEAD -> "Riot dead"
        EnemyKind.BLOATER -> "Bloater"
        EnemyKind.CRAWLER -> "Crawler"
    }

/** What is special about a kind that the player meets for the first time in a run. Null for the usual ones. */
internal fun FightRules.about(kind: EnemyKind): String? = kinds.getValue(kind).let { rules ->
    when (kind) {
        EnemyKind.SCREAMER -> "A screamer adds ${rules.screams} noise every turn it sees somebody."
        EnemyKind.RIOT_DEAD -> "Riot armor stops ${rules.blocks} of every hit, and nobody can shove it."
        EnemyKind.BLOATER -> "A bloater bursts for ${rules.bursts} when a strike kills it."
        EnemyKind.CRAWLER -> "A crawler was hiding there. It is slow."
        EnemyKind.SHAMBLER, EnemyKind.SLEEPER, EnemyKind.RUNNER -> null
    }
}

/** What stopped something that takes longer than a turn. It never says what to do about it. */
private fun Interruption.words(sees: String, who: String?, walked: Boolean, whom: String): String? = when (this) {
    // It may have been there all along.
    Interruption.CAME_INTO_VIEW -> if (walked) "A ${who ?: return null} comes in." else "$sees a ${who ?: return null}."
    Interruption.WOKE -> if (who == "crawler") "It crawls out." else "The ${who ?: return null} wakes."
    Interruption.COMES -> "The ${who ?: return null} comes for $whom."
    Interruption.FOUND -> "The ${who ?: return null} has found $whom."
    // The bite itself says it.
    Interruption.HURT -> null
    Interruption.CAUGHT -> "The ${who ?: return null} gets hold of $whom."
    Interruption.BLOCKED -> "Something is in the way."
    Interruption.DETOUR -> "The way there is much longer now."
}

/**
 * You are you, and anybody else goes by name. What the player notices of one action: first what stopped it, then the damage taken, then the rest in order. Those of the dead that nobody
 * sees go unmentioned.
 */
fun describe(before: GameState, step: Step, content: GameContent, inView: Set<EnemyId>): List<String> {
    val after = step.state.raid
    val seen = after.inSight()
    val kinds = kindsIn(before, step)
    fun name(enemy: EnemyId) = kinds.getValue(enemy).title.lowercase()

    /** Two of the same kind doing the same thing share a line that counts them. */
    fun counted(enemies: List<EnemyId>, one: (String) -> String, more: (String) -> String): String =
        enemies.groupBy(::name).map { (name, same) -> if (same.size == 1) one(name) else more("${same.size} $name${if (name == EnemyKind.RIOT_DEAD.title.lowercase()) "" else "s"}") }
            .joinToString(" ")

    // Whoever has only just come along can be gone again by now.
    fun nameOf(who: SurvivorId) = (step.state.people[who] ?: before.people[who] ?: before.raid.meeting?.person)?.name ?: "Somebody"
    fun victim(who: SurvivorId) = if (who == before.you) null else nameOf(who)

    /** What somebody does. */
    fun did(you: String, they: String, who: SurvivorId = before.you) = victim(who)?.let { "$it $they" } ?: "You $you"

    val stopped = step.events.filterIsInstance<IndoorEvent.Stopped>().lastOrNull()
    val arrived = step.events.mapNotNull { (it as? IndoorEvent.DeadCameIn)?.target ?: (it as? FightEvent.DeadWalked)?.target }.toSet()
    val stop = stopped?.let { stop -> stop.why.words(did("see", "sees"), stop.by?.takeIf { it in inView }?.let(::name), walked = stop.by in arrived, whom = after.crowd?.dead?.firstOrNull { it.id == stop.by }?.after?.let(::victim) ?: victim(before.you) ?: "you") }
    val told = stopped?.by.takeIf { stop != null }
    val gotIn = step.events.filterIsInstance<IndoorEvent.DeadCameIn>().map { it.target }.filter { it in inView && it != told }
    val asleep = before.raid.crowd?.dead.orEmpty().filter { it.mood == Mood.ASLEEP }.map { it.id }
    val up = step.events.mapNotNull { (it as? IndoorEvent.DeadHeard)?.target ?: (it as? FightEvent.DeadNoticed)?.target }.filter { it in inView && it != told }.distinct()
    val woke = up.filter { it in asleep }
    // Those who knew of somebody already have nothing to turn around for.
    val turned = step.events.filterIsInstance<IndoorEvent.DeadHeard>().map { it.target }.filter { it in up && it !in asleep }.distinct()
    val stirred = step.events.filterIsInstance<IndoorEvent.DeadStirred>().map { it.target }.filter { it in inView && it !in woke }.distinct()
    fun source(by: Noise): Pair<String, String> {
        val whose = by.who?.let { who -> victim(who)?.let { "$it’s" } ?: "Your" } ?: "The"
        return when (by.what) {
            Sound.BLOW -> "$whose swing" to "was"
            Sound.SHOVE -> "$whose shove" to "was"
            Sound.SHOT -> "$whose shot" to "was"
            Sound.CALL -> "$whose call" to "was"
            Sound.THROW -> "$whose throw" to "was"
            Sound.SEARCH -> "$whose search" to "was"
            Sound.DOOR -> "$whose noise at the door" to "was"
            Sound.GLASS -> "$whose broken glass" to "was"
            Sound.CRASH -> "$whose crash" to "was"
            Sound.BELL -> "$whose bell" to "was"
            Sound.WORK -> "$whose work" to "was"
            Sound.LURE -> "$whose nails" to "were"
            Sound.ALARM -> "$whose alarm" to "was"
            Sound.SCREAM -> "$whose scream" to "was"
        }
    }
    val marks = step.events.filterIsInstance<RaidEvent.NoiseThresholdCrossed>()

    /** What drew it is said once, however much came of it. */
    fun drew(threshold: Int, what: String): String {
        val mark = marks.firstOrNull { it.threshold == threshold }
        val by = mark?.by ?: return what
        return if (mark.threshold == marks.first().threshold) source(by).let { (it, was) -> "$it $was heard. $what" } else what
    }

    val found = step.events.filterIsInstance<RaidEvent.ItemFound>().filter { it.who == null || it.who == before.you }.map { content.nameOf(it.found) }
    val left = step.events.filterIsInstance<RaidEvent.ItemLeftBehind>().filter { it.who == null || it.who == before.you }.map { content.nameOf(it.left) }
    val hurt = step.events.filterIsInstance<FightEvent.DeadHurt>()
    val burned = step.events.any { it is RaidEvent.RoomBurned }
    val fell = step.events.filterIsInstance<FightEvent.DeadFell>().map { it.target }.filter { it in inView }

    fun roomName(id: RoomId) = content.rooms.getValue(after.building.rooms.first { it.id == id }.type).name.lowercase()
    fun wasShut(door: PassageId) = listOf(before.raid, after).any { raid -> (raid.building.passages.first { it.id == door } as? Door)?.shut == true }

    // Whoever is gone comes before anything else.
    val lines = step.events.byWhom(before.you).sortedBy { (event) -> event !is FightEvent.PersonFell && event !is IndoorEvent.PersonLeft }.mapNotNull { (event, by) ->
        when (event) {
            is RaidEvent.PrizeOpened -> "${content.prizeName(before.raid.building)}: open."
            is RaidEvent.RoomSearched -> if (event.who != null && event.who != before.you) null else if (found.isEmpty() && left.isEmpty()) "${did("find", "finds")} nothing${if (before.raid.building.rooms.first { it.id == event.room }.searching != null) " more" else ""}." else null
            is RaidEvent.DoorChanged -> when {
                (step.events.any { it is RaidEvent.ArrivalReached }) -> null
                event.to == DoorState.UNLOCKED -> "The lock opens."
                else -> "The door gives way."
            }
            is RaidEvent.WindowBroken ->
                if (step.events.any { it is RaidEvent.ArrivalReached }) null else "The glass comes down."
            is RaidEvent.DoorShut -> "The door is shut."
            is SharedEvent.OddsRolled -> if (event.success) null else if (event.action is FightAction.Shove) "It does not budge." else "${did("miss", "misses", by)}."
            is FightEvent.DeadHurt -> when {
                burned || event.target !in inView -> null
                event.dies -> "The ${name(event.target)} goes down."
                else -> "${did("hit", "hits", by)} the ${name(event.target)} for ${event.damage}."
            }
            // Whoever was hit first goes a good deal further than after a shove.
            is FightEvent.DeadPushed -> if (hurt.any { it.target == event.target }) "The ${name(event.target)} goes flying." else if (event.target in fell) null else "${did("shove", "shoves", by)} the ${name(event.target)} back."
            is FightEvent.Thrown -> if (event.target == null) "The glass breaks." else null
            is FightEvent.DeadFell -> if (event.target == fell.firstOrNull() && hurt.none { it.target == event.target && it.dies }) counted(fell, { "The $it falls." }, { "$it fall." }) else null
            is FightEvent.DeadBurst -> "It bursts."
            is FightEvent.PersonGuards -> "${did("are", "is", event.who)} on guard."
            is FightEvent.BiteStopped -> victim(event.who)?.let { "$it throws off the ${name(event.by)}." } ?: "You throw off the ${name(event.by)}."
            is FightEvent.PersonFell -> if (event.who == before.you) null else "${nameOf(event.who)} goes down."
            is FightEvent.PersonCalled -> event.targets.filter { it in inView }.ifEmpty { null }?.let { called -> counted(called, { "The $it comes for ${victim(event.who) ?: "you"}." }, { "$it come for ${victim(event.who) ?: "you"}." }) }
            is IndoorEvent.PersonFound -> "Somebody is in here: ${event.name}."
            is IndoorEvent.PersonJoined -> "${nameOf(event.who)} comes along."
            is IndoorEvent.PersonLeftBehind -> "${did("leave", "leaves")} ${event.name} behind."
            is IndoorEvent.PersonGave -> "${nameOf(event.who)} gives you ${event.given.joinToString { content.nameOf(it) }}."
            is IndoorEvent.PackTaken -> "${did("take", "takes", event.who)} ${event.taken.joinToString { content.nameOf(it).lowercase() }}." + if (event.left.isEmpty()) "" else " The rest stays in the pack."
            is IndoorEvent.PersonStands -> "${nameOf(event.who)} is on their feet again."
            is IndoorEvent.PersonLost -> "${event.name} is still in there."
            is IndoorEvent.PulledOver -> "It comes crashing down."
            is SharedEvent.SurvivorRestored -> "That helps: ${givesBack(event.health, event.energy)}."
            is GearEvent.ItemHeld -> if (by == before.you) "In hand: ${content.items.getValue(event.item).name}." else null
            is GearEvent.ItemWorn -> "Now worn: ${content.items.getValue(event.item).name}."
            is GearEvent.ItemTakenOff -> "No longer worn: ${content.items.getValue(event.item).name}."
            is GearEvent.ItemDropped -> "${did("put", "puts")} down: ${content.items.getValue(event.item).name}."
            is GearEvent.ItemTaken -> "${did("pick", "picks")} up: ${content.items.getValue(event.item).name}."
            is GearEvent.Crafted -> when (val made = content.recipes.getValue(event.recipe).makes) {
                is Product.Barricade -> null
                is Product.Lure -> "It hangs by the tape, for now."
                is Product.Item -> "${did("made", "made")} ${content.items.getValue(made.item).name.lowercase()}."
            }
            is IndoorEvent.BoardsPutUp -> if (event.half) (if (step.events.any { it is IndoorEvent.BoardsPutUp && !it.half }) null else "Half of the boards are up.") else "The boards are up."
            is RaidEvent.BoardsTakenDown -> if (wasShut(event.door)) "${did("open", "opens")} the door again." else "The boards come down."
            // Several blows during one action are one piece of news.
            is RaidEvent.BoardsStruck -> when {
                event.left == 0 -> if (wasShut(event.door)) "The door gives way." else "The boards give way."
                step.events.any { it is RaidEvent.BoardsStruck && it.door == event.door && it.left < event.left } -> null
                else -> if (wasShut(event.door)) "Something pounds on the door." else "Something pounds on the boards."
            }
            is RaidEvent.LureWentOff -> "Nails crash down in the ${roomName(event.room)}."
            is FightEvent.TechniqueLearned -> "Learned: ${content.moves.getValue(event.move).name}."
            is HomeEvent.SkillLearned -> "Learned: ${content.skills.getValue(event.skill).name}."
            // A second scream says nothing new.
            is IndoorEvent.DeadScreamed -> if (event.target in inView && event == step.events.first { it is IndoorEvent.DeadScreamed }) "The ${name(event.target)} screams." else null
            is RaidEvent.FeatureUsed -> when (val feature = content.buildings.getValue(after.building.type).feature) {
                is Bell -> "It rings through the whole building."
                is Lever -> "Somewhere a lock clicks. ${feature.cells} cells slide open."
                is Alarm -> "The alarm dies."
                is Bench -> "The ${content.items.getValue(checkNotNull(step.state.people.getValue(before.you).inHand)).name.lowercase()} hits harder now."
                is Crane -> "The load comes down in the ${content.rooms.getValue(feature.over).name.lowercase()}."
                is Loft -> "You jump, and the ground is hard."
                is Gas, is SleepingWard, is Cellar, is Glass, is Vault, is ThickWalls, is Dominoes -> null
            }
            is RaidEvent.RoomBurned -> "The ${roomName(event.room)} goes up in flames." + if (event.room in seen) hurt.count { it.dies }.let { if (it == 0) "" else " It takes $it of the dead with it." } else ""
            // A second time says nothing new.
            is RaidEvent.AlarmRang -> if (event == step.events.first { it is RaidEvent.AlarmRang }) (if (step.events.any { it is RaidEvent.PrizeOpened }) "An alarm goes off." else "The alarm is ringing.") else null
            // The first of a group speaks for all of it.
            is IndoorEvent.DeadHeard, is FightEvent.DeadNoticed -> when (event.dead()) {
                woke.firstOrNull() -> counted(woke, { if (it == EnemyKind.CRAWLER.title.lowercase()) "It crawls out." else "The $it wakes." }, { "$it wake." })
                turned.firstOrNull() -> if (event is IndoorEvent.DeadHeard) counted(turned, { "The $it turns around." }, { "$it turn around." }) else null
                else -> null
            }
            is IndoorEvent.DeadStirred -> if (event.target == stirred.firstOrNull()) counted(stirred, { "The $it stirs." }, { "$it stir." }) else null
            is FightEvent.DeadLost -> if (event.target in inView && event.target == step.events.firstNotNullOf { (it as? FightEvent.DeadLost)?.target?.takeIf { one -> one in inView } }) "The ${name(event.target)} has lost ${victim(before.you) ?: "you"}." else null
            is IndoorEvent.DeadCameIn -> if (event.target == gotIn.firstOrNull()) counted(gotIn, { "A $it gets in from the street." }, { "$it get in from the street." }) else null
            is RaidEvent.NoiseThresholdCrossed ->
                if (event.threshold == content.rules.noise.wakeSleepers.at) drew(event.threshold, "That wakes any sleepers nearby.") else null
            is RaidEvent.ArrivalExpected -> drew(content.rules.noise.draws.at, "A group$COMING")
            // Everything else can be seen, or happens at home.
            else -> null
        }
    }
    val things = listOfNotNull(
        if (found.isEmpty()) null else "${did("find", "finds")} ${found.joinToString()}.",
        if (left.isEmpty()) null else "No room in the pack for ${left.joinToString()}.",
    )
    return listOfNotNull(
        stop,
    ) + (listOf(before.you) + (before.people.keys - before.you)).flatMap { who ->
        listOfNotNull(
            damageTaken(step.events.filterIsInstance<FightEvent.PersonBitten>().filter { it.who == who }.map { Hit(it.by, it.damage, it.blocked) }, "bites", victim(who), ::name),
            damageTaken(step.events.filterIsInstance<FightEvent.PersonHurt>().filter { it.who == who }.map { Hit(it.by, it.damage, it.blocked) }, "hurts", victim(who), ::name),
            step.events.filterIsInstance<SharedEvent.EnergySpent>().filter { it.who == who }.sumOf { it.health }.let { if (it == 0) null else "${victim(who)?.let { name -> "$name is out" } ?: "Out"} of energy, so it takes $it health." },
        )
    } + lines + things
}

/** Whose pack this is, for [you]. */
internal fun LeftPack.title(you: Survivor): String = if (!died && name == you.name) "Your pack" else "$name’s pack"

/** What is called out: your orders, and what they say to that or to what they see. The last thing that somebody said counts. */
internal fun calls(before: GameState, step: Step): Map<SurvivorId, String> = buildMap {
    for (event in step.events) when (event) {
        is IndoorEvent.Shouted -> put(before.you, "${event.order.words}!")
        is IndoorEvent.Said -> put(event.who, event.line.words)
        is IndoorEvent.PersonGave -> put(event.who, "Here, take this.")
        else -> {}
    }
}

/** On its button too. */
internal val Order.words: String get() = when (this) {
    Order.PROTECT -> "Protect me"
    Order.SEARCH -> "Search ahead"
    Order.STAY -> "Stay here"
    Order.OUT -> "Get out"
}

private val Line.words: String get() = when (this) {
    Line.WITH_YOU -> "Right behind you."
    Line.WILL_LOOK -> "I’ll have a look."
    Line.RIGHT_HERE -> "Okay. Right here."
    Line.TO_THE_DOOR -> "Meet you at the door."
    Line.TOO_HURT -> "I’m hurt. I’m staying close."
    Line.HURT -> "I’m hurt! Coming back."
    Line.TOO_MANY -> "Too many! Coming to you!"
    Line.HANDS_FULL -> "Got my hands full. Coming back."
    Line.ALL_DONE -> "That’s all of it. Coming back."
}

/** How whoever came along goes their own way, or doesn't. Null when nobody was with you. */
internal fun farewell(before: GameState, step: Step, content: GameContent): String? {
    if (step.state.raid.status != RaidStatus.LEFT) return null
    val companion = before.raid.companion ?: return null
    val goodbye = step.events.filterIsInstance<IndoorEvent.SaidGoodbye>().singleOrNull() ?: return "${companion.name} is lost."
    return goodbye.name + if (goodbye.given.isEmpty()) " says goodbye." else " leaves you ${goodbye.given.joinToString { content.nameOf(it) }}."
}

/** What the journal has to know and the screen doesn't have to say: what broke off a long action, and how much of it was left. */
internal fun notes(step: Step): List<String> = step.events.filterIsInstance<IndoorEvent.Stopped>().map { stop ->
    val why = when (stop.why) {
        Interruption.CAME_INTO_VIEW -> "one of the dead came into view"
        Interruption.WOKE -> "one of the dead woke up"
        Interruption.COMES -> "one of the dead comes"
        Interruption.FOUND -> "one of the dead found somebody"
        Interruption.HURT -> "it hurt"
        Interruption.CAUGHT -> "one of the dead got hold of somebody"
        Interruption.BLOCKED -> "the way was blocked"
        Interruption.DETOUR -> "the way became much longer"
    }
    if (stop.turnsLeft == 0) "It was just done when it stopped: $why." else "It stopped with ${turns(stop.turnsLeft)} left: $why."
}

/** Each of them with who did it: whoever struck last, or [you]. */
private fun List<GameEvent>.byWhom(you: SurvivorId): List<Pair<GameEvent, SurvivorId>> {
    var by = you
    return map { event ->
        if (event is FightEvent.PersonStruck) by = event.action.who
        if (event is RaidEvent.ItemFound) by = event.who ?: you
        event to by
    }
}

/** What each of them is, also those that are gone now or came in since. */
internal fun kindsIn(before: GameState, step: Step): Map<EnemyId, EnemyKind> =
    (before.raid.crowd?.dead.orEmpty() + step.state.raid.crowd?.dead.orEmpty()).associate { it.id to it.kind } +
        step.events.filterIsInstance<IndoorEvent.DeadCameIn>().associate { it.target to it.kind } +
        step.events.filterIsInstance<IndoorEvent.DeadFreed>().associate { it.target to it.kind }

private class Hit(val by: EnemyId, val damage: Int, val blocked: Int)

/** Every hit, and what they add up to. The [victim] is you when that is null. */
private fun damageTaken(hits: List<Hit>, does: String, victim: String?, name: (EnemyId) -> String): String? {
    val blocked = hits.sumOf { it.blocked }.let { if (it == 0) "" else " Armor stopped $it." }
    return when (hits.size) {
        0 -> null
        1 -> "The ${name(hits.single().by)} $does ${victim ?: "you"} for ${hits.single().damage}.$blocked"
        else -> "${victim?.let { "$it loses" } ?: "You lose"} ${hits.sumOf { it.damage }} health: ${hits.joinToString { "${name(it.by)} ${it.damage}" }}.$blocked"
    }
}

/** How a line ends that says what a noise has drawn. */
internal const val COMING = " is coming."
