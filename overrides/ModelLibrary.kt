package com.hovar.subtitle

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executor
import java.util.zip.ZipInputStream

/**
 * Explicit, user-confirmed Vosk model catalogue and installer.
 * Catalogue metadata is based on the official Vosk model listing.
 */
class ModelLibrary(
    private val activity: Activity,
    private val worker: Executor,
    private val onInstalled: (File) -> Unit
) {
    private data class Entry(
        val id: String,
        val title: String,
        val version: String,
        val size: String,
        val url: String,
        val note: String
    )

    private val entries = listOf(
        Entry(
            "vosk-model-small-fa-0.5",
            "فارسی کوچک",
            "0.5",
            "حدود 60 مگابایت",
            "https://alphacephei.com/vosk/models/vosk-model-small-fa-0.5.zip",
            "نسخه جدیدتر از مدل کوچک فارسی"
        ),
        Entry(
            "vosk-model-small-fa-0.42",
            "فارسی کوچک",
            "0.42",
            "حدود 53 مگابایت",
            "https://alphacephei.com/vosk/models/vosk-model-small-fa-0.42.zip",
            "نسخه قدیمی‌تر برای مقایسه و سازگاری"
        )
    )

    fun show() {
        val labels = entries.map {
            "${it.title}  •  نسخه ${it.version}  •  ${it.size}"
        }.toTypedArray()
        AlertDialog.Builder(activity)
            .setTitle("کتابخانه مدل‌های فارسی")
            .setItems(labels) { _, index -> showDetails(entries[index]) }
            .setNegativeButton("بستن", null)
            .show()
    }

    private fun showDetails(entry: Entry) {
        AlertDialog.Builder(activity)
            .setTitle("${entry.title} نسخه ${entry.version}")
            .setMessage(
                "زبان: فارسی\nنوع: Small، مناسب موبایل\nحجم دانلود: ${entry.size}\n" +
                    "توضیح: ${entry.note}\nمنبع: وب‌سایت رسمی Vosk\n\n" +
                    "دانلود آغاز نمی‌شود مگر اینکه دکمه «تأیید و دانلود» را بزنید."
            )
            .setNegativeButton("بازگشت", null)
            .setPositiveButton("تأیید و دانلود") { _, _ -> download(entry) }
            .show()
    }

    private fun download(entry: Entry, resume: Boolean = false) {
        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }
        val message = TextView(activity).apply {
            text = "در حال اتصال به منبع رسمی..."
            setTextColor(Color.WHITE)
            textSize = 14f
        }
        val progress = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            isIndeterminate = true
        }
        panel.addView(message)
        panel.addView(progress)
        val dialog = AlertDialog.Builder(activity)
            .setTitle("دریافت مدل ${entry.version}")
            .setView(panel)
            .setNegativeButton("مکث", null)
            .setPositiveButton("لغو دانلود", null)
            .setCancelable(false)
            .create()
        val pauseFlag = VolatileFlag(false)
        val cancelFlag = VolatileFlag(false)
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
                pauseFlag.value = true
                message.text = "در حال مکث و نگهداری فایل دریافت‌شده..."
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                cancelFlag.value = true
                message.text = "در حال لغو دانلود..."
            }
        }
        dialog.show()

        worker.execute {
            val zipFile = File(activity.cacheDir, "${entry.id}.zip.part")
            val destination = File(activity.filesDir, "models/${entry.id}")
            try {
                if (!resume) zipFile.delete()
                var existing = if (resume) zipFile.length() else 0L
                val connection = (URL(entry.url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20000
                    readTimeout = 60000
                    instanceFollowRedirects = true
                    if (existing > 0) setRequestProperty("Range", "bytes=${existing}-")
                }
                connection.connect()
                val response = connection.responseCode
                if (response != 200 && response != 206) {
                    throw IOException("پاسخ سرور نامعتبر بود: $response")
                }
                val append = existing > 0 && response == 206
                if (!append) {
                    existing = 0L
                    zipFile.delete()
                }
                val bodyLength = connection.contentLengthLong
                val total = if (append && bodyLength > 0) bodyLength + existing else bodyLength
                connection.inputStream.use { input ->
                    FileOutputStream(zipFile, append).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var received = existing
                        while (true) {
                            if (cancelFlag.value) throw IOException("لغو توسط کاربر")
                            if (pauseFlag.value) throw IOException("مکث توسط کاربر")
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            received += count
                            if (total > 0) {
                                val percent = (received * 100 / total).toInt().coerceIn(0, 100)
                                activity.runOnUiThread {
                                    progress.isIndeterminate = false
                                    progress.progress = percent
                                    message.text = "$percent%  •  ${received / 1048576} از ${total / 1048576} مگابایت"
                                }
                            }
                        }
                    }
                }
                activity.runOnUiThread {
                    dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = false
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                    message.text = "دانلود کامل شد؛ در حال اعتبارسنجی و نصب مدل..."
                }
                if (destination.exists()) destination.deleteRecursively()
                destination.mkdirs()
                ZipInputStream(BufferedInputStream(zipFile.inputStream())).use { zip ->
                    var item = zip.nextEntry
                    while (item != null) {
                        if (cancelFlag.value) throw IOException("لغو توسط کاربر")
                        if (pauseFlag.value) throw IOException("مکث توسط کاربر")
                        val relative = item.name.replace('\\', '/').substringAfter('/', item.name).trimStart('/')
                        if (relative.isNotBlank()) {
                            val output = File(destination, relative).canonicalFile
                            if (!output.path.startsWith(destination.canonicalPath + File.separator)) {
                                throw IOException("مسیر نامعتبر در فایل مدل")
                            }
                            if (item.isDirectory) output.mkdirs()
                            else {
                                output.parentFile?.mkdirs()
                                FileOutputStream(output).use { zip.copyTo(it) }
                            }
                        }
                        zip.closeEntry()
                        item = zip.nextEntry
                    }
                }
                val modelRoot = findModelRoot(destination)
                    ?: throw IOException("ساختار فایل مدل معتبر نیست")
                activity.getSharedPreferences("hovar", Activity.MODE_PRIVATE)
                    .edit().putString("model_path", modelRoot.absolutePath).apply()
                zipFile.delete()
                activity.runOnUiThread {
                    dialog.dismiss()
                    Toast.makeText(activity, "مدل ${entry.version} نصب و فعال شد", Toast.LENGTH_LONG).show()
                    onInstalled(modelRoot)
                }
            } catch (error: Exception) {
                destination.deleteRecursively()
                val paused = pauseFlag.value && !cancelFlag.value
                if (cancelFlag.value) zipFile.delete()
                activity.runOnUiThread {
                    dialog.dismiss()
                    if (paused) {
                        AlertDialog.Builder(activity)
                            .setTitle("دانلود متوقف شد")
                            .setMessage("فایل دریافت‌شده نگهداری شده است. می‌توانی دانلود را از همان نقطه ادامه بدهی.")
                            .setPositiveButton("ادامه دانلود") { _, _ -> download(entry, true) }
                            .setNegativeButton("لغو و حذف فایل") { _, _ -> zipFile.delete() }
                            .show()
                    } else {
                        zipFile.delete()
                        Toast.makeText(
                            activity,
                            error.message ?: "دریافت یا نصب مدل ناموفق بود",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
    }

    private fun findModelRoot(root: File): File? {
        if (File(root, "am").isDirectory && File(root, "conf").isDirectory) return root
        return root.walkTopDown().firstOrNull {
            it.isDirectory && File(it, "am").isDirectory && File(it, "conf").isDirectory
        }
    }

    // Local mutable flag used only by the download worker and its cancel control.
    private class VolatileFlag(initial: Boolean = false) {
        @Volatile var value: Boolean = initial
    }
}
