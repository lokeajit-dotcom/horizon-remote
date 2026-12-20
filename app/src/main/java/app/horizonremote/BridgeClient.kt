package app.horizonremote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** The bridge answered, but with an error status (as opposed to being unreachable). */
class ApiException(message: String) : Exception(message)

/**
 * Minimal HTTP client for the xgimi-bridge API (plain HTTP on the LAN, default port 8080).
 * Network failures surface as [IOException]; HTTP error statuses as [ApiException].
 */
class BridgeClient(@Volatile var host: String, @Volatile var port: Int = 8080) {

    suspend fun call(
        method: String,
        path: String,
        body: JSONObject? = null,
        timeoutMs: Int = 3000,
    ): String = withContext(Dispatchers.IO) {
        val conn = URL("http://$host:$port$path").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.useCaches = false
            if (body != null) {
                val bytes = body.toString().toByteArray(Charsets.UTF_8)
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.setFixedLengthStreamingMode(bytes.size)
                conn.outputStream.use { it.write(bytes) }
            } else if (method == "POST" || method == "PUT") {
                conn.doOutput = true
                conn.setFixedLengthStreamingMode(0)
                conn.outputStream.close()
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val msg = try {
                    JSONObject(text).optString("error", "")
                } catch (e: Exception) {
                    ""
                }
                throw ApiException(if (msg.isNotEmpty()) msg else "HTTP $code")
            }
            text
        } finally {
            conn.disconnect()
        }
    }

    suspend fun get(path: String, timeoutMs: Int = 3000): String = call("GET", path, null, timeoutMs)

    suspend fun post(path: String, body: JSONObject? = null, timeoutMs: Int = 3000): String =
        call("POST", path, body, timeoutMs)
}
