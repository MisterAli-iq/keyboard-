package com.example.ui.screens

import com.example.ui.theme.AppIcons

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.IraqiWordEntity
import com.example.data.local.PersonalWordEntity
import com.example.engine.DialectConcept
import com.example.engine.DialectSynonymCatalog
import com.example.engine.LexiconRegion
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ElectricSky

private val iraqiCategories = listOf(
    "الكل",
    "المفضلة",
    "أفعال وتواصل",
    "تحيات",
    "يومية",
    "لهجات عربية",
    "عبارات غربية",
    "فصحى ومعاني",
    "مشاعر",
    "أماكن وأوقات",
    "تعابير",
    "مضافة"
)

private val personalCategories = listOf(
    "الكل",
    "أسماء الأشخاص",
    "أسماء الأماكن",
    "كلمات شخصية",
    "مصطلحات مهنية",
    "كلمات متكررة",
    "اختصارات خاصة"
)

private enum class DictionarySortMode(val label: String) {
    POPULAR("الأكثر شيوعاً"),
    ALPHABETICAL("أبجدياً"),
    FAVORITES("المفضلة أولاً")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DictionariesScreen(
    iraqiWords: List<IraqiWordEntity>,
    personalWords: List<PersonalWordEntity>,
    iraqiDialectEnabled: Boolean,
    onToggleIraqiDialect: (Boolean) -> Unit,
    onAddIraqiWord: (String, String, String) -> Unit,
    onUpdateIraqiWord: (IraqiWordEntity) -> Unit,
    onToggleIraqiFavorite: (IraqiWordEntity) -> Unit,
    onDeleteIraqiWord: (Long) -> Unit,
    onExportIraqiJson: ((String) -> Unit) -> Unit,
    onImportIraqiJson: (String, (Result<Int>) -> Unit) -> Unit,
    onAddPersonalWord: (String, String, String, String) -> Unit,
    onUpdatePersonalWord: (PersonalWordEntity) -> Unit,
    onDeletePersonalWord: (Long) -> Unit,
    onShowMessage: (String) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedIraqiCategory by remember { mutableStateOf("الكل") }
    var selectedPersonalCategory by remember { mutableStateOf("الكل") }
    var selectedRegion by remember { mutableStateOf(LexiconRegion.ALL) }
    var sortMode by remember { mutableStateOf(DictionarySortMode.POPULAR) }

    var showIraqiDialog by remember { mutableStateOf(false) }
    var editingIraqiWord by remember { mutableStateOf<IraqiWordEntity?>(null) }

    var showPersonalDialog by remember { mutableStateOf(false) }
    var editingPersonalWord by remember { mutableStateOf<PersonalWordEntity?>(null) }

    var showImportJsonDialog by remember { mutableStateOf(false) }
    var jsonImportInput by remember { mutableStateOf("") }
    val clipboardManager = LocalClipboardManager.current

    val filteredIraqi = remember(iraqiWords, searchQuery, selectedIraqiCategory, sortMode) {
        val filtered = iraqiWords.filter { item ->
            val matchesCat = when (selectedIraqiCategory) {
                "الكل" -> true
                "المفضلة" -> item.isFavorite
                else -> item.category == selectedIraqiCategory
            }
            val q = searchQuery.trim()
            val matchesSearch = q.isEmpty() ||
                item.word.contains(q, ignoreCase = true) ||
                item.meaning.contains(q, ignoreCase = true) ||
                DialectSynonymCatalog.lookupDisplaySummary(item.word)?.let { sum ->
                    sum.msa.any { it.contains(q, ignoreCase = true) } ||
                        sum.similar.any { it.contains(q, ignoreCase = true) } ||
                        sum.otherDialects.any { it.contains(q, ignoreCase = true) } ||
                        sum.english.contains(q, ignoreCase = true)
                } == true
            matchesCat && matchesSearch
        }
        when (sortMode) {
            DictionarySortMode.POPULAR -> filtered.sortedWith(
                compareByDescending<IraqiWordEntity> { it.isFavorite }
                    .thenByDescending { it.frequency }
                    .thenBy { it.word }
            )
            DictionarySortMode.ALPHABETICAL -> filtered.sortedBy { it.word }
            DictionarySortMode.FAVORITES -> filtered.sortedWith(
                compareByDescending<IraqiWordEntity> { it.isFavorite }
                    .thenBy { it.category }
                    .thenByDescending { it.frequency }
            )
        }
    }

    val filteredPersonal = remember(personalWords, searchQuery, selectedPersonalCategory) {
        personalWords.filter { item ->
            val matchesCat = selectedPersonalCategory == "الكل" || item.category == selectedPersonalCategory
            val q = searchQuery.trim()
            val matchesSearch = q.isEmpty() ||
                item.word.contains(q, ignoreCase = true) ||
                item.shortcut.contains(q, ignoreCase = true) ||
                item.notes.contains(q, ignoreCase = true)
            matchesCat && matchesSearch
        }
    }

    val filteredConcepts = remember(searchQuery, selectedRegion) {
        DialectSynonymCatalog.filterConcepts(searchQuery, selectedRegion)
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
        ) {
            SecondaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = {
                        Text(
                            "القاموس (${iraqiWords.size})",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.testTag("tab_iraqi_dict")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = {
                        Text(
                            "قاموسي (${personalWords.size})",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.testTag("tab_personal_dict")
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = {
                        Text(
                            "اللهجات والفصحى",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.testTag("tab_dialect_explorer")
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (selectedTab == 0) {
                    item(key = "header_iraqi_controls", contentType = "header") {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "القاموس العراقي والعربي الشامل",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            "يقترح العراقي والفصحى واللهجات العربية والغربية ويحميها من التصحيح الخاطئ",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = iraqiDialectEnabled,
                                        onCheckedChange = onToggleIraqiDialect,
                                        modifier = Modifier.testTag("switch_iraqi_dialect")
                                    )
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            onExportIraqiJson { json ->
                                                clipboardManager.setText(AnnotatedString(json))
                                                onShowMessage("تم نسخ القاموس بصيغة JSON إلى الحافظة")
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(AppIcons.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("تصدير JSON")
                                    }
                                    OutlinedButton(
                                        onClick = { showImportJsonDialog = true },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(AppIcons.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("استيراد JSON")
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "search_bar", contentType = "search") {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                when (selectedTab) {
                                    0 -> "ابحث بالكلمة أو الفصحى أو المرادف أو الإنجليزية..."
                                    1 -> "ابحث في قاموسك الخاص..."
                                    else -> "ابحث مثل: اكلك، احجي، أريد، بزاف، موبايل..."
                                }
                            )
                        },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dict_search_field")
                    )
                }

                item(key = "category_filters", contentType = "filters") {
                    when (selectedTab) {
                        0 -> {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    iraqiCategories.forEach { cat ->
                                        FilterChip(
                                            selected = selectedIraqiCategory == cat,
                                            onClick = { selectedIraqiCategory = cat },
                                            label = { Text(cat) }
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "الترتيب:",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    DictionarySortMode.entries.forEach { mode ->
                                        FilterChip(
                                            selected = sortMode == mode,
                                            onClick = { sortMode = mode },
                                            label = { Text(mode.label) }
                                        )
                                    }
                                }
                            }
                        }
                        1 -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                personalCategories.forEach { cat ->
                                    FilterChip(
                                        selected = selectedPersonalCategory == cat,
                                        onClick = { selectedPersonalCategory = cat },
                                        label = { Text(cat) }
                                    )
                                }
                            }
                        }
                        else -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LexiconRegion.entries.forEach { region ->
                                    FilterChip(
                                        selected = selectedRegion == region,
                                        onClick = { selectedRegion = region },
                                        label = { Text(region.labelAr) }
                                    )
                                }
                            }
                        }
                    }
                }

                when (selectedTab) {
                    0 -> {
                        if (filteredIraqi.isEmpty()) {
                            item(key = "empty_iraqi", contentType = "empty") {
                                EmptyStateCard("لا توجد كلمات مطابقة في القاموس")
                            }
                        } else {
                            items(
                                items = filteredIraqi,
                                key = { "iraqi_${it.id}" },
                                contentType = { "iraqi_word" }
                            ) { word ->
                                IraqiWordCard(
                                    item = word,
                                    onCopyWord = {
                                        clipboardManager.setText(AnnotatedString(word.word))
                                        onShowMessage("تم نسخ \"${word.word}\"")
                                    },
                                    onToggleFavorite = { onToggleIraqiFavorite(word) },
                                    onEdit = {
                                        editingIraqiWord = word
                                        showIraqiDialog = true
                                    },
                                    onDelete = { onDeleteIraqiWord(word.id) }
                                )
                            }
                        }
                    }
                    1 -> {
                        if (filteredPersonal.isEmpty()) {
                            item(key = "empty_personal", contentType = "empty") {
                                EmptyStateCard("قاموسك الخاص فارغ.\nأضف أسماء الأشخاص أو الأماكن أو الاختصارات لتُقترح أثناء الكتابة.")
                            }
                        } else {
                            items(
                                items = filteredPersonal,
                                key = { "personal_${it.id}" },
                                contentType = { "personal_word" }
                            ) { word ->
                                PersonalWordCard(
                                    item = word,
                                    onEdit = {
                                        editingPersonalWord = word
                                        showPersonalDialog = true
                                    },
                                    onDelete = { onDeletePersonalWord(word.id) }
                                )
                            }
                        }
                    }
                    else -> {
                        if (filteredConcepts.isEmpty()) {
                            item(key = "empty_concepts", contentType = "empty") {
                                EmptyStateCard("لا توجد نتائج مطابقة في دليل اللهجات والفصحى")
                            }
                        } else {
                            items(
                                items = filteredConcepts,
                                key = { "concept_${it.id}" },
                                contentType = { "concept_card" }
                            ) { concept ->
                                DialectConceptCard(
                                    concept = concept,
                                    onCopyText = { text ->
                                        clipboardManager.setText(AnnotatedString(text))
                                        onShowMessage("تم نسخ \"$text\"")
                                    },
                                    onSaveToPersonal = { text ->
                                        onAddPersonalWord(text, "", "كلمات متكررة", concept.english)
                                        onShowMessage("تمت إضافة \"$text\" إلى قاموسي الخاص")
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (selectedTab != 2) {
            FloatingActionButton(
                onClick = {
                    if (selectedTab == 0) {
                        editingIraqiWord = null
                        showIraqiDialog = true
                    } else {
                        editingPersonalWord = null
                        showPersonalDialog = true
                    }
                },
                containerColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(18.dp)
                    .testTag("fab_add_dict_word")
            ) {
                Icon(Icons.Default.Add, contentDescription = "إضافة كلمة")
            }
        }
    }

    if (showIraqiDialog) {
        IraqiWordEditDialog(
            initial = editingIraqiWord,
            onDismiss = { showIraqiDialog = false },
            onSave = { word, meaning, cat ->
                val existing = editingIraqiWord
                if (existing == null) {
                    onAddIraqiWord(word, meaning, cat)
                    onShowMessage("تمت إضافة \"$word\" إلى القاموس")
                } else {
                    onUpdateIraqiWord(existing.copy(word = word, meaning = meaning, category = cat))
                    onShowMessage("تم تحديث الكلمة")
                }
                showIraqiDialog = false
            }
        )
    }

    if (showPersonalDialog) {
        PersonalWordEditDialog(
            initial = editingPersonalWord,
            onDismiss = { showPersonalDialog = false },
            onSave = { word, shortcut, cat, notes ->
                val existing = editingPersonalWord
                if (existing == null) {
                    onAddPersonalWord(word, shortcut, cat, notes)
                    onShowMessage("تمت إضافة \"$word\" إلى قاموسي الخاص")
                } else {
                    onUpdatePersonalWord(
                        existing.copy(word = word, shortcut = shortcut, category = cat, notes = notes)
                    )
                    onShowMessage("تم تحديث الكلمة الشخصية")
                }
                showPersonalDialog = false
            }
        )
    }

    if (showImportJsonDialog) {
        AlertDialog(
            onDismissRequest = { showImportJsonDialog = false },
            title = { Text("استيراد كلمات القاموس (JSON)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "الصق مصفوفة JSON مثل: [{\"word\":\"خوش\",\"meaning\":\"جيد\",\"category\":\"يومية\"}]",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = jsonImportInput,
                        onValueChange = { jsonImportInput = it },
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onImportIraqiJson(jsonImportInput) { res ->
                        res.onSuccess { count ->
                            onShowMessage("تم استيراد $count كلمة جديدة بنجاح")
                            jsonImportInput = ""
                            showImportJsonDialog = false
                        }.onFailure {
                            onShowMessage("صيغة JSON غير صالحة")
                        }
                    }
                }) { Text("استيراد") }
            },
            dismissButton = {
                TextButton(onClick = { showImportJsonDialog = false }) { Text("إلغاء") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IraqiWordCard(
    item: IraqiWordEntity,
    onCopyWord: () -> Unit,
    onToggleFavorite: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val summary = remember(item.word) { DialectSynonymCatalog.lookupDisplaySummary(item.word) }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(item.word, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Surface(
                        color = ChampagneGold.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = item.category,
                            color = ChampagneGold,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (item.meaning.isNotBlank()) {
                    Text(
                        text = item.meaning,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (summary != null) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (summary.msa.isNotEmpty()) {
                            SummaryPill("فصحى: ${summary.msa.joinToString("، ")}", MaterialTheme.colorScheme.primary)
                        }
                        if (summary.similar.isNotEmpty()) {
                            SummaryPill("مشابه: ${summary.similar.joinToString("، ")}", ElectricSky)
                        }
                        if (summary.otherDialects.isNotEmpty()) {
                            SummaryPill("لهجات: ${summary.otherDialects.take(2).joinToString("، ")}", Color(0xFFF59E0B))
                        }
                        if (summary.english.isNotEmpty()) {
                            SummaryPill("EN: ${summary.english}", Color(0xFF10B981))
                        }
                    }
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Row {
                    IconButton(onClick = onCopyWord) {
                        Icon(
                            AppIcons.ContentCopy,
                            contentDescription = "نسخ",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onToggleFavorite) {
                        Icon(
                            imageVector = if (item.isFavorite) Icons.Filled.Star else AppIcons.Outlined.StarBorder,
                            contentDescription = "مفضلة",
                            tint = if (item.isFavorite) ChampagneGold else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Default.Edit, contentDescription = "تعديل", tint = ElectricSky)
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "حذف", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DialectConceptCard(
    concept: DialectConcept,
    onCopyText: (String) -> Unit,
    onSaveToPersonal: (String) -> Unit
) {
    val primaryMsa = concept.msa.firstOrNull().orEmpty()
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = primaryMsa,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = concept.category,
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Row {
                    IconButton(onClick = { onCopyText(primaryMsa) }) {
                        Icon(AppIcons.ContentCopy, contentDescription = "نسخ", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { onSaveToPersonal(primaryMsa) }) {
                        Icon(Icons.Default.Add, contentDescription = "إضافة لقاموسي", tint = ElectricSky)
                    }
                }
            }

            if (concept.iraqi.isNotEmpty()) {
                Text(
                    text = "عراقي: ${concept.iraqi.joinToString(" • ")}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ChampagneGold,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (concept.dialects.isNotEmpty()) {
                Text(
                    text = "لهجات أخرى: ${concept.dialects.joinToString(" • ")}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (concept.similar.isNotEmpty()) {
                Text(
                    text = "كلمات مشابهة: ${concept.similar.joinToString(" • ")}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ElectricSky
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (concept.western.isNotEmpty()) {
                    SummaryPill("غربي: ${concept.western.joinToString("، ")}", Color(0xFFF59E0B))
                }
                SummaryPill("EN: ${concept.english}", Color(0xFF10B981))
            }
        }
    }
}

@Composable
private fun SummaryPill(text: String, tint: Color) {
    Surface(
        color = tint.copy(alpha = 0.12f),
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = text,
            color = tint,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun PersonalWordCard(
    item: PersonalWordEntity,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(item.word, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Surface(
                        color = ElectricSky.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = item.category,
                            color = ElectricSky,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (item.shortcut.isNotBlank()) {
                    Text(
                        text = "الاختصار: ${item.shortcut}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (item.notes.isNotBlank()) {
                    Text(
                        text = item.notes,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Default.Edit, contentDescription = "تعديل", tint = ElectricSky)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "حذف", tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun EmptyStateCard(message: String) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(24.dp)
        )
    }
}

@Composable
private fun IraqiWordEditDialog(
    initial: IraqiWordEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var word by remember { mutableStateOf(initial?.word ?: "") }
    var meaning by remember { mutableStateOf(initial?.meaning ?: "") }
    var category by remember { mutableStateOf(initial?.category ?: "مضافة") }
    val selectableCats = iraqiCategories.filter { it != "الكل" && it != "المفضلة" }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "إضافة كلمة إلى القاموس" else "تعديل الكلمة") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = word,
                    onValueChange = { word = it },
                    label = { Text("الكلمة أو التعبير") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_iraqi_word")
                )
                OutlinedTextField(
                    value = meaning,
                    onValueChange = { meaning = it },
                    label = { Text("المعنى / الفصحى (اختياري)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_iraqi_meaning")
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    selectableCats.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = word.isNotBlank(),
                onClick = { onSave(word, meaning, category) },
                modifier = Modifier.testTag("btn_confirm_iraqi_word")
            ) { Text("حفظ") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}

@Composable
private fun PersonalWordEditDialog(
    initial: PersonalWordEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit
) {
    var word by remember { mutableStateOf(initial?.word ?: "") }
    var shortcut by remember { mutableStateOf(initial?.shortcut ?: "") }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    var category by remember { mutableStateOf(initial?.category ?: "كلمات شخصية") }
    val selectableCats = personalCategories.filter { it != "الكل" }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "إضافة إلى قاموسي الخاص" else "تعديل الكلمة") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = word,
                    onValueChange = { word = it },
                    label = { Text("الكلمة / الاسم / العبارة") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_personal_word")
                )
                OutlinedTextField(
                    value = shortcut,
                    onValueChange = { shortcut = it },
                    label = { Text("الاختصار السريع (اختياري، مثل: omw أو سل)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("ملاحظة (اختياري)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    selectableCats.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = word.isNotBlank(),
                onClick = { onSave(word, shortcut, category, notes) },
                modifier = Modifier.testTag("btn_confirm_personal_word")
            ) { Text("حفظ") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}
