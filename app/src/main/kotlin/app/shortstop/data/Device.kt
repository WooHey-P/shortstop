package app.shortstop.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.security.advancedprotection.AdvancedProtectionManager
import app.shortstop.core.Target
import app.shortstop.guard.GuardService

/** 앱 밖에서 읽어 오는 사실. 화면 테스트에서 바꿔 끼운다. */
interface Device {
    fun installed(): Set<Target>
    fun isServiceEnabled(): Boolean
    fun isServiceConnected(): Boolean
    fun hasAdvancedProtection(): Boolean
    fun now(): Long
}

class RealDevice(private val context: Context) : Device {
    override fun installed() = Target.entries.filter { target ->
        try {
            context.packageManager.getApplicationInfo(target.packageName, 0).enabled
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }.toSet()

    override fun isServiceEnabled(): Boolean {
        val ours = ComponentName(context, GuardService::class.java)
        val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        return enabled.orEmpty().split(':').any { ComponentName.unflattenFromString(it) == ours }
    }

    override fun isServiceConnected() = GuardService.isConnected.value

    override fun hasAdvancedProtection() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA &&
        context.getSystemService(AdvancedProtectionManager::class.java)?.isAdvancedProtectionEnabled == true

    override fun now() = SystemClock.elapsedRealtime()
}
