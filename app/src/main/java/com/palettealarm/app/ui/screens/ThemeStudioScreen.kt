package com.palettealarm.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.palettealarm.app.alarm.AlarmRingingActivity
import com.palettealarm.app.data.model.ClockFrameDecoration
import com.palettealarm.app.data.model.ClockVisualStyle
import com.palettealarm.app.data.model.ImageRole
import com.palettealarm.app.data.model.NormalizedCropRect
import com.palettealarm.app.data.model.ThemeImageSlot
import com.palettealarm.app.data.model.ThemePreset
import com.palettealarm.app.theme.AppThemeTokens
import com.palettealarm.app.theme.LocalAppThemeTokens
import com.palettealarm.app.theme.toHexLabel
import com.palettealarm.app.ui.MainViewModel
import com.palettealarm.app.ui.components.CroppedThemeImage
import com.palettealarm.app.ui.components.PhoneMockupBackgroundPreview
import java.util.UUID
import kotlin.math.roundToInt

/**
 * 画像分析による「動的着せ替えエンジン」スタジオ画面。
 * - SAFで複数画像を取り込み、Palette API + 輝度解析でテーマトークンを自動生成
 * - 指ドラッグ＆ズームスライダーによる簡易トリミング（背景用 / ヘッダー用 / アイコン用）
 * - 時計スタイル・装飾枠・Canvas視覚演出(光粒/波紋/グラデーション揺らぎ)・テーマ別一言メッセージ
 * - 名前付きプリセット保存＆ワンタップ切替
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThemeStudioScreen(
    viewModel: MainViewModel,
    initialThemeId: String? = null
) {
    val snapshot by viewModel.snapshot.collectAsState()
    val tokens = LocalAppThemeTokens.current
    val context = LocalContext.current

    val targetTheme = remember(snapshot.themes, snapshot.activeThemeId, initialThemeId) {
        snapshot.resolveTheme(initialThemeId ?: snapshot.activeThemeId)
    }

    var draft by remember(targetTheme.id) { mutableStateOf(targetTheme) }
    var editingRole by remember { mutableStateOf(ImageRole.BACKGROUND) }

    LaunchedEffect(targetTheme.id) {
        draft = targetTheme
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importThemeImages(uris, draft) { updated ->
                draft = updated
            }
        }
    }

    val previewTokens = remember(draft) { AppThemeTokens.fromPreset(draft) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .padding(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // ヘッダー
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "着せ替えスタジオ",
                    color = tokens.onBackground,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "画像からアプリ全体の世界観をオフライン自動生成",
                    color = tokens.secondaryText,
                    fontSize = 12.sp
                )
            }
            OutlinedButton(
                onClick = {
                    val fresh = ThemePreset(
                        id = UUID.randomUUID().toString(),
                        name = "マイテーマ ${snapshot.themes.size + 1}",
                        isBuiltIn = false,
                        palette = draft.palette
                    )
                    draft = fresh
                },
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, tokens.primaryAccent)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = tokens.primaryAccent)
                Spacer(Modifier.size(4.dp))
                Text("新規作成", color = tokens.primaryAccent, fontSize = 12.sp)
            }
        }

        // --- 1. 保存済みテーマのワンタップ切り替えリスト ---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            snapshot.themes.forEach { preset ->
                val isSelected = preset.id == draft.id
                val isActive = preset.id == snapshot.activeThemeId
                val pTokens = AppThemeTokens.fromPreset(preset)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = pTokens.cardSurface,
                    border = BorderStroke(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) pTokens.primaryAccent else pTokens.divider
                    ),
                    modifier = Modifier
                        .width(152.dp)
                        .clickable {
                            draft = preset
                            viewModel.activateTheme(preset.id)
                        }
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(pTokens.primaryAccent)
                            )
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(pTokens.secondaryAccent)
                            )
                            Spacer(Modifier.weight(1f))
                            if (isActive) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "適用中",
                                    tint = pTokens.primaryAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Text(
                            text = preset.name,
                            color = pTokens.onCard,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        Text(
                            text = "${preset.clockStyle.label}・${if (isActive) "適用中" else "タップで適用"}",
                            color = pTokens.secondaryText,
                            fontSize = 10.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // --- 2. ライブプレビュー＆自動抽出カラーパレット ---
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = previewTokens.cardSurface.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, previewTokens.primaryAccent.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PhoneMockupBackgroundPreview(
                        themePreset = draft,
                        timeText = "07:00",
                        alarmName = draft.name,
                        onClick = {
                            context.startActivity(
                                AlarmRingingActivity.createPreviewIntent(
                                    context = context,
                                    themeId = draft.id,
                                    timeLabel = "07:00",
                                    alarmName = draft.name
                                )
                            )
                        }
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { imagePicker.launch(arrayOf("image/*")) },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = previewTokens.primaryAccent,
                                contentColor = previewTokens.onAccent
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("画像を取り込む", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }

                        if (draft.sourceImages.isNotEmpty()) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.reanalyzeThemePalette(draft) { draft = it }
                                },
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("パレット再抽出", fontSize = 12.sp)
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                viewModel.saveTheme(draft, activate = true)
                                context.startActivity(
                                    AlarmRingingActivity.createPreviewIntent(
                                        context = context,
                                        themeId = draft.id,
                                        timeLabel = "07:00",
                                        alarmName = draft.name
                                    )
                                )
                            },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(4.dp))
                            Text("鳴動画面プレビュー", fontSize = 12.sp)
                        }

                        Text(
                            text = "平均輝度: ${(draft.palette.averageLuminance * 100).roundToInt()}% (${if (previewTokens.isLightMode) "ライト最適化" else "ダーク最適化"})",
                            color = previewTokens.secondaryText,
                            fontSize = 11.sp
                        )
                    }
                }

                // 抽出カラースウォッチ一覧
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    PaletteSwatchDot("背景", previewTokens.background, previewTokens.secondaryText)
                    PaletteSwatchDot("カード", previewTokens.cardSurface, previewTokens.secondaryText)
                    PaletteSwatchDot("強調", previewTokens.primaryAccent, previewTokens.secondaryText)
                    PaletteSwatchDot("補助", previewTokens.secondaryAccent, previewTokens.secondaryText)
                    PaletteSwatchDot("抽出元", Color(draft.palette.dominant.toInt()), previewTokens.secondaryText)
                }
            }
        }

        // --- 3. 簡易トリミング＆配置割り当て（背景用 / ヘッダー用 / アイコン用） ---
        if (draft.sourceImages.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = tokens.cardSurface.copy(alpha = 0.94f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "画像の切り抜き＆配置割り当て",
                        color = tokens.onCard,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                    Text(
                        text = "用途を選び、サムネイルから画像を選択して枠内を指でドラッグ・拡大して見せたい位置を決められます。",
                        color = tokens.secondaryText,
                        fontSize = 12.sp
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ImageRole.entries.forEach { role ->
                            FilterChip(
                                selected = editingRole == role,
                                onClick = { editingRole = role },
                                label = { Text(role.label, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = tokens.primaryAccent.copy(alpha = 0.22f),
                                    selectedLabelColor = tokens.primaryAccent
                                )
                            )
                        }
                    }

                    // 取り込み済み画像サムネイルから選択
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val currentSlot = when (editingRole) {
                            ImageRole.BACKGROUND -> draft.backgroundImage
                            ImageRole.HEADER -> draft.headerImage
                            ImageRole.ICON -> draft.iconImage
                        }
                        draft.sourceImages.forEach { slot ->
                            val isSelected = currentSlot?.uri == slot.uri
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(
                                        width = if (isSelected) 2.5.dp else 1.dp,
                                        color = if (isSelected) tokens.primaryAccent else tokens.divider,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        draft = assignRoleSlot(draft, editingRole, slot)
                                    }
                            ) {
                                CroppedThemeImage(
                                    uriString = slot.uri,
                                    contentDescription = slot.displayName,
                                    maxDimension = 220,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }

                    val activeSlot = when (editingRole) {
                        ImageRole.BACKGROUND -> draft.backgroundImage
                        ImageRole.HEADER -> draft.headerImage
                        ImageRole.ICON -> draft.iconImage
                    }

                    if (activeSlot != null) {
                        InteractiveCropBox(
                            slot = activeSlot,
                            accentColor = tokens.primaryAccent,
                            onCropChange = { updatedRect ->
                                draft = assignRoleSlot(
                                    draft,
                                    editingRole,
                                    activeSlot.copy(cropRect = updatedRect)
                                )
                            }
                        )
                    }
                }
            }
        }

        // --- 4. 時計スタイル・装飾枠・Canvas視覚演出 ---
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = tokens.cardSurface.copy(alpha = 0.94f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = tokens.primaryAccent, modifier = Modifier.size(18.dp))
                    Text("時計デザイン＆視覚演出", color = tokens.onCard, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }

                Text("時計・タイマー文字スタイル", color = tokens.secondaryText, fontSize = 12.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ClockVisualStyle.entries.forEach { style ->
                        FilterChip(
                            selected = draft.clockStyle == style,
                            onClick = { draft = draft.copy(clockStyle = style) },
                            label = { Text(style.label, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tokens.primaryAccent.copy(alpha = 0.22f),
                                selectedLabelColor = tokens.primaryAccent
                            )
                        )
                    }
                }

                Text("装飾枠スタイル", color = tokens.secondaryText, fontSize = 12.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ClockFrameDecoration.entries.forEach { frame ->
                        FilterChip(
                            selected = draft.frameDecoration == frame,
                            onClick = { draft = draft.copy(frameDecoration = frame) },
                            label = { Text(frame.label, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tokens.primaryAccent.copy(alpha = 0.22f),
                                selectedLabelColor = tokens.primaryAccent
                            )
                        )
                    }
                }

                HorizontalDivider(color = tokens.divider)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("背景の光粒 (Sparkles)", color = tokens.onCard, fontSize = 14.sp)
                    OneUiSwitch(
                        checked = draft.enableSparkles,
                        onCheckedChange = { draft = draft.copy(enableSparkles = it) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("グラデーションの揺らぎ", color = tokens.onCard, fontSize = 14.sp)
                    OneUiSwitch(
                        checked = draft.enableGradientWave,
                        onCheckedChange = { draft = draft.copy(enableGradientWave = it) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("鳴動時の波紋演出", color = tokens.onCard, fontSize = 14.sp)
                    OneUiSwitch(
                        checked = draft.enableRingingRipple,
                        onCheckedChange = { draft = draft.copy(enableRingingRipple = it) }
                    )
                }

                Text(
                    text = "背景透かしの濃さ: ${(draft.watermarkAlpha * 100).roundToInt()}%",
                    color = tokens.secondaryText,
                    fontSize = 12.sp
                )
                Slider(
                    value = draft.watermarkAlpha,
                    onValueChange = { draft = draft.copy(watermarkAlpha = it) },
                    valueRange = 0.08f..0.50f,
                    colors = SliderDefaults.colors(
                        thumbColor = tokens.primaryAccent,
                        activeTrackColor = tokens.primaryAccent
                    )
                )
            }
        }

        // --- 5. テーマ名・スキップ時の一言メッセージ・保存 ---
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = tokens.cardSurface.copy(alpha = 0.94f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = draft.name,
                    onValueChange = { draft = draft.copy(name = it) },
                    label = { Text("着せ替えテーマ名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = draft.skipMessage,
                    onValueChange = { draft = draft.copy(skipMessage = it) },
                    label = { Text("スキップ履歴に表示する一言メッセージ") },
                    placeholder = { Text("例: 電車の中だったみたい。おつかれさま！") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!draft.isBuiltIn) {
                        IconButton(
                            onClick = { viewModel.deleteTheme(draft.id) }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "テーマを削除",
                                tint = tokens.dangerAccent
                            )
                        }
                    }
                    Button(
                        onClick = {
                            val saveTarget = if (draft.name.isBlank()) {
                                draft.copy(name = "カスタムテーマ")
                            } else {
                                draft
                            }
                            viewModel.saveTheme(saveTarget, activate = true)
                        },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.primaryAccent,
                            contentColor = tokens.onAccent
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("この着せ替えを保存して全体に適用", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun InteractiveCropBox(
    slot: ThemeImageSlot,
    accentColor: Color,
    onCropChange: (NormalizedCropRect) -> Unit
) {
    val tokens = LocalAppThemeTokens.current
    var rect by remember(slot.uri, slot.cropRect) { mutableStateOf(slot.cropRect.clamped()) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.45f)
                .clip(RoundedCornerShape(18.dp))
                .background(tokens.elevatedSurface)
                .pointerInput(slot.uri) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val dx = dragAmount.x / size.width.toFloat().coerceAtLeast(1f)
                        val dy = dragAmount.y / size.height.toFloat().coerceAtLeast(1f)
                        val next = rect.copy(
                            left = rect.left + dx,
                            top = rect.top + dy
                        ).clamped()
                        rect = next
                        onCropChange(next)
                    }
                }
        ) {
            CroppedThemeImage(
                uriString = slot.uri,
                cropRect = null,
                contentDescription = "トリミング対象",
                contentScale = ContentScale.FillBounds,
                maxDimension = 640,
                modifier = Modifier.fillMaxSize()
            )
            // トリミング枠オーバーレイ
            Canvas(modifier = Modifier.fillMaxSize()) {
                val l = rect.left * size.width
                val t = rect.top * size.height
                val w = rect.width * size.width
                val h = rect.height * size.height
                // 枠外を暗くする
                val scrim = Color.Black.copy(alpha = 0.50f)
                drawRect(scrim, Offset(0f, 0f), Size(size.width, t))
                drawRect(scrim, Offset(0f, t + h), Size(size.width, size.height - (t + h)))
                drawRect(scrim, Offset(0f, t), Size(l, h))
                drawRect(scrim, Offset(l + w, t), Size(size.width - (l + w), h))
                // 切り抜き枠
                drawRect(
                    color = accentColor,
                    topLeft = Offset(l, t),
                    size = Size(w, h),
                    style = Stroke(width = 2.5.dp.toPx())
                )
            }
        }

        Text(
            text = "切り抜きサイズ（ズーム）: ${(100 / rect.width).roundToInt()}% — 枠を指で動かして位置を調整",
            color = tokens.secondaryText,
            fontSize = 11.sp
        )
        Slider(
            value = rect.width,
            onValueChange = { newSize ->
                val centerX = rect.left + rect.width / 2f
                val centerY = rect.top + rect.height / 2f
                val next = NormalizedCropRect(
                    left = centerX - newSize / 2f,
                    top = centerY - newSize / 2f,
                    width = newSize,
                    height = newSize
                ).clamped()
                rect = next
                onCropChange(next)
            },
            valueRange = 0.25f..1.0f,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor
            )
        )
    }
}

@Composable
private fun PaletteSwatchDot(label: String, color: Color, textColor: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(color)
                .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
        )
        Spacer(Modifier.height(4.dp))
        Text(label, color = textColor, fontSize = 10.sp)
        Text(color.toHexLabel(), color = textColor.copy(alpha = 0.7f), fontSize = 8.sp)
    }
}

private fun assignRoleSlot(
    preset: ThemePreset,
    role: ImageRole,
    slot: ThemeImageSlot
): ThemePreset = when (role) {
    ImageRole.BACKGROUND -> preset.copy(backgroundImage = slot)
    ImageRole.HEADER -> preset.copy(headerImage = slot)
    ImageRole.ICON -> preset.copy(iconImage = slot)
}
