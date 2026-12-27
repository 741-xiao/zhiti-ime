# 知题 0.97 测试记录

本机为 Windows 11、JDK 21，项目使用 Android SDK 35 和 Gradle 8.11.1。测试分为本机算法、Android 框架模拟和 Android 系统虚拟机三层。没有连接 iQOO 15，未测其 OriginOS 版本、ARM64 真机延迟、功耗、特定应用兼容性或全面屏手势遮挡。

## Android 系统安装

已在 Android 10 / API 29 x86 的专用 AVD 安装正式签名的 APK。系统包管理器返回 installed=true、签名版本 3，并登记启动 Activity 和带 BIND_INPUT_METHOD 权限的 Keyboard 服务。设备中 base.apk 的 SHA-256 与交付文件完全一致。见 [安装与系统日志摘录](reports/Emulator.txt)。API 35 的包信息另经 [Robolectric 解析正式 APK](reports/TEST-cn.xstudy.ime.ArchiveTest.xml) 核验。

本机未安装 Android 模拟器加速驱动。API 35 x86_64 软件模拟启动失败。改用官方旧版模拟器在 API 29 纯软件环境启动后，系统设置和 system_server 的 RenderThread 多次崩溃。安装命令遇到 Broken pipe，重启后通过安装清单和哈希确认实际文件。系统用户尚未就绪时 ime enable / ime set 返回 Unknown input method。重试时测试用户反复处于 BOOTING 和 RUNNING_LOCKED，输入法服务连接中断，Android 系统再次重启。未取得系统层启用、选择、实际键盘界面、第三方编辑器上屏和断网运行的通过结果。无法根据本轮模拟器表现排除其他兼容性问题。测试后已关闭测试机。下表区分框架测试和系统实测。

共 11 个不同的 JVM 和 Android 框架测试通过。更新界面资源和备份规则后再跑了 5 项 DeviceTest，另对最终签名包执行了 ArchiveTest。Android 系统 Instrumentation 代码已编译，因上述环境问题未能完成。

## 测试覆盖

| 检查项 | 环境与方法 | 结果 |
| --- | --- | --- |
| 题库一致性 | tools/verify_package.py 对 APK、CSV、题号、分类、答案以及词典内容逐项复核 | 616 道，14 章，题干不重复，原文没有独立解析的题不补写 |
| 六种格式 | Android 15 Robolectric 对 examples 目录的六个真实文件调用 Document.parse，断言第一条答案。CoreTest 另比对全量 CSV，检查缺答案行和 CSV 换行 | 通过 |
| 注册和权限 | Robolectric PackageManager 检查 IME 元数据、BIND_INPUT_METHOD 及 INTERNET。aapt 检查正式 APK | 服务声明正确，仅申请更新检查所需的网络权限 |
| 中文、英文 | Robolectric 创建 Keyboard，模拟按键 nihao、点「你好」、切英文后输入 hello，检查测试 InputConnection 收到的内容 | 通过 |
| 题库输入与长答案 | 点击查题、连续输入、展开，检查宿主内容未变，再点输入完整答案，比较完整 4,000 字符串 | 通过，未测第三方应用对输入长度的限制 |
| 密码保护 | 检查普通、可见、网页、数字密码、TYPE_NULL 和禁止个性化学习字段。从已查题状态切换到密码框 | 候选与题库入口消失，仍可直接输入 |
| 中文、多词和拼音 | 灵敏度、lmd、lingmindu、传感器 迟滞、长题干、sql delete | 通过。第 42 题为 lmd 首选，SQL 为单独的测试夹具 |
| 容错 | 零敏度、灵敏渡、灵悯度、lingmimdu | 找到相关记录。近似结果不保证第一项正确 |
| 题库管理 | Android SQLiteOpenHelper 新建、插入、重复、变更、禁用、JSON 备份、删除、合并恢复 | 通过。最终恢复原题数 |
| 断网能力 | 题库和搜索无需网络，更新检查在无网络时显示失败提示 | 真机飞行模式待验证 |

PDF 处理过程中修复了跨行判断题标记和长答案中编号步骤被误切分的问题，回归检查第 310、609 题。曾发现定义题被短判断题挤到后面，已补充定义题加权，并加入首选答案断言。未进行全书学科正确性审校。

## 交付包检查

正式包 dist/ZhiTi-0.97.apk 通过 apksigner v2/v3 签名校验和 zipalign 对齐检查。AAPT 报告 IME 服务、minSdk 26、targetSdk 35、无申请权限。release Lint 复查无问题。压缩包完整性检查通过，未包含原生二进制、签名私钥或环境密码。最终 APK 的 SHA-256 为 `待重新生成`。

## 10 万条基准

使用 616 道原题循环扩展，追加批次号和独立题号生成 100,000 条测试记录。重复文本比例高，结果仅反映这种分布。正式 APK 不含压力测试记录。查询组合包括中文、首字母、全拼及多词，10 组轮换 20 次，每轮添加不同长度的尾随空格绕过应用的原串缓存。系统文件缓存和 SQLite 页缓存保持工作。耗时包括同步检索和排序，不包括键盘等待、界面绘制和目标应用提交。

独立运行 StoreBenchmark，使用应用实际的 Store、Robolectric Android 15 和原生 SQLite。按每批 1,000 条导入，另外保留禁用的内置库。写入与建索引耗时 68.12 秒，数据库目录含 WAL 等文件约 599 MiB。每批结束采样一次 JVM 已用堆，采样最大值 111 MiB。200 次查询中位数 7.44 ms，P95 为 17.78 ms，最大 41.39 ms，200 次均低于 50 ms。这里的内存数是整个 JVM 测试进程的采样值，无法代表手机进程峰值。

隔离测试进程的复测数据见 [StoreBenchmark 原始结果](reports/TEST-cn.xstudy.ime.StoreBenchmark.xml)。10 万条写入耗时 109.76 秒，数据库约 599 MiB，JVM 堆采样最大 113 MiB，200 次检索中位数 6.67 ms、P95 为 15.84 ms、最大 35.70 ms，全部小于 50 ms。设备框架与基础单测的原始记录见 [DeviceTest](reports/TEST-cn.xstudy.ime.DeviceTest.xml) 和 [CoreTest](reports/TEST-cn.xstudy.ime.CoreTest.xml)。

较早的桌面 JDBC 独立试验中有一次达到 75.85 ms。电脑上的测试不能承诺手机始终低于 50 ms。大文件解析预览也未做 10 万条一次性加载保证。建议将长篇题库分批导入并为索引预留空间。

## 如何复测

运行 README 的测试命令，可按类名筛选 CoreTest、DeviceTest、StoreBenchmark。Android 系统测试用例见 app/src/androidTest。可在标准 Android 10 及以上的**干净模拟器**上运行 `.\tools\run_on_emulator.ps1 -Serial emulator-5554 -SdkRoot "$HOME\Android\sdk"`，实际序列号以 adb devices 为准。脚本会修改该模拟器的输入法设置并关闭 Wi-Fi 与数据。模拟器应具备正常图形加速或受支持的软件渲染。

真机验收还需在 OriginOS 中确认设置入口、系统键盘选择器、输入框切换和密码安全键盘，依次在备忘录等应用试用拼音、英文、查题、撤销查询、展开第 310 题、长答案输入和手势返回。在真实手机做飞行模式及十万条 P95、进程 PSS、电量测试，建议使用独立测试库。
