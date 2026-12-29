package dev.whatsleft.app.journal

import dev.whatsleft.app.home.HomeGame
import dev.whatsleft.app.raid.Meter
import dev.whatsleft.app.raid.Offer
import dev.whatsleft.app.raid.RaidGame
import dev.whatsleft.app.raid.RunSummary
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.journal.Rerun
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.Snapshot

/** A moment with what the player had in front of them, in words. */
internal class Scene(val moment: Snapshot, val saw: String, val options: Map<GameAction, Option>)

internal data class Option(val name: String, val odds: Int?) {
    override fun toString() = if (odds == null) name else "$name $odds%"
}

internal fun HomeGame.scene(): Scene {
    val moment = Rerun.atHome(state)
    summary?.let { return Scene(moment, "${state.survivor.name} is dead.", afterDeath(it)) }
    fun Offer.options(head: String = this.head) = deeds.mapNotNull { deed -> deed.choice?.let { it.action to Option("$head: ${deed.name}", it.chance) } }
    val options = with(view) {
        lessons.mapNotNull { lesson -> lesson.learn.choice?.let { it.action to Option("Learn: ${lesson.name}", null) } } +
            stations.flatMap { it.offer.options() } + plans.flatMap { it.offer.options() } +
            places.mapNotNull { place -> place.go.choice?.let { it.action to Option("Go out: ${place.building}${if (place.risky) ", risky" else ""}", null) } } +
            (pack.items + pack.others).flatMap { item -> item.offer?.options(item.title).orEmpty() }
    }
    val saw = with(view) { "At home, ${light.value} of ${light.max} hours of light left. ${body(health, energy)}, noise ${noise.value}. ${tonight.replaceFirstChar { it.uppercase() }}." }
    return Scene(moment, saw, options.distinctBy { it.first }.toMap())
}

internal fun RaidGame.scene(): Scene {
    summary?.let { return Scene(snapshot, "${snapshot.state.survivor.name} is dead.", afterDeath(it)) }
    val options = with(view) {
        (subjects + listOfNotNull(prize) + ways + lures + packItems + floorItems).flatMap { subject ->
            val name = subject.label?.let { "${subject.title} $it" } ?: subject.title
            subject.choices.map { it.action to Option("$name: ${it.name}", it.chance) }
        }
    }
    val saw = with(view) {
        val dead = subjects.filter { it.foe != null }.map { "${it.title} ${it.label.orEmpty()} (${it.foe!!.health} of ${it.foe.most}): ${it.foe.next}" }
        val here = plan.rooms.firstOrNull { it.here }?.name
        (listOf("${listOfNotNull(building, here).joinToString(", ")}. ${body(health, energy)}, noise ${noise.value}, ${hour.left} turns to the hour") + dead + listOfNotNull(warning)).joinToString(". ") { it.trimEnd('.') } + "."
    }
    return Scene(snapshot, saw, options.distinctBy { it.first }.toMap())
}

private fun body(health: Meter, energy: Meter) = "Health ${health.value} of ${health.max}, energy ${energy.value} of ${energy.max}"

/** Nobody moves in when there is no home left. */
private fun afterDeath(summary: RunSummary): Map<GameAction, Option> = if (summary.home != null) emptyMap() else mapOf(HomeAction.MoveIn to Option("Somebody else moves in", null))
