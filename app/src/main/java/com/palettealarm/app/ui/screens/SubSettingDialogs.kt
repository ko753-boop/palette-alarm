package com.palettealarm.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.palettealarm.app.alarm.AlarmMediaController
import com.palettealarm.app.alarm.ConditionEvaluationResult
import com.palettealarm.app.alarm.SpotifyAlarmPlayer
import com.palettealarm.app.alarm.SpotifyUriParser
import com.palettealarm.app.data.model.AlarmItem
import com.palettealarm.app.data.model.AudioFileItem
import com.palettealarm.app.data.model.AudioPlayMode
import com.palettealarm.app.data.model.SnoozeStageSlot
import com.palettealarm.app.data.model.SoundSourceType
import com.palettealarm.app.data.model.ThemePreset
import com.palettealarm.app.data.model.VibrationPattern
import com.palettealarm.app.theme.LocalAppThemeTokens
import com.palettealarm.app.util.ExternalAppLauncher
import com.palettealarm.app.util.UriMediaHelper
import kotlin.math.roundToInt

/**
 * サウンド詳細設定ダイアログ:
 * - 「ローカル音声 / 標準音」または「Spotify」を選択可能
 * - Spotify 選択時は共有URL/URIを貼り付けて自動変換し、あわせてフォールバック用ローカル音声も設定可能
 */
@Composable
fun SoundSettingsDialog(
    soundSource: SoundSourceType,
    spotifyUri: String,
    spotifyLabel: String,
    audioFiles: List<AudioFileItem>,
    selectedAudioId: String?,
    playMode: AudioPlayMode,
    volumePercent: Int,
    onImportAudio: (Uri) -> AudioFileItem,
    onSave: (
        soundSource: SoundSourceType,
        spotifyUri: String,
        spotifyLabel: String,
        audioFiles: List<AudioFileItem>,
        selectedAudioId: String?,
        playMode: AudioPlayMode,
        volumePercent: Int
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalAppThemeTokens.current
    val context = LocalContext.current

    var localSource by remember { mutableStateOf(soundSource) }
    var rawSpotifyInput by remember { mutableStateOf(spotifyUri) }
    var localSpotifyLabel by remember { mutableStateOf(spotifyLabel) }
    var localFiles by remember { mutableStateOf(audioFiles) }
    var localSelectedId by remember { mutableStateOf(selectedAudioId) }
    var localPlayMode by remember { mutableStateOf(playMode) }
    var localVolume by remember { mutableIntStateOf(volumePercent) }

    val parsedSpotify = remember(rawSpotifyInput) { SpotifyUriParser.parse(rawSpotifyInput) }
    val spotifyInstalled = remember {
        ExternalAppLauncher.isAppInstalled(context, ExternalAppLauncher.SPOTIFY_PACKAGE)
    }
    val sdkBundled = remember { SpotifyAlarmPlayer.isAppRemoteSdkInstalled() }

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            val imported = uris.map(onImportAudio)
            val merged = (localFiles + imported).distinctBy { it.uri }
            localFiles = merged
            if (localSelectedId == null) {
                localSelectedId = merged.firstOrNull()?.id
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.cardSurface,
        titleContentColor = tokens.onCard,
        textContentColor = tokens.onCard,
        title = {
            Text("サウンド詳細設定", fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 500.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("音源ソース", color = tokens.secondaryText, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoundSourceType.entries.forEach { source ->
                        FilterChip(
                            selected = localSource == source,
                            onClick = { localSource = source },
                            label = { Text(source.label, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tokens.primaryAccent.copy(alpha = 0.22f),
                                selectedLabelColor = tokens.primaryAccent
                            )
                        )
                    }
                }

                if (localSource == SoundSourceType.SPOTIFY) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = tokens.elevatedSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Spotify 曲・アルバム・プレイリスト",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = tokens.onCard
                            )
                            OutlinedTextField(
                                value = rawSpotifyInput,
                                onValueChange = { rawSpotifyInput = it },
                                label = { Text("共有URL または Spotify URI", fontSize = 12.sp) },
                                placeholder = {
                                    Text("https://open.spotify.com/track/... または spotify:playlist:...", fontSize = 11.sp)
                                },
                                minLines = 2,
                                modifier = Modifier.fillMaxWidth()
                            )

                            if (parsedSpotify != null) {
                                Text(
                                    text = "変換済みURI: ${parsedSpotify.canonicalUri} (${parsedSpotify.contentType.japaneseLabel})",
                                    color = tokens.successAccent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            } else if (rawSpotifyInput.isNotBlank()) {
                                Text(
                                    text = "有効な Spotify の曲・アルバム・プレイリスト URL/URI を入力してください。",
                                    color = tokens.dangerAccent,
                                    fontSize = 11.sp
                                )
                            }

                            OutlinedTextField(
                                value = localSpotifyLabel,
                                onValueChange = { localSpotifyLabel = it },
                                label = { Text("表示メモ（任意: 例 朝のプレイリスト）", fontSize = 12.sp) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Text(
                                text = buildString {
                                    append("Spotifyアプリ: ${if (spotifyInstalled) "検出済み" else "未インストール"} / ")
                                    append(
                                        if (sdkBundled) {
                                            "App Remote SDK: 配置済み（直接再生・失敗時のみローカル切替）"
                                        } else {
                                            "App Remote SDK: 未配置（起動成功時はSpotifyへ引き継ぎ・二重再生防止のためローカル音は鳴らしません）"
                                        }
                                    )
                                },
                                color = tokens.secondaryText,
                                fontSize = 11.sp
                            )

                            OutlinedButton(
                                onClick = {
                                    ExternalAppLauncher.openSpotify(
                                        context = context,
                                        spotifyUri = parsedSpotify?.canonicalUri
                                    )
                                },
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Spotifyを開いて共有リンクをコピー", fontSize = 12.sp)
                            }
                        }
                    }

                    HorizontalDivider(color = tokens.divider)
                    Text(
                        text = "フォールバック用ローカル音声（オフライン・未インストール・起動失敗・5秒タイムアウト時のみ排他切替）",
                        color = tokens.primaryAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Text("ローカル再生方式", color = tokens.secondaryText, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AudioPlayMode.entries.forEach { mode ->
                        FilterChip(
                            selected = localPlayMode == mode,
                            onClick = { localPlayMode = mode },
                            label = { Text(mode.label, fontSize = 13.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tokens.primaryAccent.copy(alpha = 0.22f),
                                selectedLabelColor = tokens.primaryAccent
                            )
                        )
                    }
                }

                Text("音量: ${localVolume}%", color = tokens.secondaryText, fontSize = 13.sp)
                Slider(
                    value = localVolume.toFloat(),
                    onValueChange = { localVolume = it.roundToInt() },
                    valueRange = 10f..100f,
                    colors = SliderDefaults.colors(
                        thumbColor = tokens.primaryAccent,
                        activeTrackColor = tokens.primaryAccent
                    )
                )

                HorizontalDivider(color = tokens.divider)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "ローカル音声ファイル (${localFiles.size}件)",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                    OutlinedButton(
                        onClick = { audioPicker.launch(arrayOf("audio/*")) },
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, tokens.primaryAccent)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = tokens.primaryAccent)
                        Spacer(Modifier.size(4.dp))
                        Text("音声を追加", color = tokens.primaryAccent, fontSize = 12.sp)
                    }
                }

                if (localFiles.isEmpty()) {
                    Text(
                        text = "未登録の場合は端末の標準アラーム音が再生されます。MP3 / WAV / OGG 等を複数追加するとランダム再生も利用できます。",
                        color = tokens.secondaryText,
                        fontSize = 12.sp
                    )
                } else {
                    localFiles.forEach { item ->
                        val isSelected = item.id == localSelectedId
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected && localPlayMode == AudioPlayMode.FIXED) {
                                tokens.primaryAccent.copy(alpha = 0.16f)
                            } else {
                                tokens.elevatedSurface
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { localSelectedId = item.id }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AudioFile,
                                    contentDescription = null,
                                    tint = if (isSelected) tokens.primaryAccent else tokens.secondaryText,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.size(10.dp))
                                Text(
                                    text = item.displayName,
                                    color = tokens.onCard,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        localFiles = localFiles.filterNot { it.id == item.id }
                                        if (localSelectedId == item.id) {
                                            localSelectedId = localFiles.firstOrNull()?.id
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "削除",
                                        tint = tokens.dangerAccent
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val normalizedUri = parsedSpotify?.canonicalUri ?: rawSpotifyInput.trim()
                    val autoLabel = localSpotifyLabel.trim().ifBlank {
                        parsedSpotify?.summaryLabel.orEmpty()
                    }
                    onSave(
                        localSource,
                        normalizedUri,
                        autoLabel,
                        localFiles,
                        localSelectedId,
                        localPlayMode,
                        localVolume
                    )
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = tokens.primaryAccent,
                    contentColor = tokens.onAccent
                )
            ) {
                Text("適用")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("キャンセル", color = tokens.secondaryText)
            }
        }
    )
}

/**
 * バイブレーションパターン選択ダイアログ（タップで実機試聴）。
 */
@Composable
fun VibrationSettingsDialog(
    currentPattern: VibrationPattern,
    onSelect: (VibrationPattern) -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalAppThemeTokens.current
    val context = LocalContext.current
    var selected by remember { mutableStateOf(currentPattern) }

    AlertDialog(
        onDismissRequest = {
            AlarmMediaController.stopAll()
            onDismiss()
        },
        containerColor = tokens.cardSurface,
        titleContentColor = tokens.onCard,
        title = { Text("バイブレーションパターン", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "項目をタップすると振動パターンを試聴できます",
                    color = tokens.secondaryText,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(4.dp))
                VibrationPattern.entries.forEach { pattern ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selected = pattern
                                AlarmMediaController.previewVibration(context, pattern)
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected == pattern,
                            onClick = {
                                selected = pattern
                                AlarmMediaController.previewVibration(context, pattern)
                            },
                            colors = RadioButtonDefaults.colors(selectedColor = tokens.primaryAccent)
                        )
                        Column(modifier = Modifier.padding(start = 6.dp)) {
                            Text(pattern.label, color = tokens.onCard, fontWeight = FontWeight.Medium)
                            Text(pattern.description, color = tokens.secondaryText, fontSize = 12.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    AlarmMediaController.stopAll()
                    onSelect(selected)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = tokens.primaryAccent,
                    contentColor = tokens.onAccent
                )
            ) { Text("適用") }
        },
        dismissButton = {
            TextButton(onClick = {
                AlarmMediaController.stopAll()
                onDismiss()
            }) { Text("キャンセル", color = tokens.secondaryText) }
        }
    )
}

/**
 * スヌーズ間隔・回数＋スヌーズ回数別（1回目、2回目以降）の着せ替え画像・音声スロット設定ダイアログ。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SnoozeSettingsDialog(
    intervalMinutes: Int,
    maxCount: Int,
    snoozeSlots: List<SnoozeStageSlot>,
    availableThemes: List<ThemePreset>,
    onSave: (Int, Int, List<SnoozeStageSlot>) -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalAppThemeTokens.current
    val context = LocalContext.current

    var localInterval by remember { mutableIntStateOf(intervalMinutes) }
    var localMaxCount by remember { mutableIntStateOf(maxCount) }
    var slot1 by remember {
        mutableStateOf(snoozeSlots.firstOrNull { it.snoozeIndex == 1 } ?: SnoozeStageSlot(1))
    }
    var slot2 by remember {
        mutableStateOf(snoozeSlots.firstOrNull { it.snoozeIndex == 2 } ?: SnoozeStageSlot(2))
    }
    var pickingForSlotIndex by remember { mutableIntStateOf(1) }

    val slotImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            UriMediaHelper.takePersistableReadPermission(context, uri)
            if (pickingForSlotIndex == 1) {
                slot1 = slot1.copy(overrideImageUri = uri.toString())
            } else {
                slot2 = slot2.copy(overrideImageUri = uri.toString())
            }
        }
    }

    val slotAudioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            UriMediaHelper.takePersistableReadPermission(context, uri)
            val name = UriMediaHelper.queryDisplayName(context, uri, "スヌーズ音声")
            if (pickingForSlotIndex == 1) {
                slot1 = slot1.copy(overrideAudioUri = uri.toString(), overrideAudioName = name)
            } else {
                slot2 = slot2.copy(overrideAudioUri = uri.toString(), overrideAudioName = name)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.cardSurface,
        titleContentColor = tokens.onCard,
        title = { Text("スヌーズ＆回数別演出", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 500.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("間隔", color = tokens.secondaryText, fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 10, 15, 30).forEach { min ->
                        FilterChip(
                            selected = localInterval == min,
                            onClick = { localInterval = min },
                            label = { Text("${min}分") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tokens.primaryAccent.copy(alpha = 0.22f),
                                selectedLabelColor = tokens.primaryAccent
                            )
                        )
                    }
                }

                Text("繰り返し回数", color = tokens.secondaryText, fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(3 to "3回", 5 to "5回", 10 to "10回", -1 to "無制限").forEach { (count, label) ->
                        FilterChip(
                            selected = localMaxCount == count,
                            onClick = { localMaxCount = count },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tokens.primaryAccent.copy(alpha = 0.22f),
                                selectedLabelColor = tokens.primaryAccent
                            )
                        )
                    }
                }

                HorizontalDivider(color = tokens.divider)
                Text(
                    text = "スヌーズ回数別の着せ替え・音声スロット",
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.onCard,
                    fontSize = 14.sp
                )
                Text(
                    text = "1回目・2回目以降のスヌーズで別のテーマ画像や別音声に自動切替できます。",
                    color = tokens.secondaryText,
                    fontSize = 12.sp
                )

                SnoozeSlotEditorCard(
                    title = "スヌーズ 1回目スロット",
                    slot = slot1,
                    availableThemes = availableThemes,
                    onPickImage = {
                        pickingForSlotIndex = 1
                        slotImagePicker.launch(arrayOf("image/*"))
                    },
                    onPickAudio = {
                        pickingForSlotIndex = 1
                        slotAudioPicker.launch(arrayOf("audio/*"))
                    },
                    onSelectTheme = { slot1 = slot1.copy(overrideThemeId = it) },
                    onClear = { slot1 = SnoozeStageSlot(1) }
                )

                SnoozeSlotEditorCard(
                    title = "スヌーズ 2回目以降スロット",
                    slot = slot2,
                    availableThemes = availableThemes,
                    onPickImage = {
                        pickingForSlotIndex = 2
                        slotImagePicker.launch(arrayOf("image/*"))
                    },
                    onPickAudio = {
                        pickingForSlotIndex = 2
                        slotAudioPicker.launch(arrayOf("audio/*"))
                    },
                    onSelectTheme = { slot2 = slot2.copy(overrideThemeId = it) },
                    onClear = { slot2 = SnoozeStageSlot(2) }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(localInterval, localMaxCount, listOf(slot1, slot2)) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = tokens.primaryAccent,
                    contentColor = tokens.onAccent
                )
            ) { Text("適用") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("キャンセル", color = tokens.secondaryText) }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SnoozeSlotEditorCard(
    title: String,
    slot: SnoozeStageSlot,
    availableThemes: List<ThemePreset>,
    onPickImage: () -> Unit,
    onPickAudio: () -> Unit,
    onSelectTheme: (String?) -> Unit,
    onClear: () -> Unit
) {
    val tokens = LocalAppThemeTokens.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = tokens.elevatedSurface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = tokens.onCard)
                if (slot.overrideThemeId != null || slot.overrideImageUri != null || slot.overrideAudioUri != null) {
                    TextButton(onClick = onClear) {
                        Text("リセット", fontSize = 11.sp, color = tokens.dangerAccent)
                    }
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = slot.overrideThemeId == null,
                    onClick = { onSelectTheme(null) },
                    label = { Text("標準テーマ", fontSize = 11.sp) }
                )
                availableThemes.take(4).forEach { theme ->
                    FilterChip(
                        selected = slot.overrideThemeId == theme.id,
                        onClick = { onSelectTheme(theme.id) },
                        label = { Text(theme.name, fontSize = 11.sp, maxLines = 1) }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onPickImage,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(
                        text = if (slot.overrideImageUri != null) "画像設定済" else "別画像",
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }
                OutlinedButton(
                    onClick = onPickAudio,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(
                        text = slot.overrideAudioName ?: "別音声",
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * アラームグループ選択・追加・削除ダイアログ。
 */
@Composable
fun AlarmGroupDialog(
    groups: List<String>,
    selectedGroup: String,
    onSelect: (String) -> Unit,
    onAddGroup: (String) -> Unit,
    onDeleteGroup: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalAppThemeTokens.current
    var newGroupText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.cardSurface,
        titleContentColor = tokens.onCard,
        title = { Text("アラームグループ", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                groups.forEach { group ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(group) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = group == selectedGroup,
                            onClick = { onSelect(group) },
                            colors = RadioButtonDefaults.colors(selectedColor = tokens.primaryAccent)
                        )
                        Text(
                            text = group,
                            color = tokens.onCard,
                            modifier = Modifier.weight(1f)
                        )
                        if (group != AlarmItem.DEFAULT_GROUP_UNASSIGNED) {
                            IconButton(onClick = { onDeleteGroup(group) }) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "グループ削除",
                                    tint = tokens.secondaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = tokens.divider)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newGroupText,
                        onValueChange = { newGroupText = it },
                        placeholder = { Text("新しいグループ名", fontSize = 13.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (newGroupText.isNotBlank()) {
                                val created = newGroupText.trim()
                                onAddGroup(created)
                                newGroupText = ""
                                onSelect(created)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.primaryAccent,
                            contentColor = tokens.onAccent
                        )
                    ) {
                        Text("追加")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("閉じる", color = tokens.primaryAccent)
            }
        }
    )
}

/**
 * 「今の端末状態で判定テスト」の結果ダイアログ。
 */
@Composable
fun ConditionTestResultDialog(
    result: ConditionEvaluationResult,
    onDismiss: () -> Unit
) {
    val tokens = LocalAppThemeTokens.current

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.cardSurface,
        titleContentColor = tokens.onCard,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (result.matched) Icons.Rounded.CheckCircle else Icons.Rounded.Cancel,
                    contentDescription = null,
                    tint = if (result.matched) tokens.successAccent else tokens.dangerAccent
                )
                Text(
                    text = if (result.matched) "判定結果: 鳴動します" else "判定結果: 条件不一致（誤爆防止）",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                result.checks.forEach { item ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = tokens.elevatedSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = when {
                                    item.usedFallback -> Icons.Rounded.WarningAmber
                                    item.passed -> Icons.Rounded.CheckCircle
                                    else -> Icons.Rounded.Cancel
                                },
                                contentDescription = null,
                                tint = when {
                                    item.usedFallback -> tokens.primaryAccent
                                    item.passed -> tokens.successAccent
                                    else -> tokens.dangerAccent
                                },
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.label + if (item.required) " [条件ON]" else " [参考]",
                                    color = tokens.onCard,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = item.detail,
                                    color = tokens.secondaryText,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = tokens.elevatedSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BluetoothAudio,
                            contentDescription = null,
                            tint = tokens.primaryAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (result.isBluetoothAudioConnected) {
                                "Bluetoothオーディオ接続中 (${result.bluetoothDeviceName ?: "イヤホン"})"
                            } else {
                                "Bluetoothオーディオ未接続"
                            },
                            color = tokens.onCard,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = tokens.primaryAccent,
                    contentColor = tokens.onAccent
                )
            ) { Text("OK") }
        }
    )
}
