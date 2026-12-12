
package com.fgl27.twitch

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import hu.klikkertv.app.KlikkerActivity

class MainMenuActivity : Activity() {

    private lateinit var twitch: Button
    private lateinit var klikker: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemUI()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(48), dp(28), dp(48), dp(28))
            setBackgroundColor(Color.rgb(13, 19, 34))
            isFocusable = true
            isFocusableInTouchMode = true
        }

        val title = TextView(this).apply {
            text = "SMART TV"
            textSize = 34f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }

        val subtitle = TextView(this).apply {
            text = "Válassz szolgáltatást"
            textSize = 18f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
        }

        twitch = menuButton("TWITCH") {
            startActivity(Intent(this, PlayerActivity::class.java))
        }

        klikker = menuButton("KLIKKER TV") {
            startActivity(Intent(this, KlikkerActivity::class.java))
        }

        twitch.nextFocusDownId = View.generateViewId()
        klikker.id = twitch.nextFocusDownId
        klikker.nextFocusUpId = twitch.id
        twitch.nextFocusUpId = klikker.id
        klikker.nextFocusDownId = twitch.id

        root.addView(title, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(8)
        })

        root.addView(subtitle, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(36)
        })

        root.addView(twitch, LinearLayout.LayoutParams(dp(360), dp(64)).apply {
            bottomMargin = dp(16)
        })

        root.addView(klikker, LinearLayout.LayoutParams(dp(360), dp(64)))

        setContentView(root)

        twitch.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        klikker.requestFocus()
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        klikker.requestFocus()
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        twitch.performClick()
                        true
                    }
                    else -> false
                }
            } else false
        }

        klikker.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        twitch.requestFocus()
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        twitch.requestFocus()
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        klikker.performClick()
                        true
                    }
                    else -> false
                }
            } else false
        }

        twitch.setOnFocusChangeListener { view, focused ->
            view.setBackgroundColor(
                if (focused) Color.rgb(35, 125, 220)
                else Color.rgb(49, 83, 145)
            )
        }

        klikker.setOnFocusChangeListener { view, focused ->
            view.setBackgroundColor(
                if (focused) Color.rgb(35, 125, 220)
                else Color.rgb(49, 83, 145)
            )
        }

        twitch.post { twitch.requestFocus() }
    }

    private fun menuButton(label: String, action: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 19f
            isAllCaps = false
            typeface = Typeface.DEFAULT_BOLD
            isFocusable = true
            isFocusableInTouchMode = true
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(49, 83, 145))
            setOnClickListener { action() }
        }
    }

    private fun hideSystemUI() {
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUI()
    }
}
