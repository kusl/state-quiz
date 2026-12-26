package io.github.kusl.statequiz.feedback

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import io.github.kusl.statequiz.logging.Logger
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SoundPlayer(
    context: Context,
    scope: CoroutineScope = CoroutineScope(Dispatchers.IO),
) : FeedbackChannel, DefaultLifecycleObserver {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val log = Logger("Sound")
    private val directory = File(context.cacheDir, "sfx")
    private val sounds = ConcurrentHashMap<FeedbackEvent, Int>()
    private val loaded = ConcurrentHashMap.newKeySet<Int>()
    private val pool = SoundPool.Builder()
        .setMaxStreams(3)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()
        .apply { setOnLoadCompleteListener { _, id, status -> if (status == 0) loaded += id else log.w("Sound $id did not load, status $status") } }

    @Volatile private var foreground = false

    init {
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
        scope.launch { loadCues() }
    }

    override fun onStart(owner: LifecycleOwner) {
        foreground = true
        pool.autoResume()
    }

    override fun onStop(owner: LifecycleOwner) {
        foreground = false
        pool.autoPause()
    }

    override fun perform(event: FeedbackEvent) {
        if (!foreground || !audibleNow()) return
        val id = sounds[event]?.takeIf { it in loaded } ?: return
        val volume = event.volume()
        pool.play(id, volume, volume, 1, 0, 1f)
    }

    private fun loadCues() {
        directory.mkdirs()
        val names = FeedbackEvent.entries.associateWith(ToneSynthesizer::fileName)
        directory.listFiles()?.filterNot { it.name in names.values }?.forEach(File::delete)
        names.forEach { (event, name) ->
            try {
                val file = File(directory, name)
                if (!file.isFile) {
                    val partial = File(directory, "$name.tmp").apply { writeBytes(ToneSynthesizer.wav(event)) }
                    if (!partial.renameTo(file)) return@forEach
                }
                sounds[event] = pool.load(file.path, 1)
            } catch (e: IOException) {
                log.w("Could not prepare the $event sound", e)
                sounds.remove(event)
            }
        }
    }

    private fun FeedbackEvent.volume(): Float = when (this) {
        FeedbackEvent.Tap, FeedbackEvent.Toggle -> 0.35f
        FeedbackEvent.Pick, FeedbackEvent.Pass -> 0.45f
        else -> 0.6f
    }

    private fun audibleNow(): Boolean {
        if (audio?.ringerMode != AudioManager.RINGER_MODE_NORMAL) return false
        val filter = notifications?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL
        return filter == NotificationManager.INTERRUPTION_FILTER_ALL || filter == NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }
}
