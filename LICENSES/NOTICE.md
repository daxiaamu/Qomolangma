# 第三方组件

- [libxposed API、Service 和 Interface 102.0.0](https://github.com/libxposed) 使用 [Apache License 2.0](Apache-2.0.txt)。
- [DexKit 2.3.0](https://github.com/LuckyPray/DexKit/tree/2.3.0) 的 Java 接口使用 [Apache License 2.0](Apache-2.0.txt)。APK 使用该版本 AAR 提供的独立 `libdexkit.so`，其[原生核心](https://github.com/LuckyPray/DexKit/tree/2.3.0/Core) © 2022 LuckyPray，使用 [LGPL 3.0](LGPL-3.0-DexKit.txt)，并附有 [GPL 3.0](GPL-3.0.txt)。
- 原生组件包含 libc++，参见 [LLVM libc++ 许可](LLVM-libcxx.txt)。[FlatBuffers 23.5.26](https://github.com/google/flatbuffers/tree/v23.5.26) 和 [Kotlin 标准库 1.5.0](https://github.com/JetBrains/kotlin/tree/v1.5.0) 使用 [Apache License 2.0](Apache-2.0.txt)。

可从上述 DexKit 源码标签构建兼容 JNI 接口的替换库。将 `libdexkit.so` 放在 `arm64-v8a`、`armeabi-v7a`、`x86` 和 `x86_64` 子目录中，向本仓库的构建脚本传入 `-DexKitNativeDir <目录>` 后用自己的密钥签名。安装时如遇签名冲突，可备份模块设置并卸载旧签名的模块，再安装自编译版本和重新勾选 LSPosed 作用域。用户可为调试修改后的 DexKit 原生库进行逆向工程。
