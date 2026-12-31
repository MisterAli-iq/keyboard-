package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.TextShortcut

@Composable
fun ShortcutsScreen(
    shortcuts: List<TextShortcut>,
    shortcutsEnabled: Boolean,
    autoExpandOnSpaceOrEnter: Boolean,
    onToggleShortcutsEnabled: (Boolean) -> Unit,
    onToggleAutoExpand: (Boolean) -> Unit,
    onSaveShortcut: (trigger: String, expansion: String, existingId: String?) -> Unit,
    onDeleteShortcut: (id: String) -> Unit,
    onResetDefaults: () -> Unit,
    onClearAll: () -> Unit,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var topOverflowExpanded by remember { mutableStateOf(false) }
    var showEditorDialog by remember { mutableStateOf(false) }
    var editingShortcut by remember { mutableStateOf<TextShortcut?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val filteredShortcuts = remember(shortcuts, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) shortcuts
        else shortcuts.filter {
            it.trigger.contains(q, ignoreCase = true) ||
                it.expansion.contains(q, ignoreCase = true)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("shortcuts_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
        ) {
            // Header bar matching the clean Arabic shortcuts layout
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("btn_shortcuts_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "رجوع"
                        )
                    }
                    Text(
                        text = "إعدادات الإختصارات",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Box {
                        IconButton(
                            onClick = { topOverflowExpanded = true },
                            modifier = Modifier.testTag("btn_shortcuts_overflow")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "خيارات الاختصارات"
                            )
                        }
                        DropdownMenu(
                            expanded = topOverflowExpanded,
                            onDismissRequest = { topOverflowExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("إضافة إختصار جديد") },
                                leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                                onClick = {
                                    topOverflowExpanded = false
                                    editingShortcut = null
                                    showEditorDialog = true
                                },
                                modifier = Modifier.testTag("menu_shortcuts_add")
                            )
                            DropdownMenuItem(
                                text = { Text("استعادة الاختصارات الافتراضية") },
                                leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                                onClick = {
                                    topOverflowExpanded = false
                                    onResetDefaults()
                                    onShowMessage("تمت استعادة الاختصارات الافتراضية")
                                },
                                modifier = Modifier.testTag("menu_shortcuts_reset")
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "حذف جميع الاختصارات",
                                        color = MaterialTheme.colorScheme.error
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    topOverflowExpanded = false
                                    showClearConfirm = true
                                },
                                modifier = Modifier.testTag("menu_shortcuts_clear_all")
                            )
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("shortcuts_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Quick Settings Card (matches Screenshot 1 controls directly inside the screen too)
                item(key = "shortcuts_quick_settings") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onToggleShortcutsEnabled(!shortcutsEnabled) }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "تفعيل الإختصارات",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Checkbox(
                                    checked = shortcutsEnabled,
                                    onCheckedChange = onToggleShortcutsEnabled,
                                    modifier = Modifier.testTag("checkbox_shortcuts_enabled")
                                )
                            }
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = shortcutsEnabled) {
                                        onToggleAutoExpand(!autoExpandOnSpaceOrEnter)
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "مفتاح المسافة او الإرسال لإدخال الإختصار تلقائياً",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (shortcutsEnabled) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                Checkbox(
                                    checked = autoExpandOnSpaceOrEnter,
                                    enabled = shortcutsEnabled,
                                    onCheckedChange = onToggleAutoExpand,
                                    modifier = Modifier.testTag("checkbox_shortcuts_auto_expand")
                                )
                            }
                        }
                    }
                }

                // Search bar for quick filtering
                item(key = "shortcuts_search") {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_shortcuts_search"),
                        placeholder = { Text("ابحث في الاختصارات (${shortcuts.size})...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "مسح البحث")
                                }
                            }
                        } else null,
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp)
                    )
                }

                if (filteredShortcuts.isEmpty()) {
                    item(key = "shortcuts_empty") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (shortcuts.isEmpty()) "لا توجد اختصارات حالياً" else "لا توجد نتائج مطابقة",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "اضغط على زر الإضافة (+) لإنشاء اختصار جديد أو استعد الاختصارات الافتراضية.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (shortcuts.isEmpty()) {
                                    OutlinedButton(
                                        onClick = {
                                            onResetDefaults()
                                            onShowMessage("تمت استعادة الاختصارات الافتراضية")
                                        },
                                        modifier = Modifier.testTag("btn_shortcuts_empty_reset")
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("استعادة الاختصارات الافتراضية")
                                    }
                                }
                            }
                        }
                    }
                } else {
                    items(
                        items = filteredShortcuts,
                        key = { it.id }
                    ) { shortcut ->
                        ShortcutCardItem(
                            shortcut = shortcut,
                            onEdit = {
                                editingShortcut = shortcut
                                showEditorDialog = true
                            },
                            onDelete = {
                                onDeleteShortcut(shortcut.id)
                                onShowMessage("تم حذف الاختصار «${shortcut.trigger}»")
                            }
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = {
                editingShortcut = null
                showEditorDialog = true
            },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .testTag("fab_add_shortcut")
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = "إضافة إختصار"
            )
        }
    }

    if (showEditorDialog) {
        ShortcutEditorDialog(
            initial = editingShortcut,
            onDismiss = {
                showEditorDialog = false
                editingShortcut = null
            },
            onSave = { trigger, expansion ->
                onSaveShortcut(trigger, expansion, editingShortcut?.id)
                onShowMessage(
                    if (editingShortcut == null) "تمت إضافة الاختصار «$trigger»"
                    else "تم تحديث الاختصار «$trigger»"
                )
                showEditorDialog = false
                editingShortcut = null
            }
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("حذف جميع الاختصارات؟") },
            text = { Text("سيتم حذف جميع الاختصارات المحفوظة. يمكنك استعادة الاختصارات الافتراضية في أي وقت.") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirm = false
                        onClearAll()
                        onShowMessage("تم حذف جميع الاختصارات")
                    },
                    modifier = Modifier.testTag("btn_confirm_clear_shortcuts")
                ) {
                    Text("حذف الكل")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("إلغاء")
                }
            }
        )
    }
}

@Composable
private fun ShortcutCardItem(
    shortcut: TextShortcut,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        shadowElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
            .testTag("shortcut_card_${shortcut.trigger}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.testTag("shortcut_menu_${shortcut.trigger}")
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "خيارات الاختصار ${shortcut.trigger}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("تعديل") },
                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onEdit()
                        },
                        modifier = Modifier.testTag("shortcut_edit_${shortcut.trigger}")
                    )
                    DropdownMenuItem(
                        text = { Text("حذف", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                        modifier = Modifier.testTag("shortcut_delete_${shortcut.trigger}")
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = shortcut.expansion,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = shortcut.trigger,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ShortcutEditorDialog(
    initial: TextShortcut?,
    onDismiss: () -> Unit,
    onSave: (trigger: String, expansion: String) -> Unit
) {
    var trigger by remember(initial) { mutableStateOf(initial?.trigger.orEmpty()) }
    var expansion by remember(initial) { mutableStateOf(initial?.expansion.orEmpty()) }
    val canSave = trigger.trim().isNotEmpty() && expansion.trim().isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("dialog_shortcut_editor"),
        title = {
            Text(
                text = if (initial == null) "إضافة إختصار جديد" else "تعديل الإختصار",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = trigger,
                    onValueChange = { trigger = it },
                    label = { Text("الاختصار (ما تكتبه)") },
                    placeholder = { Text("مثال: هاذه أو يا الله") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_shortcut_trigger")
                )
                OutlinedTextField(
                    value = expansion,
                    onValueChange = { expansion = it },
                    label = { Text("النص الكامل (البديل)") },
                    placeholder = { Text("مثال: هَذه أو يااللّة") },
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_shortcut_expansion")
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "عند كتابة الاختصار ثم الضغط على المسافة أو الإرسال سيتم استبداله تلقائياً بالنص الكامل.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(trigger.trim(), expansion.trim()) },
                enabled = canSave,
                modifier = Modifier.testTag("btn_save_shortcut")
            ) {
                Text("حفظ")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("btn_cancel_shortcut")
            ) {
                Text("إلغاء")
            }
        }
    )
}
