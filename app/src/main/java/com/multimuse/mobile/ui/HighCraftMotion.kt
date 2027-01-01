package com.multimuse.mobile.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.max
import kotlin.math.min

/**
 * Reusable implementations of the 10 High-Craft Transitions for MULTI Muse Mobile v21:
 * 1. Magnetic button      6. Search expand
 * 2. Toggle squash        7. Skeleton handoff
 * 3. Tab pill glide       8. Origin-aware menu
 * 4. Hold to confirm      9. Velocity tilt
 * 5. Button to progress  10. Liquid heart (see LiquidHeartView.kt)
 */
object HighCraftMotion {

    private val handler = Handler(Looper.getMainLooper())

    /** #1 Magnetic button: gentle damped pull toward finger + elastic spring return */
    @SuppressLint("ClickableViewAccessibility")
    fun attachMagnetic(view: View, maxOffsetDp: Float = 6f) {
        val maxPx = maxOffsetDp * view.resources.displayMetrics.density
        var downX = 0f
        var downY = 0f
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).start()
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ((event.rawX - downX) * 0.28f).coerceIn(-maxPx, maxPx)
                    val dy = ((event.rawY - downY) * 0.28f).coerceIn(-maxPx, maxPx)
                    v.translationX = dx
                    v.translationY = dy
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate()
                        .translationX(0f)
                        .translationY(0f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(320)
                        .setInterpolator(OvershootInterpolator(2.2f))
                        .start()
                }
            }
            false // preserve click listener
        }
    }

    /** #2 Toggle squash: elastic stretch & snap on switch flip */
    fun applyToggleSquash(switchView: View) {
        switchView.animate().cancel()
        switchView.scaleX = 1.28f
        switchView.scaleY = 0.80f
        switchView.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(320)
            .setInterpolator(OvershootInterpolator(2.4f))
            .start()
    }

    /** #3 Tab pill glide: smoothly glides a shared pill indicator to the selected view */
    fun glidePillTo(pill: View, target: View, animate: Boolean = true) {
        if (target.width == 0 || target.height == 0) {
            target.post { glidePillTo(pill, target, animate = false) }
            return
        }
        val targetX = target.left.toFloat()
        val targetW = target.width
        val lp = pill.layoutParams
        if (!animate) {
            pill.x = targetX
            lp.width = targetW
            pill.layoutParams = lp
            pill.visibility = View.VISIBLE
            return
        }
        val startX = pill.x
        val startW = if (pill.width > 0) pill.width else targetW
        pill.visibility = View.VISIBLE
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 320L
            interpolator = OvershootInterpolator(0.95f)
            addUpdateListener { anim ->
                val f = anim.animatedValue as Float
                pill.x = startX + (targetX - startX) * f
                val w = (startW + (targetW - startW) * f).toInt().coerceAtLeast(1)
                val params = pill.layoutParams
                params.width = w
                pill.layoutParams = params
            }
            start()
        }
    }

    /** #4 Hold to confirm: press-and-hold radial/linear fill before triggering destructive clear */
    @SuppressLint("ClickableViewAccessibility")
    fun attachHoldToConfirm(
        container: View,
        fillBar: View,
        durationMs: Long = 800L,
        onShortTap: () -> Unit,
        onConfirm: () -> Unit
    ) {
        var fillAnim: ValueAnimator? = null
        var confirmed = false
        var startMs = 0L

        fillBar.pivotX = 0f
        fillBar.scaleX = 0f
        fillBar.visibility = View.VISIBLE

        container.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    confirmed = false
                    startMs = System.currentTimeMillis()
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(120).start()
                    fillAnim?.cancel()
                    fillAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                        duration = durationMs
                        addUpdateListener { a ->
                            fillBar.scaleX = a.animatedValue as Float
                            if ((a.animatedValue as Float) >= 1f && !confirmed) {
                                confirmed = true
                                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                v.animate().scaleX(1f).scaleY(1f).setDuration(220)
                                    .setInterpolator(OvershootInterpolator(2f)).start()
                                fillBar.scaleX = 0f
                                onConfirm()
                            }
                        }
                        start()
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    fillAnim?.cancel()
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    v.animate().scaleX(1f).scaleY(1f).setDuration(200).start()
                    fillBar.animate().scaleX(0f).setDuration(180).withEndAction {
                        fillBar.scaleX = 0f
                    }.start()
                    if (!confirmed && event.actionMasked == MotionEvent.ACTION_UP &&
                        (System.currentTimeMillis() - startMs) < durationMs
                    ) {
                        onShortTap()
                    }
                    true
                }
                else -> false
            }
        }
    }

    /** #5 Button to progress: morphs a button smoothly into a spinner pill, then back */
    fun morphButtonToProgress(
        button: TextView,
        spinner: ProgressBar,
        doneLabel: String,
        originalLabel: String,
        originalBgColor: Int,
        doneBgColor: Int = Color.parseColor("#059669"),
        durationMs: Long = 900L,
        onComplete: () -> Unit
    ) {
        if (!button.isEnabled) return
        button.isEnabled = false
        val origWidth = button.width
        val circleSize = button.height.coerceAtLeast(1)
        val density = button.resources.displayMetrics.density
        val radius = 22f * density

        val bg = GradientDrawable().apply {
            cornerRadius = radius
            setColor(originalBgColor)
        }
        button.background = bg
        button.text = ""
        spinner.visibility = View.VISIBLE
        spinner.alpha = 0f
        spinner.animate().alpha(1f).setDuration(180).start()

        ValueAnimator.ofInt(origWidth, circleSize).apply {
            duration = 280L
            interpolator = DecelerateInterpolator()
            addUpdateListener { a ->
                val lp = button.layoutParams
                lp.width = a.animatedValue as Int
                button.layoutParams = lp
            }
            start()
        }

        handler.postDelayed({
            spinner.animate().alpha(0f).setDuration(120).withEndAction {
                spinner.visibility = View.GONE
            }.start()
            bg.setColor(doneBgColor)
            button.text = doneLabel
            ValueAnimator.ofInt(circleSize, (origWidth * 0.65f).toInt().coerceAtLeast(circleSize)).apply {
                duration = 260L
                interpolator = OvershootInterpolator(1.2f)
                addUpdateListener { a ->
                    val lp = button.layoutParams
                    lp.width = a.animatedValue as Int
                    button.layoutParams = lp
                }
                start()
            }
            onComplete()

            handler.postDelayed({
                bg.setColor(originalBgColor)
                button.text = originalLabel
                ValueAnimator.ofInt(button.width, origWidth).apply {
                    duration = 260L
                    addUpdateListener { a ->
                        val lp = button.layoutParams
                        lp.width = a.animatedValue as Int
                        button.layoutParams = lp
                    }
                    start()
                }
                button.isEnabled = true
                handler.postDelayed({
                    val lp = button.layoutParams
                    lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                    button.layoutParams = lp
                }, 280L)
            }, 1100L)
        }, durationMs)
    }

    /** #6 Search expand: smoothly expands search field from icon trigger */
    fun toggleSearchExpand(
        searchBox: View,
        searchInput: View,
        titleGroup: View,
        addButton: View,
        expand: Boolean
    ) {
        if (expand) {
            titleGroup.animate().alpha(0f).setDuration(120).withEndAction {
                titleGroup.visibility = View.GONE
            }.start()
            addButton.visibility = View.GONE
            searchBox.visibility = View.VISIBLE
            searchBox.alpha = 0f
            searchBox.scaleX = 0.25f
            searchBox.pivotX = searchBox.width.toFloat().takeIf { it > 0f } ?: 100f
            searchBox.animate()
                .alpha(1f)
                .scaleX(1f)
                .setDuration(300)
                .setInterpolator(OvershootInterpolator(1.05f))
                .withEndAction {
                    searchInput.requestFocus()
                    val imm = searchInput.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    imm?.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT)
                }.start()
        } else {
            val imm = searchInput.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(searchInput.windowToken, 0)
            searchBox.animate()
                .alpha(0f)
                .scaleX(0.3f)
                .setDuration(180)
                .withEndAction {
                    searchBox.visibility = View.GONE
                    titleGroup.visibility = View.VISIBLE
                    titleGroup.alpha = 0f
                    titleGroup.animate().alpha(1f).setDuration(180).start()
                    addButton.visibility = View.VISIBLE
                }.start()
        }
    }

    /** #7 Skeleton handoff: brief shimmer pulse that cross-fades & lifts real content into view */
    fun runSkeletonHandoff(skeletonView: View, contentView: View, delayMs: Long = 220L) {
        skeletonView.visibility = View.VISIBLE
        skeletonView.alpha = 0.9f
        contentView.alpha = 0.15f
        val pulse = ValueAnimator.ofFloat(0.45f, 1f).apply {
            duration = 280L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = 1
            addUpdateListener { a -> skeletonView.alpha = a.animatedValue as Float }
            start()
        }
        handler.postDelayed({
            pulse.cancel()
            skeletonView.animate().alpha(0f).setDuration(140).withEndAction {
                skeletonView.visibility = View.GONE
            }.start()
            contentView.translationY = 18f
            contentView.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(260)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }, delayMs)
    }

    /** #8 Origin-aware menu: scales popup outward from exact anchor center */
    fun showOriginAwarePopup(anchor: View, overlay: View, card: View) {
        overlay.visibility = View.VISIBLE
        overlay.alpha = 0f
        overlay.animate().alpha(1f).setDuration(180).start()
        card.post {
            val anchorLoc = IntArray(2)
            val cardLoc = IntArray(2)
            anchor.getLocationInWindow(anchorLoc)
            card.getLocationInWindow(cardLoc)
            val px = (anchorLoc[0] + anchor.width / 2f) - cardLoc[0]
            card.pivotX = px.coerceIn(0f, card.width.toFloat().coerceAtLeast(1f))
            card.pivotY = 0f
            card.scaleX = 0.78f
            card.scaleY = 0.72f
            card.alpha = 0f
            card.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(280)
                .setInterpolator(OvershootInterpolator(1.1f))
                .start()
        }
    }

    fun hideOriginAwarePopup(overlay: View, card: View) {
        overlay.animate().alpha(0f).setDuration(160).withEndAction {
            overlay.visibility = View.GONE
        }.start()
        card.animate().scaleX(0.82f).scaleY(0.76f).alpha(0f).setDuration(160).start()
    }

    /** #9 Velocity tilt: tilts RecyclerView cards subtly proportional to scroll velocity */
    fun attachVelocityTilt(recyclerView: RecyclerView, maxDegrees: Float = 6.5f) {
        recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                val velocityTilt = max(-maxDegrees, min(maxDegrees, dy * 0.14f))
                for (i in 0 until rv.childCount) {
                    val child = rv.getChildAt(i)
                    child.cameraDistance = 6000f * rv.resources.displayMetrics.density
                    child.rotationX = velocityTilt
                }
            }

            override fun onScrollStateChanged(rv: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    for (i in 0 until rv.childCount) {
                        val child = rv.getChildAt(i)
                        child.animate()
                            .rotationX(0f)
                            .setDuration(320)
                            .setInterpolator(OvershootInterpolator(1.8f))
                            .start()
                    }
                }
            }
        })
    }
}
