package dev.whatsleft.engine.indoors

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.Bell
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.ItemUse
import dev.whatsleft.content.Product
import dev.whatsleft.engine.raid.featureOf
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.Moment
import dev.whatsleft.engine.Part
import dev.whatsleft.engine.Price
import dev.whatsleft.engine.Toll
import dev.whatsleft.engine.Turn
import dev.whatsleft.engine.fight.Scene
import dev.whatsleft.engine.fight.changeCrowd
import dev.whatsleft.engine.fight.changeStand
import dev.whatsleft.engine.fight.crowd
import dev.whatsleft.engine.fight.goAllTheWay
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.fight.letGo
import dev.whatsleft.engine.fight.walk
import dev.whatsleft.engine.gear.GearEvent
import dev.whatsleft.engine.goal.aimFor
import dev.whatsleft.engine.goal.dropGoal
import dev.whatsleft.engine.gear.canMake
import dev.whatsleft.engine.gear.drop
import dev.whatsleft.engine.gear.fillEmptyHands
import dev.whatsleft.engine.gear.hold
import dev.whatsleft.engine.gear.quietened
import dev.whatsleft.engine.gear.roomFor
import dev.whatsleft.engine.gear.take
import dev.whatsleft.engine.gear.takeOff
import dev.whatsleft.engine.gear.takeOneFromPack
import dev.whatsleft.engine.gear.wear
import dev.whatsleft.engine.jsonFor
import dev.whatsleft.engine.jsonForEvents
import dev.whatsleft.engine.limitsOf
import dev.whatsleft.engine.minusStack
import dev.whatsleft.engine.passage
import dev.whatsleft.engine.pay
import dev.whatsleft.engine.plusStack
import dev.whatsleft.engine.priceOf
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.raid.find
import dev.whatsleft.engine.raid.nextHour
import dev.whatsleft.engine.raid.of
import dev.whatsleft.engine.restore
import dev.whatsleft.engine.room
import dev.whatsleft.engine.skill
import dev.whatsleft.engine.walking.Ground
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Lure
import dev.whatsleft.model.MOST_IN_A_TEAM
import dev.whatsleft.model.Mood
import dev.whatsleft.model.Noise
import dev.whatsleft.model.Pace
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.Room
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.SearchCare
import dev.whatsleft.model.SearchState
import dev.whatsleft.model.Searching
import dev.whatsleft.model.Sound
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.SurvivorId
import kotlinx.serialization.modules.SerializersModule

/** Searching, waiting and whatever else takes whole turns. */
internal object IndoorPart : Part<IndoorAction>(IndoorAction::class) {
    override val written = SerializersModule {
        include(jsonFor<IndoorAction, IndoorEvent>())
        include(jsonForEvents<RaidEvent>())
    }

    override fun offers(moment: Moment, state: GameState, content: GameContent): List<IndoorAction> {
        val crowd = state.raid.crowd ?: return emptyList()
        if (moment != Moment.RAID && moment != Moment.FIGHT) return emptyList()
        val fights = moment == Moment.FIGHT
        val ground = content.groundOf(state.raid)
        return buildList {
            for ((who, stand) in crowd.people) {
                val person = state.people.getValue(who)
                // In a fight a turn of work takes the whole turn. Out of it, what is left of this one just passes.
                if (!fights || stand.actions == content.rules.fight.actions) addAll(longDeeds(person, fights, state, content, ground))
                if (!fights || stand.actions > 0) addAll(quickDeeds(person, fights, state, content, ground))
                addAll(doors(person, fights, state, content, ground))
            }
            if (fights) return@buildList
            add(IndoorAction.Wait)
            val isKnown = crowd.people.values.all { stand -> ground.roomAt(stand.at)?.search.let { it != null && it != SearchState.UNTOUCHED } }
            if (isKnown && crowd.inView(ground).none { it.mood != Mood.ASLEEP }) add(IndoorAction.LieLow)
        }
    }

    /** A search that begins somewhere is the same search. */
    override fun allows(action: IndoorAction, moment: Moment, state: GameState, content: GameContent): Boolean {
        if (action !is IndoorAction.Search || action.room == null) return super.allows(action, moment, state, content)
        val stand = state.raid.crowd?.people?.get(action.who) ?: return false
        val room = content.groundOf(state.raid).roomAt(stand.at)
        return room?.id == action.room && (action.first == null || action.first in room.furniture.indices) && super.allows(IndoorAction.Search(action.who, action.care), moment, state, content)
    }

    /** Everything that takes whole turns where they stand. */
    private fun longDeeds(person: Survivor, fights: Boolean, state: GameState, content: GameContent, ground: Ground): List<IndoorAction> = buildList {
        val who = person.id
        val room = ground.roomAt(checkNotNull(state.raid.crowd).people.getValue(who).at)
        room?.careLeft()?.forEach { add(IndoorAction.Search(who, it)) }
        if (state.raid.building.prize.let { it.room == room?.id && !it.opened }) add(IndoorAction.OpenPrize(who))
        if (content.canUseFeature(state, who, ground) && content.featureCost(state.raid).turns > 0) add(IndoorAction.UseFeature(who))
        // Whatever takes longer than a turn in a fight would only be broken off, and nothing of it would be left.
        for (item in person.useful(content)) if (!fights || content.use(item).turns <= 1) add(IndoorAction.Use(who, item))
        for (recipe in content.recipes.values) if (recipe.makes !is Product.Barricade && person.canMake(recipe) && (!fights || recipe.turns <= 1)) add(IndoorAction.Make(who, recipe.id))
        if (fights) return@buildList
        for (item in person.pack.map { it.item }) if (ItemTag.CLOTHING in content.items.getValue(item).tags && item !in person.worn) add(IndoorAction.Wear(who, item))
        for (item in person.worn) if (content.items.getValue(item).armor != null) add(IndoorAction.TakeOff(who, item))
    }

    /** Everything that takes one action, or none. */
    private fun quickDeeds(person: Survivor, fights: Boolean, state: GameState, content: GameContent, ground: Ground): List<IndoorAction> = buildList {
        val who = person.id
        val room = ground.roomAt(checkNotNull(state.raid.crowd).people.getValue(who).at)
        if (content.canUseFeature(state, who, ground) && content.featureCost(state.raid).turns == 0) add(IndoorAction.UseFeature(who))
        for (item in person.pack.map { it.item }) if (content.items.getValue(item).attack != null && item != person.inHand) add(IndoorAction.Hold(who, item))
        if (room != null && room.furniture.any { content.furniture.getValue(it.type).topples }) {
            val scene = Scene(state, content, ground, who, fights)
            room.furniture.forEachIndexed { index, _ -> if (scene.standToPull(room, index, checkNotNull(state.raid.crowd), content, ground) != null) add(IndoorAction.PullOver(who, room.id, index)) }
        }
        if (Scene(state, content, ground, who, fights).standToTalk(checkNotNull(state.raid.crowd), ground) != null && state.raid.team.size < MOST_IN_A_TEAM) {
            add(IndoorAction.BringAlong(who))
            add(IndoorAction.LeaveBehind(who))
        }
        if (fights) return@buildList
        for (stack in person.pack) add(IndoorAction.Drop(who, stack.item))
        for (stack in room?.floor.orEmpty()) if (content.roomFor(person, stack.item) > 0) add(IndoorAction.PickUp(who, stack.item))
    }

    /** At the doors and windows of the room they are in. */
    private fun doors(person: Survivor, fights: Boolean, state: GameState, content: GameContent, ground: Ground): List<IndoorAction> {
        val crowd = checkNotNull(state.raid.crowd)
        val stand = crowd.people.getValue(person.id)
        val room = ground.roomAt(stand.at)?.id ?: return emptyList()
        val scene = Scene(state, content, ground, person.id, fights)
        return state.raid.building.passages.filter { it.from == room || it.to == room }.flatMap { way ->
            content.doorDeeds(way, person, crowd, ground).filter { deed ->
                (deed.isQuick() || !fights || stand.actions == content.rules.fight.actions) && scene.standAt(way, deed.isQuick(), fights, ground) != null
            }
        }
    }

    /** All the turns that are left of it and their noise, if nothing stops it. What takes only an action has none. */
    override fun cost(action: IndoorAction, state: GameState, content: GameContent): ActionCost {
        if (action !is IndoorAction.Deed) return ActionCost(state.nextHour(content.rules.hour) - state.turn, noise = 0)
        val person = state.people.getValue(action.who)
        val costs = content.rules.actions
        val nothing = ActionCost(turns = 0, noise = 0)
        return when (action) {
            is IndoorAction.Search -> {
                val room = checkNotNull(content.groundOf(state.raid).roomAt(checkNotNull(state.raid.crowd).people.getValue(action.who).at))
                room.searching?.let { ActionCost(it.turns, it.noise).less(it.turns - it.finds.size) } ?: content.searchCost(action.care, person)
            }
            is IndoorAction.Use -> content.use(action.item).let { content.quietened(ActionCost(it.turns, it.noise), person) }
            is IndoorAction.Make -> content.recipes.getValue(action.recipe).let { content.quietened(ActionCost(it.turns, it.noise), person) }
            is IndoorAction.OpenPrize -> content.quietened(content.prizeCost(state.raid), person)
            is IndoorAction.UseFeature -> content.featureCost(state.raid)
            is IndoorAction.Wear -> costs.wear
            is IndoorAction.TakeOff -> costs.takeOff
            is IndoorAction.Hold, is IndoorAction.Drop, is IndoorAction.PickUp, is IndoorAction.BringAlong, is IndoorAction.LeaveBehind -> nothing
            is IndoorAction.PullOver -> ActionCost(turns = 0, content.rules.fight.topple.noise)
            is IndoorAction.AtDoor -> content.doorCost(action, state.raid, person)
        }
    }

    override fun price(action: IndoorAction, state: GameState, content: GameContent): Price =
        if (action is IndoorAction.Force) priceOf(content.rules.energyCosts.forceDoor, state.people.getValue(action.who)) else Price(energy = 0, health = 0)

    /** Whoever does it pays for it, and only once they are there. */
    override fun toll(action: IndoorAction): Toll? = null

    override fun Draft.perform(action: IndoorAction, turn: Turn) {
        val content = turn.content
        val random = turn.random.combat
        val ground = content.groundOf(raid)
        val before = Look(state, ground)
        loseSight(before)
        if (action !is IndoorAction.Deed) {
            crowd.people.keys.forEach(::dropGoal)
            val turns = cost(action, state, content).turns
            return if (action is IndoorAction.LieLow) work(turns, who = null, content, random, hides(state, content), content.rules.noise.fallsLyingLow) {} else work(turns, who = null, content, random) {}
        }
        val who = action.who
        if (action !is IndoorAction.Drop) {
            letGo(who)
            dropGoal(who)
        }
        if (!goThere(action, content, ground, random)) return
        val cost = cost(action, state, content)
        val isLong = cost.turns > 0
        if (!isLong) {
            if (action !is IndoorAction.Drop && crowd.people.getValue(who).actions == 0) {
                // Somebody else still has something left of this turn, and this one hasn't.
                passTurn(content, random, before)?.let { return record(it) }
                if (raid.status != RaidStatus.ACTIVE) return
            }
            // Whoever leaves isn't here any more afterwards.
            if (action !is IndoorAction.Drop) changeStand(who) { it.copy(actions = it.actions - 1, guards = false) }
            if (action !is IndoorAction.UseFeature) makeNoise(who, cost.noise, soundOf(action, content))
            doQuickly(action, content)
            return endIfDone(content, random, before)
        }
        asSomebody(who) { pay(price(action, state, content), Toll.DEED) }
        if (action is IndoorAction.Search) {
            val here = checkNotNull(content.groundOf(raid).roomAt(crowd.people.getValue(who).at)).id
            if (raid.room(here).searching == null) begin(here, action, cost, content, turn.random.loot) else action.first?.let(raid.room(here).furniture::getOrNull)?.let { thing ->
                changeRoom(here) { it.copy(searching = it.searching?.run { copy(stops = stops.from(thing.box)) }) }
            }
            return work(cost.turns, who, content, random) { searchOn(here, who, content) }
        }
        work(cost.turns, who, content, random) { part ->
            makeNoise(who, share(cost.noise, cost.turns, part), soundOf(action, content))
            workOn(action, isLast = part == cost.turns - 1, content, random)
        }
    }

    private fun Draft.soundOf(action: IndoorAction.Deed, content: GameContent): Sound = when (action) {
        is IndoorAction.SmashWindow -> Sound.GLASS
        is IndoorAction.AtDoor, is IndoorAction.Leave -> Sound.DOOR
        is IndoorAction.PullOver -> Sound.CRASH
        is IndoorAction.UseFeature -> if (content.featureOf(raid) is Bell) Sound.BELL else Sound.WORK
        else -> Sound.WORK
    }

    /** Whether they stand where it can be done, once they have walked there if they had to. */
    private fun Draft.goThere(action: IndoorAction.Deed, content: GameContent, ground: Ground, random: RandomStream): Boolean {
        val fights = isFight(state, content)
        val scene = Scene(state, content, ground, action.who, fights)
        val to = when (action) {
            is IndoorAction.AtDoor -> scene.standAt(raid.passage(action.door), action.isQuick(), fights, ground)
            is IndoorAction.PullOver -> scene.standToPull(raid.room(action.room), action.index, crowd, content, ground)
            is IndoorAction.BringAlong, is IndoorAction.LeaveBehind -> scene.standToTalk(crowd, ground)
            else -> return true
        }
        if (to == null || to == scene.stand.at) return to != null
        if (!fights) {
            aimFor(action)
            return goAllTheWay(action.who, Pace.WALK, content, random) { to }.also { if (it) dropGoal(action.who) }
        }
        walk(action.who, scene.ways(Pace.WALK).pathTo(to), Pace.WALK, actions = 1, content)
        return true
    }

    private fun Draft.doQuickly(action: IndoorAction.Deed, content: GameContent) {
        when (action) {
            is IndoorAction.Hold -> asSomebody(action.who) { hold(action.item) }
            is IndoorAction.Drop -> inTheirRoom(action.who, content) { drop(action.item) }
            is IndoorAction.PickUp -> inTheirRoom(action.who, content) { take(action.item, content) }
            is IndoorAction.PullOver -> pullOver(action, content)
            is IndoorAction.BringAlong -> bringAlong(content)
            is IndoorAction.LeaveBehind -> leaveBehind()
            is IndoorAction.UseFeature -> shootIntoTheGas(action.who, content)
            is IndoorAction.AtDoor -> workAtDoor(action, isLast = true, content)
            else -> error("$action takes whole turns")
        }
    }

    /** One turn of it. What is made in the hands comes to nothing before the last one. */
    private fun Draft.workOn(action: IndoorAction.Deed, isLast: Boolean, content: GameContent, random: RandomStream) {
        when (action) {
            is IndoorAction.Use -> if (isLast) asSomebody(action.who) {
                takeOneFromPack(action.item)
                content.use(action.item).let { restore(it.health, it.energy, content) }
            }
            is IndoorAction.Make -> if (isLast) make(action, content)
            is IndoorAction.Wear -> if (isLast) asSomebody(action.who) { wear(action.item, content) }
            is IndoorAction.TakeOff -> if (isLast) asSomebody(action.who) { takeOff(action.item) }
            is IndoorAction.OpenPrize -> openPrize(action.who, isLast, content)
            is IndoorAction.UseFeature -> if (isLast) useFeature(action.who, content, random)
                else changeRaid { it.copy(building = it.building.copy(feature = it.building.feature?.run { copy(worked = worked + 1) })) }
            is IndoorAction.AtDoor -> workAtDoor(action, isLast, content)
            else -> error("$action has its own way")
        }
    }

    /** Everything in it is found for certain. Nobody in the room sleeps through it. */
    private fun Draft.openPrize(who: SurvivorId, isLast: Boolean, content: GameContent) {
        val prize = raid.building.prize
        val ground = content.groundOf(raid)
        hear(content) { it.mood == Mood.ASLEEP && ground.roomAt(it.at)?.id == prize.room }
        if (!isLast) return changeRaid { it.copy(building = it.building.copy(prize = prize.copy(forced = prize.forced + 1))) }
        changeRaid { it.copy(building = it.building.copy(prize = prize.copy(holds = emptyList(), opened = true))) }
        record(RaidEvent.PrizeOpened(prize.room))
        asSomebody(who) {
            prize.holds.forEach { find(it, content, prize.room) }
            fillEmptyHands(content)
        }
    }

    private fun Draft.make(action: IndoorAction.Make, content: GameContent) {
        val recipe = content.recipes.getValue(action.recipe)
        val at = crowd.people.getValue(action.who).at
        val room = checkNotNull(content.groundOf(raid).roomAt(at)).id
        asSomebody(action.who) { for (part in recipe.uses) repeat(part.count) { takeOneFromPack(part.item) } }
        record(GearEvent.Crafted(recipe.id, room, door = null))
        when (val made = recipe.makes) {
            is Product.Lure -> {
                // Counted from the end of this turn.
                val from = state.turn + 1 + made.goesOffAfterTurns
                changeRaid { it.copy(lures = it.lures + Lure(room, made.noise, from, from + made.lastsTurns, at)) }
            }
            is Product.Item -> changePerson(action.who) { it.copy(pack = it.pack.plusStack(ItemStack(made.item, 1))) }
            is Product.Barricade -> error("Boards go up at a door")
        }
    }

    /** The rules for what lies on the floor ask where you are. Here it is where [who] is. */
    private fun Draft.inTheirRoom(who: SurvivorId, content: GameContent, rules: Draft.() -> Unit) {
        val yours = raid.room
        val theirs = checkNotNull(content.groundOf(raid).roomAt(crowd.people.getValue(who).at)).id
        changeRaid { it.copy(room = theirs) }
        asSomebody(who, rules)
        changeRaid { it.copy(room = yours) }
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
    private fun Draft.begin(here: RoomId, action: IndoorAction.Search, cost: ActionCost, content: GameContent, random: RandomStream) {
        val percent = content.rules.actions.of(action.care).findsPercent
        val finds = List(cost.turns) { mutableListOf<ItemStack>() }
        for (stack in raid.room(here).loot) {
            val found = (1..stack.count).count { random.nextInt(100) < percent }
            if (found > 0) finds[random.nextInt(finds.size)] += stack.copy(count = found)
        }
        val stops = roundOf(raid.room(here), action.who, cost.turns, action.first, content, content.groundOf(raid))
        changeRoom(here) { it.copy(searching = Searching(action.care, cost.turns, cost.noise, finds, stops)) }
    }

    private fun Draft.searchOn(here: RoomId, who: SurvivorId, content: GameContent) {
        val search = checkNotNull(raid.room(here).searching)
        val part = search.turns - search.finds.size
        makeNoise(who, share(search.noise, search.turns, part), Sound.SEARCH)
        val ground = content.groundOf(raid)
        // Nobody sleeps through that.
        hear(content) { it.mood == Mood.ASLEEP && ground.roomAt(it.at)?.id == here }
        val found = search.finds.first()
        changeRoom(here) { room -> room.copy(searching = search.copy(finds = search.finds.drop(1), stops = search.stops.drop(1)), loot = found.fold(room.loot) { loot, stack -> loot.minusStack(stack) }) }
        val stops = search.stops.firstOrNull().orEmpty()
        var walked = 0
        for ((index, stop) in stops.withIndex()) {
            walked = workAt(stop, who, content, walked)
            asSomebody(who) { found.filterIndexed { find, _ -> find % stops.size == index }.forEach { find(it, content, here) } }
        }
        asSomebody(who) {
            if (stops.isEmpty()) found.forEach { find(it, content, here) }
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
internal fun share(noise: Int, turns: Int, part: Int): Int = noise * (part + 1) / turns - noise * part / turns

/** Whether the noise is low enough by the time the hour strikes. What will go off until then is counted in. Nobody has to hide once the raid is over. */
internal fun hides(state: GameState, content: GameContent): Boolean =
    state.raid.crowd != null && content.noiseAhead(state, ActionCost(state.nextHour(content.rules.hour) - state.turn, noise = 0), content.rules.noise.fallsLyingLow).to < content.rules.hour.hidesUnder

/** It is heard when the turn is over. */
internal fun Draft.makeNoise(who: SurvivorId, noise: Int, what: Sound) {
    changeStand(who) { it.copy(noise = it.noise + noise) }
    tellNoise(who, noise, what)
}

/** For something that isn't heard where they stand. */
internal fun Draft.tellNoise(who: SurvivorId, noise: Int, what: Sound) {
    if (noise <= 0) return
    changeCrowd { it.copy(lastNoise = Noise(what, who)) }
    record(RaidEvent.NoiseMade(who, noise, what))
}
