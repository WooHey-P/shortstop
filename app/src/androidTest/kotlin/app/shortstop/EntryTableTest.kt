package app.shortstop

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.espresso.Espresso
import app.shortstop.core.Block
import app.shortstop.core.Consent
import app.shortstop.core.Target
import app.shortstop.data.Store
import app.shortstop.ui.App
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** 설계서 3장의 상태 × 행동 입구 표. 표를 바꾸면 여기도 바꾼다. */
class EntryTableTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var store: Store
    private lateinit var model: AppModel

    private fun open(device: FakeDevice = FakeDevice(), prepare: Store.() -> Unit = { setConsent(Consent.GIVEN) }): FakeDevice {
        store = emptyStore().apply(prepare)
        model = AppModel(store, device)
        rule.setContent { App(model) }
        return device
    }

    private fun openUpdated(targets: Set<Target> = Target.entries.toSet(), device: FakeDevice = FakeDevice()): FakeDevice {
        store = storeFrom011(targets)
        model = AppModel(store, device)
        rule.setContent { App(model) }
        return device
    }

    private fun refresh() = rule.runOnUiThread { model.refresh() }

    private fun button(text: String): SemanticsNodeInteraction = rule.onNode(hasText(text) and hasClickAction()).performScrollTo()

    private fun switch(name: String) = rule.onNode(hasText(name) and isToggleable()).performScrollTo()

    private fun sees(text: String) = rule.onNodeWithText(text).assertExists()

    private fun missing(text: String) = rule.onNodeWithText(text).assertDoesNotExist()

    private fun finishWait(device: FakeDevice, seconds: Int) {
        button("${seconds}초 기다리기").performClick()
        device.time += seconds * 1000L
        refresh()
    }

    @Test
    fun S1_처음_소개에서_고지로_가고_뒤로_가기는_동의가_아니다() {
        open(FakeDevice(enabled = false)) {}
        button("어떻게 막는지 보기").performClick()
        sees("동의하고 계속")
        Espresso.pressBack()
        sees("끝없이 넘기는\n화면만 멈춥니다")
        assertEquals(Consent.UNANSWERED, store.saved.value.consent)
        button("어떻게 막는지 보기").performClick()
        button("동의하고 계속").performClick()
        sees("막기가\n꺼져 있어요")
    }

    @Test
    fun S1_동의_전에_권한이_켜져_있으면_고지에서_끌_수_있다() {
        open {}
        button("어떻게 막는지 보기").performClick()
        button("접근성 권한 끄러 가기").assertIsEnabled()
    }

    @Test
    fun S2_거절하면_다시_읽고_동의할_수_있다() {
        open(FakeDevice(enabled = false)) {}
        button("어떻게 막는지 보기").performClick()
        button("동의하지 않기").performClick()
        sees("아직\n막지 않아요")
        missing("잠깐 열기")
        button("앱 정보").assertIsEnabled()
        button("고지 다시 읽기").performClick()
        button("동의하고 계속").performClick()
        assertEquals(Consent.GIVEN, store.saved.value.consent)
    }

    @Test
    fun S3_S4_꺼져_있으면_켜는_길과_잠긴_스위치_도움말이_있다() {
        val device = open(FakeDevice(enabled = false, protectedMode = true))
        rule.onNodeWithText("고급 보호 모드", substring = true).assertExists()
        device.protectedMode = false
        refresh()
        rule.onNodeWithText("고급 보호 모드", substring = true).assertDoesNotExist()
        button("접근성 설정에서 켜기").assertIsEnabled()
        missing("잠깐 열기")
        button("스위치가 안 눌리나요?").performClick()
        button("숏스톱의 앱 정보 화면 열기").assertIsEnabled()
        button("돌아가기").performClick()
        switch("YouTube 쇼츠").performClick()
        switch("YouTube 쇼츠").assertIsOff()
        sees("막기가\n꺼져 있어요")
    }

    @Test
    fun S5_연결을_기다리다_3초가_지나면_멈췄다고_알린다() {
        val device = open(FakeDevice(connected = false))
        sees("연결하고\n있어요")
        device.time = 3_000
        refresh()
        sees("막기가\n멈췄어요")
        button("접근성 설정에서 껐다 켜기").assertIsEnabled()
        device.connected = true
        refresh()
        sees("릴스와 쇼츠를\n막고 있어요")
    }

    @Test
    fun S6_앱이_없으면_스위치가_잠기고_설치하면_바로_막는다() {
        val device = open(FakeDevice(targets = emptySet()))
        sees("막을 앱이\n없어요")
        switch("Instagram 릴스").assertIsNotEnabled()
        missing("잠깐 열기")
        device.targets = setOf(Target.YOUTUBE)
        refresh()
        sees("쇼츠를\n막고 있어요")
        switch("Instagram 릴스").assertIsNotEnabled()
        switch("YouTube 쇼츠").assertIsOn()
    }

    @Test
    fun S7_모두_꺼도_스위치로_바로_다시_켠다() {
        open {
            setConsent(Consent.GIVEN)
            Block.entries.forEach { switch(it, false) }
        }
        sees("지금은\n막지 않아요")
        missing("잠깐 열기")
        switch("Instagram 릴스").performClick()
        sees("릴스를\n막고 있어요")
    }

    @Test
    fun S8_열린_동안_바로_다시_막을_수_있다() {
        open {
            setConsent(Consent.GIVEN)
            open(5)
        }
        rule.onNodeWithContentDescription("뒤에 다시 막아요", substring = true).assertExists()
        missing("잠깐 열기")
        button("지금 다시 막기").performClick()
        sees("릴스와 쇼츠를\n막고 있어요")
        assertEquals(0, store.pauseRemainingMs())
    }

    @Test
    fun S9_기다린_뒤에_직접_눌러야_열린다() {
        val device = open()
        button("잠깐 열기").performClick()
        button("15분").performClick()
        finishWait(device, 20)
        assertEquals(0, store.pauseRemainingMs())
        button("15분 열기").performClick()
        assertTrue(store.pauseRemainingMs() > 14 * 60_000)
        button("지금 다시 막기").performClick()
        sees("40초 기다린 뒤에 열 수 있어요")
    }

    @Test
    fun S9_기다리다_그만두거나_떠나면_열리지_않는다() {
        val device = open()
        button("잠깐 열기").performClick()
        button("20초 기다리기").performClick()
        device.time += 19_000
        rule.runOnUiThread { model.leftScreen() }
        sees("화면을 떠나서\n멈췄어요")
        device.time += 60_000
        refresh()
        missing("5분 열기")
        button("처음부터 20초 기다리기").performClick()
        button("그만두기").performClick()
        sees("릴스와 쇼츠를\n막고 있어요")
        assertNull(store.saved.value.pause)
        assertEquals(20, store.waitSeconds())
    }

    @Test
    fun S9_한_앱을_끄려면_기다려야_한다() {
        val device = open()
        switch("YouTube 쇼츠").performClick()
        sees("쇼츠 막기를\n끌까요?")
        assertTrue(Block.SHORTS in store.saved.value.switchedOn)
        finishWait(device, 20)
        button("쇼츠 막기 끄기").performClick()
        sees("릴스를\n막고 있어요")
        switch("YouTube 쇼츠").performClick()
        sees("릴스와 쇼츠를\n막고 있어요")
    }

    @Test
    fun S9_기다리는_사이_권한이_꺼지면_열지_않고_바뀐_홈을_보여_준다() {
        val device = open()
        button("잠깐 열기").performClick()
        finishWait(device, 20)
        device.enabled = false
        button("5분 열기").performClick()
        assertNull(store.saved.value.pause)
        sees("막기가\n꺼져 있어요")
    }

    @Test
    fun S9_기다리는_사이_그_앱이_지워지면_끄지_않고_횟수도_세지_않는다() {
        val device = open()
        switch("YouTube 쇼츠").performClick()
        finishWait(device, 20)
        device.targets = setOf(Target.INSTAGRAM)
        button("쇼츠 막기 끄기").performClick()
        sees("릴스를\n막고 있어요")
        assertTrue(Block.SHORTS in store.saved.value.switchedOn)
        assertEquals(20, store.waitSeconds())
    }

    @Test
    fun 가리기도_상태마다_켜고_끄는_길이_있다() {
        val device = open(FakeDevice(enabled = false))
        // S4: 막고 있지 않으므로 바로 바뀐다.
        switch("Instagram 탐색").assertIsOn()
        switch("Instagram 홈 피드").assertIsOff()
        switch("Instagram 홈 피드").performClick()
        switch("Instagram 홈 피드").assertIsOn()
        rule.onNode(hasText("Instagram 탐색") and hasStateDescription("켜지면 가림")).assertExists()
        switch("Instagram 탐색").performClick()
        switch("Instagram 탐색").assertIsOff()
        // S9: 켜는 것은 바로, 끄는 것은 기다린 뒤.
        device.enabled = true
        refresh()
        switch("Instagram 탐색").performClick()
        switch("Instagram 탐색").assertIsOn()
        rule.onNode(hasText("Instagram 탐색") and hasStateDescription("가림")).assertExists()
        listOf("탐색" to Block.EXPLORE, "홈 피드" to Block.FEED).forEachIndexed { done, (name, block) ->
            switch("Instagram $name").performClick()
            sees("$name 가리기를\n끌까요?")
            assertTrue(block in store.saved.value.switchedOn)
            finishWait(device, 20 * (done + 1))
            button("$name 가리기 끄기").performClick()
            assertFalse(block in store.saved.value.switchedOn)
        }
        // S8: 열어 둔 동안에도 끄려면 기다린다.
        switch("Instagram 홈 피드").performClick()
        store.open(5)
        refresh()
        rule.onNode(hasText("Instagram 홈 피드") and hasStateDescription("시간이 되면 가림")).assertExists()
        switch("Instagram 탐색").performClick()
        switch("Instagram 탐색").assertIsOn()
        switch("Instagram 홈 피드").performClick()
        sees("홈 피드 가리기를\n끌까요?")
        // S6: 설치되어 있지 않으면 잠긴다.
        button("그만두기").performClick()
        device.targets = setOf(Target.YOUTUBE)
        refresh()
        switch("Instagram 탐색").assertIsNotEnabled()
        switch("Instagram 홈 피드").assertIsNotEnabled()
    }

    @Test
    fun S7_가리기만_켜도_막는_중이고_남은_해제는_이어진다() {
        open {
            setConsent(Consent.GIVEN)
            Block.entries.forEach { switch(it, false) }
        }
        switch("Instagram 홈 피드").performClick()
        sees("홈 피드를\n가리고 있어요")
        switch("Instagram 탐색").performClick()
        sees("탐색과 홈을\n가리고 있어요")
        store.switch(Block.FEED, false)
        refresh()
        sees("탐색을\n가리고 있어요")
        store.open(5)
        store.switch(Block.EXPLORE, false)
        refresh()
        sees("지금은\n막지 않아요")
        switch("Instagram 탐색").performClick()
        button("지금 다시 막기").assertIsEnabled()
    }

    @Test
    fun U_업데이트한_사람은_알림_줄에서_고지를_읽고_동의하면_탐색이_켜진다() {
        openUpdated()
        sees("릴스와 쇼츠를\n막고 있어요")
        switch("Instagram 탐색").assertIsOff()
        button("이제 탐색과 홈 피드도 가릴 수 있어요").performClick()
        rule.onNodeWithText("탐색 가리기가 켜집니다", substring = true).assertExists()
        button("동의하고 계속").performClick()
        switch("Instagram 탐색").assertIsOn()
        switch("Instagram 홈 피드").assertIsOff()
        missing("이제 탐색과 홈 피드도 가릴 수 있어요")
    }

    @Test
    fun U_고지를_거절하거나_뒤로_가도_지금_막는_것은_그대로다() {
        openUpdated()
        listOf<() -> Unit>({ button("동의하지 않기").performClick() }, { Espresso.pressBack() }).forEach { leave ->
            switch("Instagram 홈 피드").performClick()
            leave()
            sees("릴스와 쇼츠를\n막고 있어요")
            assertEquals(Consent.GIVEN, store.saved.value.consent)
            assertFalse(store.saved.value.coversAgreed)
            assertFalse(Block.FEED in store.saved.value.switchedOn)
        }
        // 뒤로 간 뒤 앱 정보에서 동의해도 아까 누른 스위치가 되살아나지 않는다.
        button("앱 정보").performClick()
        button("접근성 고지 읽기").performClick()
        button("동의하고 계속").performClick()
        switch("Instagram 홈 피드").assertIsOff()
    }

    @Test
    fun U_스위치를_누르면_고지로_가고_동의하면_그것이_켜진다() {
        openUpdated()
        switch("Instagram 홈 피드").performClick()
        rule.onNodeWithText("탐색과 홈 피드 가리기가 켜집니다", substring = true).assertExists()
        button("동의하고 계속").performClick()
        switch("Instagram 홈 피드").assertIsOn()
        switch("Instagram 탐색").assertIsOn()
    }

    @Test
    fun U_Instagram을_꺼_두었던_사람이_홈_피드를_누르면_고지가_홈_피드만_켜진다고_한다() {
        openUpdated(setOf(Target.YOUTUBE))
        switch("Instagram 홈 피드").performClick()
        rule.onNodeWithText("홈 피드 가리기가 켜집니다. 탐색은 따로", substring = true).assertExists()
        button("동의하고 계속").performClick()
        switch("Instagram 홈 피드").assertIsOn()
        switch("Instagram 탐색").assertIsOff()
    }

    @Test
    fun U_Instagram을_꺼_두었던_사람에게는_아무것도_켜지지_않는다() {
        openUpdated(setOf(Target.YOUTUBE))
        button("이제 탐색과 홈 피드도 가릴 수 있어요").performClick()
        rule.onNodeWithText("탐색 가리기가 켜집니다", substring = true).assertDoesNotExist()
        button("동의하고 계속").performClick()
        sees("쇼츠를\n막고 있어요")
        switch("Instagram 탐색").assertIsOff()
    }

    @Test
    fun U_Instagram이_없으면_알리지_않는다() {
        openUpdated(device = FakeDevice(targets = setOf(Target.YOUTUBE)))
        missing("이제 탐색과 홈 피드도 가릴 수 있어요")
        switch("Instagram 탐색").assertIsNotEnabled()
    }

    @Test
    fun 막는_중에도_고지와_완전히_끄는_길이_있다() {
        open()
        button("앱 정보").performClick()
        button("접근성 설정 열기").assertIsEnabled()
        button("접근성 고지 읽기").performClick()
        sees("하지 않는 일")
        // 다시 읽는 화면에서 거절하면 기다림 없이 꺼지는 지름길이 된다.
        missing("동의하지 않기")
        button("접근성 권한 끄러 가기").assertIsEnabled()
        button("돌아가기").performClick()
        button("돌아가기").performClick()
        button("막히지 않거나 잘못 막힐 때").performClick()
        button("접근성 설정 열기").assertIsEnabled()
        Espresso.pressBack()
        sees("릴스와 쇼츠를\n막고 있어요")
    }
}
