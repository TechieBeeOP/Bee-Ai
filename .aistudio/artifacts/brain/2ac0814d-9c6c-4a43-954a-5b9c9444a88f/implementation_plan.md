# Bee Ai — Native Android Application Plan

**Bee Ai** is a native Kotlin and Jetpack Compose Android application that faithfully recreates the pastel lavender-blue-pink frosted-glass UI from the design mockup while wrapping Arena.ai workflows through a zero-API-key WebView bridge, complete with local on-device chat persistence, native voice dictation, media/file attachments, and an adaptive launcher icon system built from your Bee AI mascot.

---

## User Review & Critical Decisions

> [!IMPORTANT]
> The following core product and architectural decisions were confirmed during clarification and govern the entire implementation:

- **Arena.ai Execution Architecture**: **Native Compose UI + Arena.ai WebView Bridge** — Every screen, drawer, modal sheet, 3D iridescent orb, and streaming chat bubble is built natively in Jetpack Compose, backed by an embedded Android `WebView` bridge (`BeeAiBridge`) connected to `https://arena.ai` with an interactive simulation fallback when offline or unauthenticated.
- **Adaptive Launcher Icon Mascot**: **Exact Attached Mascot Preserved (with `BEE` Lettering)** — The blue-purple mascot, `^ ^` eyes, curved antennae, side splashes, and `BEE` lettering are isolated onto a transparent adaptive foreground layer without the outer white ring, paired with a pastel gradient background layer and a monochrome themed vector silhouette.
- **Device Capabilities & Attachment Sheet**: **Full Native Mic, Local Room History & 3-Option `+` Bottom Sheet** — Includes on-device `SpeechRecognizer` voice dictation, Room SQLite chat persistence, a direct Camera shortcut button, and a Gemini-style `+` bottom sheet with **exactly 3 options**: `Camera` (native camera), `Photos` (zero-permission `PickVisualMedia` with Google Photos support), and `Files` (`ACTION_OPEN_DOCUMENT` system file manager).

---

## 1. Overview & Core Concept

- **What It Does**: Provides a fast, native mobile interface for multi-model AI conversations, website/code generation, web search, image/video creation, and side-by-side Arena.ai blind A/B model battles—without requiring any Gemini API, OpenAI API, or user-entered API keys.
- **Target Audience**: Mobile users who want the breadth of Arena.ai's model leaderboard, battle voting, and multimodal workflows in a responsive, touch-first Android app rather than a mobile browser tab.
- **Key Value**: Combines instant 60fps native Compose responsiveness, offline-capable local chat history, and native hardware capture (camera, photo picker, document picker, voice mic) with live Arena.ai session connectivity.

---

## 2. User Experience & Visual Design

### Key User Flows

1. **Home / Empty State**: Opens to the airy pastel mesh canvas (`#EDE9FE` → `#E0E7FF` → `#FCE7F3`), top minimal bar (`≡` drawer button, centered `"Bee Ai"` title, green `● Connected` pill, gear Settings button), `"What would you like to do?"` headline, floating 3D iridescent AI Orb, 2×2 Quick-Action grid (`Build a website`, `Generate images`, `Search the Web`, `View more` expanding to `Video`, `Coding`, `Hard Prompts`, `Arena Battle`), and the bottom floating glass input bar.
2. **Attachments & Modality Selection**:
   - Tapping `+` opens a clean 3-option Gemini-style modal sheet (`Camera`, `Photos`, `Files`), while the adjacent Camera icon launches the camera directly. Selected images or documents appear as removable preview chips above the `"Ask anything..."` field.
   - Tapping `⚡ A ⌄` opens a floating menu (`Auto`, `Text / Chat`, `Code`, `Web Search`, `Image`, `Video`).
   - Tapping `Model ⌄` (or typing `@` inline) opens the searchable `"Search models"` bottom sheet with mode switchers (`Direct Chat`, `Arena Battle`, `Side-by-Side`), modality filter pills (`T`, `</>`, `Image`, `Web`), and the `@` dual-model comparison tip banner.
3. **Interactive Chat, Streaming & Arena Battle**: Submitting a prompt smoothly transitions the Orb into an auto-scrolling chat timeline with frosted-glass user and AI bubbles, Markdown rendering, syntax-highlighted code blocks with one-tap **Copy Code**, high-res media cards with tap-to-zoom preview and one-tap **Save**, and dual streaming **Arena Battle** cards with voting pills (`👈 Left is better`, `👉 Right is better`, `🤝 Tie`, `👎 Both bad`) that reveal the hidden model names on vote.
4. **Drawer, Theme & Arena.ai Login**: Sliding open the left drawer reveals **New Chat**, **Chat History** (persisted locally via Room), **Arena Leaderboard**, a smooth **Light / Dark Theme** toggle (pastel mesh vs. Deep OLED `#0D0B14`), and **Connect Arena.ai Account** (opens an authenticated `WebView` modal on `https://arena.ai` sharing cookies with the background bridge).

### Visual Identity & Theme

- **Aesthetic Direction**: Airy, luminous frosted-glass minimalism (Light default) paired with sleek Deep OLED Glass (Dark mode).
- **Color Palette & Tokens**:
  - *Light Mode*: Mesh backdrop (`#EDE9FE`, `#E0E7FF`, `#FCE7F3`), frosted glass surfaces (`#FFFFFF` at 72% opacity with `1.dp` luminous border), deep indigo-violet primary (`#6366F1` / `#7C3AED`), emerald status (`#10B981`), slate-indigo body text (`#1E1B4B`).
  - *Dark Mode*: OLED violet-black backdrop (`#0D0B14`), dark frosted surfaces (`#181426` at 78% opacity with subtle violet rim border), luminous lavender-violet primary (`#A78BFA`), crisp ice-white text (`#F5F3FF`).
- **Typography & Hierarchy**: Bundled Google Fonts installed locally via `font-util`—**Plus Jakarta Sans** for clean geometric display headlines (`What would you like to do?`, `Bee Ai`) and UI labels, paired with **JetBrains Mono** for code blocks and model tags.
- **Interactive Feedback & Motion**: Continuous harmonic breathing/orbit animation on the 3D Canvas AI Orb (accelerates during voice listening and streaming), spring-driven transitions (`spring()`) when expanding `View more` or transitioning from empty state to chat, and Material ripples on all 48dp+ touch targets.

---

## 3. Key Product Decisions & Trade-Offs

- **Decision 1: Dual-Path WebView Bridge (`BeeAiBridge`) + Simulation Fallback**
  - *Chosen Approach*: Embed a lifecycle-aware Android `WebView` wired to `https://arena.ai` with a Kotlin `@JavascriptInterface` + `evaluateJavascript` bridge exposing `sendPrompt`, `submitVote`, `getAvailableModels`, `openArenaLogin`, and `onStreamChunk`. If the user hasn't signed in to Arena.ai yet or is offline, the bridge gracefully falls back to a rich streaming simulation so every workflow (Markdown, code copy, media preview, Battle A/B reveal) works immediately.
  - *Why*: Arena.ai requires browser session/Cloudflare state rather than public API keys; sharing `CookieManager` between the login modal and the bridge WebView enables real Arena.ai execution with zero API keys while guaranteeing reliable offline/preview responsiveness.
  - *Alternatives Considered*: Pure static mock responses (would lack real Arena.ai connectivity) or full-screen browser wrapper (would lose the native Compose frosted-glass UX and hardware integrations).

- **Decision 2: Device-Local Chat Persistence with Room + KSP**
  - *Chosen Approach*: Store conversations, messages, battle pairings, votes, and attachment metadata locally in Room (`Flow`-backed DAOs + Repository), and user preferences (Light/Dark theme, selected mode/models) in Jetpack DataStore.
  - *Why*: Eliminates any backend server or login gate for personal history while surviving app restarts with reactive updates.

- **Decision 3: Google Play–Compliant Zero-Permission Media & Scoped File Handling**
  - *Chosen Approach*: Use `ActivityResultContracts.PickVisualMedia` for `Photos` (supporting Google Photos cloud picker), `ActivityResultContracts.OpenDocument` (`ACTION_OPEN_DOCUMENT`) for `Files`, `FileProvider` + `TakePicture` for `Camera`, and runtime-requested `RECORD_AUDIO` for `SpeechRecognizer`.
  - *Why*: Strictly adheres to Google Play policies by avoiding `READ_EXTERNAL_STORAGE` / `READ_MEDIA_*` permissions while delivering native Android pickers.

- **Decision 4: Layered Adaptive Launcher Icon Extraction**
  - *Chosen Approach*: Isolate the attached mascot (blue-purple body, `^ ^` eyes, antennae, side splashes, and `BEE` lettering) onto a transparent PNG foreground centered within the 66dp adaptive safe zone, pair it with an XML radial/linear lavender-blue-cyan gradient background and a clean monochrome vector silhouette for Android 13+ themed icons, and generate legacy `ic_launcher.png` / `ic_launcher_round.png` assets across all densities (plus an in-app **Icon Mask Previews** viewer in Settings showing Circle, Squircle, Rounded Square, Rounded Rectangle, and Teardrop masks).
  - *Why*: Ensures crisp OS-managed masking on Android 8–17+ without baking any container shape into the foreground asset.

---

## 4. Technical Architecture & Data Strategy

### Architecture & Component Diagram

```text
┌─────────────────────────────────────────────────────────────────────────┐
│                        Jetpack Compose UI Layer                         │
│  ┌──────────────┐  ┌──────────────────┐  ┌───────────────────────────┐  │
│  │ Top Header & │  │ Home Empty State │  │ Streaming Chat & Arena    │  │
│  │ Slide Drawer │  │ (3D AI Orb + 2x2 │  │ Battle Timeline (Markdown,│  │
│  │ (History,    │  │  Quick Actions)  │  │ Code, Media, A/B Votes)   │  │
│  │  Theme, Auth)│  └──────────────────┘  └───────────────────────────┘  │
│  └──────────────┘                                                       │
│  ┌───────────────────────────────────────────────────────────────────┐  │
│  │ Floating Glass Input Bar (+ Sheet, Camera, ⚡ Modality, Model ⌄)  │  │
│  └───────────────────────────────────────────────────────────────────┘  │
└───────────────────────────────────┬─────────────────────────────────────┘
                                    │ StateFlow / Intents
┌───────────────────────────────────▼─────────────────────────────────────┐
│                     BeeAiViewModel & Domain Layer                       │
│  ┌──────────────────────┐  ┌──────────────────┐  ┌───────────────────┐  │
│  │ ConversationManager  │  │ VoiceRecognizer  │  │ AttachmentHelper  │  │
│  │ (Direct/Battle/Split)│  │ (SpeechToText)   │  │ (Cam/Photos/Files)│  │
│  └──────────┬───────────┘  └──────────────────┘  └───────────────────┘  │
└─────────────┼───────────────────────────────────────────────────────────┘
              │
     ┌────────┴─────────────────────────────┐
     ▼                                      ▼
┌─────────────────────────────┐  ┌────────────────────────────────────────┐
│   Local Data Persistence    │  │      Arena.ai Bridge & Fallback        │
│  • Room DB (Conversations,  │  │  • Managed WebView (https://arena.ai)  │
│    Messages, Battle Votes)  │  │  • JS Bridge (`window.BeeAiBridge`)    │
│  • DataStore (Theme, Mode)  │  │  • Arena Login WebView Modal           │
└─────────────────────────────┘  │  • Streaming Simulation Fallback       │
                                 └────────────────────────────────────────┘
```

### Data Model & State

- **Conversation Entity**: `id`, `title`, `chatMode` (`DIRECT`, `BATTLE`, `SIDE_BY_SIDE`), `modality` (`AUTO`, `TEXT`, `CODE`, `WEB_SEARCH`, `IMAGE`, `VIDEO`), `primaryModelId`, `secondaryModelId`, `updatedAt`.
- **ChatMessage Entity**: `id`, `conversationId`, `role` (`USER`, `ASSISTANT_A`, `ASSISTANT_B`), `modelId`, `revealedModelName`, `content`, `mediaUrl`, `attachmentUri`, `attachmentName`, `isStreaming`, `voteResult` (`NONE`, `LEFT`, `RIGHT`, `TIE`, `BOTH_BAD`), `createdAt`.
- **ArenaModel & Leaderboard Entry**: `id`, `displayName`, `provider`, `category` (`TEXT`, `CODE`, `IMAGE`, `WEB`, `VIDEO`), `eloScore`, `isAvailable`.
- **UI State (`BeeAiUiState`)**: Current conversation ID, active messages, draft prompt & `@` mention autocomplete state, pending attachments, active modality/chat mode/models, voice listening amplitude, theme mode (`isDarkTheme`), Arena connection status (`CONNECTED_WEB`, `SIMULATION_READY`, `CONNECTING`), and active sheet/dialog flags.

### Interactive Component & State Mapping

- **Bottom Input Bar (`+`, Camera, Mic/Send, `⚡ A ⌄`, `Model ⌄`)**:
  - `+` opens the 3-item bottom sheet (`Camera`, `Photos`, `Files`), attaching picked URI + thumbnail/filename + base64 payload into `pendingAttachment`.
  - Camera button directly requests camera permission (if needed) and launches `TakePicture` with a `FileProvider` URI.
  - Mic button requests `RECORD_AUDIO` permission and streams partial speech recognition text into the prompt field while pulsing the AI Orb; morphs into Send when text/attachment is non-empty, or Stop to cancel streaming.
  - `⚡ A ⌄` updates `selectedModality`; `Model ⌄` (and `@` in text input) opens or filters model selection for up to 2 models in Side-by-Side mode or anonymous A/B in Battle mode.
- **Arena Battle & Rich Response Cards**:
  - Code blocks extract language tags and expose one-tap clipboard copy plus an in-app HTML/CSS/JS WebView preview for generated websites.
  - Image/Video cards render via Coil with a fullscreen zoomable lightbox and one-tap `MediaStore` save to device gallery.
  - Voting pills in Battle mode call `submitVote(voteType)`, persist the vote in Room, and animate-reveal Model A & Model B names.
