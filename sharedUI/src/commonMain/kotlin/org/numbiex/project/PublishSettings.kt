package org.numbiex.project

/** Intentionally excludes passwords and session tokens. */
data class PublishSettings(
    val projectUrl: String = "",
    val anonKey: String = "",
    val viewerUrl: String = "",
    val email: String = "",
)

interface PublishSettingsStorage {
    fun load(): PublishSettings

    fun save(settings: PublishSettings)
}

class MemoryPublishSettingsStorage : PublishSettingsStorage {
    private var value = PublishSettings()

    override fun load() = value

    override fun save(settings: PublishSettings) {
        value = settings
    }
}
