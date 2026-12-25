# 每日匿名活跃安装统计

Cloudflare Pages Functions + D1。安卓端在第一次新版使用时告知统计用途，默认参与，用户可立即关闭或在设置关闭。首次前台使用按北京时间日期生成一个仅当日有效的随机去重码；成功一次后不再发送，版本变化可以再次报告但不重复计安装数，网络失败最多三次尝试。没有后台统计服务、固定设备标识、校园账号、Cookie、成绩或作业内容。

接收端只接受 day、64 位随机十六进制 token 和 version 三个 JSON 字段，不存 IP、精确访问时间、请求日志或个人信息。当天及前两天的去重明细按小时清理，90 天每日各版本数量保留。日活是近似安装数，不是真实人数；公开入口不能保证抵抗所有人为重复或虚假请求。运营面板仅向持有独立管理令牌的人提供汇总。

- Pages：HTTPS /api/daily、/api/admin/stats、/health；公开首页是管理面板。
- Worker：仅负责定时清理，关闭 workers.dev 和预览路由。
- D1：运行 schema.sql；管理令牌仅通过 Wrangler secret 配置，绝不放进源码、APK 或公开 URL。
- 公开公告和应用更新使用单独的签名 GitHub 配置，统计关闭不影响更新。

## 自行部署
1. 在自己的 Cloudflare Free 账户创建 D1 数据库，写入 schema.sql。
2. 将数据库 ID 填入自己的 Worker 和 Pages 配置副本；Worker 部署为仅 Cron，禁用日志。
3. 将 worker.mjs 另存为 Pages 输出目录内的 _worker.js，并复制 public/ 中的三个静态资源；Pages Functions 绑定同一 DB。
4. 对 Pages 设置 ADMIN_TOKEN 强随机秘密，部署后验证 /health 返回 ready:true，管理接口拒绝无令牌请求。
5. res/values/operations.xml 的 stats_url 可设置自有 HTTPS /api/daily 地址；空值完全禁用统计。
6. node --test worker.test.mjs 验证合并计数、拒绝多余字段、认证隔离、明细清理。

托管平台本身处理建立网络连接所需的元数据；本项目的统计接口不保存或记录 IP。不要启用请求级日志或第三方统计 SDK。