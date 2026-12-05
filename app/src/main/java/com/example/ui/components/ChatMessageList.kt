package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.MessageEntity
import com.example.model.BattleVote
import com.example.model.MessageRole
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalBeeAiColors
import java.io.File

private data class ChatTurnGroup(
  val turnGroupId: String,
  val userMessage: MessageEntity?,
  val assistantA: MessageEntity?,
  val assistantB: MessageEntity?,
)

@Composable
fun ChatMessageList(
  messages: List<MessageEntity>,
  onVote: (turnGroupId: String, vote: BattleVote) -> Unit,
  onZoomMedia: (String) -> Unit,
  onSaveMedia: (String) -> Unit,
  onPreviewHtml: (String) -> Unit,
  onShowCopied: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val listState = rememberLazyListState()
  val groups =
    remember(messages) {
      messages
        .groupBy { it.turnGroupId }
        .values
        .map { list ->
          ChatTurnGroup(
            turnGroupId = list.first().turnGroupId,
            userMessage = list.firstOrNull { it.role == MessageRole.USER.name },
            assistantA = list.firstOrNull { it.role == MessageRole.ASSISTANT_A.name },
            assistantB = list.firstOrNull { it.role == MessageRole.ASSISTANT_B.name },
          )
        }
    }

  LaunchedEffect(messages.size, messages.lastOrNull()?.content?.length) {
    if (groups.isNotEmpty()) {
      listState.animateScrollToItem(groups.lastIndex)
    }
  }

  LazyColumn(
    state = listState,
    modifier = modifier.fillMaxSize().testTag("chat_message_list"),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    items(groups, key = { it.turnGroupId }) { group ->
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        group.userMessage?.let { userMsg ->
          UserBubble(message = userMsg)
        }

        val msgA = group.assistantA
        val msgB = group.assistantB

        if (msgA != null && msgB != null) {
          BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            if (maxWidth >= 680.dp) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                AssistantResponseCard(
                  message = msgA,
                  onZoomMedia = onZoomMedia,
                  onSaveMedia = onSaveMedia,
                  onPreviewHtml = onPreviewHtml,
                  onShowCopied = onShowCopied,
                  modifier = Modifier.weight(1f),
                )
                AssistantResponseCard(
                  message = msgB,
                  onZoomMedia = onZoomMedia,
                  onSaveMedia = onSaveMedia,
                  onPreviewHtml = onPreviewHtml,
                  onShowCopied = onShowCopied,
                  modifier = Modifier.weight(1f),
                )
              }
            } else {
              Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AssistantResponseCard(
                  message = msgA,
                  onZoomMedia = onZoomMedia,
                  onSaveMedia = onSaveMedia,
                  onPreviewHtml = onPreviewHtml,
                  onShowCopied = onShowCopied,
                )
                AssistantResponseCard(
                  message = msgB,
                  onZoomMedia = onZoomMedia,
                  onSaveMedia = onSaveMedia,
                  onPreviewHtml = onPreviewHtml,
                  onShowCopied = onShowCopied,
                )
              }
            }
          }

          val isAnonymousBattle =
            msgA.revealedModelName.startsWith("Model A") ||
              msgA.voteResult != BattleVote.NONE.name
          if (isAnonymousBattle && !msgA.isStreaming && !msgB.isStreaming) {
            BattleVoteBar(
              currentVote = msgA.voteResult,
              onVote = { vote -> onVote(group.turnGroupId, vote) },
            )
          }
        } else if (msgA != null) {
          AssistantResponseCard(
            message = msgA,
            onZoomMedia = onZoomMedia,
            onSaveMedia = onSaveMedia,
            onPreviewHtml = onPreviewHtml,
            onShowCopied = onShowCopied,
          )
        }
      }
    }
  }
}

@Composable
private fun UserBubble(message: MessageEntity) {
  val colors = LocalBeeAiColors.current
  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
    Surface(
      shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 6.dp),
      color = colors.userBubbleBg,
      border = BorderStroke(1.dp, colors.primaryAccent.copy(alpha = 0.28f)),
      modifier = Modifier.widthIn(max = 320.dp),
    ) {
      Column(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (message.attachmentName.isNotBlank()) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Description,
              contentDescription = null,
              tint = colors.primaryAccent,
              modifier = Modifier.size(16.dp),
            )
            Text(
              text = message.attachmentName,
              style = MaterialTheme.typography.labelMedium,
              color = colors.primaryAccent,
            )
          }
        }
        Text(
          text = message.content,
          style = MaterialTheme.typography.bodyLarge,
          color = colors.textPrimary,
        )
      }
    }
  }
}

@Composable
private fun AssistantResponseCard(
  message: MessageEntity,
  onZoomMedia: (String) -> Unit,
  onSaveMedia: (String) -> Unit,
  onPreviewHtml: (String) -> Unit,
  onShowCopied: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = LocalBeeAiColors.current
  FrostedGlassCard(
    shape = RoundedCornerShape(22.dp),
    elevation = 6.dp,
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Surface(
          shape = CircleShape,
          color = colors.primaryAccent.copy(alpha = 0.16f),
          modifier = Modifier.size(26.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Rounded.AutoAwesome,
              contentDescription = null,
              tint = colors.primaryAccent,
              modifier = Modifier.size(15.dp),
            )
          }
        }
        Text(
          text = message.revealedModelName.ifBlank { message.modelId },
          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
          color = colors.primaryAccent,
        )
        if (message.isStreaming) {
          Text(
            text = "● Streaming",
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
          )
        }
      }

      if (message.content.isNotBlank()) {
        MarkdownMessageBody(
          rawMarkdown = message.content,
          onPreviewHtml = onPreviewHtml,
          onShowCopied = onShowCopied,
        )
      } else if (message.isStreaming) {
        Text(
          text = "Thinking...",
          style = MaterialTheme.typography.bodyMedium,
          color = colors.textSecondary,
        )
      }

      if (message.mediaUrl.isNotBlank()) {
        GeneratedMediaCard(
          mediaUrl = message.mediaUrl,
          isVideo = message.mediaType == "video",
          onZoom = { onZoomMedia(message.mediaUrl) },
          onSave = { onSaveMedia(message.mediaUrl) },
        )
      }
    }
  }
}

@Composable
private fun GeneratedMediaCard(
  mediaUrl: String,
  isVideo: Boolean,
  onZoom: () -> Unit,
  onSave: () -> Unit,
) {
  val colors = LocalBeeAiColors.current
  val imageModel: Any =
    if (mediaUrl.startsWith("/")) File(mediaUrl) else mediaUrl

  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .height(210.dp)
          .clip(RoundedCornerShape(16.dp))
          .clickable(onClick = onZoom)
    ) {
      AsyncImage(
        model = imageModel,
        contentDescription = if (isVideo) "Generated video preview" else "Generated image",
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
      if (isVideo) {
        Surface(
          shape = CircleShape,
          color = Color(0xAA0D0B14),
          modifier = Modifier.align(Alignment.Center).size(52.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Rounded.PlayArrow,
              contentDescription = "Preview video",
              tint = Color.White,
              modifier = Modifier.size(30.dp),
            )
          }
        }
      }
      Surface(
        shape = RoundedCornerShape(999.dp),
        color = Color(0x990D0B14),
        modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.ZoomIn,
            contentDescription = "Tap to zoom",
            tint = Color.White,
            modifier = Modifier.size(14.dp),
          )
          Text(
            text = if (isVideo) "Video · 0:04" else "Zoom",
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
          )
        }
      }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Surface(
        onClick = onSave,
        shape = RoundedCornerShape(12.dp),
        color = colors.primaryAccent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, colors.primaryAccent.copy(alpha = 0.3f)),
        modifier = Modifier.testTag("save_media_button"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Download,
            contentDescription = "Save media",
            tint = colors.primaryAccent,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = "Save",
            style = MaterialTheme.typography.labelLarge,
            color = colors.primaryAccent,
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BattleVoteBar(
  currentVote: String,
  onVote: (BattleVote) -> Unit,
) {
  val colors = LocalBeeAiColors.current
  val voted = currentVote != BattleVote.NONE.name
  FlowRow(
    modifier = Modifier.fillMaxWidth().testTag("battle_vote_bar"),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    listOf(BattleVote.LEFT, BattleVote.RIGHT, BattleVote.TIE, BattleVote.BOTH_BAD).forEach { vote ->
      val isSelected = currentVote == vote.name
      Surface(
        onClick = { if (!voted) onVote(vote) },
        shape = RoundedCornerShape(999.dp),
        color =
          if (isSelected) colors.primaryAccent else colors.glassSurface,
        border =
          BorderStroke(
            1.dp,
            if (isSelected) colors.primaryAccent else colors.glassBorder,
          ),
      ) {
        Text(
          text = vote.label,
          style = MaterialTheme.typography.labelLarge,
          color = if (isSelected) Color.White else colors.textPrimary,
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
        )
      }
    }
  }
}

private sealed interface MdSegment {
  data class Prose(val text: String) : MdSegment

  data class Code(val language: String, val code: String) : MdSegment
}

@Composable
private fun MarkdownMessageBody(
  rawMarkdown: String,
  onPreviewHtml: (String) -> Unit,
  onShowCopied: (String) -> Unit,
) {
  val segments =
    remember(rawMarkdown) {
      val list = mutableListOf<MdSegment>()
      val fenceRegex = Regex("```([a-zA-Z0-9_-]*)\\n([\\s\\S]*?)(```|$)")
      var cursor = 0
      for (match in fenceRegex.findAll(rawMarkdown)) {
        if (match.range.first > cursor) {
          val prose = rawMarkdown.substring(cursor, match.range.first).trim()
          if (prose.isNotEmpty()) list.add(MdSegment.Prose(prose))
        }
        val lang = match.groupValues[1].ifBlank { "code" }
        val code = match.groupValues[2].trimEnd()
        list.add(MdSegment.Code(lang, code))
        cursor = match.range.last + 1
      }
      if (cursor < rawMarkdown.length) {
        val tail = rawMarkdown.substring(cursor).trim()
        if (tail.isNotEmpty()) list.add(MdSegment.Prose(tail))
      }
      list
    }

  val colors = LocalBeeAiColors.current
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    segments.forEach { seg ->
      when (seg) {
        is MdSegment.Prose -> {
          Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            seg.text.lines().forEach { rawLine ->
              val line = rawLine.trim()
              if (line.isNotEmpty()) {
                when {
                  line.startsWith("### ") ->
                    Text(
                      text = parseInlineMarkdown(line.removePrefix("### "), colors.primaryAccent),
                      style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                      color = colors.textPrimary,
                    )
                  line.startsWith("## ") ->
                    Text(
                      text = parseInlineMarkdown(line.removePrefix("## "), colors.primaryAccent),
                      style = MaterialTheme.typography.titleLarge,
                      color = colors.textPrimary,
                    )
                  line.startsWith("> ") ->
                    Row(modifier = Modifier.padding(vertical = 2.dp)) {
                      Box(
                        modifier =
                          Modifier.width(3.dp)
                            .height(18.dp)
                            .background(colors.primaryAccent, RoundedCornerShape(2.dp))
                      )
                      Spacer(modifier = Modifier.width(8.dp))
                      Text(
                        text = parseInlineMarkdown(line.removePrefix("> "), colors.primaryAccent),
                        style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                        color = colors.textSecondary,
                      )
                    }
                  else ->
                    Text(
                      text = parseInlineMarkdown(line, colors.primaryAccent),
                      style = MaterialTheme.typography.bodyLarge,
                      color = colors.textPrimary,
                    )
                }
              }
            }
          }
        }
        is MdSegment.Code -> {
          CodeSnippetBlock(
            language = seg.language,
            code = seg.code,
            onCopy = onShowCopied,
            onPreviewHtml = onPreviewHtml,
          )
        }
      }
    }
  }
}

@Composable
private fun CodeSnippetBlock(
  language: String,
  code: String,
  onCopy: (String) -> Unit,
  onPreviewHtml: (String) -> Unit,
) {
  val colors = LocalBeeAiColors.current
  val clipboard = LocalClipboardManager.current
  var copied by remember { mutableStateOf(false) }

  Surface(
    shape = RoundedCornerShape(16.dp),
    color = colors.codeBg,
    border = BorderStroke(1.dp, Color(0x33A78BFA)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column {
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .background(Color(0x22FFFFFF))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = language.uppercase(),
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
          color = Color(0xFFA5F3FC),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          if (language.equals("html", ignoreCase = true)) {
            Surface(
              onClick = { onPreviewHtml(code) },
              shape = RoundedCornerShape(8.dp),
              color = Color(0x3322D3EE),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.OpenInBrowser,
                  contentDescription = "Preview HTML",
                  tint = Color(0xFFA5F3FC),
                  modifier = Modifier.size(14.dp),
                )
                Text(
                  text = "Preview",
                  style = MaterialTheme.typography.labelMedium,
                  color = Color(0xFFA5F3FC),
                )
              }
            }
          }
          Surface(
            onClick = {
              clipboard.setText(AnnotatedString(code))
              copied = true
              onCopy("Code copied to clipboard")
            },
            shape = RoundedCornerShape(8.dp),
            color = Color(0x28FFFFFF),
            modifier = Modifier.testTag("copy_code_button"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Icon(
                imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                contentDescription = "Copy Code",
                tint = Color.White,
                modifier = Modifier.size(14.dp),
              )
              Text(
                text = if (copied) "Copied" else "Copy Code",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
              )
            }
          }
        }
      }

      Text(
        text = highlightCode(code),
        style = MaterialTheme.typography.labelSmall,
        modifier =
          Modifier.fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(12.dp),
      )
    }
  }
}

private fun parseInlineMarkdown(text: String, accent: Color): AnnotatedString {
  return buildAnnotatedString {
    val tokenRegex = Regex("(\\*\\*[^*]+\\*\\*|`[^`]+`)")
    var idx = 0
    for (match in tokenRegex.findAll(text)) {
      if (match.range.first > idx) {
        append(text.substring(idx, match.range.first))
      }
      val token = match.value
      if (token.startsWith("**") && token.endsWith("**")) {
        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
          append(token.substring(2, token.length - 2))
        }
      } else if (token.startsWith("`") && token.endsWith("`")) {
        withStyle(
          SpanStyle(
            fontFamily = FontFamily.Monospace,
            color = accent,
            background = accent.copy(alpha = 0.12f),
          )
        ) {
          append(token.substring(1, token.length - 1))
        }
      }
      idx = match.range.last + 1
    }
    if (idx < text.length) append(text.substring(idx))
  }
}

private fun highlightCode(code: String): AnnotatedString {
  val keywords =
    setOf(
      "fun",
      "val",
      "var",
      "class",
      "return",
      "if",
      "else",
      "for",
      "body",
      "style",
      "html",
      "head",
      "main",
      "const",
      "let",
      "function",
    )
  return buildAnnotatedString {
    val lines = code.lines()
    lines.forEachIndexed { lineIdx, line ->
      val parts = line.split(Regex("(?<=\\s)|(?=\\s)|(?=[(){}<>:,;])|(?<=[(){}<>:,;])"))
      parts.forEach { token ->
        val color =
          when {
            token.trim() in keywords -> Color(0xFFC084FC)
            token.startsWith("\"") || token.startsWith("'") -> Color(0xFF86EFAC)
            token.startsWith("@") || token.startsWith("<") || token.startsWith("</") ->
              Color(0xFF67E8F9)
            else -> Color(0xFFE2E8F0)
          }
        withStyle(SpanStyle(color = color, fontFamily = JetBrainsMonoFamily)) {
          append(token)
        }
      }
      if (lineIdx < lines.lastIndex) append('\n')
    }
  }
}
