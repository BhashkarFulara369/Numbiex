package org.numbiex.project

import java.util.prefs.Preferences

class DesktopPublishSettingsStorage : PublishSettingsStorage {
    private val preferences = Preferences.userRoot().node("org/numbiex/publish")

    override fun load() =
        PublishSettings(
            projectUrl = preferences.get("project_url", System.getenv("NUMBIEX_SUPABASE_URL").orEmpty()),
            anonKey = preferences.get("anon_key", System.getenv("NUMBIEX_SUPABASE_ANON_KEY").orEmpty()),
            viewerUrl = preferences.get("viewer_url", System.getenv("NUMBIEX_SHARE_VIEWER_URL").orEmpty()),
            email = preferences.get("email", ""),
        )

    override fun save(settings: PublishSettings) {
        preferences.put("project_url", settings.projectUrl)
        preferences.put("anon_key", settings.anonKey)
        preferences.put("viewer_url", settings.viewerUrl)
        preferences.put("email", settings.email)
    }
}
