package com.hovar.subtitle

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONArray
import java.util.Locale

class SubtitleEditorActivity : Activity() {
    private data class Cue(var start: String, var end: String, var text: String)
    private data class WordTime(val start: Double, val end: Double)
    private val cues = mutableListOf<Cue>()
    private val wordTimes = mutableListOf<WordTime>()
    private val cards = mutableListOf<View>()
    private lateinit var list: LinearLayout
    private var video: VideoView? = null
    private var mediaPlayer: android.media.MediaPlayer? = null
    private var playbackSpeed = 1.0f
    private var autoFollow = true
    private var followButton: Button? = null
    private var lastActive = -1
    private var groupSpinner: Spinner? = null
    private val handler = Handler(Looper.getMainLooper())
    private val purple = Color.rgb(105, 76, 231)
    private val panel = Color.rgb(37, 36, 59)

    private val syncTask = object : Runnable {
        override fun run() {
            val player = video
            if (player != null && player.isPlaying) {
                val now = player.currentPosition
                val active = cues.indexOfLast { now >= toMillis(it.start) && now <= toMillis(it.end) }
                if (active != lastActive) {
                    cards.forEachIndexed { i, card ->
                        card.background = cardBackground(i == active)
                    }
                    if (active >= 0 && autoFollow && active < cards.size) {
                        list.getChildAt(active)?.let { listScroll?.smoothScrollTo(0, it.top) }
                    }
                    lastActive = active
                }
            }
            handler.postDelayed(this, 250)
        }
    }
    private var listScroll: ScrollView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        parse(intent.getStringExtra("srt").orEmpty())
        parseWordTimes(intent.getStringExtra("word_data").orEmpty())
        buildScreen()
        handler.post(syncTask)
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(10))
            setBackgroundColor(Color.rgb(18, 18, 31))
        }
        val header = TextView(this).apply {
            text = "HOVAR  •  ویرایش زیرنویس"
            textSize = 19f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        root.addView(header, LinearLayout.LayoutParams(-1, dp(42)))

        val videoUri = intent.getStringExtra("video_uri")
        if (!videoUri.isNullOrBlank()) {
            video = VideoView(this).also { player ->
                player.setVideoURI(Uri.parse(videoUri))
                val controller = MediaController(this)
                controller.setAnchorView(player)
                player.setMediaController(controller)
                player.setOnPreparedListener { mp -> mediaPlayer = mp; mp.isLooping = false; mp.playbackParams = mp.playbackParams.setSpeed(playbackSpeed) }
            }
            root.addView(video, LinearLayout.LayoutParams(-1, dp(205)))
            val controls = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            val previous = smallButton("قبلی")
            previous.setOnClickListener { seekCue(-1) }
            val next = smallButton("بعدی")
            next.setOnClickListener { seekCue(1) }
            val follow = smallButton("دنبال‌کردن: روشن")
            followButton = follow
            follow.setOnClickListener {
                autoFollow = !autoFollow
                follow.text = if (autoFollow) "دنبال‌کردن: روشن" else "دنبال‌کردن: خاموش"
            }
            val speed = Spinner(this).apply {
                adapter = ArrayAdapter(this@SubtitleEditorActivity, android.R.layout.simple_spinner_dropdown_item,
                    listOf("0.75x", "1x", "1.25x", "1.5x", "2x"))
                setSelection(1)
                onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                    override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                        playbackSpeed = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)[position]
                        mediaPlayer?.let { mp -> mp.playbackParams = mp.playbackParams.setSpeed(playbackSpeed) }
                    }
                }
            }
            controls.addView(previous, LinearLayout.LayoutParams(0, dp(40), 1f))
            controls.addView(next, LinearLayout.LayoutParams(0, dp(40), 1f))
            controls.addView(follow, LinearLayout.LayoutParams(0, dp(40), 1f))
            controls.addView(speed, LinearLayout.LayoutParams(0, dp(40), 1f))
            root.addView(controls)
        }

        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val groupLabel = TextView(this).apply {
            text = "کلمات در هر بخش"
            textSize = 12f
            setTextColor(Color.LTGRAY)
        }
        toolbar.addView(groupLabel, LinearLayout.LayoutParams(0, dp(42), 1f))
        groupSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@SubtitleEditorActivity, android.R.layout.simple_spinner_dropdown_item, (1..5).map { "$it" })
            isEnabled = wordTimes.isNotEmpty()
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (wordTimes.isNotEmpty() && cues.isNotEmpty()) regroup(position + 1)
                }
            }
        }
        toolbar.addView(groupSpinner, LinearLayout.LayoutParams(dp(90), dp(42)))
        root.addView(toolbar)
        if (wordTimes.isEmpty()) {
            val note = TextView(this).apply {
                text = "این SRT زمان‌بندی کلمه‌ای ندارد؛ زمان‌های اصلی حفظ می‌شوند."
                textSize = 11f
                setTextColor(Color.rgb(190, 174, 225))
            }
            root.addView(note)
        }

        val add = smallButton("+ افزودن ردیف")
        add.setOnClickListener {
            val previous = cues.lastOrNull()
            cues.add(Cue(previous?.end ?: "00:00:00,000", previous?.end ?: "00:00:02,000", ""))
            renderRows()
        }
        root.addView(add, LinearLayout.LayoutParams(-1, dp(42)))
        val scroll = ScrollView(this)
        listScroll = scroll
        scroll.setOnTouchListener { _, event ->
            if (event.action == android.view.MotionEvent.ACTION_DOWN) {
                autoFollow = false
                followButton?.text = "دنبال‌کردن: خاموش"
            }
            false
        }
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val save = smallButton("ثبت تغییرات")
        save.setOnClickListener {
            setResult(Activity.RESULT_OK, Intent().putExtra("srt", serialize()).putExtra("word_data", serializeWordTimes()))
            finish()
        }
        root.addView(save, LinearLayout.LayoutParams(-1, dp(48)))
        setContentView(root)
        renderRows()
    }

    private fun renderRows() {
        list.removeAllViews()
        cards.clear()
        cues.forEachIndexed { index, cue ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(11), dp(9), dp(11), dp(9))
                background = cardBackground(false)
            }
            val titleRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val title = TextView(this).apply {
                text = "زیرنویس ${index + 1}"
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
            }
            titleRow.addView(title, LinearLayout.LayoutParams(0, dp(32), 1f))
            val delete = TextView(this).apply {
                text = "حذف"
                textSize = 12f
                setTextColor(Color.rgb(255, 135, 150))
                gravity = Gravity.CENTER
                setPadding(dp(12), 0, dp(8), 0)
                setOnClickListener { cues.removeAt(index); renderRows() }
            }
            titleRow.addView(delete)
            card.addView(titleRow)
            val time = EditText(this).apply {
                setSingleLine(true)
                textSize = 12f
                setTextColor(Color.WHITE)
                setHintTextColor(Color.GRAY)
                hint = "00:00:00,000 --> 00:00:02,000"
                setText("${cue.start} --> ${cue.end}")
                textDirection = View.TEXT_DIRECTION_LTR
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(9), dp(7), dp(9), dp(7))
                background = fieldBackground()
            }
            card.addView(time, LinearLayout.LayoutParams(-1, dp(43)))
            val text = EditText(this).apply {
                textSize = 14f
                setTextColor(Color.WHITE)
                setHintTextColor(Color.GRAY)
                hint = "متن زیرنویس"
                setText(cue.text)
                gravity = Gravity.TOP or Gravity.RIGHT
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG_RTL
                minLines = 2
                setPadding(dp(9), dp(9), dp(9), dp(9))
                background = fieldBackground()
            }
            card.addView(text, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(7) })
            time.setOnFocusChangeListener { _, hasFocus ->
                if (!hasFocus) {
                    val parts = time.text.toString().split("-->")
                    if (parts.size == 2) {
                        cues[index].start = parts[0].trim()
                        cues[index].end = parts[1].trim()
                        if (wordTimes.isNotEmpty()) {
                            val firstWord = cues.take(index).sumOf { it.text.trim().split(Regex("\\s+")).count { token -> token.isNotBlank() } }
                            val count = cues[index].text.trim().split(Regex("\\s+")).count { it.isNotBlank() }
                            if (count > 0 && firstWord + count <= wordTimes.size) {
                                wordTimes[firstWord] = wordTimes[firstWord].copy(start = toMillis(cues[index].start) / 1000.0)
                                val last = firstWord + count - 1
                                wordTimes[last] = wordTimes[last].copy(end = toMillis(cues[index].end) / 1000.0)
                            }
                        }
                    }
                }
            }
            text.addTextChangedListener(SimpleTextWatcher { cues[index].text = it })
            card.setOnClickListener {
                val player = video
                if (player != null) player.seekTo(toMillis(cues[index].start).toInt())
            }
            cards.add(card)
            list.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(6); bottomMargin = dp(3)
            })
        }
    }

    private fun regroup(size: Int) {
        val tokens = cues.flatMap { it.text.trim().split(Regex("\\s+")).filter { word -> word.isNotBlank() } }
        if (tokens.size != wordTimes.size) {
            Toast.makeText(this, "برای حفظ اصلاحات، تعداد کلمات باید با داده زمان‌بندی برابر باشد.", Toast.LENGTH_LONG).show()
            return
        }
        cues.clear()
        tokens.chunked(size).forEachIndexed { index, words ->
            val first = index * size
            val last = (first + words.size - 1).coerceAtMost(wordTimes.lastIndex)
            cues.add(Cue(formatTime(wordTimes[first].start), formatTime(wordTimes[last].end), words.joinToString(" ")))
        }
        renderRows()
    }

    private fun seekCue(direction: Int) {
        val player = video ?: return
        val now = player.currentPosition.toLong()
        val index = if (direction > 0) cues.indexOfFirst { toMillis(it.start) > now }
        else cues.indexOfLast { toMillis(it.start) < now }
        if (index >= 0) player.seekTo(toMillis(cues[index].start).toInt())
    }

    private fun parse(source: String) {
        val blocks = source.replace("\r", "").trim().split(Regex("\\n\\s*\\n"))
        for (block in blocks) {
            val lines = block.lines().filter { it.isNotBlank() }
            val timeIndex = lines.indexOfFirst { it.contains("-->") }
            if (timeIndex >= 0) {
                val pair = lines[timeIndex].split("-->")
                if (pair.size == 2) cues.add(Cue(pair[0].trim(), pair[1].trim(), lines.drop(timeIndex + 1).joinToString("\n")))
            }
        }
    }

    private fun parseWordTimes(source: String) {
        if (source.isBlank()) return
        try {
            val array = JSONArray(source)
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                wordTimes.add(WordTime(item.getDouble("start"), item.getDouble("end")))
            }
        } catch (_: Exception) { wordTimes.clear() }
    }

    private fun serializeWordTimes(): String {
        val array = JSONArray()
        wordTimes.forEach { array.put(org.json.JSONObject().put("start", it.start).put("end", it.end)) }
        return array.toString()
    }

    private fun serialize(): String = cues.mapIndexed { index, cue ->
        "${index + 1}\n${cue.start} --> ${cue.end}\n${cue.text.trim()}".trim()
    }.filter { it.isNotBlank() }.joinToString("\n\n")

    private fun toMillis(value: String): Long {
        val parts = Regex("(\\d+):(\\d+):(\\d+)[,.](\\d+)").find(value)?.groupValues ?: return 0
        return parts[1].toLong() * 3600000 + parts[2].toLong() * 60000 +
            parts[3].toLong() * 1000 + parts[4].padEnd(3, '0').take(3).toLong()
    }

    private fun formatTime(seconds: Double): String {
        val ms = (seconds * 1000).toLong().coerceAtLeast(0)
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", ms / 3600000,
            (ms % 3600000) / 60000, (ms % 60000) / 1000, ms % 1000)
    }

    private fun cardBackground(active: Boolean) = GradientDrawable().apply {
        setColor(if (active) Color.rgb(48, 65, 112) else panel)
        cornerRadius = dp(13).toFloat()
        setStroke(dp(1), if (active) Color.rgb(112, 146, 245) else Color.rgb(65, 63, 95))
    }

    private fun fieldBackground() = GradientDrawable().apply {
        setColor(Color.rgb(26, 26, 43)); cornerRadius = dp(9).toFloat()
        setStroke(dp(1), Color.rgb(65, 63, 95))
    }

    private fun smallButton(label: String) = Button(this).apply {
        text = label; isAllCaps = false; textSize = 12f; setTextColor(Color.WHITE)
        background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(purple, Color.rgb(58, 117, 235))).apply { cornerRadius = dp(11).toFloat() }
        stateListAnimator = null
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        handler.removeCallbacks(syncTask)
        video?.stopPlayback()
        super.onDestroy()
    }
}
