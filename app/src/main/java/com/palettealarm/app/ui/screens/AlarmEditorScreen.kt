package com.palettealarm.app.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.palettealarm.app.alarm.AlarmRingingActivity
import com.palettealarm.app.alarm.AlarmScheduleCalculator
import com.palettealarm.app.data.model.BluetoothAudioBehavior
import com.palettealarm.app.data.model.ChargingTypeFilter
import com.palettealarm.app.data.model.ConditionLogic
import com.palettealarm.app.data.model.MismatchAction
import com.palettealarm.app.theme.LocalAppThemeTokens
import com.palettealarm.app.theme.ThemeAmbientBackground
import com.palettealarm.app.ui.MainViewModel
import com.palettealarm.app.ui.components.AlarmTimeWheelPicker
import com.palettealarm.app.ui.components.PhoneMockupBackgroundPreview
import com.palettealarm.app.ui.components.rememberGalaxyWheelState
import com.palettealarm.app.util.ExternalAppLauncher
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * Galaxy標準時計アプリ(One UI)を忠実に模倣したアラーム設定画面。
 *
 * 状態管理:
 * - 編集中の AlarmItem は MainViewModel.editingAlarm (Single Source of Truth) で一元管理し、
 *   サブダイアログ開閉・再コンポーズ・別画面往復でも hour/minute が初期値 (7:00) へリセットされません。
 * - 保存押下直前にホイール中央の実表示値 (hourWheelState / minuteWheelState) を同期取得して確定保存します。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AlarmEditorScreen(
    alarmIdArg: String,
    viewModel: MainViewModel,
    onOpenThemeStudio: (String) -> Unit,
    onCancel: () -> Unit,
    onSaved: () -> Unit
) {
    val snapshot by viewModel.snapshot.collectAsState()
    val editingAlarmState by viewModel.editingAlarm.collectAsState()
    val permStatus by viewModel.permissionStatus.collectAsState()
    val testResult by viewModel.conditionTestResult.collectAsState()
    val isTesting by viewModel.isTestingConditions.collectAsState()
    val tokens = LocalAppThemeTokens.current
    val context = LocalContext.current

    // ViewModel 側の単一ドラフトを購読（万一プロセス復元等で未初期化の場合のみ安全に補完）
    val draft = editingAlarmState ?: remember(alarmIdArg) {
        viewModel.ensureEditingAlarm(alarmIdArg.takeUnless { it == "new" })
    }

    val hourWheelState = rememberGalaxyWheelState(
        range = 0..23,
        initialValue = draft.hour,
        key = draft.id
    )
    val minuteWheelState = rememberGalaxyWheelState(
        range = 0..59,
        initialValue = draft.minute,
        key = draft.id
    )

    var showDatePicker by remember { mutableStateOf(false) }
    var showSoundDialog by remember { mutableStateOf(false) }
    var showVibrationDialog by remember { mutableStateOf(false) }
    var showSnoozeDialog by remember { mutableStateOf(false) }
    var showGroupDialog by remember { mutableStateOf(false) }

    val locationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissions()
        val probe = viewModel.probeCurrentWifi()
        if (!probe.ssid.isNullOrBlank()) {
            viewModel.updateEditingAlarm { current ->
                current.copy(
                    conditions = current.conditions.copy(
                        requireHomeWifiSsid = true,
                        homeWifiSsid = probe.ssid
                    )
                )
            }
            viewModel.showToast("自宅Wi-Fi「${probe.ssid}」を登録しました")
        }
    }

    val resolvedTheme = snapshot.resolveTheme(draft.themeId)

    ThemeAmbientBackground(tokens = tokens) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 112.dp)
            ) {
                // =========================================================
                // 1. 上部エリア: Galaxy風「時 : 分」ホイールピッカー
                // =========================================================
                Spacer(Modifier.height(10.dp))
                AlarmTimeWheelPicker(
                    hour = draft.hour,
                    minute = draft.minute,
                    hourState = hourWheelState,
                    minuteState = minuteWheelState,
                    onHourChange = { newHour -> viewModel.updateEditingAlarmTime(hour = newHour) },
                    onMinuteChange = { newMinute -> viewModel.updateEditingAlarmTime(minute = newMinute) }
                )
                Spacer(Modifier.height(12.dp))

                // =========================================================
                // 2. 中央エリア: 角丸カード内に標準設定項目を縦並び配置
                // =========================================================
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = tokens.cardSurface.copy(alpha = 0.94f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp)
                    ) {
                        // --- 日付ヘッダー + カレンダーアイコン ---
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = AlarmScheduleCalculator.formatNextOccurrenceHeader(draft),
                                    color = tokens.onCard,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (draft.specificDateEpochDay != null && draft.repeatDays.isEmpty()) {
                                    Text(
                                        text = "特定日を指定中（タップで解除可）",
                                        color = tokens.primaryAccent,
                                        fontSize = 11.sp,
                                        modifier = Modifier.clickable {
                                            viewModel.updateEditingAlarm { it.copy(specificDateEpochDay = null) }
                                        }
                                    )
                                }
                            }
                            IconButton(onClick = { showDatePicker = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.CalendarMonth,
                                    contentDescription = "日付を指定",
                                    tint = tokens.primaryAccent
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        // --- 曜日選択バー: 日 月 火 水 木 金 土 ---
                        GalaxyDayOfWeekSelector(
                            selectedDays = draft.repeatDays,
                            onToggleDay = { isoDay ->
                                viewModel.updateEditingAlarm { current ->
                                    val nextDays = if (isoDay in current.repeatDays) {
                                        current.repeatDays - isoDay
                                    } else {
                                        current.repeatDays + isoDay
                                    }
                                    current.copy(
                                        repeatDays = nextDays,
                                        specificDateEpochDay = if (nextDays.isNotEmpty()) null else current.specificDateEpochDay
                                    )
                                }
                            }
                        )

                        Spacer(Modifier.height(14.dp))
                        HorizontalDivider(color = tokens.divider)

                        // --- 祝日を除く ---
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.updateEditingAlarm {
                                        it.copy(excludeJapaneseHolidays = !it.excludeJapaneseHolidays)
                                    }
                                }
                                .padding(vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "祝日を除く",
                                    color = tokens.onCard,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "日本の祝日・振替休日をオフライン自動計算してスキップ",
                                    color = tokens.secondaryText,
                                    fontSize = 12.sp
                                )
                            }
                            OneUiSwitch(
                                checked = draft.excludeJapaneseHolidays,
                                onCheckedChange = { enabled ->
                                    viewModel.updateEditingAlarm { it.copy(excludeJapaneseHolidays = enabled) }
                                }
                            )
                        }

                        HorizontalDivider(color = tokens.divider)

                        // --- アラーム名（下線のみのシンプルなテキスト入力欄） ---
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 14.dp)
                        ) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                if (draft.name.isEmpty()) {
                                    Text(
                                        text = "アラーム名",
                                        color = tokens.mutedText,
                                        fontSize = 16.sp
                                    )
                                }
                                BasicTextField(
                                    value = draft.name,
                                    onValueChange = { newName ->
                                        viewModel.updateEditingAlarm { it.copy(name = newName) }
                                    },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = tokens.onCard,
                                        fontSize = 16.sp
                                    ),
                                    cursorBrush = SolidColor(tokens.primaryAccent),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            HorizontalDivider(
                                thickness = 1.2.dp,
                                color = if (draft.name.isNotBlank()) tokens.primaryAccent.copy(alpha = 0.7f) else tokens.divider
                            )
                        }

                        // --- サウンド（タップで詳細 + 区切り線 + スイッチ） ---
                        OneUiSettingToggleRow(
                            title = "サウンド",
                            subtitle = draft.soundSummary(),
                            checked = draft.soundEnabled,
                            onRowClick = { showSoundDialog = true },
                            onCheckedChange = { enabled ->
                                viewModel.updateEditingAlarm { it.copy(soundEnabled = enabled) }
                            }
                        )

                        HorizontalDivider(color = tokens.divider)

                        // --- バイブ（タップで詳細 + 区切り線 + スイッチ） ---
                        OneUiSettingToggleRow(
                            title = "バイブ",
                            subtitle = if (draft.vibrationEnabled) draft.vibrationPattern.label else "OFF",
                            checked = draft.vibrationEnabled,
                            onRowClick = { showVibrationDialog = true },
                            onCheckedChange = { enabled ->
                                viewModel.updateEditingAlarm { it.copy(vibrationEnabled = enabled) }
                            }
                        )

                        HorizontalDivider(color = tokens.divider)

                        // --- スヌーズ（タップで詳細 + 区切り線 + スイッチ） ---
                        OneUiSettingToggleRow(
                            title = "スヌーズ",
                            subtitle = draft.snoozeSummary(),
                            checked = draft.snoozeEnabled,
                            onRowClick = { showSnoozeDialog = true },
                            onCheckedChange = { enabled ->
                                viewModel.updateEditingAlarm { it.copy(snoozeEnabled = enabled) }
                            }
                        )

                        HorizontalDivider(color = tokens.divider)

                        // --- アラームグループ ---
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showGroupDialog = true }
                                .padding(vertical = 15.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "アラームグループ",
                                    color = tokens.onCard,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = draft.groupName,
                                    color = tokens.primaryAccent,
                                    fontSize = 13.sp
                                )
                            }
                            Text(
                                text = "変更",
                                color = tokens.secondaryText,
                                fontSize = 13.sp
                            )
                        }

                        HorizontalDivider(color = tokens.divider)

                        // --- radiko 連携（停止後に公式アプリを外部起動するON/OFFトグル） ---
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.updateEditingAlarm {
                                        it.copy(openRadikoAfterDismiss = !it.openRadikoAfterDismiss)
                                    }
                                }
                                .padding(vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "停止後に radiko を起動",
                                    color = tokens.onCard,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "アラーム停止時に公式アプリ (jp.radiko.Player) を起動",
                                    color = tokens.secondaryText,
                                    fontSize = 12.sp
                                )
                            }
                            TextButton(onClick = { ExternalAppLauncher.openRadiko(context) }) {
                                Icon(
                                    imageVector = Icons.Rounded.Radio,
                                    contentDescription = null,
                                    tint = tokens.primaryAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.size(4.dp))
                                Text("開く", color = tokens.primaryAccent, fontSize = 12.sp)
                            }
                            OneUiSwitch(
                                checked = draft.openRadikoAfterDismiss,
                                onCheckedChange = { enabled ->
                                    viewModel.updateEditingAlarm { it.copy(openRadikoAfterDismiss = enabled) }
                                }
                            )
                        }

                        HorizontalDivider(color = tokens.divider)

                        // --- アラームの背景（縦長スマホ型プレビューサムネイル） ---
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 16.dp, bottom = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "アラームの背景",
                                        color = tokens.onCard,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "適用テーマ: ${resolvedTheme.name}",
                                        color = tokens.primaryAccent,
                                        fontSize = 13.sp
                                    )
                                }
                                TextButton(onClick = { onOpenThemeStudio(resolvedTheme.id) }) {
                                    Text("着せ替え編集", color = tokens.primaryAccent)
                                }
                            }

                            Spacer(Modifier.height(14.dp))

                            PhoneMockupBackgroundPreview(
                                themePreset = resolvedTheme,
                                timeText = draft.formattedTime(),
                                alarmName = draft.name,
                                onClick = { onOpenThemeStudio(resolvedTheme.id) }
                            )

                            Spacer(Modifier.height(12.dp))

                            // 保存済み着せ替えテーマをワンタップ切替
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                FilterChip(
                                    selected = draft.themeId == null,
                                    onClick = { viewModel.updateEditingAlarm { it.copy(themeId = null) } },
                                    label = { Text("全体テーマに連動", fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = tokens.primaryAccent.copy(alpha = 0.22f),
                                        selectedLabelColor = tokens.primaryAccent
                                    )
                                )
                                snapshot.themes.forEach { preset ->
                                    FilterChip(
                                        selected = draft.themeId == preset.id,
                                        onClick = { viewModel.updateEditingAlarm { it.copy(themeId = preset.id) } },
                                        label = { Text(preset.name, fontSize = 12.sp) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = tokens.primaryAccent.copy(alpha = 0.22f),
                                            selectedLabelColor = tokens.primaryAccent
                                        )
                                    )
                                }
                            }

                            Spacer(Modifier.height(8.dp))

                            OutlinedButton(
                                onClick = {
                                    val selectedAudio = draft.audioFiles.firstOrNull { it.id == draft.selectedAudioId }?.uri
                                        ?: draft.audioFiles.firstOrNull()?.uri
                                    context.startActivity(
                                        AlarmRingingActivity.createPreviewIntent(
                                            context = context,
                                            themeId = resolvedTheme.id,
                                            timeLabel = draft.formattedTime(),
                                            alarmName = draft.name,
                                            audioUri = selectedAudio,
                                            soundSource = draft.soundSource,
                                            spotifyUri = draft.spotifyUri
                                        )
                                    )
                                },
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, tokens.primaryAccent.copy(alpha = 0.7f))
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = tokens.primaryAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.size(6.dp))
                                Text("アラーム画面プレビュー", color = tokens.onCard, fontSize = 13.sp)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // =========================================================
                // 2B. 鳴動条件（誤爆防止設定）カード — One UI トーン統一
                // =========================================================
                val cond = draft.conditions
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = tokens.cardSurface.copy(alpha = 0.94f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "鳴動条件（外出中の誤爆防止）",
                            color = tokens.onCard,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "設定時刻に1回だけ端末状態を確認し、条件に合うときだけ鳴らします（24時間常駐なし）。",
                            color = tokens.secondaryText,
                            fontSize = 12.sp
                        )

                        // AND / OR 切替
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ConditionLogic.entries.forEach { logic ->
                                FilterChip(
                                    selected = cond.logic == logic,
                                    onClick = {
                                        viewModel.updateEditingAlarm {
                                            it.copy(conditions = it.conditions.copy(logic = logic))
                                        }
                                    },
                                    label = { Text(logic.label, fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = tokens.primaryAccent.copy(alpha = 0.22f),
                                        selectedLabelColor = tokens.primaryAccent
                                    )
                                )
                            }
                        }

                        HorizontalDivider(color = tokens.divider)

                        // 1. 充電中であること
                        ConditionSwitchItem(
                            title = "充電中であること",
                            subtitle = cond.chargingTypeFilter.label,
                            checked = cond.requireCharging,
                            onCheckedChange = { checked ->
                                viewModel.updateEditingAlarm {
                                    it.copy(conditions = it.conditions.copy(requireCharging = checked))
                                }
                            }
                        )
                        if (cond.requireCharging) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ChargingTypeFilter.entries.forEach { filter ->
                                    FilterChip(
                                        selected = cond.chargingTypeFilter == filter,
                                        onClick = {
                                            viewModel.updateEditingAlarm {
                                                it.copy(conditions = it.conditions.copy(chargingTypeFilter = filter))
                                            }
                                        },
                                        label = {
                                            Text(
                                                text = when (filter) {
                                                    ChargingTypeFilter.ANY -> "すべて"
                                                    ChargingTypeFilter.AC_ONLY -> "ACのみ"
                                                    ChargingTypeFilter.AC_OR_WIRELESS -> "AC/ワイヤレス"
                                                    ChargingTypeFilter.USB_ONLY -> "USBのみ"
                                                },
                                                fontSize = 11.sp
                                            )
                                        }
                                    )
                                }
                            }
                        }

                        // 2. Wi-Fi接続
                        ConditionSwitchItem(
                            title = "Wi-Fiに接続していること",
                            subtitle = "モバイル回線のみの外出中を除外",
                            checked = cond.requireWifiConnected,
                            onCheckedChange = { checked ->
                                viewModel.updateEditingAlarm {
                                    it.copy(conditions = it.conditions.copy(requireWifiConnected = checked))
                                }
                            }
                        )

                        // 3. 指定した自宅Wi-Fi (SSID)
                        ConditionSwitchItem(
                            title = "指定した自宅Wi-Fi (SSID) に接続",
                            subtitle = if (cond.homeWifiSsid.isBlank()) "SSID未登録" else "登録SSID: ${cond.homeWifiSsid}",
                            checked = cond.requireHomeWifiSsid,
                            onCheckedChange = { checked ->
                                viewModel.updateEditingAlarm {
                                    it.copy(conditions = it.conditions.copy(requireHomeWifiSsid = checked))
                                }
                            }
                        )
                        if (cond.requireHomeWifiSsid) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = cond.homeWifiSsid,
                                    onValueChange = { ssid ->
                                        viewModel.updateEditingAlarm {
                                            it.copy(conditions = it.conditions.copy(homeWifiSsid = ssid))
                                        }
                                    },
                                    label = { Text("自宅Wi-FiのSSID") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            if (!permStatus.fineLocationGranted) {
                                                locationLauncher.launch(
                                                    arrayOf(
                                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                                    )
                                                )
                                            } else {
                                                val probe = viewModel.probeCurrentWifi()
                                                if (!probe.ssid.isNullOrBlank()) {
                                                    viewModel.updateEditingAlarm {
                                                        it.copy(conditions = it.conditions.copy(homeWifiSsid = probe.ssid))
                                                    }
                                                    viewModel.showToast("現在のSSID「${probe.ssid}」を登録しました")
                                                } else {
                                                    viewModel.showToast("Wi-Fi未接続または位置情報サービスがOFFです")
                                                }
                                            }
                                        },
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.size(6.dp))
                                        Text("接続中のSSIDをワンタップ登録", fontSize = 12.sp)
                                    }
                                }
                                if (!permStatus.fineLocationGranted) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = tokens.elevatedSurface
                                    ) {
                                        Text(
                                            text = "位置情報権限が未許可の場合、Androidの仕様上SSIDは取得できないため「Wi-Fi接続有無のみ」の判定へ自動フォールバックします。",
                                            color = tokens.secondaryText,
                                            fontSize = 11.sp,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // 4. 画面が消灯していること
                        ConditionSwitchItem(
                            title = "画面が消灯していること",
                            subtitle = "スマホを操作中（画面ON）の誤爆を防止",
                            checked = cond.requireScreenOff,
                            onCheckedChange = { checked ->
                                viewModel.updateEditingAlarm {
                                    it.copy(conditions = it.conditions.copy(requireScreenOff = checked))
                                }
                            }
                        )

                        // 5. 端末がほぼ静止していること
                        ConditionSwitchItem(
                            title = "端末がほぼ静止していること (オプション)",
                            subtitle = "鳴動直前2秒だけ加速度センサーを単発取得し即解除",
                            checked = cond.requireDeviceStill,
                            onCheckedChange = { checked ->
                                viewModel.updateEditingAlarm {
                                    it.copy(conditions = it.conditions.copy(requireDeviceStill = checked))
                                }
                            }
                        )

                        // 6. 周囲が暗いこと
                        ConditionSwitchItem(
                            title = "周囲が暗いこと (オプション)",
                            subtitle = "鳴動直前に照度センサーを単発取得し ${cond.darkLuxThreshold.roundToInt()} lx 以下で鳴動",
                            checked = cond.requireDarkEnvironment,
                            onCheckedChange = { checked ->
                                viewModel.updateEditingAlarm {
                                    it.copy(conditions = it.conditions.copy(requireDarkEnvironment = checked))
                                }
                            }
                        )
                        if (cond.requireDarkEnvironment) {
                            Slider(
                                value = cond.darkLuxThreshold,
                                onValueChange = { lux ->
                                    viewModel.updateEditingAlarm {
                                        it.copy(conditions = it.conditions.copy(darkLuxThreshold = lux))
                                    }
                                },
                                valueRange = 2f..80f,
                                colors = SliderDefaults.colors(
                                    thumbColor = tokens.primaryAccent,
                                    activeTrackColor = tokens.primaryAccent
                                )
                            )
                        }

                        HorizontalDivider(color = tokens.divider)

                        // 不一致時の動作
                        Text("条件不一致時の動作", color = tokens.onCard, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        MismatchAction.entries.forEach { action ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        viewModel.updateEditingAlarm {
                                            it.copy(conditions = it.conditions.copy(mismatchAction = action))
                                        }
                                    }
                                    .background(
                                        if (cond.mismatchAction == action) tokens.primaryAccent.copy(alpha = 0.14f)
                                        else tokens.elevatedSurface.copy(alpha = 0.55f)
                                    )
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircleOutline,
                                    contentDescription = null,
                                    tint = if (cond.mismatchAction == action) tokens.primaryAccent else tokens.mutedText,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(action.label, color = tokens.onCard, fontSize = 13.sp)
                            }
                        }

                        // Bluetoothイヤホン接続時の配慮
                        Text("Bluetoothイヤホン接続時の配慮", color = tokens.onCard, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            BluetoothAudioBehavior.entries.forEach { behavior ->
                                FilterChip(
                                    selected = cond.bluetoothBehavior == behavior,
                                    onClick = {
                                        viewModel.updateEditingAlarm {
                                            it.copy(conditions = it.conditions.copy(bluetoothBehavior = behavior))
                                        }
                                    },
                                    label = { Text(behavior.shortLabel, fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = tokens.primaryAccent.copy(alpha = 0.22f),
                                        selectedLabelColor = tokens.primaryAccent
                                    )
                                )
                            }
                        }
                        if (cond.bluetoothBehavior == BluetoothAudioBehavior.LIMITED_VOLUME) {
                            Text(
                                text = "Bluetooth時の音量上限: ${cond.bluetoothVolumeLimitPercent}%",
                                color = tokens.secondaryText,
                                fontSize = 12.sp
                            )
                            Slider(
                                value = cond.bluetoothVolumeLimitPercent.toFloat(),
                                onValueChange = { limit ->
                                    viewModel.updateEditingAlarm {
                                        it.copy(
                                            conditions = it.conditions.copy(
                                                bluetoothVolumeLimitPercent = limit.roundToInt()
                                            )
                                        )
                                    }
                                },
                                valueRange = 10f..70f,
                                colors = SliderDefaults.colors(
                                    thumbColor = tokens.primaryAccent,
                                    activeTrackColor = tokens.primaryAccent
                                )
                            )
                        }

                        Spacer(Modifier.height(4.dp))

                        // 「今の端末状態で判定テスト」ボタン
                        Button(
                            onClick = { viewModel.runConditionTest(draft.conditions) },
                            enabled = !isTesting,
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tokens.elevatedSurface,
                                contentColor = tokens.primaryAccent
                            ),
                            border = BorderStroke(1.dp, tokens.primaryAccent.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isTesting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = tokens.primaryAccent
                                )
                                Spacer(Modifier.size(8.dp))
                                Text("センサー・端末状態を計測中...")
                            } else {
                                Icon(Icons.Rounded.Science, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(8.dp))
                                Text("今の端末状態で判定テスト", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // =========================================================
            // 3. 下部エリア: 固定フローティングピルバー（キャンセル | 保存）
            // =========================================================
            Surface(
                shape = RoundedCornerShape(50),
                color = tokens.pillBarSurface.copy(alpha = 0.96f),
                shadowElevation = 10.dp,
                border = BorderStroke(1.dp, tokens.divider),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 14.dp)
                    .fillMaxWidth()
                    .height(58.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .clickable(onClick = onCancel),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "キャンセル",
                            color = tokens.onCard,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(24.dp)
                            .background(tokens.divider)
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .clickable {
                                // 保存直前にホイール中央の実表示値を同期取得して確定保存する
                                val finalHour = hourWheelState.currentCenterValue()
                                val finalMinute = minuteWheelState.currentCenterValue()
                                viewModel.saveEditingAlarm(
                                    finalHour = finalHour,
                                    finalMinute = finalMinute
                                )
                                onSaved()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "保存",
                            color = tokens.primaryAccent,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    // --- 各詳細設定ダイアログ ---
    if (showDatePicker) {
        val datePickerState = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val selectedMillis = datePickerState.selectedDateMillis
                        if (selectedMillis != null) {
                            val localDate = Instant.ofEpochMilli(selectedMillis)
                                .atZone(ZoneId.of("UTC"))
                                .toLocalDate()
                            viewModel.updateEditingAlarm {
                                it.copy(
                                    specificDateEpochDay = localDate.toEpochDay(),
                                    repeatDays = emptySet()
                                )
                            }
                        }
                        showDatePicker = false
                    }
                ) { Text("決定") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("キャンセル") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showSoundDialog) {
        SoundSettingsDialog(
            soundSource = draft.soundSource,
            spotifyUri = draft.spotifyUri,
            spotifyLabel = draft.spotifyLabel,
            audioFiles = draft.audioFiles,
            selectedAudioId = draft.selectedAudioId,
            playMode = draft.audioPlayMode,
            volumePercent = draft.volumePercent,
            onImportAudio = { uri -> viewModel.importAudioFile(uri) },
            onSave = { source, spUri, spLabel, files, selectedId, mode, vol ->
                viewModel.updateEditingAlarm { current ->
                    current.copy(
                        soundSource = source,
                        spotifyUri = spUri,
                        spotifyLabel = spLabel,
                        audioFiles = files,
                        selectedAudioId = selectedId,
                        audioPlayMode = mode,
                        volumePercent = vol,
                        soundEnabled = true
                    )
                }
                showSoundDialog = false
            },
            onDismiss = { showSoundDialog = false }
        )
    }

    if (showVibrationDialog) {
        VibrationSettingsDialog(
            currentPattern = draft.vibrationPattern,
            onSelect = { pattern ->
                viewModel.updateEditingAlarm {
                    it.copy(vibrationPattern = pattern, vibrationEnabled = true)
                }
                showVibrationDialog = false
            },
            onDismiss = { showVibrationDialog = false }
        )
    }

    if (showSnoozeDialog) {
        SnoozeSettingsDialog(
            intervalMinutes = draft.snoozeIntervalMinutes,
            maxCount = draft.snoozeMaxCount,
            snoozeSlots = draft.snoozeSlots,
            availableThemes = snapshot.themes,
            onSave = { interval, count, slots ->
                viewModel.updateEditingAlarm {
                    it.copy(
                        snoozeIntervalMinutes = interval,
                        snoozeMaxCount = count,
                        snoozeSlots = slots,
                        snoozeEnabled = true
                    )
                }
                showSnoozeDialog = false
            },
            onDismiss = { showSnoozeDialog = false }
        )
    }

    if (showGroupDialog) {
        AlarmGroupDialog(
            groups = snapshot.alarmGroups,
            selectedGroup = draft.groupName,
            onSelect = { group ->
                viewModel.updateEditingAlarm { it.copy(groupName = group) }
                showGroupDialog = false
            },
            onAddGroup = { viewModel.addAlarmGroup(it) },
            onDeleteGroup = { viewModel.deleteAlarmGroup(it) },
            onDismiss = { showGroupDialog = false }
        )
    }

    testResult?.let { result ->
        ConditionTestResultDialog(
            result = result,
            onDismiss = { viewModel.clearConditionTestResult() }
        )
    }
}

@Composable
private fun GalaxyDayOfWeekSelector(
    selectedDays: Set<Int>,
    onToggleDay: (Int) -> Unit
) {
    val tokens = LocalAppThemeTokens.current
    // Galaxy標準の「日 月 火 水 木 金 土」順 (ISO: Sun=7, Mon=1..Sat=6)
    val days = listOf(
        7 to "日",
        1 to "月",
        2 to "火",
        3 to "水",
        4 to "木",
        5 to "金",
        6 to "土"
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        days.forEach { (isoDay, label) ->
            val selected = isoDay in selectedDays
            val baseColor = when (isoDay) {
                7 -> tokens.sundayAccent
                6 -> tokens.saturdayAccent
                else -> tokens.onCard
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .then(
                        if (selected) {
                            Modifier
                                .background(baseColor.copy(alpha = 0.18f))
                                .border(1.5.dp, baseColor, CircleShape)
                        } else {
                            Modifier
                        }
                    )
                    .clickable { onToggleDay(isoDay) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (selected) baseColor else baseColor.copy(alpha = 0.72f),
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun OneUiSettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onRowClick: () -> Unit,
    onCheckedChange: (Boolean) -> Unit
) {
    val tokens = LocalAppThemeTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onRowClick)
            .padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = tokens.onCard,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = if (checked) tokens.primaryAccent else tokens.secondaryText,
                fontSize = 13.sp
            )
        }
        Box(
            modifier = Modifier
                .padding(horizontal = 12.dp)
                .width(1.dp)
                .height(24.dp)
                .background(tokens.divider)
        )
        OneUiSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ConditionSwitchItem(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val tokens = LocalAppThemeTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = tokens.onCard, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = tokens.secondaryText, fontSize = 11.sp)
        }
        OneUiSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun OneUiSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val tokens = LocalAppThemeTokens.current
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = tokens.switchCheckedThumb,
            checkedTrackColor = tokens.switchCheckedTrack,
            uncheckedThumbColor = tokens.switchUncheckedThumb,
            uncheckedTrackColor = tokens.switchUncheckedTrack,
            uncheckedBorderColor = tokens.divider
        )
    )
}
