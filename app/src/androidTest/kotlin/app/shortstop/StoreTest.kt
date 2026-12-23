package app.shortstop

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.shortstop.core.Block
import app.shortstop.core.Consent
import app.shortstop.core.Target
import app.shortstop.data.Store
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StoreTest {
    @Test
    fun 처음에는_동의가_없고_홈_피드만_꺼져_있다() {
        val saved = emptyStore().saved.value
        assertEquals(Consent.UNANSWERED, saved.consent)
        assertEquals(setOf(Block.REELS, Block.EXPLORE, Block.SHORTS), saved.switchedOn)
        assertFalse(saved.coversAgreed)
        assertNull(saved.pause)
        assertNull(saved.last)
    }

    @Test
    fun 앱을_다시_켜도_모든_값이_남는다() {
        val store = emptyStore()
        store.setConsent(Consent.GIVEN)
        store.switch(Block.REELS, false)
        store.switch(Block.FEED, true)
        store.open(5)
        store.recordBlock(Target.YOUTUBE, returned = false)
        val again = Store(appContext)
        assertEquals(store.saved.value, again.saved.value)
        assertTrue(again.pauseRemainingMs() in 290_000..300_000)
        assertEquals(40, again.waitSeconds())
    }

    @Test
    fun 모두_꺼도_기본값으로_돌아가지_않는다() {
        val store = emptyStore()
        Block.entries.forEach { store.switch(it, false) }
        assertEquals(emptySet<Block>(), Store(appContext).saved.value.switchedOn)
    }

    @Test
    fun 업데이트하면_앱별_설정을_옮기고_새_고지_전에는_가리지_않는다() {
        val table = mapOf(
            setOf(Target.INSTAGRAM, Target.YOUTUBE) to setOf(Block.REELS, Block.EXPLORE, Block.SHORTS),
            setOf(Target.INSTAGRAM) to setOf(Block.REELS, Block.EXPLORE),
            setOf(Target.YOUTUBE) to setOf(Block.SHORTS),
            emptySet<Target>() to emptySet(),
        )
        table.forEach { (before, after) ->
            val store = storeFrom011(before)
            assertEquals(after, store.saved.value.switchedOn)
            assertEquals(after - Block.EXPLORE, store.saved.value.working)
            // 다른 값을 저장해 새 형식으로 바뀐 뒤에도 고지를 읽은 것으로 치지 않는다.
            store.closeNow()
            assertEquals(after - Block.EXPLORE, Store(appContext).saved.value.working)
            store.setConsent(Consent.GIVEN)
            assertEquals(after, Store(appContext).saved.value.working)
        }
    }
}
