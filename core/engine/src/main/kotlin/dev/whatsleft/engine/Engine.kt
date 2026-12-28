package dev.whatsleft.engine

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.Alarm
import dev.whatsleft.content.AttackRules
import dev.whatsleft.content.FeatureType
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Gas
import dev.whatsleft.content.Span
import dev.whatsleft.engine.combat.EnemyMove
import dev.whatsleft.engine.combat.chanceOf
import dev.whatsleft.engine.combat.combatActions
import dev.whatsleft.engine.combat.damageOf
import dev.whatsleft.engine.combat.enemiesInTheWay
import dev.whatsleft.engine.combat.enemy
import dev.whatsleft.engine.combat.nextMove
import dev.whatsleft.engine.combat.of
import dev.whatsleft.engine.combat.shoot
import dev.whatsleft.engine.combat.shove
import dev.whatsleft.engine.combat.slipPast
import dev.whatsleft.engine.combat.sneakUp
import dev.whatsleft.engine.combat.sprintPast
import dev.whatsleft.engine.combat.strike
import dev.whatsleft.engine.combat.surpriseChance
import dev.whatsleft.engine.movement.breakWindow
import dev.whatsleft.engine.movement.forceDoor
import dev.whatsleft.engine.movement.hasKeyTo
import dev.whatsleft.engine.movement.leave
import dev.whatsleft.engine.movement.lightUp
import dev.whatsleft.engine.movement.move
import dev.whatsleft.engine.movement.movementActions
import dev.whatsleft.engine.movement.takeDownBoards
import dev.whatsleft.engine.movement.unlockDoor
import dev.whatsleft.model.Building
import dev.whatsleft.model.Door
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Hold
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Neighborhood
import dev.whatsleft.model.Pace
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.model.SearchCare
import dev.whatsleft.model.Stats
import dev.whatsleft.model.Toll

/** What one action led to. [events] are in the order they happened. */
data class Step(val state: GameState, val events: List<GameEvent>)

/** One ninth of a building seen from above: [column] from left to right and [row] from the back to the front, both from 0 to 2. */
data class RoughSpot(val column: Int, val row: Int)

/** The rules of the game, using the numbers in [content]. It holds no state of its own. The [neighborhood] has a few places for each day. */
class Engine(private val content: GameContent, private val neighborhood: Neighborhood) {
    /** Everything that can be done now. After a death only a stranger can move in, and once the home is lost there is nothing. */
    fun legalActions(state: GameState): List<GameAction> = when {
        state.home.isLost -> emptyList()
        state.isOver -> if (state.home.isBare()) emptyList() else listOf(GameAction.MoveIn)
        state.home.herd != null -> herdActions(state, content)
        state.isAtHome && state.home.inYard.isNotEmpty() -> yardActions(state, content)
        state.isAtHome -> lessons(state, content).map(GameAction::Learn) + (if (state.home.isHerdDay()) GameAction.FaceHerd else GameAction.Sleep) + choreActions(state, content) + outActions(state, content) + itemActions(state, content) +
            holdActions(state, content) + wearActions(state, content) + stashActions(state, content)
        state.raid.enemiesInTheWay().isNotEmpty() -> combatActions(state, content) + holdActions(state, content)
        else -> movementActions(state, content) + searchActions(state) + lieLowActions(state) + prizeActions(state) + featureActions(state, content) + combatActions(state, content) +
            itemActions(state, content) + holdActions(state, content) + wearActions(state, content) +
            carryActions(state, content) + craftActions(state, content)
    }

    /** The chance of a legal [action] working, as a percentage. Null means it always works. */
    fun chance(state: GameState, action: GameAction): Int? {
        require(action in legalActions(state)) { "$action is not possible now" }
        return chanceOf(action, state, content)
    }

    /**
     * The chance that sneaking this way catches those awake in the next room off guard, or null when nobody is. It
     * tells that somebody is there, so a screen shows it only for a room already seen.
     */
    fun ambushChance(state: GameState, action: GameAction): Int? = surpriseChance(action, state, content)

    /** The damage a legal strike or shot does if it hits. Null for anything else. */
    fun damage(state: GameState, action: GameAction): Span? = when (action) {
        is GameAction.Strike -> content.damageOf(action, state)
        is GameAction.Shoot -> content.shotAt(state.raid.enemy(action.enemy), state.survivor).damage
        else -> null
    }

    /** The health that sleep gives back now, once it is paid for. */
    fun sleepHealth(state: GameState): Int = content.sleepHealth(state.survivor)
        .coerceAtMost(limits(state).health - state.survivor.health + price(state, GameAction.Sleep).health)

    /** The hours a legal [action] at home takes. */
    fun hours(state: GameState, action: GameAction): Int = content.jobOf(state, action).hours

    /** The scrap that [action] takes, whether or not there is enough. */
    fun scrap(state: GameState, action: GameAction): Int = content.jobOf(state, action).scrap

    /** All the scrap in the house. */
    fun scrapLeft(state: GameState): Int = content.scrapAt(state)

    /** The boards that one piece of work puts on every side of the fence. */
    fun boardsAdded(state: GameState): Int = content.boardsAdded(state.survivor)

    /** A bench can still make this weapon better. */
    fun canImprove(state: GameState, weapon: ItemTypeId): Boolean = content.canImprove(state.survivor, weapon)

    /** The slots that so many of one item take up. */
    fun slotsUsed(stack: ItemStack): Int = content.slotsUsed(stack)

    /** The sides of the fence where the dead will be tonight, if the survivor goes to bed now. */
    fun visitors(state: GameState): List<FenceSide> = if (state.home.isHerdDay()) emptyList() else visitors(state.home, content)

    /** How many the herd would bring if it came tonight. On its day, that many come. */
    fun herdSize(state: GameState): Int = content.herdSize(state.home)

    /** The nights until the herd comes. 0 is tonight. */
    fun nightsToHerd(state: GameState): Int = (state.home.herdDay - state.home.day).coerceAtLeast(0)

    /** The boards that a turn at the fence puts on one side, with scrap or with whole boards. */
    fun boardsFrom(state: GameState, how: Hold): Int = content.rules.home.herd.run { content.boardsFrom(if (how == Hold.BOARDS) boards else nail, state.survivor) }

    /** The survivor is dead or gone, and nobody can move in after them. */
    fun isLost(state: GameState): Boolean = state.isOver && legalActions(state).isEmpty()

    /** What a strike does to the dead at home. It always hits. */
    fun homeStrike(state: GameState): Int = content.homeStrike(state.survivor)

    /** The turn on which the hour strikes next. */
    fun nextHour(state: GameState): Int = state.nextHour(content.rules.hour)

    /** How many of the dead walk in at the next hour, unless they find nobody. */
    fun deadWithTheHour(state: GameState): Int = state.deadWithTheHour(content.rules)

    /** The hours of light that are left today. */
    fun lightLeft(state: GameState): Int = state.lightLeft(content.rules.day, content.rules.hour)

    /** Whoever lies low now is not found before the hour strikes. */
    fun hides(state: GameState): Boolean = noiseAhead(state, GameAction.LieLow).to < content.rules.hour.hidesUnder

    /** The most health and energy the survivor can have, and their pack slots. */
    fun limits(state: GameState): Limits = content.limitsOf(state.survivor)

    /** What the armor worn takes off each hit. */
    fun armor(state: GameState): Int = content.armorOf(state.survivor)?.blocks ?: 0

    /** What a strike is made with now, or null for bare hands. */
    fun strikesWith(state: GameState): ItemTypeId? = content.weaponFor(state.survivor)

    /** The survivor's stats with everything worn and learned. */
    fun stats(state: GameState): Stats = content.statsOf(state.survivor)

    /** The pack slots everything carried takes up. */
    fun slotsUsed(state: GameState): Int = content.slotsUsed(state.survivor.pack)

    /** What attacking with [weapon] would be like for this survivor, whether or not it is in hand. */
    fun attackWith(state: GameState, weapon: ItemTypeId): AttackRules = content.attackWith(weapon, state.survivor)

    /** The turns a legal [action] takes and the noise it makes, whether or not it works. At home there are [hours] in place of turns. */
    fun cost(state: GameState, action: GameAction): ActionCost {
        if (state.isAtHome) return ActionCost(turns = 0, noise = content.jobOf(state, action).noise)
        val costs = content.rules.actions
        val survivor = state.survivor
        val usual = when (action) {
            is GameAction.Move -> when (action.pace) {
                Pace.SNEAK -> costs.sneak
                Pace.WALK -> costs.walk
            }
            is GameAction.Search -> {
                val quicker = if (action.care == SearchCare.CAREFUL) content.skill(survivor) { quickerSearch } else 0
                costs.of(action.care).let { ActionCost((it.turns - quicker).coerceAtLeast(1), it.noise) }
            }
            is GameAction.OpenPrize -> content.forcedPrize(state.raid) ?: costs.openPrize
            is GameAction.LieLow -> return ActionCost(state.nextHour(content.rules.hour) - state.turn, noise = 0)
            is GameAction.UseFeature -> return content.featureCost(state)
            is GameAction.UnlockDoor -> if (hasKey(state, action.door)) costs.unlockDoor else costs.pickLock
            is GameAction.ForceDoor -> costs.forceDoor
            is GameAction.BreakWindow -> costs.breakWindow
            is GameAction.Leave -> costs.leave
            is GameAction.Strike -> return content.strikeOf(survivor).let { ActionCost(it.turns, it.noise) }
            is GameAction.Shove -> costs.shove
            is GameAction.Shoot ->
                return content.attackWith(survivor.inHand, survivor).let { ActionCost(it.turns, it.noise) }
            is GameAction.SlipPast -> costs.slipPast
            is GameAction.SprintPast -> costs.sprintPast
            is GameAction.UseItem -> checkNotNull(content.items.getValue(action.item).use).let { ActionCost(it.turns, it.noise) }
            is GameAction.HoldItem -> costs.hold
            is GameAction.WearItem -> costs.wear
            is GameAction.TakeOffItem -> costs.takeOff
            is GameAction.DropItem -> costs.drop
            is GameAction.TakeItem -> costs.take
            is GameAction.Craft -> content.recipes.getValue(action.recipe).let { ActionCost(it.turns, it.noise) }
            is GameAction.TakeDownBoards -> if ((state.raid.passage(action.door) as Door).shut) costs.openDoor else costs.takeDownBoards
            is GameAction.GoOut, is GameAction.Sleep, is GameAction.Learn, is GameAction.PutAway, is GameAction.TakeAlong,
            is GameAction.Nap, is GameAction.Read, is GameAction.Tend, is GameAction.Harvest, is GameAction.Cook, is GameAction.Defend,
            is GameAction.BreakUp, is GameAction.BuildBench, is GameAction.Improve, is GameAction.Make, is GameAction.Fortify,
            is GameAction.FaceHerd, is GameAction.HoldFence, is GameAction.Flee, is GameAction.MoveIn,
            -> error("$action is only possible at home")
        }
        val moves = action is GameAction.Move || action is GameAction.SlipPast || action is GameAction.SprintPast || action is GameAction.Leave
        val rattle = if (moves) content.armorOf(survivor)?.moreNoise ?: 0 else 0
        return content.quietened(usual.copy(noise = usual.noise + rattle), survivor)
    }

    /** Without it, only something that picks locks opens this [door] quietly. */
    fun hasKey(state: GameState, door: PassageId): Boolean = state.hasKeyTo(state.raid.passage(door) as Door)

    /** What [action] does to the noise, which also falls while the turns pass. */
    fun noiseAhead(state: GameState, action: GameAction): NoiseAhead = noiseAhead(state, action, cost(state, action), content.rules, content.alarmDuring(state.raid, action), hush(action))

    /** How much more the noise falls on each turn of this [action]. */
    private fun hush(action: GameAction): Int = if (action is GameAction.LieLow) content.rules.noise.fallsLyingLow else 0

    /** The energy an action takes, whether or not it works, and the health that pays for what energy is missing. */
    fun price(state: GameState, action: GameAction): Price = content.priceOf(action, state.survivor)

    /**
     * What each enemy does next if the survivor stays in this room. It covers every enemy,
     * so a screen has to leave out the ones the survivor cannot see.
     */
    fun nextMoves(state: GameState): Map<EnemyId, EnemyMove> =
        state.raid.enemies.associate { it.id to nextMove(it, state.raid, content.rules.enemies, actsAt = state.turn + it.waits) }

    /** One of the dead is in the way, so only a fight, a way past or another weapon is possible. */
    fun isFight(state: GameState): Boolean =
        state.raid.status == RaidStatus.ACTIVE && state.raid.enemiesInTheWay().isNotEmpty()

    /** What each of this [kind] starts with. */
    fun healthOf(kind: EnemyKind): Int = content.rules.enemies.of(kind).health

    /** Where in the building the prize is, as far as it can be known from outside. */
    fun roughSpot(building: Building): RoughSpot {
        val area = building.rooms.first { it.id == building.prize.room }.area
        fun third(middle: Float, whole: Int) = (middle * 3 / whole).toInt().coerceIn(0, 2)
        val areas = building.rooms.map { it.area }
        return RoughSpot(third(area.x + area.width / 2f, areas.maxOf { it.x + it.width }), third(area.y + area.height / 2f, areas.maxOf { it.y + it.height }))
    }

    /** What only this kind of building has, or null once it is used up. */
    fun feature(state: GameState): FeatureType? = content.featureOf(state.raid)

    /** The room with the gas is in sight behind an open door, so a shot can go in. */
    fun canShootIn(state: GameState): Boolean = feature(state) is Gas && dev.whatsleft.engine.canShootIn(state)

    /** An alarm rings until it is smashed. */
    fun alarmRings(state: GameState): Boolean = feature(state) is Alarm && state.raid.building.prize.opened

    /** How many sleepers any search of this room would wake. */
    fun wokenBySearch(state: GameState): Int = state.raid.sleepersHere().size

    /** A survivor who walks from room to room gets farther ahead of this kind with each one. */
    fun walkingOutruns(kind: EnemyKind): Boolean =
        content.rules.actions.walk.turns < content.rules.enemies.of(kind).turnsPerMove

    /**
     * The only way the game changes. [random] moves as it is drawn from.
     * An action outside [legalActions] throws, and leaves [random] where it was.
     */
    fun reduce(state: GameState, action: GameAction, random: RandomStreams): Step {
        require(action in legalActions(state)) { "$action is not possible now" }
        val draft = Draft(state)
        if (action is GameAction.MoveIn) {
            draft.moveIn(content, neighborhood)
            return Step(draft.state, draft.events)
        }
        draft.pay(price(state, action), if (action is GameAction.Sleep) Toll.NIGHT else Toll.DEED)
        val job = content.jobOf(state, action).takeIf { state.isAtHome }
        if (job != null) draft.changeScrap(-job.scrap, content)
        draft.perform(action, random, state)
        if (job != null) {
            draft.passHours(job.hours)
            draft.changeHomeNoise(job.noise, content)
        }
        draft.lightUp(content)
        if (!state.isAtHome) draft.spend(cost(state, action), content.rules, random.combat, armor(draft.state), content.alarmDuring(state.raid, action), hush(action), hides = action is GameAction.LieLow && hides(state))
        if (!state.isAtHome && draft.state.isAtHome) draft.comeHome(content, neighborhood)
        return Step(draft.state, draft.events)
    }

    private fun Draft.perform(action: GameAction, random: RandomStreams, before: GameState) {
        val rules = content.rules
        when (action) {
            is GameAction.Move -> {
                val chance = surpriseChance(action, state, content)
                move(action, rules)
                if (chance != null) sneakUp(chance, content, random.combat)
            }
            is GameAction.Search -> search(action, content, random.loot)
            // All it does is let the time pass.
            is GameAction.LieLow -> Unit
            is GameAction.OpenPrize -> openPrize(content)
            is GameAction.UseFeature -> useFeature(content)
            is GameAction.UnlockDoor -> unlockDoor(action)
            is GameAction.ForceDoor -> forceDoor(action)
            is GameAction.BreakWindow -> breakWindow(action)
            is GameAction.Leave -> leave(action, rules)
            is GameAction.Strike -> strike(action, before, content, random.combat)
            is GameAction.Shove -> shove(action, content, random.combat)
            is GameAction.Shoot -> shoot(action, content, random.combat)
            is GameAction.SlipPast -> slipPast(action, content, random.combat)
            is GameAction.SprintPast -> sprintPast(action, rules)
            is GameAction.UseItem -> useItem(action, content)
            is GameAction.HoldItem -> hold(action.item)
            is GameAction.WearItem -> wear(action.item, content)
            is GameAction.TakeOffItem -> takeOff(action.item)
            is GameAction.DropItem -> drop(action.item)
            is GameAction.TakeItem -> take(action.item, content)
            is GameAction.Craft -> craft(action, content)
            is GameAction.TakeDownBoards -> takeDownBoards(action)
            is GameAction.Sleep -> sleep(content, neighborhood)
            is GameAction.Nap, is GameAction.Read, is GameAction.Tend, is GameAction.Harvest, is GameAction.Cook,
            is GameAction.BreakUp, is GameAction.BuildBench, is GameAction.Improve, is GameAction.Make, is GameAction.Fortify,
            -> doChore(action, content)
            is GameAction.Defend -> defendYard(action, content)
            is GameAction.FaceHerd -> faceHerd(content)
            is GameAction.HoldFence -> holdFence(action, content, neighborhood)
            is GameAction.Flee -> flee(content, neighborhood)
            is GameAction.MoveIn -> moveIn(content, neighborhood)
            is GameAction.GoOut -> goOut(action, content)
            is GameAction.PutAway -> putAway(action)
            is GameAction.TakeAlong -> takeAlong(action, content)
            is GameAction.Learn -> learn(action, content)
        }
    }
}
