package app.shortstop

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.Composable

/** 진단은 debug 빌드에만 있다. */
@Suppress("UNUSED_PARAMETER")
object Probe {
    fun onEvent(event: AccessibilityEvent) = Unit

    fun onLook(service: AccessibilityService) = Unit

    inline fun note(what: () -> String) = Unit
}

@Composable
fun ProbeEntry() = Unit
