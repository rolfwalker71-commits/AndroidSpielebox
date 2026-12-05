package ch.rolfwalker.spielebox.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** Ein GitHub-Release mit installierbarer APK. */
data class Release(
    val name: String,
    val versionCode: Long,
    val apkUrl: String,
    val size: Long,
    val notes: String,
    val publishedAt: String?,
)

/** `Spielebox-<Version>-<versionCode>.apk`; nur Dateien nach diesem Muster zählen als Update. */
private val apkName = Regex("""Spielebox-[0-9.]+-(\d{10})\.apk""")

/** Antwort von `releases/latest`; null, wenn darin keine passende APK liegt. */
fun parseRelease(body: String): Release? {
    val o = Json.parseToJsonElement(body).jsonObject
    val tag = o["tag_name"]?.jsonPrimitive?.contentOrNull ?: return null
    for (asset in o["assets"]?.jsonArray.orEmpty().map { it.jsonObject }) {
        val match = asset["name"]?.jsonPrimitive?.contentOrNull?.let { apkName.matchEntire(it) } ?: continue
        return Release(
            name = o["name"]?.jsonPrimitive?.contentOrNull?.ifBlank { null } ?: tag,
            versionCode = match.groupValues[1].toLong(),
            apkUrl = asset["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: continue,
            size = asset["size"]?.jsonPrimitive?.longOrNull ?: 0,
            notes = o["body"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            publishedAt = o["published_at"]?.jsonPrimitive?.contentOrNull,
        )
    }
    return null
}
