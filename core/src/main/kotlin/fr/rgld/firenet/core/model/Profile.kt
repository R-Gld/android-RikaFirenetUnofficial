package fr.rgld.firenet.core.model

/** What the website knows about the owner of the account. */
data class Profile(
    val language: String,
    /** ISO code, or empty. */
    val country: String,
    val firstName: String,
    val lastName: String,
    val street: String,
    val streetNumber: String,
    val zip: String,
    val city: String,
    val phone: String,
) {
    fun trimmed() = copy(
        firstName = firstName.trim(), lastName = lastName.trim(), street = street.trim(), streetNumber = streetNumber.trim(),
        zip = zip.trim(), city = city.trim(), phone = phone.trim(),
    )

    fun withoutPersonalData() =
        copy(firstName = "", lastName = "", street = "", streetNumber = "", zip = "", city = "", phone = "")

    /** Names of the fields that differ, without what they hold. */
    fun differences(other: Profile): List<String> = listOf(
        "language" to Profile::language, "country" to Profile::country,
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
