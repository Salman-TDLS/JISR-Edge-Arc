package com.jisrstudio.edgearc

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.Collections
import java.util.UUID

/** A saved folder keeps component IDs in selection order, even during an uninstall. */
internal data class Folder(val id: String, val name: String, val members: List<String>)

/** Starter groups are built from the launchable apps in this profile, never from launcher data. */
private enum class Starter(val id: String, val label: Int) {
    GOOGLE("@suggest:google", R.string.folder_google),
    BLOCKERS("@suggest:blockers", R.string.folder_blockers),
    SOCIAL("@suggest:social", R.string.folder_social);

    fun matches(pkg: String): Boolean = when (this) {
        GOOGLE -> pkg.startsWith("com.google.android.") || pkg == "com.android.chrome" ||
            pkg == "com.google.earth" || pkg == "com.google.ar.lens"
        BLOCKERS -> pkg in blockers
        SOCIAL -> pkg in social
    }

    companion object {
        private val blockers = setOf(
            "com.adguard.android", "com.adguard.android.contentblocker", "org.adaway",
            "org.adblockplus.adblockplussbrowser", "com.rocketshipapps.adblockfast",
            "com.betafish.adblocksbrowser", "kr.co.lylstudio.unicorn",
            "com.disconnect.samsungcontentblocker", "org.blokada.fem", "org.blokada.sex"
        )
        private val social = setOf(
            "com.instagram.android", "com.instagram.barcelona", "com.facebook.katana",
            "com.facebook.lite", "com.facebook.orca", "com.whatsapp", "com.whatsapp.w4b",
            "com.snapchat.android", "com.twitter.android", "com.zhiliaoapp.musically",
            "com.ss.android.ugc.trill", "com.linkedin.android", "org.telegram.messenger",
            "org.telegram.messenger.web", "org.thoughtcrime.securesms", "com.discord",
            "com.reddit.frontpage", "com.pinterest", "xyz.blueskyweb.app"
        )
    }
}

internal class FolderStore(disk: SharedPreferences, private val isApp: (String) -> Boolean) {
    private val saved = linkedMapOf<String, Folder>()
    private val dismissed = disk.getStringSet("dismissedFolders", emptySet()).orEmpty().toMutableSet()

    init {
        val raw = disk.all["folders"] as? String
        val rows = if (raw == null) null else runCatching { JSONArray(raw) }.getOrNull()
        if (rows != null) for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val id = row.optString("id")
            val name = row.optString("name").trim()
            if (!id.startsWith("@folder:") && Starter.entries.none { it.id == id }) continue
            val components = row.optJSONArray("members") ?: continue
            val members = (0 until components.length()).map { components.optString(it) }
                .filter(isApp).distinct()
            if (name.isNotEmpty() && members.isNotEmpty()) {
                saved[id] = Folder(id, name, Collections.unmodifiableList(members))
            }
        }
    }

    fun knows(id: String) = id in saved || suggested(id)

    fun suggested(id: String) =
        id !in saved && id !in dismissed && Starter.entries.any { it.id == id }

    fun members(id: String): List<String>? = saved[id]?.members

    fun save(id: String?, name: String, members: List<String>): String? {
        if (name.isBlank() || members.isEmpty() || !members.all(isApp)) return null
        if (id != null && !knows(id)) return null
        // Editing a suggestion freezes its membership without invalidating a pin.
        val key = id ?: "@folder:" + UUID.randomUUID()
        saved[key] = Folder(key, name.trim(), Collections.unmodifiableList(members.distinct()))
        return key
    }

    fun delete(id: String) {
        saved.remove(id)
        if (Starter.entries.any { it.id == id }) dismissed.add(id)
    }

    fun writeTo(edit: SharedPreferences.Editor) {
        val rows = JSONArray()
        for (folder in saved.values) {
            rows.put(JSONObject().put("id", folder.id).put("name", folder.name)
                .put("members", JSONArray(folder.members)))
        }
        edit.putString("folders", rows.toString()).putStringSet("dismissedFolders", dismissed.toSet())
    }

    fun visible(context: Context, apps: List<Entry>, pinned: Set<String>): List<Folder> {
        val folders = saved.values.toMutableList()
        for (group in Starter.entries) {
            if (!suggested(group.id)) continue
            val members = apps.filter { group.matches(it.id.substringBefore('/')) }.map { it.id }
            // Keep a pinned group reachable even if all of its apps are temporarily unavailable.
            if (members.isNotEmpty() || group.id in pinned) {
                folders.add(Folder(group.id, context.getString(group.label), members))
            }
        }
        return folders
    }
}
