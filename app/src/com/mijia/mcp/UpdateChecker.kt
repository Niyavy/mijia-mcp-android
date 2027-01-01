package com.mijia.mcp

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import org.json.JSONObject

internal object UpdateChecker {
    const val REPO_URL = "https://github.com/Niyavy/mijia-mcp-android"
    private const val API_URL = "https://api.github.com/repos/Niyavy/mijia-mcp-android/releases/latest"

    data class Release(
        val tag: String,
        val version: String,
        val apkUrl: String,
        val pageUrl: String,
        val notes: String,
        val publishedAt: String
    )

    fun fetchLatest(): Release {
        val headers = mapOf(
            "Accept" to "application/vnd.github+json",
            "User-Agent" to "mijia-mcp-android"
        )
        val json = JSONObject(Net.request("GET", API_URL, null, headers, 12000, null))
        val assets = json.optJSONArray("assets")
        var apkUrl = ""
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                if (asset.optString("name").endsWith(".apk", ignoreCase = true)) {
                    apkUrl = asset.optString("browser_download_url")
                    break
                }
            }
        }
        val tag = json.optString("tag_name")
        return Release(
            tag = tag,
            version = tag.removePrefix("v").removePrefix("V"),
            apkUrl = apkUrl,
            pageUrl = json.optString("html_url").ifBlank { "$REPO_URL/releases/latest" },
            notes = json.optString("body").trim().replace("\r", ""),
            publishedAt = json.optString("published_at").take(10)
        )
    }

    fun isNewer(remote: String, current: String): Boolean {
        val r = remote.split('.').mapNotNull { it.toIntOrNull() }
        val c = current.split('.').mapNotNull { it.toIntOrNull() }
        for (i in 0 until maxOf(r.size, c.size)) {
            val a = r.getOrElse(i) { 0 }
            val b = c.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    fun openUrl(context: Context, url: String) {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    fun downloadApk(context: Context, apkUrl: String, tag: String): Long {
        if (apkUrl.isBlank()) throw IllegalStateException("该 release 未附带 APK 安装包")
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val request = DownloadManager.Request(Uri.parse(apkUrl)).apply {
            setTitle("米家 MCP $tag")
            setDescription("正在下载米家 MCP 更新安装包")
            setMimeType("application/vnd.android.package-archive")
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "mijia-mcp-$tag.apk")
            setAllowedOverMetered(true)
            setAllowedOverRoaming(true)
        }
        return manager.enqueue(request)
    }
}
