# 上理一下（UniOne）

上海理工大学非官方原生安卓校园助手。校园统一认证后，可查看课表、考试、成绩、培养计划以及一网畅学数据；学习通可选绑定。校园卡余额及近期消费、宿舍电费、空教室查询、食堂与校园生活通知、全校公告搜索采用学校可核实的数据。

个人校园数据默认在设备内部保存，校园信息直接从对应官方服务读取，不通过开发者服务器中转。本版本启用公开的签名公告及更新配置，不启用匿名统计，不发送用户心跳或校园个人数据。详见 [隐私政策](PRIVACY.md)。

## 构建

需要 JDK 17 或更高版本、Android SDK Platform 35、Build Tools 35.0.0 和 PowerShell。

```powershell
./build.ps1 -Sdk 'C:/Android/Sdk'
```

生成的 APK 位于 `build/UniOne-debug.apk`。首次构建生成本地调试签名。保留构建目录里的密钥可为同一安装生成后续更新。

## 验证

构建脚本执行同步状态回归测试。验收真实同步需要在安卓设备或模拟器中完成校园统一认证和学习通登录。校对首页的课程、截止时间、提交状态和通知，并在我的页面查看各平台的同步范围。我的 → 设置可一键退出并清除全部本地数据。不得将个人账户缓存、签名密钥或测试会话放入源码发行包。

无法确认的提交状态或绝对截止时间会显示为未知。平台页面结构变化可能导致部分读取，此时保留最近一次可用结果。

## 0.5.0 历史版本（已被新版替代）

首页查看课表摘要、最近两场考试及作业与通知。课程支持周课表和学期课表，点课程查看当天详情，开学日可在我的页面设置。生活支持手工记录宿舍剩余电量和近 30 天余额图。学习可按日查看考试、按学期筛选成绩、展开培养计划模块。我的页面管理账号、同步与本地数据。

从旧版升级后，在我的页面选择同步教务与一网畅学，以获取学分模块和往期成绩。教务系统提供每个模块的学分要求和完成情况，只合计一级模块。成绩汇总使用已同步且有绩点与学分的课程，可能与学校正式成绩单的重修、替代课程口径不同。

提醒默认关闭，在我的页面按需开启。学习通缺少学期标签时，在账号管理中确认本学期课程。Windows 投屏工具 uni-screen.ps1 需要 PATH 中的 adb.exe 和一台已连接的测试设备。

页面解析测试使用 Node.js 和 jsdom 31.3.0。在源码目录安装 jsdom 后执行以下命令。
```powershell
$p='src/org/unione/app'
$t='test/org/unione/app'
javac -encoding UTF-8 -d classes $p/PageScripts.java $p/RegistrarTables.java $t/RegistrarScriptDump.java $t/PageScriptDump.java
node test/registrar.test.mjs classes
node test/pages.test.mjs classes
```


## 正式构建与开源发布

应用本身免费。本项目原创代码采用 [GNU GPL-3.0](LICENSE)。第三方素材依原权利人授权，详见 [素材说明](ASSET_LICENSES.md)；公开发行前须确认再分发权限。源码交付不等同公开发布；请不要把账号、密码、会话、个人数据、私钥、正式或调试签名文件提交到仓库。

普通贡献者可用 `build.ps1` 构建自己的调试版本。正式发行仅由掌握原发布签名的维护者负责；在安全的私有环境设置 `UNIONE_KEYSTORE` 与 `UNIONE_PASS`，再调用 `build.ps1 -Release`。发行签名轮换和迁移操作应独立验收，不在开源包内共享维护者的签名配置或私钥。
## 静态运维配置

正式版使用公开 GitHub 仓库 cloud/config.json 与独立 RSA 公告签名公钥。开发者须妥善保存不公开的公告私钥；源码中只有公钥和公开配置。将 ops/config.example.json 复制为 config.json，填写递增 revision、未来的 expires（Unix 秒）、公告、新版及规则。每次内容变化递增 revision。最新版本 code 为 Android 版本号整数，url 为 HTTPS 安装包链接。featureFlags 的 registrar、USST、CHAOXING 分别控制教务、一网畅学、学习通。公告按 id 标记已读。选择器映射键见 Operations.apply，值只接受单纯的类名、ID、标签及其后代组合，示例为 {".shorten-title":".task .title"}。无法通过此通道替换任意 JS。

```powershell
node ops/sign.mjs config.json C:/private/ops.pem
```

将输出的公钥填入 res/values/operations.xml 的 config_key，完整配置地址填入 config_url，再构建 APK。只发布 config.json 和同目录的 config.json.sig，按原字节提供，关闭自动改写和重定向。私钥不上传。应用在启动时检查，签名错误、过期或低版本均不应用。新进程无法联网时用内置规则。未配置地址的构建不显示检查更新。当前版本需要在部署后实际复测弹窗、入口和更新下载。
同步页校园实景：上海理工大学校友网《校园风貌》中的湛恩大道照片（https://alumni.usst.edu.cn/2472/list.htm），仅用于本机原型预览；公开发行前需确认图片使用授权或替换为自有照片。
在修学分以当前学期课表、培养计划及正式成绩交叉核验；通识目录中 17810001 大学生创新实验技能培养（2学分，创新思维与创业实践）来自学校公开培养计划课程目录，并已核对当前实测课表显示 2.0 学分。只在学生实际在读该课程且对应模块存在、计划未列出该课时作为目录匹配补充，未匹配课程不虚加学分。来源：https://jwc.usst.edu.cn/_upload/article/files/03/ea/6f808c6c4396904f5d062d60c203/2f14f9dc-5fef-4d0b-a4ef-eb00b3c24c36.pdf#page=18
