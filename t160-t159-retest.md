# T160：GPT 复测（非独立审查，Gemini 独立审查待额度恢复）

日期：2026-12-11（Asia/Shanghai）。任务：接续中断的 T160 第 1 步，对抗性复测 T159 包 3 的 SM-01 至 SM-08。

实际执行模型、实际生效推理档位：**执行端未提供，无法核验**；派发消息中的模型名称与 high 不作为运行端证明。

结论：**SM-01 至 SM-08 运行行为复测通过**，专项 8/8，47 次非法请求全部被拦截；后端安全测试最终 149/149，相关 IT 最终 27/27；T160 取证窗口内开发库业务摘要完全一致。**T159“仅改 8 个文件”的完整增量归属缺少执行前基线，标为 NOT_VERIFIED，不能宣告所有验收项无保留通过。** 本报告不是独立审查结论，包 3 仍待 Gemini 独立审查后才可关闭。

## 一、提示词要求的

### 1. 接手位置、方法和隔离边界

接手时根目录尚无本报告，remediation-log.md 尚无 T160 节。保留下列前序 T160 产物，未推倒重做：

- `backend/target/t160-safe-tests.log`：首轮安全测试失败记录。
- `backend/target/t160-safe-final.log`：12:44:03 的安全测试最终成功记录；47 份当前安全套件 XML 的时间为 12:43:30 至 12:44:02。
- `backend/target/t160-related-it-run.log`：27 项相关 IT 中两项样例哈希不符的失败记录。
- `backend/target/t160-adversarial.log`：专项探针初轮 SQL 列名错误记录。
- `backend/target/t160-adversarial-final.log`：修正列名后的中断日志，无最终完成汇总，不能算整组通过。
- `backend/target/T160AdversarialMySqlIT.java`、`t160-test-env.ps1`、`t160-readonly-db.ps1`、`t160-dev-before.json`：沿用已有探针、配置入口和前态取证。

专项探针在既有项目中编译到 target/test-classes，继承既有 it profile 和 IsolatedTestDatabaseGuard，以随机端口启动真实 Java HTTP 服务。写操作只指向 `127.0.0.1:13306/food_market_platform_test`；测试 Redis 为 DB 1，对象存储为 `food-market-platform-test`。每个场景额外断言 `SELECT DATABASE()='food_market_platform_test'`。未新建数据库、测试工程、分支、备份或沙箱，未部署候选后端。

非法状态的部分前置条件通过测试库定向 SQL 注入，以分别隔离生命周期、结项终态、签到状态与当前阶段的校验；被测操作均通过真实 `/api/v1` HTTP 入口执行。SM-02 的取消场景将测试结项行设为 END_CHECKING，避免被结项终态校验掩盖；正常完成/最小归档场景则保留 STARTED 生命周期以单独验证结项冻结。

### 2. SM-01 至 SM-08 实测证据

统一证据：[专项原始日志](backend/target/t160-adversarial-resumed.log)、[结构化逐请求证据](backend/target/t160-evidence-summary.json)、[探针源文件](backend/target/T160AdversarialMySqlIT.java)。日志 L 表示该文件的行号，每条记录包含请求路径、请求体、HTTP 状态、精确业务码、X-Request-Id、前后 SQL 快照及 equal=true。

| 编号 | 实际构造的非法迁移与次数 | 实际响应及证据 | 结论 |
|---|---|---|---|
| SM-01 | FACT_ENDED / TERMINATED / CANCELED 后改策略和重检；NORMAL_COMPLETED / MINIMAL_ARCHIVED 下以 STARTED 生命周期单独测改策略和重检；另测取消夹具，共 12 次。 | 均 HTTP 422 / **422035**。日志 L82–87、112–113、119–120、126–127。示例 `req_c7d2120b3f1596db8f46d0e8dc9edb8f`，策略 expectedVersion=0；现场重检 version=1 或 4，前后不变。 | PASS |
| SM-02 | MINIMAL_ARCHIVED / NORMAL_COMPLETED / CANCELED 各执行建整改、提交、复查、改期限、催办，3×5=15 次。 | 均 422 / **422035**。L107–111、114–118、121–125。示例建整改 `req_33e1acb6c90cd38a1747e0a27816f00c`；取消后复查 `req_540969f01e85af1329422f89a2f6d13b`。现场 version=4、整改 version=1，最新提交/复查引用和事实快照不变。 | PASS |
| SM-03 | WAITING_RECHECK 缺证据时再交空文件覆盖；补足证据后再次覆盖，共 2 次。 | 均 422 / **422037**。L103–104；`req_b68df06837a027d49b16ac1eb56e12d6`、`req_3f4440f24abc63d72f6bfade2018e96e`。整改分别保持 version=1、2，latest_submission_ref 不变。 | PASS |
| SM-04 | CREATED_NOT_OPEN / WAITING_TO_START 各测签到、巡查、处置 6 次；PAUSED_QUALIFICATION 下 MANUAL_MISSING / OFFLINE_PENDING 2 次；已签到释放摊位 1 次；无效资格下 PAUSE / CANNOT_CONTINUE 转 CONTINUE 2 次，共 11 次。 | 均 422 / **422035**。L89–97、99–100。未开市签到 `req_23cfe54530bd9545a2ed7aae750608f8`；已签到释放 `req_a7292487ab86dfa654cc8f8f767aa65e`，保持 version=3；清退后非法恢复 `req_1d8d6f86c559dd2f1b55addb54156d3f`，保持 version=6。 | PASS |
| SM-05 | 已 WITHDRAWN 重复撤回、ACTIVE 跨到活动后撤回、取消后撤回，共 3 次；另执行真实合法撤回检查确认标志。 | 非法均 422 / **422042**，L75–77。重复撤回 `req_2dd40d71486ed19e9f9cab0a5f934509`，保持 WITHDRAWN/version=4；跨期保持 version=6。合法路径 L74：PUBLISHED/confirmed=true/version=3 → WITHDRAWN/confirmed=false/version=4。 | PASS |
| SM-06 | 同阶段 PUBLISHED 再 propose，试图静默打回 PENDING，1 次。 | 422 / **422042**，L79，`req_9415b82dc404981b76a506b8d4938db3`；保持 ACTIVE/PUBLISHED/version=2。L80 另证实活动后新提案可成功，重置确认。 | PASS |
| SM-07 | 报名授权仍有效时，用 batchPublish 覆盖手工 PENDING，以及覆盖人工 WITHDRAWN，共 2 次。 | 均 422 / **422042**，L129–130，`req_0080dffec27dd61b2dbf9c8f0da7728d`、`req_6685dd6847bf27c8d882600dd418147b`；分别保持 MANUAL_CONFIRMATION/PENDING/version=1 和 WITHDRAWN/version=4，授权及历史计数不变。 | PASS |
| SM-08 | 已事实结束、API 投影为 ENDED_OFFLINE 的旧 ACTIVE 对象执行 merchantWithdraw，1 次。 | 422 / **422042**，L134，`req_39c33c4b2d0a855be0dfee633cf79d33`；L135 记录 API ENDED_OFFLINE 与存储 ACTIVE/PUBLISHED/version=1 的对应关系，存储行、授权及历史计数不变。另测当前阶段商户撤回 200。 | PASS |

合计 **47/47** 次预期拒绝，均核对 HTTP 422、精确业务码与请求前后快照相等。

快照边界：现场类核对现场行、整改单、策略、分配、巡查、现场事实、该市场审计行与待办行；公开类核对公开状态/版本/展示字段、授权关键字段、公开历史计数及市场审计计数。公开类未逐字段比较所有历史行，快照也未覆盖所有通知表，不能将此扩大解释为每条非法请求对测试库所有表均零写入。

SM-03 保留正式既有“缺必要证据时维持待复查”的语义：允许一次有效文件补交，补足后拒绝再覆盖；明确复查退回 CONTINUE_RECTIFICATION 后才允许下一轮提交。未为凑拒绝结果删除补证合法路径。

### 3. 合法路径与测试统计

| 验证集 | 结果 | 证据 |
|---|---|---|
| 后端安全/单元/契约 | **149/149**，0 失败、0 错误、0 跳过；沿用本任务前序最终实跑，不重复已经通过且输入未变的套件。 | `t160-safe-final.log`；重新读取 47 份匹配 `*Test` / `FoodMarketPlatformApplicationTests` 的 XML 求和，见 `t160-safe-xml-summary.json`，排除旧 IT XML。 |
| Slice4RuntimeMySqlIT | **16/16**，0 失败、0 错误、0 跳过。 | `t160-related-it-resumed.log`；对应 Failsafe XML。 |
| Slice5RuntimeMySqlIT | **11/11**，0 失败、0 错误、0 跳过。 | 同上；两套合计 **27/27**，12:57:59 BUILD SUCCESS。 |
| T160 专项探针 | **8/8**，0 失败、0 错误、0 跳过。 | `t160-adversarial-resumed.log`，12:59:43 BUILD SUCCESS；对应 Failsafe XML。47 是请求数，不额外计入 8 项测试数，也不混入 27 项。 |

27 项实际覆盖包括：整改初交缺证据→保留待复查→补证→继续整改→再提交→关闭；正常签到、迟到/离线确认；资格失效保留原事实、恢复资质并形成新 ALLOW 后继续经营；事实结束但未结项时继续合法整改；正常完成与最小归档；当前阶段公开、事实结束即时收缩及活动后重新确认。

三轴实测：`normalCompletionRequiresEndCheckAndPreservesThreeAxesAndHistory` 在正常完成后分别断言 `lifecycleStatus=FACT_ENDED`、`applicationStatus=STOPPED`、`publicStatus=UNPUBLISHED`；`onsiteEvidenceCannotBindBackToPlatformOrBeReadAcrossTenantsAndThreeAxesRemainSeparate` 通过。专项另证实正常开市签到 200、巡查 201，恢复资质及新 ALLOW 后 CONTINUE 200；合法管理员撤回清空确认；批量合法首发 publishedCount=1，重复合法请求 skippedCount=1 且 version=1；当前阶段商户撤回 200、确认清零。

本次接手实际补跑命令（PowerShell 7，先加载既有 `t160-test-env.ps1`，凭据仅在进程环境使用）：

```powershell
mvn -o -B -ntp -f backend/pom.xml -Pit '-Dit.test=Slice4RuntimeMySqlIT,Slice5RuntimeMySqlIT' failsafe:integration-test failsafe:verify
mvn -o -B -ntp -f backend/pom.xml -Pit '-Dit.test=T160AdversarialMySqlIT#sm*' failsafe:integration-test failsafe:verify
```

探针使用已有 Failsafe XML 中的 java.class.path，通过 `javac -encoding UTF-8 -cp <已有类路径> -d backend/target/test-classes backend/target/T160AdversarialMySqlIT.java` 编译。未修改 pom 或正式源码/测试目录。候选服务和相关 IT 已有编译产物时间不早于对应源文件，资源映射与当前输入一致；接手后 8 个范围文件哈希复核未变。

### 4. 失败与中断记录，不以最终成功抹去

1. 前序安全首轮 **149 项中 147 通过、1 失败、1 跳过**：`NoticeReachAndMailChannelTest.smtpClientDeliversToRealTcpServerAndDistinguishesSentFromReadOrConfirmed:106` 预期 true 实际 false；MinIO 路径未配置导致 `OrganizerCertificationMaterialPathTest` 跳过一项。后续补足已有对象存储环境后整组 149/149。SMTP 失败仍保留，不能凭最终通过宣称其从未失败，也未证明其波动根因已消除。
2. 前序相关 IT 首次命令因 PowerShell 参数解析形成 `.failIfNoSpecifiedTests=false` 非法生命周期，未运行测试，见 `t160-related-it.log`。随后实跑 27 项为 **25 通过、2 失败**；两项均在读取营业执照样例哈希处失败：要求 `f100670a...92392`，错误指向食品许可证 `d3359d80...dd6dc`。纠正样例路径后，本次接手整组复跑才取得 27/27；未修改业务代码或断言。
3. 前序专项探针首轮 **8 项中 4 通过、4 错误**，原因为取证 SQL 写成不存在的 `todo_id`；已纠正为 `todo_item_id`，仅探针代码变动。前序修正后那次执行中断，没有成功汇总；本次完整复跑 8/8 才作为最终依据。
4. 接手首个 Maven 尝试被工作区外 `.m2/repository/.locks` 文件写权限阻止，未进入 IT，见 `t160-related-it-final.log`。随后通过执行端的权限升级机制运行同一既有依赖及测试库命令，成功日志为 `t160-related-it-resumed.log`。无自动审批拒绝遗留。辅助取证命令也曾有 PowerShell 管道语法解析失败，改正命令后执行，不涉及业务写入。

### 5. 开发库只读核对

证据：[起始摘要](backend/target/t160-dev-before.json)、[结束摘要](backend/target/t160-dev-after.json)、[元数据](backend/target/t160-dev-metadata.json)、[只读脚本](backend/target/t160-readonly-db.ps1)。

- 核对窗口：**12:37:34.3120696 → 13:00:12.7233757 +08:00**。前态来自中断前已保存的 T160 文件，未重建或冒充 T159 执行前数据。
- 开发库 `food_market_platform` 使用 MySQL CLI 显式 `SET SESSION TRANSACTION READ ONLY` 与只读一致性事务；实际 `@@transaction_read_only=1`，未由 Spring/Flyway 接入开发库。
- **53 张业务表、653 列**，逐表行数和全字段逐行 SHA-256 聚合 **53/53 相同**；含 Flyway 台账为 **54 表、663 列，V29**。
- 相同行的 SQL 表达为 `SHA2(CAST(JSON_ARRAY(全部列) AS CHAR),256)`；按行哈希排序后求每表摘要，再对排序后的表映射紧凑 JSON 求总 SHA-256。前后总摘要均为 **C67467873F9FF5D4B3A5AE87FB355F890A1EF45499094BB0A4459FEF206A541B**。
- 5 行历史异常仍均为 `WITHDRAWN / POST_EVENT / MANUAL_CONFIRMATION / merchant_confirmed=1 / version=7`，引用逐项相同；全表摘要也相同，未实施修复：

```text
pub_0046c68d99763d2f5f69a3a6e7c2fc45
pub_138e8e3aeba520e43f508e17b3124ae8
pub_167d97bb3487071fabde172a29b17d54
pub_38bf6d46edd62dd91af7a5b5e13ba0a3
pub_96bc14bf7fff6054bc60ba62b7181102
```

前后 JSON 中原脚本的 `MAX(version)` 是字符串比较，Flyway 字段显示 9；额外只读元数据查询用 `MAX(CAST(version AS UNSIGNED))` 核实实际最新为 29。原始取证文件保留，不将字符串最大值误写为实际 V9。

结论限于该取证窗口内可观察业务数据相同、此次操作只读。没有 T159 执行前原始摘要输入，无法独立重算其 FC2CBC... 汇总；不将 T160 的不同摘要算法或当前结果冒充 T159 的前态证明，也不声称摘要能排除窗口内被外部操作后完全还原的瞬时变化。

### 6. T159 改动范围核对

已逐项检查 T159 所列 8 个文件的当前实现、状态前置校验与测试语义：

| 文件 | 当前可核查的包 3 相关内容 | 范围判断 |
|---|---|---|
| `backend/src/main/java/com/zcx/service/onsite/impl/OnsiteServiceImpl.java` | setPolicy/check 活跃与结项冻结；release 拒绝已签到；attend/confirmAttendance/inspect/disposition 要求 STARTED；暂停资格及恢复经营门禁；五个整改写入口冻结；WAITING_RECHECK 提交前驱限制。主要位置 L146、270、282、297、324、338、354、376、418、437、464、543、708–716。 | 对应 SM-01–04。 |
| `backend/src/main/java/com/zcx/mapper/onsite/OnsiteMapper.java` | L12 新校验所需的 `closeoutState(marketRef)` 读取接口。 | 状态机校验必要持久层支持。 |
| `backend/src/main/resources/mapper/onsite/OnsiteMapper.xml` | L4–7 按 marketRef 读 market_closeout.state_code，`FOR SHARE`；未新增写 SQL。 | 同上。 |
| `backend/src/main/java/com/zcx/service/closeout/impl/MarketCloseoutServiceImpl.java` | L161 同期已公开禁止覆提案；L215–217 撤回前驱/阶段及确认清零；L341–344 批量保护人工意图；L405 跨期商户撤回拦截。 | 对应 SM-05–08。 |
| `backend/src/test/java/com/zcx/api/Slice4RuntimeMySqlIT.java` | 新状态机/重复提交负向用例；已受影响的资格恢复、结项前整改路径断言；SQL 前后状态核对。 | 对应现场状态机与合法回归。 |
| `backend/src/test/java/com/zcx/api/Slice5RuntimeMySqlIT.java` | 结项冻结五入口负向用例、公开状态机负向用例、受影响历史流程断言及授权夹具。 | 对应结项与公开状态机回归。 |
| `backend/src/test/java/com/zcx/service/onsite/impl/OnsiteMobileWorkflowTest.java` | 终态策略与结项冻结、已签到释放与暂停资格两项快速测试；相关原夹具调整。 | 状态机快速验证。 |
| `backend/src/test/java/com/zcx/service/closeout/impl/PublicationConsentAndBatchTest.java` | 公开状态前驱保护、合法撤回清零两项快速测试及相关夹具。 | 状态机快速验证。 |

范围不是字面上“只改两个 Service 与新增单测”：还包括读取结项状态的 Mapper Java/XML，以及既有测试和夹具的同步；这些当前内容均能对应包 3 的校验与回归，未发现可举证的额外产品功能。

**增量归属限制 / T160-NV-01：** 当前 HEAD=`d686f39`，仍是 Slice 2 基线；接手时已有 173 个 tracked 差异、203 个 untracked 文件。上述 8 个文件全部 untracked，没有可用于 T159 前后比较的 Git 版本；现有接手产物也未提供 T159 执行前源码内容或可重算的完整文件清单。因此 `git diff HEAD` 无法分离 T159 与此前多轮累积改动，不能据执行方自述证明“只改这 8 个文件、其余文件绝无改动”。已完成当前内容核查，**“T159 完整 diff 只含允许改动”仍为 NOT_VERIFIED**。待独立审查使用可追溯的 T159 前态补核；本次不擅建基线、备份或分支，不将既有 dirty-state 归为本轮变更。

接手后这 8 个文件以 `t160-source-at-resume.json` 留存哈希，结束复核 **8/8 未变**。本轮未修改业务源码、正式测试源码、依赖、配置或迁移，未发现数据损坏级紧急问题，未修复业务缺陷或历史异常。

### 7. 验收逐项核对与留档

| 验收项 | 结论 |
|---|---|
| SM-01 至 SM-08 逐条实测与证据 | PASS：8/8 专项，47/47 预期拒绝，精确码及前后快照。 |
| 合法路径、安全 149/149 与相关 IT 27/27 | PASS，保留首轮失败及中断；统计分开，不混入旧报告。 |
| 开发库只读、业务数据零可观察变化、5 行异常不动 | PASS，限上述 T160 取证窗口；53/53 摘要一致。 |
| T159 范围与无夹带核对 | 当前 8 文件内容核查完成；完整 diff 归属 **NOT_VERIFIED / T160-NV-01**。 |
| 留档 | 本报告为指定返回文件；remediation-log.md 末尾追加 T160 同名性质节，并以旧前缀字节哈希验证原文未改。追加验签数据见 `backend/target/t160-append-verification.json`。 |
| 包 3 关闭条件 | 未关闭；Gemini 独立审查待额度恢复。本任务始终为 GPT 复测（非独立审查）。 |

未重跑前端 37 项/5 项 live、其他 IT、外部真实邮件提供商或外部 AI；不以本次结果替代这些验证。首轮本地 TCP SMTP 波动的根因亦未修复。

## 二、agent 自己加的

仅为取证补充，不新增产品功能：

1. 沿用前序 target 内的八项专项探针，增加响应 X-Request-Id；将取消场景与结项冻结校验拆开验证；额外测 PAUSE/CANNOT_CONTINUE 下非法恢复、资格及新 ALLOW 恢复后的合法经营、当前阶段商户合法撤回。
2. 生成 `t160-evidence-summary.json` 与其采集脚本，保留全部 47 个请求的关联 ID、前后快照哈希及状态信息；重新汇总安全 XML，避免残留 IT 混算。
3. 额外只读核实开发库总表/列数及数值 Flyway 版本；记录 8 个范围文件接手后哈希。上述文件均为 target 内测试/取证产物，不是新测试工程或环境。
4. 未添加业务功能、重构、迁移、依赖或历史数据修复。T160-NV-01 如实报告，未通过伪造前态或扩大结论消除该缺口。
