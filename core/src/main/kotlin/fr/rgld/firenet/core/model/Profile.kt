package fr.rgld.firenet.core.model

/** What the website knows about the owner of the account. */
data class Profile(
    val language: String,
    /** ISO code, or empty. */
    val country: String,
    /** The owner does not want to share the personal data that follows. */
    val anonymous: Boolean,
    val firstName: String,
    val lastName: String,
    val street: String,
    val streetNumber: String,
    val zip: String,
    val city: String,
    val phone: String,
) {
    /** What to send: like the website, nothing personal when the owner does not want to share it. */
    fun toSend(): Profile = if (anonymous) {
        copy(firstName = "", lastName = "", street = "", streetNumber = "", zip = "", city = "", phone = "")
    } else {
        copy(
            firstName = firstName.trim(), lastName = lastName.trim(), street = street.trim(), streetNumber = streetNumber.trim(),
            zip = zip.trim(), city = city.trim(), phone = phone.trim(),
        )
    }

    /** Names of the fields that differ, without what they hold. */
    fun differences(other: Profile): List<String> = listOf(
        "language" to Profile::language, "country" to Profile::country, "anonymous" to Profile::anonymous,
        "firstName" to Profile::firstName, "lastName" to Profile::lastName, "street" to Profile::street,
        "streetNumber" to Profile::streetNumber, "zip" to Profile::zip, "city" to Profile::city, "phone" to Profile::phone,
    ).filter { (_, field) -> field(this) != field(other) }.map { it.first }

    override fun toString() = "Profile(***)"
}

/** A profile and the choices offered by the website. */
data class ProfileForm(
    val profile: Profile,
    /** Name of each language by its code. */
    val languages: Map<String, String>,
    val countries: List<String>,
)
