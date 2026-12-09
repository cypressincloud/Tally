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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.budgetapp.R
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

@Composable
private fun MiuixArticleCard(
    title: String,
    body: String,
    onTitleLongClick: (() -> Unit)? = null
) {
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
                text = body,
                fontSize = 14.sp,
                lineHeight = 21.sp,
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
                    body = "柏芸记账 是一个功能强大的记账应用，拥有自动记账、AI 智能记账、照片备份、WebDAV 云备份、自动续费提醒、多币种、关联资产等核心功能。所有数据存储在本地，可完全离线使用。WebDAV 云备份和 AI 记账功能需要联网，但完全由用户控制。",
                    onTitleLongClick = cancelPremiumEasterEgg
                )
            }

            item {
                MiuixArticleCard(
                    title = "功能默认情况",
                    body = "• 记账助手设置：\"开启屏幕自动记账\"关闭，\"开启资产功能\"开启\n" +
                        "• 资产设置：\"开启自动资产\"关闭\n" +
                        "• 分类预设管理：\"开启二级分类\"关闭\n" +
                        "• 记账界面默认显示：\"结余\"\n" +
                        "• 货币单位设置：\"开启货币单位\"关闭，默认\"￥\"\n" +
                        "• 照片备注设置：\"开启照片备份\"关闭。备份为纯本地存储（原理是复制一份至指定路径），推荐新建以\".\"开头（如 .柏芸记账）的空白文件夹作为存储路径\n" +
                        "• WebDAV 云备份：\"自动同步\"关闭。需配置 WebDAV 服务器地址、用户名和密码，支持坚果云等网盘服务。开启自动同步后，每次记账、修改资产、修改分类等操作都会自动备份到云端\n" +
                        "• AI 记账配置：\"启用 AI 记账\"关闭。需配置兼容 OpenAI 的 API 服务（如 DeepSeek、通义千问等），支持文本、图片、语音识别。可设置 AI 分类关键字规则，自动应用分类\n" +
                        "• 主题设置：\"跟随系统\"\n" +
                        "• 极简模式：关闭\n\n" +
                        "💡 隐藏彩蛋：长按上方「项目简介」卡片，可以取消激活高级设置。",
                    onTitleLongClick = cancelPremiumEasterEgg
                )
            }

            item {
                MiuixArticleCard(
                    title = "项目权限清单",
                    body = "• 自启动：用于自动记账进程的后台保活。\n" +
                        "• 无障碍：实现屏幕读取与自动记账的核心权限。\n" +
                        "• 悬浮窗：用于 1 像素保活机制及记账时的即时弹窗交互。\n" +
                        "• 通知：提供实时状态反馈，自动记账功能稳定后可手动关闭。"
                )
            }

            item {
                MiuixArticleCard(
                    title = "自动记账配置",
                    body = "使用\"无障碍管理器\"锁死 柏芸记账 的无障碍权限。\n\"无障碍管理器\"和\"shizuku\"在123链接里面的\"辅助软件\"，具体使用方法看B站视频。"
                )
            }

            item {
                MiuixArticleCard(
                    title = "无障碍原理",
                    body = "柏芸记账的自动记账功能依赖于无障碍权限，下面的原理适用于\"记账助手设置\"、\"自动记账设置\"：\n\n" +
                        "• 触发机制：只要在指定的应用内的屏幕出现了设定的关键字，就会触发自动记账（弹出悬浮窗、自动输入对应的金额）。例如，在\"微信\"这个应用设定关键字\"微信\"，那么每次打开\"微信\"都会触发自动记账。\n" +
                        "• 注意事项：无障碍不识别图片。\n" +
                        "• 资产关联：\"资产设置\"是对自动记账功能的补充，如果没有设定相关的自动资产，那么记账会关联默认资产（长按资产设置默认资产）。"
                )
            }

            item {
                MiuixArticleCard(
                    title = "WebDAV 云备份使用方法",
                    body = "WebDAV 是一种网络文件传输协议，可以将数据备份到支持 WebDAV 的网盘服务。\n\n" +
                        "配置步骤：\n" +
                        "1. 进入\"设置\" → \"WebDAV 云备份\"\n" +
                        "2. 填写 WebDAV 服务器地址（如坚果云提供的地址）\n" +
                        "3. 填写用户名和密码（坚果云需使用应用密码）\n" +
                        "4. 点击\"保存配置\"\n" +
                        "5. 点击\"测试连接\"验证配置是否正确\n" +
                        "6. 开启\"自动同步\"开关（可选）\n\n" +
                        "使用说明：\n" +
                        "• 手动备份：点击\"上传数据\"按钮\n" +
                        "• 手动恢复：点击\"同步数据\"按钮（会覆盖本地数据）\n" +
                        "• 自动备份：开启后，每次记账、修改资产、修改分类等操作都会自动上传\n" +
                        "• 备份内容：包含所有交易记录、资产账户、目标、分类设置等\n\n" +
                        "推荐网盘：\n" +
                        "• 坚果云（国内稳定，免费版每月1GB上传流量）\n" +
                        "• Teracloud（日本服务，免费10GB空间）\n" +
                        "• Box.com（国际服务，免费10GB空间）"
                )
            }

            item {
                MiuixArticleCard(
                    title = "AI 记账使用方法",
                    body = "AI 记账功能可以通过文本、图片、语音识别账单信息，自动填写记账表单。\n\n" +
                        "配置步骤：\n" +
                        "1. 进入\"设置\" → \"AI 记账配置\"\n" +
                        "2. 填写 API Base URL（如 https://api.deepseek.com）\n" +
                        "3. 填写 API Key（从服务商获取）\n" +
                        "4. 填写模型名称：\n" +
                        "   - 文本模型（必填）：如 deepseek-chat\n" +
                        "   - 视觉模型（可选）：如 deepseek-vision（支持图片识别）\n" +
                        "   - 音频模型（可选）：如 whisper-1（支持语音识别）\n" +
                        "5. 点击\"测试连接\"验证配置\n" +
                        "6. 点击\"保存配置\"并开启\"启用 AI 记账\"\n\n" +
                        "使用说明：\n" +
                        "• 文本识别：在记账页面输入账单描述，AI 自动识别金额、分类等\n" +
                        "• 图片识别：拍摄或选择账单照片，AI 自动提取信息\n" +
                        "• 语音识别：语音输入账单信息，AI 转换为文字并识别\n" +
                        "• 分类规则：在\"AI 分类关键字规则\"中设置关键字映射，提高分类准确性\n\n" +
                        "推荐服务商：\n" +
                        "• Longcat（国内，每天有免费额度，适合轻度使用）\n" +
                        "• DeepSeek（国内，性价比高，1元/百万tokens）\n" +
                        "• 通义千问（阿里云，免费额度较多）\n" +
                        "• OpenAI（国际标准，需科学上网）"
                )
            }

            item {
                MiuixArticleCard(
                    title = "资产图标设置",
                    body = "为资产账户设置个性化的 SVG 图标，让资产列表更加直观美观。\n\n" +
                        "使用方法：\n" +
                        "1. 进入\"资产\"页面，点击任意资产进入编辑\n" +
                        "2. 在编辑界面找到\"设置图标\"按钮\n" +
                        "3. 点击\"获取图标\"按钮，跳转到 iconfont 图标库\n" +
                        "4. 在 iconfont 网站搜索并选择喜欢的图标\n" +
                        "5. 点击图标下方的\"复制 SVG 代码\"按钮\n" +
                        "6. 返回应用，将 SVG 代码粘贴到输入框\n" +
                        "7. 点击\"生成预览\"查看效果\n" +
                        "8. 确认无误后点击\"保存\""
                )
            }

            item {
                MiuixArticleCard(
                    title = "隐私安全承诺",
                    body = "由于使用到的权限较为敏感，柏芸记账 承诺：\n\n" +
                        "• 应用可完全离线使用，所有核心功能不依赖网络\n" +
                        "• 联网功能仅用于 WebDAV 云备份和 AI 记账，需用户主动配置和启用\n" +
                        "• 所有数据存储在本地，用户拥有完全控制权\n" +
                        "• 不收集、不上传任何个人隐私数据\n" +
                        "• 开源代码可供审查，确保透明可信\n\n" +
                        "关注酷安 \"柏芸记账\" 项目，不定时发布版本更新。"
                )
            }

            item {
                MiuixArticleCard(
                    title = "联系我",
                    body = "如果有bug反馈或者有新的想法，可以在评论区里发表想法。也可以私信我，酷安\"柏芸\"、B站\"路过的柏芸\"。"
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
                            text = "生效日期：2026年4月29日\n最近更新日期：2026年4月29日",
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
                        "您使用或继续使用本应用，即意味着您同意我们按照本政策收集、使用、储存和分享您的相关信息。"
                )
            }

            item {
                MiuixArticleCard(
                    title = "一、我们如何收集和使用您的个人信息",
                    body = "1.1 本地数据存储\n" +
                        "本应用是一款完全本地化的记账应用，您的所有记账数据（包括但不限于交易记录、资产账户、预算目标、分类设置等）均存储在您的设备本地存储空间中，我们不会主动收集、上传或存储这些数据到任何远程服务器。\n\n" +
                        "1.2 设备权限使用\n" +
                        "• 存储权限：用于读写本地数据库文件、导出备份文件、保存照片备份\n" +
                        "• 相机权限：用于拍摄账单照片（仅在您使用照片记账功能时）\n" +
                        "• 无障碍服务权限：用于实现自动记账功能（仅在您开启自动记账时）\n" +
                        "• 悬浮窗权限：用于自动记账时的弹窗交互\n" +
                        "• 通知权限：用于自动续费提醒和自动记账状态通知\n\n" +
                        "1.3 网络功能使用\n" +
                        "• WebDAV 云备份：将您的记账数据上传到您指定的 WebDAV 服务器。我们不会获取、存储或使用您的配置信息或备份数据。\n" +
                        "• AI 记账功能：将您输入的账单描述、照片或语音发送到您指定的 AI 服务商进行识别。我们不会获取、存储或使用您的 API 配置信息或发送的数据。\n\n" +
                        "重要提示：WebDAV 和 AI 功能的数据传输由您选择的第三方服务商处理，请仔细阅读相关服务商的隐私政策。"
                )
            }

            item {
                MiuixArticleCard(
                    title = "二、我们如何存储和保护您的个人信息",
                    body = "2.1 数据存储位置\n" +
                        "您的所有记账数据均存储在您的设备本地应用的私有数据目录，受到 Android 系统沙盒机制保护。\n\n" +
                        "2.2 数据存储期限\n" +
                        "您的数据将一直存储在您的设备中，直到您主动删除应用或清除应用数据。\n\n" +
                        "2.3 数据安全措施\n" +
                        "• 本地加密存储：敏感配置信息（如 WebDAV 密码、API Key）使用系统安全机制存储\n" +
                        "• 访问控制：应用数据受 Android 沙盒机制保护\n" +
                        "• 安全传输：WebDAV 和 AI 功能使用 HTTPS 加密传输\n" +
                        "• 开源透明：应用代码完全开源，接受社区审查\n\n" +
                        "2.4 数据备份安全\n" +
                        "当您使用 WebDAV 云备份功能时，备份文件会以 ZIP 格式打包。建议您选择可信赖的 WebDAV 服务商，并妥善保管凭据。"
                )
            }

            item {
                MiuixArticleCard(
                    title = "三、共享、转让与公开披露",
                    body = "3.1 共享\n" +
                        "我们不会与任何第三方共享您的个人信息，除非您主动配置并启用了 WebDAV 或 AI 功能，或法律法规要求。\n\n" +
                        "3.2 转让与公开披露\n" +
                        "我们不会将您的个人信息转让给任何公司、组织和个人，也不会公开披露您的个人信息。\n\n" +
                        "3.3 第三方服务商\n" +
                        "• 坚果云：https://www.jianguoyun.com/s/privacy\n" +
                        "• DeepSeek：https://www.deepseek.com/privacy\n" +
                        "• 阿里云（通义千问）：https://terms.aliyun.com\n" +
                        "• OpenAI：https://openai.com/privacy"
                )
            }

            item {
                MiuixArticleCard(
                    title = "四、您的权利",
                    body = "• 访问与更正权：随时在应用内查看、编辑您的所有记账数据。\n" +
                        "• 删除权：在应用内删除记录、清除应用数据或卸载应用。\n" +
                        "• 撤回同意权：在系统设置中撤销权限，或在应用内关闭 WebDAV / AI 功能。\n" +
                        "• 注销账户权：本应用无需注册账户，卸载即可停止服务。\n" +
                        "• 获取副本权：使用\"导出备份\"（ZIP/CSV）或 WebDAV 云备份导出数据。"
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
                    Text(
                        text = "感谢您信任并使用 柏芸记账！",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "我们将持续努力保护您的个人信息安全。",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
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
            MiuixLicenseItem("Jetpack Compose", "Apache 2.0", "Android 声明式 UI 框架、三态记账日历手势、年月视图转场与 Material Icons Extended", "https://developer.android.com/compose"),
            MiuixLicenseItem("Kotlin", "Apache 2.0", "Kotlin 编程语言与标准库支持", "https://kotlinlang.org/"),
            MiuixLicenseItem("Kotlin Coroutines", "Apache 2.0", "异步协程、状态流与后台线程调度支持", "https://github.com/Kotlin/kotlinx.coroutines"),
            MiuixLicenseItem("AndroidX & Jetpack", "Apache 2.0", "Room 数据库、DocumentFile、ViewPager2、CoordinatorLayout、ConstraintLayout、CardView、Lifecycle、Navigation、WorkManager、Biometric 与 Baseline Profile", "https://developer.android.com/jetpack"),
            MiuixLicenseItem("Material Components for Android", "Apache 2.0", "Material Design 界面组件与主题样式", "https://github.com/material-components/material-components-android"),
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
            MiuixLicenseItem("Xposed Framework API", "Apache 2.0", "澎湃 OS 小爱自动记账接管与 AI 记账劫持模块编译期接口", "https://github.com/rovo89/XposedBridge")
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
