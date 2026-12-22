package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.ui.BgObsidian
import com.nazuna.nightbook.ui.DangerCrimson
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.components.NightDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun DeleteConfirmationDialog(
    title: String,
    message: String,
    onDismiss: () -> Unit,
    delete: suspend () -> Unit,
    onDeleted: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var deleting by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    NightDialog(
        title = title,
        onDismiss = { if (!deleting) onDismiss() },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !deleting) {
                Text("取消", color = TextSecondary)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    deleting = true
                    failed = false
                    scope.launch {
                        try {
                            delete()
                            onDeleted()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            failed = true
                        } finally {
                            deleting = false
                        }
                    }
                },
                enabled = !deleting,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = DangerCrimson, contentColor = BgObsidian),
            ) {
                Text(if (deleting) "正在删除…" else "删除")
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(message, color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
            if (failed) {
                Text("删除失败，请重试。", color = DangerCrimson, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
