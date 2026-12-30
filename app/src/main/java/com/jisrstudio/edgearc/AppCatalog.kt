package com.jisrstudio.edgearc

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import java.text.Collator
import java.util.Collections
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Use the caller's current user and the single MAIN/LAUNCHER query in the manifest. */
@Suppress("DEPRECATION")
internal fun Context.launchableActivities(onlyPackage: String? = null): List<ResolveInfo> {
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    if (onlyPackage != null) intent.setPackage(onlyPackage)
    val results = if (Build.VERSION.SDK_INT >= 33) {
        packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
    } else {
        packageManager.queryIntentActivities(intent, 0)
    }
    return results.filter { result ->
        val info = result.activityInfo ?: return@filter false
        val app = info.applicationInfo ?: return@filter false
        !result.isCrossProfileIntentForwarderActivity && info.packageName != packageName &&
            info.exported && info.enabled && app.enabled &&
            app.flags and ApplicationInfo.FLAG_SUSPENDED == 0 &&
            app.flags and ApplicationInfo.FLAG_INSTALLED != 0 &&
            (info.permission == null || checkSelfPermission(info.permission) == PackageManager.PERMISSION_GRANTED)
    }
}

internal class AppCatalog(private val app: Context) {
    private val res get() = app.resources
    private val iconSize get() = (44f * res.displayMetrics.density).roundToInt().coerceIn(44, 160)

    // The following cache metadata belongs exclusively to the single scan worker.
    // Actual pixels are shared with the published snapshot, not retained a second time.
    private data class IconKey(val path: String?, val resource: Int, val size: Int)
    private var lastKeys = emptyMap<String, IconKey>()
    private var lastConfig = ""
    private var snapshot: List<Entry> = emptyList()

    private fun raster(side: Int, draw: (Canvas) -> Unit): BitmapDrawable {
        val pixels = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        pixels.density = res.displayMetrics.densityDpi
        draw(Canvas(pixels))
        return BitmapDrawable(res, pixels)
    }

    private fun loadIcon(result: ResolveInfo, side: Int): BitmapDrawable {
        val pm = app.packageManager
        fun draw(icon: Drawable) = raster(side) { canvas ->
            icon.setBounds(0, 0, side, side)
            icon.draw(canvas)
        }
        return try { draw(result.loadIcon(pm)) } catch (_: RuntimeException) { draw(pm.defaultActivityIcon) }
    }

    fun scan(dirty: Set<String>): List<Entry> {
        val active = app.launchableActivities().associateBy {
            ComponentName(it.activityInfo.packageName, it.activityInfo.name).flattenToString()
        }
        // Budget roughly 16 MiB for installed app artwork, even on high density devices.
        val side = minOf(iconSize, sqrt(4_194_304.0 / active.size.coerceAtLeast(1)).toInt().coerceAtLeast(36))
        val previous = snapshot.associateBy { it.id }
        val config = res.configuration
        val locale = config.locales[0] ?: java.util.Locale.getDefault()
        val signature = "${config.locales}:${config.densityDpi}:${config.uiMode and Configuration.UI_MODE_NIGHT_MASK}"
        val keys = HashMap<String, IconKey>()
        val entries = active.map { (id, result) ->
            val info = result.activityInfo
            val pkg = info.packageName
            val key = IconKey(info.applicationInfo.sourceDir, result.iconResource, side)
            keys[id] = key
            val cached = previous[id]
            if (cached != null && lastConfig == signature && lastKeys[id] == key && pkg !in dirty) {
                return@map cached
            }
            val label = try {
                result.loadLabel(app.packageManager).toString().replace('\n', ' ').trim().ifBlank { pkg }
            } catch (_: RuntimeException) { pkg }
            val icon = loadIcon(result, side)
            // Apps can broadcast changes unrelated to the label or launcher artwork.
            if (cached != null && cached.label == label && lastConfig == signature &&
                (cached.icon as? BitmapDrawable)?.bitmap?.sameAs(icon.bitmap) == true
            ) cached else Entry(id, label, icon)
        }
        val collator = Collator.getInstance(locale)
        val sorted = Collections.unmodifiableList(entries.sortedWith { first, second ->
            val order = collator.compare(first.label, second.label)
            if (order != 0) order else first.id.compareTo(second.id)
        })
        // Publish cache keys alongside their exact snapshot. A discarded scan must never
        // make the next scan reuse stale pixels from a previously published entry.
        if (lastConfig == signature && snapshot.firstOrNull()?.children == sorted) {
            lastKeys = keys
            return snapshot
        }
        val result = Collections.unmodifiableList(listOf(allApps(sorted)) + sorted)
        snapshot = result
        lastConfig = signature
        lastKeys = keys
        return result
    }

    fun allApps(entries: List<Entry>) =
        folder(Store.ALL, app.getString(R.string.data_all_apps), entries)

    fun folder(id: String, name: String, entries: List<Entry>): Entry {
        val side = iconSize
        val artwork = raster(side) { canvas ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val size = side.toFloat()
            paint.color = 0xeefcfaf4.toInt()
            canvas.drawRoundRect(0f, 0f, size, size, size * .3f, size * .3f, paint)
            paint.alpha = 255
            for ((index, entry) in entries.take(4).withIndex()) {
                val icon = (entry.icon as? BitmapDrawable)?.bitmap ?: continue
                val x = ((.11f + .42f * (index % 2)) * side).roundToInt()
                val y = ((.11f + .42f * (index / 2)) * side).roundToInt()
                val w = (side * .36f).roundToInt()
                canvas.drawBitmap(icon, null, Rect(x, y, x + w, y + w), paint)
            }
        }
        return Entry(id, name, artwork, Collections.unmodifiableList(entries))
    }

    private val missingIcon by lazy {
        val side = iconSize
        raster(side) { canvas ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val size = side.toFloat()
            paint.color = 0xffd4ded3.toInt()
            canvas.drawRoundRect(0f, 0f, size, size, size * .3f, size * .3f, paint)
            paint.color = 0xff566052.toInt()
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = size * .64f
            canvas.drawText("?", size / 2, size / 2 - (paint.ascent() + paint.descent()) / 2, paint)
        }
    }

    fun unavailable(id: String): Entry {
        val pkg = ComponentName.unflattenFromString(id)?.packageName ?: id
        return Entry(id, app.getString(R.string.data_unavailable, pkg), missingIcon, available = false)
    }
}
