package dev.whatsleft.app.raid

import android.content.Context
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent

/** Lets the hand feel what lands. Android leaves it out when touch feedback is turned off. */
internal class Buzzer(context: Context) {
    private val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator

    fun notice(beat: Beat) {
        val event = beat.event
        val length = when {
            event is GameEvent.SurvivorHurt -> 60L
            event is GameEvent.DoorChanged && beat.turn == null -> 50L
            event is GameEvent.OddsRolled && event.success && event.action !is GameAction.SlipPast -> 25L
            else -> return
        }
        vibrator.vibrate(
            VibrationEffect.createOneShot(length, VibrationEffect.DEFAULT_AMPLITUDE),
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH),
        )
    }
}
