package com.regalo.hellokitty3d

import android.app.AlertDialog
import android.graphics.Color
import android.media.ToneGenerator
import android.media.AudioManager
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private lateinit var glSurfaceView: GLSurfaceView
    private lateinit var renderer: KittyRenderer3D
    private lateinit var statusBanner: TextView
    private var lastTouchX = 0f
    private var downX = 0f
    private var downY = 0f

    private var loveLetterMessage: String =
        "Eres lo más bonito que tengo. Te hice este rincón con todo mi cariño para sacarte una sonrisa hoy y siempre."

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("kitty_gift_prefs", MODE_PRIVATE)
        loveLetterMessage = prefs.getString("letter_msg", loveLetterMessage) ?: loveLetterMessage

        val root = FrameLayout(this)

        glSurfaceView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(3)
            renderer = KittyRenderer3D(this@MainActivity) { msg ->
                runOnUiThread {
                    statusBanner.text = msg
                    playCuteTone()
                }
            }
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }

        glSurfaceView.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    lastTouchX = event.x
                    downX = event.x
                    downY = event.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.x - lastTouchX
                    renderer.yawAngle += dx * 0.012f
                    lastTouchX = event.x
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (abs(event.x - downX) < 18f && abs(event.y - downY) < 18f) {
                        renderer.triggerInteraction("Hello Kitty se alegra de verte ♡")
                    }
                    true
                }
                else -> false
            }
        }

        root.addView(glSurfaceView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(24, 48, 24, 16)
            setBackgroundColor(Color.argb(135, 255, 255, 255))
        }

        statusBanner = TextView(this).apply {
            text = "Hello Kitty 3D ♡"
            textSize = 16f
            setTextColor(Color.rgb(90, 35, 70))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val letterBtn = Button(this).apply {
            text = "💌 Carta"
            setOnClickListener { showLoveLetterDialog() }
        }

        val sleepBtn = Button(this).apply {
            text = "🌙 Dormir"
            setOnClickListener {
                renderer.isAsleep = !renderer.isAsleep
                statusBanner.text = if (renderer.isAsleep) "Dulces sueños..." else "¡Buenos días!"
            }
        }

        topBar.addView(statusBanner)
        topBar.addView(letterBtn)
        topBar.addView(sleepBtn)

        root.addView(topBar, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP
        ))

        val bottomPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 16, 20, 36)
            setBackgroundColor(Color.argb(175, 255, 245, 250))
        }

        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        val rooms = listOf("🏠 Cuarto" to 0, "🍳 Cocina" to 1, "🛁 Baño" to 2, "👗 Vestidor" to 3)
        for ((label, idx) in rooms) {
            val btn = Button(this).apply {
                text = label
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    renderer.roomMode = idx
                    if (idx == 2) {
                        renderer.outfitMode = 3
                        renderer.hasSoapFoam = true
                        statusBanner.text = "¡A bañarse! Toca 'Enjuagar' para quitar la espuma"
                    } else if (renderer.outfitMode == 3) {
                        renderer.outfitMode = 0
                        renderer.hasSoapFoam = false
                    }
                }
            }
            row1.addView(btn)
        }

        val burgerOutfitBtn = Button(this).apply {
            text = "🍔 Traje Burger"
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                renderer.outfitMode = 1
                renderer.triggerInteraction("¡Traje de hamburguesa puesto!")
            }
        }

        val pinkDressBtn = Button(this).apply {
            text = "🌸 Vestido"
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                renderer.outfitMode = 2
                renderer.triggerInteraction("¡Qué lindo vestido!")
            }
        }

        val rinseBtn = Button(this).apply {
            text = "🚿 Enjuagar"
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                renderer.hasSoapFoam = false
                renderer.triggerInteraction("¡Limpia y perfumada!")
            }
        }

        row2.addView(burgerOutfitBtn)
        row2.addView(pinkDressBtn)
        row2.addView(rinseBtn)

        bottomPanel.addView(row1)
        bottomPanel.addView(row2)

        root.addView(bottomPanel, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        ))

        setContentView(root)
    }

    private fun showLoveLetterDialog() {
        val input = EditText(this).apply {
            setText(loveLetterMessage)
            minLines = 3
        }
        AlertDialog.Builder(this)
            .setTitle("💌 Para ti")
            .setView(input)
            .setPositiveButton("Guardar") { _, _ ->
                loveLetterMessage = input.text.toString()
                getSharedPreferences("kitty_gift_prefs", MODE_PRIVATE)
                    .edit()
                    .putString("letter_msg", loveLetterMessage)
                    .apply()
            }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    private fun playCuteTone() {
        try {
            val tg = ToneGenerator(AudioManager.STREAM_MUSIC, 65)
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
        } catch (_: Exception) {
        }
    }

    override fun onResume() {
        super.onResume()
        glSurfaceView.onResume()
    }

    override fun onPause() {
        super.onPause()
        glSurfaceView.onPause()
    }
}
