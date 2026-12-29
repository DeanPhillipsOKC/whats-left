package dev.whatsleft.app.raid

import dev.whatsleft.app.home.HomeGame
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemTag
import dev.whatsleft.engine.gear.GearAction
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.town.TownAction

/** At the door of the first building on the first day. */
internal fun RaidGame.Companion.start(content: GameContent, seed: Long): RaidGame = HomeGame.start(content, seed).out(content)

/** Learns what there is to learn, eats when it helps, and goes to one of the places, after a night if it has to be. */
internal fun HomeGame.out(content: GameContent, place: Int = 0): RaidGame {
    var home = this
    while (true) {
        val legal = home.view.deeds.mapNotNull { it.choice?.action }
        val eat = legal.firstOrNull { it is GearAction.UseItem && ItemTag.FOOD in content.items.getValue(it.item).tags }.takeIf { home.view.energy.value <= 5 }
        val places = legal.filterIsInstance<TownAction.GoOut>()
        val action = legal.firstOrNull { it is HomeAction.Learn } ?: eat ?: if (places.isEmpty()) HomeAction.Sleep else places[place % places.size]
        if (action is TownAction.GoOut) return checkNotNull(home.goOut(action))
        home = home.after(action)
    }
}

/** At the next door for whoever got out, and the same game for everybody else. */
internal fun RaidGame.onward(content: GameContent, place: Int = 0): RaidGame = if (isOut) HomeGame.back(this, content).out(content, place) else this
