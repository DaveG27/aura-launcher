package com.daveg.aura

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** In-app updates from this project's GitHub Releases. */
object Updater {
    fun check(act: Activity, silent: Boolean) {
        if (!silent) Ui.toast(act, "Checking for updates…")
        Thread {
            try {
                val c = URL("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest").openConnection() as HttpURLConnection
                c.setRequestProperty("Accept", "application/vnd.github+json")
                c.setRequestProperty("User-Agent", "Aura-Launcher")
                c.connectTimeout = 10000
                c.readTimeout = 15000
                if (c.responseCode != 200) throw IOException("server said ${c.responseCode}")
                val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                val remote = o.optString("tag_name").filter { it.isDigit() }.toIntOrNull() ?: 0
                var url: String? = null
                val assets = o.optJSONArray("assets")
                if (assets != null) for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.optString("name").endsWith(".apk")) { url = a.optString("browser_download_url"); break }
                }
                val found = url
                act.runOnUiThread {
                    if (act.isFinishing) return@runOnUiThread
                    if (remote > BuildConfig.VERSION_CODE && found != null) {
                        Ui.confirm(act, "Update available",
                            "Build $remote is ready (you have build ${BuildConfig.VERSION_CODE}). Install it now?", "Update") {
                            download(act, found)
                        }
                    } else if (!silent) {
                        Ui.toast(act, "You're on the latest build (${BuildConfig.VERSION_CODE})")
                    }
                }
            } catch (e: Exception) {
                if (!silent) act.runOnUiThread { Ui.toast(act, "Couldn't check for updates: ${e.message}") }
            }
        }.start()
    }

    private fun download(act: Activity, url: String) {
        val look = Look(act, Store(act))
        val label = Ui.tv(act, look, 17f)
        label.text = "Starting download…"
        val d = Ui.dialog(act, "Updating Aura", label, 480, false)
        d.show()
        Thread {
            try {
                val dir = File(act.cacheDir, "update")
                dir.mkdirs()
                val f = File(dir, "aura.apk")
                val c = URL(url).openConnection() as HttpURLConnection
                c.setRequestProperty("User-Agent", "Aura-Launcher")
                c.connectTimeout = 15000
                c.readTimeout = 30000
                val total = c.contentLength
                c.inputStream.use { inp ->
                    FileOutputStream(f).use { out ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        var lastPct = -1
                        while (true) {
                            val n = inp.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            if (total > 0) {
                                val p = (done * 100 / total).toInt()
                                if (p != lastPct) {
                                    lastPct = p
                                    act.runOnUiThread { label.text = "Downloading… $p%" }
                                }
                            }
                        }
                    }
                }
                act.runOnUiThread { d.dismiss(); install(act, f) }
            } catch (e: Exception) {
                act.runOnUiThread { d.dismiss(); Ui.toast(act, "Download failed: ${e.message}") }
            }
        }.start()
    }

    fun install(act: Activity, f: File) {
        if (Build.VERSION.SDK_INT >= 26 && !act.packageManager.canRequestPackageInstalls()) {
            Ui.toast(act, "Allow Aura to install apps, then choose Check for updates again")
            try {
                act.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + act.packageName)))
            } catch (e: Exception) { }
            return
        }
        val uri = Uri.parse("content://${act.packageName}.apk/${f.name}")
        val i = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try { act.startActivity(i) } catch (e: Exception) { Ui.toast(act, "Couldn't open the installer: ${e.message}") }
    }
}
