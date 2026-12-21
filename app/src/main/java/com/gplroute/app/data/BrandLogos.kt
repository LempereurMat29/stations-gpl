package com.gplroute.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Logos des enseignes : identifiant Wikidata de l'enseigne (tag OSM brand:wikidata)
 * -> image « logo » (P154) sur Wikimedia Commons, réduite en PNG et gardée en cache.
 */
class BrandLogos(context: Context) {
    private val dir = File(context.cacheDir, "logos").apply { mkdirs() }
    private val prefs = context.getSharedPreferences("brand_logos", Context.MODE_PRIVATE)

    suspend fun load(qid: String): Bitmap? = withContext(Dispatchers.IO) {
        val file = File(dir, "$qid.png")
        if (file.exists()) return@withContext BitmapFactory.decodeFile(file.path)
        // Enseigne sans logo connue : on ne redemande pas avant 30 jours.
        val miss = prefs.getLong(qid, 0L)
        if (miss > 0 && System.currentTimeMillis() - miss < 30L * 24 * 3600 * 1000) return@withContext null
        runCatching {
            val name = logoFile(qid) ?: error("pas de logo")
            val url = "https://commons.wikimedia.org/wiki/Special:FilePath/" +
                URLEncoder.encode(name.replace(' ', '_'), "UTF-8").replace("+", "%20") + "?width=128"
            val bytes = fetch(url)
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: error("image illisible")
            file.writeBytes(bytes)
            bmp
        }.getOrElse {
            prefs.edit().putLong(qid, System.currentTimeMillis()).apply()
            null
        }
    }

    private fun logoFile(qid: String): String? {
        val json = JSONObject(String(fetch("https://www.wikidata.org/wiki/Special:EntityData/$qid.json")))
        val claims = json.getJSONObject("entities").optJSONObject(qid)?.optJSONObject("claims") ?: return null
        val list = claims.optJSONArray("P154") ?: return null
        val all = (0 until list.length()).map { list.getJSONObject(it) }.filter { it.optString("rank") != "deprecated" }
        val best = all.firstOrNull { it.optString("rank") == "preferred" } ?: all.firstOrNull() ?: return null
        return best.optJSONObject("mainsnak")?.optJSONObject("datavalue")?.optString("value")?.takeIf { it.isNotBlank() }
    }

    private fun fetch(url: String): ByteArray {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000; conn.readTimeout = 15_000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "StationsGPL-Android/1.0 (usage personnel)")
            if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
            return conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }
}
