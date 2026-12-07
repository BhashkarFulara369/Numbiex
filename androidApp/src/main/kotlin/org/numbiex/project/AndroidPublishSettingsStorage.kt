package org.numbiex.project

import android.content.Context
import org.numbiex.project.PublishSettings
import org.numbiex.project.PublishSettingsStorage

class AndroidPublishSettingsStorage(
    context: Context,
) : PublishSettingsStorage {
    private val preferences = context.getSharedPreferences("numbiex_publish", Context.MODE_PRIVATE)

    override fun load() =
        PublishSettings(
            projectUrl = preferences.getString("project_url", null)?.takeIf(String::isNotBlank) ?: BuildConfig.NUMBIEX_SUPABASE_URL,
            anonKey = preferences.getString("anon_key", null)?.takeIf(String::isNotBlank) ?: BuildConfig.NUMBIEX_SUPABASE_ANON_KEY,
            viewerUrl = preferences.getString("viewer_url", null)?.takeIf(String::isNotBlank) ?: BuildConfig.NUMBIEX_SHARE_VIEWER_URL,
            email = preferences.getString("email", "").orEmpty(),
        )

    override fun save(settings: PublishSettings) {
        preferences
            .edit()
            .putString("project_url", settings.projectUrl)
            .putString("anon_key", settings.anonKey)
            .putString("viewer_url", settings.viewerUrl)
            .putString("email", settings.email)
            .apply()
    }
}
