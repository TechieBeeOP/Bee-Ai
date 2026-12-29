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
      if (window.__beeAiEngineVersion === 23) return;
      window.__beeAiEngineVersion = 23;

      window.__beeAiState = {
        baselineResponses: [],
        lastPrompt: '',
        lastEmittedText: '',
        lastEmittedMedia: '',
        stableTicks: 0,
        activeTurn: false,
        isImageMode: false,
        lastError: '',
        syncQueue: Promise.resolve()
      };

      function sleep(ms) {
        return new Promise(function(resolve) { setTimeout(resolve, ms); });
      }

      function resetTurnTracking() {
        window.__beeAiState.baselineResponses = [];
        window.__beeAiState.lastPrompt = '';
        window.__beeAiState.lastEmittedText = '';
        window.__beeAiState.lastEmittedMedia = '';
        window.__beeAiState.stableTicks = 0;
        window.__beeAiState.activeTurn = false;
        window.__beeAiState.isImageMode = false;
        window.__beeAiState.lastError = '';
      }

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
          if (hasLoginScreen && !hasChatBox && document.querySelector('input[type="password"]') && (bodyText.indexOf('sign in') !== -1 || bodyText.indexOf('log in') !== -1 || title.indexOf('sign in') !== -1 || title.indexOf('log in') !== -1)) {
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
          if (/^(Edit|Generating\.\.\.|Got it)$/i.test(t)) continue;
          if (/^(wan\d[\w.-]*|flux[\w.-]*|muse[\w.-]*|qwen[\w.-]*|imagen[\w.-]*|gpt[\w.-]*|gemini[\w.-]*)$/i.test(t)) continue;
          filtered.push(lines[i]);
        }
        return filtered.join('\n').trim();
      }

      function imgToDataUrlIfBlob(img) {
        try {
          var src = img.currentSrc || img.src || '';
          if (!src) return '';
          if (src.indexOf('data:image/') === 0 || src.indexOf('http://') === 0 || src.indexOf('https://') === 0) {
            return src;
          }
          if (src.indexOf('blob:') === 0 && img.complete && img.naturalWidth > 0 && img.naturalHeight > 0) {
            var canvas = document.createElement('canvas');
            canvas.width = img.naturalWidth;
            canvas.height = img.naturalHeight;
            var ctx = canvas.getContext('2d');
            if (ctx) {
              ctx.drawImage(img, 0, 0);
              return canvas.toDataURL('image/png');
            }
          }
          return src;
        } catch (e) {
          return img.currentSrc || img.src || '';
        }
      }

      function extractBestImageFromContainer(containerEl) {
        if (!containerEl) return '';
        var imgs = containerEl.querySelectorAll('img');
        var bestSrc = '';
        var bestScore = 0;

        for (var j = 0; j < imgs.length; j++) {
          var img = imgs[j];
          var src = img.currentSrc || img.src || '';
          if (!src || src.indexOf('data:image/svg') !== -1) continue;
          var lower = src.toLowerCase();
          if (lower.indexOf('avatar') !== -1 || lower.indexOf('logo') !== -1 || lower.indexOf('icon') !== -1 || lower.indexOf('favicon') !== -1) continue;
          if (img.closest('header, nav, form, [role="dialog"], [role="menu"]')) continue;

          var rect = img.getBoundingClientRect();
          var natW = img.naturalWidth || 0;
          var natH = img.naturalHeight || 0;
          var renW = rect.width || 0;
          var renH = rect.height || 0;
          var w = Math.max(natW, renW);
          var h = Math.max(natH, renH);

          var isGeneratedLike =
            src.indexOf('blob:') === 0 ||
            src.indexOf('data:image/') === 0 ||
            lower.indexOf('generate') !== -1 ||
            lower.indexOf('image') !== -1 ||
            lower.indexOf('output') !== -1 ||
            w >= 110 ||
            h >= 110;

          if (isGeneratedLike) {
            var resolved = imgToDataUrlIfBlob(img);
            var score = w * h;
            if (resolved && score >= bestScore) {
              bestScore = score;
              bestSrc = resolved;
            }
          }
        }
        return bestSrc;
      }

      function extractCardContent(cardEl, lastPrompt) {
        if (!cardEl) return { text: '', mediaUrl: '' };
        var clone = cardEl.cloneNode(true);
        var noise = clone.querySelectorAll('button, svg, nav, [role="toolbar"], [aria-hidden="true"]');
        for (var i = 0; i < noise.length; i++) {
          noise[i].remove();
        }
        var text = stripCardHeaderNoise(clone.innerText || clone.textContent || ''); try { clone.querySelectorAll('pre, code').forEach(function(b) { var bt = stripCardHeaderNoise(b.innerText || b.textContent || ''); if (bt && text.indexOf(bt) === -1) text += (text ? '

' : '') + bt; }); } catch(e) {}
        var mediaUrl = extractBestImageFromContainer(cardEl);

        if (!mediaUrl && window.__beeAiState && window.__beeAiState.isImageMode) {
          var mainArea = document.querySelector('main') || document.body;
          mediaUrl = extractBestImageFromContainer(mainArea);
        }

        if (mediaUrl) {
          // preserve real text; media is reported separately in mediaUrl
        } else if (lastPrompt && text === lastPrompt.trim()) {
          text = '';
        }

        return { text: text, mediaUrl: mediaUrl };
      }

      function collectArenaResponseCards(lastPrompt) {
        var results = [];
        var seenCards = new Set();

        var allEls = document.querySelectorAll('div, span, p, h3, h4');
        for (var i = 0; i < allEls.length; i++) {
          var el = allEls[i];
          if (el.children.length > 0) continue;
          var label = (el.textContent || '').trim();
          if (/^Assistant(\s+[AB])?$/i.test(label)) {
            var card = el.parentElement;
            for (var depth = 0; depth < 6 && card; depth++) {
              if (card.querySelector('img')) {
                var payload = extractCardContent(card, lastPrompt);
                if (payload.mediaUrl || payload.text.length > 0) break;
              }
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
              var p = extractCardContent(card, lastPrompt);
              var side = /Assistant\s+B/i.test(label) ? 'B' : 'A';
              results.push({ side: side, text: p.text, mediaUrl: p.mediaUrl });
            }
          }
        }

        // v23: no early return - merge primary cards with fallback blocks below so a new DIRECT response is found even when old Assistant cards exist in the same chat.

        var mdBlocks = document.querySelectorAll('[data-message-author-role="assistant"], .prose, .markdown');
        for (var m = 0; m < mdBlocks.length; m++) {
          var block = mdBlocks[m];
          if (block.closest('header, nav, form, [role="dialog"], [role="listbox"]')) continue;
          if (block.querySelector('textarea, input')) continue;
          var fb = extractCardContent(block, lastPrompt);
          if (fb.text.length > 0 || fb.mediaUrl.length > 0) {
            results.push({ side: 'A', text: fb.text, mediaUrl: fb.mediaUrl });
          }
        }

        if (results.length === 0 && window.__beeAiState && window.__beeAiState.isImageMode) {
          var imgOnly = extractBestImageFromContainer(document.querySelector('main') || document.body);
          if (imgOnly) {
            results.push({ side: 'A', text: '', mediaUrl: imgOnly });
          }
        }
        return results;
      }

      function realClick(el) {
        if (!el) return;
        try {
          el.scrollIntoView({ block: 'nearest', inline: 'nearest' });
        } catch (e) {}
        var opts = { bubbles: true, cancelable: true, view: window };
        if (typeof PointerEvent === 'function') {
          el.dispatchEvent(new PointerEvent('pointerdown', opts));
          el.dispatchEvent(new MouseEvent('mousedown', opts));
          el.click();
          el.dispatchEvent(new MouseEvent('mouseup', opts));
          el.dispatchEvent(new PointerEvent('pointerup', opts));
        } else {
          el.dispatchEvent(new MouseEvent('mousedown', opts));
          el.click();
          el.dispatchEvent(new MouseEvent('mouseup', opts));
        }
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

      function isInsideBottomComposer(el) {
        if (!el) return false;
        var rect = el.getBoundingClientRect();
        if (rect.width === 0 || rect.height === 0) return false;
        if (el.closest('form')) return true;
        return rect.top > window.innerHeight * 0.65;
      }

      async function closeStrayChatOrAgentMenu() {
        try {
          var openMenus = document.querySelectorAll('[role="menu"], [role="listbox"], [role="dialog"], [data-radix-popper-content-wrapper]');
          for (var i = 0; i < openMenus.length; i++) {
            var r = openMenus[i].getBoundingClientRect();
            if (r.width === 0 || r.height === 0) continue;
            var txt = (openMenus[i].innerText || '').toLowerCase();
            if (
              txt.indexOf('compare and test the latest models') !== -1 ||
              txt.indexOf('let agents get work done for you') !== -1 ||
              txt.indexOf('search models') !== -1 ||
              openMenus[i].querySelector('input[placeholder*="Search" i], input[placeholder*="model" i]')
            ) {
              document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', keyCode: 27, which: 27, bubbles: true }));
              await sleep(140);
            }
          }
        } catch (e) {}
      }

      function findModalityPillInComposer() {
        var btns = Array.from(document.querySelectorAll('button')).filter(isInsideBottomComposer);
        btns.sort(function(a, b) {
          return a.getBoundingClientRect().left - b.getBoundingClientRect().left;
        });

        for (var i = 0; i < btns.length; i++) {
          var b = btns[i];
          var txt = (b.innerText || '').trim().toLowerCase();
          var aria = (b.getAttribute('aria-label') || '').trim().toLowerCase();
          if (txt === '+' || (txt === '' && b.querySelector('svg[class*="plus"]'))) continue;
          if (txt === 'chat' || txt === 'agent' || txt === 'direct' || txt === 'battle' || txt === 'side-by-side') continue;
          if (txt === 'model' || txt.indexOf('model') === 0 || b.getAttribute('aria-haspopup') === 'listbox') continue;

          if (
            txt === 't' || txt === 'text' || txt === 'img' || txt === 'image' ||
            txt === 'code' || txt === '</>' || txt === 'web' || txt === 'search' ||
            txt === 'video' || txt === 'auto' || txt === 'a' ||
            aria.indexOf('modality') !== -1 || aria.indexOf('mode') !== -1
          ) {
            return b;
          }
        }

        for (var j = 0; j < btns.length; j++) {
          var cand = btns[j];
          var cTxt = (cand.innerText || '').trim().toLowerCase();
          if (cTxt === '+' || cTxt === 'chat' || cTxt === 'agent' || cTxt.indexOf('model') === 0) continue;
          if (cand.querySelector('svg, img')) {
            return cand;
          }
        }
        return null;
      }

      function findChatModePillInComposer() {
        var btns = Array.from(document.querySelectorAll('button')).filter(isInsideBottomComposer);
        for (var i = 0; i < btns.length; i++) {
          var txt = (btns[i].innerText || '').trim().toLowerCase();
          if (
            txt === 'chat' || txt.indexOf('chat') === 0 ||
            txt === 'direct' || txt.indexOf('battle') !== -1 ||
            txt.indexOf('side') !== -1
          ) {
            return btns[i];
          }
        }
        return null;
      }

      function findModelPillInComposer() {
        var btns = Array.from(document.querySelectorAll('button')).filter(isInsideBottomComposer);
        btns.sort(function(a, b) {
          return b.getBoundingClientRect().left - a.getBoundingClientRect().left;
        });

        for (var i = 0; i < btns.length; i++) {
          var b = btns[i];
          var txt = (b.innerText || '').trim().toLowerCase();
          var hasPop = b.getAttribute('aria-haspopup');
          if (txt === '+' || txt === 'chat' || txt === 'agent' || txt === 't' || txt === 'img' || txt === 'code' || txt === '</>' || txt === 'auto' || txt === 'a') {
            continue;
          }
          if (txt === 'model' || txt.indexOf('model') === 0 || hasPop === 'listbox' || hasPop === 'dialog' || hasPop === 'menu') {
            return b;
          }
        }
        for (var k = 0; k < btns.length; k++) {
          var t = (btns[k].innerText || '').trim().toLowerCase();
          if (t && t !== '+' && t !== 'chat' && t !== 'agent') {
            return btns[k];
          }
        }
        return null;
      }

      function findVisibleDropdownItems() {
        var containers = Array.from(document.querySelectorAll('[role="menu"], [role="listbox"], [role="dialog"], [data-radix-popper-content-wrapper], [data-floating-ui-portal]'));
        var items = [];
        for (var c = 0; c < containers.length; c++) {
          var rect = containers[c].getBoundingClientRect();
          if (rect.width === 0 || rect.height === 0) continue;
          var children = containers[c].querySelectorAll('[role="menuitem"], [role="option"], [role="menuitemradio"], [role="menuitemcheckbox"], button, li, [cmdk-item], div');
          for (var i = 0; i < children.length; i++) {
            var el = children[i];
            var elRect = el.getBoundingClientRect();
            if (elRect.width === 0 || elRect.height === 0) continue;
            if (el.tagName === 'INPUT') continue;
            var label = (el.innerText || '').trim();
            if (!label || label.length > 140) continue;
            var dup = false;
            for (var d = 0; d < items.length; d++) {
              if (items[d].contains(el)) { dup = true; break; }
            }
            if (!dup) {
              for (var e = items.length - 1; e >= 0; e--) {
                if (el.contains(items[e])) items.splice(e, 1);
              }
              items.push(el);
            }
          }
        }
        if (items.length > 0) return items;

        var fallback = Array.from(document.querySelectorAll('[role="menuitem"], [role="option"], [role="menuitemradio"], [role="menuitemcheckbox"]'));
        return fallback.filter(function(el) {
          var r = el.getBoundingClientRect();
          return r.width > 0 && r.height > 0;
        });
      }

      function normalizeModelKey(str) {
        return (str || '').toLowerCase().replace(/[^a-z0-9]+/g, '');
      }

      function rowOf(el) {
        if (!el) return el;
        return el.closest('[role="option"], [role="menuitem"], [role="menuitemcheckbox"], [role="menuitemradio"], button, li') || el;
      }

      function isGreenColor(colorStr) {
        if (!colorStr) return false;
        var m = colorStr.match(/\d+(\.\d+)?/g);
        if (!m || m.length < 3) return false;
        var r = parseFloat(m[0]), g = parseFloat(m[1]), b = parseFloat(m[2]);
        return g > 110 && g > r + 25 && g > b + 25;
      }

      function hasCheckIcon(root) {
        var icons = root.querySelectorAll('svg, img, i, span');
        for (var i = 0; i < icons.length; i++) {
          var node = icons[i];
          var cls = ((node.getAttribute && node.getAttribute('class')) || '').toString().toLowerCase();
          if (cls.indexOf('check') !== -1) return true;
          if (node.tagName && node.tagName.toLowerCase() === 'svg') {
            var paths = node.querySelectorAll('path, polyline');
            for (var p = 0; p < paths.length; p++) {
              var d = (paths[p].getAttribute('d') || '') + ' ' + (paths[p].getAttribute('points') || '');
              if (d.indexOf('M9 16.17') !== -1 || d.indexOf('20 6 9 17 4 12') !== -1 || d.indexOf('M20 6') !== -1) return true;
            }
          }
          try {
            if (isGreenColor(window.getComputedStyle(node).color)) return true;
          } catch (e) {}
        }
        return false;
      }

      function isOptionChecked(row) {
        if (!row) return false;
        if (row.matches && row.matches('[aria-checked="true"], [aria-selected="true"], [data-state="checked"]')) return true;
        if (row.querySelector('[aria-checked="true"], [aria-selected="true"], [data-state="checked"]')) return true;
        var cb = row.querySelector('input[type="checkbox"], input[type="radio"]');
        if (cb && cb.checked) return true;
        return hasCheckIcon(row);
      }

      function labelOf(el) {
        return normalizeModelKey(((el && el.innerText) || '').trim().split('\n')[0]);
      }

      function pickBestOption(options, targetName, targetId) {
        var normName = normalizeModelKey(targetName);
        var normId = normalizeModelKey(targetId);
        var partial = null;
        var partialCount = 0;
        for (var i = 0; i < options.length; i++) {
          var label = labelOf(options[i]);
          if (!label) continue;
          if (label === normName || label === normId) return options[i];
          if ((normName && label.indexOf(normName) !== -1) || (normId && label.indexOf(normId) !== -1)) {
            if (!partial) partial = options[i];
            partialCount++;
          }
        }
        return partialCount === 1 ? partial : null;
      }

      function pickLooseOption(options, targetId) {
        var normId = normalizeModelKey(targetId);
        if (normId.length < 6) return null;
        var prefix = normId.slice(0, Math.min(normId.length, 12));
        for (var i = 0; i < options.length; i++) {
          var label = labelOf(options[i]);
          if (!label || label.length < 4) continue;
          if (label.indexOf(prefix) === 0 || normId.indexOf(label) === 0) return options[i];
        }
        return null;
      }

      function findDeselectAllButton() {
        var btns = Array.from(document.querySelectorAll('button, [role="button"]'));
        for (var i = 0; i < btns.length; i++) {
          var r = btns[i].getBoundingClientRect();
          if (r.width === 0 || r.height === 0) continue;
          if (/^deselect all$/i.test((btns[i].innerText || '').trim())) return btns[i];
        }
        return null;
      }

      function findPickerSearchInput() {
        return document.querySelector('input[placeholder*="Search" i], input[placeholder*="model" i], input[type="search"], [role="dialog"] input, [role="listbox"] input');
      }

      async function closeModelPicker() {
        document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', keyCode: 27, which: 27, bubbles: true }));
        await sleep(300);
      }

      // Max রাউটার নির্বাচন: Arena-র পিকারে "Max" বেছে নেয়। অন্য মডেল সরিয়ে দেয়।
      // Max পাওয়া না গেলে বা পিল না থাকলেও প্রম্পট বন্ধ করে না, তাই true ফেরত দেয়।
      async function selectMaxRouter() {
        try {
          var trigger = findModelPillInComposer();
          if (!trigger) return true;

          var currentPill = normalizeModelKey(trigger.innerText || '');
          if (currentPill.indexOf('max') === 0) return true;

          realClick(trigger);
          await sleep(550);

          var deselectAll = findDeselectAllButton();
          if (deselectAll) {
            realClick(deselectAll);
            await sleep(300);
          }

          var searchInput = findPickerSearchInput();
          if (searchInput) {
            setReactTextareaValue(searchInput, 'Max');
            await sleep(450);
          }

          var options = findVisibleDropdownItems();
          var maxRow = null;
          for (var i = 0; i < options.length; i++) {
            if (labelOf(options[i]) === 'max') {
              maxRow = options[i];
              break;
            }
          }

          if (maxRow) {
            var row = rowOf(maxRow);
            if (!isOptionChecked(row)) {
              realClick(row);
              await sleep(400);
            }
          }

          if (searchInput) {
            setReactTextareaValue(searchInput, '');
            await sleep(300);
          }

          // Max ছাড়া বাকি যেসব মডেল সিলেক্টেড, সেগুলো আনচেক করা হয়।
          var all = findVisibleDropdownItems();
          for (var j = 0; j < all.length; j++) {
            var r2 = rowOf(all[j]);
            if (labelOf(all[j]) === 'max') continue;
            if (isOptionChecked(r2)) {
              realClick(r2);
              await sleep(220);
            }
          }

          await closeModelPicker();
          return true;
        } catch (e) {
          return true;
        }
      }

      async function ensureDirectChatMode() {
        try {
          await closeStrayChatOrAgentMenu();
          var pill = findChatModePillInComposer();
          if (!pill) return false;
          var current = (pill.innerText || '').trim().toLowerCase();
          if (current === 'chat' || current === 'direct') return true;

          realClick(pill);
          await sleep(400);

          var options = findVisibleDropdownItems();
          var target = null;
          for (var i = 0; i < options.length; i++) {
            var t = (options[i].innerText || '').trim().toLowerCase();
            var isChatOpt = (t === 'chat' || t === 'direct' || t.indexOf('direct') === 0 || t.indexOf('chat') === 0);
            var isOtherMode = (t.indexOf('battle') !== -1 || t.indexOf('side') !== -1);
            if (isChatOpt && !isOtherMode) {
              target = options[i];
              break;
            }
          }
          if (target) {
            realClick(rowOf(target));
            await sleep(350);
          }
          await closeStrayChatOrAgentMenu();
          return !!target;
        } catch (e) {
          return false;
        }
      }

      async function tryPickModelOnce(targetName, targetId) {
        var trigger = findModelPillInComposer();
        if (!trigger) return false;
        realClick(trigger);
        await sleep(550);

        var deselectAll = findDeselectAllButton();
        if (deselectAll) {
          realClick(deselectAll);
          await sleep(300);
        }

        var normTarget = normalizeModelKey(targetName);
        var normId = normalizeModelKey(targetId);
        function isTargetLabel(label) {
          return !!label && (label === normTarget || label === normId);
        }

        var searchInput = findPickerSearchInput();
        if (searchInput) {
          setReactTextareaValue(searchInput, targetName);
          await sleep(450);
        }

        var target = pickBestOption(findVisibleDropdownItems(), targetName, targetId);

        if (!target && searchInput) {
          setReactTextareaValue(searchInput, '');
          await sleep(350);
          target = pickBestOption(findVisibleDropdownItems(), targetName, targetId) ||
                   pickLooseOption(findVisibleDropdownItems(), targetId);
        }

        if (!target) {
          if (searchInput) {
            setReactTextareaValue(searchInput, '');
            await sleep(200);
          }
          await closeModelPicker();
          return false;
        }

        var targetRow = rowOf(target);
        if (!isOptionChecked(targetRow)) {
          realClick(targetRow);
          await sleep(400);
        }

        if (searchInput) {
          setReactTextareaValue(searchInput, '');
          await sleep(300);
        }

        var all = findVisibleDropdownItems();
        for (var i = 0; i < all.length; i++) {
          var row = rowOf(all[i]);
          var label = labelOf(all[i]);
          if (isTargetLabel(label)) continue;
          if (row === targetRow) continue;
          if (isOptionChecked(row)) {
            realClick(row);
            await sleep(220);
          }
        }

        await closeModelPicker();
        return true;
      }

      async function forceSingleModel(targetName, targetId) {
        for (var attempt = 0; attempt < 2; attempt++) {
          var ok = await tryPickModelOnce(targetName, targetId);
          if (ok) return true;
          await sleep(500);
        }
        return false;
      }

      async function selectModalityAndModel(modality, targetModelId, targetModelName, isMaxRouter) {
        try {
          await closeStrayChatOrAgentMenu();

          var modConfig = {
            'IMAGE': {
              already: ['img', 'image'],
              keywords: ['image', 'img', 'generate and edit images', 'generate images']
            },
            'CODE': {
              already: ['code', '</>'],
              keywords: ['code', 'generate websites and apps', 'webdev', 'build a website']
            },
            'WEB_SEARCH': {
              already: ['web', 'search'],
              keywords: ['web search', 'search', 'live sources']
            },
            'VIDEO': {
              already: ['video'],
              keywords: ['video', 'generate and edit videos']
            },
            'TEXT': {
              already: ['t', 'text', 'text / chat'],
              keywords: ['text / chat', 'text', 'chat']
            },
            'AUTO': {
              already: ['auto', 'a'],
              keywords: ['auto', 'auto-routes']
            }
          };

          var cfg = modConfig[modality];
          if (cfg) {
            var modTrigger = findModalityPillInComposer();
            if (modTrigger) {
              var currentMod = (modTrigger.innerText || '').trim().toLowerCase();
              var alreadyMatches = cfg.already.indexOf(currentMod) !== -1;
              if (!alreadyMatches) {
                realClick(modTrigger);
                await sleep(400);

                var menuItems = findVisibleDropdownItems();
                var picked = false;
                for (var mi = 0; mi < menuItems.length; mi++) {
                  var mTxt = (menuItems[mi].innerText || '').trim().toLowerCase();
                  if (!mTxt) continue;
                  for (var mk = 0; mk < cfg.keywords.length; mk++) {
                    if (mTxt === cfg.keywords[mk] || mTxt.indexOf(cfg.keywords[mk]) !== -1) {
                      realClick(menuItems[mi]);
                      picked = true;
                      await sleep(450);
                      break;
                    }
                  }
                  if (picked) break;
                }
                if (!picked) {
                  await closeStrayChatOrAgentMenu();
                }
                await sleep(300);
              }
            }
          }

          // Max সিলেক্ট থাকলে Arena-তে Max বেছে নেওয়া হয়, কোনো নির্দিষ্ট মডেল জোর করা হয় না।
          if (isMaxRouter || !targetModelId || targetModelId === 'max') {
            return await selectMaxRouter();
          }

          var rawQuery = (targetModelName && targetModelName.trim()) ? targetModelName.trim() : targetModelId.trim();
          return await forceSingleModel(rawQuery, targetModelId);
        } catch (e) {
          return undefined;
        }
      }

      async function attachBase64ImageIfNeeded(base64Data) {
        if (!base64Data || base64Data.length < 32) return;
        try {
          var fileInput = document.querySelector('input[type="file"]');
          if (!fileInput) return;

          var entries = base64Data.split('\n').map(function(s) { return s.trim(); }).filter(function(s) { return s.length >= 32; });
          if (entries.length === 0) return;

          var dt = new DataTransfer();
          for (var idx = 0; idx < entries.length; idx++) {
            var item = entries[idx];
            var parts = item.split(',');
            var mime = 'image/png';
            var ext = 'png';
            var raw = item;
            if (parts.length > 1) {
              var match = parts[0].match(/:(.*?);/);
              if (match && match[1]) {
                mime = match[1];
                var sub = mime.split('/')[1] || 'png';
                ext = sub.split('+')[0];
              }
              raw = parts[1];
            }
            var byteChars = atob(raw);
            var byteNumbers = new Array(byteChars.length);
            for (var i = 0; i < byteChars.length; i++) {
              byteNumbers[i] = byteChars.charCodeAt(i);
            }
            var byteArray = new Uint8Array(byteNumbers);
            var file = new File([byteArray], 'attachment_' + (idx + 1) + '.' + ext, { type: mime });
            dt.items.add(file);
          }

          if (entries.length > 1) {
            fileInput.multiple = true;
          }
          fileInput.files = dt.files;
          fileInput.dispatchEvent(new Event('change', { bubbles: true }));
          await sleep(550);
        } catch (e) {}
      }

      async function performNewChatOnWeb() {
        try {
          resetTurnTracking();
          await closeStrayChatOrAgentMenu();

          var candidates = Array.from(document.querySelectorAll('button, a'));
          for (var i = 0; i < candidates.length; i++) {
            var el = candidates[i];
            var rect = el.getBoundingClientRect();
            if (rect.width === 0 || rect.height === 0) continue;
            var txt = (el.innerText || '').trim().toLowerCase();
            var aria = (el.getAttribute('aria-label') || '').trim().toLowerCase();
            var title = (el.getAttribute('title') || '').trim().toLowerCase();
            if (
              txt === 'new chat' ||
              aria.indexOf('new chat') !== -1 ||
              title.indexOf('new chat') !== -1 ||
              (rect.top < 140 && rect.left > window.innerWidth * 0.75 && el.querySelector('svg'))
            ) {
              realClick(el);
              await sleep(500);
              await ensureDirectChatMode();
              return 'NEW_CHAT_CLICKED';
            }
          }

          if (window.location.pathname !== '/' && window.location.pathname !== '') {
            window.history.pushState({}, '', '/');
            window.dispatchEvent(new PopStateEvent('popstate'));
            await sleep(250);
          }
          await ensureDirectChatMode();
          return 'NEW_CHAT_RESET';
        } catch (e) {
          return 'NEW_CHAT_ERR';
        }
      }

      async function ensureSidebarOpenIfNeeded() {
        var sidebar = document.querySelector('aside, nav[aria-label*="chat" i], [data-testid*="sidebar"]');
        if (sidebar) {
          var r = sidebar.getBoundingClientRect();
          if (r.width > 120 && r.height > 150) return true;
        }
        var btns = Array.from(document.querySelectorAll('button'));
        for (var i = 0; i < btns.length; i++) {
          var b = btns[i];
          var br = b.getBoundingClientRect();
          var aria = (b.getAttribute('aria-label') || '').toLowerCase();
          var title = (b.getAttribute('title') || '').toLowerCase();
          if (aria.indexOf('sidebar') !== -1 || aria.indexOf('history') !== -1 || title.indexOf('sidebar') !== -1 || (br.top < 140 && br.left < 90 && b.querySelector('svg'))) {
            realClick(b);
            await sleep(350);
            return true;
          }
        }
        return false;
      }

      async function performDeleteChatOnWeb(chatTitle) {
        try {
          if (!chatTitle || !chatTitle.trim()) return 'EMPTY_TITLE';
          var needle = chatTitle.trim().toLowerCase().slice(0, 28);
          await ensureSidebarOpenIfNeeded();

          var allItems = Array.from(document.querySelectorAll('aside a, aside li, aside div, nav a, nav li, [role="listitem"]'));
          var targetRow = null;

          for (var i = 0; i < allItems.length; i++) {
            var el = allItems[i];
            var txt = (el.innerText || '').trim().toLowerCase();
            if (!txt || txt.length > 140) continue;
            if (txt.indexOf(needle) !== -1) {
              targetRow = el;
              break;
            }
          }

          if (!targetRow) return 'NOT_FOUND';
          realClick(targetRow);
          await sleep(200);

          var rowBtns = Array.from(targetRow.querySelectorAll('button'));
          var menuBtn = rowBtns.find(function(b) {
            var a = (b.getAttribute('aria-label') || '').toLowerCase();
            return a.indexOf('more') !== -1 || a.indexOf('option') !== -1 || a.indexOf('delete') !== -1 || a.indexOf('menu') !== -1;
          }) || rowBtns[rowBtns.length - 1];

          if (menuBtn) {
            realClick(menuBtn);
            await sleep(260);
          }

          var actionItems = Array.from(document.querySelectorAll('[role="menuitem"], button'));
          for (var j = 0; j < actionItems.length; j++) {
            var actTxt = (actionItems[j].innerText || '').trim().toLowerCase();
            var actAria = (actionItems[j].getAttribute('aria-label') || '').trim().toLowerCase();
            if (actTxt === 'delete' || actTxt.indexOf('delete chat') !== -1 || actAria.indexOf('delete') !== -1) {
              realClick(actionItems[j]);
              await sleep(260);
              break;
            }
          }

          var confirmItems = Array.from(document.querySelectorAll('[role="dialog"] button, [role="alertdialog"] button, button'));
          for (var k = 0; k < confirmItems.length; k++) {
            var cTxt = (confirmItems[k].innerText || '').trim().toLowerCase();
            if (cTxt === 'delete' || cTxt === 'confirm' || cTxt === 'yes, delete') {
              realClick(confirmItems[k]);
              await sleep(250);
              break;
            }
          }
          return 'DELETED_ATTEMPTED';
        } catch (e) {
          return 'DELETE_ERR';
        }
      }

      window.BeeAiBridge = {
        checkGate: function() {
          return isChallengeOrAuthGate();
        },
        syncSelection: function(modality, modelId, modelName, isMaxRouter) {
          window.__beeAiState.syncQueue = window.__beeAiState.syncQueue.then(async function() {
            if (isChallengeOrAuthGate()) return;
            await selectModalityAndModel(modality, modelId, modelName, isMaxRouter);
            await ensureDirectChatMode();
          }).catch(function() {});
        },
        newChat: function() {
          window.__beeAiState.syncQueue = window.__beeAiState.syncQueue.then(async function() {
            await performNewChatOnWeb();
          }).catch(function() {});
        },
        deleteChat: function(chatTitle) {
          window.__beeAiState.syncQueue = window.__beeAiState.syncQueue.then(async function() {
            await performDeleteChatOnWeb(chatTitle);
          }).catch(function() {});
        },
        sendPrompt: async function(modality, prompt, selectedModelsJson, isMaxRouter, attachmentBase64) {
          if (window.__beeAiState.activeTurn) return 'ALREADY_SENDING'; window.__beeAiState.activeTurn = true; await window.__beeAiState.syncQueue;
          var gate = isChallengeOrAuthGate();
          if (gate) {
            if (window.AndroidBeeBridge) {
              window.AndroidBeeBridge.onChallengeDetected(gate);
            }
            return 'GATE:' + gate;
          }

          var models = [];
          try { models = JSON.parse(selectedModelsJson || '[]'); } catch (e) {}
          var primaryEntry = models.length > 0 ? models[0] : { id: 'max', name: 'Max' };
          var primaryId = typeof primaryEntry === 'string' ? primaryEntry : (primaryEntry.id || 'max');
          var primaryName = typeof primaryEntry === 'string' ? primaryEntry : (primaryEntry.name || primaryId);

          window.__beeAiState.lastError = '';
          window.__beeAiState.activeTurn = true; var modelOk = await selectModalityAndModel(modality, primaryId, primaryName, isMaxRouter);
          var modelOk = await selectModalityAndModel(modality, primaryId, primaryName, isMaxRouter); if (modelOk === false) {
            window.__beeAiState.lastError = 'Arena.ai-তে "' + primaryName + '" মডেল পাওয়া যায়নি। Arena Live খুলে মডেল তালিকাটি একবার দেখুন।';
            window.__beeAiState.activeTurn = false; return 'MODEL_NOT_FOUND';
          }

          await ensureDirectChatMode();
          await attachBase64ImageIfNeeded(attachmentBase64);

          var textarea = document.querySelector('textarea:not([disabled]), [contenteditable="true"]');
          if (!textarea) { window.__beeAiState.activeTurn = false; window.__beeAiState.lastError = 'Arena input box not found. Open Arena Live once, then try again.'; return 'NO_INPUT'; }

          var existing = collectArenaResponseCards(prompt);
          window.__beeAiState.baselineResponses = existing.map(function(x) { return x.side + '::' + x.text + '::' + x.mediaUrl; });
          window.__beeAiState.lastPrompt = prompt.trim();
          window.__beeAiState.lastEmittedText = '';
          window.__beeAiState.lastEmittedMedia = '';
          window.__beeAiState.stableTicks = 0;
          window.__beeAiState.activeTurn = true;
          window.__beeAiState.isImageMode = (modality === 'IMAGE' || false);

          setReactTextareaValue(textarea, prompt);
          await sleep(240);

          var submitBtn = document.querySelector('button[type="submit"], button[aria-label*="Send" i], button[data-testid*="send"]');
          if (submitBtn && !submitBtn.disabled) {
            realClick(submitBtn);
          } else {
            var form = textarea.closest('form') || textarea.parentElement;
            var btns = form ? form.querySelectorAll('button') : [];
            var clicked = false;
            for (var b = btns.length - 1; b >= 0; b--) {
              if (!btns[b].disabled) {
                realClick(btns[b]);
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
          if (window.__beeAiState.lastError) {
            var errMsg = window.__beeAiState.lastError;
            window.__beeAiState.lastError = '';
            window.__beeAiState.activeTurn = false;
            return JSON.stringify({ error: errMsg });
          }
          if (!window.__beeAiState.activeTurn) {
            return JSON.stringify({ idle: true });
          }

          var allCards = collectArenaResponseCards(window.__beeAiState.lastPrompt);
          var base = window.__beeAiState.baselineResponses;
          var baseSet = {};
          for (var b = 0; b < base.length; b++) baseSet[base[b]] = true;

          var freshCards = [];
          for (var i = 0; i < allCards.length; i++) {
            var sig = allCards[i].side + '::' + allCards[i].text + '::' + allCards[i].mediaUrl;
            if (baseSet[sig]) continue;
            if (!allCards[i].text && !allCards[i].mediaUrl) continue; if (allCards[i].text && window.__beeAiState.lastPrompt && allCards[i].text.trim() === window.__beeAiState.lastPrompt.trim()) continue;
            freshCards.push(allCards[i]);
          }

          var hasA = freshCards.some(function(c) { return c.side === 'A'; });
          if (hasA) {
            freshCards = freshCards.filter(function(c) { return c.side === 'A'; });
          }

          if (freshCards.length === 0) {
            return JSON.stringify({ waiting: true });
          }

          var chosen = freshCards.reduce(function(acc, c) { var ct = (c.text || '').length, at = (acc.text || '').length; if (c.mediaUrl && !acc.mediaUrl) return Object.assign({}, acc, { mediaUrl: c.mediaUrl, text: ct > at ? c.text : acc.text }); if (c.mediaUrl && ct > at) return Object.assign({}, acc, { text: c.text }); if (!c.mediaUrl && ct > at) return Object.assign({}, acc, { text: c.text }); return acc; }, Object.assign({}, freshCards[0]));
          for (var j = 0; j < freshCards.length; j++) {
            if (freshCards[j].mediaUrl) {
              // merged above
            }
          }

          var text = chosen.text || '';
          var mediaUrl = chosen.mediaUrl || ''; if (!mediaUrl) { for (var mj = 0; mj < freshCards.length; mj++) { if (freshCards[mj].mediaUrl) { mediaUrl = freshCards[mj].mediaUrl; break; } } }

          var changed =
            text !== window.__beeAiState.lastEmittedText ||
            mediaUrl !== window.__beeAiState.lastEmittedMedia;

          var hasUsefulOutput = (text.length > 0 || mediaUrl.length > 0);
          var imageSatisfied = !window.__beeAiState.isImageMode || !!mediaUrl;

          if (changed) {
            window.__beeAiState.lastEmittedText = text;
            window.__beeAiState.lastEmittedMedia = mediaUrl;
            window.__beeAiState.stableTicks = 0;
          } else if (hasUsefulOutput && imageSatisfied) {
            window.__beeAiState.stableTicks += 1;
          }

          var stopBtn = document.querySelector('button[aria-label*="Stop" i], button[data-testid*="stop" i], button[title*="Stop" i], [role="button"][aria-label*="Stop" i], [data-testid*="stop" i], button[data-action*="stop" i]');
          var isGenerating = !!stopBtn;
          var requiredStableTicks = window.__beeAiState.isImageMode ? 12 : 10;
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
          var stopBtn = document.querySelector('button[aria-label*="Stop" i], button[data-testid*="stop" i], button[title*="Stop" i], [role="button"][aria-label*="Stop" i], [data-testid*="stop" i], button[data-action*="stop" i]');
          if (stopBtn) realClick(stopBtn);
        },
        getAvailableModels: function() {
          try {
            var items = document.querySelectorAll('[data-model-id]'); if (items.length === 0) { items = document.querySelectorAll('[role="option"], [role="menuitemradio"], [role="menuitem"]'); }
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

  fun syncSelectionToWeb(modality: Modality, model: ArenaModel) {
    val isMax = model.id == ArenaCatalog.MAX_ROUTER_ID
    mainHandler.post {
      val wv = getSharedWebView() ?: return@post
      wv.resumeTimers(); wv.onResume(); wv.evaluateJavascript(bridgeBootstrapScript, null)
      val js =
        """
        if (window.BeeAiBridge && window.BeeAiBridge.syncSelection) {
          window.BeeAiBridge.syncSelection(
            ${JSONObject.quote(modality.name)},
            ${JSONObject.quote(model.id)},
            ${JSONObject.quote(model.name)},
            $isMax
          );
        }
        """
          .trimIndent()
      wv.evaluateJavascript(js, null)
    }
  }

  fun startNewChatOnWeb() {
    pollingJob?.cancel()
    pendingRequest = null
    mainHandler.post {
      val wv = getSharedWebView() ?: return@post
      wv.resumeTimers(); wv.onResume(); wv.evaluateJavascript(bridgeBootstrapScript, null)
      wv.evaluateJavascript("if (window.BeeAiBridge && window.BeeAiBridge.newChat) { window.BeeAiBridge.newChat(); }", null)
    }
  }

  fun deleteChatOnWeb(chatTitle: String) {
    if (chatTitle.isBlank()) return
    mainHandler.post {
      val wv = getSharedWebView() ?: return@post
      wv.resumeTimers(); wv.onResume(); wv.evaluateJavascript(bridgeBootstrapScript, null)
      val js =
        """
        if (window.BeeAiBridge && window.BeeAiBridge.deleteChat) {
          window.BeeAiBridge.deleteChat(${JSONObject.quote(chatTitle)});
        }
        """
          .trimIndent()
      wv.evaluateJavascript(js, null)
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
    // Single-model mode active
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
    val effectiveModality =
      if (attachmentBase64.isNotEmpty() && modality == Modality.AUTO) {
        Modality.IMAGE
      } else {
        modality
      }
    val request =
      QueuedPromptRequest(
        chatMode = ChatMode.DIRECT,
        modality = effectiveModality,
        prompt = prompt,
        selectedModels = listOfNotNull(selectedModels.firstOrNull()),
        attachmentBase64 = attachmentBase64,
        attachmentName = attachmentName,
      )
    if (!attachmentBase64.isEmpty() || !attachmentName.lowercase().let { it.endsWith(".mp4") || it.endsWith(".webm") || it.endsWith(".mov") || it.endsWith(".mkv") || it.endsWith(".3gp") }) { emitFallbackError("Video attachments are not uploaded to Arena.ai yet — the video was not sent. Please attach it via Arena Live."); } else { executePromptInWebView(request) }
  }

  private fun executePromptInWebView(request: QueuedPromptRequest, retryCount: Int = 0) {
    mainHandler.post {
      val wv = getSharedWebView()
      if (wv == null) {
        emitFallbackError("WebView engine could not initialize. Tap Arena Live to verify.")
        return@post
      }

      wv.resumeTimers(); wv.onResume(); wv.evaluateJavascript(bridgeBootstrapScript, null)

      val resolvedModality = inferModality(request.modality, request.prompt)
      val primarySelected = request.selectedModels.firstOrNull() ?: ArenaCatalog.maxRouterModel
      val isMaxRouter = primarySelected.id == ArenaCatalog.MAX_ROUTER_ID

      // Max সিলেক্ট থাকলে অ্যাপ নিজে কোনো মডেল বানায় না। শুধু Max-এর আইডি ও নাম পাঠায়,
      // ওয়েবে Arena নিজের Max রাউটার চালায়।
      val modelsJson =
        JSONArray()
          .apply {
            put(
              JSONObject().apply {
                put("id", primarySelected.id)
                put("name", primarySelected.name)
              }
            )
          }
          .toString()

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
          if (status == "DISPATCHED") { startResponsePolling(request) } else { emitFallbackError("Arena.ai did not accept the prompt (status: " + status + "). Tap Arena Live at the top and try again.") }
        }
      }
    }
  }

  private fun startResponsePolling(request: QueuedPromptRequest) {
    pollingJob?.cancel()

    pollingJob =
      scope.launch {
        var elapsedMs = 0L; val startMs = System.currentTimeMillis()
        val maxTimeoutMs = 120_000L
        var sentPromptConfirmed = false
        var statusShown = false

        while (isActive && elapsedMs < maxTimeoutMs) {
          delay(500L)
          elapsedMs = System.currentTimeMillis() - startMs; if (elapsedMs >= maxTimeoutMs) { emitFallbackError("Arena.ai timed out after " + (elapsedMs / 1000L) + "s with no completed response. Tap Arena Live at the top and try again."); break }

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

                val err = obj.optString("error")
                if (err.isNotEmpty()) {
                  emitFallbackError(err)
                  pollingJob?.cancel()
                  return@runCatching
                }

                if (obj.optBoolean("idle", false)) {
                  if (!sentPromptConfirmed && elapsedMs > 45_000L) {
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
    wv.resumeTimers(); wv.onResume(); wv.evaluateJavascript(bridgeBootstrapScript, null)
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
          _availableModels.value = (parsed.filter { it.id.lowercase() !in setOf("chat", "direct", "battle", "image", "video", "code", "web", "search", "auto", "text", "t", "img") } + ArenaCatalog.defaultModels).distinctBy { it.id.lowercase() }
        }
      }
    }

    @JavascriptInterface
    fun openArenaLogin() {
      mainHandler.post { triggerChallengePopup("manual") }
    }
  }
}
