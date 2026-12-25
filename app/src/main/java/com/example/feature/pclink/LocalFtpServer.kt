package com.example.feature.pclink

import android.content.Context
import android.media.MediaScannerConnection
import com.example.core.security.SafePathResolver
import com.example.core.security.SecurityPinHasher
import com.example.core.security.WebServerRateLimiter
import org.apache.commons.net.ftp.FTPReply
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class LocalFtpServer(
    private val context: Context?,
    private val hostIp: String,
    val port: Int,
    private val rootDir: File,
    private val pin4: String,
    @Volatile var readOnly: Boolean = false,
    private val onClientsChanged: (Int) -> Unit = {},
    private val onActivity: (String) -> Unit = {}
) {
    private val running = AtomicBoolean(false)
    private val activeClients = AtomicInteger(0)
    private var serverSocket: ServerSocket? = null
    private val executor = Executors.newCachedThreadPool()
    private val rateLimiter = WebServerRateLimiter(
        maxRequestsPerMinute = 240,
        maxFailedAuthAttempts = 5,
        authLockoutMs = 60_000L
    )

    fun start() {
        if (!running.compareAndSet(false, true)) return
        val ss = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(InetAddress.getByName("0.0.0.0"), port), 50)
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
        activeClients.set(0)
        onClientsChanged(0)
        executor.shutdownNow()
    }

    private fun handleClient(controlSocket: Socket) {
        var passiveServer: ServerSocket? = null
        var renameFrom: File? = null
        val clientIp = controlSocket.inetAddress?.hostAddress.orEmpty().removePrefix("::ffff:").ifBlank { "unknown" }
        val countNow = activeClients.incrementAndGet()
        onClientsChanged(countNow)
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

            fun resolveFtpPath(arg: String): File? {
                val trimmed = arg.trim()
                val base = if (trimmed.startsWith("/")) rootDir else currentDir
                val clean = trimmed.trimStart('/')
                if (clean.isEmpty()) return base.canonicalFile
                val resolved = SafePathResolver.resolveConfinedChildFile(base, clean) ?: return null
                val rootPath = rootDir.canonicalFile.path.trimEnd(File.separatorChar)
                val targetPath = resolved.canonicalPath
                return if (targetPath == rootPath || targetPath.startsWith(rootPath + File.separatorChar)) {
                    resolved
                } else null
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
                    "PASS" -> {
                        val decision = rateLimiter.checkAuthAllowed(clientIp)
                        if (!decision.allowed) {
                            reply(FTPReply.NOT_LOGGED_IN, decision.reason)
                        } else {
                            val ok = SecurityPinHasher.constantTimeStringEquals(arg.trim(), pin4)
                            rateLimiter.recordAuthResult(clientIp, ok)
                            if (ok) {
                                authenticated = true
                                onActivity("FTP client signed in")
                                reply(FTPReply.USER_LOGGED_IN, "Logged in")
                            } else {
                                reply(FTPReply.NOT_LOGGED_IN, "Invalid PIN")
                            }
                        }
                    }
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
                                if (next != null && next.exists() && next.isDirectory) {
                                    currentDir = next
                                    reply(FTPReply.FILE_ACTION_OK, "Changed directory")
                                } else reply(FTPReply.FILE_UNAVAILABLE, "Not found")
                            }
                            "CDUP" -> {
                                val parent = currentDir.parentFile
                                if (parent != null && parent.canonicalPath.startsWith(rootDir.canonicalPath)) {
                                    currentDir = parent.canonicalFile
                                }
                                reply(FTPReply.COMMAND_OK, "OK")
                            }
                            "PASV" -> {
                                runCatching { passiveServer?.close() }
                                val ps = ServerSocket(0)
                                passiveServer = ps
                                val p1 = ps.localPort / 256
                                val p2 = ps.localPort % 256
                                val activeIp = controlSocket.localAddress?.hostAddress
                                    ?.removePrefix("::ffff:")
                                    ?.takeIf { it.isNotBlank() && it != "0.0.0.0" && !it.startsWith("127.") && it.contains('.') }
                                    ?: hostIp
                                reply(FTPReply.ENTERING_PASSIVE_MODE, "Entering Passive Mode (${activeIp.replace('.', ',')},$p1,$p2)")
                            }
                            "EPSV" -> {
                                runCatching { passiveServer?.close() }
                                val ps = ServerSocket(0)
                                passiveServer = ps
                                reply(FTPReply.ENTERING_EPSV_MODE, "Entering Extended Passive Mode (|||${ps.localPort}|)")
                            }
                            "LIST", "NLST" -> {
                                val ps = passiveServer ?: run { reply(FTPReply.CANNOT_OPEN_DATA_CONNECTION, "Use PASV"); continue }
                                val listTarget = if (arg.isBlank() || arg.startsWith("-")) currentDir else resolveFtpPath(arg)
                                if (listTarget == null) {
                                    runCatching { ps.close() }; passiveServer = null
                                    reply(FTPReply.FILE_UNAVAILABLE, "Invalid path"); continue
                                }
                                reply(FTPReply.FILE_STATUS_OK, "Opening data channel")
                                runCatching {
                                    ps.soTimeout = 15_000
                                    ps.accept().use { data ->
                                        val out = PrintWriter(data.getOutputStream(), true)
                                        val sdf = SimpleDateFormat("MMM dd HH:mm", Locale.US)
                                        (listTarget.listFiles()?.toList() ?: emptyList())
                                            .filter { !it.name.startsWith(".") }
                                            .forEach { f ->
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
                                if (ps == null || target == null || !target.exists() || !target.isFile) {
                                    reply(FTPReply.FILE_UNAVAILABLE, "Unavailable"); continue
                                }
                                reply(FTPReply.FILE_STATUS_OK, "Sending ${target.name}")
                                runCatching {
                                    ps.soTimeout = 15_000
                                    ps.accept().use { data ->
                                        BufferedInputStream(FileInputStream(target)).use { it.copyTo(data.getOutputStream(), 65536) }
                                    }
                                    onActivity("FTP downloaded ${target.name}")
                                    reply(FTPReply.CLOSING_DATA_CONNECTION, "Done")
                                }.onFailure { reply(FTPReply.TRANSFER_ABORTED, "Failed") }
                                runCatching { ps.close() }; passiveServer = null
                            }
                            "STOR" -> {
                                if (!PcLinkLogic.isMutationAllowed(readOnly)) {
                                    reply(FTPReply.FILE_UNAVAILABLE, "Read-only mode enabled")
                                    continue
                                }
                                val ps = passiveServer ?: run { reply(FTPReply.CANNOT_OPEN_DATA_CONNECTION, "Use PASV"); continue }
                                val target = resolveFtpPath(arg)
                                if (target == null) {
                                    runCatching { ps.close() }; passiveServer = null
                                    reply(FTPReply.FILE_UNAVAILABLE, "Invalid destination path")
                                    continue
                                }
                                reply(FTPReply.FILE_STATUS_OK, "Receiving ${target.name}")
                                runCatching {
                                    ps.soTimeout = 15_000
                                    ps.accept().use { data ->
                                        target.parentFile?.mkdirs()
                                        BufferedOutputStream(FileOutputStream(target)).use { data.getInputStream().copyTo(it, 65536) }
                                    }
                                    context?.let { ctx ->
                                        MediaScannerConnection.scanFile(ctx, arrayOf(target.absolutePath), null, null)
                                    }
                                    onActivity("FTP uploaded ${target.name}")
                                    reply(FTPReply.CLOSING_DATA_CONNECTION, "Done")
                                }.onFailure { reply(FTPReply.TRANSFER_ABORTED, "Failed") }
                                runCatching { ps.close() }; passiveServer = null
                            }
                            "SIZE" -> {
                                val t = resolveFtpPath(arg)
                                if (t != null && t.exists() && t.isFile) reply(FTPReply.FILE_STATUS, t.length().toString())
                                else reply(FTPReply.FILE_UNAVAILABLE, "Not found")
                            }
                            "MKD", "XMKD" -> {
                                val t = resolveFtpPath(arg)
                                if (!PcLinkLogic.isMutationAllowed(readOnly) || t == null) {
                                    reply(FTPReply.FILE_UNAVAILABLE, "Read-only mode enabled or invalid path")
                                } else if (t.mkdirs()) {
                                    onActivity("FTP created folder")
                                    reply(FTPReply.PATHNAME_CREATED, "Created")
                                } else reply(FTPReply.FILE_UNAVAILABLE, "Failed")
                            }
                            "DELE" -> {
                                if (!PcLinkLogic.isMutationAllowed(readOnly)) {
                                    reply(FTPReply.FILE_UNAVAILABLE, "Read-only mode enabled")
                                } else {
                                    val t = resolveFtpPath(arg)
                                    if (t != null && t.exists() && t.isFile && t.delete()) {
                                        onActivity("FTP deleted ${t.name}")
                                        reply(FTPReply.FILE_ACTION_OK, "Deleted")
                                    } else reply(FTPReply.FILE_UNAVAILABLE, "Failed")
                                }
                            }
                            "RNFR" -> {
                                if (!PcLinkLogic.isMutationAllowed(readOnly)) {
                                    reply(FTPReply.FILE_UNAVAILABLE, "Read-only mode enabled")
                                } else {
                                    val t = resolveFtpPath(arg)
                                    if (t != null && t.exists() && t.canonicalPath != rootDir.canonicalPath) {
                                        renameFrom = t
                                        reply(FTPReply.FILE_ACTION_PENDING, "Ready for destination name")
                                    } else reply(FTPReply.FILE_UNAVAILABLE, "Not found")
                                }
                            }
                            "RNTO" -> {
                                val src = renameFrom
                                renameFrom = null
                                if (!PcLinkLogic.isMutationAllowed(readOnly) || src == null) {
                                    reply(FTPReply.FILE_UNAVAILABLE, "Cannot rename")
                                } else {
                                    val dst = resolveFtpPath(arg)
                                    if (dst != null && !dst.exists() && src.renameTo(dst)) {
                                        onActivity("FTP renamed ${src.name} to ${dst.name}")
                                        reply(FTPReply.FILE_ACTION_OK, "Renamed")
                                    } else reply(FTPReply.FILE_UNAVAILABLE, "Rename failed")
                                }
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
            val left = activeClients.decrementAndGet().coerceAtLeast(0)
            onClientsChanged(left)
        }
    }
}
