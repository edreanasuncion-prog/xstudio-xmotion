package com.xstudio.app.permissions

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/** Central place that knows which Android permissions each X Studio capability needs. */
object XPerm {
    private fun has(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    fun notifications(ctx: Context): Boolean =
        NotificationManagerCompat.from(ctx).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < 33 || has(ctx, Manifest.permission.POST_NOTIFICATIONS))

    fun images(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 33) has(ctx, Manifest.permission.READ_MEDIA_IMAGES)
        else has(ctx, Manifest.permission.READ_EXTERNAL_STORAGE)

    fun videos(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 33) has(ctx, Manifest.permission.READ_MEDIA_VIDEO)
        else has(ctx, Manifest.permission.READ_EXTERNAL_STORAGE)

    fun audio(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 33) has(ctx, Manifest.permission.READ_MEDIA_AUDIO)
        else has(ctx, Manifest.permission.READ_EXTERNAL_STORAGE)

    /** Android 14+: the user chose "Select photos" instead of full access. The gallery shows only what they picked. */
    fun partialMedia(ctx: Context): Boolean =
        Build.VERSION.SDK_INT >= 34 && has(ctx, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) &&
            !images(ctx) && !videos(ctx)

    fun canBrowse(ctx: Context, video: Boolean): Boolean =
        (if (video) videos(ctx) else images(ctx)) || partialMedia(ctx)

    fun notificationPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.POST_NOTIFICATIONS) else emptyArray()

    fun photoVideoPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    fun audioPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_AUDIO)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}
