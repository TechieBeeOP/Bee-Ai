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
import org.json.JSONTokener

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
    private const val CHROME_MOBILE_UA =
      "Mozilla/5.0 (Linux; Android 16; Pixel 9 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"
  }

  private val bridgeBootstrapScript =
    """
    (function() {
      if (window.__beeAiEngineVersion === 4) return;
      window.__beeAiEngineVersion = 4;

      window.__beeAiState = {
        baselineResponses: [],
        lastPrompt: '',
        lastEmittedText: '',
        lastEmittedMedia: '',
        stableTicks: 0,
        activeTurn: false,
        isImageMode: false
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

      function stripCardHeaderNoise(rawText) {
        if (!rawText) return '';
        var lines = rawText.split('\n');
        var filtered = [];
        for (var i = 0; i < lines.length; i++) {
          var t = lines[i].trim();
          if (!t) continue;
          if (/^Assistant\s*[AB]?$/i.test(t)) continue;
          if (/^Model\s*[AB]$/i.test(t)) continue;
          if (/^(A is better|B is better|Tie|Both are bad)$/i.test(t)) continue;
          filtered.push(lines[i]);
        }
        return filtered.join('\n').trim();
      }

      function extractCardContent(cardEl) {
        if (!cardEl) return { text: '', mediaUrl: '' };
        var clone = cardEl.cloneNode(true);
        var noise = clone.querySelectorAll('button, svg, nav, [role="toolbar"], [aria-hidden="true"]');
        for (var i = 0; i < noise.length; i++) {
          noise[i].remove();
        }
        var text = stripCardHeaderNoise(clone.innerText || clone.textContent || '');

        var mediaUrl = '';
        var imgs = cardEl.querySelectorAll('img');
        for (var j = 0; j < imgs.length; j++) {
          var src = imgs[j].currentSrc || imgs[j].src || '';
          if (src && src.indexOf('avatar') === -1 && src.indexOf('logo') === -1 && src.indexOf('icon') === -1 && src.indexOf('data:image/svg') === -1) {
            if (imgs[j].naturalWidth === 0 || imgs[j].naturalWidth >= 120) {
              mediaUrl = src;
              break;
            }
          }
        }
        return { text: text, mediaUrl: mediaUrl };
      }

      function collectArenaResponseCards() {
        var results = [];
        var seenCards = new Set();

        // Strategy 1: Match "Assistant", "Assistant A", or "Assistant B" card containers
        var allEls = document.querySelectorAll('div, span, p, h3, h4');
        for (var i = 0; i < allEls.length; i++) {
          var el = allEls[i];
          if (el.children.length > 0) continue;
          var label = (el.textContent || '').trim();
          if (/^Assistant(\s+[AB])?$/i.test(label)) {
            var card = el.parentElement;
            for (var depth = 0; depth < 5 && card; depth++) {
              if (card.parentElement && (card.parentElement.scrollWidth > card.clientWidth || card.parentElement.children.length >= 2)) {
                var preview = stripCardHeaderNoise(card.innerText || '');
                if (preview.length > 0 || card.querySelector('img, .prose, .markdown')) {
                  break;
                }
              }
              card = card.parentElement;
            }
            if (card && !seenCards.has(card) && !card.closest('form, nav, header')) {
              seenCards.add(card);
              var payload = extractCardContent(card);
              var side = /Assistant\s+B/i.test(label) ? 'B' : 'A';
              results.push({ side: side, text: payload.text, mediaUrl: payload.mediaUrl });
            }
          }
        }

        if (results.length > 0) return results;

        // Strategy 2: Fallback to direct chat markdown/prose blocks
        var mdBlocks = document.querySelectorAll('[data-message-author-role="assistant"], .prose, .markdown');
        for (var m = 0; m < mdBlocks.length; m++) {
          var block = mdBlocks[m];
          if (block.closest('header, nav, form, [role="dialog"], [role="listbox"]')) continue;
          if (block.querySelector('textarea, input')) continue;
          var p = extractCardContent(block);
          if (p.text.length > 0 || p.mediaUrl.length > 0) {
            results.push({ side: 'A', text: p.text, mediaUrl: p.mediaUrl });
          }
        }
        return results;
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

      async function forceDirectSingleMode() {
        try {
          var clickables = document.querySelectorAll('button, [role="tab"], [role="menuitem"], a');
          for (var i = 0; i < clickables.length; i++) {
            var txt = (clickables[i].innerText || clickables[i].getAttribute('aria-label') || '').trim().toLowerCase();
            if (txt === 'direct chat' || txt === 'direct') {
              var selected = clickables[i].getAttribute('aria-selected') === 'true' ||
                             clickables[i].getAttribute('data-state') === 'active';
              if (!selected) {
                clickables[i].click();
                await new Promise(r => setTimeout(r, 260));
              }
              return;
            }
          }
        } catch (e) {}
      }

      async function selectModalityAndModel(modality, targetModelId, isMaxRouter) {
        try {
          var modKeywords = {
            'IMAGE': ['image', 'img'],
            'CODE': ['code', 'webdev'],
            'WEB_SEARCH': ['search', 'web'],
            'TEXT': ['text', 'chat'],
            'AUTO': []
          };
          var targets = modKeywords[modality] || [];
          if (targets.length > 0) {
            var buttons = document.querySelectorAll('button');
            for (var i = 0; i < buttons.length; i++) {
              var bText = (buttons[i].innerText || '').trim().toLowerCase();
              var bAria = (buttons[i].getAttribute('aria-label') || '').trim().toLowerCase();
              if (bText.length <= 12 || bAria.length <= 24) {
                for (var k = 0; k < targets.length; k++) {
                  if (bText === targets[k] || bAria.indexOf(targets[k]) !== -1) {
                    buttons[i].click();
                    await new Promise(r => setTimeout(r, 200));
                    var menuItems = document.querySelectorAll('[role="menuitem"], [role="option"], [role="dialog"] button');
                    for (var mi = 0; mi < menuItems.length; mi++) {
                      var mTxt = (menuItems[mi].innerText || '').toLowerCase();
                      if (mTxt.indexOf(targets[k]) !== -1) {
                        menuItems[mi].click();
                        await new Promise(r => setTimeout(r, 200));
                        break;
                      }
                    }
                    break;
                  }
                }
              }
            }
          }

          if (isMaxRouter) return;

          var desiredName = targetModelId.toLowerCase();
          var modelTrigger = document.querySelector('button[aria-haspopup="listbox"], button[aria-haspopup="dialog"], button[data-testid*="model"]');
          if (!modelTrigger) {
            var allBtns = document.querySelectorAll('button');
            for (var b = 0; b < allBtns.length; b++) {
              var t = (allBtns[b].innerText || '').trim().toLowerCase();
              if (t === 'model' || t.indexOf('model') === 0 || t.indexOf('gemini') !== -1 || t.indexOf('gpt') !== -1 || t.indexOf('claude') !== -1) {
                modelTrigger = allBtns[b];
                break;
              }
            }
          }

          if (modelTrigger) {
            var currentLabel = (modelTrigger.innerText || '').toLowerCase();
            if (currentLabel.indexOf(desiredName) === -1) {
              modelTrigger.click();
              await new Promise(r => setTimeout(r, 300));

              var searchInput = document.querySelector('input[placeholder*="Search" i], input[type="search"]');
              if (searchInput) {
                setReactTextareaValue(searchInput, targetModelId);
                await new Promise(r => setTimeout(r, 240));
              }

              var options = document.querySelectorAll('[role="option"], [data-model-id], [role="dialog"] button, [role="listbox"] button');
              for (var m = 0; m < options.length; m++) {
                var optText = (options[m].innerText || '').trim().toLowerCase();
                if (optText.indexOf(desiredName) !== -1) {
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
        sendPrompt: async function(modality, prompt, selectedModelsJson, isMaxRouter, attachmentBase64) {
          var gate = isChallengeOrAuthGate();
          if (gate) {
            if (window.AndroidBeeBridge) {
              window.AndroidBeeBridge.onChallengeDetected(gate);
            }
            return 'GATE:' + gate;
          }

          var textarea = document.querySelector('textarea:not([disabled]), [contenteditable="true"]');
          if (!textarea) {
            return 'NO_INPUT';
          }

          var models = [];
          try { models = JSON.parse(selectedModelsJson || '[]'); } catch (e) {}
          var primaryId = models.length > 0 ? models[0] : 'max';

          await forceDirectSingleMode();
          await selectModalityAndModel(modality, primaryId, isMaxRouter);
          await attachBase64ImageIfNeeded(attachmentBase64);

          textarea = document.querySelector('textarea:not([disabled]), [contenteditable="true"]');
          if (!textarea) return 'NO_INPUT';

          var existing = collectArenaResponseCards();
          window.__beeAiState.baselineResponses = existing.map(function(x) { return x.side + '::' + x.text + '::' + x.mediaUrl; });
          window.__beeAiState.lastPrompt = prompt.trim();
          window.__beeAiState.lastEmittedText = '';
          window.__beeAiState.lastEmittedMedia = '';
          window.__beeAiState.stableTicks = 0;
          window.__beeAiState.activeTurn = true;
          window.__beeAiState.isImageMode = (modality === 'IMAGE');

          setReactTextareaValue(textarea, prompt);
          await new Promise(r => setTimeout(r, 240));

          var submitBtn = document.querySelector('button[type="submit"], button[aria-label*="Send" i], button[data-testid*="send"]');
          if (submitBtn && !submitBtn.disabled) {
            submitBtn.click();
          } else {
            var form = textarea.closest('form') || textarea.parentElement;
            var btns = form ? form.querySelectorAll('button') : [];
            var clicked = false;
            for (var b = btns.length - 1; b >= 0; b--) {
              if (!btns[b].disabled) {
                btns[b].click();
                clicked = true;
                break;
              }
            }
            if (!clicked) {
              textarea.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
            }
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

          var allCards = collectArenaResponseCards();
          var base = window.__beeAiState.baselineResponses;
          var freshCards = [];

          for (var i = 0; i < allCards.length; i++) {
            var sig = allCards[i].side + '::' + allCards[i].text + '::' + allCards[i].mediaUrl;
            if (i < base.length && base[i] === sig) continue;
            if (allCards[i].text === window.__beeAiState.lastPrompt && !allCards[i].mediaUrl) continue;
            if (!allCards[i].text && !allCards[i].mediaUrl) continue;
            freshCards.push(allCards[i]);
          }

          if (freshCards.length === 0) {
            return JSON.stringify({ waiting: true });
          }

          // Pick the best single response card (prefer Assistant A or whichever has longer content/media)
          var chosen = freshCards[0];
          for (var j = 1; j < freshCards.length; j++) {
            if (freshCards[j].mediaUrl && !chosen.mediaUrl) {
              chosen = freshCards[j];
            } else if (freshCards[j].side === 'A' && chosen.side !== 'A') {
              chosen = freshCards[j];
            }
          }

          var text = chosen.text || '';
          var mediaUrl = chosen.mediaUrl || '';

          var changed =
            text !== window.__beeAiState.lastEmittedText ||
            mediaUrl !== window.__beeAiState.lastEmittedMedia;

          var hasUsefulOutput = (text.length > 0 || mediaUrl.length > 0);
          var imageSatisfied = !window.__beeAiState.isImageMode || (mediaUrl.length > 0 || text.length > 25);

          if (changed) {
            window.__beeAiState.lastEmittedText = text;
            window.__beeAiState.lastEmittedMedia = mediaUrl;
            window.__beeAiState.stableTicks = 0;
          } else if (hasUsefulOutput && imageSatisfied) {
            window.__beeAiState.stableTicks += 1;
          }

          var stopBtn = document.querySelector('button[aria-label*="Stop" i], button[data-testid*="stop"]');
          var isGenerating = !!stopBtn;
          var requiredStableTicks = window.__beeAiState.isImageMode ? 6 : 3;
          var isDone = !isGenerating && window.__beeAiState.stableTicks >= requiredStableTicks && hasUsefulOutput;

          if (isDone) {
            window.__beeAiState.activeTurn = false;
          }

          return JSON.stringify({
            text: text,
            mediaUrl: mediaUrl,
            isDone: isDone
          });
        },
        submitVote: function(voteType) {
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
    // Single-model mode active; comparison voting disabled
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
        chatMode = ChatMode.DIRECT,
        modality = modality,
        prompt = prompt,
        selectedModels = listOfNotNull(selectedModels.firstOrNull()),
        attachmentBase64 = attachmentBase64,
        attachmentName = attachmentName,
      )
    executePromptInWebView(request)
  }

  private fun executePromptInWebView(request: QueuedPromptRequest, retryCount: Int = 0) {
    mainHandler.post {
      val wv = getSharedWebView()
      if (wv == null) {
        emitFallbackError("WebView engine could not initialize. Tap Arena Live to verify.")
        return@post
      }

      wv.evaluateJavascript(bridgeBootstrapScript, null)

      val resolvedModality = inferModality(request.modality, request.prompt)
      val primarySelected = request.selectedModels.firstOrNull() ?: ArenaCatalog.maxRouterModel
      val isMaxRouter = primarySelected.id == ArenaCatalog.MAX_ROUTER_ID
      val routedModel =
        if (primarySelected.id == ArenaCatalog.MAX_ROUTER_ID) {
          ArenaCatalog.resolveMaxRouteTarget(resolvedModality, request.prompt)
        } else {
          primarySelected
        }
      val modelsJson = JSONArray().apply { put(routedModel.id) }.toString()

      val js =
        """
        (function() {
          if (!window.BeeAiBridge) return 'NOT_READY';
          window.BeeAiBridge.sendPrompt(
            ${JSONObject.quote(resolvedModality.name)},
            ${JSONObject.quote(request.prompt)},
            ${JSONObject.quote(modelsJson)},
            $isMaxRouter,
            ${JSONObject.quote(request.attachmentBase64)}
          );
          return 'DISPATCHED';
        })();
        """
          .trimIndent()

      wv.evaluateJavascript(js) { rawResult ->
        val status = decodeJsString(rawResult)
        if ((status == "NOT_READY" || status.isEmpty()) && retryCount < 6) {
          mainHandler.postDelayed({ executePromptInWebView(request, retryCount + 1) }, 800L)
        } else {
          startResponsePolling(request)
        }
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
        var statusShown = false

        while (isActive && elapsedMs < maxTimeoutMs) {
          delay(500L)
          elapsedMs += 500L

          mainHandler.post {
            val wv = sharedWebView ?: return@post
            wv.evaluateJavascript("window.BeeAiBridge ? window.BeeAiBridge.pollStream() : '';") { raw ->
              val clean = decodeJsString(raw)
              if (clean.isBlank()) return@evaluateJavascript

              runCatching {
                val obj = JSONObject(clean)
                val gate = obj.optString("gate")
                if (gate.isNotEmpty()) {
                  pendingRequest = request
                  triggerChallengePopup(gate)
                  pollingJob?.cancel()
                  return@runCatching
                }

                if (obj.optBoolean("idle", false)) {
                  if (!sentPromptConfirmed && elapsedMs > 6000L) {
                    emitFallbackError(
                      "Arena.ai input box was not ready. Tap Arena Live at the top to refresh session and try again.",
                    )
                    pollingJob?.cancel()
                  }
                  return@runCatching
                }

                if (obj.optBoolean("waiting", false)) {
                  sentPromptConfirmed = true
                  if (!statusShown && elapsedMs >= 1000L) {
                    statusShown = true
                    onChunkCallback?.invoke(
                      StreamUpdate(
                        target = "A",
                        text = "⏳ Arena.ai is generating your response...",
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
                      text = text.ifEmpty { "Generated image via Arena.ai" },
                      mediaUrl = mediaUrl,
                      mediaType = if (mediaUrl.isNotEmpty()) "image" else "",
                      isDone = isDone,
                    )
                  )
                  if (isDone) {
                    CookieManager.getInstance().flush()
                    pollingJob?.cancel()
                  }
                } else if (!sentPromptConfirmed && elapsedMs > 12_000L) {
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

  private fun emitFallbackError(message: String) {
    onChunkCallback?.invoke(StreamUpdate(target = "A", text = message, isDone = true))
  }

  private fun decodeJsString(raw: String?): String {
    if (raw.isNullOrBlank() || raw == "null") return ""
    return runCatching {
      val parsed = JSONTokener(raw).nextValue()
      if (parsed is String) parsed else raw.trim().removeSurrounding("\"")
    }.getOrDefault(raw.trim().removeSurrounding("\""))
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
      val gate = decodeJsString(raw)
      if (gate.isNotEmpty()) {
        triggerChallengePopup(gate)
      } else if (isChallengePopupVisible && _challengeReason.value != null) {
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
