package com.example.budgetapp.miuix

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.R
import com.example.budgetapp.ai.TransactionDraft
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.LedgerEntity
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.LedgerManager
import com.example.budgetapp.util.ThemeConfig
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import java.util.function.Consumer

enum class AiChatMsgKind {
    TEXT,
    DRAFTS,
    PRESETS
}

class AiChatDraftEntry(
    val id: Long = nextId.getAndIncrement(),
    draft: TransactionDraft,
    val assets: List<AssetAccount>
) {
    var draft by mutableStateOf(draft)
    var saved by mutableStateOf(false)
    var editing by mutableStateOf(false)

    companion object {
        private val nextId = AtomicLong(1L)
    }
}

class AiChatMessageEntry(
    val id: Long = nextId.getAndIncrement(),
    val isMine: Boolean,
    val kind: AiChatMsgKind,
    content: String,
    val imageBitmap: Bitmap? = null,
    val presets: List<String> = emptyList(),
    drafts: List<AiChatDraftEntry> = emptyList(),
    val canRetry: Boolean = false
) {
    var content by mutableStateOf(content)
    val draftEntries = mutableStateListOf<AiChatDraftEntry>().apply { addAll(drafts) }

    companion object {
        private val nextId = AtomicLong(1L)
    }
}

class MiuixAiChatBridge {
    val messages = mutableStateListOf<AiChatMessageEntry>()
    val ledgers = mutableStateListOf<LedgerEntity>()
    var isRefreshing by mutableStateOf(false)
    var showClearHistory by mutableStateOf(false)
    var isVoiceRecording by mutableStateOf(false)
    var isVoiceCancelHint by mutableStateOf(false)
    var multiLedgerEnabled by mutableStateOf(false)
    var scrollToBottomTick by mutableIntStateOf(0)
    var instantScrollToBottomTick by mutableIntStateOf(0)

    fun addMessage(entry: AiChatMessageEntry, autoScroll: Boolean): Int {
        messages.add(entry)
        if (autoScroll) {
            scrollToBottomTick++
        }
        return messages.size - 1
    }

    fun addMessagesBatch(entries: List<AiChatMessageEntry>, instantScroll: Boolean) {
        if (entries.isEmpty()) return
        messages.addAll(entries)
        if (instantScroll) {
            instantScrollToBottomTick++
        }
    }

    fun updateMessageContent(entry: AiChatMessageEntry, newContent: String, autoScroll: Boolean) {
        entry.content = newContent
        if (autoScroll) {
            scrollToBottomTick++
        }
    }

    fun removeMessage(entry: AiChatMessageEntry) {
        messages.remove(entry)
    }

    fun removePresetMessages() {
        messages.removeAll { it.kind == AiChatMsgKind.PRESETS }
    }

    fun clearAllMessages() {
        messages.clear()
    }

    fun updateLedgers(enabled: Boolean, list: List<LedgerEntity>) {
        multiLedgerEnabled = enabled
        ledgers.clear()
        ledgers.addAll(list.filter { !it.isArchived })
    }

    fun requestScrollToBottom() {
        scrollToBottomTick++
    }
}

interface MiuixAiChatCallbacks {
    fun onBack()
    fun onOpenSettings()
    fun onClearHistory()
    fun onSendText(text: String)
    fun onPickImage()
    fun onPresetClick(question: String)
    fun onRetryMessage(message: AiChatMessageEntry)
    fun onSaveDraft(draftEntry: AiChatDraftEntry, updatedDraft: TransactionDraft, isAaLedger: Boolean): Boolean
    fun onRemoveDraft(message: AiChatMessageEntry, draftEntry: AiChatDraftEntry)
    fun onVoiceStart()
    fun onVoiceEnd(isCancel: Boolean)
}

object MiuixAiChatHost {
    @JvmStatic
    fun attach(
        activity: ComponentActivity,
        bridge: MiuixAiChatBridge,
        callbacks: MiuixAiChatCallbacks,
        onControllerReady: Consumer<CardTransformController>,
        onDismissed: Runnable
    ) {
        val sourceBounds = CardSourceBounds.readFromIntent(activity.intent)
        val composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setContent {
                MiuixCardExpandContainer(
                    sourceBounds = sourceBounds,
                    onDismissed = { onDismissed.run() }
                ) { controller ->
                    onControllerReady.accept(controller)
                    MiuixAiChatScreen(
                        activity = activity,
                        bridge = bridge,
                        callbacks = callbacks
                    )
                }
            }
        }
        activity.setContentView(composeView)
    }
}

@Composable
private fun MiuixAiChatScreen(
    activity: Activity,
    bridge: MiuixAiChatBridge,
    callbacks: MiuixAiChatCallbacks
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val density = LocalDensity.current
    val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
    val isDark = remember(context) { ThemeConfig.isMiuixEffectiveDark(context) }
    val listState = rememberLazyListState()
    var inputText by remember { mutableStateOf("") }
    var bottomBarHeightPx by remember { mutableIntStateOf(0) }

    // 恢复历史记录时直接定位到底部，避免与进场容器展开动画抢帧
    LaunchedEffect(bridge.instantScrollToBottomTick) {
        val count = bridge.messages.size
        if (count > 0 && bridge.instantScrollToBottomTick > 0) {
            listState.scrollToItem(count - 1)
        }
    }

    // 新消息到达时平滑滚到底部
    LaunchedEffect(bridge.scrollToBottomTick) {
        val count = bridge.messages.size
        if (count > 0 && bridge.scrollToBottomTick > 0) {
            listState.animateScrollToItem(count - 1)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        MiuixAdaptiveScaffold(
            title = "AI 记账助手",
            onBack = callbacks::onBack,
            listState = listState,
            actions = {
                if (bridge.showClearHistory) {
                    MiuixTopBarCircleButton(
                        imageVector = MiuixIcons.Regular.Delete,
                        contentDescription = "删除历史记录",
                        onClick = callbacks::onClearHistory
                    )
                    Spacer(modifier = Modifier.width(MiuixTopBarActionSpacing))
                }
                MiuixTopBarPainterCircleButton(
                    painter = painterResource(R.drawable.ic_miuix_settings),
                    contentDescription = "AI 设置",
                    onClick = callbacks::onOpenSettings,
                    modifier = Modifier.padding(end = MiuixTopBarActionEdgePadding)
                )
            }
        ) { innerPadding, scaffoldListState ->
            val bottomPaddingDp = with(density) { bottomBarHeightPx.toDp() }.coerceAtLeast(88.dp)

            LazyColumn(
                state = scaffoldListState,
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding(),
                contentPadding = PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    bottom = bottomPaddingDp + 12.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(bridge.messages, key = { it.id }) { msg ->
                    when (msg.kind) {
                        AiChatMsgKind.PRESETS -> AiPresetQuestionsCard(
                            questions = msg.presets,
                            onSelect = { q ->
                                HapticUtils.tap(hostView)
                                callbacks.onPresetClick(q)
                            }
                        )
                        AiChatMsgKind.DRAFTS -> AiDraftsMessageBlock(
                            activity = activity,
                            message = msg,
                            bridge = bridge,
                            callbacks = callbacks
                        )
                        AiChatMsgKind.TEXT -> {
                            if (msg.isMine) {
                                AiMineMessageBubble(
                                    message = msg,
                                    isCustomBg = isCustomBg,
                                    isDark = isDark,
                                    isRefreshing = bridge.isRefreshing,
                                    onRetry = { callbacks.onRetryMessage(msg) }
                                )
                            } else {
                                val isThinking = bridge.isRefreshing && msg.id == bridge.messages.lastOrNull()?.id
                                AiAssistantMessageBubble(
                                    message = msg,
                                    isCustomBg = isCustomBg,
                                    isThinking = isThinking
                                )
                            }
                        }
                    }
                }
            }
        }

        // 底部输入栏：纯 Compose imePadding + navigationBarsPadding，彻底消除压缩/截断问题
        AiBottomInputBar(
            text = inputText,
            onTextChange = { inputText = it },
            isCustomBg = isCustomBg,
            isDark = isDark,
            onSend = {
                val trimmed = inputText.trim()
                if (trimmed.isNotEmpty()) {
                    HapticUtils.tap(hostView)
                    inputText = ""
                    callbacks.onSendText(trimmed)
                }
            },
            onPickImage = {
                HapticUtils.tap(hostView)
                callbacks.onPickImage()
            },
            onVoiceStart = {
                HapticUtils.tap(hostView)
                bridge.isVoiceRecording = true
                bridge.isVoiceCancelHint = false
                callbacks.onVoiceStart()
            },
            onVoiceCancelStateChanged = { cancel ->
                bridge.isVoiceCancelHint = cancel
            },
            onVoiceEnd = { isCancel ->
                bridge.isVoiceRecording = false
                bridge.isVoiceCancelHint = false
                callbacks.onVoiceEnd(isCancel)
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { bottomBarHeightPx = it.height }
        )

        // 语音录制遮罩层
        AnimatedVisibility(
            visible = bridge.isVoiceRecording,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.65f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                contentAlignment = Alignment.Center
            ) {
                val cardShape = RoundedCornerShape(28.dp)
                Column(
                    modifier = Modifier
                        .clip(cardShape)
                        .then(
                            if (isCustomBg) {
                                Modifier.miuixLiveGlass(cornerRadius = 28.dp)
                            } else {
                                Modifier.background(MiuixTheme.colorScheme.surfaceContainer)
                            }
                        )
                        .padding(horizontal = 40.dp, vertical = 34.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_miuix_mic),
                        contentDescription = null,
                        tint = if (bridge.isVoiceCancelHint) {
                            MiuixTheme.colorScheme.error
                        } else {
                            MiuixTheme.colorScheme.primary
                        },
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        text = if (bridge.isVoiceCancelHint) "松开手指，取消发送" else "松开发送，上滑取消",
                        fontSize = 15.sp,
                        fontWeight = if (bridge.isVoiceCancelHint) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (bridge.isVoiceCancelHint) {
                            MiuixTheme.colorScheme.error
                        } else {
                            MiuixTheme.colorScheme.onSurface
                        }
                    )
                }
            }
        }
    }
}

/**
 * 与 MiuixTopBarCircleButton 完全同款的 Painter 版本圆形顶栏按钮（用于设置齿轮等矢量资源图标），
 * 上滑模糊时自动平滑过渡为实心圆按钮，自定义壁纸模式下自动呈现实时毛玻璃。
 */
@Composable
private fun MiuixTopBarPainterCircleButton(
    painter: Painter,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
    val progress = currentTopBarBlurProgress()
    val isDark = currentTopBarIsDark() || ThemeConfig.isMiuixEffectiveDark(context)
    val interactionSource = remember { MutableInteractionSource() }

    val inner: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .size(MiuixTopBarActionSize)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = {
                        HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
                        onClick()
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painter,
                contentDescription = contentDescription,
                tint = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.size(MiuixTopBarActionIconSize)
            )
        }
    }

    if (isCustomBg) {
        Box(
            modifier = modifier
                .size(MiuixTopBarActionSize)
                .miuixLiveGlass(isCircle = true)
                .clip(CircleShape),
            contentAlignment = Alignment.Center
        ) {
            inner()
        }
        return
    }

    val pillBgColor = MiuixTheme.colorScheme.surfaceContainer.copy(
        alpha = (if (isDark) 0.94f else 0.96f) * progress
    )
    val pillBorderColor = MiuixTheme.colorScheme.outline.copy(
        alpha = (if (isDark) 0.35f else 0.28f) * progress
    )
    Box(
        modifier = modifier
            .size(MiuixTopBarActionSize)
            .shadow(
                elevation = (4f * progress).dp,
                shape = CircleShape,
                ambientColor = Color.Black.copy(alpha = 0.14f * progress),
                spotColor = Color.Black.copy(alpha = 0.16f * progress)
            )
            .clip(CircleShape)
            .background(pillBgColor)
            .border(0.6.dp, pillBorderColor, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        inner()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AiAssistantMessageBubble(
    message: AiChatMessageEntry,
    isCustomBg: Boolean,
    isThinking: Boolean = false
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val parsed = remember(message.content) { AiChatChartParser.parse(message.content) }
    val colors = MiuixTheme.colorScheme
    val bubbleShape = RoundedCornerShape(
        topStart = 6.dp,
        topEnd = 18.dp,
        bottomEnd = 18.dp,
        bottomStart = 18.dp
    )
    var showCopyActions by remember(message.id) { mutableStateOf(false) }

    val shimmerProgress = if (isThinking) {
        val transition = rememberInfiniteTransition(label = "aiThinkingShimmer")
        transition.animateFloat(
            initialValue = -0.4f,
            targetValue = 1.4f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "shimmerOffset"
        ).value
    } else {
        0f
    }

    val pulseAlpha = if (isThinking) {
        val transition = rememberInfiniteTransition(label = "aiThinkingPulse")
        transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulseAlpha"
        ).value
    } else {
        1f
    }

    val rawDisplayText = parsed.displayText.ifEmpty { message.content }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (parsed.displayText.isNotEmpty() || parsed.charts.isEmpty()) {
            Box(
                modifier = Modifier
                    .widthIn(max = 324.dp)
                    .clip(bubbleShape)
                    .then(
                        if (isCustomBg) {
                            Modifier.miuixLiveGlass(cornerRadius = 18.dp)
                        } else {
                            Modifier.background(colors.surfaceContainer)
                        }
                    )
                    .then(
                        if (isThinking) {
                            Modifier.drawWithContent {
                                drawContent()
                                val w = size.width.coerceAtLeast(1f)
                                val h = size.height.coerceAtLeast(1f)
                                val startX = w * shimmerProgress
                                val sweepBrush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        colors.primary.copy(alpha = 0.14f),
                                        colors.primary.copy(alpha = 0.24f),
                                        colors.primary.copy(alpha = 0.14f),
                                        Color.Transparent
                                    ),
                                    start = Offset(startX - w * 0.45f, 0f),
                                    end = Offset(startX + w * 0.45f, h)
                                )
                                drawRect(brush = sweepBrush)
                                val strokePx = 1.4.dp.toPx()
                                val halfStroke = strokePx * 0.5f
                                inset(halfStroke) {
                                    val exactOutline = bubbleShape.createOutline(size, layoutDirection, this)
                                    drawOutline(
                                        outline = exactOutline,
                                        brush = Brush.linearGradient(
                                            colors = listOf(
                                                colors.primary.copy(alpha = 0.16f),
                                                colors.primary.copy(alpha = 0.68f * pulseAlpha),
                                                colors.primary.copy(alpha = 0.16f)
                                            ),
                                            start = Offset(startX - w * 0.4f, 0f),
                                            end = Offset(startX + w * 0.4f, h)
                                        ),
                                        style = Stroke(width = strokePx)
                                    )
                                }
                            }
                        } else {
                            Modifier
                        }
                    )
                    .combinedClickable(
                        enabled = !isThinking && rawDisplayText.isNotBlank(),
                        onClick = { if (showCopyActions) showCopyActions = false },
                        onLongClick = {
                            HapticUtils.longPress(hostView)
                            showCopyActions = !showCopyActions
                        }
                    )
                    .padding(horizontal = 14.dp, vertical = 11.dp)
            ) {
                if (isThinking) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(colors.primary.copy(alpha = pulseAlpha))
                        )
                        Text(
                            text = rawDisplayText,
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            color = colors.onSurface
                        )
                    }
                } else {
                    MiuixMarkdownText(
                        markdown = rawDisplayText,
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                        textColor = colors.onSurface
                    )
                }
            }

            AnimatedVisibility(
                visible = showCopyActions && !isThinking,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AiBubbleActionChip(
                        label = "复制纯文本",
                        onClick = {
                            HapticUtils.tap(hostView)
                            copyTextToClipboard(context, stripMarkdownSyntax(rawDisplayText))
                            Toast.makeText(context, "已复制纯文本", Toast.LENGTH_SHORT).show()
                            showCopyActions = false
                        }
                    )
                    AiBubbleActionChip(
                        label = "复制 Markdown",
                        onClick = {
                            HapticUtils.tap(hostView)
                            copyTextToClipboard(context, rawDisplayText)
                            Toast.makeText(context, "已复制 Markdown 原文", Toast.LENGTH_SHORT).show()
                            showCopyActions = false
                        }
                    )
                }
            }
        }
        if (parsed.charts.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                parsed.charts.forEach { spec ->
                    AiChartCard(spec = spec)
                }
            }
        }
    }
}

@Composable
private fun AiBubbleActionChip(
    label: String,
    onClick: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.secondaryContainer.copy(alpha = 0.75f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = colors.primary
        )
    }
}

private fun copyTextToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("ai_reply", text))
}

private fun stripMarkdownSyntax(md: String): String {
    return md
        .replace(Regex("^#{1,6}\\s+", RegexOption.MULTILINE), "")
        .replace(Regex("```[A-Za-z0-9_+\\-#.]*\\s*"), "")
        .replace("```", "")
        .replace(Regex("\\*\\*\\*(.+?)\\*\\*\\*"), "$1")
        .replace(Regex("\\*\\*(.+?)\\*\\*"), "$1")
        .replace(Regex("__(.+?)__"), "$1")
        .replace(Regex("~~(.+?)~~"), "$1")
        .replace(Regex("`([^`]+)`"), "$1")
        .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
        .replace(Regex("^>\\s?", RegexOption.MULTILINE), "")
        .trim()
}

@Composable
private fun AiMineMessageBubble(
    message: AiChatMessageEntry,
    isCustomBg: Boolean,
    isDark: Boolean,
    isRefreshing: Boolean,
    onRetry: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    val bubbleShape = RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 6.dp,
        bottomEnd = 18.dp,
        bottomStart = 18.dp
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 296.dp)
                .clip(bubbleShape)
                .then(
                    if (isCustomBg) {
                        Modifier.miuixLiveGlass(
                            cornerRadius = 18.dp,
                            tintBaseColor = colors.primary,
                            tintAlpha = 196,
                            borderColor = Color.White.copy(alpha = if (isDark) 0.28f else 0.65f)
                        )
                    } else {
                        Modifier.background(colors.primary)
                    }
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val bmp = message.imageBitmap
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = remember(bmp) { bmp.asImageBitmap() },
                    contentDescription = "已发送截图",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .widthIn(max = 220.dp)
                        .heightIn(max = 240.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            }
            if (message.content.isNotBlank()) {
                Text(
                    text = message.content,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = colors.onPrimary
                )
            }
        }

        if (message.canRetry) {
            Text(
                text = if (isRefreshing) "识别中…" else "重新识别",
                fontSize = 11.sp,
                color = if (isRefreshing) colors.onSurfaceVariantSummary.copy(alpha = 0.5f) else colors.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !isRefreshing, onClick = onRetry)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun AiPresetQuestionsCard(
    questions: List<String>,
    onSelect: (String) -> Unit
) {
    val colors = MiuixTheme.colorScheme
    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "试试这样问我",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurfaceVariantSummary
            )
            questions.forEach { q ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.secondaryContainer.copy(alpha = 0.55f))
                        .clickable { onSelect(q) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = q,
                        fontSize = 13.sp,
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "→",
                        fontSize = 13.sp,
                        color = colors.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun AiDraftsMessageBlock(
    activity: Activity,
    message: AiChatMessageEntry,
    bridge: MiuixAiChatBridge,
    callbacks: MiuixAiChatCallbacks
) {
    val hostView = LocalView.current
    val unsavedEntries = message.draftEntries.filter { !it.saved }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (message.content.isNotBlank()) {
            AiAssistantMessageBubble(
                message = message,
                isCustomBg = remember(activity) { ThemeConfig.isMiuixCustomBgActive(activity) }
            )
        }
        message.draftEntries.forEach { entry ->
            AiDraftCard(
                activity = activity,
                message = message,
                entry = entry,
                bridge = bridge,
                callbacks = callbacks
            )
        }
        if (unsavedEntries.size >= 2) {
            TextButton(
                text = "一键保存全部（${unsavedEntries.size} 笔）",
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = {
                    var savedCount = 0
                    val defaultLedgerId = LedgerManager.resolveInAppDefaultTargetLedgerId(activity, bridge.ledgers)
                    unsavedEntries.forEach { entry ->
                        val d = entry.draft
                        if (d.amount > 0.0) {
                            if (d.ledgerId <= 0L) {
                                d.ledgerId = defaultLedgerId
                            }
                            val targetLedger = bridge.ledgers.firstOrNull { it.id == d.ledgerId }
                            val isAa = targetLedger?.isAaMode == true
                            if (callbacks.onSaveDraft(entry, d, isAa)) {
                                entry.saved = true
                                entry.editing = false
                                savedCount++
                            }
                        }
                    }
                    if (savedCount > 0) {
                        HapticUtils.confirm(hostView)
                        Toast.makeText(activity, "已批量保存 $savedCount 笔账单", Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun AiDraftCard(
    activity: Activity,
    message: AiChatMessageEntry,
    entry: AiChatDraftEntry,
    bridge: MiuixAiChatBridge,
    callbacks: MiuixAiChatCallbacks
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val colors = MiuixTheme.colorScheme
    val expenseGreen = remember(context) { Color(MiuixViewStyler.resolveColor(context, R.color.expense_green)) }
    val incomeRed = remember(context) { Color(MiuixViewStyler.resolveColor(context, R.color.income_red)) }
    val timeFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA) }

    val d = entry.draft
    val appPrefs = remember(context) { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val isCurrencyEnabled = remember(appPrefs) { appPrefs.getBoolean("enable_currency", false) }
    var editType by remember(entry.id, d.type, d.isTransfer) {
        mutableIntStateOf(if (d.isTransfer) 2 else d.type)
    }
    var editAmount by remember(entry.id, d.amount) {
        mutableStateOf(String.format(Locale.US, "%.2f", d.amount))
    }
    var editCurrencySymbol by remember(entry.id, d.currencySymbol) {
        mutableStateOf(com.example.budgetapp.util.CurrencyConversionHelper.normalizeSymbol(d.currencySymbol))
    }
    var editCategory by remember(entry.id, d.category) { mutableStateOf(d.category ?: "") }
    var editSubCategory by remember(entry.id, d.subCategory) { mutableStateOf(d.subCategory ?: "") }
    var editNote by remember(entry.id, d.note) { mutableStateOf(d.note ?: "") }
    var editDate by remember(entry.id, d.date) { mutableStateOf(if (d.date > 0) d.date else System.currentTimeMillis()) }
    var editAssetId by remember(entry.id, d.assetId) { mutableStateOf(d.assetId) }
    var editFromAssetId by remember(entry.id, d.fromAssetId) { mutableStateOf(d.fromAssetId) }
    var editToAssetId by remember(entry.id, d.toAssetId) { mutableStateOf(d.toAssetId) }
    var editLedgerId by remember(entry.id, d.ledgerId) {
        mutableStateOf(
            if (d.ledgerId > 0) d.ledgerId else LedgerManager.resolveInAppDefaultTargetLedgerId(context, bridge.ledgers)
        )
    }

    val selectedAssetObj = remember(editAssetId, entry.assets) {
        entry.assets.firstOrNull { it.id == editAssetId && it.id > 0 }
    }
    val effectiveTxSym = com.example.budgetapp.util.CurrencyConversionHelper.normalizeSymbol(editCurrencySymbol)
    val effectiveAssetSym = com.example.budgetapp.util.CurrencyConversionHelper.normalizeSymbol(selectedAssetObj?.currencySymbol)
    val isSelectedAaLedger = remember(editLedgerId, bridge.ledgers) {
        bridge.ledgers.firstOrNull { it.id == editLedgerId }?.isAaMode == true
    }
    val isCrossCurrency = editType != 2 && !isSelectedAaLedger && selectedAssetObj != null &&
        com.example.budgetapp.util.CurrencyConversionHelper.isDifferentCurrency(effectiveTxSym, effectiveAssetSym)
    val parsedDraftAmount = remember(editAmount, d.amount) {
        editAmount.trim().toDoubleOrNull()?.takeIf { it > 0.0 } ?: d.amount.takeIf { it > 0.0 }
    }
    val conversionState = rememberCurrencyConversionState(
        context = context,
        key = entry.id,
        isCrossCurrency = isCrossCurrency,
        txSymbol = effectiveTxSym,
        assetSymbol = effectiveAssetSym,
        evaluatedAmount = parsedDraftAmount,
        initialRate = d.exchangeRate,
        initialConverted = d.assetAmount,
        onResolvedChange = { rate, conv ->
            d.exchangeRate = rate
            d.assetAmount = conv
        }
    )

    val typeLabel = when {
        d.isTransfer -> "转账"
        d.type == 1 -> "收入"
        else -> "支出"
    }
    val typeColor = when {
        d.isTransfer -> colors.primary
        d.type == 1 -> incomeRed
        else -> expenseGreen
    }
    val assetName = remember(d.assetId, d.fromAssetId, d.toAssetId, d.isTransfer, entry.assets) {
        if (d.isTransfer) {
            val from = entry.assets.firstOrNull { it.id == d.fromAssetId }?.name ?: "未选"
            val to = entry.assets.firstOrNull { it.id == d.toAssetId }?.name ?: "未选"
            "$from → $to"
        } else {
            entry.assets.firstOrNull { it.id == d.assetId }?.name ?: ""
        }
    }

    fun buildUpdatedDraft(): TransactionDraft? {
        val parsedAmount = editAmount.trim().toDoubleOrNull() ?: return null
        if (parsedAmount <= 0.0) return null
        val copy = TransactionDraft()
        copy.isTransfer = editType == 2
        copy.type = if (editType == 2) 2 else editType
        copy.amount = parsedAmount
        copy.category = if (editType == 2) "资产互转" else editCategory.ifBlank { if (editType == 1) "其他" else "餐饮" }
        copy.subCategory = if (editType == 2) "" else editSubCategory
        copy.note = editNote.trim()
        copy.date = editDate
        copy.assetId = if (editType == 2) 0 else editAssetId
        copy.fromAssetId = if (editType == 2) editFromAssetId else 0
        copy.toAssetId = if (editType == 2) editToAssetId else 0
        copy.ledgerId = editLedgerId
        copy.currencySymbol = effectiveTxSym
        if (isCrossCurrency && copy.assetId > 0) {
            copy.assetAmount = conversionState.resolveAssetAmount(parsedAmount)
            copy.exchangeRate = conversionState.resolveExchangeRate(parsedAmount)
        } else {
            copy.exchangeRate = 0.0
            copy.assetAmount = 0.0
        }
        copy.discount = d.discount
        copy.transferFee = d.transferFee
        copy.photoPath = d.photoPath
        return copy
    }

    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 顶部摘要行：类型 + 分类 + 金额
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = typeLabel,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = typeColor,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(typeColor.copy(alpha = 0.14f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                val catTitle = buildString {
                    append(if (d.isTransfer) "资产互转" else d.category.orEmpty().ifBlank { "未分类" })
                    if (!d.isTransfer && !d.subCategory.isNullOrBlank()) {
                        append(" · ")
                        append(d.subCategory)
                    }
                }
                Text(
                    text = catTitle,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                val prefix = when {
                    d.isTransfer -> ""
                    d.type == 1 -> "+"
                    else -> "-"
                }
                val sym = effectiveTxSym
                val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                        else String.format(Locale.CHINA, "%s%s%.2f", prefix, sym, d.amount),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = typeColor
                    )
                    if (isCrossCurrency && !isMasked && conversionState.convertedText.isNotEmpty()) {
                        Text(
                            text = "≈ $effectiveAssetSym${conversionState.convertedText}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.primary
                        )
                    }
                }
            }

            // 次要元数据行：备注 / 资产 / 时间
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (!d.note.isNullOrBlank()) {
                    Text(
                        text = d.note,
                        fontSize = 13.sp,
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = timeFmt.format(Date(if (d.date > 0) d.date else System.currentTimeMillis())),
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariantSummary
                    )
                    if (assetName.isNotEmpty()) {
                        Text(
                            text = assetName,
                            fontSize = 12.sp,
                            color = colors.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // 内联编辑区
            AnimatedVisibility(
                visible = entry.editing && !entry.saved,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = colors.dividerLine)

                    // 类型选择
                    MiuixSlidingTabRow(
                        tabs = listOf("支出", "收入", "转账"),
                        selectedTabIndex = editType.coerceIn(0, 2),
                        onTabSelected = { idx ->
                            editType = idx
                            if (idx != 2) {
                                val cats = if (idx == 1) {
                                    CategoryManager.getIncomeCategories(context)
                                } else {
                                    CategoryManager.getExpenseCategories(context)
                                }
                                if (editCategory !in cats && cats.isNotEmpty()) {
                                    editCategory = cats.first()
                                    editSubCategory = ""
                                }
                            }
                        }
                    )

                    // 金额与备注
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextField(
                            value = editAmount,
                            onValueChange = { editAmount = it },
                            label = "金额",
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        TextField(
                            value = editNote,
                            onValueChange = { editNote = it },
                            label = "备注",
                            singleLine = true,
                            modifier = Modifier.weight(1.4f)
                        )
                    }

                    // 支付币种选择（开启多币种或已识别外币时显示）
                    if ((isCurrencyEnabled || isCrossCurrency) && editType != 2) {
                        val commonCurrencies = remember {
                            listOf("¥", "$", "HK$", "€", "£", "JP¥", "NT$", "₩", "S$", "A$", "C$", "฿", "CHF", "RM")
                        }
                        DraftChipSelectorRow(
                            label = "支付币种",
                            items = if (effectiveTxSym in commonCurrencies) commonCurrencies else listOf(effectiveTxSym) + commonCurrencies,
                            selected = effectiveTxSym,
                            onSelect = {
                                editCurrencySymbol = it
                                d.currencySymbol = it
                            }
                        )
                    }

                    // 分类选择（非转账）
                    if (editType != 2) {
                        val cats = remember(editType) {
                            if (editType == 1) CategoryManager.getIncomeCategories(context)
                            else CategoryManager.getExpenseCategories(context)
                        }
                        DraftChipSelectorRow(
                            label = "分类",
                            items = cats,
                            selected = editCategory,
                            onSelect = {
                                editCategory = it
                                editSubCategory = ""
                            }
                        )
                        val subs = remember(editCategory) {
                            if (CategoryManager.isSubCategoryEnabled(context) && editCategory.isNotEmpty()) {
                                CategoryManager.getSubCategories(context, editCategory)
                            } else emptyList()
                        }
                        if (subs.isNotEmpty()) {
                            DraftChipSelectorRow(
                                label = "二级分类",
                                items = listOf("无") + subs,
                                selected = editSubCategory.ifEmpty { "无" },
                                onSelect = { editSubCategory = if (it == "无") "" else it }
                            )
                        }
                    }

                    // 资产账户选择
                    if (entry.assets.isNotEmpty()) {
                        if (editType == 2) {
                            DraftAssetSelectorRow(
                                label = "转出账户",
                                assets = entry.assets,
                                selectedId = editFromAssetId,
                                onSelect = { editFromAssetId = it }
                            )
                            DraftAssetSelectorRow(
                                label = "转入账户",
                                assets = entry.assets,
                                selectedId = editToAssetId,
                                onSelect = { editToAssetId = it }
                            )
                        } else {
                            DraftAssetSelectorRow(
                                label = "资产账户",
                                assets = entry.assets,
                                selectedId = editAssetId,
                                onSelect = { editAssetId = it }
                            )
                        }
                    }

                    // 跨币种换算实时预览与手动调整（复用公共 MiuixCurrencyConversionPanel）
                    if (isCrossCurrency) {
                        MiuixCurrencyConversionPanel(
                            context = context,
                            state = conversionState,
                            txSymbol = effectiveTxSym,
                            assetSymbol = effectiveAssetSym,
                            evaluatedAmount = parsedDraftAmount,
                            actionLabel = if (editType == 1) "账户实际入账" else "账户实际扣款",
                            isDark = androidx.compose.foundation.isSystemInDarkTheme(),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.secondaryContainer.copy(alpha = 0.45f))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            onManualChange = { rate, conv ->
                                d.exchangeRate = rate
                                d.assetAmount = conv
                            }
                        )
                    }

                    // 多账本选择（开启多账本且非转账时）
                    if (bridge.multiLedgerEnabled && editType != 2 && bridge.ledgers.isNotEmpty()) {
                        DraftLedgerSelectorRow(
                            ledgers = bridge.ledgers,
                            selectedId = editLedgerId,
                            onSelect = { editLedgerId = it }
                        )
                    }

                    // 日期时间选择
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.secondaryContainer.copy(alpha = 0.55f))
                            .clickable {
                                val cal = java.util.Calendar.getInstance().apply { timeInMillis = editDate }
                                MiuixDatePickerHelper.showDatePicker(
                                    activity,
                                    cal.get(java.util.Calendar.YEAR),
                                    cal.get(java.util.Calendar.MONTH) + 1,
                                    cal.get(java.util.Calendar.DAY_OF_MONTH)
                                ) { y, m, day ->
                                    cal.set(y, m - 1, day)
                                    editDate = cal.timeInMillis
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "记账时间", fontSize = 13.sp, color = colors.onSurfaceVariantSummary)
                        Text(
                            text = timeFmt.format(Date(editDate)),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface
                        )
                    }
                }
            }

            // 底部操作按钮行
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (entry.saved) {
                    Text(
                        text = "✓ 已入账",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = expenseGreen
                    )
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.secondaryContainer.copy(alpha = 0.7f))
                                .clickable {
                                    HapticUtils.tap(hostView)
                                    callbacks.onRemoveDraft(message, entry)
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(text = "忽略", fontSize = 13.sp, color = colors.onSurfaceVariantSummary)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.secondaryContainer.copy(alpha = 0.7f))
                                .clickable {
                                    HapticUtils.tap(hostView)
                                    entry.editing = !entry.editing
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = MiuixIcons.Regular.Edit,
                                    contentDescription = null,
                                    tint = colors.onSurface,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (entry.editing) "收起" else "修改",
                                    fontSize = 13.sp,
                                    color = colors.onSurface
                                )
                            }
                        }
                        TextButton(
                            text = "入账",
                            onClick = {
                                HapticUtils.tap(hostView)
                                val updated = buildUpdatedDraft()
                                if (updated != null) {
                                    val isAa = bridge.ledgers.firstOrNull { it.id == updated.ledgerId }?.isAaMode == true
                                    if (callbacks.onSaveDraft(entry, updated, isAa)) {
                                        entry.draft = updated
                                        entry.saved = true
                                        entry.editing = false
                                    }
                                }
                            },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            minHeight = 34.dp,
                            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DraftChipSelectorRow(
    label: String,
    items: List<String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    val colors = MiuixTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = label, fontSize = 12.sp, color = colors.onSurfaceVariantSummary)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items.forEach { item ->
                val isSel = item == selected
                Text(
                    text = item,
                    fontSize = 12.sp,
                    fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isSel) colors.onPrimary else colors.onSurface,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSel) colors.primary else colors.secondaryContainer.copy(alpha = 0.65f))
                        .clickable { onSelect(item) }
                        .padding(horizontal = 11.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun DraftAssetSelectorRow(
    label: String,
    assets: List<AssetAccount>,
    selectedId: Int,
    onSelect: (Int) -> Unit
) {
    val colors = MiuixTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = label, fontSize = 12.sp, color = colors.onSurfaceVariantSummary)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            assets.forEach { acc ->
                val isSel = acc.id == selectedId
                Text(
                    text = acc.name,
                    fontSize = 12.sp,
                    fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isSel) colors.onPrimary else colors.onSurface,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSel) colors.primary else colors.secondaryContainer.copy(alpha = 0.65f))
                        .clickable { onSelect(acc.id) }
                        .padding(horizontal = 11.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun DraftLedgerSelectorRow(
    ledgers: List<LedgerEntity>,
    selectedId: Long,
    onSelect: (Long) -> Unit
) {
    val colors = MiuixTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = "归属账本", fontSize = 12.sp, color = colors.onSurfaceVariantSummary)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ledgers.forEach { ledger ->
                val isSel = ledger.id == selectedId
                val title = if (ledger.isAaMode) "${ledger.name} · AA" else ledger.name
                Text(
                    text = title,
                    fontSize = 12.sp,
                    fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isSel) colors.onPrimary else colors.onSurface,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSel) colors.primary else colors.secondaryContainer.copy(alpha = 0.65f))
                        .clickable { onSelect(ledger.id) }
                        .padding(horizontal = 11.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun AiBottomInputBar(
    text: String,
    onTextChange: (String) -> Unit,
    isCustomBg: Boolean,
    isDark: Boolean,
    onSend: () -> Unit,
    onPickImage: () -> Unit,
    onVoiceStart: () -> Unit,
    onVoiceCancelStateChanged: (Boolean) -> Unit,
    onVoiceEnd: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MiuixTheme.colorScheme
    val barShape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
    val actionBg = colors.onSurface.copy(alpha = if (isDark) 0.10f else 0.06f)
    val cancelThresholdPx = with(LocalDensity.current) { 72.dp.toPx() }

    Box(
        modifier = modifier
            .imePadding()
            .clip(barShape)
            .then(
                if (isCustomBg) {
                    Modifier.miuixLiveGlass(cornerRadius = 22.dp)
                } else {
                    Modifier
                        .shadow(elevation = 8.dp, shape = barShape)
                        .background(colors.surfaceContainer)
                }
            )
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 按住语音按钮（支持上滑取消）
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(actionBg)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val startY = down.position.y
                            var isCancel = false
                            onVoiceStart()
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    onVoiceEnd(isCancel)
                                    break
                                }
                                val nowCancel = (startY - change.position.y) > cancelThresholdPx
                                if (nowCancel != isCancel) {
                                    isCancel = nowCancel
                                    onVoiceCancelStateChanged(nowCancel)
                                }
                                change.consume()
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_miuix_mic),
                    contentDescription = "语音记账",
                    tint = colors.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }

            // 截图识账按钮
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(actionBg)
                    .clickable(onClick = onPickImage),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_miuix_image),
                    contentDescription = "截图记账",
                    tint = colors.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }

            // 圆角输入框
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.secondaryContainer.copy(alpha = if (isCustomBg) 0.60f else 0.90f))
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (text.isEmpty()) {
                    Text(
                        text = "输入账单描述、语音或发截图...",
                        fontSize = 14.sp,
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = text,
                    onValueChange = onTextChange,
                    textStyle = TextStyle(
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = colors.onSurface
                    ),
                    cursorBrush = SolidColor(colors.primary),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onSend() }),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 发送按钮
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colors.primary)
                    .clickable(onClick = onSend),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_miuix_send),
                    contentDescription = "发送",
                    tint = colors.onPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
