# 上理一下下载页

[打开下载页](https://shangli-yixia-downloads.pages.dev/)

这是一个无构建步骤的静态页面。首页支持点击、滑动和方向键切换。大屏浏览课程区时，课表、作业和考试随滚动切换。小屏和开启「减少动态效果」的设备可手动选择预览。

## 发布

1. 将本目录的 `index.html` 和整个 `assets/` 覆盖到现有 Pages 项目的 `public/`。保留原有的 `_headers`、`cloud/` 和 `downloads/`。单独上传网页目录会导致应用更新和旧版下载中断。
2. 比对现用 `public/cloud/config.json` 中的 `latestVersion`，确保网页上的版本号、两个 APK 直链和两个备用链接均指向同一正式版。页面保留了 `ops/publish-dual.ps1` 识别的版本文本和文件名格式。
3. 先预览整个 `public/`，核对下载文件的 SHA-256、配置及签名字节，再发布到 `shangli-yixia-downloads` 项目的生产分支。

## 素材

`assets/screens/` 是项目安卓演示环境的屏幕截图，使用虚构的课程、消费、成绩及用电数据。手机外框和浮卡由网页绘制。二维码指向固定下载页。原海报保留历史地址，页面不会加载其中的旧二维码。所有界面素材、样式和脚本均在本站提供，不引入第三方统计。
