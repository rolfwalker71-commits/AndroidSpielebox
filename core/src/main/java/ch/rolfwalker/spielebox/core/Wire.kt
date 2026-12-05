package ch.rolfwalker.spielebox.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/*
 * Spielnachrichten zwischen zwei Geräten (Format siehe docs/ONLINE.md, gleich wie in der iOS-App):
 * JSON-Objekte mit dem Feld «m». Unbekannte Felder und unbekannte «m» werden ignoriert.
 */

/** Baut eine Spielnachricht `{"m":type,…}`. */
fun wireMessage(type: String, fields: JsonObjectBuilder.() -> Unit = {}): JsonObject = buildJsonObject {
    put("m", type)
    fields()
}

/** JSON-Objekt aus einem Text, oder null. */
fun parseWire(text: String): JsonObject? = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull()

private fun JsonObject.primitive(key: String): JsonPrimitive? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }

fun JsonObject.str(key: String): String? = primitive(key)?.takeIf { it.isString }?.content

fun JsonObject.double(key: String): Double? = primitive(key)?.takeIf { !it.isString }?.content?.toDoubleOrNull()

fun JsonObject.int(key: String): Int? {
    val d = double(key) ?: return null
    return if (d % 1.0 == 0.0 && d >= Int.MIN_VALUE && d <= Int.MAX_VALUE) d.toInt() else null
}

fun JsonObject.bool(key: String): Boolean? = primitive(key)?.takeIf { !it.isString }?.content?.toBooleanStrictOrNull()

fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

fun JsonObject.array(key: String): JsonArray? = this[key] as? JsonArray

/** Liste ganzer Zahlen, oder null, wenn das Feld fehlt oder etwas anderes enthält. */
fun JsonObject.intList(key: String): List<Int>? {
    val a = array(key) ?: return null
    return a.map { (it as? JsonPrimitive)?.content?.toIntOrNull() ?: return null }
}
