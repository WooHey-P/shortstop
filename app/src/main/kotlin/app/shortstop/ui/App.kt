package app.shortstop.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import app.shortstop.AppModel
import app.shortstop.Screen
import app.shortstop.core.HomeState

/** 글은 여백과 카메라 구멍을 피하고, 선은 화면 끝까지 닿는다. */
@Composable
fun Modifier.edge() = windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(horizontal = 24.dp)

@Composable
fun App(model: AppModel) {
    val context = LocalContext.current
    BackHandler(enabled = model.canGoBack, onBack = model::back)
    val home = model.home
    when (model.screen) {
        Screen.HOME -> if (home.state == HomeState.Intro) {
            IntroScreen(onNext = { model.go(Screen.DISCLOSURE) })
        } else {
            HomeScreen(
                home = home,
                onReadDisclosure = { model.go(Screen.DISCLOSURE) },
                onOpenAccessibility = context::openAccessibilitySettings,
                onAskToOpen = model::askToOpen,
                onCloseNow = model::closeNow,
                onToggle = model::toggle,
                onHelp = { model.go(Screen.HELP) },
                onAbout = { model.go(Screen.ABOUT) },
            )
        }

        Screen.DISCLOSURE -> DisclosureScreen(
            alreadyAgreed = model.coversAgreed,
            turnsOn = model.turnsOnByAgreeing,
            serviceAlreadyOn = model.isServiceEnabled,
            onAnswer = model::answerDisclosure,
            onBack = model::back,
            onOpenAccessibility = context::openAccessibilitySettings,
        )

        Screen.WAIT -> model.wait?.let {
            WaitScreen(it, onMinutes = model::chooseMinutes, onBegin = model::beginCounting, onConfirm = model::confirmWait, onQuit = model::back)
        }

        Screen.HELP -> HelpScreen(
            advancedProtection = model.hasAdvancedProtection,
            onOpenAppInfo = context::openAppInfo,
            onOpenAccessibility = context::openAccessibilitySettings,
            onBack = model::back,
        )

        Screen.ABOUT -> AboutScreen(
            onReadDisclosure = { model.go(Screen.DISCLOSURE) },
            onOpenAccessibility = context::openAccessibilitySettings,
            onOpenPage = context::openPage,
            onBack = model::back,
        )
    }
}

/** 모든 화면의 틀. 짧으면 위아래로 벌어지고, 길면(큰 글씨, 가로 화면) 스크롤한다. */
@Composable
fun Page(mood: Mood, top: @Composable ColumnScope.() -> Unit, bottom: @Composable ColumnScope.() -> Unit) = OnGround(mood) {
    val ground = LocalGround.current
    val view = LocalView.current
    val activity = LocalActivity.current
    SideEffect {
        val window = activity?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !ground.isDark
            isAppearanceLightNavigationBars = !ground.isDark
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(ground.base).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 32.dp), content = top)
            Column(Modifier.fillMaxWidth().padding(bottom = 20.dp), content = bottom)
        }
    }
}

fun Context.openAccessibilitySettings() = openSettings(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

fun Context.openAppInfo() = openSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))

/** 브라우저가 없는 기기에서는 주소를 보여 준다. */
fun Context.openPage(url: Int) = try {
    startActivity(Intent(Intent.ACTION_VIEW, getString(url).toUri()))
} catch (_: ActivityNotFoundException) {
    Toast.makeText(this, url, Toast.LENGTH_LONG).show()
}

private fun Context.openSettings(intent: Intent) = try {
    startActivity(intent)
} catch (_: ActivityNotFoundException) {
    startActivity(Intent(Settings.ACTION_SETTINGS))
}
