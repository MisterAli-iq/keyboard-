package com.example.ui.screens

import com.example.ui.theme.AppIcons

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.ClipboardEntity
import com.example.data.repository.ClipboardOrdering
import com.example.ui.CloudSyncStatus
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.EmeraldSuccess
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private sealed interface AppClipConfirmAction {
    data class Delete(val item: ClipboardEntity) : AppClipConfirmAction
    data class Pin(val item: ClipboardEntity) : AppClipConfirmAction
    data class Unpin(val item: ClipboardEntity) : AppClipConfirmAction
}

@Composable
fun ClipboardScreen(
    items: List<ClipboardEntity>,
    userEmail: String = "",
    syncStatus: CloudSyncStatus = CloudSyncStatus(),
    onSyncNow: () -> Unit = {},
    onAddManualClip: (String) -> Unit,
    onTogglePin: (ClipboardEntity) -> Unit,
    onDelete: (Long) -> Unit,
    onClearUnpinned: () -> Unit,
    onClearAll: () -> Unit,
    onShowMessage: (String) -> Unit,
    onOpenFillChat: (() -> Unit)? = null
) {
    var searchQuery by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }
    var showClearAllConfirm by remember { mutableStateOf(false) }
    var pendingItemConfirm by remember { mutableStateOf<AppClipConfirmAction?>(null) }
    var manualText by remember { mutableStateOf("") }
    val clipboardManager = LocalClipboardManager.current
    val dateFormat = remember { SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault()) }

    val filtered = remember(items, searchQuery) {
        val ordered = ClipboardOrdering.sortForDisplay(items)
        val q = searchQuery.trim()
        if (q.isEmpty()) ordered else ordered.filter { it.text.contains(q, ignoreCase = true) }
    }
    val filteredRows = remember(filtered) { filtered.chunked(2) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "الحافظة المحلية والسحابية",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    if (onOpenFillChat != null) {
                        Button(
                            onClick = onOpenFillChat,
                            modifier = Modifier.testTag("btn_clipboard_open_fill_chat")
                        ) {
                            Text("تعبئة الحافظة")
                        }
                    }
                }
            }

            if (userEmail.isNotBlank()) {
                item {
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (syncStatus.isSyncing) AppIcons.CloudSync else AppIcons.CloudDone,
                                    contentDescription = null,
                                    tint = EmeraldSuccess
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = "مزامنة سحابية نشطة",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = userEmail,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            OutlinedButton(onClick = onSyncNow, enabled = !syncStatus.isSyncing) {
                                Text("مزامنة")
                            }
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("ابحث داخل سجل الحافظة...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (items.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                onClearUnpinned()
                                onShowMessage("تم مسح العناصر غير المثبتة")
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(AppIcons.CleaningServices, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("مسح غير المثبت")
                        }
                        OutlinedButton(
                            onClick = { showClearAllConfirm = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(AppIcons.DeleteSweep, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("مسح الكل", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "سجل الحافظة فارغ.\nكل نص تنسخه أثناء استخدام لوحة المفاتيح يُحفظ هنا محلياً بأمان.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp)
                        )
                    }
                }
            } else {
                items(
                    items = filteredRows,
                    key = { pair -> pair.joinToString("_") { it.id.toString() } },
                    contentType = { "clipboard_square_row" }
                ) { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEach { item ->
                            val formattedTime = remember(item.timestamp) {
                                dateFormat.format(Date(item.timestamp))
                            }
                            Card(
                                shape = MaterialTheme.shapes.medium,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .let {
                                        if (item.isPinned) {
                                            it.border(1.4.dp, ChampagneGold.copy(alpha = 0.7f), MaterialTheme.shapes.medium)
                                        } else {
                                            it.border(
                                                0.8.dp,
                                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                                MaterialTheme.shapes.medium
                                            )
                                        }
                                    }
                                    .testTag("app_clipboard_square_card_${item.id}")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = item.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 5,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f)
                                    )
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            text = formattedTime,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceEvenly,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            IconButton(onClick = {
                                                clipboardManager.setText(AnnotatedString(item.text))
                                                onShowMessage("تم النسخ إلى الحافظة")
                                            }) {
                                                Icon(
                                                    AppIcons.ContentCopy,
                                                    contentDescription = "نسخ",
                                                    modifier = Modifier.size(19.dp)
                                                )
                                            }
                                            IconButton(onClick = {
                                                pendingItemConfirm = if (item.isPinned) {
                                                    AppClipConfirmAction.Unpin(item)
                                                } else {
                                                    AppClipConfirmAction.Pin(item)
                                                }
                                            }) {
                                                Icon(
                                                    imageVector = if (item.isPinned) AppIcons.PushPin else AppIcons.Outlined.PushPin,
                                                    contentDescription = if (item.isPinned) "إلغاء التثبيت" else "تثبيت",
                                                    tint = if (item.isPinned) ChampagneGold else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                            }
                                            IconButton(onClick = { pendingItemConfirm = AppClipConfirmAction.Delete(item) }) {
                                                Icon(
                                                    Icons.Default.Delete,
                                                    contentDescription = "حذف",
                                                    tint = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showAddDialog = true },
            containerColor = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
                .testTag("fab_add_clip")
        ) {
            Icon(Icons.Default.Add, contentDescription = "إضافة نص للحافظة")
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("حفظ نص جديد في الحافظة") },
            text = {
                OutlinedTextField(
                    value = manualText,
                    onValueChange = { manualText = it },
                    label = { Text("النص") },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = manualText.isNotBlank(),
                    onClick = {
                        onAddManualClip(manualText)
                        manualText = ""
                        showAddDialog = false
                    }
                ) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("إلغاء") }
            }
        )
    }

    if (showClearAllConfirm) {
        AlertDialog(
            onDismissRequest = { showClearAllConfirm = false },
            title = { Text("مسح كامل الحافظة؟") },
            text = { Text("سيتم حذف جميع النصوص المحفوظة بما فيها المثبتة.") },
            confirmButton = {
                Button(onClick = {
                    onClearAll()
                    showClearAllConfirm = false
                    onShowMessage("تم مسح سجل الحافظة بالكامل")
                }) { Text("مسح الكل") }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllConfirm = false }) { Text("إلغاء") }
            }
        )
    }

    pendingItemConfirm?.let { action ->
        val (title, message) = when (action) {
            is AppClipConfirmAction.Delete -> "تأكيد الحذف" to "هل تريد حذف هذا النص من الحافظة؟"
            is AppClipConfirmAction.Pin -> "تأكيد التثبيت" to "هل تريد تثبيت هذا النص في الحافظة؟"
            is AppClipConfirmAction.Unpin -> "تأكيد إلغاء التثبيت" to "هل تريد إلغاء تثبيت هذا النص من الحافظة؟"
        }
        AlertDialog(
            onDismissRequest = { pendingItemConfirm = null },
            title = { Text(title) },
            text = { Text(message) },
            confirmButton = {
                Button(onClick = {
                    when (action) {
                        is AppClipConfirmAction.Delete -> {
                            onDelete(action.item.id)
                            onShowMessage("تم حذف النص")
                        }
                        is AppClipConfirmAction.Pin -> {
                            onTogglePin(action.item)
                            onShowMessage("تم تثبيت النص")
                        }
                        is AppClipConfirmAction.Unpin -> {
                            onTogglePin(action.item)
                            onShowMessage("تم إلغاء تثبيت النص")
                        }
                    }
                    pendingItemConfirm = null
                }) { Text("تأكيد") }
            },
            dismissButton = {
                TextButton(onClick = { pendingItemConfirm = null }) { Text("إلغاء") }
            }
        )
    }
}
