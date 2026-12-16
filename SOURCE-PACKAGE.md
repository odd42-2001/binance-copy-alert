# 币安跟单监控 0.4.0 源码包

本目录是 Android 应用 `com.April.binancecopyalert` 的完整源码、资源、测试与构建脚本。

## 目录

- `app/src/main/`：应用源码、资源与 `AndroidManifest.xml`
- `tools/`：本地测试源码、`android-json.jar`（测试用 org.json 实现）、`r8.jar`（D8）、`debug.keystore`（本地调试签名）
- `build-full.sh`：唯一构建入口，编译清单、资源与 Java 源码并签名
- `test.sh`：本地 JVM 测试入口

## 构建

```sh
bash ./build-full.sh <后缀>
```

要求 OpenJDK 17、Android SDK platform 34、build-tools 34.0.0。产物输出到 `../02-产物/binance-copy-alert-0.4.0-<后缀>.apk`。

只跑测试：

```sh
bash ./test.sh
```

## 签名

`tools/debug.keystore` 是本地调试签名（storepass/keypass 均为 `android`），只用于本机安装升级；正式发布请替换为自己的密钥。

## 说明

接口、版本与验证边界见 `README.md` 与项目 `05-文档/`。实时探测脚本（`tools/LiveTradeProbe.java`、`tools/FrontLiveProbe.java`）只做只读检查，不属于自动测试。
