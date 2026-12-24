package dev.glidecue

import java.net.URL
import javax.net.ssl.HttpsURLConnection
import org.json.JSONArray

internal const val releaseTag = "v0.12.0-rc.40"
internal const val releasePage = "https://github.com/sivasaiboggu/SkyGlide/releases"
private val pattern = Regex("""v(0|[1-9][0-9]{0,4})\.(0|[1-9][0-9]{0,4})\.(0|[1-9][0-9]{0,4})(?:-rc\.([1-9][0-9]{0,5}))?""")

internal fun newerVersion(tag: String, installed: String): Boolean {
    val a = pattern.matchEntire(tag)?.groupValues ?: return false
    val b = pattern.matchEntire(installed)?.groupValues ?: return false
    for (i in 1..4) {
        if (a[i] != b[i]) return (a[i].toIntOrNull() ?: Int.MAX_VALUE) > (b[i].toIntOrNull() ?: Int.MAX_VALUE)
    }
    return false
}

internal fun apkDownload(tag: String): String? =
    if (pattern.matches(tag)) "$releasePage/download/$tag/SkyGlide-rc.apk" else null

internal fun checkRelease(): String {
    val connection = URL("https://api.github.com/repos/sivasaiboggu/SkyGlide/releases?per_page=15").openConnection() as HttpsURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 8000
        connection.readTimeout = 8000
        connection.setRequestProperty("User-Agent", "SkyGlide-Android")
        check(connection.responseCode == 200)
        val data = connection.inputStream.bufferedReader().use { reader ->
            val out = StringBuilder()
            val buf = CharArray(8192)
            while (true) {
                val n = reader.read(buf)
                if (n < 0) break
                check(out.length + n <= 2_000_000)
                out.append(buf, 0, n)
            }
            JSONArray(out.toString())
        }
        check(data.length() > 0)
        var best = releaseTag
        for (i in 0 until data.length()) {
            val item = data.getJSONObject(i)
            val tag = item.getString("tag_name")
            if (item.optBoolean("draft") || !newerVersion(tag, best)) continue
            val assets = item.getJSONArray("assets")
            if ((0 until assets.length()).any {
                val a = assets.getJSONObject(it)
                a.optString("state") == "uploaded" && a.optString("name") == "SkyGlide-rc.apk" &&
                    a.optString("browser_download_url") == apkDownload(tag) && a.optLong("size") > 0
            }) best = tag
        }
        return best
    } finally { connection.disconnect() }
}
