package com.example.model

enum class ChatMode(val label: String, val description: String) {
  DIRECT("Direct Chat", "Chat directly with a chosen model"),
  BATTLE("Arena Battle", "Anonymous A/B responses with blind voting"),
  SIDE_BY_SIDE("Side-by-Side", "Compare up to 2 selected models"),
}

enum class Modality(
  val label: String,
  val description: String,
  val shortTag: String,
) {
  AUTO("Auto", "Auto-routes to the best modality", "A"),
  TEXT("Text / Chat", "Text-to-text chat with models", "T"),
  CODE("Code", "Generate websites and apps", "</>"),
  WEB_SEARCH("Web Search", "Search the web with live sources", "Web"),
  IMAGE("Image", "Generate and edit images", "Img"),
  VIDEO("Video", "Generate and edit videos", "Vid"),
}

enum class MessageRole {
  USER,
  ASSISTANT_A,
  ASSISTANT_B,
}

enum class BattleVote(val wireValue: String, val label: String) {
  NONE("", ""),
  LEFT("left", "👈 Left is better"),
  RIGHT("right", "👉 Right is better"),
  TIE("tie", "🤝 Tie"),
  BOTH_BAD("both_bad", "👎 Both bad"),
}

enum class ConnectionStatus {
  CONNECTED,
  ARENA_LIVE,
  CONNECTING,
}

enum class ModelFilterTab(val label: String, val badge: String) {
  TEXT("Text", "T"),
  CODE("Code", "</>"),
  IMAGE("Image", "Image"),
  WEB("Web", "Web"),
}

enum class ModelCapability(val label: String) {
  ROUTER("Router"),
  BATTLE("Battle"),
  WEB_SEARCH("Web Search"),
  IMAGE_GEN("Image Gen"),
  IMAGE_EDIT("Image Edit"),
}

enum class ModelBrand {
  MAX,
  GOOGLE,
  ANTHROPIC,
  OPENAI,
  DEEPSEEK,
  QWEN_WAN,
  MUSE,
  MIMO,
  GLM,
  GROK,
  SEEDREAM,
  UNI,
  KREA,
  MAI,
  KIMI,
}

data class ArenaModel(
  val id: String,
  val name: String,
  val provider: String,
  val brand: ModelBrand,
  val filterTabs: Set<ModelFilterTab>,
  val capabilities: Set<ModelCapability>,
  val eloScore: Int,
  val badge: String,
  val contextWindow: String,
)

data class AttachmentItem(
  val uriString: String,
  val displayName: String,
  val mimeType: String,
  val isImage: Boolean,
  val isVideo: Boolean,
  val base64Payload: String = "",
  val sizeLabel: String = "",
)

data class LeaderboardEntry(
  val rank: Int,
  val modelName: String,
  val organization: String,
  val elo: Int,
  val votes: String,
  val license: String,
  val category: String,
)

object ArenaCatalog {
  const val MAX_ROUTER_ID = "max"

  val maxRouterModel =
    ArenaModel(
      id = MAX_ROUTER_ID,
      name = "Max",
      provider = "Arena Auto-Router",
      brand = ModelBrand.MAX,
      filterTabs = setOf(ModelFilterTab.TEXT, ModelFilterTab.CODE, ModelFilterTab.IMAGE, ModelFilterTab.WEB),
      capabilities = setOf(ModelCapability.ROUTER),
      eloScore = 1432,
      badge = "Router",
      contextWindow = "Auto",
    )

  private val gemini38FlashHigh =
    ArenaModel(
      id = "gemini-3.8-flash-high",
      name = "gemini-3.8-flash-high",
      provider = "Google",
      brand = ModelBrand.GOOGLE,
      filterTabs = setOf(ModelFilterTab.TEXT, ModelFilterTab.CODE, ModelFilterTab.WEB),
      capabilities = setOf(ModelCapability.BATTLE, ModelCapability.WEB_SEARCH),
      eloScore = 1418,
      badge = "Web Search",
      contextWindow = "1M",
    )

  private val mimoV26Pro =
    ArenaModel(
      id = "mimo-v2.6-pro",
      name = "mimo-v2.6-pro",
      provider = "MiMo",
      brand = ModelBrand.MIMO,
      filterTabs = setOf(ModelFilterTab.TEXT, ModelFilterTab.CODE),
      capabilities = setOf(ModelCapability.BATTLE),
      eloScore = 1406,
      badge = "Battle",
      contextWindow = "256K",
    )

  private val glm53Flash =
    ArenaModel(
      id = "glm-5.3-flash",
      name = "glm-5.3-flash",
      provider = "Zhipu",
      brand = ModelBrand.GLM,
      filterTabs = setOf(ModelFilterTab.TEXT, ModelFilterTab.CODE, ModelFilterTab.WEB),
      capabilities = setOf(ModelCapability.BATTLE, ModelCapability.WEB_SEARCH),
      eloScore = 1398,
      badge = "Web Search",
      contextWindow = "128K",
    )

  private val mimoV26Flash =
    ArenaModel(
      id = "mimo-v2.6-flash",
      name = "mimo-v2.6-flash",
      provider = "MiMo",
      brand = ModelBrand.MIMO,
      filterTabs = setOf(ModelFilterTab.TEXT, ModelFilterTab.CODE, ModelFilterTab.WEB),
      capabilities = setOf(ModelCapability.BATTLE, ModelCapability.WEB_SEARCH),
      eloScore = 1392,
      badge = "Web Search",
      contextWindow = "256K",
    )

  private val gpt6LunaMax =
    ArenaModel(
      id = "gpt-6-luna-max",
      name = "gpt-6-luna-max",
      provider = "OpenAI",
      brand = ModelBrand.OPENAI,
      filterTabs = setOf(ModelFilterTab.TEXT, ModelFilterTab.CODE, ModelFilterTab.WEB),
      capabilities = setOf(ModelCapability.BATTLE, ModelCapability.WEB_SEARCH),
      eloScore = 1390,
      badge = "Web Search",
      contextWindow = "256K",
    )

  private val claudeHaiku55High =
    ArenaModel(
      id = "claude-haiku-5.5-high",
      name = "claude-haiku-5.5-high",
      provider = "Anthropic",
      brand = ModelBrand.ANTHROPIC,
      filterTabs = setOf(ModelFilterTab.TEXT, ModelFilterTab.CODE, ModelFilterTab.WEB),
      capabilities = setOf(ModelCapability.BATTLE, ModelCapability.WEB_SEARCH),
      eloScore = 1386,
      badge = "Web Search",
      contextWindow = "200K",
    )

  private val deepseekV41FlashHigh =
    ArenaModel(
      id = "deepseek-v4.1-flash-high",
      name = "deepseek-v4.1-flash-high",
      provider = "DeepSeek",
      brand = ModelBrand.DEEPSEEK,
      filterTabs = setOf(ModelFilterTab.TEXT, ModelFilterTab.WEB),
      capabilities = setOf(ModelCapability.BATTLE, ModelCapability.WEB_SEARCH),
      eloScore = 1382,
      badge = "Web Search",
      contextWindow = "128K",
    )

  private val museEmberMax =
    ArenaModel(
      id = "muse-ember-max",
      name = "muse-ember-max",
      provider = "Muse",
      brand = ModelBrand.MUSE,
      filterTabs = setOf(ModelFilterTab.TEXT, ModelFilterTab.CODE, ModelFilterTab.WEB),
      capabilities = setOf(ModelCapability.BATTLE, ModelCapability.WEB_SEARCH),
      eloScore = 1378,
      badge = "Web Search",
      contextWindow = "200K",
    )

  private val grok46Medium =
    ArenaModel(
      id = "grok-4.6-medium",
      name = "grok-4.6-medium",
      provider = "xAI",
      brand = ModelBrand.GROK,
      filterTabs = setOf(ModelFilterTab.TEXT),
      capabilities = setOf(ModelCapability.BATTLE),
      eloScore = 1374,
      badge = "Battle",
      contextWindow = "131K",
    )

  private val kimiK3 =
    ArenaModel(
      id = "kimi-k3",
      name = "kimi-k3",
      provider = "Moonshot",
      brand = ModelBrand.KIMI,
      filterTabs = setOf(ModelFilterTab.TEXT, ModelFilterTab.WEB),
      capabilities = setOf(ModelCapability.BATTLE, ModelCapability.WEB_SEARCH),
      eloScore = 1370,
      badge = "Web Search",
      contextWindow = "256K",
    )

  // Code-specific additions
  private val claudeSonnet55High =
    ArenaModel(
      id = "claude-sonnet-5-5-high",
      name = "claude-sonnet-5-5-high",
      provider = "Anthropic",
      brand = ModelBrand.ANTHROPIC,
      filterTabs = setOf(ModelFilterTab.CODE),
      capabilities = setOf(ModelCapability.BATTLE),
      eloScore = 1422,
      badge = "Top Coding",
      contextWindow = "200K",
    )

  private val qwen38Max =
    ArenaModel(
      id = "qwen3.8-max",
      name = "qwen3.8-max",
      provider = "Qwen",
      brand = ModelBrand.QWEN_WAN,
      filterTabs = setOf(ModelFilterTab.CODE),
      capabilities = setOf(ModelCapability.BATTLE),
      eloScore = 1412,
      badge = "Coding",
      contextWindow = "256K",
    )

  private val deepseekV41FlashMax =
    ArenaModel(
      id = "deepseek-v4.1-flash-max",
      name = "deepseek-v4.1-flash-max",
      provider = "DeepSeek",
      brand = ModelBrand.DEEPSEEK,
      filterTabs = setOf(ModelFilterTab.CODE, ModelFilterTab.WEB),
      capabilities = setOf(ModelCapability.BATTLE, ModelCapability.WEB_SEARCH),
      eloScore = 1404,
      badge = "Web Search",
      contextWindow = "128K",
    )

  private val museSpark13Xhigh =
    ArenaModel(
      id = "muse-spark-1.3-xhigh",
      name = "muse-spark-1.3-xhigh",
      provider = "Muse",
      brand = ModelBrand.MUSE,
      filterTabs = setOf(ModelFilterTab.CODE),
      capabilities = setOf(ModelCapability.BATTLE),
      eloScore = 1395,
      badge = "Coding",
      contextWindow = "200K",
    )

  // Image models
  private val museImage =
    ArenaModel(
      id = "muse-image",
      name = "muse-image",
      provider = "Muse",
      brand = ModelBrand.MUSE,
      filterTabs = setOf(ModelFilterTab.IMAGE),
      capabilities = setOf(ModelCapability.BATTLE, ModelCapability.IMAGE_GEN),
      eloScore = 1410,
      badge = "Image Gen",
      contextWindow = "Vision",
    )

  private val gemini31FlashLiteImage =
    ArenaModel(
      id = "gemini-3.1-flash-lite-image",
      name = "gemini-3.1-flash-lite-image",
      provider = "Google",
      brand = ModelBrand.GOOGLE,
      filterTabs = setOf(ModelFilterTab.IMAGE),
      capabilities = setOf(ModelCapability.BATTLE, ModelCapability.IMAGE_GEN),
      eloScore = 1402,
      badge = "Image Gen",
      contextWindow = "Vision",
    )

  private val seedream50Pro =
    ArenaModel(
      id = "seedream-5.0-pro",
      name = "seedream-5.0-pro",
      provider = "ByteDance",
      brand = ModelBrand.SEEDREAM,
      filterTabs = setOf(ModelFilterTab.IMAGE),
      capabilities = setOf(ModelCapability.BATTLE, ModelCapability.IMAGE_GEN),
      eloScore = 1396,
      badge = "Image Gen",
      contextWindow = "Vision",
    )

  private val qwenImage20Pro =
    ArenaModel(
      id = "qwen-image-2.0-pro-2026-06",
      name = "qwen-image-2.0-pro-2026-06",
      provider = "Qwen",
      brand = ModelBrand.QWEN_WAN,
      filterTabs = setOf(ModelFilterTab.IMAGE),
      capabilities = setOf(ModelCapability.BATTLE, ModelCapability.IMAGE_EDIT, ModelCapability.IMAGE_GEN),
      eloScore = 1391,
      badge = "Edit & Gen",
      contextWindow = "Vision",
    )

  private val uni11Max =
    ArenaModel(
      id = "uni-1.1-max",
      name = "uni-1.1-max",
      provider = "Uni",
      brand = ModelBrand.UNI,
      filterTabs = setOf(ModelFilterTab.IMAGE),
      capabilities = setOf(ModelCapability.BATTLE, ModelCapability.IMAGE_GEN),
      eloScore = 1384,
      badge = "Image Gen",
      contextWindow = "Vision",
    )

  private val uni11 =
    ArenaModel(
      id = "uni-1.1",
      name = "uni-1.1",
      provider = "Uni",
      brand = ModelBrand.UNI,
      filterTabs = setOf(ModelFilterTab.IMAGE),
      capabilities = setOf(ModelCapability.BATTLE, ModelCapability.IMAGE_GEN),
      eloScore = 1372,
      badge = "Image Gen",
      contextWindow = "Vision",
    )

  private val grokImagineImage =
    ArenaModel(
      id = "grok-imagine-image",
      name = "grok-imagine-image",
      provider = "xAI",
      brand = ModelBrand.GROK,
      filterTabs = setOf(ModelFilterTab.IMAGE),
      capabilities = setOf(ModelCapability.BATTLE, ModelCapability.IMAGE_GEN),
      eloScore = 1368,
      badge = "Image Gen",
      contextWindow = "Vision",
    )

  private val seedream50Lite =
    ArenaModel(
      id = "seedream-5.0-lite",
      name = "seedream-5.0-lite",
      provider = "ByteDance",
      brand = ModelBrand.SEEDREAM,
      filterTabs = setOf(ModelFilterTab.IMAGE),
      capabilities = setOf(ModelCapability.BATTLE, ModelCapability.IMAGE_GEN),
      eloScore = 1360,
      badge = "Image Gen",
      contextWindow = "Vision",
    )

  private val krea2Medium =
    ArenaModel(
      id = "krea-2-medium",
      name = "krea-2-medium",
      provider = "Krea",
      brand = ModelBrand.KREA,
      filterTabs = setOf(ModelFilterTab.IMAGE),
      capabilities = setOf(ModelCapability.IMAGE_GEN),
      eloScore = 1354,
      badge = "Image Gen",
      contextWindow = "Vision",
    )

  private val wan27Image =
    ArenaModel(
      id = "wan2.7-image",
      name = "wan2.7-image",
      provider = "Wan",
      brand = ModelBrand.QWEN_WAN,
      filterTabs = setOf(ModelFilterTab.IMAGE),
      capabilities = setOf(ModelCapability.BATTLE, ModelCapability.IMAGE_GEN),
      eloScore = 1349,
      badge = "Image Gen",
      contextWindow = "Vision",
    )

  private val maiImage27 =
    ArenaModel(
      id = "mai-image-2.7",
      name = "mai-image-2.7",
      provider = "Microsoft AI",
      brand = ModelBrand.MAI,
      filterTabs = setOf(ModelFilterTab.IMAGE),
      capabilities = setOf(ModelCapability.IMAGE_GEN),
      eloScore = 1342,
      badge = "Image Gen",
      contextWindow = "Vision",
    )

  val textTabModels: List<ArenaModel> =
    listOf(
      maxRouterModel,
      gemini38FlashHigh,
      mimoV26Pro,
      glm53Flash,
      mimoV26Flash,
      gpt6LunaMax,
      claudeHaiku55High,
      deepseekV41FlashHigh,
      museEmberMax,
      grok46Medium,
      kimiK3,
    )

  val codeTabModels: List<ArenaModel> =
    listOf(
      maxRouterModel,
      claudeSonnet55High,
      qwen38Max,
      deepseekV41FlashMax,
      mimoV26Flash,
      mimoV26Pro,
      museSpark13Xhigh,
      glm53Flash,
      museEmberMax,
      claudeHaiku55High,
      gemini38FlashHigh,
      gpt6LunaMax.copy(capabilities = setOf(ModelCapability.BATTLE)),
    )

  val imageTabModels: List<ArenaModel> =
    listOf(
      maxRouterModel,
      museImage,
      gemini31FlashLiteImage,
      seedream50Pro,
      qwenImage20Pro,
      uni11Max,
      uni11,
      grokImagineImage,
      seedream50Lite,
      krea2Medium,
      wan27Image,
      maiImage27,
    )

  val webTabModels: List<ArenaModel> =
    listOf(
      maxRouterModel,
      gemini38FlashHigh,
      glm53Flash,
      mimoV26Flash,
      gpt6LunaMax,
      claudeHaiku55High,
      deepseekV41FlashHigh,
      deepseekV41FlashMax,
      museEmberMax,
      kimiK3,
    )

  val defaultModels: List<ArenaModel> =
    (textTabModels + codeTabModels + imageTabModels).distinctBy { it.id }

  fun modelsForTab(tab: ModelFilterTab, allModels: List<ArenaModel> = defaultModels): List<ArenaModel> {
    val base =
      when (tab) {
        ModelFilterTab.TEXT -> textTabModels
        ModelFilterTab.CODE -> codeTabModels
        ModelFilterTab.IMAGE -> imageTabModels
        ModelFilterTab.WEB -> webTabModels
      }
    val extra =
      allModels.filter { candidate ->
        base.none { it.id == candidate.id } && tab in candidate.filterTabs
      }
    return base + extra
  }

  fun resolveMaxRouteTarget(modality: Modality, prompt: String): ArenaModel {
    val lower = prompt.lowercase()
    return when (modality) {
      Modality.CODE -> claudeSonnet55High
      Modality.WEB_SEARCH -> gemini38FlashHigh
      Modality.IMAGE ->
        if (lower.contains("edit") || lower.contains("modify") || lower.contains("replace")) {
          qwenImage20Pro
        } else {
          museImage
        }
      Modality.VIDEO -> wan27Image
      Modality.TEXT -> gemini38FlashHigh
      Modality.AUTO ->
        when {
          lower.contains("website") ||
            lower.contains("html") ||
            lower.contains("code") ||
            lower.contains("kotlin") ||
            lower.contains("react") ||
            lower.contains("app") -> claudeSonnet55High
          lower.contains("edit image") ||
            lower.contains("edit photo") -> qwenImage20Pro
          lower.contains("generate image") ||
            lower.contains("draw") ||
            lower.contains("illustration") ||
            lower.contains("wallpaper") ||
            lower.contains("logo") ||
            lower.contains("render") -> museImage
          lower.contains("video") || lower.contains("animation") -> wan27Image
          lower.contains("search") ||
            lower.contains("latest") ||
            lower.contains("news") ||
            lower.contains("web") -> gemini38FlashHigh
          else -> gemini38FlashHigh
        }
    }
  }

  fun inferBrandForId(id: String): ModelBrand {
    val lower = id.lowercase()
    return when {
      lower == MAX_ROUTER_ID -> ModelBrand.MAX
      lower.startsWith("gemini") -> ModelBrand.GOOGLE
      lower.startsWith("claude") -> ModelBrand.ANTHROPIC
      lower.startsWith("gpt") -> ModelBrand.OPENAI
      lower.startsWith("deepseek") -> ModelBrand.DEEPSEEK
      lower.startsWith("qwen") || lower.startsWith("wan") -> ModelBrand.QWEN_WAN
      lower.startsWith("muse") -> ModelBrand.MUSE
      lower.startsWith("mimo") -> ModelBrand.MIMO
      lower.startsWith("glm") -> ModelBrand.GLM
      lower.startsWith("grok") -> ModelBrand.GROK
      lower.startsWith("seedream") -> ModelBrand.SEEDREAM
      lower.startsWith("uni") -> ModelBrand.UNI
      lower.startsWith("krea") -> ModelBrand.KREA
      lower.startsWith("mai") -> ModelBrand.MAI
      lower.startsWith("kimi") -> ModelBrand.KIMI
      else -> ModelBrand.MAX
    }
  }

  val leaderboard: List<LeaderboardEntry> =
    listOf(
      LeaderboardEntry(1, "claude-sonnet-5-5-high", "Anthropic", 1422, "68,940", "Proprietary", "Coding"),
      LeaderboardEntry(2, "gemini-3.8-flash-high", "Google", 1418, "74,210", "Proprietary", "Overall / Web"),
      LeaderboardEntry(3, "qwen3.8-max", "Qwen", 1412, "52,600", "Apache 2.0", "Coding"),
      LeaderboardEntry(4, "muse-image", "Muse", 1410, "49,180", "Proprietary", "Image Gen"),
      LeaderboardEntry(5, "mimo-v2.6-pro", "MiMo", 1406, "44,320", "Proprietary", "Overall"),
      LeaderboardEntry(6, "deepseek-v4.1-flash-max", "DeepSeek", 1404, "61,050", "MIT", "Coding / Web"),
      LeaderboardEntry(7, "gemini-3.1-flash-lite-image", "Google", 1402, "38,490", "Proprietary", "Image Gen"),
      LeaderboardEntry(8, "glm-5.3-flash", "Zhipu", 1398, "42,780", "Proprietary", "Overall / Web"),
    )
}
