package com.example.budgetapp.miuix

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.aa.AaCrypto
import com.example.budgetapp.aa.AaSyncConfig
import com.example.budgetapp.aa.AaSyncEngine
import com.example.budgetapp.database.LedgerEntity
import com.example.budgetapp.util.HapticUtils
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 自定义 AA 同步服务器配置弹窗（原生 Miuix WindowDialog，仅保存本机）
 */
@Composable
fun AaServerConfigDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    onSaved: () -> Unit = {}
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    var serverUrl by remember { mutableStateOf(AaSyncConfig.getServerUrl(context)) }
    var passcode by remember { mutableStateOf(AaSyncConfig.getCreatePasscode(context)) }

    LaunchedEffect(show) {
        if (show) {
            serverUrl = AaSyncConfig.getServerUrl(context)
            passcode = AaSyncConfig.getCreatePasscode(context)
        }
    }

    WindowDialog(
        show = show,
        title = "AA 同步服务器设置",
        summary = "填写部署的 Cloudflare Worker 自定义域名（密钥与域名仅保存在本机）。",
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TextField(
                value = serverUrl,
                onValueChange = { serverUrl = it.replace("\n", "").trim() },
                label = "同步服务器地址（https://...）",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            TextField(
                value = passcode,
                onValueChange = { passcode = it.replace("\n", "") },
                label = "建房口令（选填，仅房主建房需要）",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "保存",
                    onClick = {
                        val normalized = AaSyncConfig.normalizeBaseUrl(serverUrl)
                        AaSyncConfig.setServerUrl(context, normalized)
                        AaSyncConfig.setCreatePasscode(context, passcode)
                        HapticUtils.confirm(hostView)
                        Toast.makeText(
                            context,
                            if (normalized.isEmpty()) "已清空同步服务器地址" else "同步服务器配置已保存",
                            Toast.LENGTH_SHORT
                        ).show()
                        onSaved()
                        onDismiss()
                    },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * 扫码 / 口令加入 AA 房间弹窗（原生 Miuix WindowDialog）
 */
@Composable
fun AaJoinRoomDialog(
    show: Boolean,
    initialLink: String = "",
    onDismiss: () -> Unit,
    onOpenServerConfig: () -> Unit,
    onJoined: (Long) -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    var linkText by remember { mutableStateOf(initialLink) }
    var nickname by remember { mutableStateOf("") }
    var joining by remember { mutableStateOf(false) }

    LaunchedEffect(show, initialLink) {
        if (show && initialLink.isNotBlank()) {
            linkText = initialLink
        }
    }

    val parsedInvite = remember(linkText) { AaCrypto.parseInviteLink(linkText) }

    val qrImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val bmp = BitmapFactory.decodeStream(stream)
                    val decoded = if (bmp != null) AaCrypto.decodeQrFromBitmap(bmp) else null
                    if (!decoded.isNullOrBlank()) {
                        linkText = decoded
                        Toast.makeText(context, "已识别邀请二维码", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "未在图片中识别到有效二维码", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Throwable) {
                Toast.makeText(context, "读取二维码失败：${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    WindowDialog(
        show = show,
        title = "加入多人 AA 账本",
        summary = "粘贴好友发来的邀请链接或从相册识码，端到端密钥仅在本地解密。",
        onDismissRequest = { if (!joining) onDismiss() }
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        text = "粘贴剪贴板",
                        onClick = {
                            HapticUtils.tap(hostView)
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                            if (clipText.isNotBlank()) {
                                linkText = clipText.trim()
                            } else {
                                Toast.makeText(context, "剪贴板为空", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "相册识码",
                        onClick = {
                            HapticUtils.tap(hostView)
                            qrImagePicker.launch("image/*")
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                TextField(
                    value = linkText,
                    onValueChange = { linkText = it },
                    label = "邀请链接或口令（https://.../join?...）",
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                if (parsedInvite != null) {
                    Text(
                        text = "已解析房间：${parsedInvite.ledgerName}（端到端密钥有效）",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFF2E9E5B)
                    )
                } else if (linkText.isNotBlank()) {
                    Text(
                        text = "口令格式无效，请检查是否完整复制",
                        fontSize = 12.sp,
                        color = Color(0xFFE66A2C)
                    )
                }

                TextField(
                    value = nickname,
                    onValueChange = { nickname = it.replace("\n", "").take(12) },
                    label = "我在该行程中的昵称（如：小王）",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (!AaSyncConfig.isConfigured(context)) {
                    Text(
                        text = "当前尚未配置同步服务器地址，点击下方按钮填写后再加入。",
                        fontSize = 12.sp,
                        color = Color(0xFFE66A2C)
                    )
                    TextButton(
                        text = "配置同步服务器",
                        onClick = onOpenServerConfig,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = { if (!joining) onDismiss() },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = if (joining) "加入中..." else "确认加入",
                    onClick = {
                        if (joining) return@TextButton
                        if (!AaSyncConfig.isConfigured(context)) {
                            Toast.makeText(context, "请先配置同步服务器地址", Toast.LENGTH_SHORT).show()
                            onOpenServerConfig()
                            return@TextButton
                        }
                        val invite = parsedInvite
                        if (invite == null) {
                            HapticUtils.reject(hostView)
                            Toast.makeText(context, "请先输入或识别有效的邀请口令", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        val cleanNick = nickname.trim()
                        if (cleanNick.isEmpty()) {
                            HapticUtils.reject(hostView)
                            Toast.makeText(context, "请输入你在行程中的昵称", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        joining = true
                        AaSyncEngine.joinRoom(context, invite, cleanNick) { result ->
                            joining = false
                            result.onSuccess { newLedgerId ->
                                HapticUtils.confirm(hostView)
                                Toast.makeText(context, "已加入 AA 账本「${invite.ledgerName}」", Toast.LENGTH_SHORT).show()
                                onJoined(newLedgerId)
                            }.onFailure { err ->
                                HapticUtils.reject(hostView)
                                Toast.makeText(context, "加入失败：${err.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * AA 行程页内的「多人同步」状态与二维码分享底部面板（原生 Miuix WindowBottomSheet）
 */
@Composable
fun AaRoomSyncDialog(
    show: Boolean,
    ledger: LedgerEntity?,
    wsState: AaSyncEngine.WsState,
    pendingCount: Int,
    onDismiss: () -> Unit,
    onOpenServerConfig: () -> Unit,
    onSyncCompleted: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val isSynced = AaSyncEngine.isLedgerSynced(ledger)
    var busy by remember { mutableStateOf(false) }

    val serverBaseUrl = remember(context, show) { AaSyncConfig.getServerUrl(context) }
    val inviteLink = remember(ledger?.roomId, ledger?.roomToken, ledger?.roomSecret, ledger?.name, serverBaseUrl) {
        if (ledger != null && isSynced) {
            AaCrypto.buildInviteLink(
                ledger.roomId!!,
                ledger.roomToken!!,
                ledger.roomSecret!!,
                ledger.name,
                serverBaseUrl
            )
        } else {
            ""
        }
    }
    val qrBitmap = remember(inviteLink) {
        if (inviteLink.isNotEmpty()) AaCrypto.generateQrBitmap(inviteLink, 520) else null
    }

    WindowBottomSheet(
        show = show && ledger != null,
        title = if (isSynced) "多人同步 · 已开启" else "开启多人同步",
        allowDismiss = !busy,
        onDismissRequest = { if (!busy) onDismiss() },
        endAction = {
            Text(
                text = "服务器",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        HapticUtils.tap(hostView)
                        onOpenServerConfig()
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    ) {
        val target = ledger ?: return@WindowBottomSheet
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 540.dp)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!isSynced) {
                Text(
                    text = "开启后将为「${target.name}」创建独立加密房间：\n• 免注册、免登录，朋友微信扫码可直接看账单，App 粘贴口令共同记账\n• 端到端 AES-256-GCM 加密，密钥仅随二维码传递，云端只存密文\n• 弱网本地优先记账，联网自动增量同步；90 天无活动云端自动回收",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    lineHeight = 19.sp,
                    modifier = Modifier.fillMaxWidth()
                )

                if (!AaSyncConfig.isConfigured(context)) {
                    Text(
                        text = "请先点击右上角「服务器」配置同步服务器域名。",
                        fontSize = 12.sp,
                        color = Color(0xFFE66A2C),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                TextButton(
                    text = if (busy) "正在创建加密房间..." else "开启多人同步并生成二维码",
                    onClick = {
                        if (busy) return@TextButton
                        if (!AaSyncConfig.isConfigured(context)) {
                            onOpenServerConfig()
                            return@TextButton
                        }
                        busy = true
                        AaSyncEngine.enableSyncForLedger(context, target.id) { result ->
                            busy = false
                            result.onSuccess {
                                HapticUtils.confirm(hostView)
                                Toast.makeText(context, "已开启多人同步", Toast.LENGTH_SHORT).show()
                                onSyncCompleted()
                            }.onFailure { err ->
                                HapticUtils.reject(hostView)
                                Toast.makeText(context, "开启失败：${err.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                val wsText = when (wsState) {
                    AaSyncEngine.WsState.CONNECTED -> "实时通道已连接"
                    AaSyncEngine.WsState.CONNECTING -> "正在连接实时通道..."
                    AaSyncEngine.WsState.DISCONNECTED -> "离线 / 待重连"
                }
                val wsColor = when (wsState) {
                    AaSyncEngine.WsState.CONNECTED -> Color(0xFF2E9E5B)
                    AaSyncEngine.WsState.CONNECTING -> MiuixTheme.colorScheme.primary
                    AaSyncEngine.WsState.DISCONNECTED -> Color(0xFFE66A2C)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .miuixDialogItemGlass(
                            cornerRadius = 12.dp,
                            fallbackBg = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = wsText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = wsColor
                    )
                    Text(
                        text = "Seq #${target.lastSyncSeq} · 待同步 $pendingCount",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }

                if (qrBitmap != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White)
                            .padding(14.dp)
                    ) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "AA 邀请二维码",
                            modifier = Modifier.size(204.dp)
                        )
                    }
                }

                Text(
                    text = inviteLink,
                    fontSize = 11.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .miuixDialogItemGlass(
                            cornerRadius = 10.dp,
                            fallbackBg = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "复制邀请口令",
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val shareText = "邀请你加入 AA 账本「${target.name}」：\n• 微信/浏览器直接打开即可实时查看账单与应付金额\n• 已安装 App 可复制整段到「多账本 -> 加入 AA」共同记账\n$inviteLink"
                            cm?.setPrimaryClip(ClipData.newPlainText("AA邀请口令", shareText))
                            HapticUtils.confirm(hostView)
                            Toast.makeText(context, "已复制邀请口令", Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = if (busy) "同步中..." else "立即同步",
                        onClick = {
                            if (busy) return@TextButton
                            busy = true
                            AaSyncEngine.syncNow(context, target.id) { res ->
                                busy = false
                                res.onSuccess { stats ->
                                    HapticUtils.confirm(hostView)
                                    Toast.makeText(
                                        context,
                                        "同步完成：上传 ${stats.pushedCount} 条，拉取 ${stats.pulledCount} 条",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    onSyncCompleted()
                                }.onFailure { err ->
                                    HapticUtils.reject(hostView)
                                    Toast.makeText(context, "同步失败：${err.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}
