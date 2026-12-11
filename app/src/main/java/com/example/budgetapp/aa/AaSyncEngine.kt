package com.example.budgetapp.aa

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.LedgerEntity
import com.example.budgetapp.database.LedgerMemberEntity
import com.example.budgetapp.database.PendingOpEntity
import com.example.budgetapp.database.SplitExpenseEntity
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * AA 端到端加密多人同步引擎：
 * - HTTP 读写（POST /rooms 建房、POST /room/{id}/ops 幂等推送、GET /room/{id}/ops?since= 拉取增量）
 * - WebSocket 仅做低延迟 Poke 提醒（ping/pong 由 Cloudflare 边缘自动回复，不唤醒 DO）
 * - 本地优先（Local-First）：离线操作保留在 pending_ops，联网后自动重推；合并遵循 updatedAt LWW。
 */
object AaSyncEngine {

    private const val TAG = "AaSyncEngine"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val gson = Gson()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val syncExecutor = Executors.newSingleThreadExecutor()
    private val pingScheduler = Executors.newSingleThreadScheduledExecutor()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    data class SyncStats(
        val pushedCount: Int,
        val pulledCount: Int,
        val latestSeq: Long
    )

    data class RemoteMemberPreview(
        val memberId: String,
        val nickname: String
    )

    enum class WsState {
        CONNECTING,
        CONNECTED,
        DISCONNECTED
    }

    private data class MemberPayload(
        val memberId: String,
        val nickname: String,
        val updatedAt: Long,
        val isDeleted: Boolean
    )

    private data class ExpensePayload(
        val expenseId: String,
        val totalAmount: Long,
        val title: String,
        val category: String,
        val subCategory: String,
        val note: String,
        val payerId: String,
        val splitMode: String,
        val sharesJson: String,
        val expenseDate: Long,
        val updatedAt: Long,
        val isDeleted: Boolean
    )

    private data class RemoteOp(
        val seq: Long,
        val opId: String,
        val entityType: String,
        val entityId: String,
        val payload: String,
        val createdAt: Long
    )

    /**
     * 判断该 AA 账本是否已绑定云端同步房间
     */
    @JvmStatic
    fun isLedgerSynced(ledger: LedgerEntity?): Boolean {
        return ledger != null &&
            ledger.isAaMode &&
            !ledger.roomId.isNullOrBlank() &&
            !ledger.roomToken.isNullOrBlank() &&
            !ledger.roomSecret.isNullOrBlank()
    }

    /**
     * 房主为已有 AA 账本开启多人同步：
     * 1. 计算 PoW -> POST /rooms 签发 roomId + roomToken
     * 2. 生成本地 AES-256 roomSecret（永不上传服务器）
     * 3. 将本地现有成员与账单全部加密入队 pending_ops 并推送
     */
    fun enableSyncForLedger(
        context: Context,
        ledgerId: Long,
        onResult: (Result<String>) -> Unit
    ) {
        val appCtx = context.applicationContext
        syncExecutor.execute {
            try {
                val baseUrl = AaSyncConfig.getServerUrl(appCtx)
                if (baseUrl.isEmpty()) {
                    throw IllegalStateException("请先在「同步服务器设置」中填写你的后端域名")
                }
                val db = AppDatabase.getDatabase(appCtx)
                val ledger = db.ledgerDao().getLedgerByIdSync(ledgerId)
                    ?: throw IllegalStateException("AA 账本不存在")
                if (!ledger.isAaMode) {
                    throw IllegalStateException("仅 AA 账本支持开启多人同步")
                }
                if (isLedgerSynced(ledger)) {
                    val existingLink = AaCrypto.buildInviteLink(
                        ledger.roomId!!,
                        ledger.roomToken!!,
                        ledger.roomSecret!!,
                        ledger.name,
                        baseUrl
                    )
                    mainHandler.post { onResult(Result.success(existingLink)) }
                    return@execute
                }

                // 1. 计算客户端 PoW 并向服务端建房
                val pow = AaCrypto.computePow(4)
                val bodyJson = JsonObject().apply {
                    addProperty("challenge", pow.challenge)
                    addProperty("nonce", pow.nonce)
                }
                val reqBuilder = Request.Builder()
                    .url("$baseUrl/rooms")
                    .post(bodyJson.toString().toRequestBody(JSON_MEDIA))
                val passcode = AaSyncConfig.getCreatePasscode(appCtx)
                if (passcode.isNotEmpty()) {
                    reqBuilder.header("X-Create-Passcode", passcode)
                }

                val roomId: String
                val roomToken: String
                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    val respText = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw IllegalStateException(extractErrorMessage(resp.code, respText))
                    }
                    val obj = JsonParser.parseString(respText).asJsonObject
                    roomId = obj.get("roomId")?.asString?.trim().orEmpty()
                    roomToken = obj.get("roomToken")?.asString?.trim().orEmpty()
                    if (roomId.isEmpty() || roomToken.isEmpty()) {
                        throw IllegalStateException("服务端返回的房间凭证无效")
                    }
                }

                // 2. 生成本地端到端加密密钥并写入房间信息
                val roomSecret = AaCrypto.generateRoomSecret()
                db.runInTransaction {
                    db.ledgerDao().updateSyncRoomInfo(ledgerId, roomId, roomToken, roomSecret, 0L)
                    val members = db.aaLedgerDao().getAllMembersSync(ledgerId)
                    for (m in members) {
                        val enc = encryptMember(m, roomSecret)
                        db.aaLedgerDao().insertPendingOp(
                            PendingOpEntity(ledgerId, PendingOpEntity.ENTITY_MEMBER, m.memberId, enc)
                        )
                    }
                    val expenses = db.aaLedgerDao().getActiveExpensesSync(ledgerId)
                    for (e in expenses) {
                        val enc = encryptExpense(e, roomSecret)
                        db.aaLedgerDao().insertPendingOp(
                            PendingOpEntity(ledgerId, PendingOpEntity.ENTITY_EXPENSE, e.expenseId, enc)
                        )
                    }
                }

                // 3. 推送存量数据（即使弱网失败也会保留在待同步队列）
                try {
                    pushPendingOpsSync(appCtx, ledgerId)
                } catch (e: Throwable) {
                    Log.w(TAG, "Initial push after room creation failed, kept in pending_ops", e)
                }

                val inviteLink = AaCrypto.buildInviteLink(roomId, roomToken, roomSecret, ledger.name, baseUrl)
                mainHandler.post { onResult(Result.success(inviteLink)) }
            } catch (e: Throwable) {
                Log.e(TAG, "enableSyncForLedger failed", e)
                mainHandler.post { onResult(Result.failure(e)) }
            }
        }
    }

    /**
     * 只读预检远端房间成员列表（不落库、不建账本），供加入房间时让用户选择认领已有成员视角或新建昵称。
     */
    fun previewRoomMembers(
        context: Context,
        invite: AaCrypto.InviteInfo,
        onResult: (Result<List<RemoteMemberPreview>>) -> Unit
    ) {
        val appCtx = context.applicationContext
        syncExecutor.execute {
            try {
                val baseUrl = AaSyncConfig.getServerUrl(appCtx)
                if (baseUrl.isEmpty()) {
                    throw IllegalStateException("请先配置同步服务器地址")
                }
                val memberMap = LinkedHashMap<String, MemberPayload>()
                var cursor = 0L
                while (true) {
                    val (latestSeq, ops) = fetchRemoteOps(baseUrl, invite.roomId, invite.roomToken, cursor)
                    if (ops.isEmpty()) break
                    var maxSeq = cursor
                    for (op in ops) {
                        if (op.seq > maxSeq) maxSeq = op.seq
                        if (op.entityType == PendingOpEntity.ENTITY_MEMBER) {
                            try {
                                val plain = AaCrypto.decrypt(op.payload, invite.roomSecret)
                                val p = gson.fromJson(plain, MemberPayload::class.java) ?: continue
                                val prev = memberMap[p.memberId]
                                if (prev == null || p.updatedAt >= prev.updatedAt) {
                                    memberMap[p.memberId] = p
                                }
                            } catch (_: Throwable) {
                            }
                        }
                    }
                    cursor = maxSeq
                    if (cursor >= latestSeq) break
                }
                val activeList = memberMap.values
                    .filter { !it.isDeleted }
                    .sortedBy { it.updatedAt }
                    .map { RemoteMemberPreview(it.memberId, it.nickname.ifBlank { "成员" }) }
                mainHandler.post { onResult(Result.success(activeList)) }
            } catch (e: Throwable) {
                Log.w(TAG, "previewRoomMembers failed", e)
                mainHandler.post { onResult(Result.failure(e)) }
            }
        }
    }

    /**
     * 朋友通过二维码/口令链接加入 AA 房间：
     * 1. 先验证并分页拉取远端房间全量增量
     * 2. 本地创建隔离 AA 账本并合并历史账单与成员
     * 3. 若传入 claimMemberId 且远端存在该成员，直接认领其视角（不新增成员）；否则创建本机新成员并推送
     */
    fun joinRoom(
        context: Context,
        invite: AaCrypto.InviteInfo,
        nickname: String,
        claimMemberId: String? = null,
        onResult: (Result<Long>) -> Unit
    ) {
        val appCtx = context.applicationContext
        syncExecutor.execute {
            try {
                val baseUrl = AaSyncConfig.getServerUrl(appCtx)
                if (baseUrl.isEmpty()) {
                    throw IllegalStateException("请先在「同步服务器设置」中填写后端域名")
                }
                val cleanNick = nickname.trim().ifEmpty { "伙伴" }
                val claimId = claimMemberId?.trim()?.takeIf { it.isNotEmpty() }
                val db = AppDatabase.getDatabase(appCtx)

                // 若本机已加入过该房间，直接复用并触发同步（若用户显式选择了视角则同步切换）
                val existing = db.ledgerDao().getLedgerByRoomIdSync(invite.roomId)
                if (existing != null) {
                    try {
                        pullOpsSync(appCtx, existing.id)
                    } catch (_: Throwable) {
                    }
                    if (claimId != null) {
                        val claimed = db.aaLedgerDao().getMemberByIdSync(claimId)
                        if (claimed != null && !claimed.isDeleted) {
                            db.ledgerDao().updateMyMemberId(existing.id, claimId)
                        }
                    }
                    mainHandler.post { onResult(Result.success(existing.id)) }
                    return@execute
                }

                // 1. 分页拉取服务端全部历史操作（顺便校验 roomToken 合法性与网络连通）
                val allOps = ArrayList<RemoteOp>()
                var cursor = 0L
                var finalLatestSeq = 0L
                while (true) {
                    val (latestSeq, batch) = fetchRemoteOps(baseUrl, invite.roomId, invite.roomToken, cursor)
                    finalLatestSeq = maxOf(finalLatestSeq, latestSeq)
                    if (batch.isEmpty()) break
                    allOps.addAll(batch)
                    val maxBatchSeq = batch.maxOf { it.seq }
                    if (maxBatchSeq <= cursor) break
                    cursor = maxBatchSeq
                    if (cursor >= latestSeq) break
                }

                // 2. 在本地事务中创建隔离 AA 账本、合并历史记录，并认领已有成员或创建新成员
                var newLedgerId = 0L
                var needPushSelf = false
                db.runInTransaction {
                    val entity = LedgerEntity(
                        invite.ledgerName.take(4).ifBlank { "AA行程" },
                        "多人同步 AA 账本",
                        LedgerEntity.TYPE_AA,
                        false
                    )
                    entity.sortOrder = db.ledgerDao().countAllLedgersSync()
                    entity.roomId = invite.roomId
                    entity.roomToken = invite.roomToken
                    entity.roomSecret = invite.roomSecret
                    entity.lastSyncSeq = finalLatestSeq
                    newLedgerId = db.ledgerDao().insert(entity)

                    applyRemoteOpsLocked(db, newLedgerId, invite.roomSecret, allOps)

                    val claimedMember = if (claimId != null) {
                        db.aaLedgerDao().getMemberByIdSync(claimId)?.takeIf { !it.isDeleted }
                    } else {
                        null
                    }
                    if (claimedMember != null) {
                        // 直接绑定已有成员视角，不新增重复成员、不推送新 op
                        db.ledgerDao().updateMyMemberId(newLedgerId, claimedMember.memberId)
                    } else {
                        val me = LedgerMemberEntity(newLedgerId, cleanNick)
                        db.aaLedgerDao().upsertMember(me)
                        db.ledgerDao().updateMyMemberId(newLedgerId, me.memberId)

                        val encMe = encryptMember(me, invite.roomSecret)
                        db.aaLedgerDao().insertPendingOp(
                            PendingOpEntity(newLedgerId, PendingOpEntity.ENTITY_MEMBER, me.memberId, encMe)
                        )
                        needPushSelf = true
                    }
                }

                // 3. 仅在新建成员时推送自己的成员加入 op
                if (needPushSelf) {
                    try {
                        pushPendingOpsSync(appCtx, newLedgerId)
                    } catch (e: Throwable) {
                        Log.w(TAG, "Push self member after join failed", e)
                    }
                }

                mainHandler.post { onResult(Result.success(newLedgerId)) }
            } catch (e: Throwable) {
                Log.e(TAG, "joinRoom failed", e)
                mainHandler.post { onResult(Result.failure(e)) }
            }
        }
    }

    /**
     * 供 FinanceViewModel 在成员增删改后调用：若该账本已开启同步，则加密入队并异步推送。
     */
    @JvmStatic
    fun enqueueMemberChangeAndPush(context: Context, ledgerId: Long, member: LedgerMemberEntity) {
        val appCtx = context.applicationContext
        syncExecutor.execute {
            try {
                val db = AppDatabase.getDatabase(appCtx)
                val ledger = db.ledgerDao().getLedgerByIdSync(ledgerId)
                if (!isLedgerSynced(ledger)) return@execute
                val encrypted = encryptMember(member, ledger!!.roomSecret!!)
                db.aaLedgerDao().insertPendingOp(
                    PendingOpEntity(ledgerId, PendingOpEntity.ENTITY_MEMBER, member.memberId, encrypted)
                )
                pushPendingOpsSync(appCtx, ledgerId)
            } catch (e: Throwable) {
                Log.w(TAG, "enqueueMemberChangeAndPush failed (kept offline)", e)
            }
        }
    }

    /**
     * 供 FinanceViewModel 在 AA 账单增删改后调用：若该账本已开启同步，则加密入队并异步推送。
     */
    @JvmStatic
    fun enqueueExpenseChangeAndPush(context: Context, ledgerId: Long, expense: SplitExpenseEntity) {
        val appCtx = context.applicationContext
        syncExecutor.execute {
            try {
                val db = AppDatabase.getDatabase(appCtx)
                val ledger = db.ledgerDao().getLedgerByIdSync(ledgerId)
                if (!isLedgerSynced(ledger)) return@execute
                val encrypted = encryptExpense(expense, ledger!!.roomSecret!!)
                db.aaLedgerDao().insertPendingOp(
                    PendingOpEntity(ledgerId, PendingOpEntity.ENTITY_EXPENSE, expense.expenseId, encrypted)
                )
                pushPendingOpsSync(appCtx, ledgerId)
            } catch (e: Throwable) {
                Log.w(TAG, "enqueueExpenseChangeAndPush failed (kept offline)", e)
            }
        }
    }

    /**
     * 立即执行一次双向同步（先 Push 本地待上传队列，再 Pull 远端增量）
     */
    fun syncNow(
        context: Context,
        ledgerId: Long,
        onDone: ((Result<SyncStats>) -> Unit)? = null
    ) {
        val appCtx = context.applicationContext
        syncExecutor.execute {
            try {
                val pushed = pushPendingOpsSync(appCtx, ledgerId)
                val (pulled, latestSeq) = pullOpsSync(appCtx, ledgerId)
                val stats = SyncStats(pushed, pulled, latestSeq)
                if (onDone != null) {
                    mainHandler.post { onDone(Result.success(stats)) }
                }
            } catch (e: Throwable) {
                Log.w(TAG, "syncNow failed", e)
                if (onDone != null) {
                    mainHandler.post { onDone(Result.failure(e)) }
                }
            }
        }
    }

    private fun pushPendingOpsSync(context: Context, ledgerId: Long): Int {
        val baseUrl = AaSyncConfig.getServerUrl(context)
        if (baseUrl.isEmpty()) return 0
        val db = AppDatabase.getDatabase(context)
        val ledger = db.ledgerDao().getLedgerByIdSync(ledgerId)
        if (!isLedgerSynced(ledger)) return 0

        val pending = db.aaLedgerDao().getPendingOpsSync(ledgerId)
        if (pending.isEmpty()) return 0

        val roomId = ledger!!.roomId!!
        val roomToken = ledger.roomToken!!
        var pushed = 0

        for (op in pending) {
            val payloadJson = JsonObject().apply {
                addProperty("opId", op.opId)
                addProperty("entityType", op.entityType)
                addProperty("entityId", op.entityId)
                addProperty("payload", op.encryptedPayload)
            }
            val request = Request.Builder()
                .url("$baseUrl/room/$roomId/ops")
                .header("X-Room-Token", roomToken)
                .post(payloadJson.toString().toRequestBody(JSON_MEDIA))
                .build()

            httpClient.newCall(request).execute().use { resp ->
                val respText = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException(extractErrorMessage(resp.code, respText))
                }
                db.aaLedgerDao().deletePendingOp(op.opId)
                pushed++
            }
        }
        return pushed
    }

    private fun pullOpsSync(context: Context, ledgerId: Long): Pair<Int, Long> {
        val baseUrl = AaSyncConfig.getServerUrl(context)
        if (baseUrl.isEmpty()) return 0 to 0L
        val db = AppDatabase.getDatabase(context)
        val ledger = db.ledgerDao().getLedgerByIdSync(ledgerId)
        if (!isLedgerSynced(ledger)) return 0 to 0L

        val roomId = ledger!!.roomId!!
        val roomToken = ledger.roomToken!!
        val roomSecret = ledger.roomSecret!!
        var cursor = ledger.lastSyncSeq
        var totalPulled = 0

        // 分页拉取直到追平 latestSeq
        while (true) {
            val (latestSeq, ops) = fetchRemoteOps(baseUrl, roomId, roomToken, cursor)
            if (ops.isEmpty()) {
                if (latestSeq > cursor) {
                    db.ledgerDao().updateLastSyncSeq(ledgerId, latestSeq)
                    cursor = latestSeq
                }
                break
            }
            val maxBatchSeq = ops.maxOf { it.seq }
            db.runInTransaction {
                applyRemoteOpsLocked(db, ledgerId, roomSecret, ops)
                db.ledgerDao().updateLastSyncSeq(ledgerId, maxBatchSeq)
            }
            totalPulled += ops.size
            cursor = maxBatchSeq
            if (cursor >= latestSeq) break
        }
        return totalPulled to cursor
    }

    private fun fetchRemoteOps(
        baseUrl: String,
        roomId: String,
        roomToken: String,
        since: Long
    ): Pair<Long, List<RemoteOp>> {
        val request = Request.Builder()
            .url("$baseUrl/room/$roomId/ops?since=$since")
            .header("X-Room-Token", roomToken)
            .get()
            .build()

        httpClient.newCall(request).execute().use { resp ->
            val respText = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException(extractErrorMessage(resp.code, respText))
            }
            val root = JsonParser.parseString(respText).asJsonObject
            val latestSeq = root.get("latestSeq")?.asLong ?: since
            val arr = root.getAsJsonArray("ops")
            val list = ArrayList<RemoteOp>(arr?.size() ?: 0)
            if (arr != null) {
                for (el in arr) {
                    val o = el.asJsonObject
                    list.add(
                        RemoteOp(
                            seq = o.get("seq").asLong,
                            opId = o.get("opId").asString,
                            entityType = o.get("entityType").asString,
                            entityId = o.get("entityId").asString,
                            payload = o.get("payload").asString,
                            createdAt = o.get("createdAt")?.asLong ?: 0L
                        )
                    )
                }
            }
            return latestSeq to list
        }
    }

    private fun applyRemoteOpsLocked(
        db: AppDatabase,
        ledgerId: Long,
        roomSecret: String,
        ops: List<RemoteOp>
    ) {
        for (op in ops) {
            try {
                val plain = AaCrypto.decrypt(op.payload, roomSecret)
                when (op.entityType) {
                    PendingOpEntity.ENTITY_MEMBER -> {
                        val p = gson.fromJson(plain, MemberPayload::class.java) ?: continue
                        val local = db.aaLedgerDao().getMemberByIdSync(p.memberId)
                        if (local == null || p.updatedAt >= local.updatedAt) {
                            val entity = LedgerMemberEntity().apply {
                                memberId = p.memberId
                                this.ledgerId = ledgerId
                                nickname = p.nickname
                                updatedAt = p.updatedAt
                                isDeleted = p.isDeleted
                            }
                            db.aaLedgerDao().upsertMember(entity)
                        }
                    }
                    PendingOpEntity.ENTITY_EXPENSE -> {
                        val p = gson.fromJson(plain, ExpensePayload::class.java) ?: continue
                        val local = db.aaLedgerDao().getExpenseByIdSync(p.expenseId)
                        if (local == null || p.updatedAt >= local.updatedAt) {
                            val entity = SplitExpenseEntity().apply {
                                expenseId = p.expenseId
                                this.ledgerId = ledgerId
                                totalAmount = p.totalAmount
                                title = p.title
                                category = p.category
                                subCategory = p.subCategory
                                note = p.note
                                payerId = p.payerId
                                splitMode = p.splitMode
                                sharesJson = p.sharesJson
                                expenseDate = p.expenseDate
                                updatedAt = p.updatedAt
                                isDeleted = p.isDeleted
                            }
                            db.aaLedgerDao().upsertExpense(entity)
                        }
                    }
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Skip corrupted/undecryptable op seq=${op.seq}", e)
            }
        }
    }

    private fun encryptMember(m: LedgerMemberEntity, secret: String): String {
        val payload = MemberPayload(
            memberId = m.memberId,
            nickname = m.nickname,
            updatedAt = m.updatedAt,
            isDeleted = m.isDeleted
        )
        return AaCrypto.encrypt(gson.toJson(payload), secret)
    }

    private fun encryptExpense(e: SplitExpenseEntity, secret: String): String {
        val payload = ExpensePayload(
            expenseId = e.expenseId,
            totalAmount = e.totalAmount,
            title = e.title,
            category = e.category,
            subCategory = e.subCategory,
            note = e.note,
            payerId = e.payerId,
            splitMode = e.splitMode,
            sharesJson = e.sharesJson,
            expenseDate = e.expenseDate,
            updatedAt = e.updatedAt,
            isDeleted = e.isDeleted
        )
        return AaCrypto.encrypt(gson.toJson(payload), secret)
    }

    private fun extractErrorMessage(code: Int, body: String): String {
        try {
            val obj = JsonParser.parseString(body).asJsonObject
            val err = obj.get("error")?.asString
            if (!err.isNullOrBlank()) return "HTTP $code: $err"
        } catch (_: Throwable) {
        }
        return "HTTP $code 请求失败"
    }

    /**
     * WebSocket Poke 实时监听会话：收到 {"type":"poke","seq":N} 后自动触发增量 Pull。
     */
    class PokeSession internal constructor(
        private val ws: WebSocket,
        private val pingTask: ScheduledFuture<*>?
    ) {
        fun close() {
            try {
                pingTask?.cancel(true)
            } catch (_: Throwable) {
            }
            try {
                ws.close(1000, "Activity paused")
            } catch (_: Throwable) {
            }
        }
    }

    fun connectPokeWebSocket(
        context: Context,
        ledger: LedgerEntity,
        onStateChanged: (WsState) -> Unit
    ): PokeSession? {
        if (!isLedgerSynced(ledger)) return null
        val appCtx = context.applicationContext
        val baseUrl = AaSyncConfig.getServerUrl(appCtx)
        if (baseUrl.isEmpty()) return null

        val wsBase = when {
            baseUrl.startsWith("https://", ignoreCase = true) -> "wss://" + baseUrl.substring(8)
            baseUrl.startsWith("http://", ignoreCase = true) -> "ws://" + baseUrl.substring(7)
            else -> "wss://$baseUrl"
        }
        val wsUrl = "$wsBase/room/${ledger.roomId}/ws"
        val request = Request.Builder()
            .url(wsUrl)
            .header("X-Room-Token", ledger.roomToken!!)
            .build()

        mainHandler.post { onStateChanged(WsState.CONNECTING) }

        var pingTask: ScheduledFuture<*>? = null
        val ws = httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                mainHandler.post { onStateChanged(WsState.CONNECTED) }
                // 边缘节点自动回复 ping -> pong，不唤醒 DO
                pingTask = pingScheduler.scheduleAtFixedRate({
                    try {
                        webSocket.send("ping")
                    } catch (_: Throwable) {
                    }
                }, 25, 25, TimeUnit.SECONDS)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (text == "pong") return
                try {
                    val obj = JsonParser.parseString(text).asJsonObject
                    if (obj.get("type")?.asString == "poke") {
                        val remoteSeq = obj.get("seq")?.asLong ?: 0L
                        syncExecutor.execute {
                            try {
                                val cur = AppDatabase.getDatabase(appCtx)
                                    .ledgerDao()
                                    .getLedgerByIdSync(ledger.id)
                                if (cur != null && remoteSeq > cur.lastSyncSeq) {
                                    pullOpsSync(appCtx, ledger.id)
                                }
                            } catch (e: Throwable) {
                                Log.w(TAG, "Pull after poke failed", e)
                            }
                        }
                    }
                } catch (_: Throwable) {
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                pingTask?.cancel(true)
                mainHandler.post { onStateChanged(WsState.DISCONNECTED) }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                pingTask?.cancel(true)
                mainHandler.post { onStateChanged(WsState.DISCONNECTED) }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                pingTask?.cancel(true)
                Log.w(TAG, "Poke WS failure: ${t.message}")
                mainHandler.post { onStateChanged(WsState.DISCONNECTED) }
            }
        })

        return PokeSession(ws, pingTask)
    }
}
