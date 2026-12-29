package dev.whatsleft.engine.indoors

import dev.whatsleft.model.GameAction
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.SearchCare
import dev.whatsleft.model.SurvivorId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What takes whole turns in a building. It goes on turn by turn until it is done or something stops it. */
@Serializable
sealed interface IndoorAction : GameAction {
    /** The room that [who] is in. When a search of it was broken off, this goes on with it. */
    @Serializable
    @SerialName("search_room")
    data class Search(val who: SurvivorId, val care: SearchCare) : IndoorAction

    /** Eats, drinks or applies one from their pack. */
    @Serializable
    @SerialName("use_up")
    data class Use(val who: SurvivorId, val item: ItemTypeId) : IndoorAction

    /** Until the hour strikes, in a room that was searched. If it is quiet enough by then, nobody finds them. */
    @Serializable
    @SerialName("hide")
    data object LieLow : IndoorAction

    /** Until something happens, or the hour strikes. */
    @Serializable
    @SerialName("wait")
    data object Wait : IndoorAction
}
