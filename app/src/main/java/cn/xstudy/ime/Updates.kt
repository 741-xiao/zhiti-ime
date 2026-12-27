package cn.xstudy.ime

import android.os.Build
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class ReleaseInfo(
    val tag: String,
    val title: String,
    val notes: String,
    val pageUrl: String,
    val apkUrl: String?,
    val publishedAt: String?
)

object UpdateConfig {
    const val REPOSITORY = "741-xiao/zhiti-ime"
    const val AUTHOR = "smooth"
    const val PROJECT_NAME = "知题输入法"
}

object GithubUpdates {
    private fun tagNumber(tag: String): Int? =
        tag.trim().removePrefix("v").removePrefix("V").split('.').take(2)
            .mapNotNull(String::toIntOrNull).let { parts ->
                when {
                    parts.isEmpty() -> null
                    parts.size == 1 -> parts[0] * 100
                    else -> parts[0] * 100 + parts[1]
                }
            }

    fun isNewer(tag: String, current: String = BuildConfig.VERSION_NAME): Boolean {
        val remote = tagNumber(tag) ?: return false
        val local = tagNumber(current) ?: return false
        return remote > local
    }

    fun repositoryUrl(): String = UpdateConfig.REPOSITORY.takeIf(String::isNotBlank)
        ?.let { "https://github.com/$it" }.orEmpty()

    fun latest(): ReleaseInfo {
        val repo = UpdateConfig.REPOSITORY.trim().ifBlank { error("尚未配置 GitHub 仓库地址") }
        val connection = (URL("https://api.github.com/repos/$repo/releases/latest").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 8_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "${UpdateConfig.PROJECT_NAME}/${BuildConfig.VERSION_NAME}")
        }
        return try {
            val code = connection.responseCode
            if (code == 404) error("GitHub 还没有发布版本")
            if (code !in 200..299) error("GitHub 返回 HTTP $code")
            val root = JSONObject(connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
            val assets = root.optJSONArray("assets")
            var apk: String? = null
            if (assets != null) for (i in 0 until assets.length()) {
                val candidate = assets.optJSONObject(i)?.optString("browser_download_url").orEmpty()
                if (candidate.endsWith(".apk", ignoreCase = true)) { apk = candidate; break }
            }
            ReleaseInfo(
                tag = root.optString("tag_name"),
                title = root.optString("name").ifBlank { root.optString("tag_name") },
                notes = root.optString("body").ifBlank { "发布者没有填写更新说明" },
                pageUrl = root.optString("html_url"),
                apkUrl = apk,
                publishedAt = root.optString("published_at").takeIf(String::isNotBlank)
            )
        } finally {
            connection.disconnect()
        }
    }
}
