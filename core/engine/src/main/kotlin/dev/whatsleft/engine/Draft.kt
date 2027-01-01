package dev.whatsleft.engine

import dev.whatsleft.model.BuildingId
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Home
import dev.whatsleft.model.Passage
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.Room
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.SurvivorId
import dev.whatsleft.model.withPerson

/** The next state while one action is being worked out. It never leaves `reduce`. */
internal class Draft(state: GameState, /** Only to see what would come of something. */ val trial: Trial? = null) {
    var state: GameState = state
        private set

    private val happened = mutableListOf<GameEvent>()
    val events: List<GameEvent> get() = happened.toList()

    val raid: Raid get() = state.raid

    fun record(event: GameEvent) {
        happened += event
    }

    fun setTurn(turn: Int) {
        state = state.copy(turn = turn)
    }

    fun changePerson(id: SurvivorId, change: (Survivor) -> Survivor) {
        state = state.copy(people = state.people.withPerson(change(state.people.getValue(id))))
    }

    /** You, whoever that is. */
    fun changeSurvivor(change: (Survivor) -> Survivor) = changePerson(state.you, change)

    /** Lets the rules about you work for somebody else: what you can do, anybody can. */
    fun asSomebody(id: SurvivorId, rules: Draft.() -> Unit) {
        val you = state.you
        state = state.copy(you = id)
        rules()
        state = state.copy(you = you)
    }

    /** In front of this [building], or at home. */
    fun standAt(building: BuildingId?) {
        state = state.copy(at = building)
    }

    /** Nobody is in the building any more. */
    fun endRaid(next: Raid = raid) = changeRaid { next.copy(status = RaidStatus.LEFT, team = emptyList()) }

    /** Somebody [new] is in the building with the others. */
    fun join(new: Survivor) {
        state = state.copy(people = state.people.withPerson(new), raid = raid.copy(team = raid.team + new.id))
    }

    /** Somebody who never lived here isn't one of the people of this home any more. */
    fun part(who: SurvivorId) {
        state = state.copy(people = state.people - who, raid = raid.copy(team = raid.team - who, companion = null))
    }

    /** The dead one is gone, and you are somebody [new] in this home. */
    fun replaceYou(new: Survivor) {
        state = state.copy(people = (state.people - state.you).withPerson(new), you = new.id, raid = raid.copy(team = emptyList()))
    }

    fun changeRaid(change: (Raid) -> Raid) {
        state = state.copy(raid = change(raid))
    }

    fun changeHome(change: (Home) -> Home) {
        state = state.copy(home = change(state.home))
    }

    fun changeRoom(id: RoomId, change: (Room) -> Room) = changeRaid { raid ->
        val rooms = raid.building.rooms.map { if (it.id == id) change(it) else it }
        raid.copy(building = raid.building.copy(rooms = rooms))
    }

    fun changePassage(id: PassageId, change: (Passage) -> Passage) = changeRaid { raid ->
        val passages = raid.building.passages.map { if (it.id == id) change(it) else it }
        raid.copy(building = raid.building.copy(passages = passages))
    }
}

/** Goes no further than the end of this turn, as if everything [works] or fails. */
internal class Trial(val works: Boolean)

/** The turn would be over now. Only ever thrown when it is a [Trial]. */
internal object TurnEnds : RuntimeException() {
    private fun readResolve(): Any = TurnEnds

    override fun fillInStackTrace(): Throwable = this
}

internal fun Raid.room(id: RoomId): Room = building.rooms.first { it.id == id }

internal fun Raid.passage(id: PassageId): Passage = building.passages.first { it.id == id }
