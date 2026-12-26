package com.rigelcompanion

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

class FloatingCompanionService : Service() {
    private var windowManager: WindowManager? = null
    private var avatarView: ImageView? = null
    private var actionMenu: View? = null
    private var trashTarget: View? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            removeAvatar()
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (avatarView == null) showAvatar()
        return START_STICKY
    }

    private fun showAvatar() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val image = ImageView(this).apply {
            setImageResource(R.drawable.rigel1)
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = getDrawable(R.drawable.companion_frame)
            clipToOutline = true
            setPadding(dp(4), dp(4), dp(4), dp(4))
            contentDescription = "Abrir acciones de Rigel"
        }
        val windowType = overlayWindowType()
        val layoutParams = WindowManager.LayoutParams(
            dp(76),
            dp(76),
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(20)
            y = dp(160)
        }
        image.setOnTouchListener(DragListener(layoutParams))
        windowManager?.addView(image, layoutParams)
        avatarView = image
    }

    private fun toggleActionMenu(layoutParams: WindowManager.LayoutParams) {
        if (actionMenu != null) {
            removeActionMenu()
            return
        }

        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBackground(MainActivity.PANEL, dp(16))
            setPadding(dp(10), dp(10), dp(10), dp(10))
            addView(TextView(this@FloatingCompanionService).apply {
                text = "¿Qué necesitas?"
                textSize = 14f
                setTextColor(MainActivity.GOLD)
                setPadding(dp(8), dp(4), dp(8), dp(8))
            })
            listOf(
                "＋ Agregar nota" to MainActivity.ACTION_ADD_NOTE,
                "＋ Alarma" to MainActivity.KIND_ALARM,
                "＋ Recordatorio" to MainActivity.KIND_REMINDER,
                "＋ Cumpleaños" to MainActivity.KIND_BIRTHDAY,
            ).forEach { (title, action) ->
                addView(TextView(this@FloatingCompanionService).apply {
                    text = title
                    textSize = 15f
                    setTextColor(MainActivity.CREAM)
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(12), 0, dp(12), 0)
                    background = roundedBackground(0xFF263247.toInt(), dp(10))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        removeActionMenu()
                        openQuickAction(action)
                    }
                }, LinearLayout.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    dp(44),
                ).apply { bottomMargin = dp(6) })
            }
        }
        val menuWidth = dp(196)
        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels
        val menuX = layoutParams.x.coerceIn(dp(8), (screenWidth - menuWidth - dp(8)).coerceAtLeast(dp(8)))
        val belowAvatar = layoutParams.y + dp(84)
        val menuY = if (belowAvatar + dp(260) < screenHeight) {
            belowAvatar
        } else {
            (layoutParams.y - dp(280)).coerceAtLeast(dp(8))
        }
        val menuParams = WindowManager.LayoutParams(
            menuWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = menuX
            y = menuY
        }
        windowManager?.addView(menu, menuParams)
        actionMenu = menu
    }

    private fun openQuickAction(action: String) {
        startActivity(Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_QUICK_ACTION, action)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP,
            )
        })
    }

    private fun showTrashTarget() {
        val target = trashTarget ?: LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = roundedBackground(0xFF9F3345.toInt(), dp(32))
            setPadding(dp(18), dp(8), dp(18), dp(8))
            addView(TextView(this@FloatingCompanionService).apply {
                text = "×"
                textSize = 30f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(dp(36), dp(40)))
            addView(TextView(this@FloatingCompanionService).apply {
                text = "Soltar para cerrar"
                textSize = 14f
                setTextColor(Color.WHITE)
            })
            contentDescription = "Soltar aquí para cerrar la burbuja"
        }.also { view ->
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                dp(64),
                overlayWindowType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                y = dp(24)
            }
            windowManager?.addView(view, params)
            trashTarget = view
        }
        target.visibility = View.VISIBLE
    }

    private fun isOverTrash(rawX: Float, rawY: Float): Boolean {
        val target = trashTarget?.takeIf { it.visibility == View.VISIBLE } ?: return false
        val location = IntArray(2)
        target.getLocationOnScreen(location)
        return rawX >= location[0] && rawX <= location[0] + target.width &&
            rawY >= location[1] && rawY <= location[1] + target.height
    }

    private fun hideTrashTarget() {
        trashTarget?.visibility = View.GONE
    }

    private fun removeActionMenu() {
        actionMenu?.let { windowManager?.removeView(it) }
        actionMenu = null
    }

    private fun removeAvatar() {
        removeActionMenu()
        trashTarget?.let { windowManager?.removeView(it) }
        trashTarget = null
        avatarView?.let { view -> windowManager?.removeView(view) }
        avatarView = null
        getSharedPreferences("rigel_local", MODE_PRIVATE)
            .edit().putBoolean(MainActivity.KEY_OVERLAY_ACTIVE, false).apply()
    }

    override fun onDestroy() {
        removeAvatar()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun overlayWindowType() =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun roundedBackground(color: Int, radius: Int) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
        }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private inner class DragListener(
        private val layoutParams: WindowManager.LayoutParams,
    ) : View.OnTouchListener {
        private var initialX = 0
        private var initialY = 0
        private var touchX = 0f
        private var touchY = 0f
        private var moved = false

        override fun onTouch(view: View, event: MotionEvent): Boolean {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = layoutParams.x
                    initialY = layoutParams.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (kotlin.math.abs(dx) + kotlin.math.abs(dy) > dp(8)) {
                        if (!moved) removeActionMenu()
                        moved = true
                        showTrashTarget()
                    }
                    if (moved) {
                        layoutParams.x = initialX + dx
                        layoutParams.y = initialY + dy
                        windowManager?.updateViewLayout(view, layoutParams)
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved && isOverTrash(event.rawX, event.rawY)) {
                        removeAvatar()
                        stopSelf()
                    } else if (moved) {
                        hideTrashTarget()
                    } else {
                        toggleActionMenu(layoutParams)
                    }
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    hideTrashTarget()
                    return true
                }
            }
            return false
        }
    }

    companion object {
        const val ACTION_START = "com.rigelcompanion.START_FLOATING"
        const val ACTION_STOP = "com.rigelcompanion.STOP_FLOATING"
    }
}
