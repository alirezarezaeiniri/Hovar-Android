package com.hovar.subtitle

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class SubtitleEditorActivity : Activity() {
    private data class Cue(var start: String, var end: String, var text: String)
    private val cues = mutableListOf<Cue>()
    private lateinit var list: LinearLayout
    private val purple = Color.rgb(105, 76, 231)
    private val panel = Color.rgb(37, 36, 59)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        parse(intent.getStringExtra("srt").orEmpty())
        buildScreen()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(12))
            setBackgroundColor(Color.rgb(18, 18, 31))
        }
        val header = TextView(this).apply {
            text = "ویرایش زیرنویس"
            textSize = 21f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        root.addView(header, LinearLayout.LayoutParams(-1, dp(48)))
        val hint = TextView(this).apply {
            text = "زمان و متن هر ردیف مستقل از یکدیگر قابل ویرایش هستند."
            textSize = 12f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
        }
        root.addView(hint, LinearLayout.LayoutParams(-1, dp(34)))
        val add = button("+ افزودن ردیف")
        add.setOnClickListener {
            val previous = cues.lastOrNull()
            cues.add(Cue(previous?.end ?: "00:00:00,000", previous?.end ?: "00:00:02,000", ""))
            renderRows()
        }
        root.addView(add, LinearLayout.LayoutParams(-1, dp(46)))
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val save = button("ثبت تغییرات")
        save.setOnClickListener {
            val result = Intent().putExtra("srt", serialize())
            setResult(Activity.RESULT_OK, result)
            finish()
        }
        root.addView(save, LinearLayout.LayoutParams(-1, dp(50)))
        setContentView(root)
        renderRows()
    }

    private fun renderRows() {
        list.removeAllViews()
        cues.forEachIndexed { index, cue ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = GradientDrawable().apply {
                    setColor(panel)
                    cornerRadius = dp(14).toFloat()
                    setStroke(dp(1), Color.rgb(65, 63, 95))
                }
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
            titleRow.addView(title, LinearLayout.LayoutParams(0, dp(36), 1f))
            val delete = TextView(this).apply {
                text = "حذف"
                textSize = 12f
                setTextColor(Color.rgb(255, 135, 150))
                gravity = Gravity.CENTER
                setPadding(dp(12), 0, dp(8), 0)
                setOnClickListener {
                    cues.removeAt(index)
                    renderRows()
                }
            }
            titleRow.addView(delete)
            card.addView(titleRow)
            val time = EditText(this).apply {
                setSingleLine(true)
                textSize = 13f
                setTextColor(Color.WHITE)
                setHintTextColor(Color.GRAY)
                hint = "00:00:00,000 --> 00:00:02,000"
                setText("${cue.start} --> ${cue.end}")
                textDirection = View.TEXT_DIRECTION_LTR
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(8), dp(10), dp(8))
                background = fieldBackground()
            }
            card.addView(time, LinearLayout.LayoutParams(-1, dp(46)))
            val text = EditText(this).apply {
                textSize = 15f
                setTextColor(Color.WHITE)
                setHintTextColor(Color.GRAY)
                hint = "متن زیرنویس"
                setText(cue.text)
                gravity = Gravity.TOP or Gravity.RIGHT
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG_RTL
                minLines = 2
                setPadding(dp(10), dp(10), dp(10), dp(10))
                background = fieldBackground()
            }
            val textParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
            card.addView(text, textParams)
            time.tag = index
            text.tag = index
            time.setOnFocusChangeListener { _, hasFocus ->
                if (!hasFocus) {
                    val parts = time.text.toString().split("-->")
                    if (parts.size == 2) {
                        cues[index].start = parts[0].trim()
                        cues[index].end = parts[1].trim()
                    }
                }
            }
            text.addTextChangedListener(SimpleTextWatcher { cues[index].text = it })
            val params = LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(8)
                bottomMargin = dp(4)
            }
            list.addView(card, params)
        }
    }

    private fun parse(source: String) {
        val blocks = source.replace("\r", "").trim().split(Regex("\n\\s*\n"))
        for (block in blocks) {
            val lines = block.lines().filter { it.isNotBlank() }
            val timeIndex = lines.indexOfFirst { it.contains("-->") }
            if (timeIndex >= 0) {
                val pair = lines[timeIndex].split("-->")
                if (pair.size == 2) {
                    cues.add(Cue(pair[0].trim(), pair[1].trim(), lines.drop(timeIndex + 1).joinToString("\n")))
                }
            }
        }
    }

    private fun serialize(): String = cues.mapIndexed { index, cue ->
        "${index + 1}\n${cue.start} --> ${cue.end}\n${cue.text.trim()}".trim()
    }.filter { it.isNotBlank() }.joinToString("\n\n")

    private fun button(label: String) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 14f
        setTextColor(Color.WHITE)
        background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(purple, Color.rgb(58, 117, 235))
        ).apply { cornerRadius = dp(13).toFloat() }
        stateListAnimator = null
    }

    private fun fieldBackground() = GradientDrawable().apply {
        setColor(Color.rgb(26, 26, 43))
        cornerRadius = dp(9).toFloat()
        setStroke(dp(1), Color.rgb(65, 63, 95))
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
