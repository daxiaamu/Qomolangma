# 珠穆朗玛（Qomolangma）

珠穆朗玛是用于喜马拉雅 Android 版的 LSPosed 模块。以下功能适配 **9.5.37.3（versionCode 10819）**，需要支持 libxposed API 102 的框架。

- 跳过冷启动和切回前台时的开屏广告，减少广告 SDK 预热和广告 APK 下载。
- 隐藏部分营销、会员推荐和评分弹窗，以及首页的看广告领会员时长入口。
- 模块会自动走喜马拉雅首次启动的隐私协议同意流程。
- 可在模块设置中隐藏「刷剧」和「会员」底栏入口。
- 关闭「专属推荐」和「热点资讯」推送，并隐藏对应的通知设置项。

其他喜马拉雅版本会用 DexKit 按字节码特征查找冷启动开屏、切回前台开屏和评分弹窗入口。每项只在找到唯一且签名一致的方法时生效。扫描结果随喜马拉雅安装版本缓存。

## 安装

从 [Releases](https://github.com/daxiaamu/Qomolangma/releases) 下载 APK。在 LSPosed 中启用珠穆朗玛，为它勾选喜马拉雅，然后彻底退出并重新打开喜马拉雅。

2.2 使用包名 `com.daxiaamu.xposed.qomolangma`。从旧版升级时，请在 LSPosed 中停用旧包并启用新包，再按需设置底栏开关。

## 构建

在 Windows 上使用 PowerShell 7、JDK 17 或更新版本、Android SDK 平台 `android-37.0` 和 Build Tools 36.0.0。脚本会下载并校验依赖，使用 R8 对发布版代码进行压缩、优化和混淆，映射文件位于 `out/mapping.txt`。

```powershell
pwsh -File ./build.ps1
```

默认产物为 `out/Qomolangma-unsigned.apk`。需要签名时，传入自己的密钥文件、别名和密码文件。

```powershell
pwsh -File ./build.ps1 -SigningKey path/to/key.p12 -SigningAlias alias -SigningPasswordFile path/to/password.txt
```

作者 [大侠阿木](https://daxiaamu.com)

## 第三方组件

参见[第三方组件声明](LICENSES/NOTICE.md)。
