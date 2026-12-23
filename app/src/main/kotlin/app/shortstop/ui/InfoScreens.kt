package app.shortstop.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.shortstop.BuildConfig
import app.shortstop.ProbeEntry
import app.shortstop.R

@Composable
fun HelpScreen(advancedProtection: Boolean, onOpenAppInfo: () -> Unit, onOpenAccessibility: () -> Unit, onBack: () -> Unit) =
    InfoPage(R.string.help_title, onBack) {
        Passage(R.string.help_locked_title, R.string.help_locked)
        LinkRow(stringResource(R.string.help_open_app_info), onOpenAppInfo)
        if (advancedProtection) Passage(R.string.help_protected_title, R.string.help_protected)
        Passage(R.string.help_missed_title, R.string.help_missed)
        Passage(R.string.help_uncovered_title, R.string.help_uncovered)
        Passage(R.string.help_wrong_title, R.string.help_wrong)
        LinkRow(stringResource(R.string.open_accessibility), onOpenAccessibility)
        Passage(R.string.help_limits_title, R.string.help_limits)
        Passage(R.string.help_cover_limits_title, R.string.help_cover_limits)
    }

@Composable
fun AboutScreen(onReadDisclosure: () -> Unit, onOpenAccessibility: () -> Unit, onOpenPage: (Int) -> Unit, onBack: () -> Unit) =
    InfoPage(R.string.about_title, onBack) {
        Passage(R.string.about_data_title, R.string.about_data)
        LinkRow(stringResource(R.string.about_disclosure), onReadDisclosure)
        LinkRow(stringResource(R.string.about_privacy), { onOpenPage(R.string.url_privacy) }, stringResource(R.string.about_opens_browser))
        LinkRow(stringResource(R.string.about_contact), { onOpenPage(R.string.url_contact) }, stringResource(R.string.about_opens_browser))
        Passage(R.string.about_off_title, R.string.about_off)
        LinkRow(stringResource(R.string.open_accessibility), onOpenAccessibility)
        ProbeEntry()
        Passage(R.string.about_license_title, R.string.about_license)
        License(R.string.about_license_display, R.raw.ofl_black_han_sans)
        License(R.string.about_license_body, R.raw.ofl_plex_kr)
        Spacer(Modifier.height(24.dp))
        Words(stringResource(R.string.about_version, BuildConfig.VERSION_NAME), Type.small, color = LocalGround.current.quiet)
    }

@Composable
private fun License(name: Int, raw: Int) {
    var open by rememberSaveable { mutableStateOf(false) }
    val resources = LocalResources.current
    LinkRow(stringResource(name), { open = !open }, stringResource(if (open) R.string.about_license_hide else R.string.about_license_show))
    if (open) Words(resources.openRawResource(raw).bufferedReader().use { it.readText() }, Type.small)
}

@Composable
private fun InfoPage(title: Int, onBack: () -> Unit, content: @Composable () -> Unit) = Page(
    Mood.BLANK,
    top = {
        Column(Modifier.edge()) {
            Words(stringResource(title), Type.title, Modifier.semantics { heading() })
            content()
        }
    },
    bottom = {
        Column(Modifier.edge().padding(top = 32.dp)) { Bar(stringResource(R.string.back_home), onBack, filled = false) }
    },
)
