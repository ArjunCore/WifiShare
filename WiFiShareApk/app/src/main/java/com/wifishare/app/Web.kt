package com.wifishare.app

import android.content.Context
import io.ktor.http.*
import io.ktor.server.cio.CIO
import io.ktor.server.engine.ApplicationEngine
import io.ktor.server.engine.embeddedServer
import io.ktor.server.http.content.LocalFileContent
import io.ktor.server.request.header
import io.ktor.server.request.receiveStream
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.NetworkInterface
import java.net.URLDecoder
import java.net.URLEncoder

object Web {
    const val PORT = 8080
    private var engine: ApplicationEngine? = null
    private val notes = mutableListOf<JSONObject>()
    private var noteId = 1
    val running get() = engine != null

    fun dir(c: Context) = File(c.getExternalFilesDir(null) ?: c.filesDir, "shared").apply { mkdirs() }

    fun urls(): List<String> = try {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filter { it.address.size == 4 && !it.isLoopbackAddress }
            .map { "http://${it.hostAddress}:$PORT" }
    } catch (e: Exception) { emptyList() }

    fun clean(n: String) = File(n).name.replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1f]"), "_").take(200).ifEmpty { "file" }

    fun uniq(dir: File, n: String): File {
        var f = File(dir, n); var i = 1
        val base = n.substringBeforeLast('.', n)
        val ext = if (n.contains('.')) "." + n.substringAfterLast('.') else ""
        while (f.exists()) f = File(dir, "$base (${i++})$ext")
        return f
    }

    @Synchronized
    fun start(dir: File, html: String) {
        if (engine != null) return
        engine = embeddedServer(CIO, port = PORT, host = "0.0.0.0") {
            routing {
                get("/") { call.respondText(html, ContentType.Text.Html) }
                get("/api/files") {
                    val a = JSONArray()
                    (dir.listFiles() ?: emptyArray()).filter { it.isFile && !it.name.endsWith(".part") }
                        .sortedByDescending { it.lastModified() }
                        .forEach { a.put(JSONObject().put("name", it.name).put("size", it.length()).put("time", it.lastModified())) }
                    call.respondText(a.toString(), ContentType.Application.Json)
                }
                post("/api/upload") {
                    val raw = call.request.header("x-filename") ?: "file"
                    val dest = uniq(dir, clean(URLDecoder.decode(raw, "UTF-8")))
                    val tmp = File(dest.path + ".part")
                    withContext(Dispatchers.IO) {
                        call.receiveStream().use { i -> tmp.outputStream().buffered(1 shl 17).use { o -> i.copyTo(o, 1 shl 17) } }
                        tmp.renameTo(dest)
                    }
                    call.respondText("""{"ok":true}""", ContentType.Application.Json)
                }
                get("/files/{name}") {
                    val f = File(dir, clean(call.parameters["name"] ?: ""))
                    if (!f.isFile) { call.respondText("Not found", status = HttpStatusCode.NotFound); return@get }
                    val enc = URLEncoder.encode(f.name, "UTF-8").replace("+", "%20")
                    call.response.header("Content-Disposition", "attachment; filename*=UTF-8''$enc")
                    call.respond(LocalFileContent(f, ContentType.Application.OctetStream))
                }
                delete("/files/{name}") {
                    File(dir, clean(call.parameters["name"] ?: "")).delete()
                    call.respondText("""{"ok":true}""", ContentType.Application.Json)
                }
                get("/api/text") { call.respondText(JSONArray(synchronized(notes) { notes.toList() }).toString(), ContentType.Application.Json) }
                post("/api/text") {
                    val t = JSONObject(call.receiveText()).optString("text").take(100000)
                    if (t.isNotEmpty()) synchronized(notes) {
                        notes.add(0, JSONObject().put("id", noteId++).put("text", t).put("time", System.currentTimeMillis()))
                        while (notes.size > 50) notes.removeAt(notes.size - 1)
                    }
                    call.respondText("""{"ok":true}""", ContentType.Application.Json)
                }
                delete("/api/text/{id}") {
                    val id = call.parameters["id"]?.toIntOrNull()
                    synchronized(notes) { notes.removeAll { it.getInt("id") == id } }
                    call.respondText("""{"ok":true}""", ContentType.Application.Json)
                }
            }
        }.start(wait = false)
    }

    @Synchronized
    fun stop() { engine?.stop(200, 1000); engine = null }
}
