# 课堂签到（开发候选）

- `AttendanceApi.java` 从已授权的校园 WebView 读取官方签到活动和本人状态；只允许校方的 HTTPS 精确路径。不访问班级名单、不写入、不生成/变造设备身份、不保留动态口令或位置。只有本机校园会话中由对应校方源实际签发的 `session_id` Cookie 可在同一官方来源复用为 `x-session-id` 请求头；不仿造移动端认证。
- 首页原生「进行中的签到」卡片在前台可用时自动查询，发现新的未确认活动可在本机提醒；查询失败不能显示成「没有签到」。不后台常驻，不收集或上传校园数据给开发者。详情页可主动启用短时提醒，每 30 秒检查，最长 5 分钟。
- `AttendanceActivity.java` 是原生状态及核对页。仅在真实身份可验证时提供本人历史记录核对；身份接口 404 时，仍可尝试独立授权活动读取，但无验证身份的状态一律标记未知。页面没有外部跳转按钮，不会把打开官方软件当作原生提交成功。
- **本候选尚未验证扫码、数字口令、雷达定位的应用内写入权限、正式移动端会话或真实设备绑定，因此不提供/不宣传代签或已支持原生提交。** 学校系统真实响应（包括拒绝、超时、404 等）按事实展示。真实活动在凌晨不一定存在；无正常授权即不声明通过。

## 参考与许可

感谢 GPL-3.0 开源项目 [BigSilverFish/usst-jwgl-client](https://github.com/BigSilverFish/usst-jwgl-client)，参考提交 `0eba3fa0d5c3edd1e2f7fc7250bdc97a18f5f79e`。具体借鉴 `TronClassRollcallApi.kt`、`RollcallWriteResult.kt` 及 `TronClassModels.kt` 的公开活动和状态字段。本项目不复制账号专属随机设备标识、跨账号请求、规避校方限制的写入逻辑。原生采集/提交必须有正式授权并依真实现场、设备和学校回执，后续仍需验证。

- [TronClass 课堂互动常见问题](https://support.tronclass.com/cn/question/interaction)
- [上海理工大学一网畅学官方技术支持](https://1906home.usst.edu.cn/mobile/contact.html)

离线验证详见 `test-native.ps1` 与 `AttendanceApiTest.java` / `AttendanceWatchTest.java`。真实校方接口失败不自动重试写入，不产生伪造结果。