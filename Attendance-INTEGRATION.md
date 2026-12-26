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

## 原生提交接入阻塞（2026-12-26 联机核验）

- 学校教务处的[签到与考勤查询操作指南](https://jwc.usst.edu.cn/_upload/article/files/77/86/0540dd08447db0eac358214ce0b1/1d513a50-b217-40a2-b17d-e390f3cb75c2.pdf)将签到列为 WeLink/畅课两个移动端方案；电脑端方案只用于查询考勤。[一网畅学学生手册](https://jwc.usst.edu.cn/_upload/article/files/1c/ef/2ab145bf49289bab7de40ec1755e/2c3e2d14-fcd1-467b-9367-75928a6e6dd4.pdf#page=24)也将移动端签到与教师提供数字口令说明为 APP 流程。厂商 FAQ 同样将学生课堂互动限定为 APP 操作。
- 源项目的移动端认证属于官方畅课已注册 OAuth 客户端，其会话通过专门认证交换获得；并非当前校园网站 Cookie 自然获得的移动签到权限。此外，源码 `TronClassPreferences.kt` 的设备标识是按账号在本地生成的随机 UUID，而非学校服务器签发的真实设备绑定；其注释明确说明按账号模拟不同设备以绕开单设备签到限制。不能复用此策略、冒充已有官方客户端或推定任意设备标识即被校方授权。
- 当前用户已登录的学校网页会话可取得学校真实的进行中活动列表（实际返回空列表正常显示），但移动端本人身份接口在该会话下返回 HTTP 404；未验证本人身份及对应移动提交授权。没有发现公开支持独立第三方应用注册的签到设备绑定接口或相机/定位 SDK。
- 因此暂只提供真实活动读取、前台提醒及在已验证本人身份时核对历史状态。正式接通原生扫码、数字口令、实时设备定位三类用户主动操作，仍需学校/厂商提供可使用的独立客户端授权及设备登记规范，并于学校实际开放签到活动时进行用户授权的现场验证；不会把无活动列表或 UI 当作提交成功。学习通的签到写入同样没有因一网畅学接口可读而获得验证。


## 原生签到输入与回执门控设计

`AttendanceNativePolicy.java` 是仅本地、未开放给当前生产用户的输入校验与授权决策模块，`AttendanceNativePolicyTest.java` 59 项离线测试覆盖：

- 只有独立第三方客户端实际获准、学校会话和本人身份已核实、服务端验证真实设备绑定、活动仍在进行且授权未过期时，未来适配器才可打开相应输入。当前应用没有这些授权证明；写入 transport 始终未连接。
- 数字签仅接受现场本人手动输入的四位数字，不读取教师口令、不猜测；自主签到要求本人明确确认。
- 扫码仅识别未来原生相机现场来源、学校相同 HTTPS 来源地址及一致的活动/课程编号；支持明确 URL 参数及已知 Base36 压缩字段，不接受剪贴板、图库或非学校来源，解析层不返回原始码。识别只是候选输入，不是有效签到。
- 雷达定位只接受未来原生定位权限流程提供的真实、新鲜、非模拟 GPS 位置，拒绝过期及质量不足的采样；不修改坐标、不使用教师位置替代本机位置。最终签到范围需学校判定。
- 代码不调用相机和定位硬件，不新增权限、不存储或传输真实码/坐标。当前写入 transport 不存在；任何输入或声称已成功的回执均不可改变学校考勤状态。实际提交和独立的学校本人记录核对仍需正式接通授权后另行验收。

此模块的设备/会话证据类型只是**未来正式接入的契约**，离线测试用对象不是校方授权。不得在生产构造假的证明以打开输入或写入接口。参考 QR 字段见 GPL-3.0 项目的 `TronClassQrParser.kt` 与 `RollcallWriteResult.kt`，Java 实现独立编写。

## 0.7.0 原生客户端账号核对

配置位于 res/values/attendance_oauth.xml。默认关闭。按平台为本应用登记的公开客户端信息填写 client、authorize、token、account、scope、uid_field 并启用布尔开关。回调为 org.unione.app:/attendance/oauth。要求外部浏览器、授权码、PKCE S256、无客户端密钥。当前实现接受学校域名下 HTTPS 端点，若平台另有端点需先核准信任范围。

account 为该客户端获准调用的本人资源，需返回本人在一网畅学的数字用户 ID。禁止将学号或未经映射的 OIDC sub 当作签到 UID。仅支持 Bearer，令牌仅用于本次读取。使用同一校园会话重新查询本人并比对。身份查询返回 404、换号、拒绝、过期或应用进程重启后需重新核对。校园浏览器会话与系统浏览器可能要求分别登录。

现场提交还需要平台明确支持的写入范围、活动匹配、真实设备登记及校验协议、提交响应和本人记录复核。此分支仅核对账号。未签发设备凭据时保留原有写入门控。学习通需单独匹配其客户端配置和本人身份。

离线测试运行 test-native.ps1，AttendanceOAuthTest 使用内存响应验证 PKCE、一次性回调和本人匹配。未进行现场提交。

## Submission feedback (LiTang-inspired)
Compared LiTang (https://github.com/extrisha/litang, GPL-3.0, 9077b61) for its result/status presentation. The implementation is independent: no response body, credential, device impersonation or simulated location is retained or introduced. Successful HTTP delivery is distinct from an authenticated personal attendance receipt. The existing independent-client and real-device authorization checks are unchanged. Offline result tests: 29 cases; native build and existing tests pass. Actual school write remains dependent on granted mobile-client authorization and a live activity.

## 0.7.2 stable-base native integration
Attendance-only work is based on the published 0.7.2 source and latest announcement revision. The QR scanner no longer opens a WebView or requires a browser cookie when a valid native classroom session has already been granted. A single-use, short-lived in-process ticket binds the selected activity, course and student; the real submit adapter rechecks the student session, activity and its authorization before any write. No generated codes, synthetic location, other client credentials, or permission bypass are used. All identity and independent-client gates remain in place. Native test script passes and QR fixture + scan-ticket tests pass. Real school submission requires its registration and an active event.

## 0.7.3 direct CAS submission
The native activity submits only a fresh active event after the authenticated personal CAS identity is rechecked. Non-self events use an installation UUID pinned to the actual Android profile, stable across accounts, never silently changed on rejection; this is an app installation identifier, not a school-issued or third-party client identity. The provider alone determines access and the official personal history determines confirmation. QR/number/real-GPS/self flows require deliberate onsite inputs; no guessing, simulated GPS, replays or background writes. No actual class attendance was transmitted during development; onsite compatibility remains unverified.
