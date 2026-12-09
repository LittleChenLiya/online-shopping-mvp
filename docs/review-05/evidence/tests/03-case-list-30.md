# 系统测试用例清单（30 条）

项目：online-shopping-mvp　|　责任人：庄云月（第 12 组 · 系统测试与跨层验收）

执行方式：`mvn -f backend-java/pom.xml test`，Spring Boot 随机端口启动 + HttpClient 发真实 HTTP + 独立临时 SQLite。
执行结果：**30 / 30 通过**，失败 0，跳过 0，总耗时 10.66 s。

> 编号 1–20 为原有用例，21–30 为本轮新增（新增文件 `SystemAcceptanceExtendedTest.java`）。耗时取自 surefire 实际运行值。

## 系统验收（真实 HTTP 跨层）　`SystemAcceptanceTest`（16 条 / 4.52 s）

| 序号 | 用例方法 | 验证点 | 耗时 |
|---:|---|---|---:|
| 1 | `reinitializeKeepsDataAndChangedPassword` | 重新初始化不清空业务数据；改过的密码仍然有效 | 459 ms |
| 2 | `rejectedOperationDoesNotChangeState` | 被拒的冻结（不存在意向/商品）与非法 action 不改变任何状态 | 150 ms |
| 3 | `fullWorkflowAndHistory` | 完整交易闭环：发布→两条意向→冻结→失败恢复→再冻结→成交下架；校验历史与 4 条事件 | 225 ms |
| 4 | `validationAndDuplicateIntent` | 价格/图片/名称入参校验；同一号码重复意向 409；非法电话 400 | 208 ms |
| 5 | `specialCharactersSavedAsData` | SQL 注入与 <script> 字符原样存储、原样回读，不当代码执行 | 135 ms |
| 6 | `rejectsWrongJsonFieldTypesAndCountsUnicodeCharacters` | 字段类型必须匹配；名称长度按 Unicode 码点计算（80 个 emoji 通过） | 143 ms |
| 7 | `expiredAndForgedSessions` | 过期会话与伪造 Cookie 均不再被放行 | 126 ms |
| 8 | `staticFilesAndPrivatePaths` | 静态资源 200 且带 nosniff；数据库、README、源码等私有路径 404 | 136 ms |
| 9 | `malformedJsonAndBodyLimit` | 畸形 JSON（{、[]、null、双对象、NaN）→ 400；空体与超 3MB → 413 | 1081 ms |
| 10 | `concurrentDuplicateIntent` | 同一号码并发提交意向，只落一条 | 154 ms |
| 11 | `concurrentPublish` | 两线程同时发布，仅一件成功，另一件 409 | 138 ms |
| 12 | `requestGuards` | 缺 X-Requested-With 或跨站 Origin → 403；非 JSON → 415；未知路径 → 404；字段类型错 → 400 | 62 ms |
| 13 | `conflictingTradeResultsAreConsistent` | 成功与失败并发互斥，事件数、商品状态、意向状态三者一致 | 159 ms |
| 14 | `concurrentFreezeSelectsOneBuyer` | 两个买家并发冻结，只选中一个，selected_intent_id 唯一 | 152 ms |
| 15 | `authenticationPasswordAndLogout` | 未登录一律 401；改密后旧会话与旧密码全部失效；登出后会话终止 | 539 ms |
| 16 | `limitsDoNotCreateProduct` | 超长名称/描述、超 2MB 图片被拒且不落库 | 251 ms |

## 密码学兼容　`PasswordCompatibilityTest`（3 条 / 0.27 s）

| 序号 | 用例方法 | 验证点 | 耗时 |
|---:|---|---|---:|
| 17 | `randomSaltAndMalformedHashes` | 每次生成不同随机盐；畸形哈希不抛异常，直接判为不匹配 | 165 ms |
| 18 | `verifiesPbkdf2Sha256KnownVector` | PBKDF2-SHA256 与已知标准向量一致 | 2 ms |
| 19 | `verifiesUnicodePasswordFromIndependentImplementation` | 与独立实现的 Unicode 密码哈希互相认可 | 102 ms |

## 遗留数据库迁移　`LegacyDatabaseCompatibilityTest`（1 条 / 0.71 s）

| 序号 | 用例方法 | 验证点 | 耗时 |
|---:|---|---|---:|
| 20 | `continuesFrozenTradeFromActualPythonDatabaseWithoutResettingPassword` | 直接用 Python 版真实数据库续接“冻结中”交易，且不重置已改密码 | 692 ms |

## 系统验收补充（本轮新增）　`SystemAcceptanceExtendedTest`（10 条 / 5.16 s）

| 序号 | 用例方法 | 验证点 | 耗时 |
|---:|---|---|---:|
| 21 **🆕** | `freezeRequiresMatchingIntentOfSameProduct` | freeze 缺 intent_id → 400；用别的商品的意向 → 409；本商品意向 → 200 | 959 ms |
| 22 **🆕** | `databaseUniqueIndexBlocksSecondUnsoldProduct` | 绕过接口直接插第二条未售商品被唯一索引拒绝，事务回滚且无脏数据 | 267 ms |
| 23 **🆕** | `frozenProductRejectsNewIntentAndKeepsPublicStatus` | 冻结期间新意向 409；公开状态为 frozen；selected_intent_id 指向被选买家 | 171 ms |
| 24 **🆕** | `phoneVariantsNormalizeToSameNumber` | 括号、空格、横线写法归一化后判重 409，入库存归一化号码；长度与格式非法 400 | 191 ms |
| 25 **🆕** | `soldProductThenNextCycleVisible` | 成交后前台不再展示、未售位释放，可发布下一件；历史按 active+sold 排列 | 173 ms |
| 26 **🆕** | `logoutOnlyEndsCurrentSession` | 登出只删当前会话记录，另一台设备的会话仍可正常访问 | 199 ms |
| 27 **🆕** | `priceBoundaryValuesRoundTrip` | 0.01→1 分、9999999.99→999999999 分；0.00/0.001/8 位整数/三位小数/带符号 一律 400 | 208 ms |
| 28 **🆕** | `eventLogIsCompleteAuditTrail` | 冻结→失败→再冻结→成交留 4 条事件，倒序、字段齐全、时间格式合法 | 168 ms |
| 29 **🆕** | `sessionCookieHasStrictAttributes` | Set-Cookie 含 HttpOnly、SameSite=Strict、Path=/、Max-Age=28800；登出下发 Max-Age=0；令牌不出现在响应体 | 136 ms |
| 30 **🆕** | `publicEndpointsNeverExposeBuyerContact` | 公开接口字段恰好 7 个，不含联系方式、备注、选中的意向、成交时间 | 143 ms |

## 覆盖维度分布

| 维度 | 条数 | 说明 |
|---|---:|---|
| 核心交易主流程 | 4 | 全流程、事件链、冻结态、成交后循环 |
| 输入校验与边界 | 6 | 长度上限、图片上限、特殊字符、类型、价格、电话 |
| 安全与鉴权 | 6 | 登录/改密/登出、过期与伪造、请求守卫、Cookie、隐私、多会话 |
| 并发与事务一致性 | 5 | 发布/意向/冻结/结果并发与回滚 |
| 状态机与数据约束 | 3 | 重初始化、冻结匹配、唯一索引兜底 |
| 报文与静态资源 | 2 | 畸形 JSON 与体积、静态与私有路径 |
| 密码学兼容 | 3 | 随机盐、PBKDF2 向量、跨实现互认 |
| 遗留库迁移 | 1 | Python 版真实库续接 |

## 复现命令

```powershell
$env:JAVA_HOME="C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot"
$env:Path="$env:JAVA_HOME\bin;D:\download\b\tools\maven\apache-maven-3.9.9\bin;$env:Path"
cd D:\download\b\online-shopping-mvp-main
mvn "-s" "D:\download\b\tools\maven\settings.xml" "-B" "-Dfile.encoding=UTF-8" "-f" "backend-java/pom.xml" "test"
```

结果文件：`backend-java/target/surefire-reports/TEST-*.xml`、`logs/junit-test.log`、`logs/junit-result.json`。
