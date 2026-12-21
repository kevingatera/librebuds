/*
    LibrePods - AirPods liberated from Apple’s ecosystem
    Copyright (C) 2025 LibrePods contributors

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>.
    Modified for LibreBuds (2026): adapted to FreeBuds; see NOTICE.
*/


package io.github.librebuds.popup

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.SurfaceTexture
import android.graphics.drawable.Animatable
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.TextureView
import android.view.View
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.graphics.get
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.librebuds.LibreBudsApp
import io.github.librebuds.MainActivity
import io.github.librebuds.R
import io.github.librebuds.state.AppPreferences
import io.github.librebuds.ui.DeviceUi
import io.github.librebuds.ui.DeviceViewModel
import io.github.librebuds.ui.components.Pro5Finish
import io.github.librebuds.ui.messageRes
import io.github.librebuds.ui.model.NoiseControlMode
import io.github.librebuds.ui.model.listedModes
import io.github.librebuds.ui.model.offeredModes
import io.github.librebuds.ui.theme.DesignSystem
import io.github.librebuds.ui.theme.LibreBudsTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The case-open popup: a card at the bottom of the screen with the model name, its artwork, a gauge
 * each for left, right and case, and, once these earbuds are connected, their noise control (sent
 * through the same [DeviceViewModel] as the device screen). It never connects to or takes over the
 * earbuds itself. Tapping the card opens the app; the close button, a tap outside and a swipe down
 * dismiss it. A preview shows sample values and sends nothing. All calls must come from the main thread.
 */
@SuppressLint("ClickableViewAccessibility")
class PopupWindow(
    context: Context,
    private val onCloseCallback: () -> Unit = {}
) : CasePopup, PopupCardActions {
    // A receiver's context is a restricted wrapper; the application context outlives it.
    private val context: Context = context.applicationContext
    private val owner = OverlayOwner()
    private val mView = FrameLayout(this.context)

    /** Where the clip or drawing plays; the card hosts it. Clips are framed larger than the slot and cropped. */
    private val artSlot = FrameLayout(this.context).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        // The clip is larger than the slot; its backdrop must not spill over the title above.
        outlineProvider = ViewOutlineProvider.BOUNDS
        clipToOutline = true
    }
    private var isClosing = false
    private val autoCloseHandler = Handler(Looper.getMainLooper())
    private val autoCloseRunnable = Runnable { close() }
    private var stateCollector: Job? = null
    private var clip: ClipPlayer? = null
    private var preview = false
    private var showOff = true
    private var material = false
    private var deviceViewModel: DeviceViewModel? = null

    private var model by mutableStateOf<PopupModel?>(null)
    private var backdrop by mutableStateOf<Int?>(null)
    private var previewSelection by mutableStateOf<NoiseControlMode?>(null)
    private var dragOffset by mutableFloatStateOf(0f)

    override val isOpen: Boolean
        get() = mView.parent != null && !isClosing

    /** The profile of the earbuds this popup shows, once opened. */
    override val profileId: String?
        get() = model?.profileId

    @Suppress("DEPRECATION")
    private val mParams: WindowManager.LayoutParams = WindowManager.LayoutParams().apply {
        // The whole screen, with the card at the bottom inside it. A window that wraps the card has to be
        // resized and moved by the window manager on every frame the card changes height (connecting to
        // the noise row, an error line, the size animation), and its bottom edge then flickers.
        height = WindowManager.LayoutParams.MATCH_PARENT
        val displayMetrics = this@PopupWindow.context.resources.displayMetrics
        val screenWidthDp = displayMetrics.widthPixels / displayMetrics.density
        width = if (screenWidthDp >= 600) {
            (400 * displayMetrics.density).toInt()
        } else {
            WindowManager.LayoutParams.MATCH_PARENT
        }
        type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        format = PixelFormat.TRANSLUCENT
        gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        dimAmount = 0.3f
        flags = WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_FULLSCREEN or
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_DIM_BEHIND or
            // The clip plays on a TextureView, which draws nothing without hardware acceleration.
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
    }

    private val mWindowManager: WindowManager = this.context.getSystemService(WindowManager::class.java)

    /** The card; it slides, the full-screen window around it stays put. */
    private val cardView = ComposeView(this.context)

    /** How far the card moves to leave the screen: its height plus the margin and bar below it. */
    private fun cardTravel(): Float = (cardView.height + mView.paddingBottom).toFloat()

    init {
        // A tap anywhere around the card closes it.
        mView.setOnClickListener { close() }

        owner.attachTo(mView)
        cardView.setContent { CardContent() }
        mView.addView(cardView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
    }

    /** Shows the popup; returns false when the window could not be added (for example, the overlay permission was revoked). */
    fun open(model: PopupModel, art: PopupArt, preview: Boolean = false): Boolean {
        try {
            if (mView.windowToken == null && mView.parent == null && !isClosing) {
                this.model = model
                this.preview = preview
                val preferences = AppPreferences(context)
                showOff = preferences.showOffMode
                material = preferences.designSystem == DesignSystem.Material
                if (preview) {
                    val listed = listedModes(LibreBudsApp.from(context).profile(model.profileId))
                    previewSelection = previewMode(offeredModes(listed, showOff))
                } else {
                    deviceViewModel = deviceViewModel()
                }
                // Clear of the gesture or button bar, which the window (laid out without limits) would otherwise sit under.
                val margin = (CARD_MARGIN_DP * context.resources.displayMetrics.density).toInt()
                val navigation = mWindowManager.currentWindowMetrics.windowInsets.getInsets(WindowInsets.Type.navigationBars()).bottom
                mView.setPadding(margin, margin, margin, margin + navigation)
                showArt(art)

                // Off screen until the slide-in starts, so the first frame never shows the card in place.
                cardView.translationY = mView.resources.displayMetrics.heightPixels.toFloat()
                mView.alpha = 1f
                mWindowManager.addView(mView, mParams)
                owner.resume()
                slideInOnFirstDraw()

                if (!preview) collectState()
                restartAutoClose()
                return true
            }
            return false
        } catch (e: Exception) {
            Log.e("PopupWindow", "Error opening popup: ${e.message}")
            removeView()
            onCloseCallback()
            return false
        }
    }

    /** The device screen's controller state, for the noise control; dropped with the window. */
    private fun deviceViewModel(): DeviceViewModel {
        val app = LibreBudsApp.from(context)
        val factory = viewModelFactory { initializer { DeviceViewModel(app.repository, app::profile) } }
        return ViewModelProvider(owner, factory)[DeviceViewModel::class.java]
    }

    @Composable
    private fun CardContent() {
        val model = model ?: return
        val device = deviceViewModel?.ui?.collectAsStateWithLifecycle()?.value
        LibreBudsTheme(m3eEnabled = material) {
            PopupCard(cardState(model, device), artSlot, this, dragOffset = { dragOffset })
        }
    }

    private fun cardState(model: PopupModel, device: DeviceUi?): PopupCardState {
        val controls = if (preview) {
            popupControls(
                preview = true, connected = false, ancSupported = true,
                listed = listedModes(LibreBudsApp.from(context).profile(model.profileId)),
                showOff = showOff, selected = previewSelection,
            )
        } else {
            popupControls(
                preview = false,
                connected = model.connected && device?.state?.isConnected == true,
                ancSupported = device?.state?.capabilities?.contains("anc") == true,
                listed = device?.listedModes.orEmpty(),
                showOff = showOff,
                selected = device?.selectedNoiseMode,
            )
        }
        return PopupCardState(
            title = model.title,
            subtitle = if (preview) context.getString(R.string.preview_levels) else null,
            gauges = popupGauges(model.batteries),
            controls = controls,
            error = device?.error?.messageRes()?.takeIf { controls is PopupControls.Noise },
            backdrop = backdrop,
            artHeightDp = popupArtHeightDp(mWindowManager.currentWindowMetrics.bounds.height() / context.resources.displayMetrics.density),
        )
    }

    /**
     * LibrePods' slide-in (500 ms, decelerating), started once the card is laid out and about to draw
     * its first frame, from just below the screen edge by the card's own height. LibrePods starts at
     * the screen height, so on a tall phone about the first third of the animation runs off screen
     * and the card then rushes in; starting at the card height shows the whole deceleration. Starting
     * on the first draw keeps the window's first, most expensive frame out of the animation.
     */
    private fun slideInOnFirstDraw() {
        mView.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                mView.viewTreeObserver.removeOnPreDrawListener(this)
                if (isClosing) return true
                val from = cardTravel().takeIf { cardView.height > 0 } ?: mView.resources.displayMetrics.heightPixels.toFloat()
                cardView.translationY = from
                ObjectAnimator.ofPropertyValuesHolder(cardView, PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, from, 0f)).apply {
                    duration = SLIDE_IN_MILLIS
                    interpolator = DecelerateInterpolator()
                    start()
                }
                return true
            }
        })
    }

    /** Replaces the shown model, for example with the exact battery once the earbuds connected. */
    fun update(model: PopupModel) {
        this.model = model
    }

    /** Follows the live connection while open; the beacon values stay until the earbuds connect. */
    private fun collectState() {
        val app = LibreBudsApp.from(context)
        stateCollector?.cancel()
        stateCollector = app.appScope.launch {
            app.repository.state.collect { state ->
                model?.let { update(it.withState(state)) }
            }
        }
    }

    /** Any interaction gives the user the full time again, so the card does not vanish mid-use. */
    private fun restartAutoClose() {
        autoCloseHandler.removeCallbacks(autoCloseRunnable)
        if (!isClosing) autoCloseHandler.postDelayed(autoCloseRunnable, POPUP_AUTO_CLOSE_MILLIS)
    }

    override fun openApp() {
        if (isClosing) return
        try {
            context.startActivity(MainActivity.openIntent(context, model?.address))
        } catch (e: Exception) {
            Log.w("PopupWindow", "Could not open the app: ${e.message}")
        }
        close()
    }

    override fun selectMode(mode: NoiseControlMode) {
        if (isClosing) return
        restartAutoClose()
        // The preview is a demo: it only moves the selection and never reaches the earbuds.
        if (preview) previewSelection = mode else deviceViewModel?.selectNoiseMode(mode)
    }

    override fun dragStarted() {
        autoCloseHandler.removeCallbacks(autoCloseRunnable)
    }

    override fun drag(deltaPx: Float) {
        if (isClosing) return
        dragOffset = (dragOffset + deltaPx).coerceAtLeast(0f)
    }

    override fun dragStopped(velocityPxPerSecond: Float) {
        if (isClosing) return
        if (swipeDismisses(dragOffset, cardTravel(), velocityPxPerSecond)) {
            dismissFromDrag()
        } else {
            ValueAnimator.ofFloat(dragOffset, 0f).apply {
                duration = SNAP_BACK_MILLIS
                interpolator = DecelerateInterpolator()
                addUpdateListener { dragOffset = it.animatedValue as Float }
                start()
            }
            restartAutoClose()
        }
    }

    /** Continues the swipe down off the screen, from wherever the finger let go. */
    private fun dismissFromDrag() {
        beginClose()
        ValueAnimator.ofFloat(dragOffset, cardTravel()).apply {
            duration = SWIPE_OUT_MILLIS
            interpolator = AccelerateInterpolator()
            addUpdateListener { dragOffset = it.animatedValue as Float }
            addListener(closeListener())
            start()
        }
    }

    private fun showArt(art: PopupArt) {
        val finish = Pro5Finish.forProfile(model?.profileId, AppPreferences(context).pro5ArtFinish)
        val video = when {
            art.variant != ArtVariant.VIDEO -> null
            finish != Pro5Finish.WHITE -> art.videoDark
            else -> videoFor(art)
        }
        if (video == null) {
            showAnimation(art.avdRes)
        } else {
            artSlot.setRenderEffect(finish.effect(video = true))
            showVideo(video, art.avdRes, art.focus, matchBackdrop = finish == Pro5Finish.WHITE)
        }
    }

    /** The clip matching the current light or dark mode. */
    private fun videoFor(art: PopupArt): Int? {
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        return if (night) art.videoDark else art.videoLight
    }

    private fun showAnimation(avdRes: Int) {
        releasePlayer()
        backdrop = null
        artSlot.setRenderEffect(null)
        artSlot.removeAllViews()
        val image = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            imageTintList = context.getColorStateList(R.color.popup_text)
            setImageResource(avdRes)
        }
        artSlot.addView(image, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        (image.drawable as? Animatable)?.start()
    }

    /**
     * Plays the clip once, muted and without audio focus, so the user's music keeps playing; the last
     * frame (the open case) stays on screen. A TextureView, unlike VideoView's SurfaceView, moves with
     * the card's slide-in, can be cropped by the slot and can be read back, which [matchCardToFrame]
     * needs. The player is prepared off the main thread while the window is still being added
     * ([ClipPlayer]) and starts on the first frame the surface allows. The view stays invisible until
     * the first frame is drawn, so the slot never shows an empty or black square.
     *
     * When the clip's own backdrop shows ([matchBackdrop]: the clip is not keyed by a finish effect),
     * the card takes that colour, so there is no seam around the video. A keyed clip has no backdrop,
     * and the card keeps the theme's colour.
     */
    private fun showVideo(videoRes: Int, fallbackAvdRes: Int, focus: ClipFocus, matchBackdrop: Boolean) {
        releasePlayer()
        val nominal = context.getColor(R.color.popup_video_background)
        backdrop = if (matchBackdrop) nominal else null
        artSlot.removeAllViews()
        val player = ClipPlayer(context, videoRes) {
            Log.w("PopupWindow", "Popup clip failed; showing the drawing")
            showAnimation(fallbackAvdRes)
        }
        clip = player
        player.prepare()
        val texture = TextureView(context).apply {
            isOpaque = false
            alpha = 0f
        }
        texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            private var sampled = false

            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                player.attach(surface)
            }

            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
                if (sampled) return
                sampled = true
                if (matchBackdrop) matchCardToFrame(texture, nominal)
                texture.alpha = 1f
            }

            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit

            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                // The player owns the Surface made from this texture and releases both on its thread.
                player.release()
                if (clip === player) clip = null
                return true
            }
        }
        artSlot.addView(texture, placed(focus))
        // The slot's size is known only once the card is laid out, and changes with the configuration.
        artSlot.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                artSlot.post { if (texture.parent === artSlot) texture.layoutParams = placed(focus) }
            }
        }
    }

    /** The clip square, sized and shifted so its last frame's [focus] band fills the slot ([clipPlacement]). */
    private fun placed(focus: ClipFocus): FrameLayout.LayoutParams {
        if (artSlot.width == 0 || artSlot.height == 0) return FrameLayout.LayoutParams(0, 0)
        val placement = clipPlacement(artSlot.width, artSlot.height, focus)
        return FrameLayout.LayoutParams(placement.size, placement.size, Gravity.TOP or Gravity.START).apply {
            leftMargin = placement.x
            topMargin = placement.y
        }
    }

    /** Tints the card to the corner of the first rendered frame, which is pure clip background. */
    private fun matchCardToFrame(texture: TextureView, nominal: Int) {
        // Downscaled, so the corner pixel averages a patch of background instead of one decoded pixel.
        val corner = runCatching { texture.getBitmap(16, 16)?.let { bitmap -> bitmap[0, 0].also { bitmap.recycle() } } }.getOrNull()
        backdrop = cardColorFor(nominal, corner)
    }

    private fun releasePlayer() {
        clip?.release()
        clip = null
    }

    override fun close() {
        try {
            if (isClosing || mView.parent == null) return
            beginClose()
            ObjectAnimator.ofFloat(cardView, "translationY", cardTravel()).apply {
                duration = SLIDE_IN_MILLIS
                interpolator = AccelerateInterpolator()
                addListener(closeListener())
                start()
            }
        } catch (e: Exception) {
            Log.e("PopupWindow", "Error closing popup: ${e.message}")
            removeView()
            isClosing = false
            onCloseCallback()
        }
    }

    private fun beginClose() {
        isClosing = true
        autoCloseHandler.removeCallbacks(autoCloseRunnable)
        stateCollector?.cancel()
        stateCollector = null
    }

    private fun closeListener() = object : AnimatorListenerAdapter() {
        override fun onAnimationEnd(animation: Animator) {
            removeView()
            isClosing = false
            onCloseCallback()
        }
    }

    private fun removeView() {
        autoCloseHandler.removeCallbacks(autoCloseRunnable)
        releasePlayer()
        stateCollector?.cancel()
        stateCollector = null
        try {
            if (mView.parent != null) {
                mWindowManager.removeView(mView)
            }
        } catch (e: Exception) {
            Log.e("PopupWindow", "Error removing view: ${e.message}")
        }
        // Cancels a noise-control request still in flight with the card's ViewModel; the device state converges on its own.
        owner.destroy()
    }

    private companion object {
        /** LibrePods' popup slides in and out in 500 ms. */
        const val SLIDE_IN_MILLIS = 500L
        const val SNAP_BACK_MILLIS = 200L
        const val SWIPE_OUT_MILLIS = 200L
        const val CARD_MARGIN_DP = 12
    }
}
