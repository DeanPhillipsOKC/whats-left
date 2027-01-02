package dev.whatsleft.engine.indoors

import dev.whatsleft.content.CompanyRules
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Manner
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.canPay
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.Scene
import dev.whatsleft.engine.fight.act
import dev.whatsleft.engine.fight.bitersOf
import dev.whatsleft.engine.fight.canBite
import dev.whatsleft.engine.fight.changeCrowd
import dev.whatsleft.engine.fight.changeStand
import dev.whatsleft.engine.fight.crowd
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.fight.placeBeside
import dev.whatsleft.engine.fight.reachOf
import dev.whatsleft.engine.fight.walk
import dev.whatsleft.engine.fight.waysOf
import dev.whatsleft.engine.gear.roomFor
import dev.whatsleft.engine.gear.useAtOnce
import dev.whatsleft.engine.guardEnergy
import dev.whatsleft.engine.helpTurns
import dev.whatsleft.engine.minusStack
import dev.whatsleft.engine.movement.isOpen
import dev.whatsleft.engine.order.Toward
import dev.whatsleft.engine.passage
import dev.whatsleft.engine.plusStack
import dev.whatsleft.engine.room
import dev.whatsleft.engine.walking.Ground
import dev.whatsleft.engine.walking.squaredTo
import dev.whatsleft.model.Dead
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.Job
import dev.whatsleft.model.Mood
import dev.whatsleft.model.Order
import dev.whatsleft.model.POINTS_PER_STEP
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Place
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.model.Room
import dev.whatsleft.model.SearchCare
import dev.whatsleft.model.SearchState
import dev.whatsleft.model.Stand
import dev.whatsleft.model.SurvivorId

/** Everybody who is with you does one thing too, right after you. You are in the middle of [doing] something, so nobody else begins with that. */
internal fun Draft.companyActs(content: GameContent, random: RandomStreams, doing: GameAction?, resting: Set<SurvivorId>) {
    for (who in crowd.people.keys - state.you - resting) if (who in crowd.people) Helper(this, who, content, random, doing).act()
}

/** How this person is, wherever they came from. */
internal fun GameContent.mannerOf(name: String): Manner =
    (rules.meetings.names + rules.home.names).firstOrNull { it.name == name }?.manner ?: rules.company.manner

/** Whoever is hurt that much stays with you, whatever you shout. */
internal fun CompanyRules.refuses(order: Order, health: Int): Boolean = health <= hurtAt && (order == Order.SEARCH || order == Order.STAY)

/** Everybody it is meant for has another job from now on. It takes no time. */
internal fun Draft.shout(action: IndoorAction.Shout, content: GameContent) {
    record(IndoorEvent.Shouted(action.order, action.to))
    for (who in crowd.people.keys - state.you) if (action.to == null || action.to == who) {
        val refuses = content.rules.company.refuses(action.order, state.people.getValue(who).health)
        if (!refuses) changeStand(who) { it.copy(job = Job(action.order, found = it.job.found)) }
        record(IndoorEvent.Said(who, if (refuses) Line.TOO_HURT else when (action.order) {
            Order.PROTECT -> Line.WITH_YOU
            Order.SEARCH -> Line.WILL_LOOK
            Order.STAY -> Line.RIGHT_HERE
            Order.OUT -> Line.TO_THE_DOOR
        }))
    }
}

/** One turn of somebody with a job. It is always the same few rules, so that you can tell what comes next, and they only go by what they see. */
private class Helper(private val draft: Draft, private val who: SurvivorId, private val content: GameContent, private val random: RandomStreams, private val doing: GameAction?) {
    private val rules = content.rules.company
    private val fight = content.rules.fight
    private val ground: Ground = content.groundOf(draft.raid)
    private val you = draft.crowd.people.getValue(draft.state.you).at
    private val at = draft.crowd.people.getValue(who).at
    private val health = draft.state.people.getValue(who).health
    private val manner = content.mannerOf(draft.state.people.getValue(who).name)
    private val onYou = draft.crowd.bitersOf(draft.state.you, ground).map { it.id }.toSet()
    private val onThem = draft.crowd.bitersOf(who, ground)
    private val reach = content.reachOf(who, draft.crowd, ground, draft.state)
    private val ways by lazy { ground.waysOf(who, draft.crowd) }
    private val scene by lazy { Scene(draft.state, content, ground, who) }

    /** Those after anybody that they see from where they are. */
    private val hunters = draft.crowd.dead.filter { it.canBite() && !it.isHidden && ground.canSee(at, it.at) }
    private val near = hunters.filter { it.at.squaredTo(at) <= squared(manner.alarmedAt) && ground.connects(it.at, at) }

    private var job: Job
        get() = draft.crowd.people.getValue(who).job
        set(value) = draft.changeStand(who) { it.copy(job = value) }

    fun act() {
        if (rules.refuses(job.order, health)) {
            job = Job(found = job.found)
            say(Line.HURT)
        }
        // With too many on them, the first thing is to get some of them down.
        if (onThem.size > MOST_ON_THEM && !job.braced && draft.state.people.getValue(who).let { canPay(content.guardEnergy(it), it) }) {
            job = job.copy(braced = true)
            return does(FightAction.Guard(who))
        }
        job = job.copy(braced = false)
        when (job.order) {
            Order.PROTECT -> protect()
            Order.SEARCH -> searchAhead()
            Order.STAY -> hitNear()
            Order.OUT -> getOut()
        }
        if (who in draft.crowd.people) give()
    }

    /** Hits what has hold of you first, then what has hold of them, then what comes close. Otherwise they stay with you. */
    private fun protect() {
        // Nobody fights to the end alone while you walk away from it.
        val isLosing = health <= rules.hurtAt || onThem.size > 1 && at.squaredTo(you) > squared(steps(LEFT_ALONE))
        if (onThem.isNotEmpty() && isLosing && reach > 0 && comeBack()) return
        if (hitNear()) return
        // Whoever is hurt goes to nobody.
        if (health > rules.hurtAt) {
            val comes = hunters.filter { !isBest(it) && it.at.squaredTo(you) <= squared(steps(4)) && it.at.squaredTo(at) <= squared(steps(5)) }
                .minWithOrNull(compareBy({ it.id !in onYou }, { it.at.squaredTo(you) }, { it.id.value }))
            if (comes != null && goHit(comes)) return
        }
        if (hunters.isEmpty() && helpUp()) return
        comeBack()
    }

    /** From one room to the next, and back with what they find. They run when it gets too much, and look into no new room while anything is after them. */
    private fun searchAhead() {
        if (near.size > 1) {
            if (job.afraid == 0) say(Line.TOO_MANY)
            job = job.copy(afraid = rules.afraidTurns)
        } else if (job.afraid > 0) job = job.copy(afraid = job.afraid - 1)
        if (job.afraid > 0) {
            if (reach > 0 && comeBack()) return
            hitNear()
            return
        }
        if (hitNear()) return
        if (near.isNotEmpty() && goHit(near.first())) return
        if (!job.done && job.found.sumOf { it.count } >= rules.bringsBack) {
            job = job.copy(done = true)
            say(Line.HANDS_FULL)
        }
        if (job.done) {
            if (!comeBack()) {
                give()
                // With full hands there may be more to find. Whoever is done stays with you.
                job = if (nextRoom() == null) Job(found = job.found) else Job(Order.SEARCH, found = job.found)
            }
            return
        }
        val next = nextRoom()
        if (next == null) {
            job = job.copy(done = true)
            say(Line.ALL_DONE)
            comeBack()
            return
        }
        // One that hasn't noticed them is better dealt with before it does.
        val alone = knownIn(next).singleOrNull()?.takeIf { ground.canSee(at, it.at) && !isBest(it) && it.mood != Mood.HUNTING }
        if (alone != null && goHit(alone, far = true)) return
        val to = ways.nearest { ground.roomAt(it)?.id == next.id } ?: return
        val stop = ways.along(to, reach)
        val walked = ways.lengthTo(stop) ?: 0
        if (stop != at) draft.walk(who, ways.pathTo(stop), content)
        if (stop != to || !next.seen) return
        val room = draft.raid.room(next.id)
        val search = IndoorAction.Search(who, room.searching?.care ?: SearchCare.CAREFUL)
        with(IndoorPart) {
            draft.begin(search, costOf(search, draft.state, content), content, random.loot)
            val before = draft.state.people.getValue(who).pack
            draft.searchOn(who, content, walked)
            val new = draft.state.people.getValue(who).pack.fold(emptyList<ItemStack>()) { all, stack -> (stack.count - (before.firstOrNull { it.item == stack.item }?.count ?: 0)).let { if (it > 0) all + stack.copy(count = it) else all } }
            job = job.copy(found = new.fold(job.found) { all, stack -> all.plusStack(stack) })
        }
    }

    /** The nearest room that still has something in it for them. */
    private fun nextRoom(): Room? {
        val yours = (doing as? IndoorAction.Search)?.let { it.room ?: ground.roomAt(you)?.id }
        val rooms = draft.raid.building.rooms.filter { room ->
            room.id != yours && (if (room.seen) room.search != SearchState.SEARCHED_CAREFULLY else hunters.isEmpty()) &&
                // Nobody walks into a room full of them alone.
                knownIn(room).size <= 1 && knownIn(room).none(::isBest)
        }.map { it.id }.toSet()
        val place = ways.nearest { it.squaredTo(you) <= squared(manner.goesAhead) && ground.roomAt(it)?.id in rooms } ?: return null
        return draft.raid.room(checkNotNull(ground.roomAt(place)).id)
    }

    /** Of all those that anybody ever saw in here. */
    private fun knownIn(room: Room): List<Dead> = draft.crowd.dead.filter { !it.isHidden && it.id in draft.crowd.met && ground.roomAt(it.at)?.id == room.id }

    /** At the nearest way out they wait for you. */
    private fun getOut() {
        if (onThem.size > 1 && hitNear()) return
        val doors = draft.raid.building.passages.filter { it.to == null && it.isOpen() }.map { ground.doorsteps(it).first() }
        if (doors.any { it.squaredTo(at) <= CLOSE } || !goTo { place -> doors.any { it.squaredTo(place) <= CLOSE } }) hitNear()
    }

    /** One that bursts is only pushed away. */
    private fun isBest(dead: Dead) = fight.kinds.getValue(dead.kind).bursts > 0

    private fun hitNear(): Boolean {
        val close = draft.crowd.dead.filter { !it.isHidden && (it.isDown || it.mood == Mood.HUNTING) && ground.canTouch(at, it.at) }
            .sortedWith(compareBy({ it.id !in onYou }, { scene.blow(FightAction.Strike(who, it.id))?.chance != SURE }, { it.health }, { it.id.value }))
        for (dead in close) {
            val shove = FightAction.Shove(who, dead.id)
            if ((isBest(dead) || dead.id in onYou && onYou.size > 1) && scene.blow(shove) != null) { does(shove); return true }
            if (!isBest(dead) && scene.blow(FightAction.Strike(who, dead.id)) != null) { does(FightAction.Strike(who, dead.id)); return true }
        }
        return false
    }

    /** Only when they get there in this turn, unless it is [far] and doesn't know about them. */
    private fun goHit(dead: Dead, far: Boolean = false): Boolean {
        val strike = FightAction.Strike(who, dead.id)
        val way = Toward(draft.state, content, strike, who)
        val length = way.length
        if (!way.isPossible || length == null || !far && length > reach) return false
        val to = checkNotNull(way.place)
        val stop = way.ways.along(to, reach)
        if (stop != at) draft.walk(who, way.ways.pathTo(stop), content)
        if (stop == to) does(strike)
        return true
    }

    /** Within two steps of you, and in the same room. False when they are there, or don't get any closer. */
    private fun comeBack(): Boolean = !(at.squaredTo(you) <= CLOSE && ground.canSee(at, you)) && goTo { it.squaredTo(you) <= CLOSE && ground.canSee(it, you) }

    private fun goTo(isGood: (Place) -> Boolean): Boolean {
        val stop = ways.along(ways.nearest(isGood) ?: return false, reach)
        if (stop == at) return false
        draft.walk(who, ways.pathTo(stop), content)
        return true
    }

    /** Somebody else who is with you, and is down. */
    private fun helpUp(): Boolean {
        val down = draft.crowd.fallen.entries.firstOrNull { (_, fallen) -> ground.connects(at, fallen.at) } ?: return false
        if (!ground.canTouch(at, down.value.at)) return goTo { ground.canTouch(it, down.value.at) }
        draft.helpUp(down.key, who, content)
        return true
    }

    /** Whatever they found and there is space for, as soon as they are beside you. */
    private fun give() {
        val here = draft.crowd.people.getValue(who).at
        if (job.found.isEmpty() || here.squaredTo(you) > GIVES || !ground.canSee(here, you)) return
        val given = mutableListOf<ItemStack>()
        for (stack in job.found) {
            val person = draft.state.people.getValue(who)
            val has = if (stack.item == person.inHand) 0 else person.pack.firstOrNull { it.item == stack.item }?.count ?: 0
            val count = minOf(stack.count, has, content.roomFor(draft.state.survivor, stack.item))
            if (count == 0) continue
            given += stack.copy(count = count)
            draft.changePerson(who) { it.copy(pack = it.pack.minusStack(stack.copy(count = count))) }
            draft.changeSurvivor { it.copy(pack = it.pack.plusStack(stack.copy(count = count))) }
            draft.useAtOnce(stack.item, content)
        }
        // For the rest there was no space, and they keep it for you.
        job = job.copy(found = emptyList())
        if (given.isNotEmpty()) draft.record(IndoorEvent.PersonGave(who, given))
    }

    private fun does(action: FightAction) = draft.act(action, content, random.combat)

    private fun say(line: Line) = draft.record(IndoorEvent.Said(who, line))
}

/** One turn of the [helper] beside somebody who is down. After enough of them they stand again. */
internal fun Draft.helpUp(who: SurvivorId, helper: SurvivorId, content: GameContent) {
    val fallen = crowd.fallen.getValue(who).let { it.copy(helped = it.helped + 1) }
    if (fallen.helped < content.helpTurns(state.people.getValue(helper))) return changeCrowd { it.copy(fallen = it.fallen + (who to fallen)) }
    changePerson(who) { it.copy(health = content.rules.company.helpedHealth) }
    val at = content.groundOf(raid).placeBeside(fallen.at, crowd)
    changeCrowd { it.copy(fallen = it.fallen - who, people = it.people + (who to Stand(at, fallen.facing, stopped = fallen.stopped, job = Job(found = fallen.found)))) }
    record(IndoorEvent.PersonStands(who, at))
}

/** Too far from this door to come along through it. Whoever protects you runs after you, unless something has hold of them. */
internal fun GameContent.staysBehind(who: SurvivorId, you: SurvivorId, door: PassageId, raid: Raid): Boolean {
    val crowd = checkNotNull(raid.crowd)
    val stand = crowd.people[who] ?: return true
    val ground = groundOf(raid)
    val step = ground.doorsteps(raid.passage(door)).first()
    if (stand.at.squaredTo(step) <= squared(rules.company.comesFrom)) return false
    return stand.job.order != Order.PROTECT || !ground.connects(stand.at, crowd.people.getValue(you).at) || crowd.bitersOf(who, ground).isNotEmpty()
}

private const val SURE = 100

private const val MOST_ON_THEM = 2

/** In steps. */
private const val LEFT_ALONE = 4

/** Not quite two steps, squared, in points. */
private const val CLOSE = 49

/** So far away somebody can still hand you something, squared, in points. */
private const val GIVES = 81

private fun steps(count: Int) = count * POINTS_PER_STEP

private fun squared(points: Int) = points * points
