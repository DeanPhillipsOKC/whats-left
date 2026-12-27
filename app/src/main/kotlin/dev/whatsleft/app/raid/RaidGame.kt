package dev.whatsleft.app.raid

import dev.whatsleft.content.DOOR_SLOT
import dev.whatsleft.content.GameContent
import dev.whatsleft.director.BuildingStory
import dev.whatsleft.director.StoryTeller
import dev.whatsleft.engine.Engine
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.model.Snapshot
import dev.whatsleft.worldgen.RaidGenerator

/** One moment of a raid, ready to show. Playing an action gives the next one. */
class RaidGame private constructor(
    private val content: GameContent,
    private val engine: Engine,
    private val snapshot: Snapshot,
    private val story: BuildingStory,
    /** Who was here and what happened. Null once the player has read it and gone in. */
    val opening: String?,
    /** What the last action led to, and what the survivor notices in a room they have just entered. */
    val news: List<String>,
    private val seed: Long,
    private val tally: Tally,
) {
    val view: RaidView = raidView(snapshot.state, engine, content)

    /** A line for the raid log, or null while the raid goes on. */
    val record: String?
        get() = if (view.status == RaidStatus.ACTIVE) null else recordOf(seed, snapshot.state, tally, content)

    fun goIn() = RaidGame(content, engine, snapshot, story, opening = null, news, seed, tally)

    /** A second tap can land before the buttons change. An action that is no longer possible does nothing. */
    fun after(action: GameAction): RaidGame {
        val state = snapshot.state
        if (action !in engine.legalActions(state)) return this
        val random = RandomStreams(snapshot.random)
        val step = engine.reduce(state, action, random)
        val raid = step.state.raid
        val moved = raid.room != state.raid.room
        val firstVisit = step.events.any { it is GameEvent.RoomSeen }
        val active = raid.status == RaidStatus.ACTIVE
        val noticed = if (active && moved) StoryTeller(content).notice(raid, random) else null
        val news = describe(state, step, content) + listOfNotNull(noticed)
        // The room's own line comes last, so it never pushes out something that matters more.
        val line = if (active && (firstVisit || news.isEmpty())) story.rooms.getValue(raid.room) else null
        return RaidGame(
            content, engine, Snapshot(step.state, random.positions()), story, opening = null,
            news + listOfNotNull(line), seed, tally.after(state, step),
        )
    }

    companion object {
        fun start(content: GameContent, seed: Long, type: BuildingTypeId): RaidGame {
            val start = RaidGenerator(content).start(seed, type)
            val random = RandomStreams(start.random)
            val teller = StoryTeller(content)
            val raid = start.state.raid
            val story = teller.tell(raid.building, random.stories)
            val news = listOfNotNull(teller.notice(raid, random), story.rooms.getValue(raid.room))
            return RaidGame(
                content, Engine(content), Snapshot(start.state, random.positions()), story, story.opening, news, seed, Tally(),
            )
        }

        /** What the survivor notices, with the door named as the screen labels it. */
        private fun StoryTeller.notice(raid: Raid, random: RandomStreams): String? =
            sense(raid, random.stories)?.let { sense ->
                sense.door?.let { sense.text.replace(DOOR_SLOT, "door ${wayLetters(raid).getValue(it)}") } ?: sense.text
            }
    }
}
