package io.github.ilukezippo.dragwheel.ui

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import io.github.ilukezippo.dragwheel.R

/**
 * The buttons on a floating video: back 10 s, play / pause, forward 10 s.
 * The screen that plays (the video player, a video link, YouTube) is the "target"; the float's buttons reach it.
 */
object FloatControls {
    interface Target {
        val playing: Boolean
        fun playPause()
        fun seekBy(ms: Long)
    }

    private const val ACTION = "io.github.ilukezippo.dragwheel.FLOAT_CONTROL"
    var target: Target? = null
        private set

    private fun action(ctx: Context, code: Int, icon: Int, title: String): RemoteAction {
        val i = Intent(ACTION).setPackage(ctx.packageName).putExtra("c", code)
        val p = PendingIntent.getBroadcast(ctx, 7000 + code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return RemoteAction(Icon.createWithResource(ctx, icon), title, title, p)
    }

    /** The buttons, or none (a floating picture). */
    fun actions(ctx: Context): List<RemoteAction> {
        val t = target ?: return emptyList()
        return listOf(
            action(ctx, 1, R.drawable.ic_pip_rewind, "Back 10 seconds"),
            if (t.playing) action(ctx, 2, R.drawable.ic_pip_pause, "Pause") else action(ctx, 2, R.drawable.ic_pip_play, "Play"),
            action(ctx, 3, R.drawable.ic_pip_forward, "Forward 10 seconds"),
        )
    }

    fun builder(ctx: Context): PictureInPictureParams.Builder = PictureInPictureParams.Builder().setActions(actions(ctx))

    /** Play ↔ pause changed: swap the button. */
    fun refresh(ctx: Context) {
        val act = ctx.findActivity() ?: return
        runCatching { act.setPictureInPictureParams(builder(ctx).build()) }
    }

    /** While this screen shows, the float's buttons control [t]. */
    @Composable
    fun Use(t: Target) {
        val ctx = LocalContext.current
        DisposableEffect(t) {
            target = t
            val r = object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    val cur = target ?: return
                    when (i.getIntExtra("c", 0)) {
                        1 -> cur.seekBy(-10_000)
                        2 -> cur.playPause()
                        3 -> cur.seekBy(10_000)
                    }
                    refresh(ctx)
                }
            }
            ContextCompat.registerReceiver(ctx, r, IntentFilter(ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
            refresh(ctx)
            onDispose {
                runCatching { ctx.unregisterReceiver(r) }
                if (target === t) target = null
                refresh(ctx)
            }
        }
    }

    /** A video player as a target. */
    fun of(p: androidx.media3.common.Player) = object : Target {
        override val playing get() = p.isPlaying || (p.playWhenReady && p.playbackState == androidx.media3.common.Player.STATE_BUFFERING)
        override fun playPause() { if (p.isPlaying) p.pause() else { if (p.playbackState == androidx.media3.common.Player.STATE_ENDED) p.seekTo(0); p.play() } }
        override fun seekBy(ms: Long) = p.seekTo((p.currentPosition + ms).coerceAtLeast(0))
    }
}
