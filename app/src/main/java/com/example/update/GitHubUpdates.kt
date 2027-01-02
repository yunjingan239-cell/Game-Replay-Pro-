package com.example.update

import com.squareup.moshi.JsonReader
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

private const val RELEASES = "https://github.com/yunjingan/Game-Replay-Pro-/releases"
// The numeric repository ID stays the same when the owner renames their account.
private const val API_LATEST = "https://api.github.com/repositories/1416526830/releases/latest"
private val releasePage = Regex("""https://github\.com/[a-zA-Z0-9-]+/[a-zA-Z0-9._-]+/releases""")
private const val MAX_APK_SIZE = 256L * 1024 * 1024
private val versionTag = Regex("""(?:GameReplayPro-?)?v?(\d+\.\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)

internal class UpdateError(message: String) : IOException(message)

internal data class Release(
    val version: String,
    val url: String,
    val notes: String = "",
    val size: Long? = null,
    val digest: String? = null
)

// Compare numeric components, including early two-part tags such as GameReplayProv1.5.
internal fun newerVersion(tag: String, installed: String): String? {
    fun parse(value: String) = versionTag.matchEntire(value)?.groupValues?.get(1)
        ?: throw UpdateError("无法识别版本号，请稍后重试")
    fun components(value: String) = value.split('.').map {
        it.toIntOrNull() ?: throw UpdateError("版本号格式错误")
    }
    val version = parse(tag)
    val remote = components(version)
    val local = components(parse(installed))
    for (i in 0..2) {
        val a = remote.getOrElse(i) { 0 }
        val b = local.getOrElse(i) { 0 }
        if (a != b) return version.takeIf { a > b }
    }
    return null
}

private fun apkName(version: String) = "Game-Replay-Pro-$version-optimized.apk"

internal fun parseRelease(json: String, installed: String): Release? {
    val data = JsonReader.of(Buffer().writeUtf8(json)).readJsonValue() as? Map<*, *>
        ?: throw UpdateError("无法读取发布信息")
    if (data["draft"] != false || data["prerelease"] != false) throw UpdateError("未找到正式版本")
    val tag = data["tag_name"] as? String ?: throw UpdateError("未找到版本号")
    val version = newerVersion(tag, installed) ?: return null
    val assets = (data["assets"] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>()
        .filter { it["state"] == "uploaded" && (it["name"] as? String)?.endsWith(".apk", true) == true }
    val apk = assets.find { it["name"] == apkName(version) } ?: assets.singleOrNull()
        ?: throw UpdateError("新版安装包尚未就绪，请稍后重试")
    val name = apk["name"] as String
    // Use the canonical release path supplied by the fixed repository-ID endpoint.
    val page = (data["html_url"] as? String)?.removeSuffix("/tag/$tag") ?: RELEASES
    if (!releasePage.matches(page)) throw UpdateError("无法确认最新发布地址")
    val url = "$page/download/$tag/$name"
    if (!name.matches(Regex("""[a-zA-Z0-9._-]+""")) || apk["browser_download_url"] != url) {
        throw UpdateError("安装包来源不匹配")
    }
    val size = (apk["size"] as? Number)?.toLong()
    if (size == null || size !in 1..MAX_APK_SIZE) throw UpdateError("安装包大小异常")
    val digest = apk["digest"] as? String
    if (digest != null && !digest.matches(Regex("sha256:[a-fA-F0-9]{64}"))) {
        throw UpdateError("安装包校验信息无效")
    }
    return Release(version, url, (data["body"] as? String).orEmpty().trim().take(2000), size, digest)
}

// The public API has a per-IP quota. GitHub also redirects /latest to the stable tag.
internal fun fromLatestRedirect(location: String, installed: String, page: String = RELEASES): Release? {
    val prefix = "$page/tag/"
    if (!location.startsWith(prefix)) throw UpdateError("无法确认最新发布地址")
    val tag = location.removePrefix(prefix)
    val version = newerVersion(tag, installed) ?: return null
    return Release(version, "$page/download/$tag/" + apkName(version))
}

internal class GitHubUpdates(builder: OkHttpClient.Builder = OkHttpClient.Builder()) {
    private val client by lazy {
        builder
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(false)
            .build()
    }

    // Read the response on OkHttp's worker thread. Cancellation closes even a stalled stream.
    private suspend fun <T> get(url: String, read: (Response) -> T): T =
        suspendCancellableCoroutine { continuation ->
            val request = Request.Builder().url(url)
                .header("User-Agent", "Game-Replay-Pro-Android")
                .header("Cache-Control", "no-cache")
                .build()
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

                override fun onResponse(call: Call, response: Response) {
                    if (continuation.isActive) continuation.resumeWith(runCatching { response.use(read) })
                    else response.close()
                }
            })
        }

    suspend fun check(installed: String): Release? {
        try {
            return get(API_LATEST) { response ->
                if (!response.isSuccessful) throw IOException("HTTP " + response.code)
                val source = response.body!!.source()
                if (source.request(1024L * 1024)) throw UpdateError("发布信息过大")
                parseRelease(source.readUtf8(), installed)
            }
        } catch (e: UpdateError) {
            throw e
        } catch (_: IOException) {
            var page = RELEASES
            repeat(3) {
                val location = get("$page/latest") { response ->
                    if (!response.isRedirect) throw UpdateError("暂时无法获取最新版本，请稍后重试")
                    response.header("Location")?.let { response.request.url.resolve(it)?.toString() }
                        ?: throw UpdateError("无法确认最新发布地址")
                }
                val moved = location.removeSuffix("/latest")
                if (location.endsWith("/latest") && releasePage.matches(moved)) page = moved
                else return fromLatestRedirect(location, installed, page)
            }
            throw UpdateError("发布页跳转次数过多")
        }
    }

    suspend fun download(release: Release, destination: File, progress: (Int) -> Unit) {
        var url = release.url
        repeat(4) {
            val redirect = get(url) { response ->
                if (response.isRedirect) {
                    val next = response.header("Location")?.let { response.request.url.resolve(it) }
                    if (next == null || !next.isHttps || next.port != 443 ||
                        next.host !in setOf("release-assets.githubusercontent.com", "objects.githubusercontent.com")
                    ) throw UpdateError("安装包下载地址无效")
                    return@get next
                }
                if (response.code != 200) throw UpdateError("安装包下载失败，请稍后重试")
                val body = response.body!!
                val length = body.contentLength().takeIf { it >= 0 }
                if (release.size != null && length != null && length != release.size) {
                    throw UpdateError("安装包大小不匹配，请重新检查")
                }
                val total = release.size ?: length
                if (total != null && total !in 1..MAX_APK_SIZE) throw UpdateError("安装包大小异常")
                val hash = MessageDigest.getInstance("SHA-256")
                var bytes = 0L
                var lastPercent = -1
                val buffer = ByteArray(64 * 1024)
                val stream = body.byteStream()
                destination.outputStream().buffered().use { output ->
                    while (true) {
                        val count = stream.read(buffer)
                        if (count < 0) break
                        bytes += count
                        if (bytes > (total ?: MAX_APK_SIZE)) throw UpdateError("安装包大小异常")
                        output.write(buffer, 0, count)
                        hash.update(buffer, 0, count)
                        if (total != null) {
                            val percent = (bytes * 100 / total).toInt()
                            if (percent != lastPercent) progress(percent)
                            lastPercent = percent
                        }
                    }
                }
                if (bytes == 0L || (total != null && bytes != total)) throw UpdateError("安装包未下载完整")
                if (release.digest != null) {
                    val digest = hash.digest().joinToString("") { "%02x".format(it) }
                    if (!release.digest.equals("sha256:$digest", true)) throw UpdateError("安装包校验失败，请重新下载")
                }
                null
            } ?: return
            url = redirect.toString()
        }
        throw UpdateError("下载跳转次数过多")
    }
}
