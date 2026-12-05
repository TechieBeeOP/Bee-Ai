package com.example.bridge

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.ViewGroup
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class StreamUpdate(
  val target: String,
  val text: String,
  val mediaUrl: String = "",
  val mediaType: String = "",
  val isDone: Boolean = false,
)

private data class QueuedPromptRequest(
  val chatMode: ChatMode,
  val modality: Modality,
  val prompt: String,
  val selectedModels: List<ArenaModel>,
  val attachmentBase64: String,
  val attachmentName: String,
)

class ArenaWebViewBridge(
  private val context: Context,
  private val scope: CoroutineScope,
) {
  private val mainHandler = Handler(Looper.getMainLooper())
  private var sharedWebView: WebView? = null
  private var pollingJob: Job? = null
  private var watchdogJob: Job? = null
  private var pendingRequest: QueuedPromptRequest? = null
  private var isChallengePopupVisible = false
  private var lastChallengeTriggerMs = 0L

  private val _connectionStatus = MutableStateFlow(ConnectionStatus.CONNECTING)
  val connectionStatus: StateFlow<ConnectionStatus> = _connectionStatus.asStateFlow()

  private val _availableModels = MutableStateFlow(ArenaCatalog.defaultModels)
  val availableModels: StateFlow<List<ArenaModel>> = _availableModels.asStateFlow()

  private val _challengeReason = MutableStateFlow<String?>(null)
  val challengeReason: StateFlow<String?> = _challengeReason.asStateFlow()

  private var onChunkCallback: ((StreamUpdate) -> Unit)? = null
  private var onOpenLoginCallback: (() -> Unit)? = null
  private var onAutoCloseLoginCallback: (() -> Unit)? = null

  companion object {
    // Clean mobile Chrome User-Agent without '; wv' so Google OAuth & Cloudflare pass cleanly
    private const val CHROME_MOBILE_UA =
      "Mozilla/5.0 (Linux; Android 16; Pixel 9 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"
  }

  private val bridgeBootstrapScript =
    """
    (function() {
      if (window.__beeAiEngineReady) return;
      window.__beeAiEngineReady = true;

      window.__beeAiState = {
        baselineAssistantCount: 0,
        lastEmittedText: '',
        lastEmittedMedia: '',
        stableTicks: 0,
        activeTurn: false
      };

      function isChallengeOrAuthGate() {
        try {
          var title = (document.title || '').toLowerCase();
          var bodyText = (document.body && document.body.innerText ? document.body.innerText : '').toLowerCase();
          var hasCfIframe = !!document.querySelector('iframe[src*="challenges.cloudflare.com"], iframe[src*="turnstile"], #cf-turnstile, .cf-turnstile, [id*="challenge-form"]');
          if (hasCfIframe || title.indexOf('just a moment') !== -1 || bodyText.indexOf('verify you are human') !== -1 || bodyText.indexOf('checking your browser') !== -1) {
            return 'cloudflare';
          }
          var hasLoginScreen = !!document.querySelector('input[type="password"], [data-testid*="login"], a[href*="/login"], button[data-provider="google"]');
          var hasChatBox = !!document.querySelector('textarea, [contenteditable="true"]');
          if (hasLoginScreen && !hasChatBox) {
            return 'login';
          }
        } catch (e) {}
        return '';
      }

      function countAssistantBlocks() {
        var blocks = document.querySelectorAll('[data-message-author-role="assistant"], [data-testid*="assistant"], .prose, article');
        return blocks.length;
      }

      function extractLatestAssistantPayload() {
        var blocks = document.querySelectorAll('[data-message-author-role="assistant"], [data-testid*="assistant"], .prose, article');
        if (!blocks || blocks.length === 0) return { text: '', mediaUrl: '', isGenerating: false };

        var lastBlock = blocks[blocks.length - 1];
        var clone = lastBlock.cloneNode(true);
        var noise = clone.querySelectorAll('button, svg, nav, [role="toolbar"]');
        for (var i = 0; i < noise.length; i++) {
          noise[i].remove();
        }
        var text = (clone.innerText || '').trim();

        var mediaUrl = '';
        var imgs = lastBlock.querySelectorAll('img');
        for (var j = 0; j < imgs.length; j++) {
          var src = imgs[j].currentSrc || imgs[j].src || '';
          if (src && src.indexOf('avatar') === -1 && src.indexOf('logo') === -1 && src.indexOf('icon') === -1 && (imgs[j].naturalWidth === 0 || imgs[j].naturalWidth >= 180)) {
            mediaUrl = src;
            break;
          }
        }

        var stopBtn = document.querySelector('button[aria-label*="Stop"], button[data-testid*="stop"]');
        return {
          text: text,
          mediaUrl: mediaUrl,
          isGenerating: !!stopBtn
        };
      }

      function setReactTextareaValue(el, value) {
        if (!el) return;
        el.focus();
        if (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT') {
          var proto = el.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
          var setter = Object.getOwnPropertyDescriptor(proto, 'value');
          if (setter && setter.set) {
            setter.set.call(el, value);
          } else {
            el.value = value;
          }
          el.dispatchEvent(new Event('input', { bubbles: true }));
          el.dispatchEvent(new Event('change', { bubbles: true }));
        } else {
          el.innerText = value;
          el.dispatchEvent(new Event('input', { bubbles: true }));
        }
      }

      async function selectModalityAndModel(modality, targetModelId, isMaxRouter) {
        try {
          // 1. Click modality tab if available (Text / Code / Image / Web)
          var modKeywords = {
            'IMAGE': ['image'],
            'CODE': ['code'],
            'WEB_SEARCH': ['search', 'web'],
            'TEXT': ['text'],
            'AUTO': []
          };
          var targets = modKeywords[modality] || [];
          if (targets.length > 0) {
            var tabButtons = document.querySelectorAll('button[role="tab"], button[aria-label]');
            for (var i = 0; i < tabButtons.length; i++) {
              var label = ((tabButtons[i].innerText || '') + ' ' + (tabButtons[i].getAttribute('aria-label') || '')).toLowerCase();
              for (var k = 0; k < targets.length; k++) {
                if (label.indexOf(targets[k]) !== -1) {
                  tabButtons[i].click();
                  await new Promise(r => setTimeout(r, 180));
                  break;
                }
              }
            }
          }

          // 2. Open model selector dropdown if current pill does not match desired model
          var desiredName = isMaxRouter ? 'max' : targetModelId.toLowerCase();
          var modelTrigger = document.querySelector('button[aria-haspopup="listbox"], button[aria-haspopup="dialog"], button[data-testid*="model"]');
          if (modelTrigger) {
            var currentLabel = (modelTrigger.innerText || '').toLowerCase();
            if (currentLabel.indexOf(desiredName) === -1) {
              modelTrigger.click();
              await new Promise(r => setTimeout(r, 320));

              var searchInput = document.querySelector('input[placeholder*="Search" i], input[type="search"]');
              if (searchInput && !isMaxRouter) {
                setReactTextareaValue(searchInput, targetModelId);
                await new Promise(r => setTimeout(r, 250));
              }

              var options = document.querySelectorAll('[role="option"], [data-model-id], button');
              for (var m = 0; m < options.length; m++) {
                var optText = (options[m].innerText || '').trim().toLowerCase();
                if (isMaxRouter && (optText === 'max' || optText.indexOf('max\nrouter') === 0 || optText.indexOf('max router') === 0)) {
                  options[m].click();
                  await new Promise(r => setTimeout(r, 220));
                  break;
                } else if (!isMaxRouter && optText.indexOf(desiredName) !== -1) {
                  options[m].click();
                  await new Promise(r => setTimeout(r, 220));
                  break;
                }
              }
            }
          }
        } catch (e) {}
      }

      async function attachBase64ImageIfNeeded(base64Data) {
        if (!base64Data || base64Data.length < 32) return;
        try {
          var fileInput = document.querySelector('input[type="file"]');
          if (!fileInput) return;
          var parts = base64Data.split(',');
          var mime = 'image/png';
          var raw = base64Data;
          if (parts.length > 1) {
            var match = parts[0].match(/:(.*?);/);
            if (match) mime = match[1];
            raw = parts[1];
          }
          var byteChars = atob(raw);
          var byteNumbers = new Array(byteChars.length);
          for (var i = 0; i < byteChars.length; i++) {
            byteNumbers[i] = byteChars.charCodeAt(i);
          }
          var byteArray = new Uint8Array(byteNumbers);
          var file = new File([byteArray], 'attachment.png', { type: mime });
          var dt = new DataTransfer();
          dt.items.add(file);
          fileInput.files = dt.files;
          fileInput.dispatchEvent(new Event('change', { bubbles: true }));
          await new Promise(r => setTimeout(r, 450));
        } catch (e) {}
      }

      window.BeeAiBridge = {
        checkGate: function() {
          return isChallengeOrAuthGate();
        },
        sendPrompt: async function(chatMode, modality, prompt, selectedModelsJson, isMaxRouter, attachmentBase64) {
          var gate = isChallengeOrAuthGate();
          if (gate) {
            if (window.AndroidBeeBridge) {
              window.AndroidBeeBridge.onChallengeDetected(gate);
            }
            return 'GATE:' + gate;
          }

          var textarea = document.querySelector('textarea, [contenteditable="true"]');
          if (!textarea) {
            return 'NO_INPUT';
          }

          var models = [];
          try { models = JSON.parse(selectedModelsJson || '[]'); } catch (e) {}
          var primaryId = models.length > 0 ? models[0] : 'max';

          await selectModalityAndModel(modality, primaryId, isMaxRouter);
          await attachBase64ImageIfNeeded(attachmentBase64);

          window.__beeAiState.baselineAssistantCount = countAssistantBlocks();
          window.__beeAiState.lastEmittedText = '';
          window.__beeAiState.lastEmittedMedia = '';
          window.__beeAiState.stableTicks = 0;
          window.__beeAiState.activeTurn = true;

          setReactTextareaValue(textarea, prompt);
          await new Promise(r => setTimeout(r, 180));

          var submitBtn = document.querySelector('button[type="submit"], button[aria-label*="Send" i], button[data-testid*="send"]');
          if (submitBtn && !submitBtn.disabled) {
            submitBtn.click();
          } else {
            textarea.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
          }
          return 'SENT';
        },
        pollStream: function() {
          var gate = isChallengeOrAuthGate();
          if (gate) {
            return JSON.stringify({ gate: gate });
          }
          if (!window.__beeAiState.activeTurn) {
            return JSON.stringify({ idle: true });
          }

          var currentCount = countAssistantBlocks();
          if (currentCount <= window.__beeAiState.baselineAssistantCount) {
            return JSON.stringify({ waiting: true });
          }

          var payload = extractLatestAssistantPayload();
          var changed = (payload.text !== window.__beeAiState.lastEmittedText) || (payload.mediaUrl !== window.__beeAiState.lastEmittedMedia);

          if (changed) {
            window.__beeAiState.lastEmittedText = payload.text;
            window.__beeAiState.lastEmittedMedia = payload.mediaUrl;
            window.__beeAiState.stableTicks = 0;
          } else if (payload.text.length > 0 || payload.mediaUrl.length > 0) {
            window.__beeAiState.stableTicks += 1;
          }

          var isDone = !payload.isGenerating && window.__beeAiState.stableTicks >= 4 && (payload.text.length > 0 || payload.mediaUrl.length > 0);
          if (isDone) {
            window.__beeAiState.activeTurn = false;
          }

          return JSON.stringify({
            text: payload.text,
            mediaUrl: payload.mediaUrl,
            isDone: isDone
          });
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
        stopGeneration: function() {
          window.__beeAiState.activeTurn = false;
          var stopBtn = document.querySelector('button[aria-label*="Stop" i], button[data-testid*="stop"]');
          if (stopBtn) stopBtn.click();
        },
        getAvailableModels: function() {
          try {
            var items = document.querySelectorAll('[data-model-id], [role="option"]');
            var out = [];
            for (var i = 0; i < items.length; i++) {
              var name = (items[i].innerText || '').trim().split('\n')[0];
              if (name && name.length < 48) {
                out.push({ id: name.toLowerCase().replace(/[^a-z0-9.-]+/g, '-'), name: name });
              }
            }
            if (out.length > 0 && window.AndroidBeeBridge) {
              window.AndroidBeeBridge.onModelsDiscovered(JSON.stringify(out));
            }
          } catch (e) {}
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
    if (sharedWebView != null) return
    mainHandler.post {
      runCatching {
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)

        val wv =
          WebView(context.applicationContext).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.userAgentString = CHROME_MOBILE_UA
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.setSupportMultipleWindows(true)
            settings.javaScriptCanOpenWindowsAutomatically = true
            cookieManager.setAcceptThirdPartyCookies(this, true)

            addJavascriptInterface(AndroidBridgeInterface(), "AndroidBeeBridge")

            webChromeClient =
              object : WebChromeClient() {
                override fun onCreateWindow(
                  view: WebView?,
                  isDialog: Boolean,
                  isUserGesture: Boolean,
                  resultMsg: Message?,
                ): Boolean {
                  // Handle Google OAuth / login popup in the same WebView so session cookies persist
                  val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                  transport.webView = this@apply
                  resultMsg.sendToTarget()
                  return true
                }
              }

            webViewClient =
              object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                  super.onPageFinished(view, url)
                  CookieManager.getInstance().flush()
                  view?.evaluateJavascript(bridgeBootstrapScript, null)
                  if (url?.contains("arena.ai") == true) {
                    _connectionStatus.value = ConnectionStatus.ARENA_LIVE
                  }
                  checkGateAndAutoResume()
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

        sharedWebView = wv
        startGateWatchdog()
      }
    }
  }

  /**
   * Returns the single shared WebView instance so when Cloudflare Turnstile or Login pops up,
   * the user solves the exact live challenge in-place and background generation resumes seamlessly.
   */
  fun getSharedWebView(): WebView? {
    if (sharedWebView == null) {
      initializeHiddenBridge()
    }
    return sharedWebView
  }

  fun detachSharedWebViewFromParent() {
    mainHandler.post {
      val wv = sharedWebView ?: return@post
      (wv.parent as? ViewGroup)?.removeView(wv)
    }
  }

  fun notifyPopupStateChanged(isOpen: Boolean) {
    isChallengePopupVisible = isOpen
    if (!isOpen) {
      detachSharedWebViewFromParent()
      CookieManager.getInstance().flush()
      // Resume any queued prompt right after the user closes/solves verification
      val queued = pendingRequest
      if (queued != null) {
        pendingRequest = null
        mainHandler.postDelayed({ executePromptInWebView(queued) }, 450L)
      }
    }
  }

  fun registerCallbacks(
    onChunk: (StreamUpdate) -> Unit,
    onOpenLogin: () -> Unit,
    onAutoCloseLogin: () -> Unit = {},
  ) {
    onChunkCallback = onChunk
    onOpenLoginCallback = onOpenLogin
    onAutoCloseLoginCallback = onAutoCloseLogin
  }

  fun reloadArenaSession() {
    mainHandler.post {
      _connectionStatus.value = ConnectionStatus.CONNECTING
      CookieManager.getInstance().flush()
      sharedWebView?.loadUrl("https://arena.ai")
    }
  }

  fun getAvailableModels(modality: Modality) {
    mainHandler.post {
      sharedWebView?.evaluateJavascript(
        "window.BeeAiBridge && window.BeeAiBridge.getAvailableModels();",
        null,
      )
    }
  }

  fun submitVote(vote: BattleVote) {
    mainHandler.post {
      val safeVote = JSONObject.quote(vote.wireValue)
      sharedWebView?.evaluateJavascript(
        "window.BeeAiBridge && window.BeeAiBridge.submitVote($safeVote);",
        null,
      )
    }
  }

  fun stopGeneration() {
    pollingJob?.cancel()
    pendingRequest = null
    mainHandler.post {
      sharedWebView?.evaluateJavascript(
        "window.BeeAiBridge && window.BeeAiBridge.stopGeneration();",
        null,
      )
    }
  }

  fun sendPrompt(
    chatMode: ChatMode,
    modality: Modality,
    prompt: String,
    selectedModels: List<ArenaModel>,
    attachmentBase64: String,
    attachmentName: String,
  ) {
    pollingJob?.cancel()
    val request =
      QueuedPromptRequest(
        chatMode = chatMode,
        modality = modality,
        prompt = prompt,
        selectedModels = selectedModels,
        attachmentBase64 = attachmentBase64,
        attachmentName = attachmentName,
      )
    executePromptInWebView(request)
  }

  private fun executePromptInWebView(request: QueuedPromptRequest) {
    mainHandler.post {
      val wv = getSharedWebView()
      if (wv == null) {
        onChunkCallback?.invoke(
          StreamUpdate(
            target = "A",
            text = "WebView engine could not initialize. Please tap Arena Live at the top to verify.",
            isDone = true,
          )
        )
        return@post
      }

      wv.evaluateJavascript(bridgeBootstrapScript, null)

      val resolvedModality = inferModality(request.modality, request.prompt)
      val primarySelected = request.selectedModels.firstOrNull() ?: ArenaCatalog.maxRouterModel
      val isMaxRouter = primarySelected.id == ArenaCatalog.MAX_ROUTER_ID
      val routedModels =
        request.selectedModels.map { model ->
          if (model.id == ArenaCatalog.MAX_ROUTER_ID) {
            ArenaCatalog.resolveMaxRouteTarget(resolvedModality, request.prompt)
          } else {
            model
          }
        }
      val modelsJson = JSONArray().apply { routedModels.forEach { put(it.id) } }.toString()

      val js =
        """
        (async function() {
          if (!window.BeeAiBridge) return 'NOT_READY';
          return await window.BeeAiBridge.sendPrompt(
            ${JSONObject.quote(request.chatMode.name)},
            ${JSONObject.quote(resolvedModality.name)},
            ${JSONObject.quote(request.prompt)},
            ${JSONObject.quote(modelsJson)},
            $isMaxRouter,
            ${JSONObject.quote(request.attachmentBase64)}
          );
        })();
        """
          .trimIndent()

      // Give async JS promise a brief moment and also start polling stream
      wv.evaluateJavascript(js) { _ ->
        startResponsePolling(request)
      }
    }
  }

  private fun startResponsePolling(request: QueuedPromptRequest) {
    pollingJob?.cancel()
    pollingJob =
      scope.launch {
        var elapsedMs = 0L
        val maxTimeoutMs = 120_000L
        var sentPromptConfirmed = false

        while (isActive && elapsedMs < maxTimeoutMs) {
          delay(450L)
          elapsedMs += 450L

          mainHandler.post {
            val wv = sharedWebView ?: return@post
            wv.evaluateJavascript("window.BeeAiBridge ? window.BeeAiBridge.pollStream() : '';") { raw ->
              val clean = raw?.trim()?.removeSurrounding("\"")?.replace("\\\"", "\"")?.replace("\\\\", "\\") ?: ""
              if (clean.isBlank() || clean == "null") return@evaluateJavascript

              runCatching {
                val obj = JSONObject(clean)
                val gate = obj.optString("gate")
                if (gate.isNotEmpty()) {
                  pendingRequest = request
                  triggerChallengePopup(gate)
                  pollingJob?.cancel()
                  return@runCatching
                }

                if (obj.optBoolean("waiting", false)) {
                  sentPromptConfirmed = true
                  if (elapsedMs == 900L) {
                    onChunkCallback?.invoke(
                      StreamUpdate(
                        target = "A",
                        text = "⏳ Arena.ai Max router is generating your response...",
                        isDone = false,
                      )
                    )
                  }
                  return@runCatching
                }

                val text = obj.optString("text")
                val mediaUrl = obj.optString("mediaUrl")
                val isDone = obj.optBoolean("isDone", false)

                if (text.isNotEmpty() || mediaUrl.isNotEmpty()) {
                  sentPromptConfirmed = true
                  onChunkCallback?.invoke(
                    StreamUpdate(
                      target = "A",
                      text = text.ifEmpty { if (mediaUrl.isNotEmpty()) "Generated image via Arena.ai" else "" },
                      mediaUrl = mediaUrl,
                      mediaType = if (mediaUrl.isNotEmpty()) "image" else "",
                      isDone = isDone,
                    )
                  )
                  if (isDone) {
                    CookieManager.getInstance().flush()
                    pollingJob?.cancel()
                  }
                } else if (!sentPromptConfirmed && elapsedMs > 5000L) {
                  // Page might still be loading or blocked by Cloudflare without iframe text
                  pendingRequest = request
                  triggerChallengePopup("verify")
                  pollingJob?.cancel()
                }
              }
            }
          }
        }
      }
  }

  private fun startGateWatchdog() {
    watchdogJob?.cancel()
    watchdogJob =
      scope.launch {
        while (isActive) {
          delay(1200L)
          mainHandler.post { checkGateAndAutoResume() }
        }
      }
  }

  private fun checkGateAndAutoResume() {
    val wv = sharedWebView ?: return
    wv.evaluateJavascript(bridgeBootstrapScript, null)
    wv.evaluateJavascript("window.BeeAiBridge ? window.BeeAiBridge.checkGate() : '';") { raw ->
      val gate = raw?.trim()?.removeSurrounding("\"").orEmpty()
      if (gate.isNotEmpty() && gate != "null") {
        triggerChallengePopup(gate)
      } else if (isChallengePopupVisible && _challengeReason.value != null) {
        // Challenge/login was just solved by the user! Auto-hide popup and resume queued prompt.
        _challengeReason.value = null
        CookieManager.getInstance().flush()
        onAutoCloseLoginCallback?.invoke()
      }
    }
  }

  private fun triggerChallengePopup(reason: String) {
    val now = System.currentTimeMillis()
    if (isChallengePopupVisible || now - lastChallengeTriggerMs < 2500L) return
    lastChallengeTriggerMs = now
    _challengeReason.value = reason
    onOpenLoginCallback?.invoke()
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
        lower.contains("wallpaper") ||
        lower.contains("image") ||
        lower.contains("ছবি") -> Modality.IMAGE
      lower.contains("search") ||
        lower.contains("latest") ||
        lower.contains("news") ||
        lower.contains("today") ||
        lower.contains("তারিখ") -> Modality.WEB_SEARCH
      else -> Modality.TEXT
    }
  }

  fun destroy() {
    pollingJob?.cancel()
    watchdogJob?.cancel()
    mainHandler.post {
      detachSharedWebViewFromParent()
      sharedWebView?.destroy()
      sharedWebView = null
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
    fun onChallengeDetected(reason: String) {
      mainHandler.post { triggerChallengePopup(reason) }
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
          _availableModels.value = (ArenaCatalog.defaultModels + parsed).distinctBy { it.id }
        }
      }
    }

    @JavascriptInterface
    fun openArenaLogin() {
      mainHandler.post { triggerChallengePopup("manual") }
    }
  }
}
