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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.mutableIntStateOf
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
 * 支持「认领房间已有成员视角」或「新建我的昵称」两种加入方式。
 */
@OptIn(ExperimentalLayoutApi::class)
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

    // 身份模式：true = 认领已有成员视角，false = 新建昵称
    var useExistingMember by remember { mutableStateOf(false) }
    var remoteMembers by remember { mutableStateOf<List<AaSyncEngine.RemoteMemberPreview>>(emptyList()) }
    var loadingMembers by remember { mutableStateOf(false) }
    var membersLoadError by remember { mutableStateOf<String?>(null) }
    var selectedMemberId by remember { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(show, initialLink) {
        if (show) {
            if (initialLink.isNotBlank()) {
                linkText = initialLink
            }
        } else {
            joining = false
        }
    }

    val parsedInvite = remember(linkText) { AaCrypto.parseInviteLink(linkText) }
    val serverConfigured = AaSyncConfig.isConfigured(context)

    // 链接解析成功后自动只读预拉取房间已有成员列表
    LaunchedEffect(show, parsedInvite?.roomId, parsedInvite?.roomToken, parsedInvite?.roomSecret, serverConfigured, reloadNonce) {
        if (!show || parsedInvite == null || !serverConfigured) {
            remoteMembers = emptyList()
            selectedMemberId = null
            loadingMembers = false
            membersLoadError = null
            return@LaunchedEffect
        }
        loadingMembers = true
        membersLoadError = null
        AaSyncEngine.previewRoomMembers(context, parsedInvite) { res ->
            loadingMembers = false
            res.onSuccess { list ->
                remoteMembers = list
                membersLoadError = null
                if (selectedMemberId != null && list.none { it.memberId == selectedMemberId }) {
                    selectedMemberId = null
                }
                if (list.isNotEmpty() && selectedMemberId == null) {
                    selectedMemberId = list.first().memberId
                }
            }.onFailure { err ->
                remoteMembers = emptyList()
                membersLoadError = err.message ?: "获取成员列表失败"
            }
        }
    }

    val duplicateExistingMember = remember(nickname, remoteMembers, useExistingMember) {
        val clean = nickname.trim()
        if (!useExistingMember && clean.isNotEmpty()) {
            remoteMembers.firstOrNull { it.nickname.equals(clean, ignoreCase = true) }
        } else {
            null
        }
    }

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
        summary = "粘贴好友发来的邀请链接或从相册识码，可认领已有成员视角或新建昵称加入。",
        onDismissRequest = { if (!joining) onDismiss() }
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 400.dp)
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

                    // 二选一身份绑定方式：认领已有成员视角 / 新建我的昵称
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .miuixDialogItemGlass(
                                    cornerRadius = 11.dp,
                                    fallbackBg = if (!useExistingMember) {
                                        MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    } else {
                                        MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
                                    },
                                    highlighted = !useExistingMember
                                )
                                .clickable {
                                    HapticUtils.tap(hostView)
                                    useExistingMember = false
                                }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "新建我的昵称",
                                fontSize = 13.sp,
                                fontWeight = if (!useExistingMember) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (!useExistingMember) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .miuixDialogItemGlass(
                                    cornerRadius = 11.dp,
                                    fallbackBg = if (useExistingMember) {
                                        MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    } else {
                                        MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
                                    },
                                    highlighted = useExistingMember
                                )
                                .clickable {
                                    HapticUtils.tap(hostView)
                                    useExistingMember = true
                                    if (remoteMembers.isEmpty() && !loadingMembers && serverConfigured) {
                                        reloadNonce++
                                    }
                                }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (remoteMembers.isNotEmpty()) "选择已有成员 (${remoteMembers.size})" else "选择已有成员",
                                fontSize = 13.sp,
                                fontWeight = if (useExistingMember) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (useExistingMember) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface
                            )
                        }
                    }

                    if (useExistingMember) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .miuixDialogItemGlass(
                                    cornerRadius = 12.dp,
                                    fallbackBg = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                )
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (loadingMembers) {
                                Text(
                                    text = "正在拉取并本地解密房间成员列表...",
                                    fontSize = 12.5.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            } else if (membersLoadError != null) {
                                Text(
                                    text = "拉取成员失败：$membersLoadError",
                                    fontSize = 12.sp,
                                    color = Color(0xFFE66A2C)
                                )
                                TextButton(
                                    text = "重试拉取成员",
                                    onClick = { reloadNonce++ },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else if (remoteMembers.isEmpty()) {
                                Text(
                                    text = "房间内暂无可认领的成员，请切换为「新建我的昵称」加入。",
                                    fontSize = 12.5.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            } else {
                                Text(
                                    text = "点击选择你在该房间中已有的身份（适合误删本地账本或换机重进，不产生重复成员）：",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    lineHeight = 16.sp
                                )
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    remoteMembers.forEach { m ->
                                        val selected = m.memberId == selectedMemberId
                                        Box(
                                            modifier = Modifier
                                                .miuixDialogItemGlass(
                                                    cornerRadius = 10.dp,
                                                    fallbackBg = if (selected) {
                                                        MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                                                    } else {
                                                        MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                                    },
                                                    highlighted = selected
                                                )
                                                .clickable {
                                                    HapticUtils.tap(hostView)
                                                    selectedMemberId = m.memberId
                                                }
                                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                        ) {
                                            Text(
                                                text = m.nickname,
                                                fontSize = 13.sp,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        TextField(
                            value = nickname,
                            onValueChange = { nickname = it.replace("\n", "").take(12) },
                            label = "我在该行程中的昵称（如：小王）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (duplicateExistingMember != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .miuixDialogItemGlass(
                                        cornerRadius = 10.dp,
                                        fallbackBg = Color(0xFFE66A2C).copy(alpha = 0.12f)
                                    )
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "房间内已有「${duplicateExistingMember.nickname}」，避免重名建议直接认领",
                                    fontSize = 11.5.sp,
                                    color = Color(0xFFE66A2C),
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "去认领",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable {
                                            HapticUtils.tap(hostView)
                                            selectedMemberId = duplicateExistingMember.memberId
                                            useExistingMember = true
                                        }
                                        .padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                } else {
                    if (linkText.isNotBlank()) {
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
                }

                if (!serverConfigured) {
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
                        val claimId = if (useExistingMember) selectedMemberId else null
                        val cleanNick = if (useExistingMember) {
                            remoteMembers.firstOrNull { it.memberId == claimId }?.nickname.orEmpty()
                        } else {
                            nickname.trim()
                        }
                        if (useExistingMember && claimId.isNullOrBlank()) {
                            HapticUtils.reject(hostView)
                            Toast.makeText(context, "请选择一个已有成员，或切换为新建昵称", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        if (!useExistingMember && cleanNick.isEmpty()) {
                            HapticUtils.reject(hostView)
                            Toast.makeText(context, "请输入你在行程中的昵称", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        joining = true
                        AaSyncEngine.joinRoom(context, invite, cleanNick, claimId) { result ->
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
