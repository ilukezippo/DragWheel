package io.github.ilukezippo.dragwheel

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder

class DragWheelApp : Application(), ImageLoaderFactory {
    /** Thumbnails for pictures and videos in the file list. */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components { add(VideoFrameDecoder.Factory()) }
        .crossfade(true)
        .build()
}
