package com.sajwa.app

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class BookReaderActivity : Activity() {
    private lateinit var renderer: PdfRenderer
    private lateinit var pageImage: ImageView
    private lateinit var pageLabel: TextView
    private lateinit var progress: SeekBar
    private lateinit var bookmarkButton: Button
    private lateinit var fullscreenButton: Button
    private lateinit var modeButton: Button
    private lateinit var previousButton: Button
    private lateinit var nextButton: Button
    private lateinit var stage: FrameLayout
    private lateinit var controls: LinearLayout
    private lateinit var header: LinearLayout
    private lateinit var subtitle: TextView
    private lateinit var brightnessRow: LinearLayout
    private var readerChromeVisible = true
    private lateinit var prefs: android.content.SharedPreferences
    private var page = 0
    private var doublePage = false
    private var darkReading = false
    private var fullScreen = false
    private var zoom = 1f
    private var downX = 0f
    private var downY = 0f
    private var lang = "en"
    private var forest = Color.rgb(8, 43, 35)
    private var gold = Color.rgb(217, 189, 130)
    private var paper = Color.rgb(245, 243, 236)
    private var brightnessValue = 80
    private val bookmarks = mutableSetOf<Int>()
    private var changingProgress = false
    private var isFlipping = false
    private lateinit var scaleDetector: ScaleGestureDetector

    private fun tr(en: String, bn: String, ar: String) = when (lang) { "bn" -> bn; "ar" -> ar; else -> en }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lang = intent.getStringExtra("reader_lang") ?: "en"
        forest = parseColor(intent.getStringExtra("reader_forest"), "#082b23")
        gold = parseColor(intent.getStringExtra("reader_gold"), "#d9bd82")
        paper = parseColor(intent.getStringExtra("reader_paper"), "#f5f3ec")
        darkReading = intent.getBooleanExtra("reader_dark", false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = forest
        window.navigationBarColor = forest
        prefs = getSharedPreferences("sajwa_book_reader", MODE_PRIVATE)
        bookmarks.addAll(prefs.getStringSet("quran_bookmarks", emptySet())?.mapNotNull { it.toIntOrNull() } ?: emptyList())
        brightnessValue = prefs.getInt("reader_brightness", 80)
        doublePage = prefs.getBoolean("reader_double_page", false)
        val file = File(cacheDir, "the_holy_quran.pdf")
        try {
            if (!file.exists()) assets.open("books/the_holy_quran.pdf").use { input -> FileOutputStream(file).use { output -> input.copyTo(output) } }
            renderer = PdfRenderer(android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY))
        } catch (_: Exception) { showError(); return }
        page = prefs.getInt("quran_last_page", 0).coerceIn(0, max(0, renderer.pageCount - 1))
        buildUi()
        renderPage()
        applyBrightness(brightnessValue)
    }

    private fun parseColor(value: String?, fallback: String): Int = try { Color.parseColor(value?.takeIf { it.matches(Regex("^#[0-9a-fA-F]{6}$")) } ?: fallback) } catch (_: Exception) { Color.parseColor(fallback) }

    private fun showError() {
        val text = TextView(this).apply {
            text = tr("The book could not be opened. Please reinstall the latest SAJWA update.", "বইটি খোলা যাচ্ছে না। SAJWA-এর সর্বশেষ আপডেট পুনরায় ইনস্টল করুন।", "تعذر فتح الكتاب. يرجى تثبيت أحدث تحديث من سجوى.")
            setTextColor(Color.WHITE); textSize = 18f; gravity = Gravity.CENTER; setPadding(28, 28, 28, 28); setBackgroundColor(forest)
        }
        setContentView(text)
    }

    private fun makeButton(label: String, action: () -> Unit): Button = Button(this).apply {
        text = label; textSize = 12f; setTextColor(gold); setBackgroundColor(Color.TRANSPARENT); isAllCaps = false
        setOnClickListener { action() }
    }

    private fun makeToolbarIcon(label: String, description: String, action: () -> Unit): Button = Button(this).apply {
        text = label
        contentDescription = description
        textSize = 25f
        minWidth = d(54)
        minimumWidth = d(54)
        minimumHeight = d(54)
        setPadding(0, 0, 0, 0)
        isAllCaps = false
        stateListAnimator = null
        setTextColor(gold)
        val normal = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.argb(72, 255, 255, 255), Color.argb(24, 0, 0, 0))
        ).apply {
            cornerRadius = dp(16)
            setStroke(d(1), Color.argb(220, Color.red(gold), Color.green(gold), Color.blue(gold)))
        }
        val pressed = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.argb(110, Color.red(gold), Color.green(gold), Color.blue(gold)), Color.argb(55, 255, 255, 255))
        ).apply {
            cornerRadius = dp(16)
            setStroke(d(2), gold)
        }
        background = android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
        elevation = dp(4)
        setOnClickListener { isEnabled = false; post { isEnabled = true; action() } }
    }

    private fun dp(value: Int): Float = value * resources.displayMetrics.density
    private fun d(value: Int): Int = dp(value).toInt()

    private fun applyPageButtonTheme(button: Button) {
        val base = if (darkReading) Color.rgb(31, 39, 35) else forest
        fun shade(color: Int, factor: Float): Int = Color.rgb(
            (Color.red(color) * factor).toInt().coerceIn(0, 255),
            (Color.green(color) * factor).toInt().coerceIn(0, 255),
            (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        )
        val normal = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(shade(base, 1.16f), shade(base, .78f))
        ).apply {
            cornerRadius = dp(10)
            setStroke(dp(1).toInt(), gold)
        }
        val pressed = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(shade(base, .68f), shade(base, .92f))
        ).apply {
            cornerRadius = dp(10)
            setStroke(dp(1).toInt(), gold)
        }
        button.background = android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
        button.setTextColor(if (darkReading) Color.rgb(245, 235, 211) else Color.WHITE)
    }

    private fun makePageButton(label: String, action: () -> Unit): Button = Button(this).apply {
        text = label
        textSize = 13f
        isAllCaps = false
        setPadding(d(8), 0, d(8), 0)
        applyPageButtonTheme(this)
        elevation = dp(3)
        stateListAnimator = null
        setOnClickListener { action() }
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(forest) }
        header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(d(8), d(6), d(8), d(6)); setBackgroundColor(forest) }
        val back = makeButton("‹") { finish() }.apply { textSize = 28f }
        val title = TextView(this).apply { text = tr("Book Reader", "বুক রিডার", "قارئ الكتب"); textSize = 19f; setTextColor(Color.WHITE); setTypeface(null, android.graphics.Typeface.BOLD); gravity = Gravity.CENTER }
        bookmarkButton = makeToolbarIcon("☆", tr("Save this page", "এই পৃষ্ঠা সংরক্ষণ করুন", "احفظ هذه الصفحة")) { toggleBookmark() }
        val savedPagesButton = makeToolbarIcon("▤", tr("Open saved pages", "সংরক্ষিত পৃষ্ঠা খুলুন", "افتح الصفحات المحفوظة")) { showBookmarks() }
        fullscreenButton = makeToolbarIcon("⛶", tr("Enter full screen", "পূর্ণ পর্দায় দেখুন", "ملء الشاشة")) { toggleFullScreen() }
        header.addView(back, LinearLayout.LayoutParams(d(44), d(52)))
        header.addView(title, LinearLayout.LayoutParams(0, d(56), 1f))
        header.addView(bookmarkButton, LinearLayout.LayoutParams(d(54), d(54)).apply { setMargins(d(3), 0, d(3), 0) })
        header.addView(savedPagesButton, LinearLayout.LayoutParams(d(54), d(54)).apply { setMargins(d(3), 0, d(3), 0) })
        header.addView(fullscreenButton, LinearLayout.LayoutParams(d(54), d(54)).apply { setMargins(d(3), 0, d(3), 0) })
        root.addView(header)

        subtitle = TextView(this).apply { text = tr("THE HOLY QURAN  ·  MUSHAF", "পবিত্র আল-কুরআন  ·  মুসহাফ", "القرآن الكريم  ·  المصحف"); setTextColor(gold); textSize = 11f; gravity = Gravity.CENTER; letterSpacing = .12f; setPadding(0, 0, 0, d(8)) }
        root.addView(subtitle)

        stage = FrameLayout(this).apply { setBackgroundColor(if (darkReading) Color.rgb(12, 15, 14) else Color.rgb(35, 39, 36)); setPadding(d(8), d(12), d(8), d(12)) }
        pageImage = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER; setBackgroundColor(if (darkReading) Color.rgb(30, 30, 28) else paper); adjustViewBounds = true }
        stage.addView(pageImage, FrameLayout.LayoutParams(-1, -1))
        scaleDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                zoom = (zoom * detector.scaleFactor).coerceIn(1f, 3.5f)
                pageImage.scaleX = zoom; pageImage.scaleY = zoom
                if (readerChromeVisible) setReaderChromeVisible(false)
                return true
            }
        })
        stage.setOnTouchListener { _, event ->
            scaleDetector.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = event.x; downY = event.y; true }
                MotionEvent.ACTION_UP -> {
                    if (scaleDetector.isInProgress) return@setOnTouchListener true
                    val dx = event.x - downX; val dy = event.y - downY
                    if (abs(dx) > 55 && abs(dx) > abs(dy)) { if (dx < 0) nextPage() else previousPage(); true }
                    else if (abs(dx) < 12 && abs(dy) < 12) {
                        if (fullScreen) toggleFullScreen() else toggleReaderChrome()
                        true
                    }
                    else false
                }
                else -> true
            }
        }
        root.addView(stage, LinearLayout.LayoutParams(-1, 0, 1f))

        pageLabel = TextView(this).apply { setTextColor(Color.WHITE); textSize = 12f; gravity = Gravity.CENTER; setPadding(d(8), d(10), d(8), d(4)) }
        root.addView(pageLabel)
        progress = SeekBar(this).apply {
            max = max(1, renderer.pageCount - 1); progressTintList = android.content.res.ColorStateList.valueOf(gold); thumbTintList = android.content.res.ColorStateList.valueOf(gold)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) { if (fromUser && !changingProgress) { page = value; renderPage() } }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        root.addView(progress, LinearLayout.LayoutParams(-1, d(38)).apply { leftMargin = d(18); rightMargin = d(18) })

        controls = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(d(8), d(4), d(8), d(6)) }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        previousButton = makePageButton("‹  " + tr("Previous", "আগের পৃষ্ঠা", "السابق")) { previousPage() }
        row.addView(previousButton, LinearLayout.LayoutParams(0, d(50), 1f).apply { setMargins(d(3), d(2), d(3), d(2)) })
        modeButton = makeButton("") { doublePage = !doublePage; prefs.edit().putBoolean("reader_double_page", doublePage).apply(); updateMode(); renderPage() }
        row.addView(modeButton, LinearLayout.LayoutParams(0, d(50), 1f))
        nextButton = makePageButton(tr("Next", "পরের পৃষ্ঠা", "التالي") + "  ›") { nextPage() }
        row.addView(nextButton, LinearLayout.LayoutParams(0, d(50), 1f).apply { setMargins(d(3), d(2), d(3), d(2)) })
        controls.addView(row)
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        row2.addView(makeButton(tr("Zoom reset", "জুম রিসেট", "إعادة التكبير")) { resetZoom() }, LinearLayout.LayoutParams(0, d(44), 1f))
        row2.addView(makeButton(if (darkReading) tr("Light page", "হালকা পৃষ্ঠা", "صفحة فاتحة") else tr("Dark reading", "ডার্ক রিডিং", "قراءة داكنة")) { toggleDarkReading() }, LinearLayout.LayoutParams(0, 42, 1f))
        controls.addView(row2)
        root.addView(controls)

        brightnessRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(d(20), 0, d(20), d(10)) }
        brightnessRow.addView(TextView(this).apply { text = "☼"; textSize = 19f; setTextColor(gold) })
        val brightness = SeekBar(this).apply {
            max = 100; progress = brightnessValue; progressTintList = android.content.res.ColorStateList.valueOf(gold); thumbTintList = android.content.res.ColorStateList.valueOf(gold)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) { if (fromUser) { brightnessValue = value; applyBrightness(value); prefs.edit().putInt("reader_brightness", value).apply() } }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }
        brightnessRow.addView(brightness, LinearLayout.LayoutParams(0, d(38), 1f))
        root.addView(brightnessRow)
        setContentView(root)
        root.setOnApplyWindowInsetsListener { view, insets ->
            view.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
            insets
        }
        root.requestApplyInsets()
        updateBookmark(); updateMode()
        updateReaderChrome()
    }

    private fun applyBrightness(value: Int) {
        val lp = window.attributes
        lp.screenBrightness = (0.08f + value / 100f * .92f).coerceIn(.08f, 1f)
        window.attributes = lp
    }

    private fun updateMode() { if (::modeButton.isInitialized) modeButton.text = if (doublePage) tr("Two pages", "দুই পৃষ্ঠা", "صفحتان") else tr("One page", "এক পৃষ্ঠা", "صفحة واحدة") }

    private fun toggleReaderChrome() { setReaderChromeVisible(!readerChromeVisible) }

    private fun setReaderChromeVisible(visible: Boolean) {
        readerChromeVisible = visible
        if (!::header.isInitialized) return
        val views = listOf(header, subtitle, pageLabel, progress, controls, brightnessRow)
        views.forEach { view ->
            if (visible) {
                view.visibility = View.VISIBLE
                view.animate().alpha(1f).setDuration(180).start()
            } else {
                view.animate().alpha(0f).setDuration(140).withEndAction {
                    if (!readerChromeVisible) view.visibility = View.GONE
                }.start()
            }
        }
    }

    private fun updateReaderChrome() {
        if (::header.isInitialized) setReaderChromeVisible(readerChromeVisible)
    }
    private fun resetZoom() { zoom = 1f; if (::pageImage.isInitialized) { pageImage.animate().scaleX(1f).scaleY(1f).setDuration(140).start() } }

    private fun renderOne(index: Int, width: Int): Bitmap? {
        if (index !in 0 until renderer.pageCount) return null
        val pdfPage = renderer.openPage(index)
        val w = max(1, width)
        val h = max(1, (w * pdfPage.height.toFloat() / pdfPage.width).toInt())
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(paper)
        pdfPage.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        pdfPage.close()
        return bitmap
    }

    private fun renderPage() {
        if (!::pageImage.isInitialized || !::renderer.isInitialized) return
        resetZoom()
        val width = max(500, resources.displayMetrics.widthPixels - 32)
        val first = if (doublePage) page - (page % 2) else page
        val a = renderOne(first, if (doublePage) width / 2 else width)
        val b = if (doublePage) renderOne(first + 1, width / 2) else null
        val output = if (b != null && a != null) {
            val h = max(a.height, b.height)
            Bitmap.createBitmap(a.width + b.width, h, Bitmap.Config.ARGB_8888).also { combined ->
                val canvas = Canvas(combined); canvas.drawColor(if (darkReading) Color.rgb(25, 25, 23) else Color.rgb(224, 216, 196))
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(b, 0f, (h - b.height) / 2f, paint)
                canvas.drawBitmap(a, b.width.toFloat(), (h - a.height) / 2f, paint)
            }
        } else a
        pageImage.setImageBitmap(output)
        pageImage.setBackgroundColor(if (darkReading) Color.rgb(25, 25, 23) else paper)
        stage.setBackgroundColor(if (darkReading) Color.rgb(8, 10, 9) else Color.rgb(35, 39, 36))
        changingProgress = true
        progress.progress = page.coerceIn(0, renderer.pageCount - 1)
        changingProgress = false
        val last = if (doublePage) min(first + 2, renderer.pageCount) else min(page + 1, renderer.pageCount)
        val percent = ((page + 1) * 100 / renderer.pageCount)
        pageLabel.text = tr("Page ${page + 1} of ${renderer.pageCount}  ·  ${percent}%", "পৃষ্ঠা ${page + 1} / ${renderer.pageCount}  ·  ${percent}%", "صفحة ${page + 1} من ${renderer.pageCount}  ·  ${percent}%") + if (doublePage) "  ·  ${first + 1}–$last" else ""
        prefs.edit().putInt("quran_last_page", page).apply()
        updateBookmark()
        updatePageButtons()
    }

    private fun updatePageButtons() {
        if (::previousButton.isInitialized) {
            previousButton.isEnabled = page > 0
            previousButton.alpha = if (page > 0) 1f else .42f
        }
        if (::nextButton.isInitialized && ::renderer.isInitialized) {
            nextButton.isEnabled = page < renderer.pageCount - 1
            nextButton.alpha = if (page < renderer.pageCount - 1) 1f else .42f
        }
    }

    // A forward turn peels the sheet from the LEFT edge; a backward turn
    // peels it from the RIGHT edge, matching the direction of the page movement.
    private fun flip(forward: Boolean, action: () -> Unit) {
        if (isFlipping) return
        if (!::stage.isInitialized || !::pageImage.isInitialized || pageImage.drawable == null || stage.width <= 0 || stage.height <= 0) {
            action()
            return
        }
        isFlipping = true
        val turningSheet = ImageView(this).apply {
            setImageDrawable(pageImage.drawable)
            scaleType = ImageView.ScaleType.FIT_CENTER
            cameraDistance = 12000f * resources.displayMetrics.density
            setBackgroundColor(if (darkReading) Color.rgb(25, 25, 23) else paper)
        }
        stage.addView(turningSheet, FrameLayout.LayoutParams(-1, -1))
        turningSheet.pivotX = if (forward) 0f else stage.width.toFloat()
        turningSheet.pivotY = stage.height / 2f
        action()
        turningSheet.animate().cancel()
        turningSheet.animate()
            .rotationY(if (forward) -82f else 82f)
            .alpha(.08f)
            .setDuration(300)
            .setInterpolator(android.view.animation.AccelerateDecelerateInterpolator())
            .withEndAction {
                stage.removeView(turningSheet)
                isFlipping = false
            }
            .start()
    }

    private fun nextPage() {
        if (page < renderer.pageCount - 1) {
            flip(true) {
                page = (page + if (doublePage) 2 else 1).coerceAtMost(renderer.pageCount - 1)
                renderPage()
            }
        }
    }

    private fun previousPage() {
        if (page > 0) {
            flip(false) {
                page = (page - if (doublePage) 2 else 1).coerceAtLeast(0)
                renderPage()
            }
        }
    }

    private fun toggleBookmark() {
        if (!bookmarks.add(page)) bookmarks.remove(page)
        prefs.edit().putStringSet("quran_bookmarks", bookmarks.map { it.toString() }.toSet()).apply()
        updateBookmark()
    }
    private fun updateBookmark() {
        if (::bookmarkButton.isInitialized) {
            val saved = page in bookmarks
            bookmarkButton.text = if (saved) "★" else "☆"
            bookmarkButton.contentDescription = if (saved)
                tr("Remove bookmark from this page", "এই পৃষ্ঠা থেকে বুকমার্ক সরান", "أزل علامة الحفظ من هذه الصفحة")
            else tr("Save this page", "এই পৃষ্ঠা সংরক্ষণ করুন", "احفظ هذه الصفحة")
        }
    }

    private fun showBookmarks() {
        if (bookmarks.isEmpty()) {
            AlertDialog.Builder(this).setTitle(tr("Bookmarks", "বুকমার্ক", "الإشارات المرجعية"))
                .setMessage(tr("No saved pages yet. Tap the star while reading to save a page.", "এখনো কোনো পৃষ্ঠা সংরক্ষণ করা হয়নি। পড়ার সময় তারকা চিহ্ন চাপুন।", "لا توجد صفحات محفوظة بعد. اضغط النجمة أثناء القراءة لحفظ صفحة."))
                .setPositiveButton(tr("OK", "ঠিক আছে", "حسناً"), null).show()
            return
        }
        val pages = bookmarks.sorted()
        val labels = pages.map { tr("Page ${it + 1}", "পৃষ্ঠা ${it + 1}", "صفحة ${it + 1}") }.toTypedArray()
        AlertDialog.Builder(this).setTitle(tr("Saved pages", "সংরক্ষিত পৃষ্ঠা", "الصفحات المحفوظة"))
            .setItems(labels) { _, which -> page = pages[which]; renderPage() }
            .setNegativeButton(tr("Close", "বন্ধ করুন", "إغلاق"), null).show()
    }

    private fun toggleDarkReading() {
        darkReading = !darkReading
        if (::previousButton.isInitialized) applyPageButtonTheme(previousButton)
        if (::nextButton.isInitialized) applyPageButtonTheme(nextButton)
        if (::pageImage.isInitialized) {
            pageImage.setBackgroundColor(if (darkReading) Color.rgb(25, 25, 23) else paper)
            stage.setBackgroundColor(if (darkReading) Color.rgb(8, 10, 9) else Color.rgb(35, 39, 36))
            renderPage()
        }
    }

    @Suppress("DEPRECATION")
    private fun toggleFullScreen() {
        fullScreen = !fullScreen
        val immersiveFlags = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        )
        window.decorView.systemUiVisibility = if (fullScreen) immersiveFlags else View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        if (::fullscreenButton.isInitialized) {
            fullscreenButton.text = if (fullScreen) "⤡" else "⛶"
            fullscreenButton.contentDescription = if (fullScreen)
                tr("Exit full screen", "পূর্ণ পর্দা থেকে বের হোন", "الخروج من ملء الشاشة")
            else tr("Enter full screen", "পূর্ণ পর্দায় দেখুন", "ملء الشاشة")
        }
        setReaderChromeVisible(!fullScreen)
    }

    override fun onDestroy() {
        try { if (::renderer.isInitialized) renderer.close() } catch (_: Exception) {}
        super.onDestroy()
    }
}
