# BudgetApp AA 多人同步服务端（Cloudflare Workers + SQLite Durable Objects）

本目录为端到端加密（E2EE）AA 记账同步后端模板。**请勿将真实域名、密钥或 `wrangler.toml` 提交到 Git**（已在根 `.gitignore` 中屏蔽）。

## 快速部署步骤

1. 安装依赖：
   ```bash
   cd aa-sync-worker
   npm install
   ```
2. 复制配置模板并绑定你的自定义域名（国内直连建议不要使用 `*.workers.dev`）：
   ```bash
   cp wrangler.toml.example wrangler.toml
   ```
   编辑 `wrangler.toml`，取消 `routes` 注释并填入你的域名。
3. 设置服务端 HMAC 私钥（必填）：
   ```bash
   npx wrangler secret put SERVER_SECRET
   ```
4. （可选）若仅限小圈子建房，可设置建房口令（朋友扫码凭 `roomToken` 加入无需口令）：
   ```bash
   npx wrangler secret put CREATE_ROOM_PASSCODE
   ```
5. 部署上线：
   ```bash
   npm run deploy
   ```
6. 建议在 Cloudflare 控制台 -> Security -> WAF -> Rate limiting rules 添加规则：
   - 匹配 `URI Path equals /rooms` 且 `Method equals POST`
   - 限制单 IP 每小时最多 5 次请求，边缘节点零代码拦截恶意刷房。
