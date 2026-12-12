# 美食市集平台（food-market-platform）收口汇总与系统完善度审查报告（T121）

- **任务编号**：T121
- **审查日期**：2026-12-03
- **实际执行模型**：Gemini 4 Neon (Medium)（确认非 GPT）
- **审查依据**：
  - 主基准：`food-market-overall-plan.md`（Slice 0–5 目标、验收行与决策记录）
  - 细节基准：`docs/01-产品需求与业务规则.md`（含全部实施决策记录、46 项材料规则与 15 类状态机）、`docs/02-系统架构与技术决策.md`、`docs/03-数据模型与接口契约.md`、`docs/04-安全隔离与验收基线.md`
  - 前序基线：`review-t114.md`（第二部分 agent 自加项清单）
- **审查边界声明**：本轮严格只读审查，除写入本报告 `closeout-review-t121.md` 外，**未修改任何项目代码、测试、配置或文档**；未执行 Git 写操作；未动 `.env`、`infra/docker/compose.yaml`、`.gitignore`；未执行会清表的 `Slice0FullStackMySqlIT`；未新建分支、备份、沙箱或测试工程。DeepSeek 密钥仅从 `D:\zcx-chen-stack\script\dev\.env` 只读注入临时子进程环境，未输出、复制或修改该文件，复验完毕后已关闭本轮临时启动的 Python AI 进程。

---

# 第一部分：提示词要求的收口汇总与系统完善度审查

## 一、Slice 0–5 完成汇总

### 1. 各切片交付内容总览

目前系统已完成 **Slice 0–5 全部核心后端、前端与 AI 证照辅助服务**落地：后端共 **14 个 Controller、107 个 `/api/v1` 端点、6 份 OpenAPI 文档（`slice-0.yaml` 至 `slice-5.yaml`）、Flyway 迁移至 `V13`（54 张业务表 + `flyway_schema_history` 共 55 张表）**；前端共 **13 个业务视图页面（Vue 3 + JS + Vite）与 4 套单元测试、4 套真实接口联调脚本**；独立 Python AI Service（`ai-service/main.py`）基于 FastAPI + PaddleOCR + DeepSeek 原生直调，无 LangChain。

| 切片 | 核心交付（后端 / 数据库 / 前端 / AI） | 关键业务门禁与状态模型 |
|---|---|---|
| **Slice 0**（基础底座） | 后端：JWT `RS256` Access/Refresh、Cookie + 双提交 CSRF、组织成员/活动授权/逐场审核责任指定、通知待办（关键待办与审计同事务，通知提交后 best-effort）、资源限定审计历史、统一 `Result<T>` / `HHHSSS` / `X-Request-Id` / `pageNum&pageSize`（显式拒绝旧游标分页）。迁移：`V1–V2`（12 表），`slice-0.yaml`（16 端点）。前端：登录、上下文仪表盘、组织成员、活动授权、审核责任指定、通知、待办、资源历史页。 | 服务端一律回源 MySQL 裁决授权；A/B 双租户隔离贯穿全切片；关键审计/待办不可写时回滚业务事务。 |
| **Slice 1**（组织认证与市集三轴） | 后端：主办组织主体认证（仅企业法人；首次/补正/人工结论/正常更新保留原效力/失效/重认证）、两步授权分离、市集三轴生命周期（`lifecycleStatus` / `applicationStatus` / `publicStatus`）、受控原件下载（已修复 409003 并补齐 `Cache-Control: no-store`）、游客免登录 8 字段最小公开投影。迁移：`V3–V4`（7 表），`slice-1.yaml`（26 端点）。前端：`CertificationView.vue`、`MarketView.vue`、`PublicMarketView.vue`。 | 未认证/已失效/重认证组织禁建新市集；原件下载先鉴权并强写访问审计；三轴严格分离不合并。 |
| **Slice 2**（商户双认证与 AI 辅助） | 后端：固定经营商户（企业/个体）与浙江食品摊贩注册、平台管理员注册确认（422028 门禁）、双认证双轴（主体/经营资质独立）、`agencyProofRequired` 条件收取、主体失效单向暂停资质与恢复人工重检、双认证最小有效摘要查询、私有 MinIO 文件上传（MIME + magic bytes + SHA-256）、`CertificateAiClient` HTTP 直调 Python AI 服务与人工纠正版本契约（保留原 AI 候选、追加 `HUMAN_CORRECTION`）、禁收材料及 `MAT-ACT-006` 拦截（422024）。迁移：`V5–V9`（15 表），`slice-2.yaml`（14 端点）。AI：`ai-service/main.py`（PaddleOCR + DeepSeek 原生直调 + 确定性规则）。前端：`MerchantView.vue`、`MerchantCertificationForm.vue`（含审核员 AI 人工纠正表单）。 | AI 仅辅助、未官方验真，失败/超时/低置信度/冲突均转人工，不改认证结论；商户/主办方/游客不可见 AI 内部结果。 |
| **Slice 3**（活动准入） | 后端：商户草稿与正式提交（事务内双认证门禁 + 每场独立生成 `MAT-ACT-003` 最小摘要快照）、活动级人工复核、浙江食品摊贩专项确认（仅本活动有效、不回写平台认证）、参加决定（当场唯一指定当前活动审核责任人）、决定前撤回、决定前/后认证失效与依据实质变化重审及决定接续、活动附件私有隔离与 `no-store` 下载。迁移：`V10`（8 表），`slice-3.yaml`（16 端点）。前端：`AdmissionView.vue`（含 T115 修复后的决定后重审专项入口）。 | 同租户不同活动不复用旧摘要快照；平台角色与未指定组织管理员严禁代作参加决定；固定商户差异说明不进入摊贩专项。 |
| **Slice 4**（现场履约） | 后端：管理员整改期限上限配置（`onsite_deadline_policy`）、摊位管理与双向唯一分配/调整/释放、现场签到（正常/迟到/补记管理员确认/离线待核对）、现场巡查、整改发起/商户说明与证据提交/人工复查关闭或继续整改、决定后认证失效 4 时间窗现场人工处置、现场证据隔离下载。迁移：`V11–V12`（8 表），`slice-4.yaml`（24 端点）。前端：`OnsiteView.vue`。 | 无当前有效 `ALLOW` 决定严禁占位；整改关闭不倒改原异常巡查；缺必要证据保留事实并维持等待复查；商户/平台/AI 严禁关闭整改。 |
| **Slice 5**（完成归档与公开收缩） | 后端：事实结束后（或存在非草稿申请的取消/终止）结束检查（口径 A 三项分别计数：未关闭整改、未转整改异常巡查、未核对/异常签到）、正常完成与带未解决异常的最小归档（不可覆写）、事实结束即时公开收缩（市集转最小历史摘要，商户/摊位即时下线）、逐对象公开提案/商户本人重确认/管理员发布与撤回、游客公开白名单查询（`no-store`）。迁移：`V13`（4 表），`slice-5.yaml`（11 端点）。前端：`CloseoutView.vue`、`PublicationPanel.vue`、`PublicMarketView.vue` 公开收口。 | 有口径 A 异常禁标正常完成；最小归档不可倒改；活动结束立即收缩公开不等待归档；活动后继续公开须新提案与商户重确认。 |

### 2. 本轮独立复跑核实数据汇总

> 下表全部“本轮独立复跑”结果均由本轮亲自执行命令核实，不直接抄录 T120 DONE 报告；无法或不适合在本轮执行的项均明确标注原因。

| 验证维度 | T120 / 前序基线数字 | 本轮独立复跑结果 | 执行条件与核实说明 |
|---|---|---|---|
| **后端安全回归（不含清表类与外网 AI）** | 146 项：145 通过 / 0 失败 / 1 跳过 | **145 / 145 全部通过**（0 失败 / 0 错误） | 分两段核实：① 全量执行 `mvn -o -B -ntp -f backend/pom.xml '-Dtest=*Test,*IT,!Slice0FullStackMySqlIT' test`，首跑因未注入 `MINIO_API_HOST_PORT`、`SLICE2_REAL_S3_IT` 与 `T112_*_SAMPLE` 出现 3 失败 1 错误 5 跳过，其余 137 项全部通过；② 补齐环境变量后定向重跑受影响的 4 个类（`Slice3RuntimeMySqlIT` 14/14、`Slice4RuntimeMySqlIT` 14/14、`S3CompatibleObjectStoreIT` 4/4、`OrganizerCertificationMaterialPathTest` 4/4），**36 / 36 全部通过**（`BUILD SUCCESS`）。合并覆盖全部 145 个独立常规用例（含真实 MySQL 8.4 + 真实 MinIO S3）。 |
| **后端真实 OCR + DeepSeek 链路** | T115 实测通过（T120 未重跑） | **1 / 1 通过**（`BUILD SUCCESS`，86.75 s） | 临时用本机 Python 3.12.14 启动 `ai-service`（`127.0.0.1:18081`），只读注入 `D:\zcx-chen-stack\script\dev\.env` 的 `DEEPSEEK_API_KEY`（`DEEPSEEK_MODEL=deepseek-flash`），先用 `hero.png` 预热 OCR，再以 `T109_REAL_AI=true` 执行 `Slice2RuntimeMySqlIT#livePythonAiRetainsCandidatesAndAllowsIndependentDualCertificationAndCorrection`：营业执照置信度 **0.8812490701675415**（`ai_9c012281faa21d65bab7a36f0de53947`）、食品经营许可证 **0.95**（`ai_de8302ef88570d407787f2bc5d56fd81`），均为 `PYTHON_AI_SERVICE` / `PENDING_MANUAL`；人工纠正保留原候选、独立双认证通过、健康证拦截 `422024` 全部实测通过；完毕后已关闭临时 AI 进程。 |
| **后端 `Slice0FullStackMySqlIT`** | 排除未跑 | **未执行（按铁律排除）** | `Slice0FullStackMySqlIT.java:145-157` 的 `seed()` 会 `TRUNCATE` 11 张业务表，按本轮铁律禁止执行。 |
| **OpenAPI 契约与 Spring 实现一致性** | 107 / 107 | **107 / 107 全部匹配** | `Slice2OpenApiContractTest#everySpringOperationAndItsJsonContractMatchesOpenApi` 实测输出 `OpenAPI reflection: 107 Spring operations matched`（覆盖 6 份 YAML：`slice-0` 16 + `slice-1` 26 + `slice-2` 14 + `slice-3` 16 + `slice-4` 24 + `slice-5` 11 = 107），路径、方法、请求体、查询 DTO、响应体字段与可反射枚举全部一致。 |
| **前端单元测试** | 24 / 24 | **24 / 24 通过**（0 失败 / 0 跳过，586.8 ms） | `frontend/` 下执行 `node --test tests/closeout.test.js tests/onsite.test.js tests/admission.test.js tests/contracts.test.js` 全绿。 |
| **前端生产构建** | 通过 | **通过**（56 modules，1.43 s） | `frontend/` 下执行 `npm run build` 成功生成 `dist/`（JS 244.06 kB / gzip 72.64 kB，CSS 9.43 kB）。 |
| **前后端实时接口联调脚本（`live-*.test.js`）** | T120 实测主链路 7/7、Slice 3 8/8、Slice 4 7/7 | **未复跑（未核实）** | 本轮检查端口监听确认 8080（Java）与 5173（Vite）当前未启动，且 `live-*.test.js` 会向开发库写入新虚构数据，本轮未另启服务重跑，沿用 T120 记录并如实标注未复跑。 |

---

## 二、系统不完善清单

> 优先级定义：**P0** = 阻塞核心闭环或真人验收的严重缺陷；**P1** = 影响工程完整度、可维护性、关键通知或回归覆盖的重要缺陷（不阻塞主链但建议尽快修）；**P2** = 运维体验、规范统一或生产化演进项。

### ① 功能缺口（对照总规划与 `docs/01`）

| 编号 | 问题 | 证据（文件/行号或复跑结果） | 影响 | 优先级 |
|---|---|---|---|---|
| **G-01** | **“受控追加更正”细项待定且未实现**（已知待定 1） | `food-market-overall-plan.md:22` 标明“受控追加更正收口（细项待定）”；`docs/01-产品需求与业务规则.md:130, 193` 记载具体请求/证据关联、确认流转、版本接续与撤回契约仍待用户拍板；`docs/03:66` 规划的 `correction_record` 表及更正接口尚未落地。 | 系统目前所有关键状态均已实现“追加留痕、不覆盖历史”，日常运营闭环不受阻；但对于“历史已完结记录/最小归档/已关闭整改事后发现实质错误”的场景，尚无统一的受控追加更正流程入口。 | **P1**（需先拍板规则再做，不阻塞首轮真人验收） |
| **G-02** | **`Slice0FullStackMySqlIT` 清表初始化未改造**（已知待定 2） | `backend/src/test/java/com/zcx/api/Slice0FullStackMySqlIT.java:145-157` 在 `@BeforeAll seed()` 中执行 `SET FOREIGN_KEY_CHECKS=0` 并 `TRUNCATE TABLE` 11 张核心表（含 `user_account`、`organizer`、`food_market`、`audit_log` 等）。自 T109 至本轮已连续多轮被排除，无法随全量测试执行。 | Slice 0 后端全栈集成验证（登录、Refresh 轮换与重放撤销、双提交 CSRF、并发权限隔离）长期脱离回归护栏，后续改动若意外破坏 Slice 0 认证/CSRF 链路可能无法被自动化第一时间捕获。 | **P1** |
| **G-03** | **`ai-service` PaddleOCR 启动预热未做**（已知待定 3） | `ai-service/main.py:24, 113-125` 仍采用首次请求时懒加载初始化 `OCR_ENGINE = PaddleOCR(...)`，未在 FastAPI lifespan 中预热。`review-t114.md:105` 与本轮复跑（需手动发 `hero.png` 预热）均证实冷启动首请求极易超过 `ai-service/main.py:248` 的 60 秒总超时并触发降级转人工。 | 虽然超时降级本身安全可靠、不阻塞人工流程，但服务重启后第一笔真实商户证照核验大概率失败转人工，真人验收或演示时体验较差。 | **P2**（验收前手动发 1 次预热可规避，建议后续代码根治） |
| **G-04** | **横切文件统一管理与禁收材料误收处置接口缺失** | `docs/01-产品需求与业务规则.md:151-153` 要求 `MAT-NC-001~010` 误收时须“隔离、评估、依法删除并留处置审计”；`docs/03-数据模型与接口契约.md:114` 列出了 `GET /files/{fileRef}`、`/preview`、`/download`、`POST /files/{fileRef}/disposals`；实际 `backend/src/main/java/com/zcx/controller/file/FileUploadController.java:38-61` 仅实现上传意图与上传完成，各业务域自行提供下载端点，无统一文件处置（`disposals`）入口。 | 正常业务上传和各域私有下载均已受控隔离，且已知禁收材料码已拦；但若发生商户误传敏感图片，平台管理员目前缺少线上的“受控隔离/处置并留审计”操作界面与接口。 | **P1** |
| **G-05** | **总规划中明确“待定/后置”的 AI 扩展项尚未接入** | `food-market-overall-plan.md:11` 记载：健康证（`MAT-ACT-006`）AI 核验待活动期再接（目前 Slice 3 仅收最小摘要、不调用 AI）；浙江食品摊贩登记卡 AI 核验待定；客服知识库/RAG 待定。当前 `ai-service/main.py:22` 已支持 `HEALTH_CERTIFICATE` 参数但后端未调用。 | 符合当前 MVP 规划边界，不属于违约缺口，但须在后续演进规划中明确是否继续投入。 | **P2**（按规划延后） |
| **G-06** | **全链路浏览器真实点击走查尚未 100% 闭环** | `docs/01:117, 128, 132` 记载：T108 经营资质复核、T117 整改关闭提交、T120 完成归档页的自动化浏览器点击均因桌面/浏览器窗口识别限制中断或未执行，部分环节仅通过真实 HTTP API 联调脚本与组件单测验证。 | 前端构建与接口联调全部通过，但部分页面在真实浏览器中的交互细节（表单滚动、错误提示样式、移动端 H5 适配等）尚未经人眼完整走查。 | **P1**（正是下一阶段真人验收的核心目标） |

### ② 代码、契约与测试一致性

| 编号 | 问题 | 证据（文件/行号或复跑结果） | 影响 | 优先级 |
|---|---|---|---|---|
| **C-01** | **市集生命周期变更通知 `sourceEventKey` 唯一键冲突，导致后续状态变更通知静默丢失（本轮复跑新发现）** | `backend/src/main/java/com/zcx/service/market/impl/MarketLifecycleServiceImpl.java:231, 326` 调用 `scheduleNotification` 时直接传入 `marketRef` 作为 `sourceEventKey`（未拼接动作/版本号）；本轮 `task-81` 复跑日志实时捕获多条 `WARN PostCommitSupportServiceImpl: 提交后通知创建失败，sourceEventKey=mkt_334a3f1dbd914817bdad9d81b7e44fa7`、`mkt_5f5d26db787e437bb9652b793455bb19`。 | 不回滚市集业务主事务，但同一市集在创建发出首条通知后，后续开放申请、停止申请、开始、结束、取消、终止等状态变更的通知全部因 `(recipient_account_id, source_event_key)` 唯一键冲突而静默丢弃，与 T114 发现的 `AI_TASK_CREATED` 属于同类 Bug。 | **P1** |
| **C-02** | **Controller 依赖注入风格偏离且契约测试守卫漏检 Slice 2–5** | `backend/src/main/java/com/zcx/controller/admission/ActivityAdmissionController.java:23` 使用 Lombok `@RequiredArgsConstructor` 构造器注入，而其他 13 个 Controller 统一使用 `@Resource`；同时 `backend/src/test/java/com/zcx/api/UnifiedApiContractTest.java:94-98` 的 `controllers` 列表仅包含 Slice 0–1 的 9 个 Controller，未纳入 `FileUploadController`、`MerchantCertificationController`、`ActivityAdmissionController`、`OnsiteController`、`MarketCloseoutController` 5 个新 Controller。 | 工程守卫存在盲区，无法自动阻止后续 Controller 偏离 `@Resource` 规范或误注入 Mapper。 | **P2** |
| **C-03** | **6 份 OpenAPI 文件版本与格式不统一** | 实查 `backend/src/main/resources/openapi/slice-{0..5}.yaml`：`slice-0/1/2.yaml` 为 OpenAPI `3.1.0` 标准块式 YAML；`slice-3.yaml` 为 OpenAPI `3.0.3` **纯 JSON 文本**（且 `Slice3OpenApiContractTest.java:17` 用 Jackson `readTree` 解析）；`slice-4.yaml` 为 `3.0.3` 流式混合 YAML；`slice-5.yaml` 为 `3.0.3` 块式 YAML。 | 虽经 `Slice2OpenApiContractTest` 反射校验 107/107 语义一致，但跨文件版本与格式分裂，不利于统一导入 Swagger/OpenAPI 工具链或人工阅读维护。 | **P2** |
| **C-04** | **集成测试强依赖多个未文档化的环境变量及项目外文件路径** | 本轮首次复跑即触发：`Slice3RuntimeMySqlIT.java:273`、`Slice4RuntimeMySqlIT.java:77, 239` 强依赖 `T112_BUSINESS_SAMPLE`（指向项目外 `D:\Users\22364\Downloads\business-license-sample.png`）与 `T112_FOOD_SAMPLE`；`S3CompatibleObjectStoreIT.java:41` 需 `SLICE2_REAL_S3_IT=true`；`OrganizerCertificationCaseIT` 需 `SLICE0_GATE_ROOT_PASSWORD`。上述变量在 `README.md` 与 `.env.example` 中均无说明。 | 换机器或新会话直接执行 `mvn test` 会立刻失败或静默跳过，降低工程可复现性。 | **P1** |

### ③ 安全与多租户隔离、异常处理、边界情况

| 编号 | 问题 | 证据（文件/行号或复跑结果） | 影响 | 优先级 |
|---|---|---|---|---|
| **S-01** | **`ai-service` 接口无服务间认证** | `ai-service/main.py:240-241` 的 `POST /api/v1/verify` 未校验任何共享密钥/Token 头；`backend/src/main/java/com/zcx/service/merchant/impl/CertificateAiClient.java:71-73` 仅发 `Content-Type: application/json`。 | 当前本地绑定 `127.0.0.1:18081` 风险可控；但一旦部署至测试/生产服务器或容器网络，同网段任意进程均可直接触发 PaddleOCR + DeepSeek 付费调用并探测 MinIO 对象引用。 | **P1**（生产部署前必修） |
| **S-02** | **速率限制与登录失败锁定未实现** | `backend/src/main/java/com/zcx/security/SecurityConfig.java` 无任何限流过滤器；`backend/src/main/java/com/zcx/service/identity/impl/AuthenticationServiceImpl.java:85-93` 仅记录登录失败审计，无连续失败锁定/退避机制；`docs/04-安全隔离与验收基线.md:65` 已将其列为待定安全控制项。 | 本地学习/真人验收阶段无影响；面向公网或真实部署时，登录、公开查询、文件下载、AI 触发端点面临暴力破解与资源耗尽风险。 | **P2**（生产化阶段补齐） |
| **S-03** | **全局异常处理细节瑕疵（`ConstraintViolationException` 与日志前缀）** | `backend/src/main/java/com/zcx/common/web/GlobalExceptionHandler.java:39-44` 捕获了 `HandlerMethodValidationException` 等，但未显式捕获 `jakarta.validation.ConstraintViolationException`（若 Service 层或非 MVC 路径触发会落入 `handleUnexpected` 返回 500）；第 58、64 行日志仍写死 `S0/S1 数据依赖不可用` / `S0/S1 未处理异常`。 | 正常 Controller 参数校验已由 Spring Boot 3.5 `HandlerMethodValidationException` 覆盖，影响轻微，但日志排查时易误导来源模块。 | **P2** |
| **S-04** | **开发库累积大量虚构联调数据与历史日志，影响真人验收观感** | 本轮只读查询开发库 MySQL 统计：`user_account` **3,575 行**、`organizer` **916 行**、`food_market` **1,284 行**、`merchant` **478 行**、`activity_application` **553 行**、`onsite_participation` **190 行**、`market_closeout` **59 行**、`audit_log` **12,822 行**；另 `backend/target/` 留存 **33 个** `t*.log`，`frontend/node_modules/` 留存 2 个 `.t120-*.log`。 | 不影响代码逻辑正确性，但真人验收时列表页（如市集列表、组织治理列表、游客公开页）会混杂上千条虚构测试记录，难以清爽验证完整业务流。 | **P1**（真人验收体验项） |
| **S-05** | **7 项上线前待属地确认监管口径未闭环** | `docs/01-产品需求与业务规则.md:155` 列明的 7 项金东区属地确认事项（食品展销会定性、最新划定摊贩地点/时段、金区政〔2020〕41 号现行性、禁止目录等）仍为项目假设/待确认态。 | 作为个人学习型 MVP 不阻塞技术验收，但若用于真实业务上线，必须先完成属地监管口径确认。 | **P2**（业务上线前） |

> **安全与多租户隔离正向确认**：本轮复核 `SecurityConfig`、`ScopeGuard`、各域 Service 与实跑测试（Slice 0–5 全部 145 项回归）确认，核心安全红线——JWT RS256 + MySQL 回源授权、A/B 双租户中性 404 隔离、先范围后分页计数、私有文件下载重鉴权 + 审计失败 503 拒绝 + `Cache-Control: no-store`、AI 不改业务结论与商户/主办方/游客不可见 AI 内部结果、活动结束即时公开收缩——均**扎实落地、无 P0 漏洞**。

### ④ 文档与版本基线完整性

| 编号 | 问题 | 证据（文件/行号或复跑结果） | 影响 | 优先级 |
|---|---|---|---|---|
| **D-01** | **核心文档严重滞后于代码现状** | `README.md:11, 19, 51, 119, 162` 仍写着“当前后端已实现 Slice 0–2；前端仅实现 Slice 0；Python AI Service 尚未建立”；`docs/02-系统架构与技术决策.md:96-104` 与 `docs/03-数据模型与接口契约.md:51, 93` 仍停留在“V9 / 34 张表 / 53 端点 / 无 Python AI Service”；`food-market-overall-plan.md:20-22` 表格仍将 Slice 3–5 标为“待做”。 | 新会话、协作者或用户本人对照文档验收时，文档与真实系统（Slice 0–5 / V13 / 54 业务表 / 107 端点 / Python AI 已联调）严重脱节，且缺少启动后端+前端+AI 服务与跑全量测试的准确操作指南。 | **P1** |
| **D-02** | **Git 工作区尚未固化 Slice 0–5 收口基线** | `git status -s` 显示全仓处于大量已修改/未跟踪状态（涵盖 Slice 0–5 全部新增代码、迁移、前端、AI 服务与文档），尚未执行阶段性提交。 | 一旦后续误操作或开始新一轮重构，缺少可回滚的 Slice 0–5 干净里程碑节点。 | **P1**（须由用户明确授权后提交） |

---

## 三、agent 自加项逐项建议

> 综合 `review-t114.md` 第二部分列出的 **8 项** 与 T115–T120 后续轮次新增的 **3 项**（其中 `live-*.test.js` 与历史日志/虚构数据延续并扩展了原第 7、8 项），下表逐项给出**保留 / 改造后保留 / 移除 / 清理**建议与理由，供用户拍板。

| 序号 | 来源轮次 | 自加项内容与位置 | 建议 | 理由 |
|---|---|---|---|---|
| **1** | T100 | `ai-service/main.py:101, 255`：默认置信度阈值 `AI_MIN_CONFIDENCE=0.8` 及 `AI_LOCAL_FILE_ROOT` 本地路径越界限制 | **保留** | `0.8` 阈值可配置且与 Java 侧 `APP_AI_SERVICE_MIN_CONFIDENCE` 对齐；`AI_LOCAL_FILE_ROOT` 配合 `path.is_relative_to(root)` 是防止本地路径遍历（Path Traversal）的必要安全防线，成本极低、收益明确。 |
| **2** | T112 / T116 | **两个 `eligibility-checks` 接口**：<br>① `POST /api/v1/activity-applications/{ref}/eligibility-checks`（`ActivityAdmissionController.java:62-66`）<br>② `POST /api/v1/onsite-participations/{ref}/eligibility-checks`（`OnsiteController.java:77-80`） | **保留（可选优化交互）** | 业务上需要把平台认证失效/恢复的水位显式同步并追加检查点记录（`GET` 保持纯只读不写库，符合 REST 规范与审计留痕要求）。若真人验收觉得“复核/履约前先手动点一次核对资格”略繁琐，后续可在前端或办理命令中自动触发提示，但不必移除这两个清晰的领域命令接口。 |
| **3** | T112 / T113 | `reusableSpecialRef`：同场活动已通过摊贩专项确认的人工显式沿用机制（`AdmissionRequests.Review.reusableSpecialRef`、`ActivityAdmissionServiceImpl.java:290-298`、`AdmissionView.vue:169`） | **保留** | 该机制是**纯可选字段**，强制校验“同场活动 + 活动条件与引用材料哈希一致 + 拒绝跨活动 + 保留原专项记录”，不违背“专项仅本活动有效”红线，能在摊贩决定后非实质重审或补正场景下避免人工重复录入，无副作用。 |
| **4** | T112 | `marketBasisChanged()` 同步联动：`PATCH /markets/{marketRef}` 修改地点/时段/条件时主动将受影响申请标为 `REVIEW_REQUIRED` / 决定待重审（`ActivityAdmissionServiceImpl.java:396-406`、`MarketLifecycleServiceImpl.java`） | **保留** | 这是 `DEC-2C-06`（依据实质变化局部重审）的必要落地机制，且已严格区分实质变化（地点/时段/条件）与非实质变化（名称排版/未引用说明），保障了单体内跨模块一致性。 |
| **5** | T112 | `ActivityAdmissionController.java:23` 使用 Lombok `@RequiredArgsConstructor` 构造器注入，偏离其他 13 个 Controller 的 `@Resource` 规范 | **移除该偏离（改为 `@Resource` 并纳入守卫）** | 全仓 14 个 Controller 中仅此 1 个特例，容易破坏代码一致性；改为 `@Resource` 并将 Slice 2–5 共 5 个 Controller 补入 `UnifiedApiContractTest.java:95-98` 改动极小（约 15 行），即可恢复全仓工程守卫闭环。 |
| **6** | T112 | `backend/src/main/resources/openapi/slice-3.yaml` 以纯 JSON 文本格式保存（配套 `Slice3OpenApiContractTest.java:17` 用 Jackson 解析） | **改造（转为标准 YAML 并统一 OpenAPI 版本）** | 虽然 YAML 1.2 兼容 JSON，但与 `slice-0/1/2/5.yaml` 风格割裂，人工 diff 和评审体验差。建议转为标准块式 YAML，`Slice3OpenApiContractTest` 改用 SnakeYAML（或由 `Slice2OpenApiContractTest` 统一校验），并择机将 `slice-3/4/5.yaml` 与 `slice-0/1/2.yaml` 统一版本。 |
| **7** | T116 / T117 | `onsite_deadline_policy` 表与配置接口（`V11` 表 + `GET/POST /api/v1/markets/{marketRef}/onsite-deadline-policy`，`OnsiteController.java:32-40`） | **保留** | 完美落实了 `docs/01:89`“严禁硬编码统一 3/7 天默认值；整改期限由获授权工作人员在主办方管理员边界内结合活动时间与异常性质定”的硬规则。管理员显式配置本场上限后，工作人员才在其内指定或调整期限，是合理且必要的领域建模。 |
| **8** | T105 / T108 / T113 / T117 / T120 | `frontend/tests/live-*.test.js` 联调脚本（`live-slice01.test.js`、`live-admission.test.js`、`live-onsite.test.js`、`live-closeout.test.js`） | **保留（建议小幅整理）** | 这些脚本均由 `FOOD_MARKET_LIVE=1` 显式门控，默认单测跳过，不会污染常规测试；它们是前后端真实链路（Vite → Java → MySQL/MinIO）自动化回归的宝贵资产。建议仅保留并修正两处小瑕疵：① 在 README 中写明运行前提；② 消除 `live-slice01.test.js` 对本地 AI 降级的硬编码断言，使之兼容真实 AI 模式。 |
| **9** | T065–T120 | 历史留痕物：`backend/target/t*.log`（33 个）、`frontend/node_modules/.t120-*.log`（2 个），以及开发库 MySQL 累计的数千条虚构测试数据与 MinIO 虚构对象 | **清理（须用户授权后执行）** | `backend/target/` 与 `frontend/node_modules/` 均在 `.gitignore` 中，属于可再生/临时日志，清理无风险；开发库中累计的 3,575 个测试账号与 1,284 个测试市集（及对应 MinIO 对象）建议在真人验收前或里程碑提交后，经用户确认执行一次“清库重建 Flyway + 初始化少量干净验收种子账号”，避免干扰人工验收与演示。 |

---

## 四、改进建议与后续规划

### 1. 真人验收前（准备动作，非代码阻塞）

当前系统**无 P0 代码阻塞项**，无需先改代码即可进入真人验收；但为保证真人验收顺畅、直观，建议先完成以下 2 项低成本运维准备：
1. **拉起完整本地运行栈并预热 AI**：启动 Java 后端（8080，配置 `APP_AI_SERVICE_BASE_URL=http://127.0.0.1:18081`）、Vue 前端（5173）及 Python `ai-service`（18081，只读注入 DeepSeek 密钥并指定 `DEEPSEEK_MODEL=deepseek-flash`），发 1 次轻量预热请求消除 PaddleOCR 冷启动超时。
2. **准备干净的验收视角**：由于开发库已有 3,575 个历史测试账号和 1,284 个市集，建议要么新建一套带明显前缀（如 `uat-`）的 5 角色验收账号 + 1 个新组织/市集，要么在用户明确授权后重置本地 Docker MySQL/MinIO 数据卷并重新跑 Flyway V1–V13，按 `docs/04` 的 **4 条 MVP 核心演示链**逐条在浏览器点完。

### 2. 验收后短期收口（第 1 批，P1 — 建议 1 个收口迭代完成）

按优先级依次处理：
1. **修 `MarketLifecycleServiceImpl` 通知 `sourceEventKey` 冲突（C-01）**：将 `MarketLifecycleServiceImpl.java:231, 326` 的 `sourceEventKey` 改为 `marketRef + ":" + action + ":" + version`（或 `historyRef`），消除市集状态变更通知静默丢失。
2. **改造 `Slice0FullStackMySqlIT` 清表逻辑（G-02）**：经用户授权，将 `TRUNCATE` 11 张表改为测试专用前缀隔离与按前缀清理，恢复后端 100% 全量回归（不再排除任何 IT 类）。
3. **补齐测试环境变量文档并内聚测试样例（C-04 + D-01）**：
   - 将 `README.md`、`docs/02`、`docs/03`、`food-market-overall-plan.md` 同步更新至 Slice 0–5 实际现状（V13 / 54 业务表 / 107 端点 / Python AI / 完整启动与全量测试命令）。
   - 将测试依赖的外部 `business-license-sample.png` 纳入仓库测试样例目录（或提供默认回退路径），消除对 `D:\Users\22364\Downloads\` 本机绝对路径的硬依赖。
4. **收口“受控追加更正”与“文件误收处置”（G-01 + G-04）**：由用户先拍板“受控追加更正”的最小字段/确认流转契约，再视需要补齐 `correction_record` 与 `POST /files/{fileRef}/disposals`；若个人学习型 MVP 暂不需要，也可明确记录决策移至 MVP 后。
5. **固化 Git 里程碑基线（D-02）**：清理临时 `.log` 文件，经用户明确授权后做一次干净的阶段性 Git 提交（并打 Tag，如 `mvp-slice0-5`）。

### 3. 工程规范与生产化演进（第 2 批，P2 — 验收后按需排期）

1. **`ai-service` 启动预热与服务间鉴权（G-03 + S-01）**：在 FastAPI lifespan 中预热 `OCR_ENGINE`（失败不阻断启动），并在 Java `CertificateAiClient` ↔ Python `ai-service` 之间增加共享 `X-Internal-Token` 校验。
2. **工程规范收尾（C-02 + C-03 + S-03）**：`ActivityAdmissionController` 改用 `@Resource`；将全部 14 个 Controller 纳入 `UnifiedApiContractTest`；统一 `slice-3.yaml` 为标准 YAML 格式；`GlobalExceptionHandler` 补 `ConstraintViolationException` 并修正日志前缀。
3. **生产化安全与部署（S-02 + S-05）**：如需真实上线，再按 `docs/02` 第 6 节补齐限流、登录失败锁定、TLS/静态加密、Linux + Nginx + Docker Compose 部署编排，以及完成金东区 7 项属地监管口径核实。

### 4. 明确可以不做 / 保持延后的项

- **Redis 业务缓存**：当前 MySQL 响应远未达读瓶颈，无需为“用而用”强行引入缓存一致性复杂度。
- **客服知识库 / RAG、健康证 AI 接入、浙江食品摊贩登记卡 AI 核验**：均在 `food-market-overall-plan.md` 中明确标为待定/后置，建议等真人验收通过、主业务完全定型后再独立立项评估。
- **`docs/01` 明确不做清单**（小程序/原生 App、支付结算、定位/人脸/闸机、真实官方联网验真、复杂工作流引擎等）：继续坚守边界，不扩张范围。

---

## 五、真人验收就绪结论

### 明确结论：**可以开始真人验收（已达到真人验收就绪标准，无 P0 代码阻塞项）**

**判定依据**：
1. **核心业务闭环完整**：总规划 Slice 0–5 的全部 6 个纵向切片（身份/多租户/待办审计 → 主办组织认证/市集三轴 → 商户双认证/真实 OCR+DeepSeek 辅助与人工纠正 → 活动准入/摊贩专项/逐场责任人/重审接续 → 摊位/签到/巡查/整改复查 → 结束检查/正常完成与最小归档/即时公开收缩与活动后重确认）均已前后端完整落地。
2. **本轮独立复跑全部绿灯**：后端安全回归 **145/145 通过**、真实 OCR+DeepSeek 链路 **1/1 通过**（营业执照 0.8812 / 食品经营许可证 0.95）、OpenAPI 反射 **107/107 零差异**、前端单测 **24/24 通过**、前端生产构建 **通过**；安全隔离与业务硬门禁无 P0 漏洞。
3. **已知待定项与瑕疵均不阻塞真人验收**：
   - **验收前必修（代码阻塞项）**：**0 项**（仅建议执行 2 项运维准备：拉起 8080/5173/18081 并预热 OCR；使用独立验收账号或干净库以避免历史 3,575 条测试数据干扰界面）。
   - **验收后可排期**：P1 项（C-01 市集通知 key 冲突、G-02 `Slice0FullStackMySqlIT` 清表改造、C-04 测试变量与外部文件路径收口、D-01 核心文档同步、D-02 Git 基线提交、G-01 受控追加更正与 G-04 文件误收处置按用户拍板推进）及 P2 项（G-03 OCR 启动预热、S-01 AI 服务间鉴权、C-02/C-03 规范统一、S-02 生产化限流与部署）。

---

# 第二部分：本轮 agent 自己加的内容

**无。**

本轮（T121）严格遵循只读审查与最小边界铁律：未新增或修改任何业务代码、测试代码、配置文件、数据库迁移、依赖或规划文档；未执行任何 Git 写操作；仅生成了任务指定的返回报告文件 `closeout-review-t121.md`。
