package com.pokeidle.deck.automation
import android.content.Context
import com.pokeidle.deck.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
class RemoteScriptRepository(private val ctx: Context) {
    private val manifestUrl = "https://example.com/pokeidle-deck/manifest.json"
    private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build()
    private val dir = File(ctx.filesDir, "scripts").apply { mkdirs() }
    private val manifestFile = File(dir, "manifest.json")
    suspend fun refreshIfNewer(): ScriptUpdateStatus = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(manifestUrl).get().build()
            val body = http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext ScriptUpdateStatus.Failed("HTTP ${resp.code}")
                resp.body?.string() ?: return@withContext ScriptUpdateStatus.Failed("empty manifest")
            }
            val remote = JSONObject(body)
            val remoteVersion = remote.optString("version", "0")
            if (localVersion() == remoteVersion) return@withContext ScriptUpdateStatus.UpToDate(remoteVersion)
            val scripts = remote.optJSONObject("scripts") ?: JSONObject()
            val keys = scripts.keys()
            while (keys.hasNext()) {
                val name = keys.next()
                val meta = scripts.getJSONObject(name)
                val ok = downloadVerified(meta.getString("url"), meta.getString("sha256").lowercase(), name)
                if (!ok) return@withContext ScriptUpdateStatus.Failed("hash mismatch: $name")
            }
            manifestFile.writeText(body)
            ScriptUpdateStatus.Updated(remoteVersion)
        } catch (e: Exception) { ScriptUpdateStatus.Failed(e.message ?: e.javaClass.simpleName) }
    }
    private fun localVersion(): String? = try { if (manifestFile.exists()) JSONObject(manifestFile.readText()).optString("version") else null } catch (_: Exception) { null }
    private fun downloadVerified(url: String, expectedSha256: String, targetName: String): Boolean {
        val req = Request.Builder().url(url).get().build()
        val bytes = http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return false
            resp.body?.bytes() ?: return false
        }
        val actual = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        if (actual != expectedSha256) return false
        File(dir, targetName).writeBytes(bytes)
        return true
    }
    fun read(name: String): String {
        val remote = File(dir, name)
        if (remote.exists() && remote.length() > 0) return try { remote.readText() } catch (_: Exception) { bundled(name) }
        return bundled(name)
    }
    private fun bundled(name: String): String {
        val resId = when (name) { "vote.js" -> R.raw.vote; "restock.js" -> R.raw.restock; "ultra.css" -> R.raw.ultra; else -> return "" }
        return ctx.resources.openRawResource(resId).bufferedReader().use { it.readText() }
    }
}
