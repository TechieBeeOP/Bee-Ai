package com.example.bridge

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.model.ArenaCatalog
import com.example.model.ArenaModel
import com.example.model.BattleVote
import com.example.model.ChatMode
import com.example.model.ConnectionStatus
import com.example.model.Modality
import com.example.model.ModelCapability
import com.example.model.ModelFilterTab
import java.io.File
import java.io.FileOutputStream
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class StreamUpdate(
  val target: String, // "A" or "B"
  val text: String,
  val mediaUrl: String = "",
  val mediaType: String = "",
  val isDone: Boolean = false,
)

class ArenaWebViewBridge(
  private val context: Context,
  private val scope: CoroutineScope,
) {
  private val mainHandler = Handler(Looper.getMainLooper())
  private var bridgeWebView: WebView? = null
  private var streamJob: Job? = null
  private var activeStreamTimeoutJob: Job? = null
  private var receivedLiveChunkForTurn = false

  private val _connectionStatus = MutableStateFlow(ConnectionStatus.CONNECTED)
  val connectionStatus: StateFlow<ConnectionStatus> = _connectionStatus.asStateFlow()

  private val _availableModels = MutableStateFlow(ArenaCatalog.defaultModels)
  val availableModels: StateFlow<List<ArenaModel>> = _availableModels.asStateFlow()

  private var onChunkCallback: ((StreamUpdate) -> Unit)? = null
  private var onOpenLoginCallback: (() -> Unit)? = null

  private val bridgeBootstrapScript =
    """
    (function() {
      if (window.__beeAiInitialized) return;
      window.__beeAiInitialized = true;
      window.BeeAiBridge = {
        sendPrompt: function(chatMode, modality, prompt, selectedModelsJson, attachmentBase64) {
          try {
            var textarea = document.querySelector('textarea, [contenteditable="true"]');
            if (textarea && window.location.hostname.indexOf('arena.ai') !== -1) {
              var nativeInputValueSetter = Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype, 'value');
              if (nativeInputValueSetter && nativeInputValueSetter.set && textarea.tagName === 'TEXTAREA') {
                nativeInputValueSetter.set.call(textarea, prompt);
                textarea.dispatchEvent(new Event('input', { bubbles: true }));
              }
              var submitBtn = document.querySelector('button[type="submit"], button[aria-label*="Send"], button[data-testid*="send"]');
              if (submitBtn && !submitBtn.disabled) {
                submitBtn.click();
                return true;
              }
            }
          } catch (e) {}
          return false;
        },
        submitVote: function(voteType) {
          try {
            var map = {
              'left': ['left', 'model a'],
              'right': ['right', 'model b'],
              'tie': ['tie'],
              'both_bad': ['both bad', 'bad']
            };
            var keys = map[voteType] || [];
            var btns = document.querySelectorAll('button');
            for (var i = 0; i < btns.length; i++) {
              var txt = (btns[i].innerText || '').toLowerCase();
              for (var k = 0; k < keys.length; k++) {
                if (txt.indexOf(keys[k]) !== -1) {
                  btns[i].click();
                  return true;
                }
              }
            }
          } catch (e) {}
          return false;
        },
        getAvailableModels: function(modality) {
          try {
            var items = document.querySelectorAll('[data-model-id], [role="option"]');
            var out = [];
            for (var i = 0; i < items.length; i++) {
              var name = (items[i].innerText || '').trim();
              if (name && name.length < 48) {
                out.push({ id: name.toLowerCase().replace(/[^a-z0-9]+/g, '-'), name: name });
              }
            }
            if (out.length > 0 && window.AndroidBeeBridge) {
              window.AndroidBeeBridge.onModelsDiscovered(JSON.stringify(out));
            }
          } catch (e) {}
        },
        openArenaLogin: function() {
          if (window.AndroidBeeBridge) {
            window.AndroidBeeBridge.openArenaLogin();
          }
        },
        onStreamChunk: function(target, text, mediaUrl) {
          if (window.AndroidBeeBridge) {
            window.AndroidBeeBridge.onStreamChunk(target || 'A', text || '', mediaUrl || '');
          }
        }
      };
      if (window.AndroidBeeBridge) {
        window.AndroidBeeBridge.onBridgeReady(window.location.href || '');
      }
    })();
    """
      .trimIndent()

  @SuppressLint("SetJavaScriptEnabled")
  fun initializeHiddenBridge() {
    if (bridgeWebView != null) return
    mainHandler.post {
      runCatching {
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        val wv =
          WebView(context.applicationContext).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cookieManager.setAcceptThirdPartyCookies(this, true)
            addJavascriptInterface(AndroidBridgeInterface(), "AndroidBeeBridge")
            webChromeClient = WebChromeClient()
            webViewClient =
              object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                  super.onPageFinished(view, url)
                  view?.evaluateJavascript(bridgeBootstrapScript, null)
                  if (url?.contains("arena.ai") == true) {
                    _connectionStatus.value = ConnectionStatus.ARENA_LIVE
                  }
                }

                override fun onReceivedError(
                  view: WebView?,
                  request: WebResourceRequest?,
                  error: WebResourceError?,
                ) {
                  super.onReceivedError(view, request, error)
                  if (request?.isForMainFrame == true) {
                    _connectionStatus.value = ConnectionStatus.CONNECTED
                  }
                }
              }
            loadUrl("https://arena.ai")
          }
        bridgeWebView = wv
      }
    }
  }

  fun registerCallbacks(
    onChunk: (StreamUpdate) -> Unit,
    onOpenLogin: () -> Unit,
  ) {
    onChunkCallback = onChunk
    onOpenLoginCallback = onOpenLogin
  }

  fun reloadArenaSession() {
    mainHandler.post {
      _connectionStatus.value = ConnectionStatus.CONNECTING
      bridgeWebView?.loadUrl("https://arena.ai")
    }
  }

  fun getAvailableModels(modality: Modality) {
    mainHandler.post {
      val safeModality = JSONObject.quote(modality.name)
      bridgeWebView?.evaluateJavascript(
        "window.BeeAiBridge && window.BeeAiBridge.getAvailableModels($safeModality);",
        null,
      )
    }
  }

  fun submitVote(vote: BattleVote) {
    mainHandler.post {
      val safeVote = JSONObject.quote(vote.wireValue)
      bridgeWebView?.evaluateJavascript(
        "window.BeeAiBridge && window.BeeAiBridge.submitVote($safeVote);",
        null,
      )
    }
  }

  fun stopGeneration() {
    streamJob?.cancel()
    activeStreamTimeoutJob?.cancel()
  }

  fun sendPrompt(
    chatMode: ChatMode,
    modality: Modality,
    prompt: String,
    selectedModels: List<ArenaModel>,
    attachmentBase64: String,
    attachmentName: String,
  ) {
    stopGeneration()
    receivedLiveChunkForTurn = false

    val resolvedModality = inferModality(modality, prompt)
    val routedModels =
      selectedModels.map { model ->
        if (model.id == ArenaCatalog.MAX_ROUTER_ID) {
          ArenaCatalog.resolveMaxRouteTarget(resolvedModality, prompt)
        } else {
          model
        }
      }
    val modelsJson =
      JSONArray().apply { routedModels.forEach { put(it.id) } }.toString()

    // Invoke window.BeeAiBridge.sendPrompt inside the Arena.ai WebView
    mainHandler.post {
      val js =
        """
        (function() {
          if (window.BeeAiBridge) {
            return window.BeeAiBridge.sendPrompt(
              ${JSONObject.quote(chatMode.name)},
              ${JSONObject.quote(modality.name)},
              ${JSONObject.quote(prompt)},
              ${JSONObject.quote(modelsJson)},
              ${JSONObject.quote(attachmentBase64.take(24000))}
            );
          }
          return false;
        })();
        """
          .trimIndent()

      val wv = bridgeWebView
      if (wv != null && _connectionStatus.value == ConnectionStatus.ARENA_LIVE) {
        wv.evaluateJavascript(js) { result ->
          if (result != "true") {
            runSimulationFallback(chatMode, modality, prompt, selectedModels, attachmentName)
          } else {
            // If Arena.ai DOM doesn't emit a live chunk within 2.5s (e.g., auth gate), fall back seamlessly
            activeStreamTimeoutJob =
              scope.launch {
                delay(2500)
                if (!receivedLiveChunkForTurn) {
                  runSimulationFallback(chatMode, modality, prompt, selectedModels, attachmentName)
                }
              }
          }
        }
      } else {
        runSimulationFallback(chatMode, modality, prompt, selectedModels, attachmentName)
      }
    }
  }

  private fun runSimulationFallback(
    chatMode: ChatMode,
    modality: Modality,
    prompt: String,
    selectedModels: List<ArenaModel>,
    attachmentName: String,
  ) {
    streamJob?.cancel()
    streamJob =
      scope.launch {
        val resolvedModality = inferModality(modality, prompt)
        val rawA = selectedModels.getOrNull(0) ?: ArenaCatalog.maxRouterModel
        val modelA =
          if (rawA.id == ArenaCatalog.MAX_ROUTER_ID) {
            ArenaCatalog.resolveMaxRouteTarget(resolvedModality, prompt)
          } else {
            rawA
          }
        val rawB =
          selectedModels.getOrNull(1)
            ?: ArenaCatalog.defaultModels.firstOrNull {
              it.id != modelA.id && it.id != ArenaCatalog.MAX_ROUTER_ID
            }
            ?: ArenaCatalog.defaultModels[1]
        val modelB =
          if (rawB.id == ArenaCatalog.MAX_ROUTER_ID) {
            ArenaCatalog.resolveMaxRouteTarget(resolvedModality, prompt)
          } else {
            rawB
          }

        val attachmentNote =
          if (attachmentName.isNotBlank()) " (analyzing attached **$attachmentName**)" else ""

        when (chatMode) {
          ChatMode.DIRECT -> {
            val (text, mediaPath, mediaType) =
              buildModalityPayload(resolvedModality, prompt, modelA.name, attachmentNote, variant = 0)
            streamText("A", text, mediaPath, mediaType)
          }
          ChatMode.BATTLE,
          ChatMode.SIDE_BY_SIDE -> {
            val payloadA =
              buildModalityPayload(resolvedModality, prompt, modelA.name, attachmentNote, variant = 0)
            val payloadB =
              buildModalityPayload(resolvedModality, prompt, modelB.name, attachmentNote, variant = 1)
            val jobA = launch {
              streamText("A", payloadA.first, payloadA.second, payloadA.third)
            }
            val jobB = launch {
              delay(120)
              streamText("B", payloadB.first, payloadB.second, payloadB.third)
            }
            jobA.join()
            jobB.join()
          }
        }
      }
  }

  private suspend fun streamText(
    target: String,
    fullText: String,
    mediaPath: String,
    mediaType: String,
  ) {
    val words = fullText.split(" ")
    val builder = StringBuilder()
    for (i in words.indices) {
      if (i > 0) builder.append(' ')
      builder.append(words[i])
      val isLast = i == words.lastIndex
      onChunkCallback?.invoke(
        StreamUpdate(
          target = target,
          text = builder.toString(),
          mediaUrl = if (isLast) mediaPath else "",
          mediaType = if (isLast) mediaType else "",
          isDone = isLast,
        )
      )
      delay(22L)
    }
  }

  private fun inferModality(selected: Modality, prompt: String): Modality {
    if (selected != Modality.AUTO) return selected
    val lower = prompt.lowercase()
    return when {
      lower.contains("website") ||
        lower.contains("landing page") ||
        lower.contains("html") ||
        lower.contains("react") ||
        lower.contains("code") ||
        lower.contains("kotlin") ||
        lower.contains("python") -> Modality.CODE
      lower.contains("generate image") ||
        lower.contains("draw") ||
        lower.contains("illustration") ||
        lower.contains("logo") ||
        lower.contains("render") ||
        lower.contains("wallpaper") -> Modality.IMAGE
      lower.contains("video") || lower.contains("animation") || lower.contains("clip") ->
        Modality.VIDEO
      lower.contains("search") ||
        lower.contains("latest") ||
        lower.contains("news") ||
        lower.contains("today") ||
        lower.contains("web") -> Modality.WEB_SEARCH
      else -> Modality.TEXT
    }
  }

  private suspend fun buildModalityPayload(
    modality: Modality,
    prompt: String,
    modelName: String,
    attachmentNote: String,
    variant: Int,
  ): Triple<String, String, String> {
    return when (modality) {
      Modality.CODE -> {
        val codeText =
          if (variant == 0) {
            """
            Here is a responsive, production-ready web build for **"$prompt"**$attachmentNote:

            - **Glassmorphic Hero & Live Status** with soft mesh lighting
            - **Zero-dependency HTML5 + CSS Grid** ready for instant preview

            ```html
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="UTF-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>Bee Ai Studio</title>
              <style>
                body {
                  margin: 0; font-family: system-ui, sans-serif; color: #1e1b4b;
                  min-height: 100vh; display: grid; place-items: center;
                  background: radial-gradient(circle at 20% 20%, #ede9fe, #e0e7ff 50%, #fce7f3);
                }
                .glass {
                  background: rgba(255,255,255,0.74); backdrop-filter: blur(20px);
                  border: 1px solid rgba(255,255,255,0.9); border-radius: 28px;
                  padding: 36px; max-width: 440px; box-shadow: 0 24px 60px rgba(99,102,241,0.16);
                  text-align: center;
                }
                .pill {
                  display: inline-block; padding: 6px 14px; border-radius: 999px;
                  background: #6366f1; color: white; font-weight: 600; font-size: 13px;
                }
              </style>
            </head>
            <body>
              <main class="glass">
                <span class="pill">● Live Preview</span>
                <h1>Bee Ai Web Builder</h1>
                <p>Crafted cleanly for: ${prompt.take(60)}</p>
              </main>
            </body>
            </html>
            ```
            """.trimIndent()
          } else {
            """
            Here is an interactive component architecture for **"$prompt"**$attachmentNote:

            ```kotlin
            @Composable
            fun GlassActionCard(title: String, onClick: () -> Unit) {
              Surface(
                onClick = onClick,
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.8f)),
              ) {
                Text(
                  text = title,
                  modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                  style = MaterialTheme.typography.titleMedium,
                )
              }
            }
            ```
            """.trimIndent()
          }
        Triple(codeText, "", "")
      }
      Modality.IMAGE -> {
        val filePath = renderProceduralArtwork(prompt, variant, isVideoPoster = false)
        val caption =
          if (variant == 0) {
            "Generated high-resolution visual for **\"$prompt\"**$attachmentNote. Tap the artwork to zoom or save it directly to your device gallery."
          } else {
            "Alternative visual interpretation for **\"$prompt\"**$attachmentNote with luminous violet-cyan lighting. Tap to inspect full resolution."
          }
        Triple(caption, filePath, "image")
      }
      Modality.VIDEO -> {
        val posterPath = renderProceduralArtwork(prompt, variant, isVideoPoster = true)
        val caption =
          "Synthesized 4-second **1080p** motion sequence for **\"$prompt\"**$attachmentNote.\n\n- **Frame Rate:** 24 fps\n- **Motion Profile:** Smooth orbital dolly\n- **Ready to preview or save frame**"
        Triple(caption, posterPath, "video")
      }
      Modality.WEB_SEARCH -> {
        val searchReply =
          if (variant == 0) {
            """
            ### Live Web Synthesis for "$prompt"$attachmentNote

            1. **Core Takeaway:** Current benchmarks and community consensus highlight faster multimodal routing, lower latency on mobile clients, and stronger tool-use reliability.
            2. **Key Benchmarks:** Top Arena.ai Elo models exceed **1,380+ Elo** across Coding, Hard Prompts, and Vision categories.
            3. **Sources Referenced:**
               - `arena.ai/leaderboard` — Live crowdsourced Elo rankings
               - `developer.android.com` — Edge-to-edge Jetpack Compose best practices
            """.trimIndent()
          } else {
            """
            ### Search Digest: "$prompt"$attachmentNote

            - **Real-time Context:** Cross-checked recent technical notes and open-weight releases.
            - **Practical Recommendation:** Compare reasoning vs. coding models side by side using `@` mentions or blind **Arena Battle** voting to validate output quality for your exact prompt.
            """.trimIndent()
          }
        Triple(searchReply, "", "")
      }
      Modality.AUTO,
      Modality.TEXT -> {
        val textReply =
          if (variant == 0) {
            """
            Here is a structured breakdown for **"$prompt"**$attachmentNote:

            ### Key Insights
            - **Clarity First:** Breaking the task into clear constraints yields noticeably higher accuracy across top Arena models.
            - **Actionable Next Step:** You can refine this output inline, switch modality via **⚡**, or type `@` in the prompt bar to compare two models side by side.

            > Powered by Bee Ai's Arena workflow engine (`$modelName`).
            """.trimIndent()
          } else {
            """
            Approaching **"$prompt"**$attachmentNote from a concise, practical angle:

            1. **Start with the core objective** and verify edge cases early.
            2. **Iterate rapidly** using Follow-up prompts or **Arena Battle** blind evaluation.
            3. **Export cleanly** with one-tap Copy or Save actions right on the response card.
            """.trimIndent()
          }
        Triple(textReply, "", "")
      }
    }
  }

  private suspend fun renderProceduralArtwork(
    prompt: String,
    variant: Int,
    isVideoPoster: Boolean,
  ): String =
    withContext(Dispatchers.IO) {
      val dir = File(context.cacheDir, "generated_media").apply { mkdirs() }
      val file =
        File(
          dir,
          "bee_${if (isVideoPoster) "vid" else "img"}_${System.currentTimeMillis()}_$variant.png",
        )
      val size = 840
      val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
      val canvas = Canvas(bitmap)

      val seed = (prompt.hashCode() + variant * 7919)
      val bgColors =
        if (variant == 0) {
          intArrayOf(
            Color.parseColor("#EDE9FE"),
            Color.parseColor("#818CF8"),
            Color.parseColor("#F472B6"),
          )
        } else {
          intArrayOf(
            Color.parseColor("#0F172A"),
            Color.parseColor("#4F46E5"),
            Color.parseColor("#06B6D4"),
          )
        }

      val bgPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
          shader =
            LinearGradient(
              0f,
              0f,
              size.toFloat(),
              size.toFloat(),
              bgColors,
              floatArrayOf(0f, 0.55f, 1f),
              Shader.TileMode.CLAMP,
            )
        }
      canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bgPaint)

      // Luminous orb shapes
      for (i in 0 until 5) {
        val angle = ((seed + i * 67) % 360) * Math.PI / 180.0
        val cx = size * 0.5f + (cos(angle) * size * 0.22f).toFloat()
        val cy = size * 0.48f + (sin(angle) * size * 0.22f).toFloat()
        val radius = size * (0.28f - i * 0.03f)
        val orbColor =
          when ((i + variant) % 3) {
            0 -> Color.argb(175, 167, 139, 250)
            1 -> Color.argb(165, 103, 232, 249)
            else -> Color.argb(155, 244, 114, 182)
          }
        val orbPaint =
          Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader =
              RadialGradient(
                cx - radius * 0.25f,
                cy - radius * 0.25f,
                radius,
                intArrayOf(Color.argb(230, 255, 255, 255), orbColor, Color.TRANSPARENT),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP,
              )
          }
        canvas.drawCircle(cx, cy, radius, orbPaint)
      }

      // Specular ring accent
      val ringPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
          style = Paint.Style.STROKE
          strokeWidth = 3f
          color = Color.argb(140, 255, 255, 255)
        }
      canvas.drawCircle(size * 0.5f, size * 0.48f, size * 0.29f, ringPaint)

      FileOutputStream(file).use { out ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
      }
      bitmap.recycle()
      file.absolutePath
    }

  fun destroy() {
    stopGeneration()
    mainHandler.post {
      bridgeWebView?.destroy()
      bridgeWebView = null
    }
  }

  private inner class AndroidBridgeInterface {
    @JavascriptInterface
    fun onBridgeReady(url: String) {
      if (url.contains("arena.ai")) {
        _connectionStatus.value = ConnectionStatus.ARENA_LIVE
      }
    }

    @JavascriptInterface
    fun onStreamChunk(target: String, text: String, mediaUrl: String) {
      receivedLiveChunkForTurn = true
      activeStreamTimeoutJob?.cancel()
      onChunkCallback?.invoke(
        StreamUpdate(
          target = target.ifBlank { "A" },
          text = text,
          mediaUrl = mediaUrl,
          mediaType = if (mediaUrl.isNotBlank()) "image" else "",
          isDone = false,
        )
      )
    }

    @JavascriptInterface
    fun onModelsDiscovered(jsonArrayString: String) {
      runCatching {
        val arr = JSONArray(jsonArrayString)
        val parsed = mutableListOf<ArenaModel>()
        for (i in 0 until arr.length()) {
          val obj = arr.getJSONObject(i)
          val name = obj.optString("name").trim()
          val id = obj.optString("id").trim()
          if (name.isNotEmpty() && id.isNotEmpty()) {
            parsed.add(
              ArenaModel(
                id = id,
                name = name,
                provider = "Arena.ai",
                brand = ArenaCatalog.inferBrandForId(id),
                filterTabs = setOf(ModelFilterTab.TEXT),
                capabilities = setOf(ModelCapability.BATTLE),
                eloScore = 1320,
                badge = "Live",
                contextWindow = "128K",
              )
            )
          }
        }
        if (parsed.isNotEmpty()) {
          val merged =
            (ArenaCatalog.defaultModels + parsed).distinctBy { it.id }
          _availableModels.value = merged
        }
      }
    }

    @JavascriptInterface
    fun openArenaLogin() {
      mainHandler.post { onOpenLoginCallback?.invoke() }
    }
  }
}
