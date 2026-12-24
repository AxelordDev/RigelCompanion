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
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.DateFormat
import java.util.Calendar
import kotlin.random.Random

class MainActivity : Activity() {
    private val store by lazy { LocalStore(this) }
    private lateinit var noteInput: EditText
    private lateinit var eventList: LinearLayout
    private lateinit var overlayButton: Button
    private lateinit var phraseView: TextView
    private var lastPhraseIndex = -1
    private var waitingForAlarmPermission = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createNotificationChannels()
        requestNotificationPermission()
        setContentView(createScreen())
        renderEvents()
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
            renderEvents()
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
            setText(store.getNote())
        }
        content.addView(noteInput, matchWidth().apply { bottomMargin = dp(10) })
        content.addView(button("Guardar nota").apply {
            setOnClickListener {
                store.saveNote(noteInput.text.toString())
                toast("Nota guardada en este dispositivo.")
            }
        }, matchWidth().apply { bottomMargin = dp(28) })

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

        eventList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        content.addView(eventList, matchWidth())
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
                .setMessage("Rigel necesita permiso para avisarte de tus recordatorios y alarmas.")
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
            KIND_ALARM, KIND_REMINDER -> promptForEvent(action)
        }
    }

    private fun promptForNote() {
        val input = EditText(this).apply {
            hint = "Escribe aquí tu nota..."
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 3
            setText(store.getNote())
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        AlertDialog.Builder(this)
            .setTitle("Nueva nota")
            .setView(input)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Guardar") { _, _ ->
                store.saveNote(input.text.toString())
                if (::noteInput.isInitialized) noteInput.setText(input.text)
                toast("Nota guardada en este dispositivo.")
            }
            .show()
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
        const val CHANNEL_REMINDERS = "reminders"
        const val CHANNEL_ALARMS = "alarms"
        const val KEY_OVERLAY_ACTIVE = "overlay_active"
        const val REQUEST_NOTIFICATIONS = 1
        const val EXTRA_QUICK_ACTION = "quick_action"
        const val ACTION_ADD_NOTE = "add_note"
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
