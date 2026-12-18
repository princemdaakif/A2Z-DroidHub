package com.example.feature.pclink

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.MainActivity
import com.example.R
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import com.example.feature.home.formatBytes
import com.example.feature.transfer.TransferCrypto
import com.example.feature.transfer.TransferNetworkUtils
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.apache.commons.net.ftp.FTPReply
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class PcLinkState(
    val isRunning: Boolean = false,
    val isStarting: Boolean = false,
    val httpUrl: String = "",
    val httpPort: Int = 0,
    val ftpEnabled: Boolean = false,
    val ftpUrl: String = "",
    val ftpPort: Int = 2121,
    val pinLockEnabled: Boolean = true,
    val pin4: String = "",
    val hostIp: String = "",
    val rootPath: String = "",
    val transferEventsCount: Int = 0,
    val lastActivity: String = "",
    val errorMessage: String? = null
)

class PcLinkHttpServer(
    private val context: Context,
    port: Int,
    private val rootDir: File,
    private val pin4: String,
    private val requirePin: Boolean = true,
    private val onActivity: (String) -> Unit
) : NanoHTTPD("0.0.0.0", port) {

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri.orEmpty().ifBlank { "/" }
        val methodName = session.method?.name ?: "GET"
        val clientIp = session.remoteIpAddress

        // Health probe used by Connection Doctor (always responds 200 OK without PIN gate)
        if (uri == "/health") {
            com.example.core.network.LanServerRegistry.recordIncomingRequest(
                serviceId = com.example.core.network.LanServerRegistry.SERVICE_PC_LINK,
                serviceLabel = "PC Link",
                clientIp = clientIp,
                method = methodName,
                path = uri,
                statusCode = 200
            )
            return newFixedLengthResponse(
                Response.Status.OK,
                "application/json; charset=utf-8",
                com.example.core.network.LanServerRegistry.healthJsonResponse("PC Link", listeningPort)
            )
        }

        val response = run {
            if (requirePin) {
                val cookiePin = session.cookies.read("droidhub_pin")
                val queryPin = session.parameters["pin"]?.firstOrNull()?.trim()

                if (uri == "/login" && session.method == Method.POST) {
                    val files = HashMap<String, String>()
                    runCatching { session.parseBody(files) }
                    val submittedPin = session.parameters["pin"]?.firstOrNull()?.trim().orEmpty()
                    return@run if (submittedPin == pin4) {
                        session.cookies.set("droidhub_pin", pin4, 1)
                        redirect("/")
                    } else {
                        serveLoginPage("Incorrect 4-digit PIN.")
                    }
                }

                if (cookiePin != pin4 && queryPin != pin4) return@run serveLoginPage("")
                if (queryPin == pin4) session.cookies.set("droidhub_pin", pin4, 1)
            }

            when {
                uri == "/logout" && requirePin -> {
                    session.cookies.delete("droidhub_pin")
                    serveLoginPage("Signed out.")
                }
                uri == "/download" && session.method == Method.GET -> handleDownload(session)
                uri == "/upload" && session.method == Method.POST -> handleUpload(session)
                uri == "/mkdir" && session.method == Method.POST -> handleMkdir(session)
                uri == "/delete" && session.method == Method.POST -> handleDelete(session)
                else -> handleBrowse(session)
            }
        }

        com.example.core.network.LanServerRegistry.recordIncomingRequest(
            serviceId = com.example.core.network.LanServerRegistry.SERVICE_PC_LINK,
            serviceLabel = "PC Link",
            clientIp = clientIp,
            method = methodName,
            path = uri,
            statusCode = response.status?.requestStatus ?: 200
        )
        return response
    }

    private fun resolveTarget(rawRelPath: String?): File {
        val cleaned = rawRelPath.orEmpty().trim().trimStart('/')
        if (cleaned.isBlank()) return rootDir.canonicalFile
        return TransferNetworkUtils.resolveConfinedChildFile(rootDir, cleaned)
    }

    private fun relativePathOf(file: File): String {
        val base = rootDir.canonicalFile.path.trimEnd(File.separatorChar)
        val path = file.canonicalFile.path
        return if (path == base) "" else path.removePrefix(base).trimStart(File.separatorChar)
    }

    private fun handleBrowse(session: IHTTPSession): Response {
        val rel = session.parameters["path"]?.firstOrNull().orEmpty()
        val notice = session.parameters["msg"]?.firstOrNull().orEmpty()
        val dir = resolveTarget(rel).let { if (it.exists() && it.isDirectory) it else rootDir }
        val currentRel = relativePathOf(dir)
        val encodedRel = URLEncoder.encode(currentRel, "UTF-8")

        val entries = (dir.listFiles()?.toList() ?: emptyList())
            .filter { !it.name.startsWith(".") }
            .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase(Locale.US) })

        val parentRel = if (currentRel.isNotEmpty()) {
            val parent = dir.parentFile
            if (parent != null && parent.canonicalPath.startsWith(rootDir.canonicalPath)) relativePathOf(parent) else ""
        } else null

        val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val rows = buildString {
            if (parentRel != null) {
                val encParent = URLEncoder.encode(parentRel, "UTF-8")
                append("""<tr><td colspan="4"><a class="dir" href="/?path=$encParent">Up one folder</a></td></tr>""")
            }
            if (entries.isEmpty()) append("""<tr><td colspan="4" class="empty">Empty folder</td></tr>""")
            for (f in entries) {
                val childRel = relativePathOf(f)
                val encChild = URLEncoder.encode(childRel, "UTF-8")
                val safeName = escapeHtml(f.name)
                val modified = dateFmt.format(Date(f.lastModified()))
                if (f.isDirectory) {
                    append("""<tr><td><a class="dir" href="/?path=$encChild">📁 $safeName/</a></td><td>Folder</td><td>$modified</td><td></td></tr>""")
                } else {
                    append(
                        """<tr><td><a class="file" href="/download?path=$encChild">📄 $safeName</a></td>""" +
                            """<td>${escapeHtml(formatBytes(f.length()))}</td><td>$modified</td>""" +
                            """<td class="actions"><a class="btn-sm" href="/download?path=$encChild">Download</a>""" +
                            """<form method="POST" action="/delete" style="display:inline;"><input type="hidden" name="path" value="${escapeHtml(childRel)}" />""" +
                            """<input type="hidden" name="parent" value="${escapeHtml(currentRel)}" /><button class="btn-sm danger" type="submit">Delete</button></form></td></tr>"""
                    )
                }
            }
        }

        val noticeHtml = if (notice.isNotBlank()) """<div class="banner">${escapeHtml(notice)}</div>""" else ""
        val lockBtn = if (requirePin) """<a class="btn-sm ghost" href="/logout">Lock Session</a>""" else """<span class="pill">Open LAN</span>"""
        val html = """
            <!DOCTYPE html><html lang="en"><head><meta charset="utf-8" /><meta name="viewport" content="width=device-width,initial-scale=1" />
            <title>A2Z DroidHub — PC Link</title>
            <style>
              :root{color-scheme:dark}
              body{font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif;background:#0B0C10;color:#F3F4F6;margin:0;padding:18px;}
              .wrap{max-width:980px;margin:0 auto;}
              .card{background:#14161D;border:1px solid #222634;border-radius:16px;padding:16px;margin-bottom:14px;}
              .top{display:flex;justify-content:space-between;align-items:center;gap:12px;margin-bottom:14px;flex-wrap:wrap;}
              .brand{font-size:18px;font-weight:700;letter-spacing:-0.01em;}
              .path{font-size:12px;color:#9CA3AF;margin-top:2px;font-family:ui-monospace,SFMono-Regular,monospace;}
              .pill{padding:5px 10px;border-radius:999px;background:rgba(52,211,153,0.14);color:#34D399;border:1px solid rgba(52,211,153,0.3);font-size:12px;font-weight:600;}
              .banner{padding:10px 14px;border-radius:12px;background:rgba(52,211,153,0.12);border:1px solid rgba(52,211,153,0.3);color:#34D399;margin-bottom:12px;font-size:13px;}
              form.inline{display:flex;gap:8px;flex-wrap:wrap;margin-bottom:10px;align-items:center;}
              input[type=text],input[type=search],input[type=file]{padding:9px 12px;background:#101218;color:#F3F4F6;border:1px solid #222634;border-radius:10px;font-size:13px;}
              input[type=search]{flex:1;min-width:180px;}
              button,.btn-sm{padding:9px 14px;border:none;border-radius:10px;background:#38BDF8;color:#0B0C10;font-size:13px;font-weight:700;cursor:pointer;text-decoration:none;display:inline-flex;align-items:center;}
              .btn-sm{padding:5px 10px;font-size:12px;}
              .ghost{background:#1A1D26;color:#F3F4F6;border:1px solid #222634;}
              .danger{background:rgba(251,113,133,0.16);color:#FB7185;border:1px solid rgba(251,113,133,0.35);}
              table{width:100%;border-collapse:collapse;font-size:14px;}
              th{color:#9CA3AF;font-size:12px;text-transform:uppercase;letter-spacing:0.04em;}
              th,td{padding:10px 8px;border-bottom:1px solid #222634;text-align:left;}
              tr:hover td{background:rgba(255,255,255,0.02);}
              a.dir{color:#38BDF8;font-weight:600;text-decoration:none;}
              a.file{color:#F3F4F6;text-decoration:none;}
              .actions{display:flex;gap:6px;align-items:center;}
              .empty{color:#9CA3AF;text-align:center;padding:24px;}
            </style></head><body><div class="wrap">
            <div class="top">
              <div><div class="brand">A2Z DroidHub · PC Link</div><div class="path">/${escapeHtml(currentRel)}</div></div>
              $lockBtn
            </div>
            $noticeHtml
            <div class="card">
              <form class="inline" method="POST" action="/upload?path=$encodedRel" enctype="multipart/form-data">
                <input type="file" name="file" required />
                <button type="submit">Upload to Phone</button>
              </form>
              <form class="inline" method="POST" action="/mkdir" style="margin-bottom:0;">
                <input type="hidden" name="parent" value="${escapeHtml(currentRel)}" />
                <input type="text" name="name" placeholder="New folder name" required />
                <button class="ghost" type="submit">Create Folder</button>
                <input type="search" id="q" placeholder="Filter files in folder…" oninput="filterRows(this.value)" />
              </form>
            </div>
            <div class="card" style="overflow-x:auto;"><table><thead><tr><th>Name</th><th>Size</th><th>Modified</th><th>Actions</th></tr></thead><tbody id="rows">$rows</tbody></table></div>
            </div>
            <script>function filterRows(v){v=v.toLowerCase();document.querySelectorAll('#rows tr').forEach(r=>{r.style.display=r.innerText.toLowerCase().includes(v)?'':'none';});}</script>
            </body></html>
        """.trimIndent()
        return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", html)
    }

    private fun handleDownload(session: IHTTPSession): Response {
        val file = resolveTarget(session.parameters["path"]?.firstOrNull())
        if (!file.exists() || !file.isFile) return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase(Locale.US)) ?: "application/octet-stream"
        onActivity("Downloaded ${file.name}")
        return newFixedLengthResponse(Response.Status.OK, mime, FileInputStream(file), file.length()).apply {
            addHeader("Content-Disposition", "attachment; filename=\"${file.name.replace("\"", "_")}\"")
        }
    }

    private fun handleUpload(session: IHTTPSession): Response {
        val rawPath = session.queryParameterString.orEmpty().split("&").firstOrNull { it.startsWith("path=") }
            ?.substringAfter("path=")?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault("") }.orEmpty()
        val targetDir = resolveTarget(rawPath).let { if (it.exists() && it.isDirectory) it else rootDir }
        val files = HashMap<String, String>()
        if (!runCatching { session.parseBody(files); true }.getOrDefault(false)) {
            return redirect("/?path=${URLEncoder.encode(relativePathOf(targetDir), "UTF-8")}&msg=Upload+failed")
        }
        val tempFile = files["file"]?.let { File(it) } ?: return redirect("/?path=${URLEncoder.encode(relativePathOf(targetDir), "UTF-8")}")
        val rawName = session.parameters["file"]?.firstOrNull().orEmpty().ifBlank { "upload_${System.currentTimeMillis()}" }
        val safeName = File(rawName.replace('\\', '/')).name.replace(Regex("[^A-Za-z0-9._ -]"), "_")
        val dest = TransferNetworkUtils.makeUniqueFile(targetDir, safeName)
        runCatching {
            tempFile.copyTo(dest, overwrite = true)
            MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), null, null)
            onActivity("Uploaded ${dest.name}")
        }
        runCatching { tempFile.delete() }
        return redirect("/?path=${URLEncoder.encode(relativePathOf(targetDir), "UTF-8")}&msg=${URLEncoder.encode("Uploaded ${dest.name}", "UTF-8")}")
    }

    private fun handleMkdir(session: IHTTPSession): Response {
        val files = HashMap<String, String>()
        runCatching { session.parseBody(files) }
        val parentDir = resolveTarget(session.parameters["parent"]?.firstOrNull()).let { if (it.isDirectory) it else rootDir }
        val name = session.parameters["name"]?.firstOrNull().orEmpty().replace(Regex("[^A-Za-z0-9._ -]"), "_").trim()
        if (name.isNotBlank() && name != "." && name != "..") {
            val created = TransferNetworkUtils.resolveConfinedChildFile(parentDir, name)
            if (created.mkdirs()) onActivity("Created folder ${created.name}")
        }
        return redirect("/?path=${URLEncoder.encode(relativePathOf(parentDir), "UTF-8")}")
    }

    private fun handleDelete(session: IHTTPSession): Response {
        val files = HashMap<String, String>()
        runCatching { session.parseBody(files) }
        val target = resolveTarget(session.parameters["path"]?.firstOrNull())
        val parentRel = session.parameters["parent"]?.firstOrNull().orEmpty()
        if (target.exists() && target.isFile && target.canonicalPath != rootDir.canonicalPath && target.delete()) {
            onActivity("Deleted ${target.name}")
        }
        return redirect("/?path=${URLEncoder.encode(parentRel, "UTF-8")}")
    }

    private fun redirect(location: String): Response =
        newFixedLengthResponse(Response.Status.REDIRECT, MIME_PLAINTEXT, "").apply { addHeader("Location", location) }

    private fun serveLoginPage(error: String): Response {
        val errHtml = if (error.isNotBlank()) """<div style="color:#FB7185;margin-bottom:10px;font-size:13px;">${escapeHtml(error)}</div>""" else ""
        val html = """
            <!DOCTYPE html><html><head><meta charset="utf-8" /><meta name="viewport" content="width=device-width,initial-scale=1" />
            <title>PC Link Sign In</title>
            <style>:root{color-scheme:dark}body{font-family:system-ui,sans-serif;background:#0B0C10;color:#F3F4F6;display:flex;justify-content:center;align-items:center;min-height:92vh;margin:0;}
            .card{background:#14161D;border:1px solid #222634;padding:24px;border-radius:18px;max-width:360px;width:90%;}
            p{color:#9CA3AF;font-size:14px;}
            input,button{width:100%;box-sizing:border-box;padding:12px;border-radius:12px;margin-top:10px;font-size:15px;}
            input{background:#101218;color:#F3F4F6;border:1px solid #222634;text-align:center;letter-spacing:0.25em;font-weight:700;}
            button{border:none;background:#38BDF8;color:#0B0C10;font-weight:700;cursor:pointer;}</style>
            </head><body><div class="card"><h3 style="margin-top:0;">A2Z DroidHub PC Link</h3><p>Enter the 4-digit PIN shown on your phone.</p>$errHtml
            <form method="POST" action="/login"><input name="pin" inputmode="numeric" maxlength="4" placeholder="PIN" required /><button type="submit">Unlock Phone Storage</button></form></div></body></html>
        """.trimIndent()
        return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", html)
    }

    private fun escapeHtml(input: String): String = buildString(input.length) {
        for (ch in input) {
            when (ch) {
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '&' -> append("&amp;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }
}

class LocalFtpServer(
    private val context: Context,
    private val hostIp: String,
    val port: Int,
    private val rootDir: File,
    private val pin4: String,
    private val onActivity: (String) -> Unit
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val executor = Executors.newCachedThreadPool()

    fun start() {
        if (!running.compareAndSet(false, true)) return
        val ss = ServerSocket().apply {
            reuseAddress = true
            bind(java.net.InetSocketAddress(java.net.InetAddress.getByName("0.0.0.0"), port), 50)
        }
        serverSocket = ss
        executor.execute {
            while (running.get()) {
                val client = runCatching { ss.accept() }.getOrNull() ?: break
                executor.execute { handleClient(client) }
            }
        }
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        executor.shutdownNow()
    }

    private fun handleClient(controlSocket: Socket) {
        var passiveServer: ServerSocket? = null
        try {
            controlSocket.soTimeout = 180_000
            val reader = BufferedReader(InputStreamReader(controlSocket.getInputStream()))
            val writer = PrintWriter(controlSocket.getOutputStream(), true)
            fun reply(code: Int, message: String) {
                writer.print("$code $message\r\n")
                writer.flush()
            }
            reply(FTPReply.SERVICE_READY, "A2Z DroidHub FTP Ready")
            var authenticated = false
            var currentDir = rootDir.canonicalFile

            fun resolveFtpPath(arg: String): File {
                val trimmed = arg.trim()
                val base = if (trimmed.startsWith("/")) rootDir else currentDir
                val clean = trimmed.trimStart('/')
                if (clean.isEmpty()) return base.canonicalFile
                return TransferNetworkUtils.resolveConfinedChildFile(base, clean)
            }

            fun virtualPath(file: File): String {
                val base = rootDir.canonicalFile.path.trimEnd(File.separatorChar)
                val rel = file.canonicalFile.path.removePrefix(base).replace('\\', '/')
                return if (rel.isEmpty()) "/" else if (rel.startsWith("/")) rel else "/$rel"
            }

            while (running.get() && !controlSocket.isClosed) {
                val line = reader.readLine() ?: break
                val parts = line.trim().split(" ", limit = 2)
                val cmd = parts[0].uppercase(Locale.US)
                val arg = parts.getOrNull(1).orEmpty()
                when (cmd) {
                    "USER" -> reply(FTPReply.NEED_PASSWORD, "Enter 4-digit PIN as password")
                    "PASS" -> if (arg.trim() == pin4) {
                        authenticated = true
                        reply(FTPReply.USER_LOGGED_IN, "Logged in")
                    } else reply(FTPReply.NOT_LOGGED_IN, "Invalid PIN")
                    "SYST" -> reply(FTPReply.NAME_SYSTEM_TYPE, "UNIX Type: L8")
                    "FEAT" -> {
                        writer.print("${FTPReply.SYSTEM_STATUS}-Features:\r\n UTF8\r\n SIZE\r\n PASV\r\n EPSV\r\n${FTPReply.SYSTEM_STATUS} End\r\n")
                        writer.flush()
                    }
                    "OPTS", "NOOP", "TYPE" -> reply(FTPReply.COMMAND_OK, "OK")
                    "QUIT" -> {
                        reply(FTPReply.SERVICE_CLOSING_CONTROL_CONNECTION, "Goodbye")
                        break
                    }
                    else -> {
                        if (!authenticated) {
                            reply(FTPReply.NOT_LOGGED_IN, "Login required")
                            continue
                        }
                        when (cmd) {
                            "PWD", "XPWD" -> reply(FTPReply.PATHNAME_CREATED, "\"${virtualPath(currentDir)}\"")
                            "CWD" -> {
                                val next = resolveFtpPath(arg)
                                if (next.exists() && next.isDirectory) {
                                    currentDir = next
                                    reply(FTPReply.FILE_ACTION_OK, "Changed directory")
                                } else reply(FTPReply.FILE_UNAVAILABLE, "Not found")
                            }
                            "CDUP" -> {
                                val parent = currentDir.parentFile
                                if (parent != null && parent.canonicalPath.startsWith(rootDir.canonicalPath)) currentDir = parent.canonicalFile
                                reply(FTPReply.COMMAND_OK, "OK")
                            }
                            "PASV" -> {
                                runCatching { passiveServer?.close() }
                                val ps = ServerSocket(0)
                                passiveServer = ps
                                val p1 = ps.localPort / 256
                                val p2 = ps.localPort % 256
                                reply(FTPReply.ENTERING_PASSIVE_MODE, "Entering Passive Mode (${hostIp.replace('.', ',')},$p1,$p2)")
                            }
                            "EPSV" -> {
                                runCatching { passiveServer?.close() }
                                val ps = ServerSocket(0)
                                passiveServer = ps
                                reply(FTPReply.ENTERING_EPSV_MODE, "Entering Extended Passive Mode (|||${ps.localPort}|)")
                            }
                            "LIST", "NLST" -> {
                                val ps = passiveServer ?: run { reply(FTPReply.CANNOT_OPEN_DATA_CONNECTION, "Use PASV"); continue }
                                reply(FTPReply.FILE_STATUS_OK, "Opening data channel")
                                runCatching {
                                    ps.soTimeout = 15_000
                                    ps.accept().use { data ->
                                        val out = PrintWriter(data.getOutputStream(), true)
                                        val listTarget = if (arg.isBlank() || arg.startsWith("-")) currentDir else resolveFtpPath(arg)
                                        val sdf = SimpleDateFormat("MMM dd HH:mm", Locale.US)
                                        (listTarget.listFiles()?.toList() ?: emptyList()).filter { !it.name.startsWith(".") }.forEach { f ->
                                            if (cmd == "NLST") out.print("${f.name}\r\n")
                                            else {
                                                val perms = if (f.isDirectory) "drwxr-xr-x" else "-rw-r--r--"
                                                out.print("$perms 1 droidhub droidhub ${if (f.isDirectory) 4096L else f.length()} ${sdf.format(Date(f.lastModified()))} ${f.name}\r\n")
                                            }
                                        }
                                        out.flush()
                                    }
                                    reply(FTPReply.CLOSING_DATA_CONNECTION, "Complete")
                                }.onFailure { reply(FTPReply.TRANSFER_ABORTED, "List failed") }
                                runCatching { ps.close() }; passiveServer = null
                            }
                            "RETR" -> {
                                val ps = passiveServer
                                val target = resolveFtpPath(arg)
                                if (ps == null || !target.exists() || !target.isFile) { reply(FTPReply.FILE_UNAVAILABLE, "Unavailable"); continue }
                                reply(FTPReply.FILE_STATUS_OK, "Sending ${target.name}")
                                runCatching {
                                    ps.soTimeout = 15_000
                                    ps.accept().use { data -> BufferedInputStream(FileInputStream(target)).use { it.copyTo(data.getOutputStream(), 65536) } }
                                    onActivity("FTP downloaded ${target.name}")
                                    reply(FTPReply.CLOSING_DATA_CONNECTION, "Done")
                                }.onFailure { reply(FTPReply.TRANSFER_ABORTED, "Failed") }
                                runCatching { ps.close() }; passiveServer = null
                            }
                            "STOR" -> {
                                val ps = passiveServer ?: run { reply(FTPReply.CANNOT_OPEN_DATA_CONNECTION, "Use PASV"); continue }
                                val target = resolveFtpPath(arg)
                                reply(FTPReply.FILE_STATUS_OK, "Receiving ${target.name}")
                                runCatching {
                                    ps.soTimeout = 15_000
                                    ps.accept().use { data ->
                                        target.parentFile?.mkdirs()
                                        BufferedOutputStream(FileOutputStream(target)).use { data.getInputStream().copyTo(it, 65536) }
                                    }
                                    MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), null, null)
                                    onActivity("FTP uploaded ${target.name}")
                                    reply(FTPReply.CLOSING_DATA_CONNECTION, "Done")
                                }.onFailure { reply(FTPReply.TRANSFER_ABORTED, "Failed") }
                                runCatching { ps.close() }; passiveServer = null
                            }
                            "SIZE" -> {
                                val t = resolveFtpPath(arg)
                                if (t.exists() && t.isFile) reply(FTPReply.FILE_STATUS, t.length().toString())
                                else reply(FTPReply.FILE_UNAVAILABLE, "Not found")
                            }
                            "MKD", "XMKD" -> if (resolveFtpPath(arg).mkdirs()) reply(FTPReply.PATHNAME_CREATED, "Created") else reply(FTPReply.FILE_UNAVAILABLE, "Failed")
                            "DELE" -> {
                                val t = resolveFtpPath(arg)
                                if (t.exists() && t.isFile && t.delete()) reply(FTPReply.FILE_ACTION_OK, "Deleted") else reply(FTPReply.FILE_UNAVAILABLE, "Failed")
                            }
                            else -> reply(FTPReply.COMMAND_IS_SUPERFLUOUS, "Unsupported")
                        }
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            runCatching { passiveServer?.close() }
            runCatching { controlSocket.close() }
        }
    }
}

class PcLinkForegroundService : Service() {
    private val serviceScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    )

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        val summary = intent?.getStringExtra(EXTRA_SUMMARY).orEmpty()
        val startResult = startForegroundCompat(summary.ifBlank { "Starting local PC Link file server..." })
        if (startResult.isFailure) {
            PcLinkController.reportError(
                "Foreground service failed to start: ${startResult.exceptionOrNull()?.message ?: "permission denied"}"
            )
            stopSelf()
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_START) {
            val enableFtp = intent.getBooleanExtra(EXTRA_ENABLE_FTP, false)
            val enablePin = intent.getBooleanExtra(EXTRA_ENABLE_PIN, true)
            serviceScope.launch {
                val res = PcLinkController.startServerInternal(applicationContext, enableFtp, enablePin)
                res.onSuccess { activeState ->
                    val activeSummary = if (activeState.ftpEnabled && activeState.ftpUrl.isNotBlank()) {
                        "${activeState.httpUrl} · ${activeState.ftpUrl}"
                    } else {
                        activeState.httpUrl
                    }
                    updateNotification(activeSummary)
                }.onFailure {
                    stopForegroundCompat()
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        PcLinkController.stop(applicationContext)
        stopSelf()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun buildNotification(summary: String): Notification {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "PC Link Server", NotificationManager.IMPORTANCE_LOW)
        )
        val pi = PendingIntent.getActivity(
            this,
            310,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_START_ROUTE, "tool/pc_link"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("PC Link File Server active")
            .setContentText(summary.ifBlank { "Browse phone storage from any PC browser" })
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
    }

    private fun updateNotification(summary: String) {
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIF_ID, buildNotification(summary))
        }
    }

    private fun startForegroundCompat(summary: String): Result<Unit> {
        val notif = buildNotification(summary)
        return runCatching {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                    try {
                        startForeground(
                            NOTIF_ID,
                            notif,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or
                                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                        )
                    } catch (_: SecurityException) {
                        startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                    }
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                    startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
                }
                else -> startForeground(NOTIF_ID, notif)
            }
        }
    }

    private fun stopForegroundCompat() {
        runCatching {
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
    }

    companion object {
        private const val CHANNEL_ID = "a2z_pclink_channel"
        private const val NOTIF_ID = 7110
        private const val ACTION_START = "com.example.pclink.START"
        private const val ACTION_STOP = "com.example.pclink.STOP"
        private const val EXTRA_SUMMARY = "summary"
        private const val EXTRA_ENABLE_FTP = "enable_ftp"
        private const val EXTRA_ENABLE_PIN = "enable_pin"

        fun startWithServer(context: Context, enableFtp: Boolean, enablePin: Boolean = true): Result<Unit> = runCatching {
            val i = Intent(context, PcLinkForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_ENABLE_FTP, enableFtp)
                putExtra(EXTRA_ENABLE_PIN, enablePin)
                putExtra(EXTRA_SUMMARY, "Starting PC Link on port 8080–8090...")
            }
            ContextCompat.startForegroundService(context, i)
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(Intent(context, PcLinkForegroundService::class.java).setAction(ACTION_STOP))
            }
        }
    }
}

object PcLinkController {
    private val ioScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    )
    private var httpServer: PcLinkHttpServer? = null
    private var ftpServer: LocalFtpServer? = null

    private val _state = MutableStateFlow(PcLinkState())
    val state: StateFlow<PcLinkState> = _state.asStateFlow()

    fun hasStorageAccess(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            val readOk = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            val writeOk = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            readOk && writeOk
        }
    }

    fun buildManageAllFilesIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun start(context: Context, enableFtp: Boolean, enablePin: Boolean = true) {
        try {
            _state.value = _state.value.copy(
                isStarting = true,
                ftpEnabled = enableFtp,
                pinLockEnabled = enablePin,
                errorMessage = null
            )
            val svcResult = PcLinkForegroundService.startWithServer(context.applicationContext, enableFtp, enablePin)
            svcResult.onFailure { svcErr ->
                ioScope.launch {
                    val fallback = startServerInternal(context.applicationContext, enableFtp, enablePin)
                    fallback.onFailure { err ->
                        _state.value = _state.value.copy(
                            isRunning = false,
                            isStarting = false,
                            errorMessage = "${svcErr.message ?: "Foreground service unavailable"} (${err.message ?: "error"})"
                        )
                    }
                }
            }
        } catch (t: Throwable) {
            _state.value = _state.value.copy(
                isRunning = false,
                isStarting = false,
                errorMessage = t.message ?: t.javaClass.simpleName
            )
        }
    }

    internal fun startServerInternal(
        context: Context,
        enableFtp: Boolean,
        enablePin: Boolean = true
    ): Result<PcLinkState> = runCatching {
        stopServersOnly(context)
        val resolver = com.example.core.network.LanServerRegistry.getOrCreateResolver(context)
        val snap = resolver.refresh()
        val hostIp = snap.preferred?.ipAddress
            ?: throw IllegalStateException("Connect to Wi-Fi, turn on Hotspot, or plug in USB tethering first.")
        val rootDir = resolveStorageRoot(context)
        val pin = TransferCrypto.generateFourDigitCode()

        var startedHttp: PcLinkHttpServer? = null
        var boundHttpPort = -1
        var lastBindError: Throwable? = null
        for (candidatePort in com.example.core.network.LanServerRegistry.SAFE_HTTP_PORT_RANGE) {
            if (!isPortAvailable(candidatePort)) continue
            val server = PcLinkHttpServer(context.applicationContext, candidatePort, rootDir, pin, requirePin = enablePin) { msg ->
                _state.value = _state.value.copy(
                    transferEventsCount = _state.value.transferEventsCount + 1,
                    lastActivity = msg
                )
            }
            val startAttempt = runCatching {
                server.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
            }
            if (startAttempt.isSuccess) {
                startedHttp = server
                boundHttpPort = candidatePort
                break
            } else {
                lastBindError = startAttempt.exceptionOrNull()
                runCatching { server.stop() }
            }
        }
        if (startedHttp == null || boundHttpPort !in com.example.core.network.LanServerRegistry.SAFE_HTTP_PORT_RANGE) {
            throw IllegalStateException(
                "Could not bind PC Link web server on ports 8080–8099${lastBindError?.message?.let { ": $it" } ?: "."}"
            )
        }
        httpServer = startedHttp

        com.example.core.network.LanServerRegistry.registerServerStarted(
            context = context,
            serviceId = com.example.core.network.LanServerRegistry.SERVICE_PC_LINK,
            serviceLabel = "PC Link",
            port = boundHttpPort,
            preferredIp = hostIp
        )

        var ftpUrl = ""
        var boundFtpPort = 2121
        if (enableFtp) {
            boundFtpPort = findAvailableFtpPort()
            val ftp = LocalFtpServer(context.applicationContext, hostIp, boundFtpPort, rootDir, pin) { msg ->
                _state.value = _state.value.copy(
                    transferEventsCount = _state.value.transferEventsCount + 1,
                    lastActivity = msg
                )
            }
            ftp.start()
            ftpServer = ftp
            ftpUrl = "ftp://$hostIp:$boundFtpPort"
        }

        val httpUrl = "http://$hostIp:$boundHttpPort"
        PcLinkState(
            isRunning = true,
            isStarting = false,
            httpUrl = httpUrl,
            httpPort = boundHttpPort,
            ftpEnabled = enableFtp,
            ftpUrl = ftpUrl,
            ftpPort = boundFtpPort,
            pinLockEnabled = enablePin,
            pin4 = pin,
            hostIp = hostIp,
            rootPath = rootDir.absolutePath
        ).also {
            _state.value = it
        }
    }.onFailure { err ->
        stopServersOnly(context)
        _state.value = _state.value.copy(
            isRunning = false,
            isStarting = false,
            errorMessage = err.message ?: err.javaClass.simpleName
        )
    }

    internal fun reportError(message: String) {
        _state.value = _state.value.copy(isRunning = false, isStarting = false, errorMessage = message)
    }

    fun toggleFtp(context: Context, enable: Boolean) {
        val cur = _state.value
        if (!cur.isRunning) {
            _state.value = cur.copy(ftpEnabled = enable)
            return
        }
        ioScope.launch {
            runCatching { ftpServer?.stop() }
            ftpServer = null
            if (enable) {
                val activeIp = com.example.core.network.LanServerRegistry.toolStatuses.value[
                    com.example.core.network.LanServerRegistry.SERVICE_PC_LINK
                ]?.selectedIp?.ifBlank { cur.hostIp } ?: cur.hostIp
                if (activeIp.isNotBlank()) {
                    runCatching {
                        val rootDir = File(cur.rootPath).takeIf { it.exists() } ?: resolveStorageRoot(context)
                        val ftpPort = findAvailableFtpPort()
                        val ftp = LocalFtpServer(context.applicationContext, activeIp, ftpPort, rootDir, cur.pin4) { msg ->
                            _state.value = _state.value.copy(
                                transferEventsCount = _state.value.transferEventsCount + 1,
                                lastActivity = msg
                            )
                        }
                        ftp.start()
                        ftpServer = ftp
                        _state.value = _state.value.copy(
                            ftpEnabled = true,
                            ftpPort = ftpPort,
                            ftpUrl = "ftp://$activeIp:$ftpPort",
                            errorMessage = null
                        )
                    }.onFailure { err ->
                        _state.value = _state.value.copy(
                            ftpEnabled = false,
                            ftpUrl = "",
                            errorMessage = err.message ?: err.javaClass.simpleName
                        )
                    }
                }
            } else {
                _state.value = _state.value.copy(ftpEnabled = false, ftpUrl = "")
            }
        }
    }

    fun stop(context: Context) {
        stopServersOnly(context)
        PcLinkForegroundService.stop(context)
        _state.value = PcLinkState(isRunning = false, isStarting = false, ftpEnabled = _state.value.ftpEnabled)
    }

    private fun stopServersOnly(context: Context) {
        runCatching { httpServer?.stop() }
        runCatching { ftpServer?.stop() }
        httpServer = null
        ftpServer = null
        com.example.core.network.LanServerRegistry.registerServerStopped(
            context,
            com.example.core.network.LanServerRegistry.SERVICE_PC_LINK
        )
    }

    private fun resolveStorageRoot(context: Context): File =
        Environment.getExternalStorageDirectory()?.takeIf { it.exists() && it.canRead() }
            ?: context.getExternalFilesDir(null)
            ?: context.filesDir

    private fun isPortAvailable(port: Int): Boolean =
        runCatching {
            ServerSocket().use { ss ->
                ss.reuseAddress = true
                ss.bind(java.net.InetSocketAddress(java.net.InetAddress.getByName("0.0.0.0"), port), 1)
                true
            }
        }.getOrDefault(false)

    private fun findAvailableFtpPort(): Int {
        for (p in 2121..2131) {
            if (isPortAvailable(p)) return p
        }
        return 2121
    }
}

@Composable
fun PcLinkScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by PcLinkController.state.collectAsStateWithLifecycle()
    val lanStatuses by com.example.core.network.LanServerRegistry.toolStatuses.collectAsStateWithLifecycle()
    val lanStatus = lanStatuses[com.example.core.network.LanServerRegistry.SERVICE_PC_LINK]
    var wantFtp by remember(state.ftpEnabled) { mutableStateOf(state.ftpEnabled) }
    var wantPinLock by remember(state.pinLockEnabled) { mutableStateOf(state.pinLockEnabled) }
    var copiedLabel by remember { mutableStateOf<String?>(null) }
    var storagePermRevision by remember { mutableIntStateOf(0) }
    var ftpGuideTab by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                storagePermRevision++
                com.example.core.network.LanServerRegistry.refreshNetworkSnapshot(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val legacyStorageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        storagePermRevision++
    }

    val lanPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        storagePermRevision++
        com.example.core.network.LanServerRegistry.refreshNetworkSnapshot(context)
    }

    val hasStorageAccess = remember(storagePermRevision) {
        PcLinkController.hasStorageAccess(context)
    }
    val missingLanPerms = remember(storagePermRevision) {
        com.example.core.network.LanServerRegistry.missingLanPermissions(context)
    }

    val activeIpForFtp = lanStatus?.selectedIp?.ifBlank { state.hostIp } ?: state.hostIp
    val effectiveFtpUrl = if (state.ftpEnabled && activeIpForFtp.isNotBlank()) {
        "ftp://$activeIpForFtp:${state.ftpPort}"
    } else {
        state.ftpUrl
    }

    fun copyText(label: String, value: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, value))
        copiedLabel = "$label copied to clipboard"
    }

    fun requestRequiredStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val specific = PcLinkController.buildManageAllFilesIntent(context)
            val launchedSpecific = runCatching { context.startActivity(specific); true }.getOrDefault(false)
            if (!launchedSpecific) {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        } else {
            legacyStorageLauncher.launch(
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                )
            )
        }
    }

    val obsidianBg = com.example.feature.dashboard.ObsidianPalette.Background
    val obsidianCard = com.example.feature.dashboard.ObsidianPalette.Surface
    val obsidianBorder = com.example.feature.dashboard.ObsidianPalette.Border
    val cyan = com.example.feature.dashboard.ObsidianPalette.CatTransfer
    val emerald = com.example.feature.dashboard.ObsidianPalette.CatBattery
    val amber = Color(0xFFFBBF24)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(obsidianBg),
        contentPadding = PaddingValues(DsSpace.lg),
        verticalArrangement = Arrangement.spacedBy(DsSpace.md)
    ) {
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = obsidianCard,
                border = BorderStroke(1.dp, obsidianBorder)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    com.example.feature.dashboard.ProCategoryIconBadge(
                        icon = Icons.Rounded.Computer,
                        accent = cyan,
                        containerSize = 48.dp,
                        iconSize = 24.dp
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            "PC Link · Wi-Fi File Server",
                            style = DsType.titleLarge,
                            color = com.example.feature.dashboard.ObsidianPalette.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Open your phone folders in any PC, Mac, or phone browser using http:// (recommended), or connect via an FTP app.",
                            style = DsType.bodySmall,
                            color = com.example.feature.dashboard.ObsidianPalette.TextSecondary
                        )
                    }
                }
            }
        }

        if (missingLanPerms.isNotEmpty()) {
            item {
                com.example.core.network.LanPermissionBanner(
                    missingPermissions = missingLanPerms,
                    onRequestPermissions = {
                        lanPermLauncher.launch(missingLanPerms.toTypedArray())
                    }
                )
            }
        }

        if (!hasStorageAccess) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = obsidianCard,
                    border = BorderStroke(1.dp, com.example.feature.dashboard.ObsidianPalette.CatStorage.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)
                    ) {
                        Icon(
                            Icons.Rounded.Security,
                            contentDescription = null,
                            tint = com.example.feature.dashboard.ObsidianPalette.CatStorage
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "All Files Access recommended"
                                else "Storage permission required",
                                style = DsType.titleSmall,
                                color = com.example.feature.dashboard.ObsidianPalette.TextPrimary
                            )
                            Text(
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                                    "Allow All Files Access so your PC can browse full internal storage."
                                else
                                    "Allow Read & Write storage permission for Android 9–10.",
                                style = DsType.bodySmall,
                                color = com.example.feature.dashboard.ObsidianPalette.TextSecondary
                            )
                        }
                        FilledTonalButton(
                            onClick = { requestRequiredStoragePermission() },
                            modifier = Modifier.testTag("pclink_grant_all_files")
                        ) { Text("Grant") }
                    }
                }
            }
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = obsidianCard,
                border = BorderStroke(1.dp, obsidianBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "4-Digit PIN Protection",
                                style = DsType.titleSmall,
                                color = com.example.feature.dashboard.ObsidianPalette.TextPrimary
                            )
                            Text(
                                if (wantPinLock) "Browser asks for a 4-digit PIN before showing files"
                                else "Instant access for anyone on your local Wi-Fi",
                                style = DsType.bodySmall,
                                color = com.example.feature.dashboard.ObsidianPalette.TextSecondary
                            )
                        }
                        Switch(
                            checked = wantPinLock,
                            enabled = !state.isRunning,
                            onCheckedChange = { wantPinLock = it },
                            modifier = Modifier.testTag("pclink_pin_toggle")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Also start FTP Server (Port 2121)",
                                style = DsType.titleSmall,
                                color = com.example.feature.dashboard.ObsidianPalette.TextPrimary
                            )
                            Text(
                                "Optional for Windows Explorer / FileZilla. Modern browsers cannot open ftp:// links — keep using HTTP above for browsers.",
                                style = DsType.bodySmall,
                                color = com.example.feature.dashboard.ObsidianPalette.TextSecondary
                            )
                        }
                        Switch(
                            checked = wantFtp,
                            onCheckedChange = { wantFtp = it; PcLinkController.toggleFtp(context, it) },
                            modifier = Modifier.testTag("pclink_ftp_toggle")
                        )
                    }
                    if (!state.isRunning) {
                        Button(
                            enabled = !state.isStarting,
                            onClick = {
                                try {
                                    if (missingLanPerms.isNotEmpty()) {
                                        lanPermLauncher.launch(missingLanPerms.toTypedArray())
                                    }
                                    if (!hasStorageAccess && Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                                        requestRequiredStoragePermission()
                                    }
                                    PcLinkController.start(context, wantFtp, wantPinLock)
                                } catch (t: Throwable) {
                                    PcLinkController.reportError(t.message ?: t.javaClass.simpleName)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = cyan,
                                contentColor = obsidianBg
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("pclink_start_button")
                        ) {
                            if (state.isStarting) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = obsidianBg)
                                Spacer(Modifier.width(8.dp))
                                Text("Starting PC Link...", fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Start PC Link Server", fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        Button(
                            onClick = { PcLinkController.stop(context) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = com.example.feature.dashboard.ObsidianPalette.CatMedia,
                                contentColor = obsidianBg
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("pclink_stop_button")
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Stop Server", fontWeight = FontWeight.Bold)
                        }
                    }
                    state.errorMessage?.let {
                        Text(it, style = DsType.bodySmall, color = com.example.feature.dashboard.ObsidianPalette.CatMedia)
                    }
                }
            }
        }

        if (state.isRunning) {
            item {
                com.example.core.network.LanServerControlCard(
                    serviceId = com.example.core.network.LanServerRegistry.SERVICE_PC_LINK,
                    serviceLabel = "PC Link HTTP",
                    activePort = state.httpPort,
                    qrGenerator = { url -> TransferCrypto.generateQrBitmap(url, 480) },
                    extraUrlSuffix = if (state.pinLockEnabled) "/?pin=${state.pin4}" else "",
                    onNotify = { copiedLabel = it }
                )
            }

            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = obsidianCard,
                    border = BorderStroke(1.dp, obsidianBorder)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (state.pinLockEnabled) "Browser Unlock PIN: ${state.pin4}"
                            else "PIN Lock Disabled (open access on your Wi-Fi)",
                            style = DsType.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = com.example.feature.dashboard.ObsidianPalette.TextPrimary
                        )
                        if (state.lastActivity.isNotBlank()) {
                            Text(
                                "Last file action: ${state.lastActivity} (${state.transferEventsCount})",
                                style = DsType.bodySmall,
                                color = emerald
                            )
                        }
                        copiedLabel?.let {
                            Text(it, style = DsType.labelSmall, color = cyan)
                        }
                    }
                }
            }

            if (state.ftpEnabled && effectiveFtpUrl.isNotBlank()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = obsidianCard,
                        border = BorderStroke(1.dp, emerald.copy(alpha = 0.45f))
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.FolderShared, contentDescription = null, modifier = Modifier.size(20.dp), tint = emerald)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "FTP Server Active",
                                    style = DsType.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = emerald
                                )
                            }

                            // Mandatory warning: browsers dropped ftp://
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = amber.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, amber.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "Modern browsers (Chrome, Edge, Safari) removed ftp:// support and cannot open FTP links. Use the HTTP web link above for browsers, or connect with one of these FTP apps:",
                                    style = DsType.bodySmall,
                                    color = com.example.feature.dashboard.ObsidianPalette.TextPrimary,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(effectiveFtpUrl, style = DsType.titleSmall, color = cyan, fontWeight = FontWeight.Bold)
                                    Text(
                                        "Host: $activeIpForFtp · Port: ${state.ftpPort} · User: droidhub · Pass: ${state.pin4}",
                                        style = DsType.bodySmall,
                                        color = com.example.feature.dashboard.ObsidianPalette.TextSecondary
                                    )
                                }
                                IconButton(
                                    onClick = { copyText("FTP URL", effectiveFtpUrl) },
                                    modifier = Modifier.testTag("pclink_copy_ftp_url_btn")
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy FTP URL", tint = emerald)
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("Windows Explorer", "FileZilla", "Android App").forEachIndexed { idx, label ->
                                    androidx.compose.material3.FilterChip(
                                        selected = ftpGuideTab == idx,
                                        onClick = { ftpGuideTab = idx },
                                        label = { Text(label, style = DsType.labelSmall) }
                                    )
                                }
                            }

                            val guideLines = when (ftpGuideTab) {
                                0 -> listOf(
                                    "1. Open Windows File Explorer (Win + E) — NOT Chrome or Edge.",
                                    "2. Click the top folder address bar, paste $effectiveFtpUrl, press Enter.",
                                    "3. Sign in with Username: droidhub and Password: ${state.pin4}."
                                )
                                1 -> listOf(
                                    "1. Open FileZilla Client on Windows, Mac, or Linux.",
                                    "2. Enter Host: $activeIpForFtp, Port: ${state.ftpPort}, Username: droidhub, Password: ${state.pin4}.",
                                    "3. Click Quickconnect (Passive mode enabled automatically)."
                                )
                                else -> listOf(
                                    "1. Open Solid Explorer, Material Files, or Cx File Explorer on Android.",
                                    "2. Tap + → Network Storage → FTP.",
                                    "3. Enter Host: $activeIpForFtp, Port: ${state.ftpPort}, Username: droidhub, Password: ${state.pin4}."
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                guideLines.forEach { line ->
                                    Text(
                                        line,
                                        style = DsType.bodySmall,
                                        color = com.example.feature.dashboard.ObsidianPalette.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
