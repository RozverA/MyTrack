package com.hobbytrack.app.module

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * Манифест мода (FR-1). Новый мод = новый манифест, без правок ядра (FR-1.4).
 * Типы: practice | queue | sections+queue (FR-1.1).
 */
@Serializable
data class ModuleManifest(
    val id: String,
    val title: String,
    val type: String,
    val enabled: Boolean = true,
    val fields: List<Field> = emptyList(),
    val quick_actions: List<QuickAction> = emptyList(),
    val schedule: Schedule? = null,
    val widget: Widget? = null,
    val sheet: Sheet? = null,
    val sections: List<String> = emptyList(), // только для sections+queue (FR-1.5)
) {
    @Serializable
    data class Field(val key: String, val type: String, val label: String)

    @Serializable
    data class QuickAction(val label: String, val payload: JsonObject)

    @Serializable
    data class Schedule(val type: String = "weekdays", val time: String = "20:00")

    @Serializable
    data class Widget(val show: String = "next_task")

    @Serializable
    data class Sheet(val tab: String = "log")
}
