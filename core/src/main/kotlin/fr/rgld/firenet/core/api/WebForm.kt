package fr.rgld.firenet.core.api

import org.jsoup.nodes.Element

/**
 * What a browser would send for this form if nothing was touched. Sending all of it back with a change keeps the fields
 * this app knows nothing about.
 */
internal fun formFields(form: Element): Map<String, String> = buildMap {
    for (field in form.select("input[name], select[name], textarea[name]")) {
        if (field.hasAttr("disabled")) continue
        val value = when (field.normalName()) {
            "select" -> when {
                // The script of the page selects this one, which is not marked in the options.
                field.hasAttr("storedvalue") -> field.attr("storedvalue")
                else -> (field.selectFirst("option[selected]") ?: field.selectFirst("option"))?.`val`() ?: continue
            }
            "textarea" -> field.wholeText()
            else -> when (field.attr("type").lowercase()) {
                "submit", "button", "image", "reset", "file" -> continue
                "checkbox", "radio" -> if (field.hasAttr("checked")) field.attr("value").ifEmpty { "on" } else continue
                else -> field.attr("value")
            }
        }
        put(field.attr("name"), value)
    }
}
