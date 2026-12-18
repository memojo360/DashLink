package dev.caraalink.video

import android.annotation.SuppressLint
import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.SurfaceTexture
import android.os.Bundle
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView

/**
 * Car-side view for a live Android Auto session: the decoded video,
 * letterboxed to its real resolution, with touches forwarded live
 * (down/move/up) rather than replayed as a synthesized stroke -- AA expects
 * real-time touch, not a single gesture like phone mirroring does.
 */
class AaCarPresentation(
    context: Context,
    display: Display,
    private val videoWidth: Int,
    private val videoHeight: Int,
    /**
     * What we told AA to pad the frame with (see AaServiceDiscovery's
     * autoMargin()) -- confirmed from mrmees/open-android-auto's own docs
     * (docs/video-resolution.md, GPL-3.0, facts only): the phone renders
     * its UI into a CENTERED sub-region of the frame and fills the margin
     * itself with black, and the head unit is expected to crop that black
     * out, not just scale the whole (content+black) frame to fit. We were
     * doing the latter -- scaling the full frame shrinks the actual
     * content more than necessary, which is the "could be sized bigger"
     * extra black space reported live. Zero when autoCrop/margins aren't
     * in use (e.g. FILL mode, which sends no margin at all).
     */
    private val widthMargin: Int = 0,
    private val heightMargin: Int = 0,
    private val onSurface: (Surface?) -> Unit,
    private val onTouch: (pointers: List<Triple<Int, Int, Int>>, actionIndex: Int, action: Int) -> Unit,
) : Presentation(context, display) {

    private var surface: Surface? = null
    private val touchLogger = dev.caraalink.diagnostics.DiagnosticLogger(context, "aa-touch")
    private val videoLogger = dev.caraalink.diagnostics.DiagnosticLogger(context, "aa-render")
    private var textureUpdates = 0L

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(context).apply { setBackgroundColor(Color.BLACK) }

        // This is drawn by the same car-side Presentation on the same virtual
        // display as AA, isolating virtual-display -> encoder -> USB rendering.
        if (dev.caraalink.settings.AppSettings.haimaVideoTestPattern(context)) {
            videoLogger.log("DIAG mode=COLOR_BARS display=" + display.displayId + " video=" + videoWidth + "x" + videoHeight)
            root.addView(AaVideoTestPatternView(context), FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            ))
            dev.caraalink.diagnostics.PerfStats.attachHud(context, root)
            setContentView(root)
            return
        }

        // Alternate decoder target for devices where TextureView composition is problematic.
        if (dev.caraalink.settings.AppSettings.aaUseSurfaceView(context)) {
            showSurfaceView(root)
            return
        }

        val area = FrameLayout(context)
        val texture = TextureView(context)
        // The handshake can take a while; say so until the first frame lands instead of showing black.
        val starting = TextView(context).apply {
            setText(dev.caraalink.R.string.car_starting)
            textSize = 24f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                st.setDefaultBufferSize(videoWidth, videoHeight)
                surface = Surface(st).also { s ->
                    videoLogger.log("DIAG surface available texture=${w}x${h} video=${videoWidth}x${videoHeight} valid=${s.isValid}")
                    onSurface(s)
                }
            }
            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                videoLogger.log("DIAG surface destroyed updates=$textureUpdates surfaceValid=${surface?.isValid}")
                onSurface(null)
                surface?.release()
                surface = null
                return true
            }
            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {
                textureUpdates++
                if (textureUpdates <= 5 || textureUpdates % 60L == 0L) videoLogger.log("DIAG TextureView updated count=$textureUpdates size=${texture.width}x${texture.height} surfaceValid=${surface?.isValid}")
                if (starting.visibility != View.GONE) starting.visibility = View.GONE
            }
        }
        // Multi-touch (pinch/rotate): AA's TouchEvent.touch_location is a
        // repeated field (confirmed from mrmees/open-android-auto's
        // docs/protocol-reference.md, GPL-3.0, field numbers only) -- every
        // currently-down finger goes in one message, with actionIndex saying
        // which one triggered this particular down/up/move.
        installTouchHandling(texture)
        area.clipChildren = true
        area.addView(texture, FrameLayout.LayoutParams(0, 0, Gravity.CENTER))
        area.addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ ->
            val aw = r - l
            val ah = b - t
            if (aw <= 0 || ah <= 0) return@addOnLayoutChangeListener
            // AA has no resolution matching CarbitLink's 2.67:1 panel (confirmed:
            // the car reports 1920x720, AA only offers 16:9-family sizes), so one
            // of these two tradeoffs is unavoidable. FIT (min) letterboxes/
            // pillarboxes with nothing cropped; FILL (max) covers the whole
            // panel and relies on `area.clipChildren` to cut off the overflow.
            // With a margin in use, the real content region is smaller than
            // the full frame -- scale against THAT so the content (not the
            // content-plus-AA's-own-black-padding) fills the available
            // space; the margin portion then extends past the screen edge
            // and gets clipped by area.clipChildren, cropping the black out
            // exactly as the protocol doc describes.
            val contentWidth = (videoWidth - widthMargin).coerceAtLeast(1)
            val contentHeight = (videoHeight - heightMargin).coerceAtLeast(1)
            val scale = if (dev.caraalink.settings.AppSettings.aaFillMode(context) == dev.caraalink.settings.AppSettings.AaFillMode.FILL) {
                maxOf(aw.toFloat() / contentWidth, ah.toFloat() / contentHeight)
            } else {
                minOf(aw.toFloat() / contentWidth, ah.toFloat() / contentHeight)
            }
            val w = (videoWidth * scale).toInt()
            val h = (videoHeight * scale).toInt()
            val lp = texture.layoutParams as FrameLayout.LayoutParams
            if (lp.width != w || lp.height != h) {
                lp.width = w
                lp.height = h
                texture.post { texture.layoutParams = lp }
            }
        }
        root.addView(area, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(starting, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        dev.caraalink.diagnostics.PerfStats.attachHud(context, root)
        videoLogger.log("DIAG presentation created display=${display.displayId} video=${videoWidth}x${videoHeight} margins=${widthMargin}x${heightMargin}")
        setContentView(root)
    }


    @SuppressLint("ClickableViewAccessibility")
    private fun installTouchHandling(target: View) {
        var lastMoveAt = 0L
        target.setOnTouchListener { v, ev ->
            val action = when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> 0
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> 1
                MotionEvent.ACTION_MOVE -> {
                    val now = android.os.SystemClock.uptimeMillis()
                    if (now - lastMoveAt < 30) return@setOnTouchListener true
                    lastMoveAt = now
                    2
                }
                else -> return@setOnTouchListener true
            }
            val contentWidth = (videoWidth - widthMargin).coerceAtLeast(1)
            val contentHeight = (videoHeight - heightMargin).coerceAtLeast(1)
            val pointers = (0 until ev.pointerCount).map { i ->
                val fullX = (ev.getX(i) / v.width * videoWidth).toInt()
                val fullY = (ev.getY(i) / v.height * videoHeight).toInt()
                val x = (fullX - widthMargin / 2).coerceIn(0, contentWidth - 1)
                val y = (fullY - heightMargin / 2).coerceIn(0, contentHeight - 1)
                Triple(x, y, ev.getPointerId(i))
            }
            if (action == 0) {
                touchLogger.log("DOWN renderer=" + target.javaClass.simpleName + " rawX=" + ev.getX(0) + " rawY=" + ev.getY(0) + " viewW=" + v.width + " viewH=" + v.height + " -> mappedX=" + pointers[0].first + " mappedY=" + pointers[0].second)
            }
            onTouch(pointers, ev.actionIndex, action)
            true
        }
    }

    private fun showSurfaceView(root: FrameLayout) {
        val area = FrameLayout(context).apply { clipChildren = true }
        val video = SurfaceView(context)
        video.holder.setFixedSize(videoWidth, videoHeight)
        area.addView(video, FrameLayout.LayoutParams(0, 0, Gravity.CENTER))
        installTouchHandling(video)
        video.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                surface = holder.surface
                videoLogger.log("DIAG SurfaceView surfaceCreated valid=" + holder.surface.isValid + " buffer=" + videoWidth + "x" + videoHeight)
                onSurface(holder.surface)
            }
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                videoLogger.log("DIAG SurfaceView surfaceChanged view=" + width + "x" + height + " buffer=" + videoWidth + "x" + videoHeight)
            }
            override fun surfaceDestroyed(holder: SurfaceHolder) {
                videoLogger.log("DIAG SurfaceView surfaceDestroyed")
                onSurface(null)
                surface = null
            }
        })
        area.addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ ->
            val aw = r - l
            val ah = b - t
            if (aw <= 0 || ah <= 0) return@addOnLayoutChangeListener
            val cw = (videoWidth - widthMargin).coerceAtLeast(1)
            val ch = (videoHeight - heightMargin).coerceAtLeast(1)
            val scale = if (dev.caraalink.settings.AppSettings.aaFillMode(context) == dev.caraalink.settings.AppSettings.AaFillMode.FILL) {
                maxOf(aw.toFloat() / cw, ah.toFloat() / ch)
            } else {
                minOf(aw.toFloat() / cw, ah.toFloat() / ch)
            }
            val lp = video.layoutParams as FrameLayout.LayoutParams
            val w = (videoWidth * scale).toInt()
            val h = (videoHeight * scale).toInt()
            if (lp.width != w || lp.height != h) {
                lp.width = w
                lp.height = h
                video.layoutParams = lp
            }
        }
        root.addView(area, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        dev.caraalink.diagnostics.PerfStats.attachHud(context, root)
        videoLogger.log("DIAG presentation created renderer=SurfaceView display=" + display.displayId + " video=" + videoWidth + "x" + videoHeight)
        setContentView(root)
    }

    private fun dp(v: Int) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics,
    ).toInt()
}


/** Static color-bar target for isolating the virtual-display and CarbitLink output path. */
private class AaVideoTestPatternView(context: Context) : View(context) {
    private val logger = dev.caraalink.diagnostics.DiagnosticLogger(context, "aa-render")
    private var drawCount = 0L
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.LEFT }
    private val bars = intArrayOf(Color.WHITE, Color.YELLOW, Color.CYAN, Color.GREEN, Color.MAGENTA, Color.RED, Color.BLUE, Color.BLACK)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        drawCount++
        if (drawCount <= 5 || drawCount % 60L == 0L) {
            logger.log("DIAG color-bar onDraw #${drawCount} view=${width}x$height canvas=${canvas.width}x${canvas.height}")
        }
        val barHeight = height * 0.72f
        val barWidth = width.toFloat() / bars.size
        bars.forEachIndexed { index, color ->
            paint.color = color
            canvas.drawRect(index * barWidth, 0f, (index + 1) * barWidth + 1f, barHeight, paint)
        }
        val gray = intArrayOf(Color.WHITE, 0xFFBFBFBF.toInt(), 0xFF808080.toInt(), 0xFF404040.toInt(), Color.BLACK)
        val grayWidth = width.toFloat() / gray.size
        gray.forEachIndexed { index, color ->
            paint.color = color
            canvas.drawRect(index * grayWidth, barHeight, (index + 1) * grayWidth + 1f, height.toFloat(), paint)
        }
        paint.color = Color.RED
        paint.textSize = (height * 0.045f).coerceAtLeast(18f)
        paint.setShadowLayer(3f, 1f, 1f, Color.BLACK)
        canvas.drawText("OTOBRIDGE 2.0.3 | VIRTUAL DISPLAY TEST", 24f, height * 0.94f, paint)
        paint.clearShadowLayer()
    }
}
