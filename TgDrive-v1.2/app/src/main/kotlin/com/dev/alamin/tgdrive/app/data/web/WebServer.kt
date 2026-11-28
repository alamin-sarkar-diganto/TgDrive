package com.dev.alamin.tgdrive.app.data.web

import com.dev.alamin.tgdrive.app.data.db.DriveFileEntity
import fi.iki.elonen.NanoHTTPD
import java.io.File
import java.net.NetworkInterface

/**
 * Optional local web access: a tiny HTTP server on the phone's Wi-Fi/LAN
 * that serves a file browser + download page for the user's own files.
 *
 * - Only starts when the Web access toggle in Settings is on.
 * - Every request must carry the access token shown in Settings
 *   (?token=...). Without it, the server answers 403.
 * - Files are served from the app's download cache; a file that is not
 *   cached yet is downloaded from Telegram first (through the repository),
 *   then served. Encrypted files are decrypted before serving.
 * - This is LAN-only by design: nothing is exposed to the internet, and
 *   the server stops when the toggle is switched off or the app is closed.
 */
class WebServer(
    private val port: Int = 8080,
    private val token: String,
    private val listFiles: suspend () -> List<DriveFileEntity>,
    private val downloadFile: suspend (DriveFileEntity) -> File
) : NanoHTTPD(port) {

    fun lanUrl(): String? {
        val ip = localIpAddress() ?: return null
        return "http://$ip:$port/?token=$token"
    }

    private fun localIpAddress(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val addresses = interfaces.nextElement().inetAddresses
                while (addresses.hasMoreElements()) {
                    val address = addresses.nextElement()
                    if (!address.isLoopbackAddress && address.hostAddress?.contains(':') == false) {
                        val host = address.hostAddress ?: continue
                        if (host.startsWith("192.168.") || host.startsWith("10.") ||
                            host.startsWith("172.")
                        ) return host
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    override fun serve(session: IHTTPSession): Response {
        val params = session.parms
        if (params["token"] != token) {
            return newFixedLengthResponse(
                Response.Status.FORBIDDEN, MIME_PLAINTEXT,
                "Forbidden: a valid access token is required."
            )
        }
        return try {
            when {
                session.uri == "/" || session.uri == "/index.html" -> serveList()
                session.uri == "/download" -> serveDownload(params["id"]?.toLongOrNull())
                else -> newFixedLengthResponse(
                    Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found."
                )
            }
        } catch (e: Exception) {
            newFixedLengthResponse(
                Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT,
                "Error: ${e.message}"
            )
        }
    }

    private fun serveList(): Response {
        val files = runBlockingList()
        val rows = files.joinToString("") { file ->
            val size = formatSize(file.size)
            val lock = if (file.encrypted) " (encrypted)" else ""
            "<tr><td>${escape(file.name)}</td><td>${escape(file.category)}</td>" +
                "<td>$size</td><td>v${file.version}$lock</td>" +
                "<td><a href=\"/download?id=${file.id}&token=$token\">Download</a></td></tr>"
        }
        val html = """
            <!DOCTYPE html><html><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>TGDrive</title>
            <style>body{font-family:sans-serif;margin:24px;color:#17211a}
            table{border-collapse:collapse;width:100%}
            td,th{border:1px solid #d3ded6;padding:8px;text-align:left}
            th{background:#cdeedb}</style></head>
            <body><h1>TGDrive</h1>
            <p>${files.size} files stored on Telegram.</p>
            <table><tr><th>Name</th><th>Category</th><th>Size</th><th>Version</th><th></th></tr>
            $rows</table></body></html>
        """.trimIndent()
        return newFixedLengthResponse(Response.Status.OK, MIME_HTML, html)
    }

    private fun serveDownload(id: Long?): Response {
        if (id == null) {
            return newFixedLengthResponse(
                Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Missing file id."
            )
        }
        val file = runBlockingList().firstOrNull { it.id == id }
            ?: return newFixedLengthResponse(
                Response.Status.NOT_FOUND, MIME_PLAINTEXT, "File not found."
            )
        val local = runBlockingDownload(file)
        val stream = local.inputStream()
        val response = newChunkedResponse(
            Response.Status.OK, "application/octet-stream", stream
        )
        response.addHeader(
            "Content-Disposition",
            "attachment; filename=\"${file.name}\""
        )
        return response
    }

    // NanoHTTPD serves on its own threads; the repository calls are suspend
    // functions, so they are bridged here with a short-lived runBlocking.
    private fun runBlockingList(): List<DriveFileEntity> =
        kotlinx.coroutines.runBlocking { listFiles() }

    private fun runBlockingDownload(file: DriveFileEntity): File =
        kotlinx.coroutines.runBlocking { downloadFile(file) }

    private fun formatSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
        bytes < 1024 * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
        else -> "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
    }

    private fun escape(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
