# 币安跟单监控（binance-copy-alert）

Android 应用：只读轮询币安公开的跟单成交接口，发现新成交/平仓后发系统通知；按跟单员汇总持仓、已平仓与盈亏；可选自动跟单默认影子模式，不填 API Key 不会下单。另有站内可控的云同步（坚果云 WebDAV，备份 gzip 压缩）、下架公告监控与警报通知。

包名：`com.April.binancecopyalert`。当前版本：1.0.6。

## 功能

- **多跟单员监控**：添加、备注、切换查看；后台按列表逐个轮询，不因切换查看而中断其他人。
- **本机成交档案**：成交按 key 去重后保存到 `files/archive/`，时间滚出接口窗口后仍保留；持仓历史（position-history）保存在 `files/positions/`。
- **开平仓配对**：按品种、方向、时间分段配对，给出开仓/平仓均价、持有时间、剩余数量与已实现盈亏。
- **汇总与实时价**：近 24 小时已实现盈亏、历史累计已实现盈亏、浮动盈亏分开计算；实时价格与 24 小时涨跌幅显示在持仓卡。
- **通知**：开仓/加仓、平仓/减仓、下架警报使用独立渠道与提示音；常驻通知显示监控状态。
- **自动跟单（可选）**：API Key/Secret 用 Android Keystore 加密保存在本机；支持真实盘/测试网/模拟交易三环境；默认影子模式，单笔名义价值上限与冷却可配置；本机台账记录成功/失败/跳过。
- **云同步**：坚果云 WebDAV 或自定义 WebDAV，整份备份（设置、跟单员、成交档案、持仓快照、台账、可选 Key）gzip 压缩上传；内容指纹过滤轮询噪声，最小上传间隔 60 秒，失败退避。
- **网络与外观**：应用内 HTTP CONNECT / SOCKS5 代理与前置通道；Miuix 风格超椭圆卡片，支持跟随系统/浅色/深色。

## 构建

环境：OpenJDK 17、Android SDK platform 34、build-tools 34.0.0（`aapt`、`zipalign`、`apksigner`）。

```sh
bash ./build-full.sh <后缀>
```

脚本先运行 `test.sh` 的全部本地测试，再编译清单与资源、生成 DEX、对齐并签名，输出到 `../02-产物/binance-copy-alert-<versionName>-<后缀>.apk`。

只运行本地逻辑测试：

```sh
bash ./test.sh
```

测试使用 `tools/android-json.jar`（固定 SHA-256 校验），覆盖 JSON 解析、分页与 24 小时边界、缓存、去重、部分成交更新、旧快照回退、请求构造、取消、停止、开平仓配对、档案与代理配置、自动跟单台账、三环境等。

## 工具依赖

- `tools/r8.jar`：D8 编译器
- `tools/android-json.jar`：JVM 测试用 org.json 实现
- `tools/debug.keystore`：本地调试签名（storepass/keypass 均为 `android`；正式发布请换成自己的签名）

## 说明

接口与验证边界见项目 `05-文档/`。实时探测脚本（`tools/LiveTradeProbe.java`、`tools/FrontLiveProbe.java`）只做只读检查，不属于自动测试。
