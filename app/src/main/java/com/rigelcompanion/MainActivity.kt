package com.rigelcompanion

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.random.Random

class MainActivity : Activity() {
    private val store by lazy { LocalStore(this) }
    private lateinit var noteTitleInput: EditText
    private lateinit var noteInput: EditText
    private lateinit var notesList: LinearLayout
    private lateinit var eventList: LinearLayout
    private lateinit var birthdayCalendar: LinearLayout
    private lateinit var birthdayList: LinearLayout
    private lateinit var overlayButton: Button
    private lateinit var phraseView: TextView
    private var editingNoteId: String? = null
    private var birthdayDate = Calendar.getInstance()
    private var birthdayPhotoUri: Uri? = null
    private var birthdayPhotoUriNeedsPermission = false
    private var birthdayPhotoPreview: ImageView? = null
    private val calendarMonth = Calendar.getInstance().apply {
        set(Calendar.DAY_OF_MONTH, 1)
    }
    private var selectedBirthdayDate: Calendar? = null
    private var lastPhraseIndex = -1
    private var waitingForAlarmPermission = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createNotificationChannels()
        requestNotificationPermission()
        setContentView(createScreen())
        renderNotes()
        renderEvents()
        renderBirthdays()
        window.decorView.post { handleQuickAction(intent) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        window.decorView.post { handleQuickAction(intent) }
    }

    override fun onResume() {
        super.onResume()
        if (::overlayButton.isInitialized) {
            updateOverlayButton()
            renderNotes()
            renderEvents()
            renderBirthdays()
        }
        if (waitingForAlarmPermission) {
            waitingForAlarmPermission = false
            if (canScheduleExactAlarms()) {
                promptForEvent(KIND_ALARM)
            } else {
                toast("Sin este permiso, Android no puede garantizar la hora exacta.")
            }
        }
    }

    private fun createScreen(): View {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(BACKGROUND)
            isFillViewport = true
            if (Build.VERSION.SDK_INT >= 35) {
                setOnApplyWindowInsetsListener { view, insets ->
                    val systemBars = insets.getInsets(WindowInsets.Type.systemBars())
                    view.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
                    insets
                }
            }
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(32))
        }
        scroll.addView(content)

        content.addView(label("R I G E L", 13, GOLD, bold = true))
        phraseView = TextView(this).apply {
            text = randomPhrase()
            textSize = 16f
            setTextColor(CREAM)
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(16), dp(18), dp(16))
            background = roundedBackground(PANEL, dp(16))
            isClickable = true
            isFocusable = true
            contentDescription = "Frase de Rigel. Toca para cambiarla."
            setOnClickListener { text = randomPhrase() }
            minimumHeight = dp(104)
        }
        content.addView(phraseView, matchWidth().apply {
            topMargin = dp(12)
            bottomMargin = dp(20)
        })

        val avatar = ImageView(this).apply {
            setImageResource(R.drawable.rigel1)
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = roundedBackground(PANEL, dp(48), GOLD)
            clipToOutline = true
            contentDescription = "Retrato de Rigel"
        }
        content.addView(avatar, LinearLayout.LayoutParams(dp(112), dp(112)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(12)
        })
        content.addView(label("Rigel, tu compañera", 13, MUTED).apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(16))
        })

        overlayButton = button("")
        overlayButton.setOnClickListener { toggleOverlay() }
        content.addView(overlayButton, matchWidth().apply { bottomMargin = dp(24) })

        content.addView(sectionTitle("Cuaderno"))
        noteTitleInput = EditText(this).apply {
            setTextColor(CREAM)
            setHintTextColor(MUTED)
            hint = "Título de la nota"
            textSize = 16f
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = roundedBackground(PANEL, dp(12))
        }
        content.addView(noteTitleInput, matchWidth().apply { bottomMargin = dp(10) })
        noteInput = EditText(this).apply {
            setTextColor(CREAM)
            setHintTextColor(MUTED)
            hint = "Escribe aquí tus notas..."
            textSize = 16f
            minLines = 4
            gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = roundedBackground(PANEL, dp(12))
        }
        content.addView(noteInput, matchWidth().apply { bottomMargin = dp(10) })
        content.addView(button("Guardar nota").apply {
            setOnClickListener { saveCurrentNote() }
        }, matchWidth().apply { bottomMargin = dp(8) })
        content.addView(label("＋ Nueva nota", 14, GOLD, bold = true).apply {
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            setPadding(dp(12), dp(10), dp(12), dp(16))
            setOnClickListener { startNewNote() }
        }, matchWidth())

        val notesScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
        }
        notesList = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        notesScroll.addView(notesList)
        content.addView(notesScroll, matchWidth().apply { bottomMargin = dp(28) })

        content.addView(sectionTitle("Recordatorios y alarmas"))
        content.addView(label(
            "Se guardan en este dispositivo y te avisarán a la hora elegida.",
            14,
            MUTED,
        ).apply { setPadding(0, 0, 0, dp(12)) })
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        actions.addView(button("＋ Recordatorio").apply {
            setOnClickListener { promptForEvent(KIND_REMINDER) }
        }, LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginEnd = dp(8) })
        actions.addView(button("＋ Alarma").apply {
            setOnClickListener { promptForEvent(KIND_ALARM) }
        }, LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginStart = dp(8) })
        content.addView(actions, matchWidth().apply { bottomMargin = dp(16) })
        content.addView(button("＋ Cumpleaños").apply {
            setOnClickListener { promptForEvent(KIND_BIRTHDAY) }
        }, matchWidth().apply { bottomMargin = dp(16) })

        eventList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        content.addView(eventList, matchWidth())
        content.addView(sectionTitle("Cumpleaños"))
        content.addView(label("Aviso anual a las 9:00 del día anterior.", 14, MUTED).apply {
            setPadding(0, 0, 0, dp(12))
        })
        birthdayCalendar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBackground(PANEL, dp(12))
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        content.addView(birthdayCalendar, matchWidth().apply { bottomMargin = dp(16) })
        birthdayList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        content.addView(birthdayList, matchWidth())
        return scroll
    }

    private fun toggleOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName"),
            )
            startActivity(intent)
            toast("Activa «Mostrar sobre otras aplicaciones» para que Rigel pueda flotar.")
            return
        }
        val stop = getSharedPreferences("rigel_local", MODE_PRIVATE)
            .getBoolean(KEY_OVERLAY_ACTIVE, false)
        val intent = Intent(this, FloatingCompanionService::class.java).apply {
            action = if (stop) FloatingCompanionService.ACTION_STOP
            else FloatingCompanionService.ACTION_START
        }
        startService(intent)
        getSharedPreferences("rigel_local", MODE_PRIVATE)
            .edit().putBoolean(KEY_OVERLAY_ACTIVE, !stop).apply()
        updateOverlayButton()
    }

    private fun updateOverlayButton() {
        val enabled = Settings.canDrawOverlays(this) &&
            getSharedPreferences("rigel_local", MODE_PRIVATE)
                .getBoolean(KEY_OVERLAY_ACTIVE, false)
        overlayButton.text = if (enabled) "Ocultar compañera flotante" else "Invitar a Rigel a flotar"
    }

    private fun promptForEvent(kind: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            AlertDialog.Builder(this)
                .setTitle("Activar notificaciones")
                .setMessage("Rigel necesita permiso para avisarte de tus recordatorios, alarmas y cumpleaños.")
                .setNegativeButton("Ahora no", null)
                .setPositiveButton("Abrir ajustes") { _, _ ->
                    startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                    })
                }
                .show()
            return
        }
        if (kind == KIND_ALARM && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !canScheduleExactAlarms()
        ) {
            AlertDialog.Builder(this)
                .setTitle("Permitir alarmas puntuales")
                .setMessage("Android requiere este permiso especial para que las alarmas suenen a la hora elegida.")
                .setNegativeButton("Ahora no", null)
                .setPositiveButton("Abrir ajustes") { _, _ ->
                    waitingForAlarmPermission = true
                    startActivity(Intent(
                        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:$packageName"),
                    ))
                }
                .show()
            return
        }
        if (kind == KIND_BIRTHDAY) {
            promptForBirthday()
            return
        }
        val titleInput = EditText(this).apply {
            hint = if (kind == KIND_ALARM) "Nombre de la alarma" else "¿Qué quieres recordar?"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        AlertDialog.Builder(this)
            .setTitle(if (kind == KIND_ALARM) "Nueva alarma" else "Nuevo recordatorio")
            .setView(titleInput)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Elegir fecha y hora") { _, _ ->
                val title = titleInput.text.toString().trim()
                if (title.isBlank()) {
                    toast("Escribe un nombre antes de continuar.")
                } else {
                    pickEventDate(title, kind)
                }
            }
            .show()
    }

    private fun handleQuickAction(intent: Intent?) {
        val action = intent?.getStringExtra(EXTRA_QUICK_ACTION) ?: return
        intent.removeExtra(EXTRA_QUICK_ACTION)
        when (action) {
            ACTION_ADD_NOTE -> promptForNote()
            KIND_ALARM, KIND_REMINDER, KIND_BIRTHDAY -> promptForEvent(action)
        }
    }

    private fun promptForBirthday(birthday: CompanionBirthday? = null) {
        birthdayDate = if (birthday == null) {
            Calendar.getInstance()
        } else {
            Calendar.getInstance().apply {
                set(birthday.year, birthday.month - 1, birthday.day)
            }
        }
        birthdayPhotoUri = birthday?.photoUri?.let(Uri::parse)
        birthdayPhotoUriNeedsPermission = false

        val nameInput = EditText(this).apply {
            hint = "Nombre"
            setText(birthday?.name.orEmpty())
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        val dateButton = button("")
        fun updateDateButton() {
            dateButton.text = "Fecha: ${DateFormat.getDateInstance(DateFormat.MEDIUM).format(birthdayDate.time)}"
        }
        updateDateButton()
        dateButton.setOnClickListener {
            DatePickerDialog(
                this,
                { _, year, month, day ->
                    birthdayDate.set(year, month, day)
                    updateDateButton()
                },
                birthdayDate.get(Calendar.YEAR),
                birthdayDate.get(Calendar.MONTH),
                birthdayDate.get(Calendar.DAY_OF_MONTH),
            ).show()
        }

        val photoPreview = ImageView(this).apply {
            background = roundedBackground(0xFF263247.toInt(), dp(12))
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = "Foto de ${birthday?.name ?: "la persona"}"
            birthdayPhotoUri?.let(::setImageURI)
        }
        birthdayPhotoPreview = photoPreview
        val photoActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(button("Elegir foto").apply {
                setOnClickListener { chooseBirthdayPhoto() }
            }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) })
            addView(button("Quitar foto").apply {
                setOnClickListener {
                    birthdayPhotoUri = null
                    birthdayPhotoUriNeedsPermission = false
                    photoPreview.setImageDrawable(null)
                }
            }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(6) })
        }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), 0, dp(20), 0)
            addView(nameInput)
            addView(dateButton, matchWidth().apply {
                topMargin = dp(8)
                bottomMargin = dp(8)
            })
            addView(photoPreview, LinearLayout.LayoutParams(dp(88), dp(88)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(8)
            })
            addView(photoActions)
        }
        AlertDialog.Builder(this)
            .setTitle(if (birthday == null) "Nuevo cumpleaños" else "Editar cumpleaños")
            .setView(form)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Guardar") { _, _ ->
                saveBirthday(nameInput.text.toString(), birthday)
            }
            .show()
    }

    private fun chooseBirthdayPhoto() {
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(picker, REQUEST_BIRTHDAY_PHOTO)
    }

    @Deprecated("Deprecated in Android; retained for the platform document picker result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_BIRTHDAY_PHOTO || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        birthdayPhotoUri = uri
        birthdayPhotoUriNeedsPermission = true
        birthdayPhotoPreview?.setImageURI(uri)
    }

    private fun saveBirthday(name: String, existing: CompanionBirthday?) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) {
            toast("Escribe el nombre de la persona.")
            return
        }
        val selectedPhotoUri = birthdayPhotoUri
        if (birthdayPhotoUriNeedsPermission && selectedPhotoUri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    selectedPhotoUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            } catch (exception: SecurityException) {
                toast("No se pudo conservar el acceso a esa foto. Elige otra imagen.")
                return
            }
        }
        val birthday = existing?.copy(
            name = cleanName,
            year = birthdayDate.get(Calendar.YEAR),
            month = birthdayDate.get(Calendar.MONTH) + 1,
            day = birthdayDate.get(Calendar.DAY_OF_MONTH),
            photoUri = birthdayPhotoUri?.toString(),
        ) ?: CompanionBirthday(
            name = cleanName,
            year = birthdayDate.get(Calendar.YEAR),
            month = birthdayDate.get(Calendar.MONTH) + 1,
            day = birthdayDate.get(Calendar.DAY_OF_MONTH),
            photoUri = birthdayPhotoUri?.toString(),
        )
        store.saveBirthday(birthday)
        if (existing?.photoUri != birthday.photoUri) {
            releaseBirthdayPhoto(existing?.photoUri)
        }
        birthdayPhotoUriNeedsPermission = false
        scheduleBirthdayReminder(this, birthday)
        renderBirthdays()
        toast("Cumpleaños guardado. Te avisaremos el día anterior.")
    }

    private fun releaseBirthdayPhoto(photoUri: String?) {
        if (photoUri == null) return
        try {
            contentResolver.releasePersistableUriPermission(
                Uri.parse(photoUri),
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        } catch (exception: SecurityException) {
            Log.w(TAG, "No se pudo liberar el acceso persistente a una foto de cumpleaños.", exception)
        }
    }

    private fun promptForNote() {
        val titleInput = EditText(this).apply {
            hint = "Título de la nota"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        val contentInput = EditText(this).apply {
            hint = "Escribe aquí tu nota..."
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 3
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        val noteForm = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(titleInput)
            addView(contentInput)
        }
        AlertDialog.Builder(this)
            .setTitle("Nueva nota")
            .setView(noteForm)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Guardar") { _, _ ->
                saveNote(titleInput.text.toString(), contentInput.text.toString(), noteId = null)
            }
            .show()
    }

    private fun saveCurrentNote() {
        saveNote(noteTitleInput.text.toString(), noteInput.text.toString())
    }

    private fun saveNote(title: String, content: String, noteId: String? = editingNoteId) {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) {
            toast("Escribe un título para la nota.")
            return
        }
        if (content.isBlank()) {
            toast("Escribe algo en la nota antes de guardarla.")
            return
        }

        val note = store.getNotes().firstOrNull { it.id == noteId }
            ?.copy(title = cleanTitle, content = content)
            ?: CompanionNote(title = cleanTitle, content = content)
        store.saveNote(note)
        editingNoteId = note.id
        if (::noteTitleInput.isInitialized) noteTitleInput.setText(cleanTitle)
        if (::noteInput.isInitialized) noteInput.setText(content)
        renderNotes()
        toast("Nota guardada en este dispositivo.")
    }

    private fun startNewNote() {
        editingNoteId = null
        noteTitleInput.text.clear()
        noteInput.text.clear()
        noteTitleInput.requestFocus()
        renderNotes()
    }

    private fun selectNote(note: CompanionNote) {
        editingNoteId = note.id
        noteTitleInput.setText(note.title)
        noteInput.setText(note.content)
        renderNotes()
    }

    private fun renderNotes() {
        if (!::notesList.isInitialized) return
        notesList.removeAllViews()
        val notes = store.getNotes()
        if (notes.isEmpty()) {
            notesList.addView(label("Tus notas guardadas aparecerán aquí.", 14, MUTED).apply {
                setPadding(0, dp(4), 0, dp(16))
            })
            return
        }
        notes.forEach { note ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = roundedBackground(
                    if (note.id == editingNoteId) 0xFF263247.toInt() else PANEL,
                    dp(12),
                    if (note.id == editingNoteId) GOLD else null,
                )
                setPadding(dp(12), dp(10), dp(12), dp(10))
                isClickable = true
                isFocusable = true
                setOnClickListener { selectNote(note) }
            }
            val heading = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            heading.addView(label(note.title, 15, CREAM, bold = true), LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f,
            ))
            heading.addView(TextView(this).apply {
                text = "×"
                textSize = 22f
                setTextColor(GOLD)
                gravity = Gravity.CENTER
                contentDescription = "Eliminar ${note.title}"
                setOnClickListener {
                    AlertDialog.Builder(this@MainActivity)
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
            }, LinearLayout.LayoutParams(dp(32), dp(32)))
            card.addView(heading)
            card.addView(label(note.content, 13, MUTED).apply {
                maxLines = 3
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(6), 0, 0)
            })
            notesList.addView(card, LinearLayout.LayoutParams(dp(220), dp(116)).apply {
                marginEnd = dp(10)
            })
        }
    }

    private fun pickEventDate(title: String, kind: String) {
        val now = Calendar.getInstance()
        DatePickerDialog(
            this,
            { _, year, month, day ->
                TimePickerDialog(
                    this,
                    { _, hour, minute ->
                        val scheduled = Calendar.getInstance().apply {
                            set(year, month, day, hour, minute, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        if (scheduled.timeInMillis <= System.currentTimeMillis()) {
                            toast("Elige una hora futura.")
                            return@TimePickerDialog
                        }
                        val event = CompanionEvent(
                            title = title,
                            kind = kind,
                            timeMillis = scheduled.timeInMillis,
                        )
                        store.addEvent(event)
                        scheduleEvent(this, event)
                        renderEvents()
                        toast(if (kind == KIND_ALARM) "Alarma programada." else "Recordatorio programado.")
                    },
                    now.get(Calendar.HOUR_OF_DAY),
                    now.get(Calendar.MINUTE),
                    true,
                ).show()
            },
            now.get(Calendar.YEAR),
            now.get(Calendar.MONTH),
            now.get(Calendar.DAY_OF_MONTH),
        ).show()
    }

    private fun renderEvents() {
        if (!::eventList.isInitialized) return
        eventList.removeAllViews()
        val events = store.getEvents().sortedBy { it.timeMillis }
        if (events.isEmpty()) {
            eventList.addView(label("Todavía no hay nada en la agenda.", 14, MUTED).apply {
                setPadding(0, dp(4), 0, dp(16))
            })
            return
        }
        events.forEach { event ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = roundedBackground(PANEL, dp(12))
                setPadding(dp(14), dp(12), dp(10), dp(12))
            }
            val details = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }
            details.addView(label(
                "${if (event.kind == KIND_ALARM) "Alarma" else "Recordatorio"} · ${event.title}",
                15,
                CREAM,
                bold = true,
            ))
            details.addView(label(
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                    .format(event.timeMillis),
                13,
                MUTED,
            ).apply { setPadding(0, dp(4), 0, 0) })
            row.addView(details, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(TextView(this).apply {
                text = "×"
                textSize = 24f
                setTextColor(GOLD)
                gravity = Gravity.CENTER
                contentDescription = "Eliminar ${event.title}"
                setOnClickListener {
                    cancelEvent(this@MainActivity, event)
                    store.removeEvent(event.id)
                    renderEvents()
                }
            }, LinearLayout.LayoutParams(dp(40), dp(40)))
            eventList.addView(row, matchWidth().apply { bottomMargin = dp(8) })
        }
    }

    private fun renderBirthdays() {
        if (!::birthdayCalendar.isInitialized || !::birthdayList.isInitialized) return
        renderBirthdayCalendar()
        renderBirthdayList()
    }

    private fun renderBirthdayCalendar() {
        birthdayCalendar.removeAllViews()
        val birthdays = store.getBirthdays()
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(label("‹", 28, GOLD, bold = true).apply {
            gravity = Gravity.CENTER
            contentDescription = "Mes anterior"
            isClickable = true
            setOnClickListener {
                calendarMonth.add(Calendar.MONTH, -1)
                selectedBirthdayDate = null
                renderBirthdays()
            }
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        val monthTitle = SimpleDateFormat("MMMM yyyy", Locale("es"))
            .format(calendarMonth.time)
            .replaceFirstChar { it.titlecase(Locale("es")) }
        header.addView(label(monthTitle, 16, CREAM, bold = true).apply {
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(label("›", 28, GOLD, bold = true).apply {
            gravity = Gravity.CENTER
            contentDescription = "Mes siguiente"
            isClickable = true
            setOnClickListener {
                calendarMonth.add(Calendar.MONTH, 1)
                selectedBirthdayDate = null
                renderBirthdays()
            }
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        birthdayCalendar.addView(header)

        val weekNames = listOf("L", "M", "X", "J", "V", "S", "D")
        val weekHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        weekNames.forEach { day ->
            weekHeader.addView(label(day, 12, MUTED).apply {
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(0, dp(30), 1f))
        }
        birthdayCalendar.addView(weekHeader)

        val month = calendarMonth.get(Calendar.MONTH) + 1
        val year = calendarMonth.get(Calendar.YEAR)
        val daysInMonth = calendarMonth.getActualMaximum(Calendar.DAY_OF_MONTH)
        val firstDayOffset = (calendarMonth.get(Calendar.DAY_OF_WEEK) + 5) % 7
        val dayCells = firstDayOffset + daysInMonth
        val weeks = (dayCells + 6) / 7
        var day = 1
        repeat(weeks) { week ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            repeat(7) { weekday ->
                val cellIndex = week * 7 + weekday
                if (cellIndex < firstDayOffset || day > daysInMonth) {
                    row.addView(View(this), LinearLayout.LayoutParams(0, dp(44), 1f))
                } else {
                    val dayOfMonth = day++
                    val dayBirthdays = birthdays.filter {
                        it.month == month &&
                            birthdayDateForYear(it, year).get(Calendar.DAY_OF_MONTH) == dayOfMonth
                    }
                    val isSelected = selectedBirthdayDate?.let {
                        it.get(Calendar.YEAR) == year &&
                            it.get(Calendar.MONTH) + 1 == month &&
                            it.get(Calendar.DAY_OF_MONTH) == dayOfMonth
                    } == true
                    val cell = label(
                        if (dayBirthdays.isEmpty()) "$dayOfMonth" else "$dayOfMonth\n•",
                        12,
                        if (isSelected) BACKGROUND else CREAM,
                        bold = isSelected || dayBirthdays.isNotEmpty(),
                    ).apply {
                        gravity = Gravity.CENTER
                        background = roundedBackground(
                            when {
                                isSelected -> GOLD
                                dayBirthdays.isNotEmpty() -> 0xFF4A3D25.toInt()
                                else -> PANEL
                            },
                            dp(8),
                            if (dayBirthdays.isNotEmpty() && !isSelected) GOLD else null,
                        )
                        contentDescription = buildString {
                            append("$dayOfMonth/${month}/$year")
                            if (dayBirthdays.isNotEmpty()) {
                                append(": ")
                                append(dayBirthdays.joinToString { it.name })
                            }
                        }
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            selectedBirthdayDate = Calendar.getInstance().apply {
                                set(year, month - 1, dayOfMonth)
                            }
                            renderBirthdays()
                        }
                    }
                    row.addView(cell, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                        setMargins(dp(2), dp(2), dp(2), dp(2))
                    })
                }
            }
            birthdayCalendar.addView(row)
        }
    }

    private fun renderBirthdayList() {
        birthdayList.removeAllViews()
        val allBirthdays = store.getBirthdays()
        val selectedDate = selectedBirthdayDate
        val birthdays = if (selectedDate == null) {
            val today = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            allBirthdays.sortedBy { birthday ->
                val nextDate = birthdayDateForYear(birthday, today.get(Calendar.YEAR))
                if (nextDate.before(today)) {
                    nextDate.add(Calendar.YEAR, 1)
                }
                nextDate.timeInMillis
            }
        } else {
            allBirthdays.filter {
                it.month == selectedDate.get(Calendar.MONTH) + 1 &&
                    birthdayDateForYear(
                        it,
                        selectedDate.get(Calendar.YEAR),
                    ).get(Calendar.DAY_OF_MONTH) == selectedDate.get(Calendar.DAY_OF_MONTH)
            }
        }

        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        heading.addView(label(
            if (selectedDate == null) "Cumpleaños guardados"
            else "Cumpleaños del ${DateFormat.getDateInstance(DateFormat.MEDIUM).format(selectedDate.time)}",
            16,
            CREAM,
            bold = true,
        ), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (selectedDate != null) {
            heading.addView(label("Ver todos", 14, GOLD, bold = true).apply {
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    selectedBirthdayDate = null
                    renderBirthdays()
                }
            })
        }
        birthdayList.addView(heading, matchWidth().apply { bottomMargin = dp(8) })

        if (birthdays.isEmpty()) {
            birthdayList.addView(label(
                if (selectedDate == null) "Todavía no has guardado cumpleaños."
                else "No hay cumpleaños guardados para este día.",
                14,
                MUTED,
            ).apply { setPadding(0, dp(4), 0, dp(16)) })
            return
        }

        birthdays.forEach { birthday ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = roundedBackground(PANEL, dp(12))
                setPadding(dp(10), dp(8), dp(8), dp(8))
                isClickable = true
                isFocusable = true
                setOnClickListener { promptForBirthday(birthday) }
            }
            val photo = birthday.photoUri?.let(Uri::parse)
            val avatar = if (photo == null) {
                label(birthday.name.take(1).uppercase(Locale("es")), 20, GOLD, bold = true).apply {
                    gravity = Gravity.CENTER
                    background = roundedBackground(0xFF263247.toInt(), dp(32))
                    contentDescription = birthday.name
                }
            } else {
                ImageView(this).apply {
                    setImageURI(photo)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    background = roundedBackground(0xFF263247.toInt(), dp(32))
                    clipToOutline = true
                    contentDescription = "Foto de ${birthday.name}"
                }
            }
            row.addView(avatar, LinearLayout.LayoutParams(dp(52), dp(52)).apply {
                marginEnd = dp(10)
            })
            val details = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }
            details.addView(label(birthday.name, 15, CREAM, bold = true))
            details.addView(label(
                DateFormat.getDateInstance(DateFormat.MEDIUM).format(
                    birthdayDateForYear(birthday, birthday.year).time,
                ),
                13,
                MUTED,
            ).apply { setPadding(0, dp(3), 0, 0) })
            row.addView(details, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(TextView(this).apply {
                text = "×"
                textSize = 24f
                setTextColor(GOLD)
                gravity = Gravity.CENTER
                contentDescription = "Eliminar cumpleaños de ${birthday.name}"
                setOnClickListener {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("Eliminar cumpleaños")
                        .setMessage("¿Quieres eliminar el cumpleaños de ${birthday.name}?")
                        .setNegativeButton("Cancelar", null)
                        .setPositiveButton("Eliminar") { _, _ ->
                            cancelBirthdayReminder(this@MainActivity, birthday)
                            store.removeBirthday(birthday.id)
                            releaseBirthdayPhoto(birthday.photoUri)
                            renderBirthdays()
                        }
                        .show()
                }
            }, LinearLayout.LayoutParams(dp(40), dp(44)))
            birthdayList.addView(row, matchWidth().apply { bottomMargin = dp(8) })
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_REMINDERS, "Recordatorios", NotificationManager.IMPORTANCE_DEFAULT),
            )
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ALARMS, "Alarmas", NotificationManager.IMPORTANCE_HIGH),
            )
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
        }
    }

    private fun canScheduleExactAlarms(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    private fun sectionTitle(text: String) = label(text, 21, GOLD, bold = true).apply {
        setPadding(0, 0, 0, dp(12))
    }

    private fun label(text: String, size: Int, color: Int, bold: Boolean = false) =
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
        setTextColor(BACKGROUND)
        background = roundedBackground(GOLD, dp(12))
    }

    private fun randomPhrase(): String {
        val phrases = resources.getStringArray(R.array.rigel_phrases)
        if (phrases.isEmpty()) return ""
        if (phrases.size == 1) {
            lastPhraseIndex = 0
            return phrases[0]
        }
        var index: Int
        do {
            index = Random.nextInt(phrases.size)
        } while (index == lastPhraseIndex)
        lastPhraseIndex = index
        return phrases[index]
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
        const val BACKGROUND = 0xFF111827.toInt()
        const val PANEL = 0xFF1A2233.toInt()
        const val CREAM = 0xFFF5EEDC.toInt()
        const val GOLD = 0xFFD7B56D.toInt()
        const val MUTED = 0xFFAEB5C2.toInt()
        const val KIND_REMINDER = "reminder"
        const val KIND_ALARM = "alarm"
        const val KIND_BIRTHDAY = "birthday"
        const val CHANNEL_REMINDERS = "reminders"
        const val CHANNEL_ALARMS = "alarms"
        const val KEY_OVERLAY_ACTIVE = "overlay_active"
        const val REQUEST_NOTIFICATIONS = 1
        const val REQUEST_BIRTHDAY_PHOTO = 2
        const val EXTRA_QUICK_ACTION = "quick_action"
        const val ACTION_ADD_NOTE = "add_note"
        private const val TAG = "MainActivity"
    }
}

fun scheduleEvent(context: Context, event: CompanionEvent) {
    val manager = context.getSystemService(AlarmManager::class.java)
    val pendingIntent = eventPendingIntent(context, event, PendingIntent.FLAG_UPDATE_CURRENT)
        ?: return
    if (event.kind == MainActivity.KIND_ALARM && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        manager.canScheduleExactAlarms()
    ) {
        manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, event.timeMillis, pendingIntent)
    } else {
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, event.timeMillis, pendingIntent)
    }
}

fun cancelEvent(context: Context, event: CompanionEvent) {
    val pendingIntent = eventPendingIntent(context, event, PendingIntent.FLAG_NO_CREATE) ?: return
    context.getSystemService(AlarmManager::class.java).cancel(pendingIntent)
    pendingIntent.cancel()
}

private fun eventPendingIntent(context: Context, event: CompanionEvent, flag: Int): PendingIntent? {
    val intent = Intent(context, ScheduleReceiver::class.java).apply {
        putExtra("event_id", event.id)
        putExtra("event_title", event.title)
        putExtra("event_kind", event.kind)
    }
    val immutableFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        PendingIntent.FLAG_IMMUTABLE
    } else 0
    val flags = flag or immutableFlag
    return PendingIntent.getBroadcast(context, event.id.hashCode(), intent, flags)
}
