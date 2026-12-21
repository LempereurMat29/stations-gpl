package com.gplroute.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class UpdateInfo(val version: String, val downloadUrl: String)

/** Regarde dans les Releases GitHub s'il existe une version plus récente de l'appli. */
object UpdateChecker {
    /** Dépôt (public) où le build publie les APK. */
    const val REPO = "LempereurMat29/stations-gpl"

    /** Numéro de build d'un tag « v1.0.21 » -> 21. */
    fun buildNumber(tag: String): Int? = tag.trim().substringAfterLast('.').toIntOrNull()

    suspend fun check(currentBuild: Int): UpdateInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val rel = JSONObject(Api.get("https://api.github.com/repos/$REPO/releases/latest"))
            val tag = rel.getString("tag_name")
            val build = buildNumber(tag) ?: return@runCatching null
            if (build <= currentBuild) return@runCatching null
            val assets = rel.optJSONArray("assets")
            val apk = (0 until (assets?.length() ?: 0)).map { assets!!.getJSONObject(it) }
                .firstOrNull { it.optString("name").endsWith(".apk") }
            UpdateInfo(tag.removePrefix("v"), apk?.optString("browser_download_url") ?: rel.getString("html_url"))
        }.getOrNull()
    }
}
