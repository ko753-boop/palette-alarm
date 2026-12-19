package com.palettealarm.app.ui

import com.palettealarm.app.data.model.AlarmItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

/**
 * アラーム編集画面のドラフト状態を単一情報源 (Single Source of Truth) として保持するホルダ。
 * Composable の再コンポーズ・サブダイアログ開閉・別画面往復で時刻 (hour/minute) が
 * 初期値 (7:00) へ巻き戻ることを防ぎます。
 */
class AlarmEditorDraftHolder {

    private val _draft = MutableStateFlow<AlarmItem?>(null)
    val draft: StateFlow<AlarmItem?> = _draft.asStateFlow()

    /** 現在編集中のセッション識別子 ("new" または既存 alarm.id) */
    private var activeSessionKey: String? = null

    fun openNew(defaultAlarm: AlarmItem = AlarmItem(id = UUID.randomUUID().toString())): AlarmItem {
        val fresh = defaultAlarm.copy(
            id = defaultAlarm.id.ifBlank { UUID.randomUUID().toString() },
            hour = defaultAlarm.hour.coerceIn(0, 23),
            minute = defaultAlarm.minute.coerceIn(0, 59)
        )
        activeSessionKey = "new:${fresh.id}"
        _draft.value = fresh
        return fresh
    }

    fun openExisting(alarm: AlarmItem): AlarmItem {
        val normalized = alarm.copy(
            hour = alarm.hour.coerceIn(0, 23),
            minute = alarm.minute.coerceIn(0, 59)
        )
        activeSessionKey = "edit:${alarm.id}"
        _draft.value = normalized
        return normalized
    }

    /**
     * 画面再構築時などにドラフトが未初期化の場合のみ安全に初期化する。
     * 既にドラフトがある場合は一切上書きしない。
     */
    fun ensureDraft(fallback: () -> AlarmItem): AlarmItem {
        val current = _draft.value
        if (current != null) return current
        return openNew(fallback())
    }

    fun updateTime(hour: Int? = null, minute: Int? = null) {
        _draft.update { current ->
            current?.copy(
                hour = (hour ?: current.hour).coerceIn(0, 23),
                minute = (minute ?: current.minute).coerceIn(0, 59)
            )
        }
    }

    fun update(transform: (AlarmItem) -> AlarmItem) {
        _draft.update { current ->
            current?.let { existing ->
                val next = transform(existing)
                next.copy(
                    id = existing.id,
                    hour = next.hour.coerceIn(0, 23),
                    minute = next.minute.coerceIn(0, 59)
                )
            }
        }
    }

    /**
     * 保存直前にホイール中央の確定時刻 (finalHour / finalMinute) を反映し、
     * 保存・スケジュール対象の最終 AlarmItem を生成します。
     */
    fun prepareForSave(finalHour: Int? = null, finalMinute: Int? = null): AlarmItem? {
        val current = _draft.value ?: return null
        val finalized = current.copy(
            hour = (finalHour ?: current.hour).coerceIn(0, 23),
            minute = (finalMinute ?: current.minute).coerceIn(0, 59),
            enabled = true
        )
        _draft.value = finalized
        return finalized
    }

    fun clear() {
        activeSessionKey = null
        _draft.value = null
    }
}
