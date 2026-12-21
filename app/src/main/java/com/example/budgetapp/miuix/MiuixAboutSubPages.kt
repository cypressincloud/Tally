package com.example.budgetapp.miuix

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.budgetapp.R
import com.example.budgetapp.util.HapticUtils
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.theme.MiuixTheme

private fun copyToClipboard(context: Context, label: String, text: String, toastMsg: String = "已复制到剪贴板") {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
}

private fun openBrowserUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: Exception) {
        Toast.makeText(context, "无法打开链接：$url", Toast.LENGTH_SHORT).show()
    }
}

/**
 * 轻量 Markdown 渲染器（支持 # 标题、**加粗**、`行内代码`、> 引用块、- / * 列表与有序列表、--- 分割线）
 */
@Composable
internal fun parseMarkdownAnnotatedString(
    markdown: String,
    accentColor: androidx.compose.ui.graphics.Color,
    mutedColor: androidx.compose.ui.graphics.Color,
    codeBgColor: androidx.compose.ui.graphics.Color
): AnnotatedString {
    return remember(markdown, accentColor, mutedColor, codeBgColor) {
        buildAnnotatedString {
            fun appendInlineTokens(raw: String) {
                var i = 0
                val n = raw.length
                while (i < n) {
                    when {
                        raw.startsWith("**", i) -> {
                            val end = raw.indexOf("**", i + 2)
                            if (end > i + 2) {
                                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = accentColor)) {
                                    appendInlineTokens(raw.substring(i + 2, end))
                                }
                                i = end + 2
                            } else {
                                append(raw[i])
                                i++
                            }
                        }
                        raw[i] == '`' -> {
                            val end = raw.indexOf('`', i + 1)
                            if (end > i + 1) {
                                withStyle(
                                    SpanStyle(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 13.sp,
                                        color = accentColor,
                                        background = codeBgColor
                                    )
                                ) {
                                    append(raw.substring(i + 1, end))
                                }
                                i = end + 1
                            } else {
                                append(raw[i])
                                i++
                            }
                        }
                        else -> {
                            append(raw[i])
                            i++
                        }
                    }
                }
            }

            val lines = markdown.replace("\r\n", "\n").split("\n")
            lines.forEachIndexed { idx, rawLine ->
                if (idx > 0) append("\n")
                val trimmedStart = rawLine.trimStart()
                val indentLevel = (rawLine.length - trimmedStart.length) / 2
                when {
                    trimmedStart == "---" || trimmedStart == "***" -> {
                        withStyle(SpanStyle(color = mutedColor)) {
                            append("────────────────────")
                        }
                    }
                    trimmedStart.startsWith("### ") -> {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = accentColor)) {
                            appendInlineTokens(trimmedStart.removePrefix("### ").trim())
                        }
                    }
                    trimmedStart.startsWith("## ") -> {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = accentColor)) {
                            appendInlineTokens(trimmedStart.removePrefix("## ").trim())
                        }
                    }
                    trimmedStart.startsWith("# ") -> {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 17.sp, color = accentColor)) {
                            appendInlineTokens(trimmedStart.removePrefix("# ").trim())
                        }
                    }
                    trimmedStart.startsWith("> ") -> {
                        withStyle(SpanStyle(color = mutedColor, fontWeight = FontWeight.Medium)) {
                            append("▎ ")
                            appendInlineTokens(trimmedStart.removePrefix("> ").trim())
                        }
                    }
                    trimmedStart.startsWith("- ") || trimmedStart.startsWith("* ") || trimmedStart.startsWith("• ") -> {
                        val content = trimmedStart.drop(2)
                        val pad = "  ".repeat(indentLevel.coerceAtLeast(0))
                        withStyle(SpanStyle(color = accentColor, fontWeight = FontWeight.SemiBold)) {
                            append("$pad• ")
                        }
                        appendInlineTokens(content)
                    }
                    else -> {
                        val dotIdx = trimmedStart.indexOf(". ")
                        val orderedPrefix = if (dotIdx in 1..3 && trimmedStart.substring(0, dotIdx).all { it.isDigit() }) {
                            trimmedStart.substring(0, dotIdx + 2)
                        } else {
                            null
                        }
                        if (orderedPrefix != null) {
                            val pad = "  ".repeat(indentLevel.coerceAtLeast(0))
                            withStyle(SpanStyle(color = accentColor, fontWeight = FontWeight.SemiBold)) {
                                append("$pad$orderedPrefix")
                            }
                            appendInlineTokens(trimmedStart.drop(orderedPrefix.length))
                        } else {
                            appendInlineTokens(rawLine)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiuixArticleCard(
    title: String,
    body: String,
    onTitleLongClick: (() -> Unit)? = null
) {
    val accent = MiuixTheme.colorScheme.primary
    val muted = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val codeBg = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    val styledBody = parseMarkdownAnnotatedString(body, accent, muted, codeBg)

    Column(modifier = Modifier.fillMaxWidth()) {
        SmallTitle(text = title)
        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
            @OptIn(ExperimentalFoundationApi::class)
            val mod = if (onTitleLongClick != null) {
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(onClick = {}, onLongClick = onTitleLongClick)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            } else {
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            }
            Text(
                text = styledBody,
                fontSize = 14.sp,
                lineHeight = 22.sp,
                color = MiuixTheme.colorScheme.onSurface,
                modifier = mod
            )
        }
    }
}

// =========================================================================
// 1. UserNoticeActivity (用户须知)
// =========================================================================

object MiuixUserNoticeEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        activity.setContent {
            MiuixUserNoticeScreen(onBack = { activity.finish() })
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MiuixUserNoticeScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val cancelPremiumEasterEgg = {
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        if (prefs.getBoolean("is_premium_activated", false)) {
            prefs.edit().putBoolean("is_premium_activated", false).apply()
            Toast.makeText(context, "已取消激活高级设置", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "高级设置未激活", Toast.LENGTH_SHORT).show()
        }
    }

    MiuixAdaptiveScaffold(title = "用户须知", onBack = onBack) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 20.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                MiuixArticleCard(
                    title = "项目简介",
                    body = """
                        **柏芸记账** 是一款坚持 **「本地优先（Local-First）」** 的 Android 原生记账应用。

                        - **核心能力**：多账本管理、AA 多人端到端加密记账、无障碍自定义规则集与本地向量模型自动记账、跨通道防重复记账与历史清理、多模态 AI 智能记账、三态手势日历与同页一镜到底当日详情、日/夜双壁纸实时毛玻璃主题、桌面交互小组件、财务体检报告、预算与储蓄目标、我的大件日均成本、信用账单/还款日提醒、待报销追踪、`#场景标签` 管理、周期记账与自动续费提醒、照片本地备份、WebDAV 自动云备份及多币种管理。
                        - **数据主权**：所有个人账单默认存储在本地，无需注册账号即可完全离线使用；`WebDAV 云备份`、`AI 记账` 及 `AA 多人同步` 均由用户自主配置并按需开启。
                    """.trimIndent(),
                    onTitleLongClick = cancelPremiumEasterEgg
                )
            }

            item {
                MiuixArticleCard(
                    title = "多账本与 AA 多人记账（含服务器配置）",
                    body = """
                        ### 一、开启与切换多账本
                        - 进入 **「设置」→ 开启「多账本」** 开关。
                        - 开启后，**长按底部导航栏「记账」图标** 即可随时切换账本或进入「多账本管理」新建 / 归档账本。
                        - 普通账本支持自定义名称、描述及是否计入虚拟 **「总账本」** 汇总；**AA 账本强制不计入个人「总账本」**，避免多人垫付流水影响个人收支统计。

                        ### 二、AA 多人记账与结算
                        - **成员与分摊**：新建或加入 AA 账本时填写个人昵称；账单支持 **均摊 / 按金额 / 按权重** 三种分摊方式，内部统一以「分」为单位整数运算并自动分配余数。
                        - **成员视角**：账单流水按当前设备认领的成员视角自动区分 **「我买单（绿色应收）」「我参与（橙红应付）」** 与「未参与」。
                        - **自动化接管**：在 AA 账本内开启 **「接管自动/静默记账」** 后，常规记账、快捷磁贴及小爱/无障碍半静默弹窗会自动预选该 AA 账本（按默认自己买单 + 全员均摊入账），记账页顶栏「跳转日期」右侧也会显示快捷进入该 AA 账本的群组按钮。
                        - **AI 批量导入与清账**：支持通过 AI 识别账单截图或文本按日批量导入，并支持一键生成最少转账次数的最优清账方案及结转个人账本。

                        ### 三、配置 AA 同步服务器（Cloudflare Workers 自托管）
                        - AA 多人同步基于免账号、端到端加密（`AES-256-GCM`）架构，服务端模板位于仓库 `aa-sync-worker` 目录，可部署至个人 **Cloudflare Workers + Durable Objects**。
                        - **客户端配置步骤**：
                          1. 进入「多账本管理」右上角（或 AA 账本「多人同步」面板右上角）点击 **「AA 同步服务器 / 服务器」**；
                          2. 填写自建 Worker 的 HTTPS 自定义域名（如 `https://your-domain.example.com`）；
                          3. 若服务端配置了 `CREATE_ROOM_PASSCODE`，房主可在此选填 **「建房口令」**（好友凭二维码或口令加入无需填写）；
                          4. 点击 **「保存」**，域名与口令仅保存在本机。
                        - **邀请与加入**：房主开启同步后可展示二维码或复制邀请口令（解密密钥仅附带在邀请链接 URL `#k=` 锚点中，不经过服务器）；好友用微信或浏览器扫码可直接只读查看账单，已安装 App 可在 **「多账本 → 加入 AA」** 中粘贴口令或从相册识码，选择认领已有成员视角或新建昵称协同记账。
                    """.trimIndent(),
                    onTitleLongClick = cancelPremiumEasterEgg
                )
            }

            item {
                MiuixArticleCard(
                    title = "功能默认情况",
                    body = """
                        - **多账本与 AA 同步**：「多账本」默认关闭，「AA 接管自动/静默记账」默认关闭
                        - **自动记账与防重复**：「开启屏幕自动记账」默认关闭，「开启资产功能」默认开启；「实时防重复记账保护」默认开启，可在「设置 → 防重复记账与清理」中按需配置或一键清理历史重复账单
                        - **无障碍规则管理**：内置微信、支付宝等默认规则集兜底，支持在「设置 → 无障碍规则管理」中可视化点选节点、自定义锚点规则与导入导出 JSON 规则集，并在「设置 → 日志」中按应用筛选查看节点快照
                        - **自动资产设置**：「开启自动资产」默认关闭
                        - **分类与标签管理**：「开启二级分类」默认关闭；`#场景标签` 可在记账备注中直接输入或进入「设置 → 标签管理设置」统一新增、重命名与管理
                        - **预算、大件与周期**：「预算管理」「周期记账」「自动续费」默认关闭；资产页支持左右滑动切换「我的资产 / 我的大件」
                        - **记账界面与显示**：「结余」默认显示；「隐藏加班」「隐藏财务体检报告」「账单备注单行显示」均默认关闭
                        - **货币单位设置**：「开启货币单位」默认关闭，默认 `"￥"`
                        - **照片备注设置**：「开启照片备份」默认关闭。纯本地存储（复制一份至指定路径），推荐新建以 `"."` 开头（如 `.柏芸记账`）的空白文件夹作为存储路径
                        - **WebDAV 云备份**：「自动同步」默认关闭。需配置服务器地址、用户名和密码（坚果云需使用应用密码）；开启后每次记账、修改资产、分类或标签都会自动备份
                        - **AI 记账配置**：「启用 AI 记账」默认关闭。需配置兼容 OpenAI 的 API 服务（如通义千问、DeepSeek 等），支持文本、截图、语音识别与分类关键字规则
                        - **主题与交互**：深浅色默认「跟随系统」，支持 Monet 动态取色、日/夜双壁纸实时毛玻璃与桌面交互小组件；「振动」默认开启；「极简模式」「生物识别锁」「演示数据」默认关闭

                        > **隐藏彩蛋**：长按「项目简介」卡片，可取消激活高级设置。
                    """.trimIndent(),
                    onTitleLongClick = cancelPremiumEasterEgg
                )
            }

            item {
                MiuixArticleCard(
                    title = "项目权限清单",
                    body = """
                        - **无障碍服务**：实现屏幕文本读取与自动记账的核心权限（结合本地离线向量模型与规则自动识别金额、商户与分类）。
                        - **悬浮窗**：用于自动记账触发时的即时确认弹窗交互及后台保活机制。
                        - **通知与前台服务 / 自启动**：用于自动记账后台进程保活、实时状态提示，以及自动续费与周期记账到期提醒。
                        - **互联网**：仅在您主动启用 WebDAV 云备份、云端 AI 记账或 AA 多人同步时使用。
                        - **相机与存储 / 相册**：用于账单拍照备注、AI 截图/拍照识账、本地备份导出，以及从相册识别 AA 邀请二维码。
                        - **麦克风录音**：仅在您主动点击 AI 语音记账或语音输入时请求，用于录制并识别账单语音。
                        - **应用列表查询**：仅用于在「记账助手设置」中列出本机应用，供您勾选需要监听的支付或消费应用，绝不上传。
                        - **生物识别**：用于开启应用启动指纹/面容锁（仅调用系统验证接口，不采集生物特征数据）。
                    """.trimIndent()
                )
            }

            item {
                MiuixArticleCard(
                    title = "自动记账与快捷记账配置",
                    body = """
                        - **无障碍保活**：可使用「无障碍管理器」或「Shizuku」锁定 **柏芸记账** 的无障碍权限（辅助软件可在下方 123 网盘链接中获取；部分系统如 ColorOS 16 可能与第三方无障碍保活工具存在兼容性差异）。
                        - **自定义规则与本地智能分类**：支持在「设置 → 无障碍规则管理」自定义指定应用与页面节点的提取规则（支持锚点定位、节点 ID、全文正则及规则集导入导出），并结合内置离线中文文本向量模型（`BAAI/bge-small-zh-v1.5` + `ONNX Runtime`）自动匹配账单分类。
                        - **防重复记账保护**：跨通道自动识别短时间内相同金额/商户的重复入账，防止无障碍、小爱与手动记账重复记录，并支持在「设置 → 防重复记账与清理」中扫描清理历史重复账单。
                        - **多入口快捷记账**：除自动弹窗外，还支持桌面交互小组件（今日可花 / 预算进度 / 收支全景 / 信用还贷）、系统控制中心 **「快捷磁贴」** 记账、澎湃小爱/支付界面半静默接管，以及系统分享面板将账单截图直接发送至 **「AI 记账助手」**。
                    """.trimIndent()
                )
            }

            item {
                MiuixArticleCard(
                    title = "无障碍原理",
                    body = """
                        **柏芸记账** 的自动记账功能依赖于无障碍权限，适用于「记账助手设置」与「自动记账设置」：

                        - **触发机制**：只要在指定的应用内的屏幕出现了设定的关键字，就会触发自动记账（弹出悬浮窗、自动输入对应的金额）。例如，在「微信」设定关键字 `"微信"`，打开对应界面时即可触发。
                        - **注意事项**：无障碍主要读取界面文本节点，不直接识别纯图片内容（图片账单可使用 AI 截图识别或系统分享识账）。
                        - **资产关联**：「自动资产设置」是对自动记账的补充；若未设定相关自动资产，将关联默认资产（长按资产可设为默认支付项）。
                    """.trimIndent()
                )
            }

            item {
                MiuixArticleCard(
                    title = "WebDAV 云备份使用方法",
                    body = """
                        WebDAV 是一种网络文件传输协议，可将备份数据同步至支持 WebDAV 的网盘服务。

                        ### 配置步骤
                        1. 进入 **「设置」→「WebDAV 云端备份」**
                        2. 填写 WebDAV 服务器地址（如坚果云提供的地址）
                        3. 填写用户名和密码（坚果云需使用应用密码）
                        4. 点击 **「保存配置」**，再点击 **「测试连接」** 验证连通性
                        5. 按需开启 **「自动同步」** 开关

                        ### 使用说明与推荐网盘
                        - **手动操作**：支持手动上传备份与手动同步恢复（恢复会覆盖本地数据）。
                        - **自动备份**：开启后，每次记账、修改资产或修改分类等操作都会自动上传至云端。
                        - **推荐网盘**：**坚果云**（国内稳定，免费版每月 1GB 上传流量）、**Teracloud**（免费 10GB 空间）、**Box.com**（免费 10GB 空间）。
                    """.trimIndent()
                )
            }

            item {
                MiuixArticleCard(
                    title = "AI 记账使用方法",
                    body = """
                        支持通过 **文本、截图/拍照、语音** 三种方式智能识别账单信息并自动填写表单，支持多组模型预设与自定义系统提示词。

                        ### 配置步骤
                        1. 进入 **「设置」→「AI 记账配置」**
                        2. 分别在「文本模型 / 视觉模型 / 音频模型」标签下填写或选择预设：
                           - **API Base URL**：如 `https://dashscope.aliyuncs.com/compatible-mode/v1` 或 `https://api.deepseek.com`
                           - **API Key**：从服务商控制台获取
                           - **文本模型（必填）**：如 `qwen-plus`、`deepseek-chat`
                           - **视觉模型（可选）**：如 `qwen-vl-plus`（支持截图与拍照识账）
                           - **音频模型（可选）**：如 `whisper-1`（支持语音识别）
                        3. 点击 **「测试连接」** 验证配置，保存并开启 **「启用 AI 记账」**

                        ### 使用说明与推荐服务商
                        - **对话记账与系统分享**：可在 AI 记账助手中输入文字、上传截图或语音；也可在账单截图页通过系统 **「分享」** 直接发送至柏芸记账。
                        - **AA 账本按日批量导入**：在 AA 账本内可使用 AI 识别多笔聊天或消费记录，按日期自动归组并附带总金额备注一键批量入账。
                        - **规则与推荐平台**：可在「AI 分类关键字规则」与「系统提示词编辑器」中微调；推荐 **通义千问**、**DeepSeek** 及 **Longcat / Kimi / 豆包 / 智谱** 等兼容 OpenAI 接口的服务商。
                    """.trimIndent()
                )
            }

            item {
                MiuixArticleCard(
                    title = "资产图标设置",
                    body = """
                        为资产账户设置个性化的 SVG 图标，让资产列表更直观。

                        ### 使用步骤
                        1. 进入 **「资产」** 页面，点击任意资产进入编辑并找到 **「设置图标」**
                        2. 点击 **「获取图标」** 跳转 iconfont 图标库，搜索并选择单色图标
                        3. 点击 **「复制 SVG 代码」**（确保包含 `<svg>` 与 `</svg>` 完整标签）
                        4. 返回应用粘贴代码，点击 **「生成预览」** 确认后点击 **「保存」**

                        - **兼容范围**：支持资产、负债、借出、理财、分期等所有账户类型，图标尺寸会自动适配为 `24dp` 并随备份一起保存。
                    """.trimIndent()
                )
            }

            item {
                MiuixArticleCard(
                    title = "隐私安全承诺",
                    body = """
                        由于自动记账与云端同步涉及敏感权限与财务数据，**柏芸记账** 承诺：

                        - **完全离线可用**：核心功能不依赖网络，无任何广告或统计追踪 SDK。
                        - **主动授权与按需联网**：联网仅在您主动启用 WebDAV 云备份、AI 记账或 AA 多人同步时触发。
                        - **本地向量推理**：无障碍屏幕读取与离线向量模型分类全程在设备本地完成，不上传屏幕内容。
                        - **端到端加密**：AA 多人同步采用 `AES-256-GCM` 加密，密钥仅随邀请链接 `#k=` 锚点传递，同步服务器仅存密文。
                        - **开源透明**：客户端与 AA 同步服务端模板代码开源可查。

                        关注酷安 **「柏芸记账」** 项目，不定时发布版本更新。
                    """.trimIndent()
                )
            }

            item {
                MiuixArticleCard(
                    title = "联系我",
                    body = """
                        如有问题反馈或功能建议，欢迎随时联系作者：

                        - **酷安**：`@柏芸`
                        - **B站**：`@路过的柏芸`
                    """.trimIndent()
                )
            }

            item {
                SmallTitle(text = "相关链接（点击复制）")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperArrow(
                        title = "GitHub 项目地址",
                        summary = "https://github.com/cypressincloud/Tally",
                        onClick = {
                            copyToClipboard(
                                context,
                                "GitHub",
                                "https://github.com/cypressincloud/Tally",
                                "GitHub 链接已复制到剪贴板"
                            )
                        }
                    )
                    SuperArrow(
                        title = "123网盘辅助软件",
                        summary = "https://www.123pan.com/s/Ih5uVv-nYapd.html",
                        onClick = {
                            copyToClipboard(
                                context,
                                "123pan",
                                "https://www.123pan.com/s/Ih5uVv-nYapd.html",
                                "网盘链接已复制到剪贴板"
                            )
                        }
                    )
                }
            }
        }
    }
}

// =========================================================================
// 2. PrivacyPolicyActivity (隐私政策)
// =========================================================================

object MiuixPrivacyPolicyEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        activity.setContent {
            MiuixPrivacyPolicyScreen(onBack = { activity.finish() })
        }
    }
}

@Composable
fun MiuixPrivacyPolicyScreen(onBack: () -> Unit) {
    MiuixAdaptiveScaffold(title = "隐私政策", onBack = onBack) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 20.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
                        Text(
                            text = "柏芸记账 个人信息保护政策",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "生效日期：2026年4月29日\n最近更新日期：2026年12月11日",
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }

            item {
                MiuixArticleCard(
                    title = "前言",
                    body = "柏芸记账（以下简称\"本应用\"或\"我们\"）深知个人信息对您的重要性，我们将按照法律法规要求，采取相应的安全保护措施，尽力保护您的个人信息安全可控。\n\n" +
                        "本政策适用于 柏芸记账 应用的所有版本和功能。请您在使用本应用前，仔细阅读并充分理解本政策。如果您不同意本政策的内容，将可能导致本应用无法正常运行，或者无法达到我们拟达到的服务效果，您应立即停止访问/使用本应用。\n\n" +
                        "您使用或继续使用本应用，即意味着您同意我们按照本政策处理您的相关信息。"
                )
            }

            item {
                MiuixArticleCard(
                    title = "一、我们如何收集和使用您的个人信息",
                    body = "1.1 本地数据存储\n" +
                        "本应用是一款坚持「本地优先」的记账应用，您的所有个人账单、多账本数据、AA 多人账本记录、资产账户、预算目标、周期记账规则及分类设置均默认保存在您的设备本地私有目录中（Room 数据库），无需注册或登录任何账号即可完全离线使用。我们不运营任何收集用户数据的中心化分析服务器，应用内无任何广告或行为追踪 SDK。\n\n" +
                        "1.2 设备权限使用\n" +
                        "• 存储 / 相册访问权限：用于读写本地备份文件、导出 ZIP/CSV/Excel 账单、保存账单照片副本，以及从系统相册识别 AA 邀请二维码\n" +
                        "• 相机权限：用于拍摄账单小票或照片备注（仅在您主动使用拍照功能时）\n" +
                        "• 麦克风录音权限：用于 AI 语音记账与语音输入（仅在您主动点击录音时，音频仅发送至您配置的语音识别接口）\n" +
                        "• 无障碍服务权限：用于实现自动记账功能（仅在您主动开启时，读取支付/消费页面文本节点并由本地离线向量模型匹配分类，屏幕内容全程本地处理、绝不上传）\n" +
                        "• 悬浮窗权限：用于自动记账触发及快捷磁贴记账时的确认弹窗交互与后台保活\n" +
                        "• 通知与前台服务权限：用于自动记账状态提示、自动续费与周期记账到期提醒\n" +
                        "• 已安装应用列表查询权限：仅用于在「记账助手设置」中展示本机应用列表供您勾选监听目标，绝不收集或上传\n" +
                        "• 生物识别权限：仅在您开启应用密码/指纹面容锁时调用系统验证接口，本应用不读取或存储任何生物特征原始数据\n" +
                        "• 网络访问权限：仅在您主动配置并启用 WebDAV 云备份、AI 智能记账或 AA 多人同步时使用\n\n" +
                        "1.3 可选联网功能与数据处理\n" +
                        "• WebDAV 云备份：将您的记账数据打包上传到您指定的 WebDAV 网盘服务器。我们不会获取、存储或转发您的配置信息或备份数据。\n" +
                        "• AI 记账功能：将您输入的账单描述、拍摄/选择的账单截图或录制的语音发送到您指定的兼容 OpenAI 的 AI 服务商进行识别。我们不会获取、存储或转发您的 API 配置信息或发送的数据。\n" +
                        "• AA 多人端到端加密同步：当您配置自定义同步服务器域名并开启 AA 账本多人同步时，房间成员与账单数据会先在客户端使用 AES-256-GCM 加密后再上传至同步服务器。解密密钥（#k=）仅附带在您分享给好友的邀请链接 URL 锚点或二维码中，不会随同步请求发送至服务器，同步服务器仅中转和暂存密文（连续 90 天无活动自动回收）。\n\n" +
                        "重要提示：WebDAV、AI 及自建/第三方 AA 同步服务器的数据传输由您选择的相应服务处理，请妥善保管您的密钥与邀请链接。"
                )
            }

            item {
                MiuixArticleCard(
                    title = "二、我们如何存储和保护您的个人信息",
                    body = "2.1 数据存储位置\n" +
                        "您的所有记账数据均存储在您的设备本地应用的私有数据目录，受到 Android 系统沙盒机制保护。\n\n" +
                        "2.2 数据存储期限\n" +
                        "本地数据将一直存储在您的设备中，直到您主动删除记录、清除应用数据或卸载应用；开启多人同步的 AA 房间云端密文在连续 90 天无同步活动后将自动过期清理。\n\n" +
                        "2.3 数据安全措施\n" +
                        "• 端到端加密（E2EE）：AA 多人账本同步采用 AES-256-GCM 端到端加密与 HMAC 房间令牌鉴权，服务端无法解密任何账单明文\n" +
                        "• 本地私有存储：WebDAV 密码、AI API Key、AA 同步服务器地址及建房口令仅保存在本机私有存储空间\n" +
                        "• 访问控制：应用数据受 Android 沙盒机制保护，支持开启指纹/面容应用锁\n" +
                        "• 安全传输：WebDAV、AI 接口及 AA 同步均使用 HTTPS / WSS 加密传输\n" +
                        "• 开源透明：客户端与 AA 同步服务端模板代码完全开源，接受社区审查\n\n" +
                        "2.4 数据备份安全\n" +
                        "当您使用 WebDAV 云备份功能时，备份文件会以 ZIP 格式打包。建议您选择可信赖的 WebDAV 服务商，并妥善保管凭据。"
                )
            }

            item {
                MiuixArticleCard(
                    title = "三、共享、转让与公开披露",
                    body = "3.1 共享\n" +
                        "我们不会与任何第三方共享您的个人信息，除非您主动配置并启用了 WebDAV、AI 记账或 AA 多人同步功能（此时加密密文或识别请求仅发送至您指定的服务端），或法律法规要求。\n\n" +
                        "3.2 转让与公开披露\n" +
                        "我们不会将您的个人信息转让给任何公司、组织和个人，也不会公开披露您的个人信息。\n\n" +
                        "3.3 常见第三方服务商隐私政策参考\n" +
                        "• 坚果云：https://www.jianguoyun.com/s/privacy\n" +
                        "• DeepSeek：https://www.deepseek.com/privacy\n" +
                        "• 阿里云（通义千问）：https://terms.aliyun.com\n" +
                        "• OpenAI：https://openai.com/privacy\n" +
                        "• Cloudflare：https://www.cloudflare.com/privacypolicy/"
                )
            }

            item {
                MiuixArticleCard(
                    title = "四、您的权利",
                    body = "• 访问与更正权：随时在应用内查看、编辑您的所有普通账单、资产及 AA 账本记录。\n" +
                        "• 删除权：在应用内删除单条/批量记录、归档或删除账本、清除应用数据或卸载应用。\n" +
                        "• 撤回同意权：在系统设置中撤销权限，或在应用内关闭 WebDAV 自动同步、AI 记账、清空 AA 同步服务器配置。\n" +
                        "• 注销账户权：本应用无需注册账户，卸载即可停止服务。\n" +
                        "• 获取副本权：使用\"导出备份\"（ZIP / CSV / Excel）或 WebDAV 云备份导出完整数据副本。"
                )
            }

            item {
                MiuixArticleCard(
                    title = "五、未成年人个人信息保护",
                    body = "本应用主要面向成年人。如果您是未成年人，请在监护人的陪同下阅读本政策，并在监护人同意的前提下使用我们的服务。"
                )
            }

            item {
                MiuixArticleCard(
                    title = "六、本政策如何更新",
                    body = "我们可能适时修订本政策的条款，该等修订构成本政策的一部分。如造成您权利的实质减少，我们将在修订生效前通过显著位置提示通知您。"
                )
            }

            item {
                MiuixArticleCard(
                    title = "七、如何联系我们",
                    body = "如果您对本隐私政策有任何疑问、意见或建议，可以通过以下方式联系我们：\n\n" +
                        "• 酷安：@柏芸\n" +
                        "• B站：@路过的柏芸\n" +
                        "• GitHub：https://github.com/cypressincloud/Tally\n\n" +
                        "我们将在收到您的反馈后尽快（一般在15个工作日内）予以回复。"
                )
            }

            item {
                MiuixArticleCard(
                    title = "八、其他",
                    body = "8.1 适用法律：适用中华人民共和国大陆地区法律（不包括冲突法）。\n" +
                        "8.2 争议解决：友好协商解决；协商不成的提交有管辖权的人民法院管辖。\n" +
                        "8.3 语言：本政策以中文版本为准。\n" +
                        "8.4 可分割性：任一条款无效不影响其余条款的有效性。"
                )
            }

            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val bareShadow = miuixBareWallpaperShadow()
                    Text(
                        text = "感谢您信任并使用 柏芸记账！",
                        style = androidx.compose.ui.text.TextStyle(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.primary,
                            shadow = bareShadow
                        )
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "我们将持续努力保护您的个人信息安全。",
                        style = androidx.compose.ui.text.TextStyle(
                            fontSize = 13.sp,
                            color = miuixBareWallpaperTextColor(isSecondary = true),
                            shadow = bareShadow
                        )
                    )
                }
            }
        }
    }
}

// =========================================================================
// 3. OpenSourceLicenseActivity (开源协议)
// =========================================================================

private data class MiuixLicenseItem(
    val name: String,
    val license: String,
    val description: String,
    val url: String
)

object MiuixOpenSourceLicenseEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        activity.setContent {
            MiuixOpenSourceLicenseScreen(onBack = { activity.finish() })
        }
    }
}

@Composable
fun MiuixOpenSourceLicenseScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val items = remember {
        listOf(
            MiuixLicenseItem("Miuix (compose-miuix-ui)", "Apache 2.0", "澎湃风格 Compose UI 组件与图标库（miuix-android / miuix-icons-android）", "https://github.com/compose-miuix-ui/miuix"),
            MiuixLicenseItem("Haze (chrisbanes/haze)", "Apache 2.0", "渐进式实时高斯模糊顶栏与毛玻璃效果引擎", "https://github.com/chrisbanes/haze"),
            MiuixLicenseItem("Jetpack Compose", "Apache 2.0", "Android 声明式 UI 框架、三态记账日历、一镜到底共享容器转场与 Material Icons Extended", "https://developer.android.com/compose"),
            MiuixLicenseItem("Kotlin", "Apache 2.0", "Kotlin 编程语言与标准库支持", "https://kotlinlang.org/"),
            MiuixLicenseItem("Kotlin Coroutines", "Apache 2.0", "异步协程、状态流与后台线程调度支持", "https://github.com/Kotlin/kotlinx.coroutines"),
            MiuixLicenseItem("AndroidX & Jetpack", "Apache 2.0", "Room 数据库、DocumentFile、ViewPager2、CoordinatorLayout、ConstraintLayout、CardView、Lifecycle、Navigation、WorkManager、Biometric 与 Baseline Profile", "https://developer.android.com/jetpack"),
            MiuixLicenseItem("Material Components for Android", "Apache 2.0", "Material Design 界面组件与主题样式", "https://github.com/material-components/material-components-android"),
            MiuixLicenseItem("OkHttp (Square)", "Apache 2.0", "HTTP/2 与 WebSocket 网络客户端（AA 多人实时同步与云端接口通信）", "https://github.com/square/okhttp"),
            MiuixLicenseItem("ZXing (Zebra Crossing)", "Apache 2.0", "AA 多人邀请二维码生成与相册图片识码解码引擎", "https://github.com/zxing/zxing"),
            MiuixLicenseItem("MPAndroidChart", "Apache 2.0", "收支统计图表与可视化展示", "https://github.com/PhilJay/MPAndroidChart"),
            MiuixLicenseItem("Gson", "Apache 2.0", "JSON 数据序列化与备份解析", "https://github.com/google/gson"),
            MiuixLicenseItem("Apache POI", "Apache 2.0", "Excel 账单文件导入与导出支持", "https://poi.apache.org/"),
            MiuixLicenseItem("FlexboxLayout", "Apache 2.0", "分类与标签流式弹性布局", "https://github.com/google/flexbox-layout"),
            MiuixLicenseItem("lunar-java (6tail)", "MIT", "农历、干支纪年与节假日日期计算", "https://github.com/6tail/lunar-java"),
            MiuixLicenseItem("AndroidSVG", "Apache 2.0", "资产自定义 SVG 矢量图标渲染支持", "https://github.com/BigBadaboom/androidsvg"),
            MiuixLicenseItem("Shizuku API", "Apache 2.0", "无障碍自动保活与免权限激活支持", "https://github.com/RikkaApps/Shizuku-API"),
            MiuixLicenseItem("ONNX Runtime", "MIT", "本地离线文本向量推理引擎", "https://github.com/microsoft/onnxruntime"),
            MiuixLicenseItem("BAAI/bge-small-zh-v1.5", "MIT", "本地离线中文文本向量嵌入模型（无障碍智能分类）", "https://huggingface.co/BAAI/bge-small-zh-v1.5"),
            MiuixLicenseItem("ML Kit Text Recognition", "Apache 2.0", "本地中文 OCR 文字识别支持", "https://developers.google.com/ml-kit/vision/text-recognition"),
            MiuixLicenseItem("Xposed Framework API", "Apache 2.0", "澎湃 OS 小爱自动记账接管与 AI 记账劫持模块编译期接口", "https://github.com/rovo89/XposedBridge"),
            MiuixLicenseItem("Cloudflare Workers & Wrangler", "Apache 2.0", "AA 多人同步边缘计算服务端模板与 SQLite Durable Objects 运行时支持", "https://github.com/cloudflare/workers-sdk")
        )
    }

    MiuixAdaptiveScaffold(title = "开源许可", onBack = onBack) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 20.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmallTitle(text = "感谢以下开源项目（点击访问主页）")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    items.forEach { lib ->
                        SuperArrow(
                            title = lib.name,
                            summary = "${lib.description}\n${lib.url}",
                            endActions = {
                                Text(
                                    text = lib.license,
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            },
                            onClick = { openBrowserUrl(context, lib.url) }
                        )
                    }
                }
            }
        }
    }
}

// =========================================================================
// 4. AiGuideActivity (AI 记账配置指南)
// =========================================================================

object MiuixAiGuideEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        activity.setContent {
            MiuixAiGuideScreen(onBack = { activity.finish() })
        }
    }
}

@Composable
private fun MiuixCodeActionRow(
    text: String,
    badge: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            fontFamily = FontFamily.Monospace,
            color = MiuixTheme.colorScheme.primary,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = badge,
            fontSize = 11.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
    }
}

@Composable
fun MiuixAiGuideScreen(onBack: () -> Unit) {
    val context = LocalContext.current

    MiuixAdaptiveScaffold(title = "AI 记账配置指南", onBack = onBack) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 20.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "💡 使用提醒",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "• 点击网址框可直接跳转到对应平台\n• 点击示例框即可一键复制到剪贴板",
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }

            item {
                MiuixArticleCard(
                    title = "功能简介",
                    body = "AI 记账功能支持通过文本、截图、语音三种方式智能识别账单信息，自动填写记账表单：\n\n" +
                        "• 文本记账：输入账单描述，AI 自动识别金额、分类\n" +
                        "• 截图记账：拍摄或选择账单照片，AI 提取关键信息\n" +
                        "• 语音记账：语音输入账单，AI 转换并识别内容"
                )
            }

            item {
                SmallTitle(text = "步骤 1：获取接口地址（以通义千问为例）")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "1. 访问千问开放平台控制台并登录\n2. 在接口文档中查看 OpenAI 兼容模式接入地址\n3. 复制下方 OpenAI 兼容端点",
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        MiuixCodeActionRow(
                            text = "https://platform.qianwenai.com/home/api-keys",
                            badge = "点击跳转",
                            onClick = { openBrowserUrl(context, "https://platform.qianwenai.com/home/api-keys") }
                        )
                        MiuixCodeActionRow(
                            text = "https://dashscope.aliyuncs.com/compatible-mode/v1",
                            badge = "点击复制",
                            onClick = {
                                copyToClipboard(
                                    context,
                                    "API URL",
                                    "https://dashscope.aliyuncs.com/compatible-mode/v1",
                                    "接口地址已复制"
                                )
                            }
                        )
                        Text(
                            text = "💡 这就是应用内「接口地址」字段的值",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }

            item {
                SmallTitle(text = "步骤 2：创建 API Key")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "1. 进入千问开放平台「API Keys」页面\n2. 点击「创建 API Key」按钮\n3. 输入密钥名称（如 柏芸记账）\n4. 点击创建并复制生成的 Key（请妥善保存）",
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        MiuixCodeActionRow(
                            text = "https://platform.qianwenai.com/home/api-keys",
                            badge = "点击跳转",
                            onClick = { openBrowserUrl(context, "https://platform.qianwenai.com/home/api-keys") }
                        )
                    }
                }
            }

            item {
                SmallTitle(text = "步骤 3：选择模型")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "• 文本模型（必填）：用于文本记账\n• 视觉模型（可选）：用于截图记账\n• 音频模型（可选）：用于语音记账\n\n千问推荐模型：",
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        MiuixCodeActionRow(
                            text = "qwen-plus",
                            badge = "复制文本模型",
                            onClick = {
                                copyToClipboard(context, "Text Model", "qwen-plus", "文本模型名称已复制")
                            }
                        )
                        MiuixCodeActionRow(
                            text = "qwen-vl-plus",
                            badge = "复制视觉模型",
                            onClick = {
                                copyToClipboard(context, "Vision Model", "qwen-vl-plus", "视觉模型名称已复制")
                            }
                        )
                    }
                }
            }

            item {
                MiuixArticleCard(
                    title = "应用内配置步骤",
                    body = "1. 进入「设置」→「AI 记账配置」\n" +
                        "2. 填写「接口地址」：https://dashscope.aliyuncs.com/compatible-mode/v1\n" +
                        "3. 填写「API Key」：您创建的千问密钥\n" +
                        "4. 填写「文本模型」：qwen-plus\n" +
                        "5. 填写「视觉模型」：qwen-vl-plus（可选）\n" +
                        "6. 点击「测试连接」验证配置\n" +
                        "7. 保存配置并开启「启用 AI 记账」开关"
                )
            }

            item {
                MiuixArticleCard(
                    title = "其他兼容平台",
                    body = "除了通义千问，还支持所有兼容 OpenAI 格式的平台（DeepSeek、Kimi、豆包、智谱等）。建议优先选择国内服务商以获得更快的响应速度。"
                )
            }

            item {
                MiuixArticleCard(
                    title = "常见问题",
                    body = "Q：测试连接失败怎么办？\nA：请检查接口地址和 API Key 是否正确，确保网络连接正常。\n\n" +
                        "Q：AI 识别不准确怎么办？\nA：可以在「AI 分类关键字规则」中设置关键字映射，或在系统提示词编辑器中微调规则。\n\n" +
                        "Q：可以配置多个平台吗？\nA：支持在模型管理中保存多组配置，随时按需切换。"
                )
            }
        }
    }
}

// =========================================================================
// 5. DonateActivity (捐赠支持)
// =========================================================================

object MiuixDonateEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        activity.setContent {
            MiuixDonateScreen(onBack = { activity.finish() })
        }
    }
}

private fun saveDrawableToGallery(context: Context, drawableRes: Int, fileNamePrefix: String) {
    val drawable = ContextCompat.getDrawable(context, drawableRes) ?: return
    val bitmap = if (drawable is BitmapDrawable) {
        drawable.bitmap
    } else {
        Bitmap.createBitmap(
            drawable.intrinsicWidth.coerceAtLeast(1),
            drawable.intrinsicHeight.coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        ).also { bmp ->
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, canvas.width, canvas.height)
            drawable.draw(canvas)
        }
    }

    val fileName = "${fileNamePrefix}_${System.currentTimeMillis()}.png"
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/柏芸记账")
        }
    }
    val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
    if (uri != null) {
        try {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            Toast.makeText(context, "已保存到相册", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(context, "保存失败: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    } else {
        Toast.makeText(context, "保存失败: 无法创建文件", Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun MiuixDonateScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var pendingSave by remember { mutableStateOf<Pair<Int, String>?>(null) }

    MiuixAdaptiveScaffold(title = "捐赠支持", onBack = onBack) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 20.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "请作者喝杯咖啡",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "如果 柏芸记账 帮到了你，欢迎随心支持开源开发",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(22.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { pendingSave = R.drawable.wechat to "wechat_pay_qr" }
                                    .padding(10.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.wechat),
                                    contentDescription = "微信支付二维码",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .size(132.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "微信支付",
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { pendingSave = R.drawable.pay to "alipay_pay_qr" }
                                    .padding(10.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.pay),
                                    contentDescription = "支付宝二维码",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .size(132.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "支付宝",
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "点击二维码保存到相册",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }

            item {
                SmallTitle(text = "开源仓库")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperArrow(
                        title = "GitHub 项目地址",
                        summary = "https://github.com/cypressincloud/Tally（点击复制）",
                        onClick = {
                            copyToClipboard(
                                context,
                                "GitHub",
                                "https://github.com/cypressincloud/Tally",
                                "链接已复制到剪贴板"
                            )
                        }
                    )
                }
            }
        }
    }

    WindowDialog(
        show = pendingSave != null,
        title = "保存二维码",
        summary = "是否将该收款二维码保存到系统相册？",
        onDismissRequest = { pendingSave = null }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TextButton(
                text = "取消",
                onClick = { pendingSave = null },
                modifier = Modifier.weight(1f)
            )
            TextButton(
                text = "保存",
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = {
                    val target = pendingSave
                    pendingSave = null
                    if (target != null) {
                        saveDrawableToGallery(context, target.first, target.second)
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}
