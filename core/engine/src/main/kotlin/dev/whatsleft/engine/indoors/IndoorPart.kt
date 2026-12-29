package dev.whatsleft.engine.indoors

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemUse
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.Moment
import dev.whatsleft.engine.Part
import dev.whatsleft.engine.Turn
import dev.whatsleft.engine.fight.changeStand
import dev.whatsleft.engine.fight.crowd
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.gear.fillEmptyHands
import dev.whatsleft.engine.gear.quietened
import dev.whatsleft.engine.gear.takeOneFromPack
import dev.whatsleft.engine.jsonFor
import dev.whatsleft.engine.limitsOf
import dev.whatsleft.engine.minusStack
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.raid.find
import dev.whatsleft.engine.raid.nextHour
import dev.whatsleft.engine.raid.of
import dev.whatsleft.engine.restore
import dev.whatsleft.engine.room
import dev.whatsleft.engine.skill
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Mood
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.Room
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.SearchCare
import dev.whatsleft.model.SearchState
import dev.whatsleft.model.Searching
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.SurvivorId

/** Searching, waiting and whatever else takes whole turns. */
internal object IndoorPart : Part<IndoorAction>(IndoorAction::class) {
    override val written = jsonFor<IndoorAction, IndoorEvent>()

    override fun offers(moment: Moment, state: GameState, content: GameContent): List<IndoorAction> {
        val crowd = state.raid.crowd ?: return emptyList()
        if (moment != Moment.RAID && moment != Moment.FIGHT) return emptyList()
        val fights = moment == Moment.FIGHT
        val ground = content.groundOf(state.raid)
        return buildList {
            // In a fight a turn of work takes the whole turn. Out of it, what is left of this one just passes.
            for ((who, stand) in crowd.people) if (!fights || stand.actions == content.rules.fight.actions) {
                ground.roomAt(stand.at)?.let { room -> room.careLeft().forEach { add(IndoorAction.Search(who, it)) } }
                for (item in state.people.getValue(who).useful(content)) {
                    // Whatever takes longer would only be broken off.
                    if (!fights || content.use(item).turns <= 1) add(IndoorAction.Use(who, item))
                }
            }
            if (fights) return@buildList
            add(IndoorAction.Wait)
            val isKnown = crowd.people.values.all { stand -> ground.roomAt(stand.at)?.search.let { it != null && it != SearchState.UNTOUCHED } }
            if (isKnown && crowd.inView(ground).none { it.mood != Mood.ASLEEP }) add(IndoorAction.LieLow)
        }
    }

    /** All the turns and all the noise, if nothing stops it. */
    override fun cost(action: IndoorAction, state: GameState, content: GameContent): ActionCost = when (action) {
        is IndoorAction.Search -> {
            val room = checkNotNull(content.groundOf(state.raid).roomAt(checkNotNull(state.raid.crowd).people.getValue(action.who).at))
            val whole = content.searchCost(action.care, state.people.getValue(action.who))
            room.searching?.let { ActionCost(it.finds.size, it.noise - it.noise * (it.turns - it.finds.size) / it.turns) } ?: whole
        }
        is IndoorAction.Use -> content.use(action.item).let { content.quietened(ActionCost(it.turns, it.noise), state.people.getValue(action.who)) }
        is IndoorAction.LieLow, is IndoorAction.Wait -> ActionCost(state.nextHour(content.rules.hour) - state.turn, noise = 0)
    }

    override fun Draft.perform(action: IndoorAction, turn: Turn) {
        val content = turn.content
        val cost = cost(action, state, content)
        val random = turn.random.combat
        when (action) {
            is IndoorAction.Search -> {
                val here = checkNotNull(content.groundOf(raid).roomAt(crowd.people.getValue(action.who).at)).id
                if (raid.room(here).searching == null) begin(here, action.care, cost, content, turn.random.loot)
                work(cost.turns, action.who, content, random) { searchOn(here, action.who, content) }
            }
            is IndoorAction.Use -> work(cost.turns, action.who, content, random) { part ->
                makeNoise(action.who, share(cost.noise, cost.turns, part))
                // Until the last turn nothing is used up, and nothing works.
                if (part == cost.turns - 1) asSomebody(action.who) {
                    takeOneFromPack(action.item)
                    content.use(action.item).let { restore(it.health, it.energy, content) }
                }
            }
            is IndoorAction.Wait -> work(cost.turns, who = null, content, random) {}
            is IndoorAction.LieLow -> {
                val hush = content.rules.noise.fallsLyingLow
                work(cost.turns, who = null, content, random, hides(state, content), hush) {}
            }
        }
    }

    /**
     * So many [turns] of the same, one after the other, until they are over or something stops them. When somebody else still has
     * something to do in a fight, the turn isn't over yet.
     */
    private fun Draft.work(turns: Int, who: SurvivorId?, content: GameContent, random: RandomStream, hide: Boolean = false, hush: Int = 0, each: Draft.(part: Int) -> Unit) {
        val whole = content.rules.fight.actions
        fun ended(stop: IndoorEvent.Stopped?, left: Int): Boolean {
            if (stop != null) record(stop.copy(turnsLeft = left))
            return stop != null || raid.status != RaidStatus.ACTIVE
        }
        val began = if (who == null) crowd.people.values.any { it.actions < whole } else crowd.people.getValue(who).actions < whole
        if (began && who != null && ended(passTurn(content, random), turns)) return
        for (part in 0..<turns) {
            val before = Look(state, content.groundOf(raid))
            each(part)
            if (who != null) {
                changeStand(who) { it.copy(actions = 0, guards = false) }
                if (isFight(state, content) && crowd.people.values.any { it.actions > 0 }) return
            }
            val left = turns - part - 1
            val stop = passTurn(content, random, before, hide, hush) ?: IndoorEvent.Stopped(Interruption.FIGHT, by = null, left).takeIf { left > 0 && before.coming.isNotEmpty() }
            if (ended(stop, left)) return
        }
    }

    /** What is found, and in which turn, is decided here. Stopping and going on changes nothing about it. */
    private fun Draft.begin(here: RoomId, care: SearchCare, cost: ActionCost, content: GameContent, random: RandomStream) {
        val percent = content.rules.actions.of(care).findsPercent
        val finds = List(cost.turns) { mutableListOf<ItemStack>() }
        for (stack in raid.room(here).loot) {
            val found = (1..stack.count).count { random.nextInt(100) < percent }
            if (found > 0) finds[random.nextInt(finds.size)] += stack.copy(count = found)
        }
        changeRoom(here) { it.copy(searching = Searching(care, cost.turns, cost.noise, finds)) }
    }

    private fun Draft.searchOn(here: RoomId, who: SurvivorId, content: GameContent) {
        val search = checkNotNull(raid.room(here).searching)
        val part = search.turns - search.finds.size
        makeNoise(who, share(search.noise, search.turns, part))
        val ground = content.groundOf(raid)
        // Nobody sleeps through that.
        hear(content) { it.mood == Mood.ASLEEP && ground.roomAt(it.at)?.id == here }
        val found = search.finds.first()
        changeRoom(here) { room -> room.copy(searching = search.copy(finds = search.finds.drop(1)), loot = found.fold(room.loot) { loot, stack -> loot.minusStack(stack) }) }
        asSomebody(who) {
            found.forEach { find(it, content, here) }
            fillEmptyHands(content)
        }
        if (search.finds.size > 1) return
        changeRoom(here) { it.copy(searching = null, search = if (search.care == SearchCare.CAREFUL) SearchState.SEARCHED_CAREFULLY else SearchState.SEARCHED_FAST) }
        record(RaidEvent.RoomSearched(here, search.care))
    }

    /** One that was begun is finished first. After a fast one there can be a careful one. */
    private fun Room.careLeft(): List<SearchCare> = searching?.let { listOf(it.care) } ?: when (search) {
        SearchState.UNTOUCHED -> listOf(SearchCare.CAREFUL, SearchCare.FAST)
        SearchState.SEARCHED_FAST -> listOf(SearchCare.CAREFUL)
        SearchState.SEARCHED_CAREFULLY -> emptyList()
    }

    /** What would do them some good now. */
    private fun Survivor.useful(content: GameContent): List<ItemTypeId> {
        val most = content.limitsOf(this)
        return pack.map { it.item }.filter { item -> content.items.getValue(item).use.let { it != null && (it.health > 0 && health < most.health || it.energy > 0 && energy < most.energy) } }
    }

    private fun GameContent.use(item: ItemTypeId): ItemUse = checkNotNull(items.getValue(item).use)
}

private fun GameContent.searchCost(care: SearchCare, person: Survivor): ActionCost {
    val quicker = if (care == SearchCare.CAREFUL) skill(person) { quickerSearch } else 0
    return quietened(rules.actions.of(care).let { ActionCost((it.turns - quicker).coerceAtLeast(1), it.noise) }, person)
}

/** The noise of one [part] of something that makes so much [noise] in all its [turns]. */
private fun share(noise: Int, turns: Int, part: Int): Int = noise * (part + 1) / turns - noise * part / turns

/** Whether the noise is low enough by the time the hour strikes. */
internal fun hides(state: GameState, content: GameContent): Boolean {
    val rules = content.rules
    val turns = state.turn + 1..state.nextHour(rules.hour)
    val falls = turns.sumOf { turn -> rules.noise.fallsLyingLow + if (turn % rules.noise.fallsEveryTurns == 0) rules.noise.fallsBy else 0 }
    return state.raid.noise - falls < rules.hour.hidesUnder
}

/** It is heard when the turn is over. */
internal fun Draft.makeNoise(who: SurvivorId, noise: Int) = changeStand(who) { it.copy(noise = it.noise + noise) }
