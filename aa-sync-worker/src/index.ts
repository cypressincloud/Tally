import { DurableObject } from "cloudflare:workers";
import { VIEWER_HTML } from "./viewerHtml";

export interface Env {
  AA_ROOM: DurableObjectNamespace;
  SERVER_SECRET: string;
  CREATE_ROOM_PASSCODE?: string;
  POW_DIFFICULTY?: string;
}

const MAX_PAYLOAD_BYTES = 4096;
const MAX_ROOM_OPS = 2000;
const MAX_ROOM_WS = 30;
const MAX_WRITES_PER_MINUTE = 60;
const ROOM_TTL_MS = 90 * 24 * 60 * 60 * 1000; // 90 天无活动自动销毁
const POW_WINDOW_MS = 5 * 60 * 1000; // PoW challenge 有效期 5 分钟

const CORS_HEADERS: Record<string, string> = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, X-Room-Token, X-Create-Passcode",
};

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      ...CORS_HEADERS,
    },
  });
}

function bytesToHex(bytes: Uint8Array): string {
  let out = "";
  for (let i = 0; i < bytes.length; i++) {
    out += bytes[i].toString(16).padStart(2, "0");
  }
  return out;
}

function timingSafeEqual(a: string, b: string): boolean {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

async function computeHmacHex(secret: string, message: string): Promise<string> {
  const enc = new TextEncoder();
  const key = await crypto.subtle.importKey(
    "raw",
    enc.encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const sig = await crypto.subtle.sign("HMAC", key, enc.encode(message));
  return bytesToHex(new Uint8Array(sig));
}

async function sha256Hex(input: string): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(input));
  return bytesToHex(new Uint8Array(digest));
}

async function verifyPow(challenge: string, nonce: string, difficulty: number): Promise<boolean> {
  if (!challenge || !nonce || challenge.length > 128 || nonce.length > 64) {
    return false;
  }
  const parts = challenge.split(":");
  const ts = Number(parts[0]);
  if (!Number.isFinite(ts) || Math.abs(Date.now() - ts) > POW_WINDOW_MS) {
    return false;
  }
  const hash = await sha256Hex(`${challenge}:${nonce}`);
  const prefix = "0".repeat(Math.max(1, Math.min(difficulty, 6)));
  return hash.startsWith(prefix);
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }

    const url = new URL(request.url);
    const path = url.pathname;

    // 健康检查
    if (request.method === "GET" && path === "/health") {
      return jsonResponse({ ok: true, service: "budgetapp-aa-sync" });
    }

    // 轻量 H5 只读页（微信 / iOS 浏览器扫码直接打开，#k= 密钥仅在前端本地解密，绝不发往服务器）
    if (request.method === "GET" && (path === "/join" || path === "/join/")) {
      return new Response(VIEWER_HTML, {
        status: 200,
        headers: {
          "Content-Type": "text/html; charset=utf-8",
          "Cache-Control": "no-store",
        },
      });
    }

    if (!env.SERVER_SECRET) {
      return jsonResponse({ error: "SERVER_SECRET not configured" }, 500);
    }

    // 1. 独立建房接口：POST /rooms（PoW + 可选建房口令 -> 签发 roomId 与 HMAC roomToken）
    if (request.method === "POST" && path === "/rooms") {
      const requiredPasscode = (env.CREATE_ROOM_PASSCODE || "").trim();
      if (requiredPasscode.length > 0) {
        const provided = (request.headers.get("X-Create-Passcode") || "").trim();
        if (!timingSafeEqual(provided, requiredPasscode)) {
          return jsonResponse({ error: "Invalid create room passcode" }, 403);
        }
      }

      let body: { challenge?: string; nonce?: string } = {};
      try {
        body = (await request.json()) as { challenge?: string; nonce?: string };
      } catch {
        return jsonResponse({ error: "Invalid JSON body" }, 400);
      }

      const difficulty = Number(env.POW_DIFFICULTY || "4") || 4;
      const powOk = await verifyPow(body.challenge || "", body.nonce || "", difficulty);
      if (!powOk) {
        return jsonResponse({ error: "Invalid or expired PoW" }, 403);
      }

      const randomBytes = new Uint8Array(16);
      crypto.getRandomValues(randomBytes);
      const roomId = bytesToHex(randomBytes);
      const roomToken = await computeHmacHex(env.SERVER_SECRET, roomId);
      return jsonResponse({ roomId, roomToken }, 200);
    }

    // 2. 房间读写与 WebSocket：/room/{roomId}/ops 或 /room/{roomId}/ws
    const match = path.match(/^\/room\/([a-zA-Z0-9_-]{8,64})\/(ops|ws)$/);
    if (!match) {
      return jsonResponse({ error: "Not found" }, 404);
    }

    const roomId = match[1];
    const action = match[2];

    // Worker 入口内存校验 HMAC，不通过直接 403，绝不唤醒 Durable Object
    const token =
      request.headers.get("X-Room-Token") ||
      (action === "ws" ? url.searchParams.get("t") || "" : "");
    if (!token) {
      return jsonResponse({ error: "Missing X-Room-Token" }, 403);
    }
    const expectedToken = await computeHmacHex(env.SERVER_SECRET, roomId);
    if (!timingSafeEqual(token.toLowerCase(), expectedToken.toLowerCase())) {
      return jsonResponse({ error: "Forbidden" }, 403);
    }

    const id = env.AA_ROOM.idFromName(roomId);
    const stub = env.AA_ROOM.get(id);
    return stub.fetch(request);
  },
};

export class AaRoomDurableObject extends DurableObject {
  private writeTimestamps: number[] = [];

  constructor(ctx: DurableObjectState, env: Env) {
    super(ctx, env);
    // 边缘节点直接回复心跳，不唤醒 DO
    this.ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair("ping", "pong"));
    this.ctx.blockConcurrencyWhile(async () => {
      this.ctx.storage.sql.exec(`
        CREATE TABLE IF NOT EXISTS ops (
          seq INTEGER PRIMARY KEY AUTOINCREMENT,
          op_id TEXT UNIQUE NOT NULL,
          entity_type TEXT NOT NULL,
          entity_id TEXT NOT NULL,
          payload TEXT NOT NULL,
          created_at INTEGER NOT NULL
        );
      `);
    });
  }

  async fetch(request: Request): Promise<Response> {
    const url = new URL(request.url);
    if (url.pathname.endsWith("/ws")) {
      return this.handleWebSocket(request);
    }
    if (url.pathname.endsWith("/ops")) {
      if (request.method === "GET") {
        return this.handlePullOps(url);
      }
      if (request.method === "POST") {
        return this.handlePushOp(request);
      }
    }
    return jsonResponse({ error: "Method not allowed" }, 405);
  }

  private handleWebSocket(request: Request): Response {
    const upgradeHeader = request.headers.get("Upgrade");
    if (!upgradeHeader || upgradeHeader.toLowerCase() !== "websocket") {
      return jsonResponse({ error: "Expected WebSocket upgrade" }, 426);
    }

    const activeSockets = this.ctx.getWebSockets();
    if (activeSockets.length >= MAX_ROOM_WS) {
      return jsonResponse({ error: "Room WebSocket connection limit reached" }, 429);
    }

    const pair = new WebSocketPair();
    const [client, server] = Object.values(pair);
    this.ctx.acceptWebSocket(server);
    return new Response(null, { status: 101, webSocket: client });
  }

  private handlePullOps(url: URL): Response {
    const sinceRaw = Number(url.searchParams.get("since") || "0");
    const since = Number.isFinite(sinceRaw) && sinceRaw > 0 ? Math.floor(sinceRaw) : 0;

    const rows = this.ctx.storage.sql
      .exec(
        "SELECT seq, op_id, entity_type, entity_id, payload, created_at FROM ops WHERE seq > ? ORDER BY seq ASC LIMIT 500",
        since
      )
      .toArray();

    const maxRow = this.ctx.storage.sql
      .exec("SELECT COALESCE(MAX(seq), 0) AS latest_seq FROM ops")
      .one();
    const latestSeq = Number(maxRow?.latest_seq ?? 0);

    return jsonResponse({
      latestSeq,
      ops: rows.map((r) => ({
        seq: Number(r.seq),
        opId: String(r.op_id),
        entityType: String(r.entity_type),
        entityId: String(r.entity_id),
        payload: String(r.payload),
        createdAt: Number(r.created_at),
      })),
    });
  }

  private async handlePushOp(request: Request): Promise<Response> {
    const now = Date.now();
    // 单房每分钟最多写入 60 次
    this.writeTimestamps = this.writeTimestamps.filter((ts) => now - ts < 60_000);
    if (this.writeTimestamps.length >= MAX_WRITES_PER_MINUTE) {
      return jsonResponse({ error: "Room write rate limit exceeded" }, 429);
    }

    let body: {
      opId?: string;
      entityType?: string;
      entityId?: string;
      payload?: string;
    };
    try {
      body = (await request.json()) as typeof body;
    } catch {
      return jsonResponse({ error: "Invalid JSON body" }, 400);
    }

    const opId = (body.opId || "").trim();
    const entityType = (body.entityType || "").trim();
    const entityId = (body.entityId || "").trim();
    const payload = body.payload || "";

    if (!opId || !entityType || !entityId || !payload) {
      return jsonResponse({ error: "Missing required fields" }, 400);
    }
    if (new TextEncoder().encode(payload).byteLength > MAX_PAYLOAD_BYTES) {
      return jsonResponse({ error: "Payload exceeds 4KB limit" }, 413);
    }

    // 幂等去重：op_id 已存在则直接返回原 seq
    const existing = this.ctx.storage.sql
      .exec("SELECT seq FROM ops WHERE op_id = ? LIMIT 1", opId)
      .toArray();
    if (existing.length > 0) {
      return jsonResponse({ seq: Number(existing[0].seq), duplicate: true });
    }

    // 单房总条数硬上限：2000 条
    const countRow = this.ctx.storage.sql.exec("SELECT COUNT(*) AS cnt FROM ops").one();
    if (Number(countRow?.cnt ?? 0) >= MAX_ROOM_OPS) {
      return jsonResponse({ error: "Room op quota exceeded (max 2000)" }, 403);
    }

    this.ctx.storage.sql.exec(
      "INSERT INTO ops (op_id, entity_type, entity_id, payload, created_at) VALUES (?, ?, ?, ?, ?)",
      opId,
      entityType,
      entityId,
      payload,
      now
    );
    const inserted = this.ctx.storage.sql
      .exec("SELECT seq FROM ops WHERE op_id = ? LIMIT 1", opId)
      .one();
    const seq = Number(inserted?.seq ?? 0);

    this.writeTimestamps.push(now);

    // 重置 90 天自动回收闹钟
    await this.ctx.storage.setAlarm(now + ROOM_TTL_MS);

    // 通过 Hibernation API 动态获取所有在线 WebSocket 广播 Poke
    const pokeMsg = JSON.stringify({ type: "poke", seq });
    for (const ws of this.ctx.getWebSockets()) {
      try {
        ws.send(pokeMsg);
      } catch {
        // 忽略已断开的连接
      }
    }

    return jsonResponse({ seq, duplicate: false });
  }

  async webSocketMessage(_ws: WebSocket, _message: string | ArrayBuffer): Promise<void> {
    // 业务数据全部走 HTTP 增量日志，WebSocket 仅用于服务端下发 poke；ping/pong 已由边缘节点自动回复
  }

  async webSocketClose(ws: WebSocket, code: number, reason: string): Promise<void> {
    try {
      ws.close(code, reason);
    } catch {
      // ignore
    }
  }

  async alarm(): Promise<void> {
    for (const ws of this.ctx.getWebSockets()) {
      try {
        ws.close(1000, "Room expired after 90 days of inactivity");
      } catch {
        // ignore
      }
    }
    try {
      this.ctx.storage.sql.exec("DROP TABLE IF EXISTS ops");
    } catch {
      // ignore
    }
    await this.ctx.storage.deleteAll();
  }
}
