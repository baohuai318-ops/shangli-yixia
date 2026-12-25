# 公开云公告和版本更新

这里仅存公开公告和版本元数据。App 通过 HTTPS 获取 `config.json` 和 `config.json.sig`，验证 RSA 签名、有效期和递增 revision 后才接受。此签名配置通道没有统计接口或用户个人数据；每日匿名活跃安装统计由独立服务负责（见 analytics/README.md），关闭统计不影响公告和更新；不提供写入成绩、作业、账号等功能。

维护者在自己的电脑保存独立的公告签名私钥，**绝不把私钥、校园账号、登录 Cookie、签名密钥或个人记录提交到 GitHub**。使用 git 已登录的维护者账号，在本地仓库里运行：

```powershell
./ops/publish-config.ps1 -KeyPath 'C:/private/announcement-signing.key.pem' -Title '公告标题' -Content '公告内容' -Popup -Push
```

版本更新先构建并签名新 APK，在 GitHub Release 上传该 APK，再使用上面脚本传入新版本整数 `-UpdateCode`、`-UpdateName`、`-UpdateUrl`（HTTPS Release 下载地址）、`-ApkPath`（与 Release 一致的签名 APK）和 `-Push`。App 只接受更高版本、校验 SHA-256、包名和发布签名，并由 Android 系统询问用户是否安装。不会静默安装。

默认每次启动或前台每 15 分钟尝试获取公开配置，网络失败继续使用现有应用，不影响本机缓存。首次获取配置可能受地区网络影响。