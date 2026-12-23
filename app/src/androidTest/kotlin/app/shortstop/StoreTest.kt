package app.shortstop

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.shortstop.core.Consent
import app.shortstop.core.Target
import app.shortstop.data.Store
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StoreTest {
    @Test
    fun 처음에는_동의가_없고_두_앱을_모두_막는다() {
        val saved = emptyStore().saved.value
        assertEquals(Consent.UNANSWERED, saved.consent)
        assertEquals(Target.entries.toSet(), saved.switchedOn)
        assertNull(saved.pause)
        assertNull(saved.last)
    }

    @Test
    fun 앱을_다시_켜도_모든_값이_남는다() {
        val store = emptyStore()
        store.setConsent(Consent.GIVEN)
        store.switch(Target.INSTAGRAM, false)
        store.open(5)
        store.recordBlock(Target.YOUTUBE, returned = false)
        val again = Store(appContext)
        assertEquals(store.saved.value, again.saved.value)
        assertTrue(again.pauseRemainingMs() in 290_000..300_000)
        assertEquals(40, again.waitSeconds())
    }

    @Test
    fun 두_앱을_모두_꺼도_기본값으로_돌아가지_않는다() {
        val store = emptyStore()
        Target.entries.forEach { store.switch(it, false) }
        assertEquals(emptySet<Target>(), Store(appContext).saved.value.switchedOn)
    }
}
