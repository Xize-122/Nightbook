package com.nazuna.nightbook.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import com.nazuna.nightbook.R
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.components.NightDivider
import com.nazuna.nightbook.ui.components.NightPillTabStrip

private enum class SettingsPage(@StringRes val label: Int) {
    APPEARANCE(R.string.settings_page_appearance),
    REVIEWS(R.string.settings_page_reviews),
    MODELS(R.string.settings_page_models),
    CAPTURE(R.string.settings_page_capture),
    DATA(R.string.settings_page_data),
}

@Composable
internal fun SettingsScreen(
    permissionRefreshTick: Int,
    onNotify: (String) -> Unit,
    onArtChanged: () -> Unit,
    onOpenScreenshotInbox: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    var page by rememberSaveable { mutableStateOf(SettingsPage.APPEARANCE) }
    var restoreRevision by rememberSaveable { mutableIntStateOf(0) }
    val pageStates = rememberSaveableStateHolder()
    val labels = SettingsPage.entries.map { stringResource(it.label) }

    Column(Modifier.fillMaxSize()) {
        NightPillTabStrip(
            labels = labels,
            selectedIndex = page.ordinal,
            onSelected = { index ->
                val target = SettingsPage.entries[index]
                if (target != page) {
                    focusManager.clearFocus(force = true)
                    page = target
                }
            },
            accent = NazunaViolet,
        )
        NightDivider()
        Box(modifier = Modifier.weight(1f)) {
            pageStates.SaveableStateProvider(page.name) {
                when (page) {
                    SettingsPage.APPEARANCE -> SettingsAppearanceTab(
                        permissionRefreshTick = permissionRefreshTick,
                        restoreRevision = restoreRevision,
                        onNotify = onNotify,
                        onArtChanged = onArtChanged,
                    )
                    SettingsPage.REVIEWS -> SettingsReviewsTab(
                        permissionRefreshTick = permissionRefreshTick,
                        restoreRevision = restoreRevision,
                        onNotify = onNotify,
                    )
                    SettingsPage.MODELS -> SettingsModelsTab(
                        permissionRefreshTick = permissionRefreshTick,
                        restoreRevision = restoreRevision,
                        onNotify = onNotify,
                    )
                    SettingsPage.CAPTURE -> SettingsCaptureTab(
                        permissionRefreshTick = permissionRefreshTick,
                        restoreRevision = restoreRevision,
                        onNotify = onNotify,
                        onOpenScreenshotInbox = onOpenScreenshotInbox,
                    )
                    SettingsPage.DATA -> SettingsDataTab(
                        onNotify = onNotify,
                        onBackupRestored = { restoreRevision++ },
                    )
                }
            }
        }
    }
}
