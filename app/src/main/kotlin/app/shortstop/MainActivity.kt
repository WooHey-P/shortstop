package app.shortstop

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.shortstop.data.RealDevice
import app.shortstop.ui.App
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val model by viewModels<AppModel> {
        viewModelFactory { initializer { AppModel(store, RealDevice(applicationContext)) } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { App(model) }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    model.refresh()
                    delay(REFRESH_MS)
                }
            }
        }
    }

    /** 분할 화면에서는 옆 앱을 만져도 멈추지 않으므로 onStop으로는 떠난 것을 알 수 없다. 알림창은 여기에 걸리지 않는다. */
    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        if (!isTopResumedActivity && !isChangingConfigurations) model.leftScreen()
    }

    private companion object {
        const val REFRESH_MS = 250L
    }
}
