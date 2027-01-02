package dev.whatsleft.engine.indoors

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.Bell
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Gas
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.ItemUse
import dev.whatsleft.content.Product
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.Moment
import dev.whatsleft.engine.Part
import dev.whatsleft.engine.Price
import dev.whatsleft.engine.Toll
import dev.whatsleft.engine.Turn
import dev.whatsleft.engine.fight.bitersOf
import dev.whatsleft.engine.fight.changeCrowd
import dev.whatsleft.engine.fight.changeStand
import dev.whatsleft.engine.fight.crowd
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.fight.notices
import dev.whatsleft.engine.fight.walk
import dev.whatsleft.engine.fight.thudAt
import dev.whatsleft.engine.gear.GearEvent
import dev.whatsleft.engine.gear.canMake
import dev.whatsleft.engine.gear.change
import dev.whatsleft.engine.gear.drop
import dev.whatsleft.engine.gear.fillEmptyHands
import dev.whatsleft.engine.gear.leave
import dev.whatsleft.engine.gear.quietened
import dev.whatsleft.engine.gear.roomFor
import dev.whatsleft.engine.gear.take
import dev.whatsleft.engine.gear.takeOneFromPack
import dev.whatsleft.engine.gear.undress
import dev.whatsleft.engine.gear.useAtOnce
import dev.whatsleft.engine.helpTurns
import dev.whatsleft.engine.jsonFor
import dev.whatsleft.engine.jsonForEvents
import dev.whatsleft.engine.limitsOf
import dev.whatsleft.engine.minusStack
import dev.whatsleft.engine.order.Toward
import dev.whatsleft.engine.order.follow
import dev.whatsleft.engine.passage
import dev.whatsleft.engine.pay
import dev.whatsleft.engine.plusStack
import dev.whatsleft.engine.priceOf
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.raid.featureOf
import dev.whatsleft.engine.raid.find
import dev.whatsleft.engine.raid.nextHour
import dev.whatsleft.engine.raid.of
import dev.whatsleft.engine.restore
import dev.whatsleft.engine.room
import dev.whatsleft.engine.skill
import dev.whatsleft.engine.useBy
import dev.whatsleft.engine.walking.Ground
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Lure
import dev.whatsleft.model.MOST_IN_A_TEAM
import dev.whatsleft.model.Mood
import dev.whatsleft.model.Noise
import dev.whatsleft.model.Order
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.Room
import dev.whatsleft.model.SearchCare
import dev.whatsleft.model.SearchState
import dev.whatsleft.model.Searching
import dev.whatsleft.model.Sound
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.SurvivorId
import kotlinx.serialization.modules.SerializersModule

/** Searching, waiting and whatever else there is to do. */
internal object IndoorPart : Part<IndoorAction>(IndoorAction::class) {
    override val written = SerializersModule {
        include(jsonFor<IndoorAction, IndoorEvent>())
        include(jsonForEvents<RaidEvent>())
    }

    /** What is close by. [allows] also knows what somebody has to walk to another room for. */
    override fun offers(moment: Moment, state: GameState, content: GameContent): List<IndoorAction> {
        val crowd = state.raid.crowd ?: return emptyList()
        if (moment != Moment.RAID && moment != Moment.FIGHT || state.you !in crowd.people) return emptyList()
        val fights = moment == Moment.FIGHT
        val ground = content.groundOf(state.raid)
        val you = state.survivor
        val room = ground.roomAt(crowd.people.getValue(you.id).at)
        return buildList {
            addAll(rightHere(you, fights, state, content, ground))
            addAll(closeBy(you, room, state, content, ground).filter { Toward(state, content, it).isPossible })
            add(IndoorAction.Wait)
            val others = crowd.people.keys - you.id
            if (others.isNotEmpty()) for (order in Order.entries) for (to in listOf(null) + if (others.size > 1) others.toList() else emptyList()) add(IndoorAction.Shout(order, to))
            if (fights) return@buildList
            if (crowd.dead.none { dead -> crowd.people.filterKeys { it in resting(state) }.values.any { ground.notices(dead, it.at, content.rules.fight.senses) } }) add(IndoorAction.LieLow)
        }
    }

    override fun allows(action: IndoorAction, moment: Moment, state: GameState, content: GameContent): Boolean = when {
        action !is IndoorAction.Deed -> super.allows(action, moment, state, content)
        moment != Moment.RAID && moment != Moment.FIGHT || action.who != state.you || state.raid.crowd?.people?.containsKey(action.who) != true -> false
        else -> Toward(state, content, action).isPossible
    }

    /** Whether it can be done from where they stand. A search that begins somewhere is the same search. */
    fun canDo(action: IndoorAction.Deed, state: GameState, content: GameContent): Boolean {
        val ground = content.groundOf(state.raid)
        val person = state.people.getValue(action.who)
        val room = ground.roomAt(checkNotNull(state.raid.crowd).people.getValue(action.who).at)
        return when (action) {
            is IndoorAction.Search -> room != null && action.care in room.careLeft() && (action.first == null || action.first in room.furniture.indices)
            is IndoorAction.AtDoor -> action in content.doorDeeds(state.raid.passage(action.door), person, checkNotNull(state.raid.crowd), ground)
            // The places for these are only good when it can be done there.
            is IndoorAction.PullOver, is IndoorAction.UseFeature -> true
            is IndoorAction.HelpUp -> checkNotNull(state.raid.crowd).let { crowd -> action.whom in crowd.fallen && crowd.bitersOf(action.who, ground).isEmpty() }
            is IndoorAction.TakePack -> state.raid.packs.getOrNull(action.index)?.pack.orEmpty().any { content.roomFor(person, it.item) > 0 }
            is IndoorAction.BringAlong, is IndoorAction.LeaveBehind -> state.raid.team.size < MOST_IN_A_TEAM
            else -> action in rightHere(person, isFight(state, content), state, content, ground)
        }
    }

    /** Whatever somebody may have to walk to in the same room. */
    private fun closeBy(person: Survivor, room: Room?, state: GameState, content: GameContent, ground: Ground): List<IndoorAction.Deed> = buildList {
        val who = person.id
        if (content.canUseFeature(state, who, ground)) add(IndoorAction.UseFeature(who))
        room?.furniture?.forEachIndexed { index, thing -> if (content.furniture.getValue(thing.type).topples) add(IndoorAction.PullOver(who, room.id, index)) }
        if (state.raid.crowd?.waiting != null) {
            add(IndoorAction.BringAlong(who))
            add(IndoorAction.LeaveBehind(who))
        }
        state.raid.packs.forEachIndexed { index, lost -> if (lost.room == room?.id && lost.pack.isNotEmpty()) add(IndoorAction.TakePack(who, index)) }
        for (whom in state.raid.crowd?.fallen?.keys.orEmpty()) add(IndoorAction.HelpUp(who, whom))
        for (way in state.raid.building.passages) if (room != null && (way.from == room.id || way.to == room.id)) addAll(content.doorDeeds(way, person, checkNotNull(state.raid.crowd), ground))
    }

    /** Everything that nobody has to go anywhere for. */
    private fun rightHere(person: Survivor, fights: Boolean, state: GameState, content: GameContent, ground: Ground): List<IndoorAction.Deed> = buildList {
        val who = person.id
        val room = ground.roomAt(checkNotNull(state.raid.crowd).people.getValue(who).at)
        room?.careLeft()?.forEach { add(IndoorAction.Search(who, it)) }
        if (state.raid.building.prize.let { it.room == room?.id && !it.opened }) add(IndoorAction.OpenPrize(who))
        // Whatever takes longer than a turn in a fight would only be broken off, and nothing of it would be left.
        for (item in person.useful(content)) if (!fights || content.use(item).turns <= 1) add(IndoorAction.Use(who, item))
        for (recipe in content.recipes.values) if (recipe.makes !is Product.Barricade && person.canMake(recipe) && (!fights || recipe.turns <= 1)) add(IndoorAction.Make(who, recipe.id))
        for (item in person.pack.map { it.item }) if (content.items.getValue(item).attack != null && item != person.inHand) add(IndoorAction.Hold(who, item))
        if (fights) return@buildList
        for (item in person.pack.map { it.item }) if (ItemTag.CLOTHING in content.items.getValue(item).tags && item !in person.worn) add(IndoorAction.Wear(who, item))
        for (item in person.worn) if (content.items.getValue(item).armor != null) add(IndoorAction.TakeOff(who, item))
        for (stack in person.pack) add(IndoorAction.Drop(who, stack.item))
        for (stack in room?.floor.orEmpty()) if (content.roomFor(person, stack.item) > 0) add(IndoorAction.PickUp(who, stack.item))
    }

    /** All the turns that are left of it and their noise, if nothing stops it. */
    override fun cost(action: IndoorAction, state: GameState, content: GameContent): ActionCost = when (action) {
        is IndoorAction.Deed -> Toward(state, content, action).cost(content)
        is IndoorAction.Shout -> ActionCost(turns = 0, noise = 0)
        IndoorAction.Wait -> ActionCost(if (isFight(state, content)) 1 else state.nextHour(content.rules.hour) - state.turn, noise = 0)
        IndoorAction.LieLow -> ActionCost(turnsUntilQuiet(state, content), noise = 0)
    }

    /** From where they stand. */
    fun costOf(action: IndoorAction.Deed, state: GameState, content: GameContent): ActionCost {
        val person = state.people.getValue(action.who)
        val costs = content.rules.actions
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
            is IndoorAction.Drop -> ActionCost(turns = 0, noise = 0)
            is IndoorAction.Hold, is IndoorAction.PickUp, is IndoorAction.TakePack, is IndoorAction.BringAlong, is IndoorAction.LeaveBehind -> ActionCost(turns = 1, noise = 0)
            is IndoorAction.HelpUp -> ActionCost((content.helpTurns(person) - (state.raid.crowd?.fallen?.get(action.whom)?.helped ?: 0)).coerceAtLeast(1), noise = 0)
            is IndoorAction.PullOver -> ActionCost(turns = 1, content.rules.fight.topple.noise)
            is IndoorAction.AtDoor -> content.doorCost(action, state.raid, person)
        }
    }

    override fun price(action: IndoorAction, state: GameState, content: GameContent): Price =
        if (action is IndoorAction.Force) priceOf(content.rules.energyCosts.forceDoor, state.people.getValue(action.who)) else Price(energy = 0, health = 0)

    /** Whoever does it pays for it, and only once they are there. */
    override fun toll(action: IndoorAction): Toll? = null

    override fun Draft.perform(action: IndoorAction, turn: Turn) {
        val content = turn.content
        val random = turn.random
        when (action) {
            is IndoorAction.Shout -> shout(action, content)
            is IndoorAction.Wait -> {
                val turns = cost(action, state, content).turns
                follow(action, who = null, Heed.WORKING, content, random) { part, _ -> part == turns - 1 }
            }
            // It goes on until it is quiet, and nobody is on the way here any more.
            is IndoorAction.LieLow -> follow(action, who = null, Heed.HIDING, content, random, hidden = true) { part, _ -> part + 1 >= MOST_TURNS_LOW || crowd.people.values.none { it.job.order == Order.SEARCH } && content.isQuietAfter(1, state) && raid.arrivals.none { it.turn > state.turn } && crowd.inView(content.groundOf(raid)).none { it.goes != null } }
            // It takes no time at all.
            is IndoorAction.Drop -> inTheirRoom(action.who, content) { drop(action.item) }
            is IndoorAction.Deed -> {
                var cost = ActionCost(turns = 0, noise = 0)
                // A shut door ends a fight for a while, and whoever is at it has their eyes on it.
                val heed = if (action is IndoorAction.AtDoor || action is IndoorAction.PullOver) Heed.WALKING else Heed.WORKING
                follow(action, action.who, heed, content, random) { part, walked ->
                    if (part == 0) {
                        cost = costOf(action, state, content)
                        asSomebody(action.who) { pay(price(action, state, content), Toll.DEED) }
                    }
                    if (action is IndoorAction.Search) {
                        if (part == 0) begin(action, cost, content, random.loot)
                        searchOn(action.who, content, walked)
                    } else {
                        // The shot into the gas and whoever leaves tell of their own noise.
                        if (!(action is IndoorAction.UseFeature && content.featureOf(raid) is Gas)) makeNoise(action.who, share(cost.noise, cost.turns, part), soundOf(action, content))
                        workOn(action, isLast = part == cost.turns - 1, content, random.combat)
                    }
                    part == cost.turns - 1
                }
            }
        }
    }

    private fun Draft.soundOf(action: IndoorAction.Deed, content: GameContent): Sound = when (action) {
        is IndoorAction.SmashWindow -> Sound.GLASS
        is IndoorAction.AtDoor, is IndoorAction.Leave -> Sound.DOOR
        is IndoorAction.PullOver -> Sound.CRASH
        is IndoorAction.UseFeature -> if (content.featureOf(raid) is Bell) Sound.BELL else Sound.WORK
        else -> Sound.WORK
    }

    /** One turn of it. What is made in the hands comes to nothing before the last one. */
    private fun Draft.workOn(action: IndoorAction.Deed, isLast: Boolean, content: GameContent, random: RandomStream) {
        when (action) {
            is IndoorAction.Use -> if (isLast) asSomebody(action.who) {
                takeOneFromPack(action.item)
                content.useBy(state.survivor, action.item).let { restore(it.health, it.energy, content) }
            }
            is IndoorAction.Make -> if (isLast) make(action, content)
            is IndoorAction.Wear -> if (isLast) inTheirRoom(action.who, content) { change(action.item, content) }
            is IndoorAction.TakeOff -> if (isLast) inTheirRoom(action.who, content) { undress(action.item, content) }
            is IndoorAction.OpenPrize -> openPrize(action.who, isLast, content)
            is IndoorAction.UseFeature -> if (content.featureOf(raid) is Gas) shootIntoTheGas(action.who, content) else if (isLast) useFeature(action.who, content, random)
                else changeRaid { it.copy(building = it.building.copy(feature = it.building.feature?.run { copy(worked = worked + 1) })) }
            is IndoorAction.AtDoor -> workAtDoor(action, isLast, content)
            is IndoorAction.Hold -> inTheirRoom(action.who, content) { change(action.item, content) }
            is IndoorAction.PickUp -> inTheirRoom(action.who, content) { take(action.item, content) }
            is IndoorAction.TakePack -> takePack(action, content)
            is IndoorAction.HelpUp -> helpUp(action.whom, action.who, content)
            is IndoorAction.PullOver -> pullOver(action, content)
            is IndoorAction.BringAlong -> bringAlong()
            is IndoorAction.LeaveBehind -> leaveBehind()
            is IndoorAction.Search, is IndoorAction.Drop -> error("$action has its own way")
        }
    }

    /** Everything in it is found for certain. Nobody in the room sleeps through it. */
    private fun Draft.openPrize(who: SurvivorId, isLast: Boolean, content: GameContent) {
        val prize = raid.building.prize
        val ground = content.groundOf(raid)
        hear(content) { it.mood == Mood.ASLEEP && ground.roomAt(it.at)?.id == prize.room }
        thudAt(crowd.people.getValue(who).at)
        if (!isLast) return changeRaid { it.copy(building = it.building.copy(prize = prize.copy(forced = prize.forced + 1))) }
        changeRaid { it.copy(building = it.building.copy(prize = prize.copy(holds = emptyList(), opened = true))) }
        record(RaidEvent.PrizeOpened(prize.room))
        asSomebody(who) {
            prize.holds.forEach { find(it, content, prize.room) }
            fillEmptyHands(content)
        }
    }

    /** All of it at once, as far as there is room. What was done to a weapon comes with it. */
    private fun Draft.takePack(action: IndoorAction.TakePack, content: GameContent) {
        val lost = raid.packs[action.index]
        val taken = lost.pack.mapNotNull { stack ->
            val count = content.roomFor(state.people.getValue(action.who), stack.item).coerceAtMost(stack.count)
            if (count <= 0) return@mapNotNull null
            stack.copy(count = count).also { part ->
                changePerson(action.who) { it.copy(pack = it.pack.plusStack(part)) }
                asSomebody(action.who) { useAtOnce(part.item, content) }
            }
        }
        val left = taken.fold(lost.pack) { pack, stack -> pack.minusStack(stack) }
        val honed = lost.honed.filterKeys { weapon -> taken.any { it.item == weapon } }
        changePerson(action.who) { person -> person.copy(honed = person.honed + honed.mapValues { (weapon, times) -> maxOf(times, person.honed[weapon] ?: 0) }) }
        changeRaid { raid -> raid.copy(packs = raid.packs.mapIndexed { index, it -> if (index == action.index) it.copy(pack = left) else it }) }
        record(IndoorEvent.PackTaken(action.who, lost.name, taken, left))
        asSomebody(action.who) { fillEmptyHands(content) }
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
            is Product.Item -> inTheirRoom(action.who, content) {
                val fits = content.roomFor(state.survivor, made.item) > 0
                changeSurvivor { it.copy(pack = it.pack.plusStack(ItemStack(made.item, 1))) }
                if (fits) useAtOnce(made.item, content) else leave(made.item)
            }
            is Product.Barricade -> error("Boards go up at a door")
        }
    }

    /** The rules for what lies on the floor ask where you are. Here it is where [who] is. */
    private fun Draft.inTheirRoom(who: SurvivorId, content: GameContent, rules: Draft.() -> Unit) {
        val yours = raid.room
        // In a doorway they are in neither.
        val theirs = content.groundOf(raid).roomAt(crowd.people.getValue(who).at)?.id ?: yours
        changeRaid { it.copy(room = theirs) }
        asSomebody(who, rules)
        changeRaid { it.copy(room = yours) }
    }

    /** What is found, and in which turn, is decided here. Stopping and going on changes nothing about it. */
    fun Draft.begin(action: IndoorAction.Search, cost: ActionCost, content: GameContent, random: RandomStream) {
        val room = checkNotNull(content.groundOf(raid).roomAt(crowd.people.getValue(action.who).at))
        val here = room.id
        if (room.searching != null) {
            action.first?.let(room.furniture::getOrNull)?.let { thing -> changeRoom(here) { it.copy(searching = it.searching?.run { copy(stops = stops.from(thing.box)) }) } }
            return
        }
        val percent = content.rules.actions.of(action.care).findsPercent
        val finds = List(cost.turns) { mutableListOf<ItemStack>() }
        for (stack in raid.room(here).loot) {
            val found = (1..stack.count).count { random.nextInt(100) < percent }
            if (found > 0) finds[random.nextInt(finds.size)] += stack.copy(count = found)
        }
        val stops = roundOf(raid.room(here), action.who, cost.turns, action.first, content, content.groundOf(raid))
        changeRoom(here) { it.copy(searching = Searching(action.care, cost.turns, cost.noise, finds, stops)) }
    }

    fun Draft.searchOn(who: SurvivorId, content: GameContent, already: Int) {
        val here = checkNotNull(content.groundOf(raid).roomAt(crowd.people.getValue(who).at)).id
        val search = checkNotNull(raid.room(here).searching)
        val part = search.turns - search.finds.size
        makeNoise(who, share(search.noise, search.turns, part), Sound.SEARCH)
        val ground = content.groundOf(raid)
        // Nobody sleeps through that.
        hear(content) { it.mood == Mood.ASLEEP && ground.roomAt(it.at)?.id == here }
        val found = search.finds.first()
        changeRoom(here) { room -> room.copy(searching = search.copy(finds = search.finds.drop(1), stops = search.stops.drop(1)), loot = found.fold(room.loot) { loot, stack -> loot.minusStack(stack) }) }
        val stops = search.stops.firstOrNull().orEmpty()
        var walked = already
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
        record(RaidEvent.RoomSearched(here, search.care, who))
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

/** Whether it is quiet after so many [turns] of lying low. */
private fun GameContent.isQuietAfter(turns: Int, state: GameState): Boolean = noiseAhead(state, ActionCost(turns, noise = 0), isLow = true).to == 0

/** As long as lying low takes when nothing gets in between. */
private fun turnsUntilQuiet(state: GameState, content: GameContent): Int {
    val due = (state.raid.arrivals.maxOfOrNull { it.turn - state.turn } ?: 1).coerceIn(1, MOST_TURNS_LOW)
    return (due..MOST_TURNS_LOW).firstOrNull { content.isQuietAfter(it, state) } ?: MOST_TURNS_LOW
}

/** Those who lie low together with you. Whoever has something to do does that. */
internal fun resting(state: GameState): Set<SurvivorId> = checkNotNull(state.raid.crowd).people.filterValues { it.job.order == Order.PROTECT || it.job.order == Order.STAY }.keys

/** With an alarm that nobody stops, it would never be quiet. */
private const val MOST_TURNS_LOW = 30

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
