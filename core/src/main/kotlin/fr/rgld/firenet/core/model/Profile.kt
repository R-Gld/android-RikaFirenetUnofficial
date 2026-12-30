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
    override fun toString() = "Profile(***)"
}

/** A profile and the choices offered by the website. */
data class ProfileForm(
    val profile: Profile,
    /** Name of each language by its code. */
    val languages: Map<String, String>,
    val countries: List<String>,
)
