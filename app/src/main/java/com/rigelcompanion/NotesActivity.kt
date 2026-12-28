package com.rigelcompanion

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.Html
import android.text.InputType
import android.text.Spanned
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class NotesActivity : Activity() {
    private val store by lazy { LocalStore(this) }
    private lateinit var noteTitleInput: EditText
    private lateinit var noteInput: EditText
    private lateinit var notesList: LinearLayout
    private lateinit var noteFolderFilters: LinearLayout
    private lateinit var organizeNotesButton: Button
    private lateinit var groupNotesButton: Button
    private lateinit var screenScroll: ScrollView
    private var editingNoteId: String? = null
    private var noteOrganizationMode = false
    private val selectedNoteIds = linkedSetOf<String>()
    private var selectedFolderFilter: String? = null
    private var showUnfiledNotes = false
    private var resetNoteFormatting: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(createScreen())
        renderNotes()
        when {
            intent.getBooleanExtra(EXTRA_CREATE_NOTE, false) -> startNewNote()
            intent.hasExtra(EXTRA_NOTE_ID) -> {
                val noteId = intent.getStringExtra(EXTRA_NOTE_ID)
                val note = store.getNotes().firstOrNull { it.id == noteId }
                if (note != null) {
                    selectNote(note)
                } else {
                    toast("No se encontró esa nota.")
                }
            }
        }
    }

    private fun createScreen(): View {
        screenScroll = ScrollView(this).apply {
            setBackgroundColor(MainActivity.BACKGROUND)
            isFillViewport = true
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(20), dp(24), dp(32))
        }
        screenScroll.addView(content)

        content.addView(button("← Inicio").apply {
            setOnClickListener { finish() }
        }, matchWidth().apply { bottomMargin = dp(20) })
        content.addView(label("Cuaderno", 24, MainActivity.GOLD, bold = true))
        content.addView(label("Escribe y organiza tus notas.", 14, MainActivity.MUTED).apply {
            setPadding(0, dp(4), 0, dp(16))
        })

        noteTitleInput = EditText(this).apply {
            setTextColor(MainActivity.CREAM)
            setHintTextColor(MainActivity.MUTED)
            hint = "Título de la nota"
            textSize = 16f
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = roundedBackground(MainActivity.PANEL, dp(12))
        }
        content.addView(noteTitleInput, matchWidth().apply { bottomMargin = dp(10) })

        val formattingToolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        noteInput = EditText(this).apply {
            setTextColor(MainActivity.CREAM)
            setHintTextColor(MainActivity.MUTED)
            hint = "Escribe aquí tus notas..."
            textSize = 16f
            minLines = 8
            gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = roundedBackground(MainActivity.PANEL, dp(12))
        }
        installNoteFormatting(noteInput, formattingToolbar)
        content.addView(formattingToolbar, matchWidth().apply { bottomMargin = dp(8) })
        content.addView(noteInput, matchWidth().apply { bottomMargin = dp(10) })
        content.addView(button("Guardar nota").apply {
            setOnClickListener { saveCurrentNote() }
        }, matchWidth().apply { bottomMargin = dp(8) })
        content.addView(label("＋ Nota nueva", 14, MainActivity.GOLD, bold = true).apply {
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            setPadding(dp(12), dp(10), dp(12), dp(20))
            setOnClickListener { startNewNote() }
        }, matchWidth())

        content.addView(label("Tus notas", 20, MainActivity.GOLD, bold = true).apply {
            setPadding(0, 0, 0, dp(12))
        })
        val organizationActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        organizeNotesButton = button("Seleccionar notas").apply {
            setOnClickListener {
                noteOrganizationMode = !noteOrganizationMode
                if (!noteOrganizationMode) selectedNoteIds.clear()
                renderNotes()
            }
        }
        groupNotesButton = button("Crear carpeta").apply {
            visibility = View.GONE
            setOnClickListener { promptForNoteFolder() }
        }
        organizationActions.addView(organizeNotesButton, LinearLayout.LayoutParams(
            0,
            dp(48),
            1f,
        ).apply { marginEnd = dp(6) })
        organizationActions.addView(groupNotesButton, LinearLayout.LayoutParams(
            0,
            dp(48),
            1f,
        ).apply { marginStart = dp(6) })
        content.addView(organizationActions, matchWidth().apply { bottomMargin = dp(10) })

        val folderScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
        }
        noteFolderFilters = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        folderScroll.addView(noteFolderFilters)
        content.addView(folderScroll, matchWidth().apply { bottomMargin = dp(10) })

        notesList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        content.addView(notesList, matchWidth())
        return screenScroll
    }

    private fun saveCurrentNote() {
        val title = noteTitleInput.text.toString().trim()
        val content = Html.toHtml(noteInput.text, Html.TO_HTML_PARAGRAPH_LINES_CONSECUTIVE)
        if (title.isBlank()) {
            toast("Escribe un título para la nota.")
            return
        }
        if (Html.fromHtml(content, Html.FROM_HTML_MODE_COMPACT).toString().isBlank()) {
            toast("Escribe algo en la nota antes de guardarla.")
            return
        }

        val existingNote = store.getNotes().firstOrNull { it.id == editingNoteId }
        val note = existingNote?.copy(
            title = title,
            content = content,
            contentIsHtml = true,
        ) ?: CompanionNote(
            title = title,
            content = content,
            contentIsHtml = true,
        )
        store.saveNote(note)
        editingNoteId = note.id
        renderNotes()
        toast("Nota guardada en este dispositivo.")
    }

    private fun startNewNote() {
        editingNoteId = null
        resetNoteFormatting?.invoke()
        noteTitleInput.text.clear()
        noteInput.text.clear()
        noteTitleInput.requestFocus()
        renderNotes()
        screenScroll.post { screenScroll.smoothScrollTo(0, 0) }
    }

    private fun selectNote(note: CompanionNote) {
        editingNoteId = note.id
        resetNoteFormatting?.invoke()
        noteTitleInput.setText(note.title)
        noteInput.setText(noteContentSpanned(note))
        renderNotes()
        screenScroll.post { screenScroll.smoothScrollTo(0, 0) }
    }

    private fun renderNotes() {
        notesList.removeAllViews()
        val notes = store.getNotes()
        selectedNoteIds.retainAll(notes.map { it.id }.toSet())
        renderNoteFolderFilters(notes)
        organizeNotesButton.text = if (noteOrganizationMode) "Cancelar selección" else "Seleccionar notas"
        groupNotesButton.visibility = if (noteOrganizationMode) View.VISIBLE else View.GONE
        groupNotesButton.isEnabled = selectedNoteIds.size >= 2
        groupNotesButton.alpha = if (groupNotesButton.isEnabled) 1f else 0.55f

        val visibleNotes = when {
            showUnfiledNotes -> notes.filter { it.folder == null }
            selectedFolderFilter != null -> notes.filter { it.folder == selectedFolderFilter }
            else -> notes
        }
        if (visibleNotes.isEmpty()) {
            notesList.addView(label("Tus notas guardadas aparecerán aquí.", 14, MainActivity.MUTED).apply {
                setPadding(0, dp(4), 0, dp(16))
            })
            return
        }

        visibleNotes.forEach { note ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = roundedBackground(
                    if (note.id == editingNoteId || note.id in selectedNoteIds) {
                        0xFF263247.toInt()
                    } else {
                        MainActivity.PANEL
                    },
                    dp(12),
                    if (note.id == editingNoteId || note.id in selectedNoteIds) MainActivity.GOLD else null,
                )
                setPadding(dp(12), dp(10), dp(12), dp(10))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (noteOrganizationMode) toggleNoteSelection(note.id) else selectNote(note)
                }
            }
            val heading = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            if (noteOrganizationMode) {
                heading.addView(label(
                    if (note.id in selectedNoteIds) "✓" else "○",
                    20,
                    MainActivity.GOLD,
                    bold = true,
                ).apply {
                    gravity = Gravity.CENTER
                    contentDescription = if (note.id in selectedNoteIds) {
                        "Nota seleccionada"
                    } else {
                        "Seleccionar nota"
                    }
                }, LinearLayout.LayoutParams(dp(28), dp(32)))
            }
            heading.addView(label(note.title, 16, MainActivity.CREAM, bold = true), LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f,
            ))
            heading.addView(TextView(this).apply {
                text = "×"
                textSize = 22f
                setTextColor(MainActivity.GOLD)
                gravity = Gravity.CENTER
                contentDescription = "Eliminar ${note.title}"
                setOnClickListener { confirmDeleteNote(note) }
            }, LinearLayout.LayoutParams(dp(32), dp(32)))
            card.addView(heading)
            card.addView(label(noteContentSpanned(note), 14, MainActivity.MUTED).apply {
                maxLines = 4
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(6), 0, 0)
            })
            note.folder?.let { folder ->
                card.addView(label("Carpeta: $folder", 12, MainActivity.GOLD).apply {
                    setPadding(0, dp(5), 0, 0)
                })
            }
            notesList.addView(card, matchWidth().apply { bottomMargin = dp(10) })
        }
    }

    private fun confirmDeleteNote(note: CompanionNote) {
        AlertDialog.Builder(this)
            .setTitle("Eliminar nota")
            .setMessage("¿Quieres eliminar «${note.title}»?")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Eliminar") { _, _ ->
                store.removeNote(note.id)
                if (editingNoteId == note.id) startNewNote()
                renderNotes()
            }
            .show()
    }

    private fun toggleNoteSelection(noteId: String) {
        if (!selectedNoteIds.add(noteId)) selectedNoteIds.remove(noteId)
        renderNotes()
    }

    private fun promptForNoteFolder() {
        if (selectedNoteIds.size < 2) {
            toast("Selecciona al menos dos notas para agruparlas.")
            return
        }
        val folderInput = EditText(this).apply {
            hint = "Nombre de la carpeta"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        AlertDialog.Builder(this)
            .setTitle("Agrupar notas")
            .setMessage("Las notas seleccionadas se guardarán en la misma carpeta.")
            .setView(folderInput)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Guardar") { _, _ ->
                val folder = folderInput.text.toString().trim()
                if (folder.isBlank()) {
                    toast("Escribe un nombre para la carpeta.")
                    return@setPositiveButton
                }
                store.getNotes()
                    .filter { it.id in selectedNoteIds }
                    .forEach { store.saveNote(it.copy(folder = folder)) }
                selectedNoteIds.clear()
                noteOrganizationMode = false
                selectedFolderFilter = folder
                showUnfiledNotes = false
                renderNotes()
                toast("Notas agrupadas en «$folder».")
            }
            .show()
    }

    private fun renderNoteFolderFilters(notes: List<CompanionNote>) {
        noteFolderFilters.removeAllViews()
        addNoteFolderFilter("Todas", selectedFolderFilter == null && !showUnfiledNotes) {
            selectedFolderFilter = null
            showUnfiledNotes = false
        }
        addNoteFolderFilter("Sin carpeta", showUnfiledNotes) {
            selectedFolderFilter = null
            showUnfiledNotes = true
        }
        notes.mapNotNull { it.folder }.distinct().sorted().forEach { folder ->
            addNoteFolderFilter(folder, selectedFolderFilter == folder) {
                selectedFolderFilter = folder
                showUnfiledNotes = false
            }
        }
    }

    private fun addNoteFolderFilter(title: String, selected: Boolean, onClick: () -> Unit) {
        noteFolderFilters.addView(TextView(this).apply {
            text = title
            textSize = 13f
            setTextColor(if (selected) MainActivity.BACKGROUND else MainActivity.CREAM)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = roundedBackground(if (selected) MainActivity.GOLD else MainActivity.PANEL, dp(18))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                onClick()
                renderNotes()
            }
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { marginEnd = dp(8) })
    }

    private fun noteContentSpanned(note: CompanionNote): CharSequence =
        if (note.contentIsHtml) {
            Html.fromHtml(note.content, Html.FROM_HTML_MODE_COMPACT)
        } else {
            note.content
        }

    private fun installNoteFormatting(editor: EditText, toolbar: LinearLayout) {
        var boldActive = false
        var italicActive = false

        fun updateButton(button: TextView, active: Boolean) {
            button.background = roundedBackground(if (active) MainActivity.GOLD else MainActivity.PANEL, dp(8))
            button.setTextColor(if (active) MainActivity.BACKGROUND else MainActivity.CREAM)
        }

        fun addStyleButton(
            title: String,
            style: Int,
            active: () -> Boolean,
            setActive: (Boolean) -> Unit,
        ): TextView {
            val styleButton = TextView(this).apply {
                text = title
                textSize = 16f
                gravity = Gravity.CENTER
                setTypeface(typeface, style)
                setPadding(dp(16), dp(8), dp(16), dp(8))
                isClickable = true
                isFocusable = true
            }
            updateButton(styleButton, active())
            styleButton.setOnClickListener {
                val start = editor.selectionStart.coerceAtLeast(0)
                val end = editor.selectionEnd.coerceAtLeast(0)
                if (start != end) {
                    val editable = editor.text
                    val lower = minOf(start, end)
                    val upper = maxOf(start, end)
                    val matchingSpans = editable.getSpans(lower, upper, StyleSpan::class.java)
                        .filter { it.style == style }
                    val isFullyStyled = matchingSpans.any {
                        editable.getSpanStart(it) <= lower && editable.getSpanEnd(it) >= upper
                    }
                    if (isFullyStyled) {
                        matchingSpans.forEach { span ->
                            val spanStart = editable.getSpanStart(span)
                            val spanEnd = editable.getSpanEnd(span)
                            editable.removeSpan(span)
                            if (spanStart < lower) {
                                editable.setSpan(
                                    StyleSpan(style),
                                    spanStart,
                                    lower,
                                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                                )
                            }
                            if (spanEnd > upper) {
                                editable.setSpan(
                                    StyleSpan(style),
                                    upper,
                                    spanEnd,
                                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                                )
                            }
                        }
                        setActive(false)
                    } else {
                        editable.setSpan(
                            StyleSpan(style),
                            lower,
                            upper,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                        )
                        setActive(true)
                    }
                    editor.setSelection(start, end)
                } else {
                    setActive(!active())
                }
                updateButton(styleButton, active())
            }
            toolbar.addView(styleButton, LinearLayout.LayoutParams(dp(48), dp(40)).apply {
                marginEnd = dp(8)
            })
            return styleButton
        }

        val boldButton = addStyleButton("B", Typeface.BOLD, { boldActive }, { boldActive = it })
        val italicButton = addStyleButton("I", Typeface.ITALIC, { italicActive }, { italicActive = it })
        resetNoteFormatting = {
            boldActive = false
            italicActive = false
            updateButton(boldButton, false)
            updateButton(italicButton, false)
        }
        editor.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val editable = s as? Editable ?: return
                if (count <= 0) return
                val end = start + count
                if (boldActive) {
                    editable.setSpan(
                        StyleSpan(Typeface.BOLD),
                        start,
                        end,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                }
                if (italicActive) {
                    editable.setSpan(
                        StyleSpan(Typeface.ITALIC),
                        start,
                        end,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                }
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
    }

    private fun label(text: CharSequence, size: Int, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            this.text = text
            textSize = size.toFloat()
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun button(text: String) = Button(this).apply {
        this.text = text
        textSize = 14f
        isAllCaps = false
        setTextColor(MainActivity.BACKGROUND)
        background = roundedBackground(MainActivity.GOLD, dp(12))
    }

    private fun roundedBackground(color: Int, radius: Int, stroke: Int? = null) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
            stroke?.let { setStroke(dp(2), it) }
        }

    private fun matchWidth() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
    )

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val EXTRA_NOTE_ID = "note_id"
        const val EXTRA_CREATE_NOTE = "create_note"
    }
}
