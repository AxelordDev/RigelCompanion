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

data class CompanionNote(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val content: String,
    val updatedAt: Long = System.currentTimeMillis(),
    val contentIsHtml: Boolean = false,
    val folder: String? = null,
)

data class CompanionBirthday(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val year: Int,
    val month: Int,
    val day: Int,
    val photoUri: String? = null,
)

class LocalStore(context: Context) {
    private val preferences = context.getSharedPreferences("rigel_local", Context.MODE_PRIVATE)

    fun getNotes(): List<CompanionNote> {
        val savedNotes = preferences.getString(KEY_NOTES, null)
        if (savedNotes != null) {
            val array = JSONArray(savedNotes)
            return buildList {
                for (index in 0 until array.length()) {
                    val item = array.getJSONObject(index)
                    add(
                        CompanionNote(
                            id = item.getString("id"),
                            title = item.getString("title"),
                            content = item.getString("content"),
                            updatedAt = item.getLong("updatedAt"),
                            contentIsHtml = item.optBoolean("contentIsHtml", false),
                            folder = item.optString("folder").takeIf { it.isNotBlank() },
                        ),
                    )
                }
            }.sortedByDescending { it.updatedAt }
        }

        val previousNote = preferences.getString(KEY_NOTE, "").orEmpty()
        if (previousNote.isBlank()) return emptyList()

        val migratedNote = CompanionNote(title = "Nota anterior", content = previousNote)
        saveNotes(listOf(migratedNote))
        preferences.edit().remove(KEY_NOTE).apply()
        return listOf(migratedNote)
    }

    fun saveNote(note: CompanionNote) {
        val updatedNote = note.copy(updatedAt = System.currentTimeMillis())
        saveNotes(listOf(updatedNote) + getNotes().filterNot { it.id == note.id })
    }

    fun removeNote(id: String) {
        saveNotes(getNotes().filterNot { it.id == id })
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

    fun getBirthdays(): List<CompanionBirthday> {
        val json = preferences.getString(KEY_BIRTHDAYS, "[]") ?: "[]"
        val array = JSONArray(json)
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.getJSONObject(index)
                add(
                    CompanionBirthday(
                        id = item.getString("id"),
                        name = item.getString("name"),
                        year = item.getInt("year"),
                        month = item.getInt("month"),
                        day = item.getInt("day"),
                        photoUri = item.opt("photoUri") as? String,
                    ),
                )
            }
        }
    }

    fun getBirthday(id: String): CompanionBirthday? =
        getBirthdays().firstOrNull { it.id == id }

    fun saveBirthday(birthday: CompanionBirthday) {
        saveBirthdays(listOf(birthday) + getBirthdays().filterNot { it.id == birthday.id })
    }

    fun removeBirthday(id: String) {
        saveBirthdays(getBirthdays().filterNot { it.id == id })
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

    private fun saveNotes(notes: List<CompanionNote>) {
        val array = JSONArray()
        notes.forEach { note ->
            array.put(
                JSONObject()
                    .put("id", note.id)
                    .put("title", note.title)
                    .put("content", note.content)
                    .put("updatedAt", note.updatedAt)
                    .put("contentIsHtml", note.contentIsHtml)
                    .put("folder", note.folder),
            )
        }
        preferences.edit().putString(KEY_NOTES, array.toString()).apply()
    }

    private fun saveBirthdays(birthdays: List<CompanionBirthday>) {
        val array = JSONArray()
        birthdays.forEach { birthday ->
            array.put(
                JSONObject()
                    .put("id", birthday.id)
                    .put("name", birthday.name)
                    .put("year", birthday.year)
                    .put("month", birthday.month)
                    .put("day", birthday.day)
                    .put("photoUri", birthday.photoUri),
            )
        }
        preferences.edit().putString(KEY_BIRTHDAYS, array.toString()).apply()
    }

    private companion object {
        const val KEY_NOTE = "note"
        const val KEY_NOTES = "notes"
        const val KEY_EVENTS = "events"
        const val KEY_BIRTHDAYS = "birthdays"
    }
}
