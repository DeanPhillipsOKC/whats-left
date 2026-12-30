package dev.whatsleft.engine.goal

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.Moment
import dev.whatsleft.engine.Part
import dev.whatsleft.engine.Price
import dev.whatsleft.engine.Toll
import dev.whatsleft.engine.Turn
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.fight.FightPart
import dev.whatsleft.engine.fight.changeStand
import dev.whatsleft.engine.fight.crowd
import dev.whatsleft.engine.fight.goAllTheWay
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.fight.letGo
import dev.whatsleft.engine.gear.moving
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.engine.indoors.IndoorPart
import dev.whatsleft.engine.indoors.Interruption
import dev.whatsleft.engine.indoors.Look
import dev.whatsleft.engine.indoors.endIfDone
import dev.whatsleft.engine.indoors.isFight
import dev.whatsleft.engine.indoors.loseSight
import dev.whatsleft.engine.indoors.passTurn
import dev.whatsleft.engine.jsonFor
import dev.whatsleft.engine.pay
import dev.whatsleft.engine.priceOf
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Pace
import dev.whatsleft.model.RaidStatus

/** What somebody wants to do and is still too far away for. */
internal object GoalPart : Part<GoalAction>(GoalAction::class) {
    override val written = jsonFor<GoalAction, GoalEvent>()

    /** Nothing, because there is one for everything that can be seen. [allows] knows them. */
    override fun offers(moment: Moment, state: GameState, content: GameContent): List<GoalAction> = emptyList()

    override fun allows(action: GoalAction, moment: Moment, state: GameState, content: GameContent): Boolean {
        val stand = state.raid.crowd?.people?.get(action.who)
        if (stand == null || moment != Moment.RAID && moment != Moment.FIGHT) return false
        return when (action) {
            is GoalAction.GiveUp -> stand.goal != null
            is GoalAction.GoFor -> {
                if (action.what.doneBy != action.who || action.what is GoalAction || action.what is FightAction.Walk && action.what.pace != action.pace) return false
                val way = Toward(state, content, action.what)
                // Without a fight there is nothing to be on guard for.
                if (way.isNow || way.there == null) false else if (moment == Moment.FIGHT) way.leg(action.pace, action.guarded) != null else !action.guarded && way.length != null
            }
        }
    }

    /** In a fight that is only this turn of it. */
    override fun cost(action: GoalAction, state: GameState, content: GameContent): ActionCost {
        if (action !is GoalAction.GoFor) return ActionCost(turns = 0, noise = 0)
        val person = state.people.getValue(action.who)
        val steps = if (action.pace == Pace.SNEAK) 0 else content.moving(ActionCost(turns = 0, content.rules.fight.walkNoise), person).noise
        val way = Toward(state, content, action.what)
        if (way.fights) return ActionCost(turns = 0, noise = if (checkNotNull(way.leg(action.pace, action.guarded)).actions > 0) steps else 0)
        val done = way.cost
        val turns = checkNotNull(way.turns(action.pace))
        // Whatever it takes only an action for ends within the last of these turns.
        val walks = (turns - done.turns).coerceAtLeast(1)
        return ActionCost(if (done.turns > 0) turns else turns - 1, walks * steps + done.noise)
    }

    /** In a fight, what they are after is only paid for in the turn that it is done. */
    override fun price(action: GoalAction, state: GameState, content: GameContent): Price {
        val free = Price(energy = 0, health = 0)
        if (action !is GoalAction.GoFor) return free
        val way = Toward(state, content, action.what)
        return when {
            !way.fights -> if (action.what is FightAction.Walk) free else partFor(action.what).price(action.what, checkNotNull(way.there), content)
            way.leg(action.pace, action.guarded)?.guards == true -> priceOf(content.rules.fight.guardEnergy, state.people.getValue(action.who))
            else -> free
        }
    }

    override fun toll(action: GoalAction): Toll? = null

    /** The same as from close by. */
    override fun chance(action: GoalAction, state: GameState, content: GameContent): Int? =
        if (action is GoalAction.GoFor) Toward(state, content, action.what).there?.let { partFor(action.what).chance(action.what, it, content) } else null

    override fun Draft.perform(action: GoalAction, turn: Turn) {
        val content = turn.content
        val who = action.who
        if (action !is GoalAction.GoFor) return dropGoal(who)
        val before = Look(state, content.groundOf(raid))
        loseSight(before)
        letGo(who)
        aimFor(action.what)
        if (!isFight(state, content)) return goAndDo(action, turn)
        val price = price(action, state, content)
        val leg = checkNotNull(Toward(state, content, action.what).leg(action.pace, action.guarded))
        goAlong(who, leg, action.pace, content)
        if (leg.guards) {
            asSomebody(who) { pay(price, Toll.DEED) }
            record(FightEvent.PersonGuards(who))
        }
        changeStand(who) { it.copy(actions = if (leg.guards) it.actions - 1 else if (leg.ends) 0 else it.actions, guards = leg.guards) }
        endIfDone(content, turn.random.combat, before)
    }

    private fun Draft.goAndDo(action: GoalAction.GoFor, turn: Turn) {
        val (content, random) = turn.content to turn.random.combat
        if (!goAllTheWay(action.who, action.pace, content, random) { Toward(state, content, action.what).place }) return
        if (action.what is FightAction.Walk) return dropGoal(action.who)
        fun isNow() = Toward(state, content, action.what).isNow
        // What is left of this turn can be too little for it.
        if (!isNow() && crowd.people.getValue(action.who).actions < content.rules.fight.actions) {
            passTurn(content, random)?.let { return record(it) }
            if (raid.status != RaidStatus.ACTIVE) return
        }
        if (!isNow()) return record(IndoorEvent.Stopped(Interruption.BLOCKED, by = null, turnsLeft = 0))
        with(partFor(action.what)) { this@goAndDo.perform(action.what, turn) }
    }

    @Suppress("UNCHECKED_CAST")
    fun partFor(what: GameAction) = (if (what is FightAction) FightPart else IndoorPart) as Part<GameAction>
}
