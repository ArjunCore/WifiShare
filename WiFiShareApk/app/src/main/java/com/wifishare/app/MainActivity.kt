package com.wifishare.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.ViewGroup
import android.widget.*
import java.io.File

class MainActivity : Activity() {
    private lateinit var info: TextView
    private lateinit var toggle: Button

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        val p = (24 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(p, p, p, p) }
        root.addView(TextView(this).apply { text = "📡 WiFiShare"; textSize = 28f })
        info = TextView(this).apply { textSize = 17f; setPadding(0, p / 2, 0, p / 2) }
        root.addView(info)
        toggle = btn("") {
            val i = Intent(this, ShareService::class.java)
            if (Web.running) stopService(i) else startForegroundService(i)
            info.postDelayed({ refresh() }, 700)
        }
        root.addView(toggle)
        root.addView(btn("Add files from this phone") {
            startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("*/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true).addCategory(Intent.CATEGORY_OPENABLE), 7)
        })
        root.addView(btn("Open in this phone's browser (to download received files)") {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("http://127.0.0.1:${Web.PORT}")))
        })
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun btn(t: String, click: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; setOnClickListener { click() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    override fun onResume() { super.onResume(); refresh() }

    private fun refresh() {
        toggle.text = if (Web.running) "Stop sharing" else "Start sharing"
        info.text = if (Web.running)
            "Running. On any device connected to the same WiFi or this phone's hotspot, open:\n\n" +
                Web.urls().joinToString("\n").ifEmpty { "(connect to WiFi or turn on hotspot)" }
        else "Tap Start sharing, then open the shown address in a browser on the other device."
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req != 7 || res != RESULT_OK || data == null) return
        val uris = data.clipData?.let { c -> (0 until c.itemCount).map { c.getItemAt(it).uri } } ?: listOfNotNull(data.data)
        Thread {
            val dir = Web.dir(this)
            uris.forEach { u ->
                val name = contentResolver.query(u, null, null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
                } ?: "file"
                contentResolver.openInputStream(u)?.use { i ->
                    File(Web.uniq(dir, Web.clean(name)).path).outputStream().buffered(1 shl 17).use { o -> i.copyTo(o, 1 shl 17) }
                }
            }
            runOnUiThread { Toast.makeText(this, "Added ${uris.size} file(s)", Toast.LENGTH_SHORT).show() }
        }.start()
    }
}
