package io.github.ilukezippo.dragwheel

import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.media.SoundPool

/**
 * The Windows app's wheel sounds: a tick as you move over slices, a "press" when you choose one, and the rising /
 * falling sounds when the wheel opens and closes, in the same nine styles. Plus a sound when a job finishes.
 */
object Sounds {
    /** The same styles (and names) as Settings → Sounds on Windows. */
    val PACKS = listOf(
        "classic" to "Classic", "soft" to "Soft", "glass" to "Glass", "bubble" to "Bubble", "mechanical" to "Mechanical",
        "retro" to "Retro", "velvet" to "Velvet", "crystal" to "Crystal", "pulse" to "Pulse",
    )

    private var pool: SoundPool? = null
    private var loadedPack = ""
    private val ids = mutableMapOf<String, Int>()
    private var lastSelect = 0L

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
    fun on(ctx: Context) = prefs(ctx).getBoolean("tick_sound", true)
    fun pack(ctx: Context) = prefs(ctx).getString("sound_pack", "classic")!!.let { p -> if (PACKS.any { it.first == p }) p else "classic" }
    fun volume(ctx: Context) = prefs(ctx).getInt("tick_volume", 70)
    fun finishOn(ctx: Context) = prefs(ctx).getBoolean("finish_sound", true)
    fun set(ctx: Context, on: Boolean? = null, pack: String? = null, volume: Int? = null, finish: Boolean? = null) {
        prefs(ctx).edit().apply {
            on?.let { putBoolean("tick_sound", it) }
            pack?.let { putString("sound_pack", it) }
            volume?.let { putInt("tick_volume", it) }
            finish?.let { putBoolean("finish_sound", it) }
        }.apply()
    }

    @Synchronized
    private fun load(ctx: Context, pack: String) {
        if (pack == loadedPack && pool != null) return
        pool?.release()
        ids.clear()
        val p = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        ).build()
        for (name in listOf("tick", "select", "open", "close")) {
            val res = ctx.resources.getIdentifier("dw_${name}_$pack", "raw", ctx.packageName)
            if (res != 0) ids[name] = p.load(ctx, res, 1)
        }
        pool = p
        loadedPack = pack
    }

    /** Get the sounds ready (they load in the background, so the first tick isn't late). */
    fun warmUp(ctx: Context) { if (on(ctx)) load(ctx.applicationContext, pack(ctx)) }

    /** "tick", "select", "open" or "close". */
    fun play(ctx: Context, name: String, pack: String? = null, volume: Int? = null) {
        if (pack == null && !on(ctx)) return
        if (name == "close" && System.currentTimeMillis() - lastSelect < 800) return     // choosing already made its sound
        if (name == "select") lastSelect = System.currentTimeMillis()
        load(ctx.applicationContext, pack ?: pack(ctx))
        val v = (volume ?: volume(ctx)) / 100f * (if (name == "open" || name == "close") 0.8f else 1f)
        ids[name]?.let { pool?.play(it, v, v, 1, 0, 1f) }
    }

    /** The phone's notification sound when a job finishes (Windows plays its "Notify" sounds). */
    fun finished(ctx: Context) {
        if (!finishOn(ctx)) return
        runCatching { RingtoneManager.getRingtone(ctx, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))?.play() }
    }
}
