package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.AppIconManager
import com.nazuna.nightbook.LauncherIcon
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.CharacterPersona
import com.nazuna.nightbook.data.DualProfileEntryEntity
import com.nazuna.nightbook.data.NightbookDao
import com.nazuna.nightbook.data.ProfileSide
import com.nazuna.nightbook.review.DualProfileContextBuilder
import com.nazuna.nightbook.review.ProfileSuggestion
import com.nazuna.nightbook.ui.BeerGold
import com.nazuna.nightbook.ui.BgObsidian
import com.nazuna.nightbook.ui.BorderHairline
import com.nazuna.nightbook.ui.DangerCrimson
import com.nazuna.nightbook.ui.MintStatus
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NazunaVioletDim
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NightBadge
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.NightSectionHeader
import com.nazuna.nightbook.ui.SurfaceElevated
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.VendingCyan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
internal fun LauncherIconSettings(refreshTick: Int, onNotify: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var active by remember(context, refreshTick) { mutableStateOf(AppIconManager.currentIcon(context)) }
    var changing by remember { mutableStateOf(false) }
    NightCard(Modifier.fillMaxWidth()) {
        NightSectionHeader(
            title = "APP 桌面图标",
            trailing = {
                IconButton(onClick = {
                    if (!AppIconManager.openSystemAppDetails(context)) onNotify("无法打开系统应用信息。")
                }) { Icon(Icons.Outlined.Info, contentDescription = "打开系统应用信息", tint = NazunaViolet) }
            },
        )
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LauncherIcon.entries.forEach { icon ->
                val selected = active == icon
                val shape = RoundedCornerShape(12.dp)
                Surface(
                    modifier = Modifier.weight(1f).clip(shape).selectable(
                        selected = selected, enabled = !changing, role = Role.RadioButton,
                        onClick = {
                            changing = true
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) { AppIconManager.applyIcon(context.applicationContext, icon) }
                                    active = AppIconManager.currentIcon(context)
                                    onNotify("已切换为${active.title}，桌面图标刷新可能稍有延迟。")
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: RuntimeException) {
                                    active = AppIconManager.currentIcon(context)
                                    onNotify("图标切换失败，请重试。")
                                } finally {
                                    changing = false
                                }
                            }
                        },
                    ),
                    color = if (selected) NazunaVioletDim else SurfaceElevated,
                    shape = shape,
                    border = BorderStroke(1.dp, if (selected) NazunaViolet else BorderHairline),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 11.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Image(
                            painterResource(icon.icon), contentDescription = null,
                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))
                                .background(BgObsidian),
                            contentScale = ContentScale.Fit,
                        )
                        Text(icon.title, color = if (selected) TextPrimary else TextSecondary,
                            style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

@Composable
internal fun CharacterPersonaSettings(persona: CharacterPersona, onSave: (CharacterPersona) -> Unit) {
    var roleName by rememberSaveable(persona.name) { mutableStateOf(persona.name) }
    var address by rememberSaveable(persona.userAddress) { mutableStateOf(persona.userAddress) }
    var style by rememberSaveable(persona.style) { mutableStateOf(persona.style) }
    var constraints by rememberSaveable(persona.constraints) { mutableStateOf(persona.constraints) }
    NightCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            NightSectionHeader("角色人设")
            OutlinedTextField(roleName, { roleName = it.take(40) }, label = { Text("角色称谓") },
                placeholder = { Text("七草荠") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(address, { address = it.take(40) }, label = { Text("对你的称呼") },
                placeholder = { Text("西泽") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(style, { style = it.take(300) }, label = { Text("性格与表达风格") },
                maxLines = 4, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(constraints, { constraints = it.take(300) }, label = { Text("额外约束") },
                maxLines = 4, modifier = Modifier.fillMaxWidth())
            Button(
                onClick = {
                    onSave(CharacterPersona(roleName.trim().ifEmpty { "七草荠" }, address.trim().ifEmpty { "西泽" },
                        style.trim(), constraints.trim()))
                },
                modifier = Modifier.align(Alignment.End),
            ) { Text("保存人设") }
        }
    }
}

@Composable
internal fun DualProfileSettings(
    dao: NightbookDao,
    userEntries: List<DualProfileEntryEntity>,
    characterEntries: List<DualProfileEntryEntity>,
    onNotify: (String) -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember(context) { AppPrefs(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var side by rememberSaveable { mutableStateOf(ProfileSide.USER) }
    val drafts = rememberSaveableStateHolder()
    val entries = if (side == ProfileSide.USER) userEntries else characterEntries
    var editing by remember { mutableStateOf<DualProfileEntryEntity?>(null) }
    var deleting by remember { mutableStateOf<DualProfileEntryEntity?>(null) }
    var pendingSuggestion by remember { mutableStateOf(ProfileSuggestion.fromJson(prefs.pendingProfileSuggestionJson)) }
    NightCard(Modifier.fillMaxWidth()) {
        NightSectionHeader("双档案", subtitle = "支持编辑条目与优先级权重（高权重优先注入）")
        pendingSuggestion?.let { sug ->
            Spacer(Modifier.height(10.dp))
            NightCard(
                modifier = Modifier.fillMaxWidth(),
                color = SurfaceElevated,
                accentStrip = NeonRose,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NightBadge("双周待签字条款", accent = NeonRose)
                    NightBadge(sug.category, accent = VendingCyan)
                }
                Spacer(Modifier.height(6.dp))
                Text(sug.content, color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                if (sug.reason.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text("依据：${sug.reason}", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = {
                        prefs.pendingProfileSuggestionJson = ""
                        pendingSuggestion = null
                        onNotify("已忽略本次档案建议。")
                    }) { Text("先忽略", color = TextSecondary) }
                    TextButton(onClick = {
                        scope.launch {
                            try {
                                dao.upsertDualProfileEntry(
                                    DualProfileEntryEntity(
                                        profileSide = sug.side,
                                        category = sug.category,
                                        content = sug.content,
                                        weight = sug.weight,
                                    ),
                                )
                                prefs.pendingProfileSuggestionJson = ""
                                pendingSuggestion = null
                                onNotify("已写入双档案，下次对话生效。")
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                onNotify("写入双档案失败，请重试。")
                            }
                        }
                    }) { Text("写进契约", color = MintStatus) }
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(side == ProfileSide.USER, { side = ProfileSide.USER }, { Text("用户档案（关于我）") })
            FilterChip(side == ProfileSide.CHARACTER, { side = ProfileSide.CHARACTER }, { Text("角色档案（关于七草荠）") })
        }
        drafts.SaveableStateProvider(side.name) { ProfileEntryForm(dao, side, onNotify) }
        Spacer(Modifier.height(14.dp))
        if (entries.isEmpty()) {
            Text("暂无条目", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            entries.forEach { entry ->
                androidx.compose.runtime.key(entry.id) {
                    var updating by remember { mutableStateOf(false) }
                    NightCard(
                        Modifier.fillMaxWidth(), color = SurfaceElevated,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            NightBadge(entry.category, modifier = Modifier.weight(1f, fill = false))
                            if (entry.weight > 0) {
                                NightBadge("权重 ${entry.weight}", accent = BeerGold)
                            }
                            Spacer(Modifier.weight(1f))
                            Switch(
                                checked = entry.enabled, enabled = !updating,
                                onCheckedChange = { enabled ->
                                    updating = true
                                    scope.launch {
                                        try {
                                            dao.setDualProfileEntryEnabled(entry.id, enabled, System.currentTimeMillis())
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (_: Exception) {
                                            onNotify("无法更新档案，请重试。")
                                        } finally {
                                            updating = false
                                        }
                                    }
                                },
                                modifier = Modifier.semantics { contentDescription = "启用${entry.category}条目" },
                            )
                            IconButton(onClick = { editing = entry }) {
                                Icon(Icons.Outlined.Edit, contentDescription = "编辑档案条目", tint = VendingCyan)
                            }
                            IconButton(onClick = { deleting = entry }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除档案条目", tint = DangerCrimson)
                            }
                        }
                        Text(entry.content, color = if (entry.enabled) TextPrimary else TextSecondary,
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
    editing?.let { entry ->
        DualProfileEditDialog(
            entry = entry,
            onDismiss = { editing = null },
            onSave = { updated ->
                scope.launch {
                    try {
                        dao.upsertDualProfileEntry(updated.copy(updatedAt = System.currentTimeMillis()))
                        editing = null
                        onNotify("档案条目已更新。")
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        onNotify("更新失败，请重试。")
                    }
                }
            },
        )
    }
    deleting?.let { entry ->
        DeleteConfirmationDialog(
            title = "删除档案条目",
            message = "删除这条「${entry.category}」档案？",
            onDismiss = { deleting = null },
            delete = { dao.deleteDualProfileEntry(entry.id) },
            onDeleted = { deleting = null; onNotify("档案条目已删除。") },
        )
    }
}

private val PROFILE_WEIGHT_OPTIONS = listOf(0 to "普通 (0)", 5 to "重要 (5)", 10 to "核心 (10)")

@Composable
private fun DualProfileEditDialog(
    entry: DualProfileEntryEntity,
    onDismiss: () -> Unit,
    onSave: (DualProfileEntryEntity) -> Unit,
) {
    val categories = if (entry.profileSide == ProfileSide.USER.name) {
        listOf("偏好", "作息", "消费观", "工作学习", "忌讳")
    } else {
        listOf("语癖", "共同记忆", "关系设定", "互动边界", "彩蛋")
    }
    var category by rememberSaveable(entry.id) { mutableStateOf(entry.category.ifBlank { categories.first() }) }
    var content by rememberSaveable(entry.id) { mutableStateOf(entry.content) }
    var weight by rememberSaveable(entry.id) { mutableStateOf(entry.weight) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceElevated,
        title = { Text("编辑档案条目", color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    categories.forEach { option ->
                        FilterChip(category == option, { category = option }, { Text(option) })
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PROFILE_WEIGHT_OPTIONS.forEach { (value, label) ->
                        FilterChip(weight == value, { weight = value }, { Text(label) })
                    }
                }
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it.take(800) },
                    label = { Text("内容") },
                    minLines = 2,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = content.isNotBlank(),
                onClick = { onSave(entry.copy(category = category, content = content.trim(), weight = weight)) },
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = TextSecondary) }
        },
    )
}

@Composable
private fun ProfileEntryForm(dao: NightbookDao, side: ProfileSide, onNotify: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val categories = if (side == ProfileSide.USER) listOf("偏好", "作息", "消费观", "工作学习", "忌讳")
    else listOf("语癖", "共同记忆", "关系设定", "互动边界", "彩蛋")
    var category by rememberSaveable { mutableStateOf(categories.first()) }
    var weight by rememberSaveable { mutableStateOf(0) }
    var content by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        categories.forEach { option -> FilterChip(category == option, { category = option }, { Text(option) }) }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PROFILE_WEIGHT_OPTIONS.forEach { (value, label) ->
            FilterChip(weight == value, { weight = value }, { Text(label) })
        }
    }
    OutlinedTextField(content, { content = it.take(800) }, label = { Text("内容") },
        minLines = 2, maxLines = 5, modifier = Modifier.fillMaxWidth())
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Button(
            enabled = content.isNotBlank() && !saving, onClick = {
                saving = true
                val entry = DualProfileEntryEntity(
                    profileSide = side.name,
                    category = category,
                    content = content.trim(),
                    weight = weight,
                )
                scope.launch {
                    try {
                        dao.upsertDualProfileEntry(entry)
                        content = ""
                        weight = 0
                        onNotify("已录入双档案。")
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        onNotify("录入失败，请重试。")
                    } finally {
                        saving = false
                    }
                }
            },
        ) { Text(if (saving) "录入中" else "录入档案") }
    }
}

@Composable
internal fun NightCovenantPreferencesCard(prefs: AppPrefs, onNotify: (String) -> Unit) {
    var startDate by remember { mutableStateOf(prefs.covenantStartDate) }
    var beerPrice by remember { mutableStateOf(prefs.beerCanPriceYuan) }
    var pickingDate by remember { mutableStateOf(false) }

    NightCard(Modifier.fillMaxWidth(), accentStrip = BeerGold) {
        NightSectionHeader("夜行纪年与啤酒换算", subtitle = "设定「第 1 夜」起始日与啤酒罐参考单价")
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text("「第 1 夜」起始日", color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = if (startDate.isBlank()) "自动按本地最早记录算起" else "已指定：$startDate",
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            if (startDate.isNotBlank()) {
                TextButton(onClick = {
                    prefs.covenantStartDate = ""
                    startDate = ""
                    onNotify("已恢复按最早记录自动编号。")
                }) { Text("自动", color = TextSecondary) }
            }
            TextButton(onClick = { pickingDate = true }) { Text("选择日期", color = VendingCyan) }
        }
        Spacer(Modifier.height(8.dp))
        Text("啤酒基金换算单价（每罐）", color = TextPrimary, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(6.0, 8.0, 12.0, 15.0).forEach { price ->
                FilterChip(
                    selected = kotlin.math.abs(beerPrice - price) < 0.01,
                    onClick = {
                        beerPrice = price
                        prefs.beerCanPriceYuan = price
                        onNotify("啤酒罐参考单价已设为 ¥${price.toInt()}/罐")
                    },
                    label = { Text("¥${price.toInt()}/罐") },
                )
            }
        }
    }
    if (pickingDate) {
        val seed = runCatching { LocalDate.parse(startDate) }.getOrElse { LocalDate.now() }
        NightDatePicker(seed, onDismiss = { pickingDate = false }) { picked ->
            pickingDate = false
            prefs.covenantStartDate = picked.toString()
            startDate = picked.toString()
            onNotify("已将 $picked 设为第 1 夜。")
        }
    }
}

@Composable
internal fun LiveProfilePreview(persona: CharacterPersona, entries: List<DualProfileEntryEntity>) {
    val block = remember(persona, entries) { DualProfileContextBuilder.render(persona, entries) }
    NightCard(Modifier.fillMaxWidth()) {
        NightSectionHeader("大模型实时注入预览")
        Spacer(Modifier.height(10.dp))
        SelectionContainer {
            Text(block, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
    }
}
