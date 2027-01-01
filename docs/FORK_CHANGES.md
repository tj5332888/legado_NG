# 阅读 NG fork（tj5332888/legado_NG）变更记录

本文件只记录本 fork 相对上游 `joestar817/legado_NG` 的长期功能与近期维护，不替代上游
`CHANGELOG.md`。分支：`feature`；`upstream` 只读对照，`origin` 为本人 fork。

## 上游基线（2026-12-31）

- 已包含 `upstream/main` 至 `18f1160bb`（2026-12-30，阅读抽屉高度上限统一为屏高 85%）。
- 合并提交：`e2e601ab8`（`c3d1d879d..18f1160bb`，17 个上游提交）。
- 兼容适配：`NgFilterChipGroup` 的 `SINGLE_ROW_RAIL` 改用上游 `ngChipTrailingFade`；
  `ExploreGroupedSourceGrid.gridState` 提供 `rememberLazyGridState()` 默认值。

## fork 长期功能

- 包名 `io.legado.app.ngx`（release 后缀 `.release`、debug 后缀 `.debug`），release 更新通道 `official`。
- 拟人化后台缓存节奏：按书源串行、随机章节间隔、正文长度缩放、每 30 章长休息、夜间静默、
  错误指数退避与限流抖动；缓存抽屉可开关总节奏、手动间隔、长休息与静默。
- 书架管理页内嵌缓存管理：总量/分类占用概览、缓存筛选、书卡环形缓存按钮（进度/排队/暂停/停止）、
  单本与全局暂停、清理残留/全部/应用临时缓存、通知栏逐本进度。
- 发现页静态刷新：保滚动与展开态、列表常驻、显式刷新就地重取分类、缓存区分类编辑后自动失效。
- 搜索按字数排序；WebDAV 备份保留数量可配置；朗读定时不写入持久偏好。

## 近期维护（2026-12-31）

| 提交 | 内容 |
| --- | --- |
| `73648f3e2` | 更正 `docs/legado-ng-release-cert.pem` 与签名文档：原先误放历史证书 `7F:76…`，实际当前证书及所有已核对稳定包为 `5A:6C…:4B:58` |
| `6c06193df` | 缓存任务进度只统计当前请求范围：复用缓存/分卷/缺失项记为已处理，前台阅读与重复成功不再污染后台进度 |
| `11952ca65` | 书卡缓存环钮/长按缓存改走 `CacheBook.startManual`，书源缺失/书已删除/类型不支持时通过 `CacheStartFeedback` 提示；删除旧无反馈私有帮手 |
| `afda7b7b0` | 自查更正：`BookCacheManager.clear/clearAll` 本就调用 `CacheBook.cancel/close`，撤掉 `cc5877b83` 在外层重复加入的取消与同步调用 |
| `850535995` | 节奏状态从单个共享文案改为按书源 `ConcurrentHashMap`，并发等待时快书源退出不再抹掉慢书源提示 |
| `9ed969bf5` | 每次等待登记独立 `CompletableDeferred`，关闭节奏总开关立即唤醒已进入普通间隔/长休息/夜间静默的请求 |
| `bd44df49f` | 等待区分夜间静默与间隔；关闭静默只放行静默等待，关闭长休息/保存手动间隔只放行间隔等待 |
| `c2032e2b1` | 手动/默认间隔模式切换立即放行间隔等待，下一轮按新有效区间计算 |
| `3e74b2ebf` | 签名核对命令改用工作区 JDK 自带的 `keytool`，不依赖另装 OpenSSL |
| `be8ebe6f5` | 从 LegadoTeam/legado `362f96cb6` 移植 GitHub 更新限流诊断：区分可信限流（剩余分钟）与普通 403 访问拒绝，适配 NG 的代理候选重试 |
| `a45cdcf15` | 修复本地 TXT 正文读取 `TextFile.getContent` 的字节流精确性问题：原 8MB 缓存机制用单次 `bis.read(byteArray)` 忽略返回的实际读取字节数（对缓冲流/SAF `content://` 云盘流一次 read 可能只返回几 KB），导致未读到的数组尾部 `0x00` 空字节混进正文；`bis.skip` 短跳返回值被忽略，`bis.available()` 估算容量不可靠；且缓存边界 `end == bufferStart` 或 `start == bufferEnd` 时既不重载也不判为跨界，落入 `copyInto` 抛 `IndexOutOfBoundsException`。移除该脆弱缓存改为每次按 `[start, end)` 精确区间读取，新增顶层纯函数 `readExactBytesAt`（skip 循环并兜底单字节推进、read 循环读满或 EOF 截断、文件提前结束只返回真实字节不填 0）。新增纯 JVM 对抗性短读短跳流测试 4 条全部通过 |
| `9a52d9805` | 修复 `AnalyzeUrl` 与 `UrlOption` 五处输入健壮性缺陷（旧代码基线 5/5 全败复现）：① `<1,2,3>` 页码替换在 `page<=0` 时只查 `page < pages.size` 导致索引 `pages[-1]` 抛 `IndexOutOfBoundsException`，改用 `(page-1).coerceIn(0, lastIndex)` 安全夹取；② urlOption 的 `charset` 非法名经 `charset(charset)` 直接抛 `UnsupportedCharsetException` 崩 URL 构建，改为忽略大小写支持 `"escape"` 并对非法字符集 `runCatching` 回退 UTF-8；③ `UrlOption.useWebView()` 对 JSON 数值 `0`（Gson 解析为 Number）原走 `else -> true` 误开 WebView，改为按 Boolean/Number/字符串（忽略大小写 false 与 0）判断；④ `setServerID`/`setWebViewDelayTime` 裸 `toLong()` 改 `trim().toLongOrNull()` 非数字不再抛 `NumberFormatException`；⑤ `urlOption` `headers` 值为 JSON null 时原 `toString()` 把字面 `"null"` 发给服务器，改为跳过空值项。新增测试 5 条全部通过 |
| `a10207731` | 参考 LegadoTeam 未合并 PR #1633（MCP 长书源截断与大字段读取失败）移植适用的超大脚本防 CursorWindow 超限保护：核查确认 NG 的 MCP `book_source_get` 经 `BookSourceController.getSource` 全量 JSON 输出无截断问题，但 `BookSourceDao` 的 `getBookSource`/`getBookSources`/`getMainJs` 裸 `select *` 读取超 2MB `mainJs`/`jsLib` 行在 Android 真机上会触发 CursorWindow 超限（整行静默丢失被误判源不存在，或抛 SQLiteBlobTooBigException/SQLiteException）。新增 `BookSourceLargeFieldSafe.kt` 零迁移保护：普通源仍走 `getBookSourceDirect` 快路径；返回 null/异常时先 `has(key)` 确认存在再走 `readBookSourceChunked`（SQL 投影将 `mainJs`/`jsLib` 置 NULL 交 Room `@RawQuery` 映射元数据与 rule 字段，再按列名白名单用 `substr(cast(col as blob), ?, ?)` 每次 512KB 字节块读取拼齐字节后按 UTF-8 解码，保留 null 与空串区分，跨块中文/emoji 不乱码）；`getBookSources` 分批 100 个 key 查询并对缺失 key 逐个分块兜底。新增 Room 真库测试 3 条全部通过 |
| `68916cd72` | 修复下载文件名解析与 JS `toURL` 查询参数解码：① `UrlUtil.getFileNameFromResponseHeader` 原来把 `filename=` 与 `filename*=` 塞进无序 `HashSet` 再 `firstOrNull()`（同时下发 ASCII 回退名和 UTF-8 中文名时随机拿错名），且 `split(';')` 会把引号内带分号的文件名切断、`filename*` 用 `split("''")[1]` + `URLDecoder` 遇畸形值抛越界或把 `+` 误转空格——改为引号/转义感知参数切分、按 RFC 5987 稳定优先 `filename*=charset'lang'...`（支持空/非空语言标签）回退 `filename=`，专用 `decodePercentBytes` 保留字面 `+` 并容错非法 `%`；统一剥离 `../` 路径分量防目录穿越；`Location` 改 `URL(url, redirectUrl)` 支持相对跳转且不再对整段 URL `URLDecoder` 破坏签名 `+`/`%2F`，HEAD 连接 `finally` `disconnect`；路径末段中文文件名补 UTF-8 百分号解码；② `JsURL.searchParams` 补键名 URL 解码、无 `=` 裸参数映射 `""`（URLSearchParams 语义）且单参数非法 `%` 转义回退原文不再让整个 `java.toURL` 抛 `IllegalArgumentException` 崩脚本。新增测试 4 条全部通过 |
| `b4ca34a72` | 批量修复 `StringUtils` 四处缺陷（基线 4/4 复现）：① `compress` 在 `try` 内先 `out.toByteArray()` 转 Base64、`finally` 才 `gzip.close()`，GZIP 尾部 8 字节 CRC32/ISIZE 与 Deflater 末尾块未写入，产物是残缺 GZIP 流（基线独立 `GZIPInputStream` 解压抛 `EOFException`）——改 `.use{}` 关闭收尾后再编码并显式 UTF-8，`unCompress` 同样 `.use` 且空串对称返回 `""`；② `wordCountFormat` 把非线程安全 `DecimalFormat` 做单例共享且默认系统 Locale——并发压测在旧代码真实踩出 `IllegalStateException: Check failed`（`DigitList` 状态损坏），德国 locale 输出 `12,3万字`——改 `DecimalFormatSymbols(Locale.US)` 固定小数点 + `synchronized` 加锁并统一 Double 计算、`wc.toIntOrNull()` 防超大数字串抛异常；③ `chineseNumToInt`「一零二五」分支正则 `^[...]$` 单字符与 `size>1` 永假死代码补 `+`；④ `toFirstCapital("")` 空串 `substring(0,1)` 越界加空保护。新增测试 4 条（旧基线 4/4 失败）全部通过 |
| `c8d9d6858` | 修复 `BookContent` 多页正文并发抓取三处缺陷：① 新增纯函数 `selectContentNextUrls` 先过滤 `nextContentUrl` 候选子页里的当前页自身 URL（原实现当分页栏同时含「第1页(当前页)、第2页…」时，当前第 1 页正文会被重抓并在 `contentList` 里重复拼一遍）、下一章 URL（与单链分支防越界对齐）、重复 URL 及空/`javascript:` 链接，再按过滤后 `subPageUrls` 决定 `0/1/>1` 分支；② 多页并发分支原来漏传 `jsStr = contentRule.webJs`（单链分支有传），导致配了 WebView `webJs` 的正文只有第 1 页渲染 JS、后续分页缺内容——统一传入；③ 多页分支 `res.body!!` 改空安全 `?.let` 并跳过空白结果，单子页失败不再抛 NPE 拖垮整章正文。新增纯 JVM 测试 3 条全部通过 |
| `c85c896fc` | 移植 Jingshiro `70b9181f3` 中适用的 emoji 代理对排版修复（其 `ContentProcessor` img 遮罩策略与 NG 刻意允许的替换规则语义冲突，不移植）：① `TextChapterLayout` HTML 行逐字循环原先每次只取 `spanned[charIndex].toString()` 一个 16 位 Char，把 emoji 等增补平面字符的高低代理项拆成两个独立列分别测量绘制导致乱码方块——按 `charLen`（1 或 2）整体取词簇并同步 `charRight`（`charIndex + charLen`）、`getSpans` 区间、原生高亮范围与循环步进；② `measureTextSplit` 抽成顶层纯函数 `splitTextClusters` 并显式合并高低代理对（原先只靠低代理项宽度为 0 合并，测量结果给非零宽度时会拆裂），保留原有 0 宽组合符合并逻辑。新增纯 JVM 测试 3 条全部通过 |
| `783ba28c9` | 修复 `FlowExtensions` 并发 map 系列（`mapAsync`/`mapAsyncIndexed`/`onEachAsync`/`onEachAsyncIndexed`，书源多 URL 请求、多页目录/正文与导出章节共用）的队首阻塞：`Semaphore.release()` 原放在下游 `.map { it.await() }.onEach` 里按输入顺序 await 成功后才释放——排在队首的慢任务会让已完成兄弟任务的 permit 迟迟不放，后续任务卡在 `acquire()` 导致并发退化为按批串行；改为每个 `async` 内部 `try/finally` 完成即释放 permit，下游仍 `await` 保序输出；`concurrency <= 1` 走顺序分支避免 0 时 `Semaphore(0)` 抛异常。另修 `BookChapterList` 下一页 URL 未去重（同一分页链接重复出现被当成多页并发抓两遍）和多页分支 `res.body!!` 在任一子页空 body 时 NPE 拖垮整份目录（改 `?.let ?: emptyList()`）。新增纯 JVM 并发测试 3 条（旧代码基线慢首任务超时失败与 Semaphore(0) 异常，新代码全过） |
| `1ed2024c2` | 修复 XPath 规则与正文 HTML 清洗缺陷：① `AnalyzeByXPath.strToJXDocument` 判断裸 `<td>`/`<tr>`/`<tbody>` 片段时用未 trim 的 `endsWith("</td>")` 且区分大小写，HTML 片段末尾带换行或为大写标签时不套 `<table>` 包裹，jsoup 解析裸 td/tr 直接丢弃标签导致 XPath `//td/...` 选空——改先 `trim()` 再 `ignoreCase = true` 判断；② `getStringList`/`getString` 单规则分支误传原始 `xPath`/`rule` 改为与 `getElements` 一致的 `rules[0]`；③ `HtmlFormatter` 注释正则 `<!--[^>]*-->` 遇注释内部含 `>`（如 `<!-- x > 0 -->`）匹配失败导致整段注释泄漏进正文段落，改为非贪婪跨行 `<!--[\s\S]*?-->`。新增测试 3 条（旧代码基线核心 2 条按预期失败）全部通过 |
| `c0dacb143` | 修复书源批量校验 `CheckSourceService` 三处缺陷：① `isDomainReachable` 对未显式写端口的 `https://` 地址回退端口写死 80（只开 443 的源被误标「域名失效」），改为纯函数 `resolveSourceProbeEndpoint` 按协议默认 https→443、http→80 并对无效 URI 安全返回 null；② `checkBook` 空目录（或目录全是卷名占位被过滤光）直接 `toc.first()` 抛 `NoSuchElementException("List is empty.")` 落入 `else` 被误标「网站失效」，改走纯函数 `pickCheckChapters` 空目录显式抛 `TocEmptyException` 归入对应目录失效；③ `CheckSource.start` 未对所选源 URL 去重而 `CheckSourceTaskStore.begin` 去重，重复 URL 导致重复网络校验和通知进度与任务列表总数不一致，入口与服务内统一 `distinct()`。新增纯 JVM 测试 4 条全部通过 |
| `c091b054e` | 修复书源 JS 加解密与 URL 编码工具多处缺陷（多数与 LegadoTeam 上游同源）：① `JsEncodeUtils.aesEncodeToString` 名为加密却误调 `decryptStr`（改 `encryptBase64` 与 `aesBase64DecodeToString` 闭环）；`desEncodeToString` 把二进制密文直接 `String(...)` 造成不可逆字节损坏（改 `encryptBase64`）；② `aesEncodeArgsBase64Str` 注释声明 Base64 key/iv 却按原文 UTF-8 字节当密钥且与解码方法不对称，加密与解密统一改共用带合法长度兜底的 Base64 解码（兼容旧纯文本密钥）；3DES 两个 ArgsBase64 方法 IV 未做 Base64 解码导致传 Base64 IV 长度异常，统一 `decodeBlockIv(iv, 8)` 并保留 8 字节文本 IV 兼容；③ `AsymmetricCrypto` 与 `Sign` 的 `String` 密钥重载直接把 PEM/Base64 文本 `encodeToByteArray()` 当 DER 二进制导致必抛 `InvalidKeySpecException`——新增 `KeyDecoder` 支持 PEM 折行剥离、Base64/Base64Url、hex DER、可打印密钥字节数组与原始 DER；④ `EncoderUtils.escape` 对齐 ECMAScript：256..4095 码点 `%u` 补四位零（原输出非法 `%u100`）、大写 hex、不转义 `@ * _ + - . /`，`base64` 字符串显式 UTF-8。新增测试 8 条（含独立 `javax.crypto.Cipher` 交叉验证）全部通过 |
| `c818dc0e2` | 批量修复书源字体反混淆核心 `QueryTTF`（`queryTTF`/`replaceFont`）解析缺陷：① 补齐 Format 12 解析（uint32 长度头、`{3,10}` 优先级最高、支持增补平面码点）并启用从未使用的 `pps` 子表优先级稳定排序+只补缺不覆盖（原先文件后出现的 Mac Roman/Format 0 或 Symbol 子表会覆盖正确 Unicode BMP 映射）；② 修 Format 4 缺字 `glyphIdArray=0` 仍加 `idDelta`（得负字形索引导致 `glyfArray[-6]` 越界崩溃）与缺 `& 0xFFFF` 模运算、补 `gIndex >= 0` 负索引边界；③ Format 6 过滤 `glyphId==0` 且构造反查表跳过 glyph 0，防止 `.notdef` 轮廓污染 `glyphToUnicode` 把所有缺字反查成错字；④ 修 0 轮廓字形（空格等 `numberOfContours==0` 但 loca 非空）`getGlyfById` 访问未初始化 `glyphSimple` 抛 NPE、缺 `name`/`loca` 表 `assert` 形同虚设引发 NPE；⑤ 简单轮廓 flag 重复位 `0x08` 循环越界加 `n+1 < flagLength` 截断并做逐字形/逐子表异常隔离。新增纯 JVM 合成 TTF 测试 5 条（旧代码基线 5/5 失败，修复后 5/5 通过） |
| `961faaa98` | 修复全局 `IntJsonDeserializer`（`INITIAL_GSON` 注册给基本类型 `Int`）只认 JSON 数字、把字符串形式整数（如书源 API 返回的 `"order":"5"`、`"chapterNum":"12"`）当脏数据返回 null 导致字段静默置 0 的问题：对 `prim.isString` 增加 `trim().toIntOrNull()` 正常解析合法整数串，真正非数字字符串/布尔仍返回 null 走跳过兜底。新增纯 JVM 测试 2 条，相关共 6 条通过 |
| `209453f33` | 修复书源 `cache.put` 缓存有效期失效两处问题：① `CacheManager.get` 命中 `memoryLruCache` 字符串时不检查 `deadline`，带 `saveTime` 的缓存进程内永不过期（过期登录态/token 一直返回旧值）——新增 `memoryDeadlines` 记录 TTL 并在内存命中时校验、过期后清内存回落数据库，纯 `putMemory` 入口保持无 TTL 语义并同步清理残留记录；② `saveTime * 1000` 以 Int 相乘，TTL 超过约 24.85 天（如常见 30 天 = 2,592,000 秒）溢出成负数导致刚写库即过期，改为 `saveTime.toLong() * 1000L`。新增 Robolectric 测试 3 条全部通过 |
| `e8d261094` | 修复书源变量磁盘缓存 `RuleBigDataHelp` 并发安全问题：变量值与 `bookUrl.txt`/`origin.txt` 标记原先非原子 `writeText`（并发读会读到截断空串/半截值，且 `clearInvalid` 读到半截标记会误删正在写入的目录）改为全部走 `writeTextAtomic` 并先写标记后写值；三个 `get*Variable` 修 `if(exists()) readText()` 的 TOCTOU 竞态（压测中真实复现 `FileNotFoundException`）改 `runCatching` 读不到返回 null；`clearInvalid` 删目录传 `deleteRootDir=true` 不留空壳。顺带修 `FileUtils.appendText` 不建父目录且用默认编码（改先建父目录+UTF-8）。新增测试 3 条，相关共 8 条通过 |
| `28816e4d1` | 修复 `FileUtils` 一批文件工具缺陷：① `listFiles(path, allowExtension: String?)` 传 null 时调 `allowExtension = null` 命中自身重载无限递归 `StackOverflowError`；② `listDirs` 排除目录与 `listFiles` 扩展名过滤用 `contentDeepToString().contains` 字符串子串匹配误伤同名子串目录/扩展名（改精确匹配并只列文件）；③ `delete` 递归循环对已删子项重复删导致恒返回 false、`deleteRootDir=false` 残留空子目录，以及 `deleteResolveEBUSY` 先 rename 失败就不删原文件；④ `getExtension` 无扩展名返回写死 `"ext"` 且误判目录/query 中的点；⑤ `SortByTime`/`SortBySize` 相等返回 1 违反比较器契约且时间升降序反了；另修 `FilePickerViewModel` 建文件夹路径 `contains` 前缀绕过。新增纯 JVM 测试 5 条，相关 8 条通过 |
| `539e765df` | 参考 HapeLee PR `#2791` 增强 AI 模型目录数值字段解析：NG 的 `positiveInt` 虽不会被对象 `context_window` 搞崩列表，但 `asString.toIntOrNull()` 会漏掉科学计数法（`1.28e5`）和 `128000.0` 写法，且拒绝数字字符串和 `{"default":...}` 对象结构导致上下文窗口参数丢失。改用 `BigDecimal` 解析并兼容 `default` 字段（保持正整数与 Int 上限约束）。新增测试 2 条，模型目录相关共 52 条通过（另经 `git stash` 基线验证确认 `DeepSeekModelSettingsTest`/`AiBookSearchAvailabilityTest` 各 1 个失败为既存断言不同步） |
| `ccb2c1d19` | 修复两处工具函数边界：① `quoteReplacementJs()` 只转义 `\` 不转义 `$`，而它唯一调用处是 `RegexExtensions` 传给 Java `Matcher.appendReplacement`——JS 净化返回含 `$`（如价格 `$5`）的文本会被当分组引用抛 `No group N` 或篡改文本，改为标准 `Matcher.quoteReplacement`（同时转义 `\` 和 `$`）；② `isHex()` 空串（空集全真）与奇数长度也返回 true，致 `SymmetricCryptoAndroid.decrypt` 对奇数长度 hex 调 `decodeHex` 报错、对奇数长度无填充 Base64 纯 hex 字符误判分支，改为要求非空且偶数长度。新增纯 JVM 测试 2 条，相关共 6 条通过 |
| `7deb27527` | 修复 `AnalyzeByRegex.getElement` 对可选未匹配分组用 `resM.group(i)!!` 强转抛 `NullPointerException`（同文件 `getElements` 已用 `?: ""` 空安全），导致含可选组的正则走 `getString` 崩而走列表正常；并为 `getElement`/`getElements` 补 `index !in regs.indices` 数组越界保护。新增纯 JVM 测试 3 条，analyzeRule 共 16 条通过 |
| `53f6019a3` | 补齐选择器 `ElementsSingle` 空结果集与短 token 边界：选中元素为空列表（`len=0`）时 `tag.p[:]`/`tag.p[1:]` 省略端点经负数转换和夹取会把 `-1` 混入索引集导致 `elements[-1]` 抛 `IndexOutOfBoundsException`（现 `len==0` 直接返回空集合）；`beforeRule` 为单个词（如 `class[0]`）时 `rules[1]` 越界（加 `rules.size > 1` 保护并回退 CSS 选择）。新增测试 2 条，analyzeRule 共 13 条通过 |
| `246a81c46` | 修复选择器索引 `ElementsSingle` 区间负步长计算错误：原把 `step = -2` 当负下标加 `len` 变成 `len-2` 的大正步长，导致 `[8:2:-2]` 只返回首项丢中间项；改为传正步长 `abs(stepX)`（方向由下方 `..`/`downTo` 决定）。另修非 `[]` 分支空数字段 `l.toInt()` 与 `rus.last()` 越界对畸形索引抛 `NumberFormatException`/`NoSuchElementException` 的问题。新增纯 JVM 测试 3 条，analyzeRule 共 11 条通过 |
| `f91fd62d7` | 修复 `AnalyzeByJSoup` 的 `@CSS:` 规则只写选择器省略 `@text`/`@属性` 后缀时 `lastIndexOf('@')` 返回 `-1` 导致 `ruleStrX.take(-1)` 抛 `IllegalArgumentException` 规则解析报错：无后缀时默认提取匹配元素 `text`，有后缀时保持原 CSS 拆分逻辑不变。新增纯 JVM 测试 2 条，相关共 6 条通过 |
| `79d61a89e` | 参考新挖掘 fork `Serendiy-Coisini/legado-loong-reader4.0` `97a689db6` 修复 `RuleAnalyzer` 健壮性：括号/方括号未平衡时原抛 `java.lang.Error`（穿透所有 `catch(Exception)` 直接崩进程），改为 `NoStackTraceException`；并修三处越界——`trim()` 空串/全分隔符 `queue[pos]` 越界，以及两个 `chomp*Balanced` 循环判 `pos == queue.length` 被末尾反斜杠双跳越过的死循环越界（改 `pos >= queue.length`）。新增纯 JVM 测试 4 条，共 6 条通过 |
| `228f1a8fa` | 修复阅读模拟解锁章数计算 `Period.between(...).days` 用了「月内剩余天数」(0..30) 导致书龄超一个月后解锁章数周期性跌回，改用 `ChronoUnit.DAYS` 总天数；并处理 `startDate` 默认 null 抛 NPE（回退今天与 `getStartDate()` 一致，原会在书架算未读章数时崩列表）与 Int 溢出。同时 `Book.fileCharset()` 对非法编码名回退 UTF-8（防本地 TXT 打不开），修 `StringUtils.trim` 全空白返回空格边界及 `dateConvert` 12 小时制 `HOUR` 把中午 12 点当 0 点。新增测试 4 条，共 7 条通过 |
| `2fd09a029` | 修复 `RuleUpdate.cacheSource`（规则订阅自动更新与 MCP 刷新共用）在发 HTTP 请求前就把 `ruleSub.update` 时间戳写库的问题：一旦网络超时或 JSON 解析失败，该订阅在 `updateInterval` 小时内都不会重试；改为下载与解析全部成功后才更新时间戳。同时新增流式 `readRuleSubscriptionItems` 兼容单个 JSON 对象 `{...}` 与数组 `[...]`（原 `fromJsonArray` 只认数组），保留拒绝 null/尾逗号 null 与尾部多余内容语义。新增测试 3 条，相关共 20 条通过 |
| `f65ba33b2` | 修复书源 `getTxtInFolder` 在空目录/不存在路径下无条件 `deleteCharAt(contents.length - 1)` 即 `deleteCharAt(-1)` 抛 `StringIndexOutOfBoundsException`，以及未过滤子目录导致对文件夹 `readBytes()` 报错的问题；抽出 `readFolderTextContents` 过滤普通文件并按文件名排序稳定拼接，保留原读后删临时目录语义 |
| `baf1d186b` | 参考 HapeLee `1f5dfbc56` 修复字典规则改名非事务先删后插（中途失败丢规则）与 `.onFinally` 保存失败也关弹窗丢输入的问题：`DictRuleDao` 新增 `@Transaction replaceAtomically`，`save` 只在 `onSuccess` 关闭弹窗、失败记日志并 toast 保留编辑内容。新增测试 2 条，相关共 6 条通过 |
| `434e79e4c` | 修复 `JsExtensions.getZipByteArrayContent`（书源 `java.getZipByteArrayContent`）while 循环内重复调用 `nextEntry` 导致索引为奇数的 zip 条目被跳过找不到的问题，并改走带 `maxBytes` 上限的 `ZipUtils.readEntryBytes` 流式读取；顺带修 `ZipUtils.unZipToPath` 用字符串 `startsWith` 校验路径可被 `../restore_evil` 同前缀兄弟目录绕过的隐患（改按段 `Path.startsWith`）并清理死分支。新增纯 JVM 测试 3 条 |
| `3e168f333` | 核对 HapeLee `502f7fbe1` 修复导入配置颜色串未兜底崩溃：`ReadBookConfig` 的阴影/下划线/背景色解析都有 `runCatching`/try 保护，唯独每次绘制都调的 `initColorInt`（正文三色）与 `initAccentColorInt`（强调色三色）裸调 `toColorInt()`，导入非法颜色串后 `Color.parseColor` 抛异常让阅读器反复崩溃；包 `runCatching` 回落原默认色。顺带把 `TextChapterLayout` 的 `matcher.group(1)!!` 改为 `?: continue`（参考 `63daf5d84`）。新增测试 2 条，相关 5 条通过 |
| `0f5f2828c` | 参考 HapeLee `ad1b2390b` 修复超过 2GB 的 EPUB/ZIP 后半部章节打不开：原 `AndroidZipEntry.offset` 为 `int` 且中央目录 `CENOFF` 用有符号 `readLeInt` 读取（>0x7FFFFFFF 变负数导致 `seek` 负偏移），改为 `long` + `readLeUInt32` 无符号 32 位读取（同步统一 EOCD/签名/CRC/大小读取）；顺带修 `PfdHelper.readFully` 在 `Os.read` 返回 `0`（EOF）时死循环的问题（改为 `count<=0` 抛 EOF）。新增纯 JVM 测试 3 条，`modules:book` 共 9 条通过 |
| `3ab73b15f` | 补齐 MCP 净化规则写接口缓存刷新：`settings_replace_rule_upsert`/`delete`/`set_enabled` 及 `BookshelfMcpTools` 的规则写入/草稿应用/回滚原先直接改 DAO 不刷新 `ContentProcessor` 内存快照（第 21 轮只修了 Web 控制器），导致正在阅读/朗读时规则不生效直到重进；在 6 个写路径补 `ContentProcessor.upReplaceRules()`。新增真实 Room 缓存一致性测试 1 条 |
| `e54dfbf14` | 对照 Legado_Max `35d74183f` 排查 REPLACE 级联删除发现：MCP `bookshelf_book_upsert` 对已存在书籍直接 `bookDao.insert`（`REPLACE` 先删 `books` 旧行 → `chapters` 外键 `ON DELETE CASCADE` 把整本书目录章节删光且不补回）并用 Gson 缺省值覆盖未传字段；`replaced_book_url` 分支没删旧行导致同名重复书；书架按 URL 添加同名书也有同类重复/非事务问题。新增 `BookDao.upsert`（`@Upsert` 原地更新不触发级联）、`mergeBookInput` 部分字段合并与事务保护。新增 Room 测试 2 条，相关共 55 条通过 |
| `b56df6a48` | 参考 LegadoTeam `#1467` 修正朗读高亮行定位与跨页字符位置：图片行 `text` 为空而 `stringBuilder` 追加了 `" "` 占位符（独立成段还有换行），原 `upPageAloudSpan` 按 `text.length+换行` 手算行起点导致图片多的章节朗读高亮逐段错位，`calcTextLinePosition` 跨页基准同样累积偏移；改用行实际 `pagePosition` 区间匹配并统一跨页连续基准。相关排版/高亮回归 105 条全过 |
| `7be5734f6` | 参考 LegadoTeam `#1473` 修复目录总章数不变但正文链接整批更换（镜像换链/防盗链 URL 刷新）时 `lastCheckCount` 恒 0 不提示更新：新增纯函数 `computeTocLastCheckCount` 对比新旧正文 URL 集合统计新链接数（排除卷名、保留已有未读计数、首次入库不误报），差异大于 0 时刷新 `latestChapterTime`。新增测试 |
| `956bc8348` | 参考 LegadoTeam `#1509` 并深挖修复书源代理配置：header 中 `Proxy` 大小写/空格不识别且原样当 HTTP 头发出；`getProxyClient` 对无 scheme 代理串 `ms.first()` 抛 `NoSuchElementException` 崩请求、认证正则把标准 `user:pass@host:port` 解析错。改为 `parseProxyConfig` 支持无 scheme/大小写/标准与旧版两种认证/IPv6，非法输入回退默认网络不崩，`extractProxyOption` 忽略大小写剥离 `proxy` 头。新增测试 |
| `6925b2d03` | 参考 LegadoTeam `#1475` 修复 `Debug` 用 `++`/`--` 直接调试目录/正文时 `book.bookUrl`/`name`/`type` 与 `chapter.baseUrl`/`bookUrl` 全为空（JS 书源读不到书籍地址、相对图片链接无拼接基准）：新增 `buildDirectBookDebug` 完整填充。相关测试共 37 条通过 |
| `fc3096c79` | 参考 Legado_Max `e60567421` 修复 `data:` 图片与本地路径路由：原 `LegadoDataUrlLoader` 对非漫画返回 null 导致普通书籍/封面 `data:` 图片落入 OkHttp 报非法 scheme，正则不含换行导致跨行 base64 被截断损坏，`FilePathLoader.handles` 恒 true 拦截 http/data URI 致预加载回退必失败；改为全类型支持、新增严格 RFC2397 `decodeDataUrl()`、`OkHttpStreamFetcher` 兜底解析出的 `data:`、本地加载器排除非本地 scheme。新增测试 4 条 |
| `0375711de` | 参考 LegadoTeam `#1630` 修复 `SharedJsScope` 并发竞态：原 `getScope` 无锁双检并发首建多个独立 scope（全局状态互相丢失）且 `refreshJSLib` 期间慢下载会把旧库回写到 `scopeMap`/`aCache`；改为按 key 创建锁保证同 key 同实例，加 jsLib 代际计数防陈旧下载回写缓存。新增测试 2 条，相关共 28 条通过 |
| `9a46f1a3a` | 参考 HapeLee `67db72399` 修复排版配置非原子写丢配置：`ReadBookConfig.save()` 原先 `delete` 再 `writeText`（杀进程或并发写会丢全部排版预设/留半截 JSON）；新增 `FileUtils.writeTextAtomic`（同目录 `.tmp` 直写并校验字节数 + `Files.move(REPLACE_EXISTING)` 原子覆盖，失败抛异常且保留旧文件）。新增测试 2 条，相关共 39 条通过 |
| `16cb90513` | 参考 HapeLee `adb42c18d` 修复 Web `saveRule`/`delete` 替换规则成功仍返回 `isSuccess=false`：成功分支补 `returnData.setData(rule)`（`ReturnData` 默认 `isSuccess=false`）。新增 `ReplaceRuleControllerTest` |
| `c25cde699` | 参考 HapeLee `18f5138db` 修复前台服务启动超时风险：`BaseReadAloudService`/`AudioPlayService` 的 `startForeground` 原先包在异步 `execute` 协程里延迟执行且状态回传失真，改为生命周期栈上同步调用，防系统超时强杀进程 |
| `2d2de9507` | 参考 HapeLee `fec7e6aa6` 统一 Rhino 上下文入口与包装器时序：4 处 `Context.enter() as RhinoContext` 裸强转改走 `enterRhinoContext()`（提为 public，避免线程被普通 Context 污染后强转崩且无法退出），并将 `App.initRhino()`（WrapFactory 注册）提前到慢协程前，防冷启动早期脚本缺 Native 包装器。新增测试 1 条，Rhino 相关共 45 条通过 |
| `a1b9569c1` | 参考 HapeLee `9b434db68` 修复默认目录/字典迁移标记被提前消费与升级竞态：`needUpTxtTocRule`/`needUpDictRule` 原 getter 调 `isLastVersion` 一读就写已升级标记（导入失败不重试）；改为只读判断+成功后 `mark*Updated`、各项独立重试，并按各自数据版本判断不依赖 `appVersionCode`，`DefaultData.upVersion()` 提前到慢协程前发起。新增测试 1 条 |
| `4bf2a13ca` | 参考 HapeLee `bbb792809` 空标题防护：章节标题或替换后标题为空时不构造去重标题正则，避免零长度正则误吞正文首句开头的书名/标点；保留显式图片改删规则设计不变。新增 `BlankDuplicateTitleTest` |
| `c782fb72e` | 参考 HapeLee `ed7abaf01` 为 `ReadBookConfig` 5 个关键 getter 加边界保护（`textSize<=0`→18、`bgAlpha` 限 0..100、`letterSpacing` 非有限→0.1、`lineSpacingExtra<0`→12 且保留合法 0、`titleSegScaling` 非法→1），防导入异常排版配置导致正文不可见。新增 `ReadBookConfigBoundsTest` |
| `12e204c28` | 参考 HapeLee `0042f2b4c` 修复 WebDAV 探测误报：原 `WebDav.check()` 网络异常默认返回 `true`（服务器断连也当授权可用）；改为默认 `false`，同时 `AppWebDav.upConfig` 探测失败时保持 `authorization=null` 但**绝不删除已存密码**（避免断网启动抹密码）。新增 `WebDavCheckTest` 3 条 |
| `592bb4aa1` | 参考 HapeLee `464e5c396` 补齐净化规则缓存失效：Web API `ReplaceRuleController` 保存/删除、旧数据导入 `ImportOldData`、备份恢复 `Restore` 四处直写 `replaceRuleDao` 时补调 `ContentProcessor.upReplaceRules()`（原只覆盖了编辑页/ViewModel 路径，导致这几处改规则后不重启不生效） |
| `647ac1a26` | 参考 Max SUM `284a28a5e` 为剩余非会话代码编辑入口（AI 模板/字典/替换规则/段评图标）加 `CodeEditTextTransport`：超 32k 字符文本走进程内纯内存缓存只传 key，避免 Binder 事务过大触发 `TransactionTooLargeException`；源编辑字段原本已有会话存储不受影响。另加 `TextPage.containPos` 空表保护。新增测试 3 条 |
| `264c65d94` | 参考 Max SUM `5183d9b2f` 修复前台服务通知被静默丢弃：通知渠道 `createNotificationChannels` 提前到异步慢活之前同步执行；通知权限授予回调去掉 `!isForeground` 限制立即补投（Android 13+ 未授权时投递被吞） |
| `a30054e61` | 参考 Max SUM `09da24f57` 持久化分类 JS 的 `infoMap` 副作用：`exploreKinds` 执行分类 JS 后立即 `saveNow()` 落盘，缓存命中也以 `hasPersisted()` 为条件（未落盘存量自动重跑一次补齐筛选参数） |
| `6e26c731f` | 参考 Max SUM `ce3a1f769`/`99817451c` 修复图片二次解密：已成品的 `data:` 图片不再跑第二次 `imageDecode` 规则；`isImageBytes` 按魔数识别格式，原图本就是图片而解密结果异常/非图时回退原图（ByteArray 与 InputStream 两个 `decode` 重载都修）。新增 `ImageUtilsDataUrlAndFallbackTest` 3 条 |
| `3bb8a194d` | 参考 Max SUM `f1e9073e4` 修复 JS 对象/`LinkedTreeMap` 条目字段规则按字面键取值：字段规则写 `$.name` 或 `@js:` 时取空导致书/章条目被丢弃；新增 `getObjectItemResult` 按 Json/Js 模式分派，裸键行为不变。先在旧代码复现测试失败后修复，现通过 |
| `5dd718e7d` | 参考 LegadoTeam `874a12655` 修复 TXT 目录规则导入误判：`TxtTocRule.equals` 只比 `id`，原导入比较用 `!=` 导致同 ID 内容更新被当已存在而不勾选；新增 `hasSameImportContent` 比较全部字段。新增 `TxtTocRuleImportComparisonTest` 2 条 |
| `8bc31f11a` | 参考 LegadoTeam `8a06290a1` 在 `RhinoContext.initStandardObjects` 提前获取 `JSON` 属性完成惰性初始化，避免共享 scope 多线程首次访问 JSON 的并发初始化竞态。新增 `RhinoJsonEagerInitTest`（6 线程 300 次并发 parse/stringify） |
| `8b0c5ab9f` | 参考 LegadoTeam `6d0b0a87c` 后台任务 WebView 不复用曾挂载到窗口的池实例：`VisibleWebView` 记录 `hasBeenAttachedToWindow`，`WebViewPool.acquire(forBackground)` 优先选未挂载实例，`BackstageWebView` 传入 `true`。新增 `WebViewPoolBackgroundAcquireTest` 1 条 |
| `4eb528949` | 参考 LegadoTeam `5198645f0` 修复 Cronet 跨域重定向携带 `Authorization`：`buildRedirectRequest` 在 scheme/host/port 任一变化时剥除 `Authorization` 头（防泄露与预签名 CDN 403）。新增 `CronetRedirectAuthTest` 3 条 |
| `961924a06` | 参考 LegadoTeam `35eb2ccba` 修复已取消后台 WebView 干扰复用实例：`destroy` 幂等并 `removeCallbacksAndMessages(null)` 清除待执行重试任务；协程取消后 posted `load()` 不再去池里取实例加载。新增 `BackstageWebViewDestroyGuardTest` 1 条 |
| `292f9f436` | 参考 LegadoTeam `74f8406fa` 修复备份先删/截断旧文件风险：新增 `BackupDestination.kt` 本地先写 `.part` 再原子替换，SAF 先写临时文档并回读 SHA-256 校验、保留旧名可回滚后再替换。新增 `BackupDestinationTest` 4 条 |
| `0c7750898` | 参考 LegadoTeam `bd8b1c210` 补全导出限长与保留名：`normalizeExportFileName` 限 200 UTF-8 字节（MD5 标记接首尾、不切裂多字节字符），处理 `CON`/`NUL` 等 Windows 保留名，用于导出文件名与插图目录；旧 `exportWebDav` 补文件名 URL 编码。新增 `ExportNameLengthTest` 3 条 |
| `47c3ba522` | 参考 LegadoTeam `6eb051bcb` 修复预加载人工验证被阅读页失焦取消：`cancelPreDownloadTask` 跳过正在等待验证的协程分支，`getVerificationResult` 增加 Job 取消感知（1 秒分段 park + 取消抛 `CancellationException`），并把原先多余走 Room/磁盘删除的 `clearResult` 改为纯内存 `deleteMemory`。新增 `SourceVerificationJobTest` 2 条 |
| `c6b1db463` | 参考 LegadoTeam `7ce059edc`/`daeabb071` 修复 MOBI/AZW3 解析：KF8 最后一章 `nextHref` 解析不到时不再返回空串（读到本节末尾，修掉最后一章丢首段正文），`parsePosURI` 用 `toIntOrNull` 防溢出；KF6 无分页标记的书 `nextStart < available` 生成单节不再目录为空，并防 EOF 重复扫描。新增纯 JVM `Kf8SectionAssemblyTest` 4 条 |
| `f820a0417` | 参考 LegadoTeam `4fc576ae3` 修复后台 WebView 并发串结果：`result` 原先写入共享键 `webview_result` 再读回，并发任务覆盖互串；改为每个任务独立 `RuleResultBridge` 桥注入并在 `WebViewPool` 清理列表登记。新增 `BackstageWebViewResultBridgeTest` 2 条 |
| `fec0450e1` | 参考 LegadoTeam `17fcac86a` 把 `RhinoClassShutter` 72 项黑名单 `listOf(...)` 改为 `buildList { add(...) }`，规避 Android 6 压缩包大 vararg 数组初始化失败导致书源脚本初始化失败；黑名单内容不变，策略测试 15 条通过 |
| `7548860c3` | 参考 LegadoTeam PR #1593/#1598 子项：`BaseService` 增加可覆写 `stopOnTaskRemoved`，`DownloadService` 在仍有未完成更新包（带 SHA-256）下载时划掉最近任务不停服务（保证后台下完能校验并唤起安装）；订阅拦截 Set-Cookie 改按最终跳转 URL 写入并用 `use` 确保关闭响应。新增 `BaseServiceTaskRemovedTest` 2 条 |
| `dc4f13959` | 参考 LegadoTeam PR #1597 修复 Cronet 重定向跳次取消/超时失效：`request` 只在首跳响应头到达时赋值导致重定向在途取消的是旧跳次；`OldCallback` 用初始 `urlRequest.isDone` 判断超时在重定向后永不成立而返回 code=0 假响应；`NewCallBack` 超时未取消原生请求。统一 `startTrackedRequest`/`cancelActiveRequest` 跟踪取消活跃跳次。新增 `CronetRedirectCancelTest` 3 条 |
| `69f09e84c` | 参考 LegadoTeam PR #1602 修复导出净化顺序与图片链接改写：TXT/EPUB 统一先跑 `getContent(useReplace)` 让净化规则看到原始 `<img>`，再过滤图片并改写链接；`rewriteImageSources` 只改标签 `src` 区间（不误改正文同 URL 文本、相对路径可正常替换、本地无缓存不产生 `../Images` 死链）。新增 `ExportImageRewriteOrderTest` 4 条（导出相关共 21 条通过） |
| `26028b8ca` | 参考 Max SUM `4141e7fce` 补齐 JS 字符串请求头网络方法：新增 `JsHttpExtensions` 提供 `get/head/post(url, [body,] headerJsonString)` 重载并接入 `BaseSource`/`AnalyzeRule`/`AnalyzeUrl`，不影响 WebView 版 `get/post`。新增 `JsHttpExtensionsTest` 3 条 |
| `4555711c4` | 参考 Max SUM `927ae91f1` 加固 `Context.getSharedPreferences(dir, fileName)`：反射修改 `mPreferencesDir` 后在 `finally` 还原原值（并支持直接 `ContextImpl`），杜绝调用后其他偏好文件读写落到自定义目录。新增 `PreferencesDirRestoreTest` 2 条 |
| `0f4fe3882` | 参考 MD3 `45d6700f1` 下载残留清理并强化为原子写入：`WebDav.downloadTo` 先写同目录 `.part` 临时文件，完整下载校验后再替换目标文件，异常/取消清理临时文件且不覆盖旧的好文件；`replaceExisting=false` 不会被半截文件骗过。新增 `WebDavDownloadToTest` 3 条（共 17 条 WebDAV 回归通过） |
| `c83a82bb8` | 参考阅读Sigma `964d49e84` 修复 `Book.addDelTag` 位掩码运算符写错（`and tag` 导致初始为 0 的 `delTag` 永远加不上标志位）：改为 `or tag`，修复 JS 书源调用 `addDelTag` 开启去 ruby/标题标签无效的问题。新增 `BookDelTagTest` 2 条 |
| `0156201c4` | 参考 legadoT `f2756c82c` 修复导出文件名未清洗：两个 `getExportFileName` 的默认/回退路径原先不调用 `normalizeFileName`，书名含 `/`/`:` 会拼进本地路径导致导出失败；统一走 `safeExportFileName` 清洗并去首尾空白/点号，`fileNameRegex2` 增加控制字符，导出插图子目录同样清洗。新增 `ExportFileNameSanitizeTest` 3 条 |
| `3b3cf2d4b` | 参考 LegadoTeam `d2f5c225d` 修复开启 VPN 时 Web/MCP 服务通知栏显示 VPN 隧道 IP：`getLocalIPAddress` 过滤 `tun`/`ppp`/`wg`/`tap`/`utun` 网卡并跳过未启用接口，按 Wi-Fi/以太网 > 其他私网 > 其他稳定排序。新增纯 JVM 测试 `NetworkUtilsLanAddressTest` 4 条 |
| `84880480a` | 参考 LegadoTeam `8f3cfdb1c` 修复乱码/空白：Cronet `AbsCallBack` 缺省 Content-Type 去掉硬编码 `charset=utf-8`（交由 `EncodingDetect` 探测 GBK）；新增 `Response.decompressForText()` 供订阅 WebView 拦截解压显式 `Accept-Encoding` 的 gzip/deflate 响应。新增 `OkHttpDecompressTextTest` 4 条 |
| `5742e35dc` | 参考 legadoPP `3476d3d8c` 修复缓存服务僵尸通知：`CacheBookService` 通知由 `notificationManager.notify` 每秒刷新，原 `onDestroy` 未显式取消刷新协程与移除通知；现保存 `notificationJob` 并在销毁时取消、`stopForeground(STOP_FOREGROUND_REMOVE)` 并 `cancel` 通知，`upCacheBookNotification` 加 `isRun` 守卫 |
| `abac76d49` | 移植 LegadoTeam `2435354ad`/`5dc52ef88` 同类修复：Android 5/6 的 `NetworkChangedListener` 因缺 `else` 永远返回 null 而不注册接收器（已修并加幂等保护）；`BaseService` 统一 `tryStartForegroundNotification` 捕获 FGS 权限拒绝（含 Android 14+ SecurityException/app-op deny）并返回 `START_NOT_STICKY` 停服不闪退，`McpService` 先提升前台再启动监听 |
| `7c6586895` | 修复「按字数排序搜索完后不在第一页」：LazyColumn 按 item key 锚定旧可见项，节流批次把长书插到前面会把索引推到中段；现通过 `scrollToTopToken` 在新查询发起、切换字数排序、字数排序新搜索结束时回顶（loadMore 分页不打断浏览位置）。新增 `SearchSortScrollTest` 3 条 |
| `2a98825c4` | 从 HapeLee/legado-with-MD3 `3fafa8a58` 移植校验失效分组：`unwrapRhino` 还原 `WrappedException`/`ScriptException` 包裹的无堆栈业务异常与超时，`checkFailureGroup` 在还原后判定，超时不再误标「js失效」；`CheckSource.timeout` 防御非法遗留值。MD3 的人工验证挂起问题 NG 已有 `SourceInteractionPolicy` 覆盖，UI 超时校验 NG 侧本就存在 |
| `34c3222e8` | JS 书源导入沙箱遮蔽 Java 互操作绑定：`getRuntimeScope` 链到 `initStandardObjects` 后 `java`/`Packages` 可达，导入脚本违背「运行时绑定不可见」契约；现以 `Undefined` 遮蔽 `java`/`Packages`/`importClass`/`importPackage`/`JavaAdapter`。该失败在 2026-12-07 基线即存在（上游 `34cc2757c` 引入），非本轮移植引入 |

对应测试：`CacheBookQueueTest` 28、`ReadingPaceControllerTest` 15、`WebDavBackupRetentionTest` 4、
`BookshelfCacheViewModelTest` 2、`CacheBookRequestSerializationTest` 2、`BookshelfManageSortTest` 7、
`BookshelfTypographyTest` 2、`ExploreCategoryCacheTest` 4；合并后 64 条核心回归全部通过。
上游 `c3d1d879d..18f1160bb` 改动涉及的 33 个测试类也已定向跑过。

## 外部版本调研与移植

2026-12-31 全网调研结论见工作区 `legado全网版本调研-2026-12-31.md`：`LegadoTeam/legado` 的维护活跃度与小修复密度最高，
`HapeLee/legado-with-MD3` 偏 UI 重写只宜取后端修复，`Suml-1/Legado_Max` 的详情 HTML 模板与 `Autsunset/legado-vox`
的多人听书归因可作为后续候选；`CCSSNE/legadoC` 只有发布快照、`Jingshiro/legado` 已停更数月，不整包合并。
首个已移植项为 `be8ebe6f5`（GitHub 更新限流/访问拒绝诊断），新增 `GitHubUpdateRateLimitTest` 4 条，
原有 `AppUpdateReleaseTest` 12 条继续通过。
第 2 项评估（LegadoTeam `953c884fd` JS 库隔离）结论为不移植：NG 已有按书源命名空间隔离、
`RhinoClassShutter` 类策略与 `JsLibraryBundle` 安全模型，直接套旧架构 diff 会倒退；
但顺藤排查出上述导入沙箱契约失败并已修复（`34c3222e8`）。

## 发布签名与稳定包

- 当前签名公钥证书、指纹与历史密钥见 [`legado-ng-release-signing.md`](legado-ng-release-signing.md)。
- 稳定包由 `:app:assembleAppRelease` 使用 `app/signing.properties` + 本地 `app/legado.jks` 签名，
  R8 压缩并收缩资源；产物放工作区 `dist`，旧版本包保留作对照。
- 2027-01-01 最新稳定包（由 `a45cdcf15` 构建）：versionName `3.27.010111`，versionCode `28232`，
  文件名 `legado-ng-feature-release-3.27.010111-vc28232.apk`，
  APK SHA-256 `923638243F756D8087E412D6814E3305A6A69491D1D86A1A56CD7E8AB6EB4C07`。
