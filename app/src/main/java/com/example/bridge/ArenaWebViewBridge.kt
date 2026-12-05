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
      if (window.__beeAiEngineReady) return;
      window.__beeAiEngineReady = true;

      window.__beeAiState = {
        baselineBlocks: [],
        lastPrompt: '',
        lastEmittedTextA: '',
        lastEmittedTextB: '',
        lastEmittedMediaA: '',
        lastEmittedMediaB: '',
        stableTicks: 0,
        activeTurn: false,
        isDual: false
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

      function getCleanBlockText(el) {
        if (!el) return '';
        var clone = el.cloneNode(true);
        var noise = clone.querySelectorAll('button, svg, nav, [role="toolbar"], [aria-hidden="true"]');
        for (var i = 0; i < noise.length; i++) {
          noise[i].remove();
        }
        return (clone.innerText || clone.textContent || '').trim();
      }

      function getBlockMedia(el) {
        if (!el) return '';
        var imgs = el.querySelectorAll('img');
        for (var j = 0; j < imgs.length; j++) {
          var src = imgs[j].currentSrc || imgs[j].src || '';
          if (src && src.indexOf('avatar') === -1 && src.indexOf('logo') === -1 && src.indexOf('icon') === -1 && src.indexOf('data:image/svg') === -1) {
            if (imgs[j].naturalWidth === 0 || imgs[j].naturalWidth >= 150) {
              return src;
            }
          }
        }
        return '';
      }

      function getAssistantCandidates() {
        var selectors = [
          '[data-message-author-role="assistant"]',
          '[data-testid*="assistant"]',
          '[data-testid*="bot-message"]',
          '[class*="assistant" i]',
          '.markdown',
          '.prose'
        ];
        var found = [];
        var seen = new Set();
        for (var s = 0; s < selectors.length; s++) {
          var list = document.querySelectorAll(selectors[s]);
          for (var i = 0; i < list.length; i++) {
            var el = list[i];
            if (el.closest('header, nav, form, [role="dialog"], [role="listbox"]')) continue;
            if (el.querySelector('textarea, input')) continue;
            // Avoid parent wrappers if a child candidate is already inside
            var isWrapper = false;
            for (var k = 0; k < list.length; k++) {
              if (list[k] !== el && el.contains(list[k])) {
                isWrapper = true;
                break;
              }
            }
            if (!isWrapper && !seen.has(el)) {
              seen.add(el);
              found.push(el);
            }
          }
          if (found.length > 0) break;
        }
        return found;
      }

      function snapshotBaseline() {
        var candidates = getAssistantCandidates();
        var texts = [];
        for (var i = 0; i < candidates.length; i++) {
          texts.push(getCleanBlockText(candidates[i]));
        }
        return texts;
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

      async function selectChatMode(chatMode) {
        try {
          var modeKeywords = {
            'DIRECT': ['direct chat', 'direct'],
            'SIDE_BY_SIDE': ['side-by-side', 'side by side'],
            'BATTLE': ['battle']
          };
          var targets = modeKeywords[chatMode] || ['direct'];
          var clickables = document.querySelectorAll('button, [role="tab"], [role="menuitem"], a');
          for (var i = 0; i < clickables.length; i++) {
            var txt = (clickables[i].innerText || clickables[i].getAttribute('aria-label') || '').trim().toLowerCase();
            if (!txt || txt.length > 28) continue;
            for (var k = 0; k < targets.length; k++) {
              if (txt === targets[k] || txt.indexOf(targets[k]) === 0) {
                var selected = clickables[i].getAttribute('aria-selected') === 'true' ||
                               clickables[i].getAttribute('data-state') === 'active';
                if (!selected) {
                  clickables[i].click();
                  await new Promise(r => setTimeout(r, 250));
                }
                return;
              }
            }
          }
        } catch (e) {}
      }

      async function selectModalityAndModel(modality, targetModelId, isMaxRouter) {
        try {
          var modKeywords = {
            'IMAGE': ['image'],
            'CODE': ['code', 'webdev'],
            'WEB_SEARCH': ['search', 'web'],
            'TEXT': ['text', 'chat'],
            'AUTO': []
          };
          var targets = modKeywords[modality] || [];
          if (targets.length > 0) {
            var tabButtons = document.querySelectorAll('button[role="tab"], button[aria-label], button');
            for (var i = 0; i < tabButtons.length; i++) {
              var label = ((tabButtons[i].innerText || '') + ' ' + (tabButtons[i].getAttribute('aria-label') || '')).trim().toLowerCase();
              if (label.length > 24) continue;
              for (var k = 0; k < targets.length; k++) {
                if (label === targets[k] || label.indexOf(targets[k]) === 0) {
                  tabButtons[i].click();
                  await new Promise(r => setTimeout(r, 200));
                  break;
                }
              }
            }
          }

          if (isMaxRouter) return;

          var desiredName = targetModelId.toLowerCase();
          var modelTrigger = document.querySelector('button[aria-haspopup="listbox"], button[aria-haspopup="dialog"], button[data-testid*="model"]');
          if (modelTrigger) {
            var currentLabel = (modelTrigger.innerText || '').toLowerCase();
            if (currentLabel.indexOf(desiredName) === -1) {
              modelTrigger.click();
              await new Promise(r => setTimeout(r, 320));

              var searchInput = document.querySelector('input[placeholder*="Search" i], input[type="search"]');
              if (searchInput) {
                setReactTextareaValue(searchInput, targetModelId);
                await new Promise(r => setTimeout(r, 250));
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
        sendPrompt: async function(chatMode, modality, prompt, selectedModelsJson, isMaxRouter, attachmentBase64) {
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

          await selectChatMode(chatMode);
          await selectModalityAndModel(modality, primaryId, isMaxRouter);
          await attachBase64ImageIfNeeded(attachmentBase64);

          // Re-query textarea after mode/model switch in case React re-mounted it
          textarea = document.querySelector('textarea:not([disabled]), [contenteditable="true"]');
          if (!textarea) return 'NO_INPUT';

          window.__beeAiState.baselineBlocks = snapshotBaseline();
          window.__beeAiState.lastPrompt = prompt.trim();
          window.__beeAiState.lastEmittedTextA = '';
          window.__beeAiState.lastEmittedTextB = '';
          window.__beeAiState.lastEmittedMediaA = '';
          window.__beeAiState.lastEmittedMediaB = '';
          window.__beeAiState.stableTicks = 0;
          window.__beeAiState.activeTurn = true;
          window.__beeAiState.isDual = (chatMode === 'BATTLE' || chatMode === 'SIDE_BY_SIDE');

          setReactTextareaValue(textarea, prompt);
          await new Promise(r => setTimeout(r, 220));

          var submitBtn = document.querySelector('button[type="submit"], button[aria-label*="Send" i], button[data-testid*="send"]');
          if (submitBtn && !submitBtn.disabled) {
            submitBtn.click();
          } else {
            // Find any enabled button inside the prompt form/container
            var form = textarea.closest('form') || textarea.parentElement;
            var btns = form ? form.querySelectorAll('button') : [];
            var clicked = false;
            for (var b = btns.length - 1; b >= 0; b--) {
              if (!btns[b].disabled && btns[b].type !== 'button') {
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

          var candidates = getAssistantCandidates();
          var base = window.__beeAiState.baselineBlocks;
          var newBlocks = [];

          for (var i = 0; i < candidates.length; i++) {
            var txt = getCleanBlockText(candidates[i]);
            var media = getBlockMedia(candidates[i]);
            if (!txt && !media) continue;
            if (txt === window.__beeAiState.lastPrompt) continue;
            if (i < base.length && base[i] === txt && !media) continue;
            newBlocks.push({ text: txt, mediaUrl: media });
          }

          if (newBlocks.length === 0) {
            return JSON.stringify({ waiting: true });
          }

          var blockA = window.__beeAiState.isDual && newBlocks.length >= 2
            ? newBlocks[newBlocks.length - 2]
            : newBlocks[newBlocks.length - 1];
          var blockB = window.__beeAiState.isDual && newBlocks.length >= 2
            ? newBlocks[newBlocks.length - 1]
            : { text: '', mediaUrl: '' };

          var changed =
            blockA.text !== window.__beeAiState.lastEmittedTextA ||
            blockA.mediaUrl !== window.__beeAiState.lastEmittedMediaA ||
            blockB.text !== window.__beeAiState.lastEmittedTextB ||
            blockB.mediaUrl !== window.__beeAiState.lastEmittedMediaB;

          if (changed) {
            window.__beeAiState.lastEmittedTextA = blockA.text;
            window.__beeAiState.lastEmittedMediaA = blockA.mediaUrl;
            window.__beeAiState.lastEmittedTextB = blockB.text;
            window.__beeAiState.lastEmittedMediaB = blockB.mediaUrl;
            window.__beeAiState.stableTicks = 0;
          } else if (blockA.text.length > 0 || blockA.mediaUrl.length > 0) {
            window.__beeAiState.stableTicks += 1;
          }

          var stopBtn = document.querySelector('button[aria-label*="Stop" i], button[data-testid*="stop"]');
          var isGenerating = !!stopBtn;
          var isDone = !isGenerating && window.__beeAiState.stableTicks >= 4 && (blockA.text.length > 0 || blockA.mediaUrl.length > 0);

          if (isDone) {
            window.__beeAiState.activeTurn = false;
          }

          return JSON.stringify({
            textA: blockA.text,
            mediaUrlA: blockA.mediaUrl,
            textB: blockB.text,
            mediaUrlB: blockB.mediaUrl,
            isDual: window.__beeAiState.isDual,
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

  private fun executePromptInWebView(request: QueuedPromptRequest, retryCount: Int = 0) {
    mainHandler.post {
      val wv = getSharedWebView()
      if (wv == null) {
        emitFallbackError(request.chatMode, "WebView engine could not initialize. Tap Arena Live to verify.")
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
        (function() {
          if (!window.BeeAiBridge) return 'NOT_READY';
          window.BeeAiBridge.sendPrompt(
            ${JSONObject.quote(request.chatMode.name)},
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
    val isDualMode = request.chatMode == ChatMode.BATTLE || request.chatMode == ChatMode.SIDE_BY_SIDE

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
                      request.chatMode,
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
                    if (isDualMode) {
                      onChunkCallback?.invoke(
                        StreamUpdate(
                          target = "B",
                          text = "⏳ Arena.ai Model B is generating...",
                          isDone = false,
                        )
                      )
                    }
                  }
                  return@runCatching
                }

                val textA = obj.optString("textA")
                val mediaUrlA = obj.optString("mediaUrlA")
                val textB = obj.optString("textB")
                val mediaUrlB = obj.optString("mediaUrlB")
                val isDone = obj.optBoolean("isDone", false)

                if (textA.isNotEmpty() || mediaUrlA.isNotEmpty() || textB.isNotEmpty() || mediaUrlB.isNotEmpty()) {
                  sentPromptConfirmed = true
                  onChunkCallback?.invoke(
                    StreamUpdate(
                      target = "A",
                      text = textA.ifEmpty { if (mediaUrlA.isNotEmpty()) "Generated image via Arena.ai" else "" },
                      mediaUrl = mediaUrlA,
                      mediaType = if (mediaUrlA.isNotEmpty()) "image" else "",
                      isDone = isDone,
                    )
                  )
                  if (isDualMode) {
                    onChunkCallback?.invoke(
                      StreamUpdate(
                        target = "B",
                        text = textB.ifEmpty { if (mediaUrlB.isNotEmpty()) "Generated image via Arena.ai" else if (isDone) textA else "" },
                        mediaUrl = mediaUrlB,
                        mediaType = if (mediaUrlB.isNotEmpty()) "image" else "",
                        isDone = isDone,
                      )
                    )
                  }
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

  private fun emitFallbackError(chatMode: ChatMode, message: String) {
    onChunkCallback?.invoke(StreamUpdate(target = "A", text = message, isDone = true))
    if (chatMode == ChatMode.BATTLE || chatMode == ChatMode.SIDE_BY_SIDE) {
      onChunkCallback?.invoke(StreamUpdate(target = "B", text = message, isDone = true))
    }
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
