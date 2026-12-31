package com.example.ime

import com.example.ui.theme.AppIcons

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.KeyboardLanguage
import com.example.engine.InkModelState
import com.example.engine.InkPoint
import com.example.ui.theme.CairoFontFamily
import com.example.ui.theme.ElectricSky
import kotlinx.coroutines.delay

@Composable
fun HandwritingPadPanel(
    language: KeyboardLanguage,
    palette: KeyboardThemePalette,
    modelState: InkModelState,
    callbacks: ImeActionCallbacks,
    onToggleLanguage: () -> Unit,
    onSwitchToOverlay: () -> Unit,
    onBackToKeys: () -> Unit
) {
    val strokes = remember { mutableStateListOf<List<InkPoint>>() }
    var currentStroke by remember { mutableStateOf<List<InkPoint>>(emptyList()) }
    var candidates by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(strokes.size, language) {
        if (strokes.isEmpty()) {
            candidates = emptyList()
        } else {
            delay(380)
            val (cands, _) = callbacks.onRecognizeHandwriting(strokes.toList(), language)
            candidates = cands
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.panelSurfaceColor)
            .padding(6.dp)
            .testTag("handwriting_pad_panel")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconButton(onClick = onBackToKeys, modifier = Modifier.size(34.dp)) {
                Icon(AppIcons.Keyboard, contentDescription = "عودة للكيبورد", tint = palette.accentColor)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.accentColor.copy(alpha = 0.16f))
                    .clickable { onToggleLanguage() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (language == KeyboardLanguage.ARABIC) "خط: عربي" else "Ink: EN",
                    color = palette.accentColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = CairoFontFamily
                )
            }

            if (modelState == InkModelState.NOT_DOWNLOADED) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(ElectricSky.copy(alpha = 0.16f))
                        .clickable { callbacks.onDownloadInkModel(language) }
                        .padding(horizontal = 7.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(AppIcons.Download, contentDescription = null, tint = ElectricSky, modifier = Modifier.size(13.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("تنزيل ML Kit", color = ElectricSky, fontSize = 10.sp, fontFamily = CairoFontFamily)
                }
            } else if (modelState == InkModelState.DOWNLOADING) {
                Text("جارٍ التحميل...", color = ElectricSky, fontSize = 10.sp, fontFamily = CairoFontFamily)
            }

            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(candidates) { cand ->
                    Surface(
                        color = palette.accentColor.copy(alpha = 0.22f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .clickable {
                                formatHandwritingInsertion(cand)?.let(callbacks.onKeyText)
                                strokes.clear()
                                candidates = emptyList()
                            }
                            .testTag("handwriting_candidate_chip")
                    ) {
                        Text(
                            text = cand,
                            color = palette.keyTextColor,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = CairoFontFamily,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Text(
                text = "فوق الكيبورد",
                color = palette.keyTextColor.copy(alpha = 0.78f),
                fontSize = 10.sp,
                fontFamily = CairoFontFamily,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.specialKeyColor)
                    .clickable { onSwitchToOverlay() }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.backgroundColor)
                .border(1.dp, palette.accentColor.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
        ) {
            if (strokes.isEmpty() && currentStroke.isEmpty()) {
                Text(
                    text = if (language == KeyboardLanguage.ARABIC) {
                        "اكتب بالإصبع هنا (مساحة كتابة مستقلة)"
                    } else {
                        "Write by finger here (Dedicated Pad)"
                    },
                    color = palette.hintTextColor,
                    fontSize = 13.sp,
                    fontFamily = CairoFontFamily,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            InkStrokeCanvas(
                strokes = strokes,
                currentStroke = currentStroke,
                strokeColor = palette.accentColor,
                onStrokeStart = { pt -> currentStroke = listOf(pt) },
                onStrokeMove = { pt -> currentStroke = currentStroke + pt },
                onStrokeEnd = {
                    if (currentStroke.isNotEmpty()) {
                        strokes.add(currentStroke)
                    }
                    currentStroke = emptyList()
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PadActionButton("مسح", Modifier.weight(1f), palette.keyTextColor, palette.specialKeyColor) {
                strokes.clear()
                candidates = emptyList()
            }
            PadActionButton("مسافة", Modifier.weight(1.4f), palette.keyTextColor, palette.specialKeyColor) {
                val inserted = candidates.firstOrNull()?.let { formatHandwritingInsertion(it) }
                if (inserted != null) {
                    callbacks.onKeyText(inserted)
                } else {
                    callbacks.onSpace()
                }
                strokes.clear()
                candidates = emptyList()
            }
            PadActionButton("إدراج ✓", Modifier.weight(1.2f), palette.accentColor, palette.accentColor.copy(alpha = 0.16f)) {
                candidates.firstOrNull()?.let { first ->
                    formatHandwritingInsertion(first)?.let(callbacks.onKeyText)
                }
                strokes.clear()
                candidates = emptyList()
            }
            IconButton(onClick = { callbacks.onBackspace(true) }, modifier = Modifier.size(36.dp)) {
                Icon(AppIcons.AutoMirrored.Backspace, contentDescription = "حذف", tint = palette.keyTextColor)
            }
            IconButton(onClick = callbacks.onEnter, modifier = Modifier.size(36.dp)) {
                Icon(AppIcons.AutoMirrored.KeyboardReturn, contentDescription = "إدخال", tint = palette.accentColor)
            }
        }
    }
}

@Composable
fun HandwritingOverlayArea(
    language: KeyboardLanguage,
    accentColor: Color,
    modelState: InkModelState,
    callbacks: ImeActionCallbacks,
    onCloseOverlay: () -> Unit
) {
    val strokes = remember { mutableStateListOf<List<InkPoint>>() }
    var currentStroke by remember { mutableStateOf<List<InkPoint>>(emptyList()) }
    var candidates by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(strokes.size, language) {
        if (strokes.isEmpty()) {
            candidates = emptyList()
        } else {
            delay(400)
            val (cands, _) = callbacks.onRecognizeHandwriting(strokes.toList(), language)
            candidates = cands
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0x660B111E))
            .border(1.5.dp, accentColor.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
    ) {
        InkStrokeCanvas(
            strokes = strokes,
            currentStroke = currentStroke,
            strokeColor = accentColor,
            onStrokeStart = { pt -> currentStroke = listOf(pt) },
            onStrokeMove = { pt -> currentStroke = currentStroke + pt },
            onStrokeEnd = {
                if (currentStroke.isNotEmpty()) strokes.add(currentStroke)
                currentStroke = emptyList()
            },
            modifier = Modifier.fillMaxSize()
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                color = Color(0xCC111827),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.clickable { onCloseOverlay() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("إيقاف الرسم", color = Color.White, fontSize = 11.sp, fontFamily = CairoFontFamily)
                }
            }

            if (modelState == InkModelState.NOT_DOWNLOADED) {
                Surface(
                    color = ElectricSky.copy(alpha = 0.25f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.clickable { callbacks.onDownloadInkModel(language) }
                ) {
                    Text(
                        "تنزيل دقة عالية",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontFamily = CairoFontFamily,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                    )
                }
            }

            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                items(candidates) { cand ->
                    Surface(
                        color = accentColor,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .clickable {
                                formatHandwritingInsertion(cand)?.let(callbacks.onKeyText)
                                strokes.clear()
                                candidates = emptyList()
                            }
                            .testTag("handwriting_overlay_candidate_chip")
                    ) {
                        Text(
                            text = cand,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = CairoFontFamily,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            if (strokes.isNotEmpty()) {
                Surface(
                    color = Color(0xCC1E293B),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.clickable {
                        strokes.clear()
                        candidates = emptyList()
                    }
                ) {
                    Text(
                        "مسح",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontFamily = CairoFontFamily,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        if (strokes.isEmpty() && currentStroke.isEmpty()) {
            Text(
                text = "ارسم الحرف أو الكلمة مباشرة فوق الكيبورد",
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 12.sp,
                fontFamily = CairoFontFamily,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp)
            )
        }
    }
}

@Composable
private fun InkStrokeCanvas(
    strokes: List<List<InkPoint>>,
    currentStroke: List<InkPoint>,
    strokeColor: Color,
    onStrokeStart: (InkPoint) -> Unit,
    onStrokeMove: (InkPoint) -> Unit,
    onStrokeEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .testTag("handwriting_ink_canvas")
            .pointerInput(Unit) {
            detectDragGestures(
                onDragStart = { offset ->
                    onStrokeStart(InkPoint(offset.x, offset.y, System.currentTimeMillis()))
                },
                onDrag = { change, _ ->
                    change.consume()
                    onStrokeMove(InkPoint(change.position.x, change.position.y, System.currentTimeMillis()))
                },
                onDragEnd = { onStrokeEnd() },
                onDragCancel = { onStrokeEnd() }
            )
        }
    ) {
        val strokeStyle = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val drawList = if (currentStroke.isNotEmpty()) strokes + listOf(currentStroke) else strokes
        drawList.forEach { pts ->
            if (pts.size == 1) {
                drawCircle(color = strokeColor, radius = 3.5.dp.toPx(), center = Offset(pts[0].x, pts[0].y))
            } else if (pts.size > 1) {
                val path = Path().apply {
                    moveTo(pts[0].x, pts[0].y)
                    for (i in 1 until pts.size) {
                        lineTo(pts[i].x, pts[i].y)
                    }
                }
                drawPath(path = path, color = strokeColor, style = strokeStyle)
            }
        }
    }
}

@Composable
private fun PadActionButton(
    label: String,
    modifier: Modifier = Modifier,
    textColor: Color,
    bgColor: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = CairoFontFamily
        )
    }
}

internal fun formatHandwritingInsertion(raw: String): String? {
    val trimmed = raw.trim()
    return if (trimmed.isEmpty()) null else "$trimmed "
}

