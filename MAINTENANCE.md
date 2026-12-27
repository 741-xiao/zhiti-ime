# 维护与更新

## 代码位置

Kotlin 源码在 `app/src/main/java/cn/xstudy/ime/`。系统入口在 AndroidManifest.xml，输入法声明在 res/xml/method.xml。

| 文件 | 维护内容 |
| --- | --- |
| Keyboard.kt | InputMethodService、输入会话、隐私判断、中英文切换、候选与提交 |
| MainActivity.kt、Ui.kt | 题库管理、文件选择器、导入预览、外观、输入试用 |
| Store.kt | SQLiteOpenHelper、FTS4、事务、备份、缓存 |
| Search.kt | 归一化、汉字读音、二分查词、分片、候选打分与容错 |
| Document.kt、Formats.kt | 文件读取、PDF 正文、表格与纯文本解析、列映射 |

使用原生 Android View、Material 风格组件、SQLiteOpenHelper 和协程。为直接控制 FTS4 索引及查询取消，当前版本未引入 Room、Compose 或单独 ViewModel。数据库写操作放在事务内，导入失败回滚。表结构升级前请实现 Store.onUpgrade 的逐版迁移并测试，当前仅含初始 schema 1，不会在升级失败时自动删除题库。

### 搜索取舍

对题干、答案、选项、科目、章节、题号、题型归一化，索引原文、全拼和首字母。汉字使用单字与双字片段，拉丁字母最多三字符。SQLite FTS4 先筛选，Kotlin 对候选做连续子串、多词交集和定义题加权。无精确命中时依次尝试同音和一次插入、删除、替换或相邻交换。容错属于启发式匹配，不保证召回所有可能结果。多音字按常用音和少量上下文规则处理。普通中文按单字、词组和前缀选词，不含云联想、语音或自动学习。

精确候选上限 260，近似候选上限 650，排序后显示至多 80 项，分批绘制。短词高频查询无法保证全库排名，宜加关键词缩小范围。长查询均匀抽取最多 16 个索引片段，返回后再核验原串。键盘输入等待 24 ms 合并连续按键，旧查询由 Job 与 CancellationSignal 取消。内存 LRU 保留 24 组查询结果，数据库写入后失效。评估速度时应区分首次建库、索引查询、输入等待、渲染和宿主编辑器响应。

### 更新题库与词典

- 直接在手机导入新的题库即可增量更新。内置数据只在建库时自动加载，已有安装不会被覆盖。可从首页底部手动重新导入内置数据。
- `tools/seed.py` 用 PyMuPDF 读取该版 PDF 并检查连续编号、题干和答案。运行 `python tools/seed.py "原件路径.pdf"` 后检查 616 题及 14 章，核对跨页题、计算公式和资料版本。若更换原件，必须同时修改 Document.kt 的文件摘要与解析规则，防止旧题库和新文件混淆。
- `tools/dict.py` 使用 pypinyin 0.56.0、jieba 0.42.1 离线生成 han.txt 与 words.txt。参数为包含 jieba/dict.txt 的 site-packages 目录。示例可通过 `python tools/samples.py` 重建，需要 python-docx、openpyxl、PyMuPDF。构建 APK 直接读取已附资源，无需运行 Python。
- 不建议把用户 PDF 或题库公开发布。工程和源码压缩包均内含提取的个人学习资料。

### 编译与签名

1. 使用 README 中的工具链。Windows PowerShell 7 在项目根目录运行 `.\gradlew.bat assembleRelease`。正式未签名文件在 app/build/outputs/apk/release。
2. 在原 Windows 账户运行 `.\tools\release.ps1 -SdkRoot "$HOME\Android\sdk"`。脚本在 `%USERPROFILE%\.android\zhiti-signing` 使用独立 PKCS12 签名，密码由 Windows DPAPI 按账户保护。首次运行会创建，之后复用。私钥和密码均未打入 APK 或源码压缩包。
3. 在迁移电脑或重装系统前，须用原账户将签名密钥和可恢复密码妥善备份到自己的安全位置。单独复制 DPAPI 密文不能保证跨机器解密。不要把私钥、解密密码提交到版本库。失去原签名后无法覆盖安装。
4. 发布更新时提高 app/build.gradle 中的 versionCode、versionName，同步修改签名脚本的文件名。保留包名和原签名。先备份旧库，再验证覆盖安装、已有索引、启用状态和导入恢复。

### 测试与许可

- `app/src/test` 含 JVM、Robolectric API 35 和 10 万条基准测试。首轮需要下载 Robolectric Android 运行库。测试样本只进入临时测试库。
- `app/src/androidTest` 含 Android 10 以上的独立 Instrumentation 检查。仅在干净的测试机执行。安装同签名的主应用和测试包，选择知题，关闭硬件键盘对软键盘的抑制，再运行 `adb shell am instrument -w cn.xstudy.ime.test/cn.xstudy.ime.ImeCheck`。使用前检查 ADB 设备序列号，避免更改日常手机默认输入法。正式安装只需要 dist 里的主 APK。
- Apache 2.0 组件包括 Kotlin、kotlinx.coroutines 1.10.2 和 PdfBox-Android 2.0.27.0。pypinyin 与 jieba 采用 MIT。许可证位于 app/src/main/assets/licenses，应用「使用说明与开源许可」也可查看。JUnit、Robolectric、sqlite-jdbc 和 JVM JSON 实现仅测试使用。
- PDF 使用文本读取功能，未打入 PDFBox 的可选加密提供程序。仅处理可信、未加密的文本 PDF。Office 文件以 ZIP 流和 SAX 解析，不落地解压，不执行公式、宏或外部实体。文件大小限制降低资源耗尽风险，无法完全防御恶意文档。更新解析库前检查上游公告并回归示例。当前验证不等同于独立安全审计。