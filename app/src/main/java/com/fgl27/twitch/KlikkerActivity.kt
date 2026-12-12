
package hu.klikkertv.app

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import com.fgl27.twitch.R
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.video.VideoFrameMetadataListener
import androidx.media3.ui.PlayerView
import androidx.media3.ui.TrackSelectionDialogBuilder
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

@OptIn(UnstableApi::class)
class KlikkerActivity : Activity() {

    private lateinit var webView: WebView
    private lateinit var playerView: PlayerView
    private lateinit var chatPanel: FrameLayout
    private var chatMoveMode = false
    private var chatX = 0f
    private var chatY = 0f
    private val chatMoveStep = 20f

    private var chatPositionLoaded = false
    private lateinit var chatMessages: LinearLayout
    private lateinit var chatScroll: ScrollView
    private lateinit var chatHeader: TextView
    private lateinit var status: TextView
    private lateinit var loadingPlayer: ExoPlayer
    private lateinit var loadingPlayerView: PlayerView
    private lateinit var statusContainer: LinearLayout
    private lateinit var diagnostics: TextView
    private lateinit var qualityButton: Button
    private lateinit var chatToggleButton: Button
    private lateinit var refreshButton: Button
    private lateinit var chatSettingsButton: Button
    private lateinit var diagnosticsButton: Button
    private lateinit var root: FrameLayout
    private lateinit var chatControls: LinearLayout

    private val overlayHideHandler = Handler(Looper.getMainLooper())

    private val hideOverlayRunnable = Runnable {
        if (::chatControls.isInitialized) {
            refreshButton.visibility = View.GONE
            chatControls.visibility = View.GONE
            chatToggleButton.visibility = View.GONE
            chatSettingsButton.visibility = View.GONE
            qualityButton.visibility = View.GONE
            diagnosticsButton.visibility = View.GONE
            diagnostics.visibility = View.GONE
            playerView.requestFocus()
        }
    }

    private fun showOverlayControls() {
        if (!nativeStarted.get()) return

        refreshButton.visibility = View.VISIBLE
        chatControls.visibility = View.VISIBLE
        chatToggleButton.visibility = View.VISIBLE
        chatSettingsButton.visibility = View.VISIBLE
        qualityButton.visibility = View.VISIBLE
        diagnosticsButton.visibility = View.VISIBLE

        refreshButton.isFocusable = true
        chatToggleButton.isFocusable = true
        chatSettingsButton.isFocusable = true
        qualityButton.isFocusable = true

        refreshButton.requestFocus()

        overlayHideHandler.removeCallbacks(hideOverlayRunnable)
        overlayHideHandler.postDelayed(hideOverlayRunnable, 5000)
    }
    private var decoderName = "—"
    private var videoFormatText = "—"
    private var droppedFrames = 0
    private var actualFps = -1f
    private var lastFrameReportMs = 0L
    private val renderedFrameCounter = AtomicLong(0L)
    private var lastRenderedFrameCount = 0L
    private val transferredBytesCounter = AtomicLong(0L)
    private var lastTransferredBytes = 0L
    private var downloadSpeedMbps = -1.0
    private val bandwidthSamplesMbps = mutableListOf<Double>()
    private var estimatedBandwidthMbps = -1.0
    private var droppedFramesPerSecond = 0f
    private var streamFrameRate = -1f
    private var playbackStateText = "Indítás előtt"
    private var loadingNow = false
    private var playerErrorText = "nincs"
    private var player: ExoPlayer? = null
    private var downKeyLongPressed = false
    private var lastBackPressTime = 0L
    private val backPressTimeout = 2000L
    private val channelUrl = "https://vaughn.live/KlikkerTV"

    // A tényleges videóadatfolyam
    private val streamUrl =
        "https://stream-cdn-iad3.vaughnsoft.net/play/live_KlikkerTV.flv"

    private val mainHandler = Handler(Looper.getMainLooper())
    private val nativeStarted = AtomicBoolean(false)

    private val prefs by lazy {
        getSharedPreferences("klikker_settings", MODE_PRIVATE)
    }

    private var chatEnabled = true
    private var chatOpacity = 82
    private var chatFontSize = 100
    private var chatWidth = 38
    private var chatHeight = 88
    private var chatNameColorMode = "palette"
    private var selectedChatNameColor = Color.WHITE

    private data class ChatMessageData(
        val username: String,
        val message: String,
        val sourceColor: String
    )

    private val randomChatColors = mutableMapOf<String, Int>()
    private val chatNamePalette = intArrayOf(
        Color.rgb(255, 107, 107),
        Color.rgb(79, 195, 247),
        Color.rgb(129, 199, 132),
        Color.rgb(255, 213, 79),
        Color.rgb(186, 104, 200),
        Color.rgb(255, 138, 101),
        Color.rgb(77, 208, 225),
        Color.rgb(240, 98, 146),
        Color.rgb(174, 213, 129),
        Color.rgb(144, 202, 249)
    )

    private val maxChatMessages = 60

    private val diagnosticsRefreshRunnable = object : Runnable {
        override fun run() {
            if (player != null && !isFinishing) {
                val now = android.os.SystemClock.elapsedRealtime()
                val frameCount = renderedFrameCounter.get()
                val frameDelta = (frameCount - lastRenderedFrameCount).coerceAtLeast(0L)
                val elapsedMs = if (lastFrameReportMs > 0L) (now - lastFrameReportMs).coerceAtLeast(1L) else 1000L
                actualFps = frameDelta * 1000f / elapsedMs.toFloat()
                lastRenderedFrameCount = frameCount
                lastFrameReportMs = now

                val totalBytes = transferredBytesCounter.get()
                val byteDelta = (totalBytes - lastTransferredBytes).coerceAtLeast(0L)
                val instantMbps = byteDelta * 8.0 / (elapsedMs * 1000.0)
                downloadSpeedMbps = instantMbps
                bandwidthSamplesMbps.add(instantMbps)
                while (bandwidthSamplesMbps.size > 5) bandwidthSamplesMbps.removeAt(0)
                estimatedBandwidthMbps = bandwidthSamplesMbps.average()
                lastTransferredBytes = totalBytes

                updateDiagnostics()
                mainHandler.postDelayed(this, 1000)
            }
        }
    }

    /** SmartTV Twitch-szerű, sötét és fókuszra reagáló TV-vezérlőgomb. */
    private fun styleControlButton(button: Button, highlighted: Boolean = false) {
        fun background(focused: Boolean): GradientDrawable = GradientDrawable().apply {
            setColor(when {
                focused -> 0xFF353535.toInt()
                highlighted -> 0xFF252525.toInt()
                else -> 0xCC171717.toInt()
            })
            cornerRadius = dp(5).toFloat()
            setStroke(dp(if (focused) 2 else 1), if (focused) 0xFFFFB000.toInt() else 0xFF555555.toInt())
        }
        button.apply {
            isAllCaps = false
            textSize = 13f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            minHeight = dp(42)
            minimumHeight = dp(42)
            minWidth = dp(72)
            minimumWidth = dp(72)
            setPadding(dp(13), dp(5), dp(13), dp(5))
            stateListAnimator = null
            elevation = dp(2).toFloat()
            this.background = background(false)
            setOnFocusChangeListener { view, focused ->
                view.background = background(focused)
            }
        }
    }

    private fun hideSystemUi() {
        window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                )
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        refreshButton = Button(this).apply {
            text = "↻  Frissítés"
            isAllCaps = false
            isFocusable = false
            isFocusableInTouchMode = false
            visibility = View.GONE

            setOnClickListener {
                reloadChannel()
            }
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemUi()

        chatEnabled = prefs.getBoolean("chat_enabled", true)
        chatOpacity = prefs.getInt("chat_opacity", 82)
        chatFontSize = prefs.getInt("chat_font", 100)
        chatWidth = prefs.getInt("chat_width", 34)
        chatHeight = prefs.getInt("chat_height", 88)
        chatNameColorMode = prefs.getString("chat_name_color_mode", "palette") ?: "palette"

        root = FrameLayout(this)

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            // A webes lejátszó ne indulhasson el automatikusan: a videót kizárólag
            // az alatta futó natív FLV-lejátszó szolgáltatja.
            settings.mediaPlaybackRequiresUserGesture = true
            settings.loadsImagesAutomatically = true
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true

            isFocusable = true
            isFocusableInTouchMode = true
            // A weboldal csak a chat-adatok begyűjtésére marad háttérben.
            // Így a webes videó/reklám felülete soha nem kerül a képernyőre.
            visibility = View.GONE

            addJavascriptInterface(StreamBridge(), "KlikkerBridge")
            webChromeClient = WebChromeClient()

            webViewClient = object : WebViewClient() {

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)

                    installPageObservers()

                    Log.i("KlikkerTV", "WEBOLDAL BETÖLTÖTT: $url")

                    // A csatornaoldal kizárólag a chathez szükséges.
                    // A tényleges videó közvetlenül az FLV URL-ről indul.
                    if (!isFinishing && !nativeStarted.get()) {
                        Log.i("KlikkerTV", "NATÍV FLV INDÍTÁSA – WEBES PLAYER NÉLKÜL")
                        startNativePlayer(streamUrl)
                    }
                }

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest
                ): WebResourceResponse? {
                    return super.shouldInterceptRequest(view, request)
                }
            }
        }

        playerView = PlayerView(this).apply {
            useController = false
            controllerAutoShow = true
            visibility = View.GONE
            isFocusable = true
            isFocusableInTouchMode = true
        }

        chatMessages = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }

        chatScroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            isFocusable = true
            isFocusableInTouchMode = true

            addView(
                chatMessages,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }

        chatHeader = TextView(this).apply {
            text = ""
            visibility = View.GONE
        }

        val chatContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(chatBackgroundColor())
            addView(
                chatHeader,
                LinearLayout.LayoutParams(-1, dp(42))
            )
            addView(
                View(this@KlikkerActivity).apply {
                    setBackgroundColor(0xFF303030.toInt())
                },
                LinearLayout.LayoutParams(-1, dp(1))
            )
            addView(
                chatScroll,
                LinearLayout.LayoutParams(-1, 0, 1f)
            )
        }

        chatPanel = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(chatBackgroundColor())
                cornerRadius = dp(3).toFloat()
                setStroke(dp(1), 0x665A5A5A)
            }
            elevation = dp(5).toFloat()
            addView(chatContent, FrameLayout.LayoutParams(-1, -1))
            visibility = View.GONE
            isFocusable = false
            isClickable = false
        }
        loadingPlayerView = PlayerView(this).apply {
            useController = false
            setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
            setBackgroundColor(Color.TRANSPARENT)
            setShutterBackgroundColor(Color.TRANSPARENT)
            setKeepContentOnPlayerReset(true)
            resizeMode =
                androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT

            controllerAutoShow = false
            controllerHideOnTouch = true
        }

        loadingPlayer = ExoPlayer.Builder(this).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 0f
            setMediaItem(
                MediaItem.fromUri(
                    "android.resource://$packageName/${R.raw.loading}"
                )
            )
            addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    Log.e("LoadingWEBM", "WEBM LEJÁTSZÁSI HIBA", error)
                }

                override fun onPlaybackStateChanged(state: Int) {
                    Log.i("LoadingWEBM", "WEBM állapot: $state")
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    Log.i("LoadingWEBM", "WEBM mozog: $isPlaying")
                }
            })
            prepare()
            playWhenReady = true
        }

        loadingPlayerView.player = loadingPlayer
        status = TextView(this).apply {
            text = "KlikkerTV betöltése…"
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            visibility = View.VISIBLE
        }

        qualityButton = Button(this).apply {
            text = "HD  Minőség"
            isAllCaps = false
            textSize = 14f
            isFocusable = true
            isFocusableInTouchMode = true
            visibility = View.GONE
            setOnClickListener { showQualityDialog() }
        }

        chatToggleButton = Button(this).apply {
            text = if (chatEnabled) "CHAT: BE" else "CHAT: KI"
            isAllCaps = false
            textSize = 12f
            isFocusable = true
            isFocusableInTouchMode = true
            visibility = View.GONE
            setOnClickListener { toggleChat() }
        }

        chatSettingsButton = Button(this).apply {
            text = "⚙  Chat"
            isAllCaps = false
            textSize = 12f
            isFocusable = true
            isFocusableInTouchMode = true
            visibility = View.GONE
            setOnClickListener { showChatSettings() }
        }

        diagnosticsButton = Button(this).apply {
            text = "ⓘ  Diagnosztika"
            isAllCaps = false
            textSize = 12f
            isFocusable = true
            isFocusableInTouchMode = true
            visibility = View.VISIBLE
            setOnClickListener {
                diagnostics.visibility =
                    if (diagnostics.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                if (diagnostics.visibility == View.VISIBLE) updateDiagnostics()
            }
        }

        diagnostics = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundColor(0xB0000000.toInt())
            setPadding(12, 8, 12, 8)
            text = "Lejátszási diagnosztika indul…"
            visibility = View.GONE
        }

        styleControlButton(refreshButton)
        styleControlButton(chatToggleButton, highlighted = chatEnabled)
        styleControlButton(chatSettingsButton)
        styleControlButton(qualityButton)
        styleControlButton(diagnosticsButton)

        root.addView(webView, FrameLayout.LayoutParams(-1, -1))
        root.addView(playerView, FrameLayout.LayoutParams(-1, -1))
        root.addView(chatPanel, chatLayoutParams())

        statusContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(10), dp(16), dp(10))
            setBackgroundColor(0xCC111111.toInt())

            addView(
                status,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )

            addView(
                loadingPlayerView,
                LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                    marginStart = dp(8)
                }
            )

            visibility = View.GONE
        }

        root.addView(
            statusContainer,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER
            }
        )
        chatControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(7), dp(10), dp(7))
            background = GradientDrawable().apply {
                setColor(0xE6090909.toInt())
                cornerRadius = dp(7).toFloat()
                setStroke(dp(1), 0x665A5A5A)
            }
            elevation = dp(8).toFloat()

            val buttonParams = LinearLayout.LayoutParams(-2, dp(44)).apply {
                marginStart = dp(5)
                marginEnd = dp(5)
            }
            addView(refreshButton, buttonParams)
            addView(chatToggleButton, buttonParams)
            addView(chatSettingsButton, buttonParams)
            addView(qualityButton, buttonParams)
            addView(diagnosticsButton, buttonParams)
            visibility = View.GONE
        }

        root.addView(
            diagnostics,
            FrameLayout.LayoutParams(-2, -2).apply {
                gravity = Gravity.TOP or Gravity.START
                setMargins(dp(16), dp(16), dp(16), dp(16))
            }
        )

        root.addView(
            chatControls,
            FrameLayout.LayoutParams(-2, -2).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                setMargins(dp(12), dp(12), dp(12), dp(18))
            }
        )

        setContentView(root)
        // A Vaughn oldal rejtve töltődik be a chat miatt; a képernyőn
        // kizárólag a natív FLV-lejátszó jelenhet meg.
        webView.visibility = View.GONE
        webView.loadUrl(channelUrl)
        status.text = "Közvetlen FLV-kapcsolat indítása…"
        statusContainer.visibility = View.VISIBLE    }

    private fun installPageObservers() {
        val js = """
            (function() {
              if (window.__klikkerObserversInstalled) return;
              window.__klikkerObserversInstalled = true;

              function scanVideo() {
                document.querySelectorAll('video,audio,source').forEach(function(e) {
                  var u = e.currentSrc || e.src;

                  if (u && /\.(m3u8|flv)(\?|$)/i.test(u)) {
                    window.KlikkerBridge.found(u);
                  }
                });
              }

              function scanChat() {
                var box = document.querySelector('#vs_chatv9_chatbox');
                if (!box) return;

                var bodies = box.querySelectorAll(
                  '#vs_chatv9_msg_body, .vs_chatv9_msg_body'
                );

                bodies.forEach(function(body) {
                  if (body.dataset.klikkerSent === '1') return;

                  var parent = body;
                  var userNode = null;

                  for (var i = 0; i < 6 && parent; i++) {
                    userNode = parent.querySelector(
                      '#vs_chatv9_msg_username, .vs_chatv9_msg_username'
                    );

                    if (userNode) break;
                    parent = parent.parentElement;
                  }

                  var message = (body.innerText || body.textContent || '').trim();

                  var username = userNode
                    ? (userNode.innerText || userNode.textContent || '').trim()
                    : 'Néző';

                  if (!message) return;

                  body.dataset.klikkerSent = '1';

                  var color = userNode
                    ? window.getComputedStyle(userNode).color
                    : '#FFFFFF';

                  window.KlikkerBridge.chatMessage(username, message, color);
                });
              }

              scanVideo();
              scanChat();

              if (document.documentElement) {
                new MutationObserver(function() {
                  scanVideo();
                  scanChat();
                }).observe(document.documentElement, {
                  subtree: true,
                  childList: true,
                  attributes: true,
                  attributeFilter: ['src']
                });
              }

              setInterval(function() {
                scanVideo();
                scanChat();
              }, 1200);
            })();
        """.trimIndent()

        webView.evaluateJavascript(js, null)
    }

    private fun chatLayoutParams(): FrameLayout.LayoutParams {
        val metrics = resources.displayMetrics

        val widthPx = (metrics.widthPixels * chatWidth / 100f).toInt()
        val heightPx = (metrics.heightPixels * chatHeight / 100f).toInt()

        if (!chatPositionLoaded) {
            chatX = prefs.getFloat("chat_x", 1.0f)
            chatY = prefs.getFloat("chat_y", 0.0f)
            chatPositionLoaded = true
        }

        val maxX = (metrics.widthPixels - widthPx).coerceAtLeast(0)
        val maxY = (metrics.heightPixels - heightPx).coerceAtLeast(0)

        return FrameLayout.LayoutParams(widthPx, heightPx).apply {
            gravity = Gravity.TOP or Gravity.START
            leftMargin = (chatX * maxX).toInt()
            topMargin = (chatY * maxY).toInt()
        }
    }
    private fun startChatMoveMode() {
        chatMoveMode = true

        updateChatLayout()
        chatPanel.visibility = View.VISIBLE
        playerView.requestFocus()

        Toast.makeText(
            this,
            "Chat mozgatása: nyilak | OK: mentés | Vissza: kilépés",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun moveChat(dx: Int, dy: Int) {
        val metrics = resources.displayMetrics
        val params = chatPanel.layoutParams

        val maxX = (metrics.widthPixels - params.width).coerceAtLeast(1)
        val maxY = (metrics.heightPixels - params.height).coerceAtLeast(1)

        chatX = (chatX + dx.toFloat() / maxX).coerceIn(0f, 1f)
        chatY = (chatY + dy.toFloat() / maxY).coerceIn(0f, 1f)

        updateChatLayout()
    }

    private fun saveChatPosition() {
        prefs.edit()
            .putFloat("chat_x", chatX)
            .putFloat("chat_y", chatY)
            .apply()

        chatMoveMode = false

        Toast.makeText(this, "Chat pozíciója elmentve", Toast.LENGTH_SHORT).show()
    }
    private fun updateChatLayout() {
        if (!::chatPanel.isInitialized) return

        chatPanel.layoutParams = chatLayoutParams()
        chatPanel.background = GradientDrawable().apply {
            setColor(chatBackgroundColor())
            cornerRadius = dp(3).toFloat()
            setStroke(dp(1), 0x665A5A5A)
        }
        if (::chatHeader.isInitialized) chatHeader.setBackgroundColor(0xFF090909.toInt())
        updateChatTextSizes()
    }

    private fun chatBackgroundColor(): Int {
        val alpha = chatOpacity.coerceIn(0, 100) * 255 / 100
        return Color.argb(alpha, 12, 12, 16)
    }

    private fun updateChatTextSizes() {
        if (!::chatMessages.isInitialized) return

        for (i in 0 until chatMessages.childCount) {
            val view = chatMessages.getChildAt(i)
            if (view is TextView) {
                view.textSize = 14f * chatFontSize / 100f
            }
        }
    }

    private fun toggleChat() {
        chatEnabled = !chatEnabled

        prefs.edit()
            .putBoolean("chat_enabled", chatEnabled)
            .apply()

        chatToggleButton.text =
            if (chatEnabled) "CHAT: BE" else "CHAT: KI"

        chatPanel.visibility =
            if (chatEnabled && nativeStarted.get()) View.VISIBLE else View.GONE

        chatToggleButton.requestFocus()
    }

    private fun showChatSettings() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), dp(8))
        }

        fun addSetting(
            label: String,
            initial: Int,
            max: Int,
            onChanged: (Int) -> Unit
        ) {
            val title = TextView(this).apply {
                text = "$label: $initial"
                textSize = 16f
                setTextColor(Color.WHITE)
            }

            val seek = SeekBar(this).apply {
                this.max = max
                progress = initial.coerceIn(0, max)
                setOnSeekBarChangeListener(
                    object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(
                            sb: SeekBar?,
                            value: Int,
                            fromUser: Boolean
                        ) {
                            title.text = "$label: $value"
                            onChanged(value)
                        }

                        override fun onStartTrackingTouch(sb: SeekBar?) {}
                        override fun onStopTrackingTouch(sb: SeekBar?) {}
                    }
                )
            }

            layout.addView(title)
            layout.addView(seek)
        }

        addSetting("Átlátszóság (%)", chatOpacity, 100) {
            chatOpacity = it.coerceAtLeast(10)
            updateChatLayout()
        }

        addSetting("Betűméret (%)", chatFontSize, 180) {
            chatFontSize = it.coerceAtLeast(50)
            updateChatTextSizes()
        }

        addSetting("Ablak szélessége (%)", chatWidth, 70) {
            chatWidth = it.coerceAtLeast(20)
            updateChatLayout()
        }

        addSetting("Ablak magassága (%)", chatHeight, 100) {
            chatHeight = it.coerceAtLeast(20)
            updateChatLayout()
        }

        val colorModeTitle = TextView(this).apply {
            text = "Felhasználónevek színe"
            textSize = 16f
            setTextColor(Color.WHITE)
            setPadding(0, dp(12), 0, dp(4))
        }
        layout.addView(colorModeTitle)

        val colorModeGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
        }
        val paletteRadio = RadioButton(this).apply {
            id = View.generateViewId()
            text = "Előre megadott színpaletta"
            setTextColor(Color.WHITE)
            isChecked = chatNameColorMode == "palette"
        }
        val defaultRadio = RadioButton(this).apply {
            id = View.generateViewId()
            text = "Alapértelmezett színek"
            setTextColor(Color.WHITE)
            isChecked = chatNameColorMode == "default"
        }
        colorModeGroup.addView(paletteRadio)
        colorModeGroup.addView(defaultRadio)
        layout.addView(colorModeGroup)

        val palettePreview = TextView(this).apply {
            text = "●  ●  ●  ●  ●  ●  ●  ●"
            textSize = 21f
            setTextColor(Color.WHITE)
            setPadding(0, dp(2), 0, dp(8))
        }
        val preview = SpannableString("●  ●  ●  ●  ●  ●  ●  ●")
        var colorIndex = 0
        for (i in preview.indices) {
            if (preview[i] == '●') {
                preview.setSpan(
                    ForegroundColorSpan(chatNamePalette[colorIndex % chatNamePalette.size]),
                    i,
                    i + 1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                colorIndex++
            }
        }
        palettePreview.text = preview
        layout.addView(palettePreview)

        var selectedColor = prefs.getInt(
            "chat_name_color",
            chatNamePalette[0]
        )

        val colorSelector = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        chatNamePalette.forEachIndexed { index, color ->

            val colorButton = TextView(this).apply {
                text = if (color == selectedColor) "✓" else ""
                textSize = 18f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                isFocusable = true
                isClickable = true

                layoutParams = LinearLayout.LayoutParams(
                    dp(32),
                    dp(32)
                ).apply {
                    setMargins(dp(4), dp(4), dp(4), dp(4))
                }

                fun refreshAppearance(focused: Boolean = isFocused) {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(color)

                        when {
                            color == selectedColor -> setStroke(dp(3), Color.WHITE)
                            focused -> setStroke(dp(3), Color.YELLOW)
                            else -> setStroke(dp(1), Color.GRAY)
                        }
                    }
                }

                refreshAppearance()

                setOnFocusChangeListener { _, hasFocus ->
                    refreshAppearance(hasFocus)
                }

                setOnClickListener {
                    selectedColor = color

                    for (i in 0 until colorSelector.childCount) {
                        val button = colorSelector.getChildAt(i) as TextView
                        button.text =
                            if (chatNamePalette[i] == selectedColor) "✓" else ""

                        val buttonColor = chatNamePalette[i]
                        val focused = button.isFocused

                        button.background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(buttonColor)

                            when {
                                buttonColor == selectedColor ->
                                    setStroke(dp(3), Color.WHITE)
                                focused ->
                                    setStroke(dp(3), Color.YELLOW)
                                else ->
                                    setStroke(dp(1), Color.GRAY)
                            }
                        }
                    }
                }
            }

            colorSelector.addView(colorButton)
        }

        layout.addView(colorSelector)


        val moveButton = Button(this).apply {
            text = "Chat mozgatása"
            isFocusable = true
        }
        layout.addView(moveButton)

        val dialog = AlertDialog.Builder(this)
            .setTitle("Chat beállítások")
            .setView(layout)
            .setPositiveButton("Mentés") { _, _ ->
                chatNameColorMode =
                    if (defaultRadio.isChecked) "default" else "palette"
                prefs.edit()
                    .putInt("chat_opacity", chatOpacity)
                    .putInt("chat_font", chatFontSize)
                    .putInt("chat_width", chatWidth)
                    .putInt("chat_name_color", selectedColor)
                    .putInt("chat_height", chatHeight)
                    .putString("chat_name_color_mode", chatNameColorMode)
                    .apply()

                randomChatColors.clear()
                selectedChatNameColor = selectedColor
                recolorExistingChatMessages()
                updateChatLayout()
                chatSettingsButton.requestFocus()
            }
            .setNegativeButton("Mégse") { _, _ ->
                chatOpacity = prefs.getInt("chat_opacity", 82)
                chatFontSize = prefs.getInt("chat_font", 100)
                chatWidth = prefs.getInt("chat_width", 34)
                chatHeight = prefs.getInt("chat_height", 88)
                updateChatLayout()
            }
            .create()

        moveButton.setOnClickListener {
            dialog.dismiss()
            startChatMoveMode()
        }

        dialog.show()
    }

    private fun addChatMessage(
        username: String,
        message: String,
        cssColor: String
    ) {
        if (!::chatMessages.isInitialized) return

        val safeUser = username.ifBlank { "Néző" }.take(40)
        val safeMessage = message.trim().take(500)
        if (safeMessage.isBlank()) return

        val line = TextView(this).apply {
            textSize = 14f * chatFontSize / 100f
            setTextColor(Color.WHITE)
            setPadding(dp(8), dp(5), dp(8), dp(5))
            maxLines = 5
            tag = ChatMessageData(safeUser, safeMessage, cssColor)
            text = buildChatMessageText(safeUser, safeMessage, cssColor)
            setBackgroundColor(0x14111111.toInt())
        }

        chatMessages.addView(line)
        chatMessages.addView(
            View(this).apply {
                setBackgroundColor(0xFF292929.toInt())
            },
            LinearLayout.LayoutParams(-1, dp(1))
        )

        while (chatMessages.childCount > maxChatMessages * 2) {
            chatMessages.removeViewAt(0)
            if (chatMessages.childCount > 0) chatMessages.removeViewAt(0)
        }

        chatScroll.post {
            chatScroll.fullScroll(View.FOCUS_DOWN)
        }
    }

    private fun buildChatMessageText(
        username: String,
        message: String,
        sourceColor: String
    ): SpannableString {
        val content = SpannableString("$username: $message")
        val userColor = resolveChatNameColor(username, sourceColor)

        content.setSpan(
            ForegroundColorSpan(userColor),
            0,
            username.length.coerceAtMost(content.length),
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        content.setSpan(
            StyleSpan(Typeface.BOLD),
            0,
            username.length.coerceAtMost(content.length),
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        return content
    }

    private fun resolveChatNameColor(username: String, sourceColor: String): Int {
        return if (chatNameColorMode == "default") {
            try {
                Color.parseColor(sourceColor)
            } catch (e: Exception) {
                Color.WHITE
            }
        } else {
            selectedChatNameColor
        }
    }

    private fun recolorExistingChatMessages() {
        if (!::chatMessages.isInitialized) return
        for (i in 0 until chatMessages.childCount) {
            val line = chatMessages.getChildAt(i) as? TextView ?: continue
            val data = line.tag as? ChatMessageData ?: continue
            line.text = buildChatMessageText(
                data.username,
                data.message,
                data.sourceColor
            )
        }
    }

    private fun parseCssColor(value: String): Int {
        return try {
            when {
                value.startsWith("#") -> Color.parseColor(value)

                value.startsWith("rgb") -> {
                    val numbers = Regex("\\d+")
                        .findAll(value)
                        .map { it.value.toInt() }
                        .toList()

                    if (numbers.size >= 3) {
                        Color.rgb(numbers[0], numbers[1], numbers[2])
                    } else {
                        Color.WHITE
                    }
                }

                else -> Color.WHITE
            }
        } catch (_: Exception) {
            Color.WHITE
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private inner class StreamBridge {

        @JavascriptInterface
        fun found(url: String) {
            if (
                !url.startsWith("https://") &&
                !url.startsWith("http://")
            ) return

            if (nativeStarted.get()) return

            mainHandler.post {
                if (!nativeStarted.get()) {
                    startNativePlayer(streamUrl)
                }
            }
        }
        @JavascriptInterface
        fun chatMessage(
            username: String,
            message: String,
            color: String
        ) {
            mainHandler.post {
                addChatMessage(username, message, color)
            }
        }
    }

    private fun startNativePlayer(url: String) {
        Log.i(
            "KlikkerTV",
            "START HÍVÁS | URL=$url | nativeStarted=${nativeStarted.get()}"
        )
        if (isFinishing || nativeStarted.get()) return

        if (
            !url.contains(".m3u8", ignoreCase = true) &&
            !url.contains(".flv", ignoreCase = true)
        ) {
            return
        }

        nativeStarted.set(true)

        try {
            val cookie = CookieManager.getInstance().getCookie(url)

            val userAgent = webView.settings.userAgentString

            val headers = mutableMapOf(
                "Referer" to channelUrl,
                "Origin" to "https://vaughn.live",
                "User-Agent" to userAgent
            )

            if (!cookie.isNullOrBlank()) {
                headers["Cookie"] = cookie
            }

            val transferListener = object : TransferListener {
                override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
                override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
                override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
                    if (isNetwork && bytesTransferred > 0) transferredBytesCounter.addAndGet(bytesTransferred.toLong())
                }
                override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
            }

            val httpFactory = DefaultHttpDataSource.Factory()
                .setTransferListener(transferListener)
                .setUserAgent(userAgent)
                .setDefaultRequestProperties(headers)
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(30000)
                .setReadTimeoutMs(30000)

            val loadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(15000, 50000, 2500, 5000)
                .build()

            player = ExoPlayer.Builder(this)
                .setLoadControl(loadControl)
                .setMediaSourceFactory(
                    DefaultMediaSourceFactory(this)
                        .setDataSourceFactory(httpFactory)
                )
                .build()
                .also { exo ->

                    playerView.player = exo
                    exo.setVideoFrameMetadataListener(
                        VideoFrameMetadataListener { _, _, _, _ ->
                            renderedFrameCounter.incrementAndGet()
                        }
                    )

                    exo.addAnalyticsListener(
                        object : AnalyticsListener {

                            override fun onVideoDecoderInitialized(
                                eventTime: AnalyticsListener.EventTime,
                                decoderName: String,
                                initializationDurationMs: Long
                            ) {
                                this@KlikkerActivity.decoderName = decoderName
                                updateDiagnostics()
                            }

                            override fun onVideoInputFormatChanged(
                                eventTime: AnalyticsListener.EventTime,
                                format: Format,
                                decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?
                            ) {
                                streamFrameRate = format.frameRate
                                val sourceFpsText =
                                    if (format.frameRate > 0f) {
                                        String.format(Locale.US, "%.2f FPS", format.frameRate)
                                    } else {
                                        "FPS nincs megadva"
                                    }

                                val codec = format.sampleMimeType ?: "ismeretlen kodek"
                                val bitrateText = if (format.bitrate > 0) {
                                    " | ${format.bitrate / 1000} kbps"
                                } else {
                                    ""
                                }

                                videoFormatText =
                                    "${format.width}x${format.height} | $sourceFpsText | $codec$bitrateText"

                                updateDiagnostics()
                            }

                            override fun onDroppedVideoFrames(
                                eventTime: AnalyticsListener.EventTime,
                                droppedFrames: Int,
                                elapsedMs: Long
                            ) {
                                this@KlikkerActivity.droppedFrames += droppedFrames
                                droppedFramesPerSecond =
                                    if (elapsedMs > 0L) droppedFrames * 1000f / elapsedMs else 0f
                                updateDiagnostics()
                            }

                        }
                    )


                    exo.addListener(
                        object : Player.Listener {

                            override fun onPlayerError(error: PlaybackException) {
                                mainHandler.removeCallbacks(diagnosticsRefreshRunnable)

                                playerErrorText =
                                    "${error.errorCodeName}: ${error.message ?: "ismeretlen hiba"}"
                                playbackStateText = "Lejátszási hiba"

                                updateDiagnostics()

                                Log.e(
                                    "KlikkerTV",
                                    "LEJÁTSZÁSI HIBA: ${error.errorCodeName}",
                                    error
                                )

                                chatPanel.visibility = View.GONE
                                playerView.visibility = View.GONE
                                webView.visibility = View.GONE

                                status.text =
                                    "A közvetlen FLV-lejátszás hibázott. Próbáld újra a Frissítés gombbal."

                                statusContainer.visibility = View.VISIBLE

                                mainHandler.postDelayed(
                                    { statusContainer.visibility = View.GONE },
                                    3500
                                )

                                nativeStarted.set(false)
                            }

                            override fun onPlaybackStateChanged(playbackState: Int) {
                                playbackStateText = when (playbackState) {
                                    Player.STATE_BUFFERING -> "Pufferelés"
                                    Player.STATE_READY -> "Lejátszásra kész"
                                    Player.STATE_ENDED -> "Lejátszás vége"
                                    else -> "Várakozás"
                                }

                                when (playbackState) {
                                    Player.STATE_READY -> {
                                        statusContainer.visibility = View.GONE
                                    }

                                    Player.STATE_BUFFERING -> {
                                        status.text = "Pufferelés…"
                                        status.visibility = View.VISIBLE
                                        statusContainer.visibility = View.VISIBLE
                                    }
                                }

                                updateDiagnostics()
                            }

                            override fun onIsLoadingChanged(isLoading: Boolean) {
                                loadingNow = isLoading
                                updateDiagnostics()
                            }
                        }
                    )



                    // Az eredeti weboldal videóinak és hangjainak leállítása
                    webView.evaluateJavascript(
                        """
    (function() {
        document.querySelectorAll('video, audio').forEach(function(media) {
            media.pause();
            media.muted = true;
            media.removeAttribute('autoplay');
        });
    })();
    """.trimIndent(),
                        null
                    )
                    webView.onPause()

                    webView.evaluateJavascript(
                        """
    (function() {
        document.querySelectorAll('video, audio').forEach(function(media) {
            media.pause();
            media.muted = true;
            media.src = '';
            media.load();
        });
        if (window.stop) window.stop();
    })();
    """.trimIndent(),
                        null
                    )
                    webView.visibility = View.GONE
                    playerView.visibility = View.VISIBLE
                    chatToggleButton.visibility = View.GONE
                    chatSettingsButton.visibility = View.GONE
                    chatControls.visibility = View.GONE

                    chatPanel.visibility = if (chatEnabled) View.VISIBLE else View.GONE

                    diagnostics.visibility = View.GONE
                    qualityButton.visibility = View.GONE

                    overlayHideHandler.removeCallbacks(hideOverlayRunnable)

                    droppedFrames = 0
                    droppedFramesPerSecond = 0f
                    actualFps = -1f
                    streamFrameRate = -1f
                    lastFrameReportMs = 0L
                    renderedFrameCounter.set(0L)
                    lastRenderedFrameCount = 0L
                    transferredBytesCounter.set(0L)
                    lastTransferredBytes = 0L
                    downloadSpeedMbps = -1.0
                    bandwidthSamplesMbps.clear()
                    estimatedBandwidthMbps = -1.0
                    decoderName = "dekóder keresése…"
                    videoFormatText = "formátum keresése…"
                    playbackStateText = "Indítás"
                    loadingNow = true
                    playerErrorText = "nincs"

                    updateDiagnostics()

                            status.text = "Natív lejátszó indítása…"
                            statusContainer.visibility = View.VISIBLE
                    exo.setMediaItem(MediaItem.fromUri(url))
                    exo.prepare()
                    exo.playWhenReady = true

                    mainHandler.removeCallbacks(diagnosticsRefreshRunnable)
                    mainHandler.post(diagnosticsRefreshRunnable)
                    playerView.post {
                        if (!isFinishing &&
                            !isDestroyed &&
                            playerView.visibility == View.VISIBLE
                        ) {
                            playerView.isFocusable = true
                            playerView.isFocusableInTouchMode = true
                            playerView.requestFocus()
                        }
                    }
                }

        } catch (e: Exception) {
            Log.e("KlikkerTV", "Lejátszóindítási kivétel", e)

            nativeStarted.set(false)

            if (::playerView.isInitialized) {
                playerView.visibility = View.GONE
            }

            if (::chatPanel.isInitialized) {
                chatPanel.visibility = View.GONE
            }

            if (::webView.isInitialized) {
                webView.visibility = View.GONE
            }
    if (::status.isInitialized && ::statusContainer.isInitialized) {
        status.text = "Nem sikerült elindítani a közvetlen FLV-lejátszást. Frissítsd a csatornát."
        statusContainer.visibility = View.VISIBLE
    }
}
}

private fun showQualityDialog() {
        val exo = player ?: return

        val videoTrackCount = exo.currentTracks.groups
            .filter { it.type == C.TRACK_TYPE_VIDEO }
            .sumOf { it.length }

        if (videoTrackCount <= 1) {
            Toast.makeText(
                this,
                "A csatorna jelenleg csak egy videóminőséget kínál.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        TrackSelectionDialogBuilder(
            this,
            "Videóminőség",
            exo,
            C.TRACK_TYPE_VIDEO
        )
            .setAllowAdaptiveSelections(false)
            .setShowDisableOption(false)
            .build()
            .show()
    }

    private fun updateDiagnostics() {
        if (!::diagnostics.isInitialized) return

        mainHandler.post {
            val exo = player
            val bufferSeconds = if (exo != null) {
                ((exo.bufferedPosition - exo.currentPosition).coerceAtLeast(0L)) / 1000f
            } else {
                0f
            }
            val positionSeconds = (exo?.currentPosition ?: 0L) / 1000f

            val measuredFpsText = if (actualFps >= 0f) {
                String.format(Locale.US, "%.1f FPS", actualFps)
            } else {
                "képkockákra vár"
            }
            val dropRateText = String.format(Locale.US, "%.1f / mp", droppedFramesPerSecond)
            val estimateText = if (estimatedBandwidthMbps >= 0.0) {
                String.format(Locale.US, "%.2f Mbps (5 mp átlag)", estimatedBandwidthMbps)
            } else {
                "adatgyűjtés…"
            }
            val networkText = if (downloadSpeedMbps >= 0.0) {
                String.format(Locale.US, "%.2f Mbps", downloadSpeedMbps)
            } else {
                "adatgyűjtés…"
            }

            diagnostics.text =
                "DEKÓDER: $decoderName\n" +
                "FORMÁTUM: $videoFormatText\n" +
                "MÉRT FPS: $measuredFpsText\n" +
                "ELDOBOTT KÉPKOCKA: $droppedFrames ($dropRateText)\n" +
                "LETÖLTÉSI SEBESSÉG: $networkText\n" +
                "SÁVSZÉL-BECSLÉS: $estimateText\n" +
                "PUFFER: ${String.format(Locale.US, "%.1f", bufferSeconds)} mp | " +
                    "POZÍCIÓ: ${String.format(Locale.US, "%.1f", positionSeconds)} mp\n" +
                "ÁLLAPOT: $playbackStateText | BETÖLTÉS: ${if (loadingNow) "igen" else "nem"}\n" +
                "HIBA: $playerErrorText"
        }
    }


    private fun reloadChannel() {
        mainHandler.removeCallbacks(diagnosticsRefreshRunnable)
        overlayHideHandler.removeCallbacks(hideOverlayRunnable)

        // A lejátszó szabályos leállítása
        playerView.player = null
        player?.release()
        player = null

        nativeStarted.set(false)

        if (::playerView.isInitialized) {
            playerView.visibility = View.GONE
        }

        if (::chatPanel.isInitialized) {
            chatPanel.visibility = View.GONE
        }

        if (::diagnostics.isInitialized) {
            diagnostics.visibility = View.GONE
        }

        // A vezérlőgombokat nem rejtjük el!
        if (::chatControls.isInitialized) {
            chatControls.visibility = View.VISIBLE
        }

        if (::qualityButton.isInitialized) {
            qualityButton.visibility = View.VISIBLE
        }

        if (::chatToggleButton.isInitialized) {
            chatToggleButton.visibility = View.VISIBLE
        }

        if (::chatSettingsButton.isInitialized) {
            chatSettingsButton.visibility = View.VISIBLE
        }

        if (::status.isInitialized && ::statusContainer.isInitialized) {
            status.text = "Csatorna frissítése…"
            status.visibility = View.VISIBLE
            statusContainer.visibility = View.VISIBLE
        }
        // A háttérben maradó WebView nem kaphat fókuszt.
        webView.isFocusable = false
        webView.isFocusableInTouchMode = false
        webView.visibility = View.GONE

        // A távirányító fókuszának visszaadása az alkalmazásnak.
        root.isFocusableInTouchMode = true
        root.requestFocus()

        webView.post {
            if (!isFinishing && !isDestroyed) {
                webView.reload()
            }
        }
    }



    override fun dispatchKeyEvent(event: KeyEvent): Boolean {

        // Chat mozgatása
        if (playerView.visibility == View.VISIBLE && chatMoveMode) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        moveChat(-dp(20), 0)
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        moveChat(dp(20), 0)
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        moveChat(0, -dp(20))
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        moveChat(0, dp(20))
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_BACK -> {
                        saveChatPosition()
                        return true
                    }
                }
            }
            return true
        }

        // VISSZA GOMB
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {

            if (event.action == KeyEvent.ACTION_UP) {

                val currentTime = System.currentTimeMillis()

                // Ha a vezérlők láthatók, csak elrejtjük őket.
                if (playerView.visibility == View.VISIBLE) {

                    val overlayVisible =
                        chatControls.visibility == View.VISIBLE

                    if (overlayVisible) {
                        overlayHideHandler.removeCallbacks(hideOverlayRunnable)

                        refreshButton.visibility = View.GONE
                        chatControls.visibility = View.GONE
                        chatToggleButton.visibility = View.GONE
                        chatSettingsButton.visibility = View.GONE
                        qualityButton.visibility = View.GONE
                        diagnosticsButton.visibility = View.GONE
                        playerView.hideController()
                        playerView.requestFocus()

                        lastBackPressTime = 0L
                        return true
                    }
                }

                // Második Vissza: kilépés
                if (
                    lastBackPressTime != 0L &&
                    currentTime - lastBackPressTime < backPressTimeout
                ) {
                    overlayHideHandler.removeCallbacks(hideOverlayRunnable)
                    lastBackPressTime = 0L
                    finish()
                    return true
                }

                // Első Vissza: figyelmeztetés
                lastBackPressTime = currentTime

                val backToast = Toast.makeText(
                    this,
                    "Nyomd meg még egyszer a Vissza gombot a kilépéshez!",
                    Toast.LENGTH_SHORT
                )
                backToast.setGravity(Gravity.CENTER, 0, 0)
                backToast.show()
            }

            return true
        }

        // A többi távirányító-gomb csak akkor működik,
        // amikor a natív lejátszó látható.
        if (playerView.visibility == View.VISIBLE) {

            val overlayVisible =
                chatControls.visibility == View.VISIBLE

            // OK: vezérlők előhívása
            if (
                !overlayVisible &&
                (event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                        event.keyCode == KeyEvent.KEYCODE_ENTER)
            ) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    showOverlayControls()
                }
                return true
            }

            // Látható vezérlők: normál navigáció
            if (overlayVisible) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    overlayHideHandler.removeCallbacks(hideOverlayRunnable)
                    overlayHideHandler.postDelayed(hideOverlayRunnable, 5000)
                }
                return super.dispatchKeyEvent(event)
            }

            // BALRA: chat beállítások
            if (
                event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT &&
                event.action == KeyEvent.ACTION_DOWN &&
                event.repeatCount == 0 &&
                !chatScroll.hasFocus()
            ) {
                showChatSettings()
                return true
            }

            // LE: rövid nyomás = chat ki/be, hosszú = görgetés
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {

                if (event.action == KeyEvent.ACTION_DOWN) {

                    if (event.repeatCount == 0) {
                        downKeyLongPressed = false
                        return true
                    }

                    downKeyLongPressed = true
                    chatPanel.visibility = View.VISIBLE

                    if (!chatScroll.hasFocus()) {
                        chatScroll.requestFocus()
                    }

                    return super.dispatchKeyEvent(event)
                }

                if (event.action == KeyEvent.ACTION_UP) {

                    if (!downKeyLongPressed) {
                        chatPanel.visibility =
                            if (chatPanel.visibility == View.VISIBLE) View.GONE
                            else View.VISIBLE

                        playerView.requestFocus()
                        return true
                    }

                    downKeyLongPressed = false
                    return super.dispatchKeyEvent(event)
                }
            }
        }

        return super.dispatchKeyEvent(event)
    }


    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            reloadChannel()
            return true
        }

        if (
            keyCode == KeyEvent.KEYCODE_INFO ||
            keyCode == KeyEvent.KEYCODE_I
        ) {
            diagnostics.visibility =
                if (diagnostics.visibility == View.VISIBLE) View.GONE
                else View.VISIBLE

            return true
        }

        if (
            keyCode == KeyEvent.KEYCODE_C ||
            keyCode == KeyEvent.KEYCODE_CAPTIONS
        ) {
            if (playerView.visibility == View.VISIBLE) {
                toggleChat()
            }
            return true
        }

        return super.onKeyDown(keyCode, event)
    }


    override fun onDestroy() {
        overlayHideHandler.removeCallbacks(hideOverlayRunnable)
        mainHandler.removeCallbacks(diagnosticsRefreshRunnable)

        player?.release()
        if (::loadingPlayer.isInitialized) {
            loadingPlayer.release()
        }
        player = null

        if (::webView.isInitialized) {
            webView.stopLoading()
            webView.destroy()
        }

        super.onDestroy()
    }
}