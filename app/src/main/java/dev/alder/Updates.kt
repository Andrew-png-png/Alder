package dev.alder

import android.content.Context

/** Local app version only. This fork deliberately contains no automatic update checker or installer. */
internal object AppVersion {
    fun name(c: Context): String = c.packageManager.getPackageInfo(c.packageName, 0).versionName.orEmpty()
}
