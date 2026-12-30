package fr.rgld.firenet.core.model

import kotlin.math.roundToInt
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/** [problems] names the fields that were missing or unusable. */
internal class ParsedStatus(val data: StoveData, val problems: List<String>, val redacted: String)

/**
 * Reads a status field by field, so that one the website drops or changes does not hide all the others.
 * Only fails without the few values that tell how the stove is doing.
 */
internal fun parseStatus(body: String): ParsedStatus {
    val root = json.parseToJsonElement(body) as? JsonObject ?: throw SerializationException("Not a JSON object")
    val problems = mutableListOf<String>()

    fun <T> read(section: String, serializer: KSerializer<T>): T {
        val source = root[section] as? JsonObject ?: JsonObject(emptyMap())
        return json.decodeFromJsonElement(serializer, repaired(source, serializer.descriptor) { problems += "$section.$it" })
    }

    val controls = try {
        read("controls", StoveControls.serializer())
    } catch (e: SerializationException) {
        // Sending needs every setting: the stove can still be watched, not controlled.
        problems += "controls unusable"
        null
    }
    fun text(name: String) = (root[name] as? JsonPrimitive)?.contentOrNull
    val data = StoveData(
        name = text("name").orEmpty(),
        stoveID = text("stoveID").orEmpty(),
        lastSeenMinutes = text("lastSeenMinutes")?.wholeNumber() ?: throw SerializationException("lastSeenMinutes missing"),
        lastConfirmedRevision = text("lastConfirmedRevision")?.wholeNumber() ?: 0,
        controls = controls,
        sensors = read("sensors", StoveSensors.serializer()),
        stoveFeatures = read("stoveFeatures", StoveFeatures.serializer()),
        stoveType = text("stoveType"),
        oem = text("oem"),
    )
    return ParsedStatus(data, problems, redact(root).toString())
}

/** Setting names and values, exactly as the API expects them. */
internal fun StoveControls.fields(): Map<String, String> =
    (json.encodeToJsonElement(StoveControls.serializer(), this) as JsonObject).mapValues { it.value.jsonPrimitive.content }

/** Accepts "21", "21.0" and "21,4". */
fun String.wholeNumber(): Int? =
    replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it in -2e9..2e9 }?.roundToInt()

@OptIn(ExperimentalSerializationApi::class)
private fun repaired(source: JsonObject, descriptor: SerialDescriptor, onProblem: (String) -> Unit): JsonObject {
    val result = mutableMapOf<String, JsonElement>()
    for (index in 0 until descriptor.elementsCount) {
        val name = descriptor.getElementName(index)
        val text = (source[name] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
        val value = when (descriptor.getElementDescriptor(index).kind) {
            PrimitiveKind.INT -> text?.wholeNumber()?.let(::JsonPrimitive)
            PrimitiveKind.BOOLEAN -> when (text?.lowercase()) {
                "true", "1" -> JsonPrimitive(true)
                "false", "0" -> JsonPrimitive(false)
                else -> null
            }
            else -> text?.let(::JsonPrimitive)
        }
        if (value != null) result[name] = value else onProblem(name)
    }
    return JsonObject(result)
}

private val PRIVATE = setOf("name", "stoveID", "parameterFabricationNumber")

private fun redact(source: JsonObject): JsonObject = JsonObject(
    source.mapValues { (name, value) ->
        if (name in PRIVATE) JsonPrimitive("***") else if (value is JsonObject) redact(value) else value
    },
)

private val json = Json { ignoreUnknownKeys = true; isLenient = true }
