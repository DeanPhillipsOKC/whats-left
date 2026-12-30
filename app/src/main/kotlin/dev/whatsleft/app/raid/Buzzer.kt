package dev.whatsleft.app.raid

import android.content.Context
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import dev.whatsleft.engine.SharedEvent
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.raid.RaidEvent

/** Lets the hand feel what lands. Android leaves it out when touch feedback is turned off. */
internal class Buzzer(context: Context) {
    private val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator

    fun notice(beat: Beat) {
        val event = beat.event
        val length = when {
            event.wounds() > 0 && event !is SharedEvent.EnergySpent -> 60L
            event is RaidEvent.DoorChanged && beat.turn == null -> 50L
            event is FightEvent.DeadHurt || event is FightEvent.DeadPushed || event is FightEvent.DeadFell -> 25L
            else -> return
        }
        vibrator.vibrate(
            VibrationEffect.createOneShot(length, VibrationEffect.DEFAULT_AMPLITUDE),
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH),
        )
    }
}
