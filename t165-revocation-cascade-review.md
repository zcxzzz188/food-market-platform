# T165 第 2 步：撤权级联补修对抗性审查

日期：2026-12-11（Asia/Shanghai）。任务编号：**T165**。

**审查结论：不通过。原 R-01～R-04 的六个反例均已转绿，但仍有两项阻断缺陷（1 项 P1、1 项 P2）；包 4 不应关闭。**

性质：**GPT 审查（非独立审查，Gemini 独立审查待额度恢复）**。

实际执行模型、实际生效推理档位：**执行端未提供，无法核验**。派发要求执行 max、审查 max，不作为运行端证明。

## 一、提示词要求的

### 1. 结果摘要与审查边界

本次补修为正式报名通知解析治理范围，在创建及邮件结果写回前重判责任，并调整取消历史摘要和成功幂等重放顺序。原报名通知的责任交接、迟到创建、取消历史、停用后的成功重放均通过本次实跑。

但共享通知入口新增的来源解析不支持现有摊位、入场提醒及整改催办来源，正常业务返回成功却没有通知；邮件重试入口仍持有事务和通知锁执行 SMTP，阻塞撤权。因此不认可原执行报告中整包关闭及邮件锁边界全部通过的结论。原报告和原日志保留，本报告及末尾追加节记录本次后续审查结果。

审查起始 **18:51:07 +08:00**，HEAD 为 `d686f392ee5829e1a4e1a5f3629b829fdeff31c5`。输入见 [t165-review-input.json](backend/target/t165-review-input.json)。结束核对 **384/384 个 backend/src 文件未变**，T163 两份报告、T165 执行报告、正式 docs/01/02 和 pom 均未变。

测试沿用既有 `it` profile、随机端口真实 Java HTTP、`127.0.0.1:13306/food_market_platform_test`、Redis DB 1 和测试 bucket。启动及清表前由 `IsolatedTestDatabaseGuard` 校验库名；探针逐场景另核对精确库名。开发库只用 MySQL CLI 显式只读事务取证，未由 Spring/Flyway 接入。未修改业务代码、正式测试、配置或规则。

### 2. 必须修复的发现

#### T165-REV-01 / P1 / OWNED_DEFECT：来源解析使四类正式现场通知无法创建

**触发与错误结果。** 真实 HTTP 分配摊位、调整摊位、发送入场提醒、发送整改催办均完成业务操作，但对应通知数为 0。入场提醒甚至返回 `sentCount=1`，商户收件箱没有新增该提醒。

**代码证据。** [NotificationMapper.xml:6](backend/src/main/resources/mapper/notice/NotificationMapper.xml#L6) 的 `sourceReference` 对 `ONSITE:` 总取第二段，对 `HOST:ONSITE:` 总取第三段；实际生产来源还包含动作段：

| 正式生产来源 | 当前解析结果 | 本次实际通知数 |
|---|---|---|
| `ONSITE:BOOTH:{onsiteRef}:v{version}` | `BOOTH` | 0，预期 1 |
| `ONSITE:BOOTH_ADJUST:{onsiteRef}:v{version}` | `BOOTH_ADJUST` | 0，预期 1 |
| `ONSITE:ENTRY:{onsiteRef}:{token}` | `ENTRY`；其 `PRE_EVENT_ENTRY_REMINDER` 类型也未进入现场来源 JOIN | 0，预期 1 |
| `ONSITE:DUE:{rectificationRef}:{token}` | `DUE` | 0，预期 1 |

生产方分别位于 [OnsiteServiceImpl.java:200](backend/src/main/java/com/zcx/service/onsite/impl/OnsiteServiceImpl.java#L200)、[调整入口:257](backend/src/main/java/com/zcx/service/onsite/impl/OnsiteServiceImpl.java#L257)、[入场提醒:506](backend/src/main/java/com/zcx/service/onsite/impl/OnsiteServiceImpl.java#L506)、[整改催办:545](backend/src/main/java/com/zcx/service/onsite/impl/OnsiteServiceImpl.java#L545)。解析不到组织后，[NotificationDeliveryService.java:106](backend/src/main/java/com/zcx/service/notice/impl/NotificationDeliveryService.java#L106) 按已知活动来源拒绝写入；提交后调度捕获异常并记录失败，已提交的主业务仍返回成功。

**实测证据。** [t165-review-probes.log](backend/target/t165-review-probes.log) L75、L79：

- 摊位分配已提交；随后真实调整 HTTP 200，分配、调整通知分别 **0/0**。调整请求 ID：`req_0c7681d8127118ef39f418ed7ea32be2`。
- 真实入场提醒 HTTP 200，`sentCount=1 / skippedCount=0`、目标为该现场对象，实际通知 **0**。请求 ID：`req_4a2ef653f0985fdfc16e72083c077f3b`。
- 真实整改催办 HTTP 200，实际催办通知 **0**。请求 ID：`req_69ad52966e9c978d7fbec1a83563a0a9`。同一场景的普通 `ONSITE:{rectificationRef}:TODO:{version}` 整改通知为 **1**，说明不是通知环境整体不可用。

上述来源均由现有生产服务生成，没有手工伪造通知或 SQL 注入通知结果。原回归日志中也已有多条 `提交后通知创建失败，sourceEventKey=ONSITE:BOOTH:...` 警告，但既有断言未要求这些通知实际存在。

**影响。** 共享入口回归会系统性丢失商户的摊位、入场和催办通知，违反共享入口回归无损要求。best-effort 的失败隔离保住了主业务，不代表这种确定性的解析错误可以验收通过。

**最小补修方向。** 按全部现有生产来源的完整格式解析真实现场/整改引用，补齐正式类型的 JOIN 范围；创建、结果写回及撤权选取继续共用治理投影。保留解析失败拒绝及租户校验，保留商户原收件范围，不能通过删除保护或把空范围当平台事项解决。增加上述四类正式 HTTP 流程的通知落库和收件断言。

#### T165-REV-02 / P2 / OWNED_DEFECT：邮件重试仍在持锁事务中等待 SMTP，撤权被阻塞

**触发与错误结果。** 工作人员对正式产生的 PENDING 报名通知调用邮件重试。SMTP 尚未返回时，管理员撤该成员在 MySQL 的 `notification` 行锁上等待；邮件放行后两笔请求才完成。

**代码证据。** [NoticeServiceImpl.java:195](backend/src/main/java/com/zcx/service/notice/impl/NoticeServiceImpl.java#L195) 的 `retryEmail` 仍为 `@Transactional`，L199 以 `FOR UPDATE` 取通知，L206 在事务内调用 `attemptEmail`，随后才调用 MANDATORY 的渠道记录方法。新建通知入口的 NOT_SUPPORTED 及前后短事务没有覆盖这条正式重试入口。

**确定性交错。** 探针先通过真实参加决定产生 PENDING 通知，再暂停该通知的真实 `EmailChannelClient.send` 方法；只延迟方法，放行后仍调用原实现。此时发起正式撤成员 HTTP，通过 `performance_schema.data_lock_waits` 确认数据库确实等待 `notification` 锁，然后放行邮件并等待两笔请求完成。

原始证据 [t165-review-probes.log](backend/target/t165-review-probes.log) L81：

```text
smtpInTransaction=true
realMysqlNotificationWait=true
revocationBlockedWhileSmtpHeld=true
retryHttp=200
revokeHttp=200
```

重试请求 ID：`req_cccda4189931da0ad1e71d46c685f2e1`；撤权请求 ID：`req_11c0762d95ae31bfbe10faf0f3b9a371`。

**影响与归属。** 网络等待直接延长撤权提交时间；撤权此时还持有固定角色协调锁，会阻塞其它依赖该锁的权限和通知写入。重试入口沿用了既有长事务，本轮将渠道记录移到新服务后仍保留该行为，属于本次邮件锁边界要求未补齐的残留缺口。本次没有复现新的死锁，也未观察到撤权成功提交后旧 owner 再次写回，不能扩大成这两种结论。

**最小补修方向。** 对邮件重试也完成网络调用与数据库持锁阶段的分离；实际发送前保留当前调用人的跟进权限校验，结果写回遵守与撤权一致的协调锁、父行、账号、通知顺序，重新读取责任和版本，保留已发生的读取、确认、跟进及责任交接事实。不能把 SMTP 放回业务主事务或靠延迟撤权、历史补扫解决。

### 3. 原四项补修与现有机制核对

| 原缺陷 / 要求 | 本次审查实测结论 |
|---|---|
| T163-R-01：正式报名通知交接 | 原三个反例通过：成员及单场审单授权撤销均转本组织管理员；商户决定通知的组织/市集收件字段仍为空，原收件人及 PENDING 保留；管理员跟进可见，跨组织接管拒绝。共享入口仍受 T165-REV-01 阻断。 |
| T163-R-02：迟到通知与 PENDING 前重判 | 原迟到创建反例、创建先行/撤权先行、首次 SMTP 暂停期间撤单场授权完成并在 PENDING 前重判均通过。共享邮件锁边界仍受重试路径 T165-REV-02 阻断。 |
| T163-R-03：取消历史摘要 | PASS。合法发布后取消，列表/详情保留最小摘要，`venueSummary=null`；取消商户/摊位不公开；未公开及已撤回对象不恢复。 |
| T163-R-04：停用后的成功重放 | PASS。撤授权后停用目标，同键仍 200、审计不重复；异体同键 409，新键对停用目标 404；调用人正式撤角色后原请求仍 401。 |
| 通知双向互斥 | 原新增 2 次 `business_role` 真实 MySQL 等待复跑通过。原撤权套件另 22 次等待通过，按套件分组，未重复计算辅助标签。 |
| 共享合法责任与隔离 | 已有补修用例中的其它组织/场次、商户收件、合法商户/平台管理员/平台认证责任保持通过；这些用例没有覆盖上述四种正式现场来源和邮件重试锁边界。 |
| 事务、会话及 DEC | 既有必要审计失败回滚、通知故障不回滚主业务、旧会话拒绝及并发撤权回归通过。未发现本轮新增自动停报名、撤公开、撤参加决定、释放摊位或停业；DEC-2C-04/05 未改。 |

### 4. 本次实际测试与证据

重新执行了验收回归，没有把执行方摘要当作本次测试结果。所有 XML 按本次命令起始时间检查新鲜度并按套件名分组；逐项结果、失败消息、请求 ID 和文件哈希见 [t165-review-evidence.json](backend/target/t165-review-evidence.json)。

| 验证集 | 本次结果 |
|---|---|
| 安全 / 单元 / 契约，47 套 | **149/149**，0 失败、0 错误、0 跳过 |
| 原撤权专项 `RevocationCascadeMySqlIT#cascade*` | **17/17** |
| 补修专项 `RevocationNotificationMySqlIT#review*` | **11/11**；原六反例为其子集，**6/6**，不重复累加 |
| Slice0 FullStack | **4/4** |
| Slice2 Runtime | **20 通过、1 可选外部 AI 跳过**，0 失败、0 错误 |
| Slice3 / Slice4 / Slice5 Runtime | **14/14、16/16、11/11** |
| 原验收 IT 合计 | **94 项：93 通过、0 失败、0 错误、1 跳过**，即 17 原专项 + 11 补修专项 + 65 其它必测通过 |
| 新增审查探针 `T165ReviewMySqlIT#audit*` | **3 项：3 失败、0 错误、0 跳过**；两项正式来源反例对应 T165-REV-01，一项重试交错对应 T165-REV-02 |

回归 **18:57:41 BUILD SUCCESS**，见 [t165-review-regression-resumed.log](backend/target/t165-review-regression-resumed.log)。新增探针 **18:58:49 BUILD FAILURE**，见 [t165-review-probes.log](backend/target/t165-review-probes.log)，L82/L222 为 3 项失败统计，L227 为 BUILD FAILURE。失败均到达所审查业务断言；没有异常装配、认证前置或环境错误。

实际命令（PowerShell，既有环境入口只载入进程环境，不打印凭据）：

```powershell
. ./backend/target/t160-test-env.ps1
$env:T109_REAL_AI='false'
mvn -o -B -ntp -f backend/pom.xml -Pit '-Dit.test=RevocationCascadeMySqlIT#cascade*,RevocationNotificationMySqlIT#review*,Slice0FullStackMySqlIT,Slice2RuntimeMySqlIT,Slice3RuntimeMySqlIT,Slice4RuntimeMySqlIT,Slice5RuntimeMySqlIT' verify

# 使用已有 Failsafe XML 的 java.class.path 编译 target 内探针
javac -proc:none -encoding UTF-8 -cp <已有测试类路径> -d backend/target/test-classes backend/target/T165ReviewMySqlIT.java
mvn -o -B -ntp -f backend/pom.xml -Pit '-Dit.test=T165ReviewMySqlIT#audit*' failsafe:integration-test failsafe:verify
```

外部 AI 跳过项为 `livePythonAiRetainsCandidatesAndAllowsIndependentDualCertificationAndCorrection`，不计通过。新增 SMTP 暂停仅验证事务/锁边界，不冒充外部真实邮件服务商验收；重试反例的那次实际行锁等待属于缺陷证据。

首次 Maven 因工作区外现有 `.m2/repository/.locks` 写权限受阻，未进入测试，保留于 [t165-review-regression.log](backend/target/t165-review-regression.log)。随后经执行端权限机制运行同一回归和探针，无自动审批拒绝遗留。探针编译一次通过。T163 原六项失败日志、原探针及原审查输入的哈希与既存证据一致，未改写；本次三项失败也保留。

### 5. 开发库只读与历史零变化

证据：[前态](backend/target/t165-review-dev-before.json)、[后态](backend/target/t165-review-dev-after.json)、[元数据](backend/target/t165-review-dev-metadata.json)。

- 本次取证窗口：**18:51:12.0968085 → 18:59:16.5071177 +08:00**。前态在本次实跑前采集，没有事后重建。
- MySQL CLI 显式 READ ONLY 一致性事务，实际 `@@transaction_read_only=1`、MySQL 8.4.11。开发库 **53 张业务表、653 列，逐表行数及全字段逐行摘要 53/53 一致**。
- 总 SHA-256 前后均为 **C67467873F9FF5D4B3A5AE87FB355F890A1EF45499094BB0A4459FEF206A541B**。算法沿用已有 SQL 行哈希，不替换原前态算法。
- 含 Flyway 为 **V29、54 表、663 列**，无 session_version。原摘要脚本字符串 MAX(version)=9 的记录保留；数值 MAX 核实为 29。
- 无有效角色且持未撤销、未过期 Refresh 的账号仍为 **0**。失效组织相关市集仍为 **20**：10 条 CREATED_NOT_OPEN/OPEN/UNPUBLISHED、10 条 STARTED/STOPPED/UNPUBLISHED。只登记。
- 5 行 `WITHDRAWN / POST_EVENT / MANUAL_CONFIRMATION / merchant_confirmed=1 / version=7` 异常引用及全部字段摘要不变：

```text
pub_0046c68d99763d2f5f69a3a6e7c2fc45
pub_138e8e3aeba520e43f508e17b3124ae8
pub_167d97bb3487071fabde172a29b17d54
pub_38bf6d46edd62dd91af7a5b5e13ba0a3
pub_96bc14bf7fff6054bc60ba62b7181102
```

没有历史修复 UPDATE 或补跑历史级联。摘要证明窗口前后业务数据无可观察变化，不排除第三方修改后又完全还原的瞬时变化。

### 6. 改动归属、留档及逐项验收

当前源码与 T165 执行结束哈希清单 **完全一致**。对其执行前 `t165-input.json` 的范围复核为 **7 个既有文件修改、3 个新增、0 删除，共 10 文件（8 生产、2 测试）**，与执行报告一致。审查本身未修改这 384 个文件。初始清单仅覆盖 backend/src 及列出的保护文件，没有完整旧源码，不能由哈希生成逐行前后 diff，也不把它扩大为全工作区增量证明。

`remediation-log.md` 末尾纯追加 **T165 第 2 步审查**，保留既有 T165 执行/关闭记录及全部旧内容。旧前缀字节长度和 SHA-256 按审查输入核验，追加验签见 [t165-review-append-verification.json](backend/target/t165-review-append-verification.json)。

| 验收项 | 本次结论 |
|---|---|
| 原 R-01～R-04 及六反例转绿 | **PASS（原六反例范围）**，6/6 |
| 通知创建与撤权双向交错 | **PASS**，两个原新增真实等待交错复跑通过 |
| 商户收件、跨组织/场次隔离、调用人失权后重放拒绝 | **PASS（已测范围）** |
| 共享通知入口回归无损 | **FAIL**，四类正式现场通知丢失，T165-REV-01 |
| 邮件网络调用不持业务锁 | 首次发送 **PASS**；重试 **FAIL**，T165-REV-02 |
| 安全及原相关 IT | 149 安全 + 17 原专项 + 11 补修专项 + 65 其它必测均通过；新增审查 3 项失败，不能整体判回归无损 |
| 历史零变动、异常行不动 | **PASS**，本次窗口 53/53 表摘要一致 |
| DEC 边界、无无关业务修改 | **PASS（本次核查范围）**；正式规则、配置、迁移及业务源码未被本次审查修改 |
| MD 与日志纯追加 | **完成**，旧前缀验证及报告哈希留档 |
| 明确审查结论与包 4 关闭 | **不通过，不关闭**；先补修 T165-REV-01、T165-REV-02，再复测受影响流程 |

## 二、agent 自己加的

没有新增产品功能或修复业务代码。为完成共享入口和邮件锁边界的对抗性验收，在既有 `backend/target` 增加 [T165ReviewMySqlIT.java](backend/target/T165ReviewMySqlIT.java) 三项探针：正式摊位分配/调整及入场提醒、正式整改催办、邮件重试与成员撤销交错。它们复用现有测试工程、HTTP 夹具、数据库保护和真实通知原方法，不是另建测试工程或环境。

另外新增审查输入哈希、运行元数据、[证据采集器](backend/target/t165-review-collect.py)、开发库只读前后态及追加验签，均为本次取证产物。未创建备份、分支、沙箱、数据库或隔离环境；未部署候选服务、重启容器、引入依赖或执行 Git 写操作。

未重跑前端/live、全部其它 IT、外部真实 AI、外部邮件服务商或生产容量。结论限于所追踪调用链和实际交错，不声称完成全系统任意交错或负载证明。**最终审查结论：先修复两项阻断缺陷，包 4 不关闭。**
