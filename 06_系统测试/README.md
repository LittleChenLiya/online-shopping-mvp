# 在线购物系统 · Java 版 / 挑战 A · B · C

面向单一卖家的线下交易系统。基线版保留单商品及游客意向流程；挑战 A 新增多商品、两级分类、搜索、多图与格式化描述、数量库存、客户注册登录、购买历史和卖家客户管理。

当前仓库同时包含三个挑战，共用同一 SQLite 库与账号体系：**挑战 A** 小店（多商品、两级分类、库存），入口 `/challenge-a`；**挑战 B** 购物车与订单流转，入口 `/challenge-b`；**挑战 C** 收货地址、配送订单、演示支付、物流登记与单项售后，入口 `/challenge-c`；基线版入口 `/`。

当前正式源码为 **Java 17 + Spring Boot 3.5.16 + Maven + SQLite**；前端为 HTML/CSS/JavaScript。第一阶段 Python 源码已归档到 `legacy/python-stage1/`，Java 的启动、构建和测试不依赖 Python。

---

## 从零复现（命令可逐条复制）

以下步骤在一台干净机器上从克隆到跑出全部证据，命令已在 Windows 11 + Temurin JDK 17.0.21.1 + Maven 3.9.9 上实测通过。

### 0. 环境要求

| 组件 | 版本 | 用途 | 是否必需 |
|---|---|---|---|
| JDK | 17 或更高 | 编译与运行 | 必需 |
| Maven | 3.6.3 或更高 | 构建、测试 | 必需 |
| Node.js | 22 或更高 | 浏览器验收脚本 | 仅验收需要 |
| Edge / Playwright Chromium | 任意较新版本 | 浏览器截图 | 仅验收需要 |

```bash
java -version    # 必须是 17.x，出现 1.8.x 需先切换 JAVA_HOME
mvn -version     # 需显示 Java version: 17
```

JDK 是 8 时（本机曾出现 `java version "1.8.0_102"`），先临时切换再执行后续命令：

```powershell
$env:JAVA_HOME="C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot"
$env:Path="$env:JAVA_HOME\bin;$env:Path"
java -version
```

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)   # macOS
```

### 1. 取代码

```bash
git clone https://github.com/LittleChenLiya/online-shopping-mvp.git
cd online-shopping-mvp
```

未安装 git 时，在仓库页 `Code → Download ZIP` 解压后进入目录，效果相同。

### 2. 构建

```bash
mvn -B clean package -f backend-java/pom.xml
```

首次执行需联网拉取 Spring Boot 依赖，约 1～3 分钟；成功标志是末尾出现 `BUILD SUCCESS` 并生成 `backend-java/target/online-shopping.jar`。镜像较慢时追加 `-s <你的settings.xml>` 指向国内镜像。

### 3. 运行

```bash
java -Dfile.encoding=UTF-8 -jar backend-java/target/online-shopping.jar
```

Windows 也可双击 `启动系统.bat`（挑战 A 用 `启动挑战A.cmd`，挑战 C 用 `启动挑战C.cmd`）。启动后访问：

| 页面 | 地址 |
|---|---|
| 基线版 | http://127.0.0.1:8000 |
| 挑战 A 小店 | http://127.0.0.1:8001/challenge-a（直接运行 JAR 时用 8000 端口） |
| 挑战 B 购物车 | http://127.0.0.1:8000/challenge-b |
| 挑战 C 配送 | http://127.0.0.1:8000/challenge-c |

卖家初始账号 `seller` / `seller12345`，客户自行注册。数据库默认 `data/shop.db`（挑战 A 为 `data/challenge-a.db`），重启保留数据；要重置就停服务后删除该文件。

### 4. 跑系统测试（30 例）

```bash
mvn -B test -f backend-java/pom.xml
```

预期输出 `Tests run: 30, Failures: 0, Errors: 0, Skipped: 0`。原始报告在 `backend-java/target/surefire-reports/`。

只跑某一类或某一条：

```bash
mvn -B test -f backend-java/pom.xml -Dtest=SystemAcceptanceExtendedTest
mvn -B test -f backend-java/pom.xml -Dtest=SystemAcceptanceExtendedTest#priceBoundaryValuesRoundTrip
```

测试使用随机端口真实 HTTP 与独立临时 SQLite，不读写 `data/shop.db`，因此可随时重复执行。

### 5. 跑挑战 C 自动化验收（C01–C08）

```bash
npm install
node tests/challenge-c-acceptance.mjs
```

Windows 下若不想下载 Chromium，复用本机 Edge：

```powershell
$env:SHOP_BROWSER="msedge"
node tests/challenge-c-acceptance.mjs
```

脚本自启已构建的 JAR、使用隔离数据库与随机端口，产出 `docs/review-05/evidence/challenge-c/` 下三张页面截图与结果摘要。挑战 A 同理：`node tests/challenge-a-acceptance.mjs`。

### 6. 逐项复核 C01–C03（24 项断言）

```bash
node docs/review-05/evidence/tests/07-c01-c03-probe.mjs
```

在仓库根目录执行，输出 24 行 `✓/✗` 明细与通过总数，并把结果写入 `logs/`。最近一次运行：24 / 24 全部通过。

### 7. 常见问题

| 现象 | 原因 | 处理 |
|---|---|---|
| `mvn -version` 显示 Java 8 | JAVA_HOME 指向旧 JDK | 按第 0 步切换后再构建 |
| `BUILD FAILURE` 且报缺少依赖 | 首次构建未联网或镜像不通 | 配置 `-s settings.xml` 指向可用镜像 |
| 启动报端口占用 | 8000/8001 已被占用 | `scripts/start.ps1 -Port 8010` 或改 `SHOP_PORT` |
| 页面 404 | 前端未打进 JAR | 重新执行第 2 步 `package`，JAR 内已含前端 |
| 验收脚本报缺少浏览器 | 未装 Edge 或 Playwright | 设置 `SHOP_BROWSER=msedge`，或 `npx playwright install chromium` |
| 中文日志乱码 | 控制台编码非 UTF-8 | 加 `-Dfile.encoding=UTF-8`，或 `chcp 65001` |

### 8. 源码从哪里读

全部实现即本仓库，无需额外生成代码。按依赖顺序读这几个文件即可串起主链路（路径相对 `backend-java/src/main/java/cn/course/shopping/`）：

| 文件 | 行数 | 职责 |
|---|---|---|
| `ShopApplication.java` | 10 | 启动入口、端口与数据库路径绑定 |
| `common/Database.java` | 98 | SQLite 连接、建表、`BEGIN IMMEDIATE` 事务封装 |
| `common/Input.java` | 30 | 请求字段校验、电话归一化 |
| `web/RequestGuard.java` | 64 | 会话认证、`X-Requested-With` 跨站校验 |
| `web/FrontendController.java` | 22 | `/`、`/challenge-a`、`/challenge-b`、`/challenge-c` 页面路由 |
| `account/AccountService.java` · `account/Passwords.java` | 60 · 39 | 登录、Cookie 会话、PBKDF2-SHA256 改密 |
| `product/ProductService.java` | 74 | 发布商品、在售/冻结唯一性、库存扣减 |
| `buyer/BuyerService.java` | 38 | 提交购买意向、电话去重 |
| `trade/TradeService.java` | 59 | 冻结 / 成交 / 失败回滚与事件记录 |
| `challenge/CSchema.java` · `CAddresses.java` · `CDelivery.java` · `CAfterSales.java` | 38 · 84 · 92 · 90 | 挑战 C：地址、配送订单与状态机、演示支付回执、售后 |
| `challenge/BSchema.java` · `BOrders.java` · `BCollection.java` | 18 · 178 · 100 | 挑战 B：购物车、订单与流转 |
| `challenge/Catalog.java` · `Customers.java` · `Orders.java` | 95 · 75 · 83 | 挑战 A：分类商品、客户、交易 |
| `backend-java/src/test/java/.../SystemAcceptanceTest.java` | 16 例 | 基线交易主链路、并发、拒绝路径 |
| `backend-java/src/test/java/.../SystemAcceptanceExtendedTest.java` | 10 例 | 会话安全、公开字段白名单、价格边界、幂等与索引约束 |

---

## 挑战 A 启动与规则

Windows 双击 `启动挑战A.cmd`，或执行 `powershell -NoProfile -ExecutionPolicy Bypass -File scripts/start-challenge-a.ps1`。需要 JDK 17+ 和 Maven，启动后访问 **http://127.0.0.1:8001/challenge-a**。

卖家初始账号 `seller` / `seller12345`；客户自行注册。首次先创建一级及二级分类，再发布商品。默认使用 `data/challenge-a.db`，重启保留数据。

库存规则按待教师确认的假设实现：提交意向不占库存，卖家开始交易时预留数量，成交扣减库存，失败或取消释放预留，剩余库存仍可购买。详细范围、接口及其他待确认事项见 [挑战 A 实现说明](挑战A-实现说明.md)。代码交付不代表教师验收通过。

## 基线版启动

第二次阶段性评审材料已按教师新版模板整理：[固定评审首页](https://github.com/LittleChenLiya/online-shopping-mvp/wiki) · [第2次阶段性评审报告](https://github.com/LittleChenLiya/online-shopping-mvp/wiki/第2次阶段性评审报告) · [可下载Markdown副本与模板核对](docs/review-02/)。

Windows启动器会把Java日志写到logs/server.log与server-error.log，确认服务就绪后自动打开浏览器，避免终端输出暂停影响网页。使用-NoBrowser可关闭自动打开。运行包提供“停止Java系统.bat”；源码可运行scripts/stop.ps1停止。

需要 **JDK 17+、Maven 3.6.3+**；首次构建需联网下载 Maven 依赖。

Windows 在仓库根目录双击 `启动系统.bat`，或运行：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/start.ps1
```

脚本先构建再启动。浏览器访问 **http://127.0.0.1:8000**，Ctrl+C 停止。首次账号 `seller`，初始密码 `seller12345`，可在“卖家账号”修改；重启不会覆盖已有密码或商品数据。

通用命令（Windows / Linux / macOS，在仓库根目录执行）：

```sh
mvn clean verify
java -Dfile.encoding=UTF-8 -jar backend-java/target/online-shopping.jar
```

运行 JAR 只需 Java；前端已打进 JAR，无需另启 Node/Python 服务。若 `mvn -version` 显示 Java 8，请将 `JAVA_HOME` 指向 JDK 17；Windows 脚本会优先选用 PATH 中可用的 Java 17，也支持 `SHOP_JAVA_HOME`。

Windows 自定义端口：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/start.ps1 -Port 8001
```

| 配置 | 默认值 | 说明 |
|---|---|---|
| SHOP_DB_PATH | data/shop.db | 相对运行目录；建议从仓库根目录启动，或指定绝对路径 |
| SHOP_INITIAL_PASSWORD | seller12345 | 仅首次建库设置，8～128 字符 |
| SHOP_HOST / SHOP_PORT | 127.0.0.1 / 8000 | 直接运行 JAR 的监听地址/端口；start.ps1 使用 -BindAddress / -Port |
| SHOP_MAVEN_REPO | Maven 默认本地仓库 | Windows 脚本可选，用于指定可写依赖缓存 |

旧 SQLite 表结构、整数分金额、PBKDF2-SHA256 密码格式和会话格式保持兼容。接入第一阶段正式数据库前先备份，通过 SHOP_DB_PATH 指定副本验证；不要同时启动两版服务操作同一数据库。

## 六人分工：按前端与后端接口协作

Java 工程集中在 `backend-java/`，原 01～06 目录保留成员说明和验收材料。分工是责任规划，不替代成员实际提交记录。

| 负责人 / GitHub | 方向 | 当前维护文件与接口 |
|---|---|---|
| 谢相逸 / LittleChenLiya | 前端 | 01_前端界面：index.html、style.css、app.js、api.js；页面与接口调用 |
| 余昕越 / ygccbpkn12345 | Java 后端：买家接口 | buyer/BuyerController.java、BuyerService.java；GET /api/product、POST /api/intents |
| 王暾 / wangtun773 | Java 后端：商品接口；组长 | product/ProductController.java、ProductService.java；GET/POST /api/products；接口协调与审查 |
| 黄扬轩 / aixuan1206 | Java 后端：交易接口 | trade/TradeController.java、TradeService.java；GET /api/trades、POST /api/trade |
| 曾大君 / Sisyphu-s | Java 后端：账号与系统集成 | account/、common/、web/、ShopApplication.java；认证、数据库、请求边界与构建 |
| 庄云月 / Ricee1129 | Java 系统测试与跨层验收 | backend-java/src/test/java/、06_系统测试；接口、并发、数据兼容及浏览器验收 |

表中 Java 路径相对 `backend-java/src/main/java/cn/course/shopping/`。组号第十二组，组长王暾，仓库由谢相逸持有。

协作流程：共同确认 [接口契约](docs/java-migration/API契约.md) → 后端按接口实现 → 前端通过 api.js 调用 → 庄云月执行跨层回归并记录缺陷 → 组长核对需求和证据。接口变更时同步改契约、前端与测试。

## 需求与验收

| 编号 | 功能 | 关键验收条件 |
|---|---|---|
| F01 | 公开商品浏览 | 仅公开 active/frozen 商品；无商品返回 null；不泄露意向和买家信息 |
| F02 | 提交购买意向 | 仅 active 接受；电话规范化后同商品唯一；意向不自动冻结或成交 |
| F03 | 卖家登录退出 | 固定单一卖家；受保护接口未登录返回401；退出使当前会话失效 |
| F04 | 发布商品 | 在售/冻结合计最多一件，并发请求也不得突破 |
| F05 | 商品历史 | 新到旧保留 active/frozen/sold；已售商品保留成交时间 |
| F06 | 查看意向 | 卖家可查看姓名、电话、备注、状态；买家不能查看他人信息 |
| F07 | 选择并冻结 | active + 本商品 pending 意向 → frozen + selected；记录事件 |
| F08 | 交易成功 | frozen → sold；选中意向 completed，其余 closed，允许发布下一件 |
| F09 | 交易失败 | frozen → active；清空选择，原意向恢复 pending，保留过程记录 |
| F10 | 修改密码 | 校验原密码，新密码8～128字符且不同；更新哈希并清除所有会话 |

金额使用 BigDecimal 精确转整数分。图片必填 PNG/JPEG/WebP，最大2MB，校验 Data URL、Base64 和文件头；此校验不等于完整图片解码。名称1～80字、描述1～2000字、姓名1～40字、备注最多300字；字符数按 Unicode 码点计算。电话原输入6～30字符，去空格/括号/横线后为可选单个前导加号与6～20位数字。请求体最多3MB，编号必须为 JSON 正整数，禁止布尔值、浮点数或字符串代替。

SQLite 的 BEGIN IMMEDIATE 与未售商品唯一索引保护并发；商品、意向、事件在同一写事务更新。SQL使用绑定参数。密码随机盐 PBKDF2-SHA256；服务端仅保存会话令牌 SHA-256，Cookie 为 HttpOnly、SameSite=Strict、8小时有效。默认仅本机 HTTP 演示。

## 接口

响应为 JSON；成功200，失败 `{ "error": "原因" }`。POST 使用 Content-Type: application/json、X-Requested-With: ShopApp，浏览器Cookie同源携带。价格输入元字符串，price_cents输出整数分。

| 方法与路径 | 参数 / 响应 | 登录 |
|---|---|---|
| GET /api/product | product：对象或null；白名单公开商品字段 | 否 |
| POST /api/intents | product_id、buyer_name、contact、note；返回id/message | 否 |
| GET /api/products | products数组，全部商品历史 | 是 |
| POST /api/products | name、description、price、image；返回id/message | 是 |
| GET /api/trades | product、intents、events | 是 |
| POST /api/trade | product_id、action（freeze/success/failure）；freeze需intent_id | 是 |
| GET /api/account | logged_in、username | 否 |
| POST /api/login | username、password；设置Cookie | 否 |
| POST /api/logout | 空对象；清除当前会话与Cookie | 否 |
| POST /api/password | old_password、new_password；清除全部会话 | 是 |

错误码：400参数/JSON错误、401认证失败、403跨站或缺安全标识、404不存在、409业务冲突、413请求过大/空、415非JSON。详见 [接口契约](docs/java-migration/API契约.md)。

## 验证与构建

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/test.ps1
```

或直接 `mvn clean verify`；JUnit/Surefire原始结果在 backend-java/target/surefire-reports/。Windows脚本同时生成06_系统测试/results-java的真实报告、XML和源码指纹。测试通过随机端口真实HTTP和独立临时SQLite执行，不操作正式数据库。

测试覆盖完整交易、权限与改密、输入边界、并发发布/意向/冻结/冲突交易、拒绝操作不改变数据、静态路径限制及旧密码兼容。历史Python报告随第一阶段归档，不作为Java测试结果。

当前共 **30 条用例 / 4 个测试类**，最近一次全量执行 `Tests run: 30, Failures: 0, Errors: 0, Skipped: 0`，总耗时 10.66 s。逐条清单见 [03-case-list-30.md](docs/review-05/evidence/tests/03-case-list-30.md)，结果截图与日志见下方[验收证据索引](#验收证据索引)。

Docker构建与运行：

```sh
docker build -t online-shopping-java:0.2.0 .
docker run --rm -p 127.0.0.1:8000:8000 -v shop-data:/data online-shopping-java:0.2.0
```

CI已改为Java构建与测试；本地结果与未执行的Docker/CI分开记录，详见 [迁移说明](docs/java-migration/迁移说明.md)。

---

## 验收证据索引

以下截图、日志与结果文件全部来自真实运行，可直接点开核对。接口类证据跑在随机端口启动的真实 HTTP 服务与临时 SQLite 上；浏览器类证据由 Edge 自动化采集；测试数字取自 surefire XML 原始报告，未手工填写。

### 1. 系统测试：30 例全绿

<img src="docs/review-05/evidence/tests/01-junit-30-passed.png" width="720" alt="JUnit 30 例全部通过">

<img src="docs/review-05/evidence/tests/02-coverage-matrix-30.png" width="720" alt="30 例覆盖矩阵">

| 证据 | 结论 | 文件 |
|---|---|---|
| JUnit 全量执行 | 30 / 30 通过，失败 0、错误 0、跳过 0；`BUILD SUCCESS`，10.66 s | [01-junit-30-passed.png](docs/review-05/evidence/tests/01-junit-30-passed.png) |
| 覆盖矩阵 | 30 条按风险面归为 8 类，21–30 为本轮新增 | [02-coverage-matrix-30.png](docs/review-05/evidence/tests/02-coverage-matrix-30.png) |
| 用例清单 | 30 条方法名、验证点、实测耗时、复现命令 | [03-case-list-30.md](docs/review-05/evidence/tests/03-case-list-30.md) |
| 控制台日志 | 完整构建与执行输出，含 `Tests run: 30` 与 `BUILD SUCCESS` | [01-junit-30-console.log](docs/review-05/evidence/logs/01-junit-30-console.log) |
| 结构化结果 | 每条用例的类名、耗时、状态 | [05-junit-result.json](docs/review-05/evidence/tests/05-junit-result.json) |
| 可视化结果页 | 浏览器可直接打开的单页报告 | [06-junit-result.html](docs/review-05/evidence/tests/06-junit-result.html) |
| 原始 XML | 4 个 `TEST-*.xml` + JSON + 控制台日志 | [06_系统测试/results-java/surefire-30/](06_系统测试/results-java/surefire-30/) |

### 2. 跨接口验收：认证 → 发布 → 意向 → 冻结 → 成交 → 回读 → 拒绝路径

<img src="docs/review-05/evidence/api/01-chain-p1.png" width="720" alt="跨接口验收 P1">

| 证据 | 结论 | 文件 |
|---|---|---|
| 链路执行记录 | 15 步请求，15 步命中预期，总耗时 445.3 ms | [cross-api-run.json](docs/review-05/evidence/api/cross-api-run.json) |
| 请求/返回截图 P1–P4 | 每步的方法、请求头、请求体、状态码、响应体 | [P1](docs/review-05/evidence/api/01-chain-p1.png) · [P2](docs/review-05/evidence/api/02-chain-p2.png) · [P3](docs/review-05/evidence/api/03-chain-p3.png) · [P4](docs/review-05/evidence/api/04-chain-p4.png) |
| 构建与运行日志 | Maven 全量构建输出、JAR 启动记录 | [maven-results.txt](docs/review-05/evidence/maven-results.txt) |
| 产物指纹 | 被测 JAR 的 SHA-256 | [JAR-SHA256.txt](docs/review-05/evidence/JAR-SHA256.txt) |

### 3. 前端操作：卖家发布 → 买家意向 → 冻结 → 成交

| 步骤 | 页面 | 截图 |
|---|---|---|
| 1 | 卖家登录 | [01-seller-login.png](docs/review-05/evidence/frontend/01-seller-login.png) |
| 2 | 发布表单与图片预览 | [02-publish-form.png](docs/review-05/evidence/frontend/02-publish-form.png) |
| 3 | 发布成功与历史记录 | [03-published-history.png](docs/review-05/evidence/frontend/03-published-history.png) |
| 4 | 商品页（在售） | [04-product-active.png](docs/review-05/evidence/frontend/04-product-active.png) |
| 5 | 意向表单已填写 | [05-intent-filled.png](docs/review-05/evidence/frontend/05-intent-filled.png) |
| 6 | 意向提交成功 | [06-intent-submitted.png](docs/review-05/evidence/frontend/06-intent-submitted.png) |
| 7 | 交易管理·意向列表 | [07-trade-intents.png](docs/review-05/evidence/frontend/07-trade-intents.png) |
| 8 | 冻结后·交易中 | [08-frozen.png](docs/review-05/evidence/frontend/08-frozen.png) |
| 9 | 交易过程记录 | [09-trade-events.png](docs/review-05/evidence/frontend/09-trade-events.png) |

### 4. 挑战 A / B / C 验收

**挑战 A · 多商品与库存**

| 页面 | 现象 | 截图 |
|---|---|---|
| 两级分类 | 一级 Workshop → 二级 Ceramics，可新增 | [01-categories.png](docs/personal-results/challenge-a-images/01-categories.png) |
| 商品与库存 | 库存 8/预留 0/可购 8、5/0/5 分别显示 | [02-products-stock.png](docs/personal-results/challenge-a-images/02-products-stock.png) |
| 发布预览 | 富媒体描述按格式渲染 | [03-publish-preview.png](docs/personal-results/challenge-a-images/03-publish-preview.png) |
| 商品详情 | 库存 5、预留 0、可购 5，多图切换 | [04-detail.png](docs/personal-results/challenge-a-images/04-detail.png) |

结果摘要：[challenge-a-results.txt](docs/review-05/evidence/challenge-a-results.txt)

**挑战 B · 购物车与订单流转**

<img src="docs/review-05/evidence/challenge-b/01-cart-checkout.png" width="720" alt="购物车：缺货项保留、有货项下单">

| 页面 | 现象 | 截图 |
|---|---|---|
| 购物车结算 | 缺货项（可用 5、填写 6）留在购物车，有货项合并成一笔订单 #8，总额 ¥19.90 | [01-cart-checkout.png](docs/review-05/evidence/challenge-b/01-cart-checkout.png) |
| 我的订单 | 订单 #1 成交完成 ¥59.70（2×19.90+19.90），其余取消单保留记录 | [02-order-items.png](docs/review-05/evidence/challenge-b/02-order-items.png) |
| 卖家订单管理 | 订单 #8 待卖家确认，可确认或取消，历史单状态齐全 | [03-seller-orders.png](docs/review-05/evidence/challenge-b/03-seller-orders.png) |

结果摘要：[challenge-b-results.txt](docs/review-05/evidence/challenge-b-results.txt)

**挑战 C · 地址、配送、演示支付与售后**

<img src="docs/review-05/evidence/challenge-c/01-addresses.png" width="720" alt="收货地址：默认 Dorm 1，可切换 Dorm 2">

| 页面 | 现象 | 截图 |
|---|---|---|
| 收货地址 | 默认地址 Dorm 1，第二条 Dorm 2 可「设为默认」，仅本人可见 | [01-addresses.png](docs/review-05/evidence/challenge-c/01-addresses.png) |
| 我的配送订单 | 订单 #1 支付 ¥59.70、物流 SF-DEMO-001 已签收，可提交售后申请 | [02-delivery-order.png](docs/review-05/evidence/challenge-c/02-delivery-order.png) |
| 卖家售后处理 | Cosmetic issue 退款 ¥19.90（不退货）、Handle issue 退款 ¥39.80（已收货） | [03-seller-service.png](docs/review-05/evidence/challenge-c/03-seller-service.png) |

结果摘要：[challenge-c-results.txt](docs/review-05/evidence/challenge-c-results.txt) · 自动化验收日志：[03-challenge-c-run.log](docs/review-05/evidence/logs/03-challenge-c-run.log) · 构建日志：[02-challenge-c-build.log](docs/review-05/evidence/logs/02-challenge-c-build.log)

### 5. 挑战 C 逐项复核：C01–C03 共 24 项断言

<img src="docs/review-05/evidence/tests/08-c01-c03-review.png" width="720" alt="C01-C03 复核结果 24/24">

| 领域 | 条数 | 覆盖点 |
|---|---|---|
| C01 收货地址列表 | 5 | 未登录 401、新建后默认仍为第一条、跨账号改默认 404、切换默认后顺序、只返回本人地址 |
| C02 待支付记录 | 11 | 他人地址结算 404、明细条数、地址快照锁定、初始 unpaid、总额 5970 分、同 key 幂等、换地址 409、改默认不影响快照、B/C 订单隔离、下单即预留 |
| C03 演示回执 | 8 | 未支付禁止确认 409、他人代付 404、不支持方式 400、回执金额一致、`payment_status=paid`、重复支付同 `payment_ref`、换方式 409、支付后可推进到 ready |

- 结果截图：[08-c01-c03-review.png](docs/review-05/evidence/tests/08-c01-c03-review.png)
- 结构化明细：[04-c01-c03-review.json](docs/review-05/evidence/tests/04-c01-c03-review.json) · 纯文本：[04-c01-c03-review.txt](docs/review-05/evidence/tests/04-c01-c03-review.txt)
- 取证脚本（可直接重跑）：[07-c01-c03-probe.mjs](docs/review-05/evidence/tests/07-c01-c03-probe.mjs)

### 6. 基线版浏览器回归

| 场景 | 说明 | 截图 |
|---|---|---|
| 桌面·发布完成 | 商品已发布并出现在历史记录 | [01-published-desktop.png](docs/java-migration/browser-results/01-published-desktop.png) |
| 桌面·冻结中 | 选中意向进入交易中 | [02-frozen-desktop.png](docs/java-migration/browser-results/02-frozen-desktop.png) |
| 窄屏·移动布局 | 手机宽度下布局不溢出 | [03-mobile.png](docs/java-migration/browser-results/03-mobile.png) |

---

## 成果物目录

| 目录 | 内容 | 维护人 |
|---|---|---|
| `backend-java/src/main/java/` | 后端源码（基线 + 挑战 A/B/C） | 余昕越 / 王暾 / 黄扬轩 / 曾大君 |
| `backend-java/src/test/java/` | JUnit 30 例（4 个测试类） | 庄云月 |
| `01_前端界面/` | index.html、challenge-a/b/c.html 及脚本 | 谢相逸 |
| `06_系统测试/results-java/` | 30 例报告、截图、`surefire-30/` 原始 XML；`_archive-20261125/` 为上一阶段归档 | 庄云月 |
| `docs/review-05/evidence/` | 本轮全部验收证据：截图、日志、结果摘要 | 庄云月 |
| `docs/review-05/evidence/tests/` | 系统测试证据（截图、清单、日志、复核 JSON） | 庄云月 |
| `docs/review-05/evidence/api/` | 跨接口验收 P1–P4 截图与 15 步执行记录 | 庄云月 |
| `docs/review-05/evidence/frontend/` | 9 步前端操作截图 | 庄云月 |
| `docs/review-05/evidence/logs/` | JUnit 控制台、挑战 C 构建与验收日志 | 庄云月 |
| `docs/java-migration/` | 接口契约、迁移说明、基线浏览器回归 | 曾大君 / 庄云月 |
| `docs/personal-results/` | 挑战 A 功能截图 | 谢相逸 |
| `legacy/python-stage1/` | 第一阶段 Python 实现归档，不参与 Java 构建 | — |

约定：`logs/`、`data/`、`*/target/` 已在 `.gitignore` 中排除，因此所有需要长期留存的证据一律复制进 `docs/review-05/evidence/` 再引用，避免 README 链接失效。

## 顺序演示

空首页 → 卖家登录并发布带图片商品 → 买家填写意向 → 卖家选择并冻结 → 失败恢复 → 再次冻结并成交 → 查看历史并发布下一件 → 修改密码后重新登录。

图片预览、取消确认、快速切页、窄屏布局与完整流程需浏览器验收。结果详见docs/java-migration/；自动接口测试不能代替课堂演示录屏。

可选浏览器回归需要Node 22+及Edge（Windows默认）或Playwright Chromium：运行 `npm ci`、`npm run test:browser`。非Windows先执行 `npx playwright install chromium`。脚本会自动启动已构建JAR，使用隔离数据库，生成截图与JSON结果。运行购物系统本身不需要Node。

原始PPT、演示视频和Word需求保留；[历史汇报](docs/presentation-2026-10-15/) · [第一阶段归档](legacy/README.md) · [Wiki](https://github.com/LittleChenLiya/online-shopping-mvp/wiki)。
