package app.shortstop

import android.content.Context
import androidx.core.content.edit
import androidx.test.platform.app.InstrumentationRegistry
import app.shortstop.core.Target
import app.shortstop.data.Device
import app.shortstop.data.Store

val appContext: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

fun emptyStore(): Store {
    appContext.getSharedPreferences("shortstop", Context.MODE_PRIVATE).edit(commit = true) { clear() }
    return Store(appContext)
}

/** 0.1.1에서 두 앱 가운데 [targets]만 켜 둔 채 업데이트한 사람. */
fun storeFrom011(targets: Set<Target>): Store {
    appContext.getSharedPreferences("shortstop", Context.MODE_PRIVATE).edit(commit = true) {
        clear()
        putString("consent", "GIVEN")
        putStringSet("switched_on", targets.map { it.name }.toSet())
    }
    return Store(appContext)
}

class FakeDevice(
    var targets: Set<Target> = Target.entries.toSet(),
    var enabled: Boolean = true,
    var connected: Boolean = true,
    var protectedMode: Boolean = false,
    var time: Long = 0,
) : Device {
    override fun installed() = targets
    override fun isServiceEnabled() = enabled
    override fun isServiceConnected() = connected
    override fun hasAdvancedProtection() = protectedMode
    override fun now() = time
}
