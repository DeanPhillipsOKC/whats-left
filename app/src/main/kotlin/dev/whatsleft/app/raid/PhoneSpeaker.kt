package dev.whatsleft.app.raid

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import kotlin.random.Random

/** More than anybody can tell apart. */
private const val AT_ONCE = 12

/** Plays the files in assets/sounds. They are all short, so they stay in memory and start at once. */
class PhoneSpeaker(context: Context) : Speaker {
    private val settings = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val assets = context.assets
    private val files = assets.list(FOLDER).orEmpty().toList()
    private val shuffle = Shuffle(files, Random.Default)
    private val pool = SoundPool.Builder().setMaxStreams(AT_ONCE).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
    ).build()
    private val loaded = ConcurrentHashMap<String, Int>()
    private val heard = ArrayDeque<Int>()

    /** Remembered on this phone. */
    var on by mutableStateOf(settings.getBoolean(SOUND, true))
        private set

    init {
        thread(name = "sounds") {
            for (file in files) loaded[file] = assets.openFd("$FOLDER/$file").use { pool.load(it, 1) }
        }
    }

    fun turn(on: Boolean) {
        this.on = on
        settings.edit().putBoolean(SOUND, on).apply()
        if (!on) hush()
    }

    override fun play(cue: Cue) {
        if (!on) return
        val take = shuffle.pick(cue) ?: return
        // Not loaded yet means silent, which is better than late.
        val stream = pool.play(loaded[take.file] ?: return, take.volume, take.volume, 1, 0, take.rate)
        if (stream != 0) heard += stream
        if (heard.size > AT_ONCE) heard.removeFirst()
    }

    override fun hush() {
        heard.forEach(pool::stop)
        heard.clear()
    }

    fun release() = pool.release()

    private companion object {
        const val FOLDER = "sounds"
        const val SOUND = "sound"
    }
}
