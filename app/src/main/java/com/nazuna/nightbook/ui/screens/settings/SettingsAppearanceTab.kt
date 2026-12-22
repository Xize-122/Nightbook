package com.nazuna.nightbook.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.ImageSlot
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.ProfileSide
import com.nazuna.nightbook.ui.BgObsidian
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.NightSectionHeader
import com.nazuna.nightbook.ui.NightbookSlotImage
import com.nazuna.nightbook.ui.TextMuted
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.components.nightPrimaryButtonColors
import com.nazuna.nightbook.ui.components.nightTextFieldColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SettingsAppearanceTab(
    permissionRefreshTick: Int,
    restoreRevision: Int,
    onNotify: (String) -> Unit,
    onArtChanged: () -> Unit,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val prefs = remember(appContext) { AppPrefs(appContext) }
    val dao = remember(appContext) { NightbookDatabase.get(appContext).dao() }
    val scope = rememberCoroutineScope()

    var persona by remember(prefs, restoreRevision) { mutableStateOf(prefs.characterPersona) }
    val userProfiles by remember(dao) { dao.observeDualProfileEntries(ProfileSide.USER.name) }
        .collectAsState(initial = emptyList())
    val characterProfiles by remember(dao) { dao.observeDualProfileEntries(ProfileSide.CHARACTER.name) }
        .collectAsState(initial = emptyList())
    var imageRevision by remember { mutableIntStateOf(0) }
    var customQuotes by rememberSaveable(restoreRevision) { mutableStateOf(prefs.userCustomQuotes) }
    var impressionProfile by rememberSaveable(restoreRevision) { mutableStateOf(prefs.userImpressionProfile) }

    fun importArt(slot: ImageSlot, uri: Uri) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) { prefs.replaceImage(slot, uri) }
            if (ok) {
                imageRevision++
                onArtChanged()
                onNotify(
                    context.getString(
                        if (slot == ImageSlot.AVATAR) R.string.settings_avatar_replaced
                        else R.string.settings_background_replaced,
                    ),
                )
            } else {
                onNotify(context.getString(R.string.settings_art_replace_failed))
            }
        }
    }

    fun resetArt(slot: ImageSlot) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) { prefs.resetImage(slot) }
            if (ok) {
                imageRevision++
                onArtChanged()
                onNotify(
                    context.getString(
                        if (slot == ImageSlot.AVATAR) R.string.settings_avatar_reset
                        else R.string.settings_background_reset,
                    ),
                )
            } else {
                onNotify(context.getString(R.string.settings_art_reset_failed))
            }
        }
    }

    val avatarPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri -> if (uri != null) importArt(ImageSlot.AVATAR, uri) }
    val backgroundPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri -> if (uri != null) importArt(ImageSlot.BACKGROUND, uri) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "settings-launcher-icon") {
            LauncherIconSettings(permissionRefreshTick, onNotify)
        }
        item(key = "settings-character-persona") {
            CharacterPersonaSettings(persona) {
                prefs.characterPersona = it
                persona = prefs.characterPersona
                onNotify("角色人设已保存。")
            }
        }
        item(key = "settings-covenant-prefs") {
            NightCovenantPreferencesCard(prefs, onNotify)
        }
        item(key = "settings-dual-profile") {
            DualProfileSettings(dao, userProfiles, characterProfiles, onNotify)
        }
        item(key = "settings-art-heading") {
            NightSectionHeader(
                title = stringResource(R.string.settings_art_title),
                subtitle = stringResource(R.string.settings_art_hint),
                accent = NeonRose,
            )
        }
        item(key = "settings-art") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                NightCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        NightbookSlotImage(
                            slot = ImageSlot.AVATAR,
                            prefs = prefs,
                            contentDescription = stringResource(R.string.avatar_description),
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(BgObsidian),
                            contentScale = ContentScale.Crop,
                            revision = imageRevision,
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_avatar_title),
                                color = TextPrimary,
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = stringResource(R.string.settings_art_local_only),
                                color = TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                TextButton(
                                    onClick = {
                                        avatarPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                        )
                                    },
                                    contentPadding = PaddingValues(0.dp),
                                ) { Text(stringResource(R.string.settings_replace), color = NeonRose) }
                                TextButton(
                                    onClick = { resetArt(ImageSlot.AVATAR) },
                                    contentPadding = PaddingValues(0.dp),
                                ) { Text(stringResource(R.string.settings_reset), color = TextSecondary) }
                            }
                        }
                    }
                }
                NightCard {
                    NightbookSlotImage(
                        slot = ImageSlot.BACKGROUND,
                        prefs = prefs,
                        contentDescription = stringResource(R.string.settings_background_title),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(106.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(BgObsidian),
                        contentScale = ContentScale.Crop,
                        revision = imageRevision,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_background_title),
                                color = TextPrimary,
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = stringResource(R.string.settings_art_local_only),
                                color = TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        TextButton(
                            onClick = {
                                backgroundPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp),
                        ) { Text(stringResource(R.string.settings_replace), color = NeonRose) }
                        TextButton(
                            onClick = { resetArt(ImageSlot.BACKGROUND) },
                            contentPadding = PaddingValues(horizontal = 6.dp),
                        ) { Text(stringResource(R.string.settings_reset), color = TextSecondary) }
                    }
                }
                Text(
                    text = stringResource(R.string.settings_art_credit),
                    color = TextMuted,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        item(key = "settings-persona-kernel") {
            NightCard(accentStrip = NeonRose) {
                Text(
                    text = stringResource(R.string.settings_persona_kernel_title),
                    color = NeonRose,
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.settings_persona_kernel_hint),
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.settings_persona_version),
                    color = NazunaViolet,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        item(key = "settings-profiles-heading") {
            NightSectionHeader(
                title = stringResource(R.string.settings_profiles_title),
                subtitle = stringResource(R.string.settings_profiles_hint),
                accent = NazunaViolet,
            )
        }
        item(key = "settings-profiles") {
            NightCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = customQuotes,
                        onValueChange = { customQuotes = it.take(4_000) },
                        label = { Text(stringResource(R.string.settings_quotes_label)) },
                        minLines = 3,
                        maxLines = 8,
                        shape = RoundedCornerShape(14.dp),
                        colors = nightTextFieldColors(NazunaViolet),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = stringResource(R.string.settings_quotes_hint),
                        color = TextMuted,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    OutlinedTextField(
                        value = impressionProfile,
                        onValueChange = { impressionProfile = it.take(400) },
                        label = { Text(stringResource(R.string.settings_impression_label)) },
                        minLines = 3,
                        maxLines = 8,
                        shape = RoundedCornerShape(14.dp),
                        colors = nightTextFieldColors(NazunaViolet),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            prefs.userCustomQuotes = customQuotes
                            prefs.userImpressionProfile = impressionProfile
                            customQuotes = prefs.userCustomQuotes
                            impressionProfile = prefs.userImpressionProfile
                            onNotify(context.getString(R.string.settings_profiles_saved))
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = nightPrimaryButtonColors(NazunaViolet),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.settings_profiles_save)) }
                }
            }
        }
        item(key = "settings-live-profile-preview") {
            LiveProfilePreview(persona, userProfiles + characterProfiles)
        }
    }
}
