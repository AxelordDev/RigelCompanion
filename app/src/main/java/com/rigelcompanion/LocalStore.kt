package com.rigelcompanion

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class CompanionEvent(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val kind: String,
    val timeMillis: Long,
)

class LocalStore(context: Context) {
    private val preferences = context.getSharedPreferences("rigel_local", Context.MODE_PRIVATE)

    fun getNote(): String = preferences.getString(KEY_NOTE, "").orEmpty()

    fun saveNote(note: String) {
        preferences.edit().putString(KEY_NOTE, note).apply()
    }

    fun getEvents(): List<CompanionEvent> {
        val json = preferences.getString(KEY_EVENTS, "[]") ?: "[]"
        val array = JSONArray(json)
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.getJSONObject(index)
                add(
                    CompanionEvent(
                        id = item.getString("id"),
                        title = item.getString("title"),
                        kind = item.getString("kind"),
                        timeMillis = item.getLong("timeMillis"),
                    ),
                )
            }
        }
    }

    fun addEvent(event: CompanionEvent) {
        saveEvents(getEvents() + event)
    }

    fun removeEvent(id: String) {
        saveEvents(getEvents().filterNot { it.id == id })
    }

    private fun saveEvents(events: List<CompanionEvent>) {
        val array = JSONArray()
        events.forEach { event ->
            array.put(
                JSONObject()
                    .put("id", event.id)
                    .put("title", event.title)
                    .put("kind", event.kind)
                    .put("timeMillis", event.timeMillis),
            )
        }
        preferences.edit().putString(KEY_EVENTS, array.toString()).apply()
    }

    private companion object {
        const val KEY_NOTE = "note"
        const val KEY_EVENTS = "events"
    }
}
