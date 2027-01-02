package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.example.data.local.ReplayClip
import com.example.util.rememberVideoThumbnail
import com.example.util.thumbnailScrim
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal val ThumbnailRadius = 21.dp

internal data class ThumbnailBounds(val full: Rect, val visible: Rect)

internal class ThumbnailAnchor {
    var coordinates: LayoutCoordinates? = null

    fun bounds(): ThumbnailBounds? {
        val view = coordinates?.takeIf { it.isAttached } ?: return null
        val visible = view.boundsInRoot()
        if (visible.isEmpty) return null
        // A partially scrolled card must retain its complete image scale as well as its visible crop.
        return ThumbnailBounds(Rect(view.positionInRoot(), view.size.toSize()), visible)
    }
}

internal class VideoPreview(val clip: ReplayClip, val anchor: ThumbnailAnchor) {
    val openingBounds = anchor.bounds()
}

internal class VideoPreviewMotion(val preview: VideoPreview) {
    val progress = Animatable(0f)
    var closing by mutableStateOf(false)
        private set
    var origin by mutableStateOf(preview.openingBounds)
        private set
    var videoBounds by mutableStateOf<Rect?>(null)
    var pull by mutableFloatStateOf(0f)
    var rebound: Job? = null
    var rendered by mutableStateOf(false)
    var decoderEnabled by mutableStateOf(false)

    fun close() {
        if (closing) return
        // The list can reflow during playback, e.g. when entering and leaving landscape.
        rebound?.cancel()
        origin = preview.anchor.bounds()
        closing = true
    }
}

@Composable
internal fun rememberPreviewMotion(preview: VideoPreview, onDismiss: () -> Unit): VideoPreviewMotion {
    val motion = remember(preview) { VideoPreviewMotion(preview) }
    LaunchedEffect(motion, motion.closing) {
        // Wait for the first layout before starting the clock, especially on a cold launch.
        if (!motion.closing) withFrameNanos { }
        val target = if (motion.closing) 0f else 1f
        val duration = (300 * kotlin.math.abs(target - motion.progress.value)).roundToInt()
        motion.progress.animateTo(target, tween(duration, easing = FastOutSlowInEasing))
        if (motion.closing) {
            onDismiss()
        } else {
            // Loading a first TextureView/codec can otherwise consume the entire entrance animation.
            motion.decoderEnabled = true
        }
    }
    return motion
}

@Composable
internal fun Modifier.pullToClose(motion: VideoPreviewMotion, enabled: Boolean): Modifier {
    val density = LocalDensity.current
    val threshold = with(density) { 104.dp.toPx() }
    return draggable(
        orientation = Orientation.Vertical, enabled = enabled && !motion.closing,
        state = rememberDraggableState { dy -> motion.pull = (motion.pull + dy).coerceAtLeast(0f) },
        onDragStarted = { motion.rebound?.cancel() },
        onDragStopped = { velocity ->
            val fling = motion.pull > threshold * .18f && velocity > threshold * 10f
            if (motion.pull >= threshold || fling) {
                motion.close()
            } else if (motion.pull > 0f && !motion.closing) {
                motion.rebound = launch {
                    animate(motion.pull, 0f, animationSpec = spring(dampingRatio = 1f, stiffness = 380f)) { value, _ ->
                        motion.pull = value
                    }
                }
            }
        }
    )
}

internal fun Modifier.previewControls(motion: VideoPreviewMotion) = graphicsLayer {
    val fade = ((motion.progress.value - .68f) / .32f).coerceIn(0f, 1f)
    alpha = fade * (1f - motion.pull / 86.dp.toPx()).coerceIn(0f, 1f)
}

private fun Rect.fit(aspect: Float, crop: Boolean = false): Rect {
    val w = if (crop) maxOf(width, height * aspect) else minOf(width, height * aspect)
    val h = w / aspect
    return Rect(center.x - w / 2, center.y - h / 2, center.x + w / 2, center.y + h / 2)
}

private fun DrawScope.drawFrame(image: ImageBitmap, rect: Rect, opacity: Float) {
    drawImage(
        image, dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
        dstSize = IntSize(rect.width.roundToInt(), rect.height.roundToInt()), alpha = opacity
    )
}

// Only transform the drawn layer. Re-measuring the TextureView on every frame would resize the decoder surface.
@Composable
internal fun Modifier.sharedVideoFrame(motion: VideoPreviewMotion): Modifier {
    val thumbnail = rememberVideoThumbnail(motion.preview.clip)
    val frame = remember(thumbnail) { thumbnail?.frame?.asImageBitmap() }
    val backdrop = remember(thumbnail) { thumbnail?.backdrop?.asImageBitmap() }
    val ready = animateFloatAsState(if (motion.rendered) 1f else 0f, tween(110), label = "First video frame")
    return drawWithCache {
        val path = Path()
        val screen = Rect(Offset.Zero, size)
        val radius = ThumbnailRadius.toPx()
        onDrawWithContent {
            val p = motion.progress.value
            val pull = motion.pull.coerceAtMost(size.height * .8f)
            if (p == 1f && pull == 0f && ready.value == 1f) {
                drawContent()
                return@onDrawWithContent
            }
            val source = motion.origin
            val shrink = (pull / size.height * .64f).coerceAtMost(.26f)
            val destination = Rect(
                size.width * shrink / 2, pull,
                size.width * (1f - shrink / 2), pull + size.height * (1f - shrink)
            )
            val bounds = lerp(source?.full ?: screen, destination, p)
            val visible = lerp(source?.visible ?: screen, destination, p)
            val corner = radius * (1f - p + p * (pull / radius).coerceAtMost(1f))
            path.reset()
            path.addRoundRect(RoundRect(bounds, CornerRadius(corner)))
            val video = motion.videoBounds ?: screen
            val aspect = if (frame != null) frame.width.toFloat() / frame.height else video.width / video.height
            val start = source?.full?.fit(aspect, crop = aspect >= 1f) ?: video
            val end = Rect(
                destination.topLeft + video.topLeft * (1f - shrink),
                destination.topLeft + video.bottomRight * (1f - shrink)
            ).fit(aspect)
            val image = lerp(start, end, p)
            val poster = 1f - ready.value * ((p - .54f) / .46f).coerceIn(0f, 1f)
            clipRect(visible.left, visible.top, visible.right, visible.bottom) {
                clipPath(path) {
                    drawRect(Color.Black)
                    val scale = image.width / video.width
                    withTransform({
                        translate(image.center.x - video.center.x, image.center.y - video.center.y)
                        scale(scale, scale, video.center)
                    }) { this@onDrawWithContent.drawContent() }
                    if (poster > 0f) {
                        drawRect(Color(0xFF202C3D), alpha = poster * (1f - p))
                        if (backdrop != null && p < 1f) {
                            drawFrame(backdrop, bounds.fit(backdrop.width.toFloat() / backdrop.height, true),
                                .43f * (1f - p))
                        }
                        if (frame != null) drawFrame(frame, image, poster)
                        if (p < 1f) {
                            inset(bounds.left, bounds.top, size.width - bounds.right, size.height - bounds.bottom) {
                                drawRect(thumbnailScrim, alpha = 1f - p)
                            }
                        }
                    }
                }
            }
        }
    }
}
