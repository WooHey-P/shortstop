package app.shortstop

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 진짜 Activity에서 떠남을 알아보는지 본다. */
class MainActivityTest {
    private fun ActivityScenario<MainActivity>.model(): AppModel {
        lateinit var model: AppModel
        onActivity { model = ViewModelProvider(it)[AppModel::class.java] }
        return model
    }

    @Test
    fun 회전해도_계속_세고_옆_앱을_만지면_멈춘다() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val model = scenario.model()
            scenario.onActivity {
                model.askToOpen()
                model.beginCounting()
            }
            scenario.recreate()
            assertTrue(model.wait?.phase is Wait.Phase.Counting)
            // STARTED는 분할 화면에서 옆 앱이 앞선 것과 같다. 보이지만 onStop은 오지 않는다.
            scenario.moveToState(Lifecycle.State.STARTED)
            assertEquals(Wait.Phase.Interrupted, model.wait?.phase)
        }
    }
}
