package dev.whatsleft.app.journal

import dev.whatsleft.app.home.HomeGame
import dev.whatsleft.app.raid.Meter
import dev.whatsleft.app.raid.Offer
import dev.whatsleft.app.raid.RaidGame
import dev.whatsleft.app.raid.RunSummary
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.journal.Rerun
import dev.whatsleft.model.GameAction
import java.util.Locale
import dev.whatsleft.model.Snapshot

/** A moment with what the player had in front of them, in words. */
internal class Scene(val moment: Snapshot, val saw: String, val options: Map<GameAction, Option>)

internal data class Option(val name: String, val odds: Int?) {
    override fun toString() = if (odds == null) name else "$name $odds%"
}

internal fun HomeGame.scene(): Scene {
    val moment = Rerun.atHome(state)
    if (summary != null) return Scene(moment, "${state.survivor.name} is dead.", options(morning))
    fun Offer.options(head: String = this.head) = deeds.mapNotNull { deed -> deed.choice?.let { it.action to Option("$head: ${deed.name}", it.chance) } }
    val options = with(view) {
        pasts.mapNotNull { past -> past.settle.choice?.let { it.action to Option("Was a ${past.past.name.lowercase()}", null) } } + lessons.mapNotNull { lesson -> lesson.learn.choice?.let { it.action to Option("Learn: ${lesson.name}", null) } } +
            stations.flatMap { it.offer.options() } + plans.flatMap { it.offer.options() } +
            town.places.mapNotNull { place -> place.go.choice?.let { it.action to Option("Go to ${place.name}, danger ${place.danger}", null) } } + listOfNotNull(town.goHome?.choice?.let { it.action to Option("Go home", null) }) +
            (pack.items + pack.others).flatMap { item -> item.offer?.options(item.title).orEmpty() }
    }
    val saw = with(view) { "${town.at?.let { "In front of ${it.name}" } ?: "At home"}, ${light.value} of ${light.max} hours of light left. ${body(health, energy)}, noise ${noise.value}. ${tonight.replaceFirstChar { it.uppercase() }}." }
    return Scene(moment, saw, options.distinctBy { it.first }.toMap())
}

/** For what has no button at the moment. */
private fun RaidGame.name(blow: FightAction): String {
    val (target, does) = when (blow) {
        is FightAction.Strike -> blow.target to "Strike"
        is FightAction.Shove -> blow.target to "Shove"
        is FightAction.Shoot -> blow.target to "Shoot"
        is FightAction.Special -> blow.target to nameOf(blow.move)
        is FightAction.ThrowAt -> blow.target to "Throw ${nameOf(blow.item)}"
        is FightAction.Walk, is FightAction.ThrowTo, is FightAction.Call, is FightAction.Guard -> null to ""
    }
    return view.subjects.firstOrNull { it.foe?.id == target }?.let { "${it.title} ${it.label}: $does" } ?: does
}

internal fun RaidGame.scene(): Scene {
    if (fall != null) return Scene(snapshot, "${snapshot.state.survivor.name} is down, and alive.", options(morning))
    if (summary != null) return Scene(snapshot, "${snapshot.state.survivor.name} is dead.", options(morning))
    // What only asks for a target is no choice yet.
    fun Offer?.options(name: String) = this?.deeds.orEmpty().filter { it.aims == null }.mapNotNull { deed -> deed.choice?.let { it.action to Option("$name: ${deed.name}", it.chance) } }
    val options = (listOfNotNull(view.end, view.guard) + view.orders.map { it.deed }).mapNotNull { deed -> deed.choice?.let { it.action to Option(deed.name, it.chance) } } +
        (view.subjects + view.packItems + view.floorItems).flatMap { subject -> subject.offer.options(subject.label?.let { "${subject.title} $it" } ?: subject.title) } +
        view.plans.flatMap { it.offer.options(it.offer.head) } + blows.map { (blow, odds) -> blow to Option(name(blow), odds) }
    val saw = with(view) {
        val dead = subjects.mapNotNull { subject -> subject.foe?.let { "${subject.title} ${subject.label.orEmpty()} (${it.health} of ${it.most}), ${"%.1f".format(Locale.US, it.away)} squares away: ${it.next}" } }
        val here = plan.rooms.firstOrNull { it.here }?.name
        val others = people.filter { !it.isYou }.map { other -> "${other.name}: health ${other.health.value} of ${other.health.max}" }
        (listOf("${listOfNotNull(building, here).joinToString(", ")}. ${body(health, energy)}, noise ${noise.value}, ${hour.left} turns to the hour") + others + dead + listOfNotNull(warning)).joinToString(". ") { it.trimEnd('.') } + "."
    }
    return Scene(snapshot, saw, options.distinctBy { it.first }.toMap())
}

private fun body(health: Meter, energy: Meter) = "Health ${health.value} of ${health.max}, energy ${energy.value} of ${energy.max}"

/** There is one way on at most. */
private fun options(morning: GameAction?): Map<GameAction, Option> = if (morning == null) emptyMap() else mapOf(morning to Option(morning.words, null))

private val GameAction.words: String get() = when (this) {
    is HomeAction.WakeUp -> "The next morning"
    is HomeAction.GoOnAs -> "Somebody from home goes on"
    else -> "Somebody else moves in"
}
