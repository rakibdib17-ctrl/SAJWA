package com.sajwa.app

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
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
import kotlin.math.max
import kotlin.math.min

class BookReaderActivity : Activity() {
    private lateinit var renderer: PdfRenderer
    private lateinit var pageImage: ImageView
    private lateinit var pageLabel: TextView
    private lateinit var progress: SeekBar
    private lateinit var bookmarkButton: Button
    private lateinit var modeButton: Button
    private lateinit var prefs: android.content.SharedPreferences
    private var page = 0
    private var doublePage = false
    private var scale = 1f
    private var downX = 0f
    private var downY = 0f
    private var lang = "en"
    private var forest = Color.rgb(8, 43, 35)
    private var gold = Color.rgb(217, 189, 130)
    private var paper = Color.rgb(245, 243, 236)
    private val bookmarks = mutableSetOf<Int>()
    private var changingProgress = false

    private fun tr(en: String, bn: String, ar: String) = when (lang) { "bn" -> bn; "ar" -> ar; else -> en }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lang = intent.getStringExtra("reader_lang") ?: "en"
        try {
            val colors = org.json.JSONObject(intent.getStringExtra("reader_colors") ?: "{}")
            forest = Color.parseColor(colors.optString("forest", "#082b23"))
            gold = Color.parseColor(colors.optString("gold", "#d9bd82"))
            paper = Color.parseColor(colors.optString("paper", "#f5f3ec"))
        } catch (_: Exception) { }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = forest
        window.navigationBarColor = forest
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        prefs = getSharedPreferences("sajwa_book_reader", MODE_PRIVATE)
        bookmarks.addAll(prefs.getStringSet("quran_bookmarks", emptySet())?.mapNotNull { it.toIntOrNull() } ?: emptyList())
        val file = File(cacheDir, "the_holy_quran.pdf")
        try {
            if (!file.exists()) assets.open("books/the_holy_quran.pdf").use { input -> FileOutputStream(file).use { output -> input.copyTo(output) } }
            renderer = PdfRenderer(android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY))
        } catch (e: Exception) {
            showError()
            return
        }
        page = prefs.getInt("quran_last_page", 0).coerceIn(0, max(0, renderer.pageCount - 1))
        buildUi()
        renderPage()
    }

    private fun showError() {
        val text = TextView(this).apply {
            text = tr("The book could not be opened. Please reinstall the latest SAJWA update.", "বইটি খোলা যাচ্ছে না। SAJWA-এর সর্বশেষ আপডেট পুনরায় ইনস্টল করুন।", "تعذر فتح الكتاب. يرجى تثبيت أحدث تحديث من سجوى.")
            setTextColor(Color.WHITE); textSize = 18f; gravity = Gravity.CENTER; setPadding(28, 28, 28, 28)
            setBackgroundColor(forest)
        }
        setContentView(text)
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(forest) }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(12, 30, 12, 10); setBackgroundColor(forest) }
        val back = Button(this).apply { text = "‹"; textSize = 28f; setTextColor(gold); setBackgroundColor(Color.TRANSPARENT); setOnClickListener { finish() } }
        val title = TextView(this).apply { text = tr("Book Reader", "বুক রিডার", "قارئ الكتب"); textSize = 20f; setTextColor(Color.WHITE); setTypeface(null, android.graphics.Typeface.BOLD); gravity = Gravity.CENTER }
        header.addView(back, LinearLayout.LayoutParams(52, 52))
        header.addView(title, LinearLayout.LayoutParams(0, 52, 1f))
        bookmarkButton = Button(this).apply { textSize = 19f; setTextColor(gold); setBackgroundColor(Color.TRANSPARENT); setOnClickListener { toggleBookmark() } }
        header.addView(bookmarkButton, LinearLayout.LayoutParams(56, 52))
        root.addView(header)

        val sub = TextView(this).apply { text = tr("THE HOLY QURAN  ·  MUSHAF", "পবিত্র আল-কুরআন  ·  মুসহাফ", "القرآن الكريم  ·  المصحف"); setTextColor(gold); textSize = 11f; gravity = Gravity.CENTER; letterSpacing = .12f; setPadding(0, 0, 0, 10) }
        root.addView(sub)

        val stage = FrameLayout(this).apply { setBackgroundColor(Color.rgb(25, 29, 27)); setPadding(8, 12, 8, 12) }
        pageImage = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER; setBackgroundColor(paper); adjustViewBounds = true }
        stage.addView(pageImage, FrameLayout.LayoutParams(-1, -1))
        stage.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = event.x; downY = event.y; true }
                MotionEvent.ACTION_UP -> {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    if (kotlin.math.abs(dx) > 55 && kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                        if (dx < 0) nextPage() else previousPage()
                        true
                    } else false
                }
                else -> true
            }
        }
        root.addView(stage, LinearLayout.LayoutParams(-1, 0, 1f))

        pageLabel = TextView(this).apply { setTextColor(Color.WHITE); textSize = 13f; gravity = Gravity.CENTER; setPadding(8, 10, 8, 4) }
        root.addView(pageLabel)
        progress = SeekBar(this).apply {
            max = max(1, renderer.pageCount - 1); progressTintList = android.content.res.ColorStateList.valueOf(gold)
            thumbTintList = android.content.res.ColorStateList.valueOf(gold)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) { if (fromUser) { page = value; renderPage() } }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        root.addView(progress, LinearLayout.LayoutParams(-1, 36).apply { leftMargin = 18; rightMargin = 18 })

        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(6, 2, 6, 12) }
        fun control(label: String, action: () -> Unit): Button = Button(this).apply {
            text = label; textSize = 12f; setTextColor(gold); setBackgroundColor(Color.TRANSPARENT); setOnClickListener { action() }
        }
        controls.addView(control(tr("Previous", "আগের পৃষ্ঠা", "السابق")) { previousPage() }, LinearLayout.LayoutParams(0, 48, 1f))
        modeButton = control(tr("Single", "এক পৃষ্ঠা", "صفحة واحدة")) { doublePage = !doublePage; updateMode(); renderPage() }
        controls.addView(modeButton, LinearLayout.LayoutParams(0, 48, 1f))
        controls.addView(control(tr("Next", "পরের পৃষ্ঠা", "التالي")) { nextPage() }, LinearLayout.LayoutParams(0, 48, 1f))
        root.addView(controls)

        val brightnessRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(20, 0, 20, 16) }
        val brightnessLabel = TextView(this).apply { text = "☼"; textSize = 20f; setTextColor(gold) }
        brightnessRow.addView(brightnessLabel)
        val brightness = SeekBar(this).apply {
            max = 100; progress = 80; progressTintList = android.content.res.ColorStateList.valueOf(gold); thumbTintList = android.content.res.ColorStateList.valueOf(gold)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) { if (fromUser) { val lp = window.attributes; lp.screenBrightness = (0.08f + value / 100f * .92f).coerceIn(.08f, 1f); window.attributes = lp } }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }
        brightnessRow.addView(brightness, LinearLayout.LayoutParams(0, 38, 1f))
        root.addView(brightnessRow)
        setContentView(root)
        updateBookmark()
        updateMode()
    }

    private fun updateMode() { modeButton.text = if (doublePage) tr("Double", "দুই পৃষ্ঠা", "صفحتان") else tr("Single", "এক পৃষ্ঠা", "صفحة واحدة") }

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
        val width = max(500, resources.displayMetrics.widthPixels - 32)
        val first = if (doublePage) page - (page % 2) else page
        val a = renderOne(first, if (doublePage) width / 2 else width)
        val b = if (doublePage) renderOne(first + 1, width / 2) else null
        val output = if (b != null && a != null) {
            val h = max(a.height, b.height)
            Bitmap.createBitmap(a.width + b.width, h, Bitmap.Config.ARGB_8888).also { combined ->
                val canvas = Canvas(combined); canvas.drawColor(Color.rgb(224, 216, 196))
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(a, 0f, (h - a.height) / 2f, paint)
                canvas.drawBitmap(b, a.width.toFloat(), (h - b.height) / 2f, paint)
            }
        } else a
        pageImage.animate().cancel()
        pageImage.rotationY = 0f; pageImage.alpha = 1f
        pageImage.setImageBitmap(output)
        changingProgress = true
        progress.progress = page.coerceIn(0, renderer.pageCount - 1)
        changingProgress = false
        val last = if (doublePage) min(first + 2, renderer.pageCount) else min(page + 1, renderer.pageCount)
        pageLabel.text = tr("Page ${page + 1} of ${renderer.pageCount}", "পৃষ্ঠা ${page + 1} / ${renderer.pageCount}", "صفحة ${page + 1} من ${renderer.pageCount}") + if (doublePage) "  ·  ${first + 1}–$last" else ""
        prefs.edit().putInt("quran_last_page", page).apply()
        updateBookmark()
    }

    private fun flip(action: () -> Unit) {
        pageImage.animate().rotationY(-16f).alpha(.72f).setDuration(110).withEndAction {
            action()
            pageImage.rotationY = 16f
            pageImage.animate().rotationY(0f).alpha(1f).setDuration(170).start()
        }.start()
    }
    private fun nextPage() { if (page < renderer.pageCount - 1) flip { page = (page + if (doublePage) 2 else 1).coerceAtMost(renderer.pageCount - 1); renderPage() } }
    private fun previousPage() { if (page > 0) flip { page = (page - if (doublePage) 2 else 1).coerceAtLeast(0); renderPage() } }

    private fun toggleBookmark() {
        if (!bookmarks.add(page)) bookmarks.remove(page)
        prefs.edit().putStringSet("quran_bookmarks", bookmarks.map { it.toString() }.toSet()).apply()
        updateBookmark()
    }
    private fun updateBookmark() {
        if (::bookmarkButton.isInitialized) bookmarkButton.text = if (page in bookmarks) "★" else "☆"
    }

    override fun onDestroy() {
        try { if (::renderer.isInitialized) renderer.close() } catch (_: Exception) {}
        super.onDestroy()
    }
}
