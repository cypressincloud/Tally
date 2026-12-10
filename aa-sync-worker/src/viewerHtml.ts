/**
 * 轻量 H5 只读页（零外部 CDN 依赖，微信 / iOS Safari 秒开）
 * - 密钥仅存在于 URL #k= 锚点中，绝不发送到服务器
 * - 使用浏览器原生 Web Crypto API (AES-256-GCM) 在本地完成端到端解密
 * - 复用同源 HTTP 增量拉取 + WebSocket Poke 实现实时刷新
 */
export const VIEWER_HTML = `<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="UTF-8" />
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no,viewport-fit=cover" />
<title>AA 账本 · 只读查看</title>
<style>
  :root {
    --bg: #f4f5f7;
    --card: #ffffff;
    --card-sub: #f0f2f5;
    --text: #1a1c1e;
    --text-sub: #6c727a;
    --primary: #3478f6;
    --primary-bg: rgba(52, 120, 246, 0.12);
    --green: #2e9e5b;
    --green-bg: rgba(46, 158, 91, 0.13);
    --orange: #e66a2c;
    --orange-bg: rgba(230, 106, 44, 0.13);
    --border: rgba(0, 0, 0, 0.06);
  }
  @media (prefers-color-scheme: dark) {
    :root {
      --bg: #0e0f12;
      --card: #1b1d22;
      --card-sub: #252830;
      --text: #f2f4f7;
      --text-sub: #9aa0a8;
      --primary: #5b9dff;
      --primary-bg: rgba(91, 157, 255, 0.18);
      --green: #46c478;
      --green-bg: rgba(70, 196, 120, 0.16);
      --orange: #ff864c;
      --orange-bg: rgba(255, 134, 76, 0.16);
      --border: rgba(255, 255, 255, 0.08);
    }
  }
  * { box-sizing: border-box; -webkit-tap-highlight-color: transparent; }
  body {
    margin: 0;
    background: var(--bg);
    color: var(--text);
    font-family: -apple-system, BlinkMacSystemFont, "PingFang SC", "Hiragino Sans GB", "Microsoft YaHei", sans-serif;
    padding: 14px 14px calc(28px + env(safe-area-inset-bottom));
    line-height: 1.45;
  }
  .container { max-width: 560px; margin: 0 auto; display: flex; flex-direction: column; gap: 12px; }
  .header { display: flex; align-items: center; justify-content: space-between; padding: 4px 2px; gap: 8px; }
  .title-wrap { min-width: 0; }
  .title { font-size: 22px; font-weight: 700; margin: 0; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  .subtitle { font-size: 12px; color: var(--text-sub); margin-top: 2px; display: flex; align-items: center; gap: 6px; }
  .dot { width: 7px; height: 7px; border-radius: 50%; background: var(--text-sub); display: inline-block; }
  .dot.online { background: var(--green); }
  .dot.err { background: var(--orange); }
  .card {
    background: var(--card);
    border-radius: 18px;
    padding: 15px 16px;
    border: 1px solid var(--border);
  }
  .overview-top { display: flex; justify-content: space-between; align-items: flex-start; gap: 10px; }
  .big-amount { font-size: 28px; font-weight: 700; letter-spacing: -0.5px; margin-top: 2px; }
  .tag {
    display: inline-block;
    font-size: 11px;
    font-weight: 600;
    padding: 3px 8px;
    border-radius: 7px;
    white-space: nowrap;
  }
  .tag-primary { background: var(--primary-bg); color: var(--primary); }
  .tag-green { background: var(--green-bg); color: var(--green); }
  .tag-orange { background: var(--orange-bg); color: var(--orange); }
  .tag-muted { background: var(--card-sub); color: var(--text-sub); }
  .metrics {
    display: grid;
    grid-template-columns: repeat(3, 1fr);
    gap: 8px;
    background: var(--card-sub);
    border-radius: 12px;
    padding: 10px 12px;
    margin-top: 12px;
  }
  .metric-label { font-size: 11px; color: var(--text-sub); }
  .metric-val { font-size: 15px; font-weight: 700; margin-top: 2px; }
  .btn-row { display: flex; gap: 8px; margin-top: 12px; }
  .btn {
    flex: 1;
    border: none;
    border-radius: 11px;
    padding: 9px 10px;
    font-size: 13px;
    font-weight: 600;
    cursor: pointer;
    background: var(--card-sub);
    color: var(--text);
    text-align: center;
    text-decoration: none;
  }
  .btn-primary { background: var(--primary-bg); color: var(--primary); }
  .section-head {
    display: flex;
    justify-content: space-between;
    align-items: center;
    padding: 2px 4px;
    font-size: 13px;
    color: var(--text-sub);
    font-weight: 500;
  }
  .chips { display: flex; flex-wrap: wrap; gap: 7px; margin-top: 8px; }
  .chip {
    border: 1px solid transparent;
    border-radius: 10px;
    padding: 6px 12px;
    font-size: 13px;
    background: var(--card-sub);
    color: var(--text);
    cursor: pointer;
    font-weight: 500;
  }
  .chip.active {
    background: var(--primary-bg);
    color: var(--primary);
    border-color: rgba(52, 120, 246, 0.35);
    font-weight: 600;
  }
  .tabs {
    display: flex;
    background: var(--card);
    border-radius: 14px;
    padding: 4px;
    border: 1px solid var(--border);
    gap: 4px;
  }
  .tab {
    flex: 1;
    border: none;
    background: transparent;
    color: var(--text-sub);
    font-size: 14px;
    font-weight: 600;
    padding: 8px 0;
    border-radius: 10px;
    cursor: pointer;
  }
  .tab.active { background: var(--primary-bg); color: var(--primary); }
  .expense-item {
    display: flex;
    justify-content: space-between;
    align-items: center;
    gap: 10px;
    background: var(--card);
    border-radius: 16px;
    padding: 13px 15px;
    border: 1px solid var(--border);
  }
  .exp-left { min-width: 0; flex: 1; }
  .exp-title-row { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; }
  .exp-title { font-size: 15px; font-weight: 600; }
  .exp-meta { font-size: 12px; color: var(--text-sub); margin-top: 4px; }
  .exp-right { text-align: right; flex-shrink: 0; }
  .exp-amt { font-size: 17px; font-weight: 700; }
  .settle-row {
    display: flex;
    justify-content: space-between;
    align-items: center;
    background: var(--card-sub);
    border-radius: 11px;
    padding: 10px 12px;
    margin-top: 8px;
  }
  .transfer-row {
    display: flex;
    justify-content: space-between;
    align-items: center;
    background: var(--primary-bg);
    border-radius: 11px;
    padding: 10px 12px;
    margin-top: 8px;
    font-weight: 600;
  }
  .empty { text-align: center; color: var(--text-sub); padding: 26px 12px; font-size: 14px; }
  .error-box {
    background: var(--orange-bg);
    color: var(--orange);
    border-radius: 14px;
    padding: 14px 16px;
    font-size: 13px;
    line-height: 1.6;
  }
  .toast {
    position: fixed;
    left: 50%;
    bottom: 36px;
    transform: translateX(-50%);
    background: rgba(20, 22, 26, 0.9);
    color: #fff;
    padding: 9px 16px;
    border-radius: 999px;
    font-size: 13px;
    opacity: 0;
    pointer-events: none;
    transition: opacity 0.2s;
    z-index: 99;
  }
  .toast.show { opacity: 1; }
  .footer { text-align: center; font-size: 11px; color: var(--text-sub); padding: 8px 4px; }
</style>
</head>
<body>
<div class="container">
  <div class="header">
    <div class="title-wrap">
      <h1 class="title" id="ledgerTitle">AA 账本</h1>
      <div class="subtitle">
        <span class="dot" id="statusDot"></span>
        <span id="statusText">正在本地解密...</span>
      </div>
    </div>
    <span class="tag tag-primary">E2EE 只读</span>
  </div>

  <div id="errorBox" class="error-box" style="display:none;"></div>

  <div id="mainContent" style="display:none;">
    <div class="card">
      <div class="overview-top">
        <div>
          <div class="metric-label">行程累计支出</div>
          <div class="big-amount" id="totalAmount">¥0</div>
        </div>
        <div style="text-align:right;">
          <span class="tag tag-orange">端到端本地解密</span>
          <div class="metric-label" style="margin-top:6px;" id="countSummary">0 位成员 · 0 笔账单</div>
        </div>
      </div>

      <div style="margin-top:12px;">
        <div class="metric-label">选择你的身份（切换应收 / 应付视角）</div>
        <div class="chips" id="memberChips"></div>
      </div>

      <div class="metrics">
        <div>
          <div class="metric-label" id="myPaidLabel">我垫付</div>
          <div class="metric-val" id="myPaidVal">¥0</div>
        </div>
        <div>
          <div class="metric-label">个人应摊</div>
          <div class="metric-val" id="myShareVal">¥0</div>
        </div>
        <div>
          <div class="metric-label" id="myNetLabel">已结平</div>
          <div class="metric-val" id="myNetVal">¥0</div>
        </div>
      </div>

      <div class="btn-row">
        <button class="btn btn-primary" id="btnCopyInvite">复制口令加入 App</button>
        <button class="btn" id="btnRefresh">刷新数据</button>
      </div>
    </div>

    <div class="tabs" style="margin-top:12px;">
      <button class="tab active" id="tabBills">行程账单</button>
      <button class="tab" id="tabSettle">AA 结算</button>
    </div>

    <div id="billsSection" style="display:flex;flex-direction:column;gap:10px;margin-top:12px;"></div>

    <div id="settleSection" style="display:none;flex-direction:column;gap:12px;margin-top:12px;">
      <div class="card">
        <div class="section-head" style="padding:0;">
          <span>最少转账方案</span>
          <button class="btn btn-primary" id="btnCopySettle" style="flex:none;padding:4px 10px;font-size:12px;">复制清单</button>
        </div>
        <div id="transferList"></div>
      </div>
      <div class="card">
        <div class="section-head" style="padding:0;"><span>成员收支汇总</span></div>
        <div id="balanceList"></div>
      </div>
    </div>

    <div class="footer">
      密钥仅保存在当前链接 # 锚点中并在本机解密，云端不存储明文 · 已装 App 可复制口令参与记账
    </div>
  </div>
</div>
<div class="toast" id="toast"></div>

<script>
(function() {
  const $ = (id) => document.getElementById(id);
  const state = {
    roomId: "",
    roomToken: "",
    roomSecret: "",
    ledgerName: "AA 账本",
    aesKey: null,
    lastSeq: 0,
    members: new Map(),
    expenses: new Map(),
    myMemberId: "",
    activeTab: "bills",
    ws: null,
    pingTimer: null,
    reconnectTimer: null,
    pulling: false,
  };

  function showToast(msg) {
    const el = $("toast");
    el.textContent = msg;
    el.classList.add("show");
    clearTimeout(el._t);
    el._t = setTimeout(() => el.classList.remove("show"), 2200);
  }

  function showError(msg) {
    const box = $("errorBox");
    box.textContent = msg;
    box.style.display = "block";
    $("statusDot").className = "dot err";
    $("statusText").textContent = "加载失败";
  }

  function setStatus(text, mode) {
    $("statusText").textContent = text;
    $("statusDot").className = "dot" + (mode ? " " + mode : "");
  }

  function formatCents(cents) {
    const neg = cents < 0;
    const abs = Math.abs(Math.round(cents));
    const y = Math.floor(abs / 100);
    const r = abs % 100;
    let s = "";
    if (r === 0) s = String(y);
    else if (r % 10 === 0) s = y + "." + (r / 10);
    else s = y + "." + String(r).padStart(2, "0");
    return (neg ? "-" : "") + s;
  }

  function formatTime(ms) {
    if (!ms) return "";
    const d = new Date(ms);
    const mm = String(d.getMonth() + 1).padStart(2, "0");
    const dd = String(d.getDate()).padStart(2, "0");
    const hh = String(d.getHours()).padStart(2, "0");
    const mi = String(d.getMinutes()).padStart(2, "0");
    return mm + "-" + dd + " " + hh + ":" + mi;
  }

  function base64UrlToBytes(str) {
    let b64 = str.trim().replace(/-/g, "+").replace(/_/g, "/");
    while (b64.length % 4 !== 0) b64 += "=";
    const bin = atob(b64);
    const out = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
    return out;
  }

  function base64ToBytes(str) {
    const bin = atob(str.trim());
    const out = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
    return out;
  }

  async function decryptPayload(b64) {
    const combined = base64ToBytes(b64);
    if (combined.length <= 12) throw new Error("密文长度异常");
    const iv = combined.slice(0, 12);
    const ciphertext = combined.slice(12);
    const plainBuf = await crypto.subtle.decrypt(
      { name: "AES-GCM", iv },
      state.aesKey,
      ciphertext
    );
    return new TextDecoder().decode(plainBuf);
  }

  function parseShares(jsonStr) {
    try {
      const obj = JSON.parse(jsonStr || "{}");
      return obj && typeof obj === "object" ? obj : {};
    } catch (_) {
      return {};
    }
  }

  function splitModeLabel(mode) {
    if (mode === "EXACT") return "按金额";
    if (mode === "WEIGHT") return "按权重";
    return "均摊";
  }

  function escapeHtml(str) {
    return String(str || "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
  }

  function calculateSettlement() {
    const nameMap = new Map();
    const paidMap = new Map();
    const shareMap = new Map();

    for (const m of state.members.values()) {
      nameMap.set(m.memberId, m.nickname || "成员");
      if (!m.isDeleted) {
        if (!paidMap.has(m.memberId)) paidMap.set(m.memberId, 0);
        if (!shareMap.has(m.memberId)) shareMap.set(m.memberId, 0);
      }
    }

    let totalExpenseCents = 0;
    for (const exp of state.expenses.values()) {
      if (exp.isDeleted || !exp.totalAmount || exp.totalAmount <= 0) continue;
      totalExpenseCents += exp.totalAmount;
      paidMap.set(exp.payerId, (paidMap.get(exp.payerId) || 0) + exp.totalAmount);
      if (!nameMap.has(exp.payerId)) nameMap.set(exp.payerId, "已退成员");
      const shares = parseShares(exp.sharesJson);
      for (const [mid, val] of Object.entries(shares)) {
        const c = Number(val) || 0;
        if (c <= 0) continue;
        shareMap.set(mid, (shareMap.get(mid) || 0) + c);
        if (!nameMap.has(mid)) nameMap.set(mid, "已退成员");
      }
    }

    const allIds = new Set([...paidMap.keys(), ...shareMap.keys()]);
    const balances = Array.from(allIds).map((mid) => {
      const paid = paidMap.get(mid) || 0;
      const share = shareMap.get(mid) || 0;
      return {
        memberId: mid,
        nickname: nameMap.get(mid) || "成员",
        paidCents: paid,
        shareCents: share,
        netCents: paid - share,
      };
    }).sort((a, b) => b.netCents - a.netCents);

    const creditors = balances
      .filter((b) => b.netCents > 0)
      .map((b) => ({ id: b.memberId, name: b.nickname, amount: b.netCents }));
    const debtors = balances
      .filter((b) => b.netCents < 0)
      .map((b) => ({ id: b.memberId, name: b.nickname, amount: -b.netCents }));

    const transfers = [];
    while (creditors.length > 0 && debtors.length > 0) {
      creditors.sort((a, b) => b.amount - a.amount);
      debtors.sort((a, b) => b.amount - a.amount);
      const c = creditors[0];
      const d = debtors[0];
      const amt = Math.min(c.amount, d.amount);
      if (amt > 0) {
        transfers.push({ fromName: d.name, toName: c.name, amountCents: amt });
      }
      c.amount -= amt;
      d.amount -= amt;
      if (c.amount <= 0) creditors.shift();
      if (d.amount <= 0) debtors.shift();
    }

    return { totalExpenseCents, balances, transfers, nameMap };
  }

  function render() {
    const activeMembers = Array.from(state.members.values())
      .filter((m) => !m.isDeleted)
      .sort((a, b) => (a.updatedAt || 0) - (b.updatedAt || 0));

    const activeExpenses = Array.from(state.expenses.values())
      .filter((e) => !e.isDeleted)
      .sort((a, b) => (b.expenseDate || 0) - (a.expenseDate || 0) || (b.updatedAt || 0) - (a.updatedAt || 0));

    if (!state.myMemberId || !state.members.has(state.myMemberId)) {
      const saved = localStorage.getItem("aa_viewer_me_" + state.roomId) || "";
      if (saved && activeMembers.some((m) => m.memberId === saved)) {
        state.myMemberId = saved;
      } else if (activeMembers.length > 0) {
        state.myMemberId = activeMembers[0].memberId;
      }
    }

    const settle = calculateSettlement();
    $("totalAmount").textContent = "¥" + formatCents(settle.totalExpenseCents);
    $("countSummary").textContent = activeMembers.length + " 位成员 · " + activeExpenses.length + " 笔账单";

    // 成员视角选择胶囊
    const chipsEl = $("memberChips");
    chipsEl.innerHTML = "";
    activeMembers.forEach((m) => {
      const btn = document.createElement("button");
      btn.className = "chip" + (m.memberId === state.myMemberId ? " active" : "");
      btn.textContent = m.nickname || "成员";
      btn.onclick = () => {
        state.myMemberId = m.memberId;
        try { localStorage.setItem("aa_viewer_me_" + state.roomId, m.memberId); } catch (_) {}
        render();
      };
      chipsEl.appendChild(btn);
    });

    const myBal = settle.balances.find((b) => b.memberId === state.myMemberId);
    const myName = (myBal && myBal.nickname) || (activeMembers[0] && activeMembers[0].nickname) || "我";
    const myPaid = myBal ? myBal.paidCents : 0;
    const myShare = myBal ? myBal.shareCents : 0;
    const myNet = myBal ? myBal.netCents : 0;

    $("myPaidLabel").textContent = myName + "垫付";
    $("myPaidVal").textContent = "¥" + formatCents(myPaid);
    $("myShareVal").textContent = "¥" + formatCents(myShare);
    if (myNet > 0) {
      $("myNetLabel").textContent = "净应收";
      $("myNetVal").textContent = "¥" + formatCents(myNet);
      $("myNetVal").style.color = "var(--green)";
    } else if (myNet < 0) {
      $("myNetLabel").textContent = "净应付";
      $("myNetVal").textContent = "¥" + formatCents(-myNet);
      $("myNetVal").style.color = "var(--orange)";
    } else {
      $("myNetLabel").textContent = "已结平";
      $("myNetVal").textContent = "¥0";
      $("myNetVal").style.color = "var(--text-sub)";
    }

    // 渲染账单列表
    const billsEl = $("billsSection");
    if (activeExpenses.length === 0) {
      billsEl.innerHTML = '<div class="card empty">暂无 AA 账单，等待房主或伙伴记账...</div>';
    } else {
      billsEl.innerHTML = activeExpenses.map((exp) => {
        const shares = parseShares(exp.sharesJson);
        const myShareCents = Number(shares[state.myMemberId] || 0);
        let badgeCls = "tag-muted";
        let badgeText = "未参与";
        if (exp.payerId === state.myMemberId) {
          const rec = exp.totalAmount - myShareCents;
          if (rec > 0) {
            badgeCls = "tag-green";
            badgeText = "应收 ¥" + formatCents(rec);
          } else {
            badgeCls = "tag-muted";
            badgeText = "全额自付";
          }
        } else if (myShareCents > 0) {
          badgeCls = "tag-orange";
          badgeText = "应付 ¥" + formatCents(myShareCents);
        }
        const payerName = settle.nameMap.get(exp.payerId) || "成员";
        const catText = exp.subCategory ? (exp.category + " · " + exp.subCategory) : (exp.category || "其他");
        const count = Object.keys(shares).length;
        const meta = payerName + "买单 · " + count + "人" + splitModeLabel(exp.splitMode) + " · " + formatTime(exp.expenseDate);
        const noteHtml = exp.note ? ('<div class="exp-meta">' + escapeHtml(exp.note) + '</div>') : "";
        return '<div class="expense-item">' +
          '<div class="exp-left">' +
            '<div class="exp-title-row">' +
              '<span class="exp-title">' + escapeHtml(exp.title || exp.category || "账单") + '</span>' +
              '<span class="tag tag-muted">' + escapeHtml(catText) + '</span>' +
            '</div>' +
            '<div class="exp-meta">' + escapeHtml(meta) + '</div>' +
            noteHtml +
          '</div>' +
          '<div class="exp-right">' +
            '<div class="exp-amt">¥' + formatCents(exp.totalAmount) + '</div>' +
            '<div style="margin-top:4px;"><span class="tag ' + badgeCls + '">' + escapeHtml(badgeText) + '</span></div>' +
          '</div>' +
        '</div>';
      }).join("");
    }

    // 渲染结算方案
    const trEl = $("transferList");
    if (settle.transfers.length === 0) {
      trEl.innerHTML = '<div class="empty" style="padding:14px 0;color:var(--green);">所有成员已结平，无需转账</div>';
    } else {
      trEl.innerHTML = settle.transfers.map((t) =>
        '<div class="transfer-row">' +
          '<span>' + escapeHtml(t.fromName) + '  →  ' + escapeHtml(t.toName) + '</span>' +
          '<span style="color:var(--primary);">¥' + formatCents(t.amountCents) + '</span>' +
        '</div>'
      ).join("");
    }

    const balEl = $("balanceList");
    balEl.innerHTML = settle.balances.map((b) => {
      let cls = "var(--text-sub)";
      let text = "已结平";
      if (b.netCents > 0) { cls = "var(--green)"; text = "应收 ¥" + formatCents(b.netCents); }
      else if (b.netCents < 0) { cls = "var(--orange)"; text = "应付 ¥" + formatCents(-b.netCents); }
      return '<div class="settle-row">' +
        '<div>' +
          '<div style="font-size:14px;font-weight:600;">' + escapeHtml(b.nickname) + (b.memberId === state.myMemberId ? ' (我)' : '') + '</div>' +
          '<div class="metric-label">垫付 ¥' + formatCents(b.paidCents) + ' · 应摊 ¥' + formatCents(b.shareCents) + '</div>' +
        '</div>' +
        '<div style="font-size:13px;font-weight:700;color:' + cls + ';">' + text + '</div>' +
      '</div>';
    }).join("");

    $("btnCopySettle").onclick = () => {
      const lines = ["【" + state.ledgerName + " AA 结算清单】", "行程总支出：¥" + formatCents(settle.totalExpenseCents)];
      if (settle.transfers.length === 0) lines.push("所有成员已结平，无需转账");
      else settle.transfers.forEach((t) => lines.push(t.fromName + " → " + t.toName + " ¥" + formatCents(t.amountCents)));
      copyText(lines.join("\\n"), "已复制结算清单");
    };
  }

  async function pullOps() {
    if (state.pulling) return;
    state.pulling = true;
    try {
      while (true) {
        const resp = await fetch(
          location.origin + "/room/" + encodeURIComponent(state.roomId) + "/ops?since=" + state.lastSeq,
          { headers: { "X-Room-Token": state.roomToken } }
        );
        if (!resp.ok) {
          throw new Error("HTTP " + resp.status + " 鉴权或房间无效");
        }
        const data = await resp.json();
        const ops = Array.isArray(data.ops) ? data.ops : [];
        let maxSeq = state.lastSeq;
        for (const op of ops) {
          if (op.seq > maxSeq) maxSeq = op.seq;
          try {
            const plain = await decryptPayload(op.payload);
            const obj = JSON.parse(plain);
            if (op.entityType === "MEMBER" && obj.memberId) {
              const prev = state.members.get(obj.memberId);
              if (!prev || (obj.updatedAt || 0) >= (prev.updatedAt || 0)) {
                state.members.set(obj.memberId, obj);
              }
            } else if (op.entityType === "EXPENSE" && obj.expenseId) {
              const prev = state.expenses.get(obj.expenseId);
              if (!prev || (obj.updatedAt || 0) >= (prev.updatedAt || 0)) {
                state.expenses.set(obj.expenseId, obj);
              }
            }
          } catch (_) {
            // 跳过单条损坏或密钥不匹配的记录
          }
        }
        const latest = Number(data.latestSeq || maxSeq);
        state.lastSeq = Math.max(maxSeq, ops.length === 0 ? latest : maxSeq);
        if (ops.length === 0 || state.lastSeq >= latest) break;
      }
      $("mainContent").style.display = "block";
      $("errorBox").style.display = "none";
      render();
    } finally {
      state.pulling = false;
    }
  }

  function connectWs() {
    if (state.ws) {
      try { state.ws.close(); } catch (_) {}
      state.ws = null;
    }
    clearInterval(state.pingTimer);
    clearTimeout(state.reconnectTimer);

    const proto = location.protocol === "https:" ? "wss:" : "ws:";
    const url = proto + "//" + location.host + "/room/" + encodeURIComponent(state.roomId) +
      "/ws?t=" + encodeURIComponent(state.roomToken);
    setStatus("正在连接实时同步...", "");

    try {
      const ws = new WebSocket(url);
      state.ws = ws;
      ws.onopen = () => {
        setStatus("已连接实时同步 · Seq #" + state.lastSeq, "online");
        state.pingTimer = setInterval(() => {
          if (ws.readyState === WebSocket.OPEN) {
            try { ws.send("ping"); } catch (_) {}
          }
        }, 25000);
      };
      ws.onmessage = (ev) => {
        if (ev.data === "pong") return;
        try {
          const msg = JSON.parse(ev.data);
          if (msg && msg.type === "poke" && Number(msg.seq || 0) > state.lastSeq) {
            pullOps().then(() => {
              setStatus("已连接实时同步 · Seq #" + state.lastSeq, "online");
            }).catch(() => {});
          }
        } catch (_) {}
      };
      ws.onclose = () => {
        clearInterval(state.pingTimer);
        setStatus("实时通道已断开，将自动重连...", "");
        state.reconnectTimer = setTimeout(connectWs, 5000);
      };
      ws.onerror = () => {
        try { ws.close(); } catch (_) {}
      };
    } catch (_) {
      setStatus("实时通道不可用，可点击刷新", "");
    }
  }

  function copyText(text, tip) {
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text).then(() => showToast(tip)).catch(() => fallbackCopy(text, tip));
    } else {
      fallbackCopy(text, tip);
    }
  }

  function fallbackCopy(text, tip) {
    const ta = document.createElement("textarea");
    ta.value = text;
    ta.style.position = "fixed";
    ta.style.opacity = "0";
    document.body.appendChild(ta);
    ta.select();
    try { document.execCommand("copy"); showToast(tip); } catch (_) { showToast("复制失败，请手动复制地址栏链接"); }
    document.body.removeChild(ta);
  }

  $("tabBills").onclick = () => {
    state.activeTab = "bills";
    $("tabBills").classList.add("active");
    $("tabSettle").classList.remove("active");
    $("billsSection").style.display = "flex";
    $("settleSection").style.display = "none";
  };

  $("tabSettle").onclick = () => {
    state.activeTab = "settle";
    $("tabSettle").classList.add("active");
    $("tabBills").classList.remove("active");
    $("billsSection").style.display = "none";
    $("settleSection").style.display = "flex";
  };

  $("btnRefresh").onclick = () => {
    pullOps().then(() => {
      setStatus("已刷新 · Seq #" + state.lastSeq, "online");
      showToast("已同步最新账单");
    }).catch((e) => showToast("刷新失败：" + e.message));
  };

  $("btnCopyInvite").onclick = () => {
    copyText(location.href, "已复制邀请口令，打开 App 粘贴即可加入");
  };

  document.addEventListener("visibilitychange", () => {
    if (document.visibilityState === "visible" && state.aesKey) {
      pullOps().catch(() => {});
    }
  });

  async function init() {
    if (!window.crypto || !crypto.subtle) {
      showError("当前浏览器不支持 Web Crypto 端到端解密，请使用 HTTPS 打开或切换系统浏览器。");
      return;
    }
    const params = new URLSearchParams(location.search);
    state.roomId = (params.get("r") || "").trim();
    state.roomToken = (params.get("t") || "").trim();
    state.ledgerName = (params.get("n") || "AA 账本").trim() || "AA 账本";

    const hash = (location.hash || "").replace(/^#/, "");
    const hashParams = new URLSearchParams(hash);
    state.roomSecret = (hashParams.get("k") || "").trim();

    $("ledgerTitle").textContent = state.ledgerName;
    document.title = state.ledgerName + " · AA 账本";

    if (!state.roomId || !state.roomToken || !state.roomSecret) {
      showError("邀请链接不完整（缺少房间参数或 #k= 解密密钥），请让房主重新分享二维码或完整链接。");
      return;
    }

    try {
      const keyBytes = base64UrlToBytes(state.roomSecret);
      if (keyBytes.length !== 32) throw new Error("密钥长度无效");
      state.aesKey = await crypto.subtle.importKey(
        "raw",
        keyBytes,
        { name: "AES-GCM" },
        false,
        ["decrypt"]
      );
      await pullOps();
      connectWs();
    } catch (e) {
      showError("无法加载或解密账单：" + (e && e.message ? e.message : String(e)));
    }
  }

  init();
})();
</script>
</body>
</html>`;
