# 美食市集 Python AI Service v1（T100）

FastAPI + Pydantic v2 + PaddleOCR 中文模型 + openai Python 客户端直调 DeepSeek。链路为普通 Python 函数：读取原件 → OCR → 字段提取 → Python 规则 → 辅助结论。只有 `GET /health`、`POST /api/v1/verify` 两个端点；未启用文档端点。不连接业务数据库，不写认证状态。

## 现有契约与差异

权威依据为根 `README.md`、`docs/01–04`、文档瘦身对照说明、`backend/src/main/resources/openapi/slice-2.yaml` 与 `MerchantCertificationServiceImpl`，代码优先。

- 商户类型为 `FIXED_FOOD_MERCHANT`、`FOOD_STALL`；资质提交须主体当前效力为 `APPROVED_VALID`，现有资质主体门禁须为 `CLEAR`。这些检查由 Java 执行，Python 不重复实现权限或业务门禁。
- Java 当前 `POST /api/v1/certification-submissions/{submissionRef}/ai-tasks` 仅接收 `taskTypeCode`，取已有材料并写本地失败降级；**尚无 Java→Python HTTP 调用或已定 Python DTO**。本次新定义下列最小服务契约，不声称替换了 Java 降级实现。
- Java 材料是 `materialCode + fileRefs + structuredFields`，`fileRefs` 为 `obj_<32位小写hex>`。私有 S3 key 同为 `obj_…`，SigV4、path-style，沿用 `APP_OBJECT_STORAGE_*`。Python 不把 `obj_…` 当本地路径，也不接受预签名 URL。Java 将来应在授权、访问审计后解析受控对象地址再调用；物理地址不得返回浏览器。
- 营业执照对应固定商户主体 `MAT-FS-001/003`；食品经营许可证对应 `MAT-FQ-001`。Java 仅接收摘要字段：`FS_NAME_SUMMARY`、`FS_IDENTITY_CODE_SUMMARY`、`FS_LEGAL_REPRESENTATIVE_SUMMARY`、`FS_OPERATOR_SUMMARY`、`FS_ADDRESS_SUMMARY`、`FS_REGISTRATION_STATUS`、代理关系/期限摘要，以及 `FQ_FOOD_LICENSE_SUMMARY` 等资质摘要，**没有本服务的逐字段 OCR schema**；本服务字段是本次 v1 候选，不可直接回写该封闭字段注册表。
- 健康证对应文档的活动条件材料 `MAT-ACT-006`；Java Slice 2 的 `validateMaterials` 明确拒绝 `MAT-ACT-*`，所以三类证照均可独立核验，但**健康证尚不能通过现有 Slice 2 提交链路接入**。健康证过期仅提示该人员材料问题，不否定整个商户资质。不提取身份证号、病历或体检明细；调用方只提供获准处理的最小材料。
- 文档允许授权材料条件适用；代码当前要求固定商户主体 `MAT-FS-001–004` 全集、摊贩主体 `MAT-VS-001–003` 全集、摊贩资质 `MAT-VQ-001–003` 全集。固定商户资质必须包含 `MAT-FQ-004` 及 `FQ_MINIMUM_QUALIFICATION_SUMMARY`。本次不修这些 Java 行为，也不新增摊贩登记卡核验。
- `docs/02` 仍有旧 OCR 方向及规划态描述；本次任务明确指定 PaddleOCR、Python 规则与 DeepSeek 直调，按当前任务执行，仅在决策台账追加一行。根 README 的“Python 未建立”描述按本次文档修改边界保留。
- Python 输出的“通过/不通过”都是**单份证照辅助规则结果**，不是官方验真或最终认证。Java 的 `AiTaskVO` 仍是 `providerCode/candidateResultJson/confidence/unverified/...`；将来只能将本响应作为候选 JSON 留存，保留 `unverified=true`，由审核员复核。真实调用与 `unofficialSimulation` 的映射、任务状态、追加审计/待办由后续 Java 接入实现，本次不冒充已联调。

## 三类字段与规则

模型必须返回全部字段键；无法读出或不适用填 `null`，禁止猜测。Pydantic 校验缺键、类型、日期、置信度范围及多余键。字段结构统一，必填规则随证照类型变化。

| certificateType | name / document_number 的含义 | 规则必填字段 |
|---|---|---|
| `BUSINESS_LICENSE` | 主体名称 / 统一社会信用代码 | name、document_number、holder（法定代表人/经营者）、address、business_scope、issuing_authority；valid_until 或证面明确的 long_term=true |
| `FOOD_BUSINESS_LICENSE` | 经营者名称 / 食品经营许可证号 | name、document_number、holder、address、business_scope、issuing_authority、valid_until |
| `HEALTH_CERTIFICATE` | 持证人姓名 / 健康证号 | name、document_number、issuing_authority、valid_until；holder/address/business_scope 不适用可为 null |

三类均抽取 `valid_from`、`valid_until`（`YYYY-MM-DD`），营业执照另外识别明确“长期”。不按发证日推算健康证期限。`long_term` 对其余两类不能代替到期日。

每次成功提取输出三条规则（`name/passed/reason`）：

1. `required_fields`：必填项为空、null 或纯空白则不通过。
2. `validity`：按金华 UTC+8 当日核对，过期或尚未生效不通过，到期当日有效；明确长期营业执照可通过。长期与到期日并存或起止日期矛盾转人工。
3. `food_scope`：营业执照、食品许可证按食品/餐饮/预包装/散装/食用农产品等词识别，并排除“不含/禁止”等否定片段；未识别到则不通过。健康证返回通过并注明不适用。这是确定性文字提示，不能证明真实获准项目或解释复杂许可限制。

置信度取 OCR 各非空文本行识别分数的最小值与 LLM 自报提取分数的较小值，不是校准过的官方验真概率。默认阈值 `0.8`，可用 `AI_MIN_CONFIDENCE` 调整为 `[0,1]`。低于阈值优先转人工，即使规则已有不通过项。

## 安装和环境变量

本机选用**已安装 Python 3.12.14**，不使用默认 Python 3.14.0，也不新建虚拟环境。以下均为 **PowerShell 7**，在项目根目录运行。该解释器由 uv 管理，用其现有用户包目录安装依赖，避免改动受保护的解释器目录：

```powershell
$python = "$env:APPDATA\uv\python\cpython-3.12.14-windows-x86_64-none\python.exe"
$userSite = (& $python -m site --user-site)
& $python -m pip install --target $userSite -r ai-service/requirements.txt
```

其他电脑使用实际安装的 Python 3.11+ 路径，并先确认 PaddlePaddle Windows wheel 支持该版本。`requirements.txt` 另外包含必要的 S3 客户端 boto3、内存图片/PDF 解码 numpy/Pillow/pypdfium2，以及 pytest/httpx 测试工具。

| 环境变量 | 说明 |
|---|---|
| `DEEPSEEK_API_KEY` | 必填，仅从环境读取；通过秘密管理工具注入，不落盘，不输出 |
| `DEEPSEEK_BASE_URL` | 默认 `https://api.deepseek.com` |
| `DEEPSEEK_MODEL` | 必填，不硬编码历史模型名；本次查阅官方文档的当前名称为 `deepseek-flash` |
| `AI_LOCAL_FILE_ROOT` | 本地材料允许目录，默认服务工作目录；相对 source 以此为基准，解析后不得越界 |
| `AI_MIN_CONFIDENCE` | 默认 `0.8` |
| `APP_OBJECT_STORAGE_ENDPOINT` | MinIO API 地址，与 Java 一致，如 `http://127.0.0.1:19000` |
| `APP_OBJECT_STORAGE_BUCKET` | 默认 `food-market-platform-private` |
| `APP_OBJECT_STORAGE_ACCESS_KEY` / `APP_OBJECT_STORAGE_SECRET_KEY` | 沿用 Java 的私有对象凭据，只在环境中注入 |
| `APP_OBJECT_STORAGE_REGION` | 默认 `us-east-1` |

不自动读取 `.env` 或 Claude Code 配置。操作者须在**启动 uvicorn 的同一 PowerShell 7 会话**注入 `DEEPSEEK_API_KEY`。不要将真实凭据放进命令历史、README、测试或日志。

2026-11-30 通过 [DeepSeek 官方模型文档](https://api-docs.deepseek.com/quick_start/pricing/)核对当前公开名称；账号级可用性以每次提取前 `GET /models` 的返回列表为准。未列出配置模型时直接转人工，不自动换模型。[JSON 模式](https://api-docs.deepseek.com/guides/json_mode/)使用 `response_format={"type":"json_object"}` 与包含 JSON 示例的提示，结构由 Pydantic 验证。

PaddleOCR 使用[官方 3.x `predict` 接口](https://www.paddleocr.ai/v3.4.1/en/version3.x/pipeline_usage/OCR.html)，CPU 中文 PP-OCRv5 mobile 检测/识别模型，首次 OCR 需要下载权重。JPG/PNG 以及 Java 允许的 PDF 在内存解码，不写中间原件。首次下载也计入流程超时，未准备好时转人工，`/health` 不证明 OCR 或 LLM 已就绪。

## 启动和测试

PowerShell 7，在项目根目录、注入秘密后：

```powershell
$env:PYTHONDONTWRITEBYTECODE = '1'
$env:DEEPSEEK_BASE_URL = 'https://api.deepseek.com'
$env:DEEPSEEK_MODEL = 'deepseek-flash'
$env:AI_LOCAL_FILE_ROOT = (Get-Location).Path
& $python -m uvicorn main:app --app-dir ai-service --host 127.0.0.1 --port 18081 --no-access-log
```

另开 PowerShell 7：

```powershell
$python = "$env:APPDATA\uv\python\cpython-3.12.14-windows-x86_64-none\python.exe"
Invoke-RestMethod http://127.0.0.1:18081/health
& $python -B -m pytest ai-service/test_verify.py -q -p no:cacheprovider
```

仅本机监听，不能作为公开上传/认证接口使用；Python 不承担 RBAC/多租户授权。本次不启动容器、不创建数据库、不停止已有进程。端口如被占用，由操作者选空闲端口启动新服务，不停止占用者。

## 请求与响应

`POST /api/v1/verify` 的 `source` 支持允许目录下本地相对/绝对路径，或配置 bucket 的 `s3://food-market-platform-private/obj_<32位小写hex>`、配置 MinIO endpoint 的 path-style 地址。对象大小沿用 Java `1 B–10 MiB`。只读对象，不创建 bucket，不 PUT/DELETE；其他远程主机、跨 bucket、预签名参数均拒绝读取。

```json
{
  "source": "test-certificate.png",
  "certificateType": "BUSINESS_LICENSE",
  "merchantRef": "mer_11111111111111111111111111111111",
  "submissionRef": "scert_22222222222222222222222222222222"
}
```

商户/认证使用 Java 外部引用，不发送数据库自增 id。资质认证用 `qcert_…`；健康证独立测试中的认证引用只用于关联上下文，不表示现有 Java 已接受该材料。

下面是**示意响应，不是实测证照**：

```json
{
  "conclusion": "通过",
  "reasons": ["全部辅助规则通过，最终认证仍须人工复核"],
  "fields": {
    "name": "测试主体", "document_number": "TEST-001", "holder": "测试经营者",
    "address": "测试地址", "business_scope": "食品销售",
    "valid_from": "2026-01-01", "valid_until": "2099-12-31", "long_term": false,
    "issuing_authority": "测试签发机构"
  },
  "confidence": 0.95,
  "rules": [
    {"name":"required_fields","passed":true,"reason":"必填字段齐全"},
    {"name":"validity","passed":true,"reason":"有效期内（到期日当天有效）"},
    {"name":"food_scope","passed":true,"reason":"经营范围含食品相关项目（仅文字提示）"}
  ]
}
```

取文件、OCR、LLM 的失败仅返回脱敏阶段说明，`fields=null`（未成功提取时）、`confidence=0`、`rules=[]`，不会编造 OCR。请求缺必填输入或证照种类非法返回 HTTP 422；合法任务的人工降级返回 HTTP 200 和 `conclusion=需人工`。

## Java 如何调用（后续接入示例）

当前 Java 未改动。未来在现有受控业务入口完成授权、材料解析和访问审计后，可用 JDK 21 `HttpClient` 发送上面的 JSON：

```java
HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:18081/api/v1/verify"))
        .timeout(Duration.ofSeconds(65))
        .header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
        .build();
HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
// 非 200、异常、超时或无法解析均交给现有人工待办；200 也仅保存候选结果，不能形成认证结论。
```

本服务不使用 Java 对外的 `Result<T>` 外壳；返回体由本服务 Pydantic schema 定义，不能直接反序列化成 `AiTaskVO`。服务不持有业务写权限；任何结论均须平台认证审核员最终判断。

## 超时与人工降级

- 单次模型列表核对和单次 LLM 提取各最多 30 秒；SDK 自动重试关闭。
- JSON/结构校验失败最多额外尝试一次；网络失败、模型不可用、超时不重试。
- 从文件读取到规则结论总计最多 60 秒，包含 OCR 等待/模型下载/两次 JSON 尝试。总超时优先，不保证第二次尝试有完整 30 秒。
- 缺配置、文件无法取得、OCR 失败/空文、LLM 失败、低置信度、字段冲突均转人工；缺配置先返回，不执行 OCR/LLM。高置信度下过期、缺必填项、经营范围未识别食品可得到辅助“不通过”。
- 超时后不会继续发起 LLM 或回写结果；Python 线程内正在运行的本地 OCR/文件读取可能自然运行至结束。本次不通过结束任何进程实现强制取消。

## T100 验证记录

2026-11-30，本机 Python 3.12.14。实际安装并固定的主要版本：FastAPI 0.165.0、Pydantic 2.14.4、PaddleOCR 3.4.1、PaddlePaddle 3.3.1、openai 2.54.0、uvicorn 0.55.0、pytest 9.2.0。PaddlePaddle 可真实导入；尚未以真实中文证照初始化模型/识别。

- 单测命令：`python -B -m pytest ai-service/test_verify.py -q -p no:cacheprovider`，最终 **50 passed，0 failed，3.06 秒**。OCR、DeepSeek 均被 mock；JPG/PNG/PDF 的内存解码使用真实 Pillow/pypdfium2，OCR 引擎仍为 mock。
- 在现有 Python 用户包目录安装依赖，未创建虚拟环境。沙箱无法读取该目录，测试和启动使用获准的沙箱外执行；未修改目录权限。
- 本机 uvicorn 启动成功，监听 `127.0.0.1:18081`；本轮启动进程 PID `24720`，按“不结束进程”要求保留运行。真实 `GET /health` 返回 HTTP 200、`{"status":"ok"}`。
- 仓库未找到证照样例图。仅找到 `frontend/src/assets/hero.png`，已查看，是前端抽象图形素材，不是证照；未新增或伪造证照图片。
- 以该现有图片路径及上文的示例外部引用发送真实 HTTP `/api/v1/verify` 请求，HTTP 200，实际返回如下。缺密钥前置降级，未读取图片、未执行 OCR 或 LLM；此记录仅证明 HTTP/Pydantic 降级路径。

```json
{"conclusion":"需人工","reasons":["未配置 DEEPSEEK_API_KEY 或 DEEPSEEK_MODEL，未执行 OCR/LLM"],"fields":null,"confidence":0.0,"rules":[]}
```

**实测未跑，缺密钥**：已检查进程/User/Machine 环境变量、项目现有 `.env` 和当前 Claude Code 配置，未找到 DeepSeek 密钥。须在启动服务的 PowerShell 7 会话通过秘密管理工具设置 `DEEPSEEK_API_KEY`；下次启动服务时继承该环境，再使用获准的本地证照图补测。`DEEPSEEK_MODEL` 启动时已设为 `deepseek-flash`，仅经官方文档核对，账号级 `/models` 和真实 LLM 仍未实测。当前保留运行的进程不会自动获得后来修改的环境变量。

MinIO 仅完成 mock 私有 GET 配置验证，**真实 MinIO 联调待补**，未启动或等待 Docker。三类证照的真实 OCR/LLM 效果均未验证。

全仓（含隐藏/忽略文件，排除 `.git`）不区分大小写搜索两种旧编排库名称，实际命中 **4 行**：`docs/02` 的原方向行、已退出技术行、本任务明确要求新增的移除决策行，以及 `JAVA-CODING-STANDARD.md:58` 的禁止项。`ai-service/` 内 **0 命中**，requirements **0 禁用依赖**。**全仓零命中验收未满足**：既有文档不在本任务允许改写范围，新增移除决策行本身也必然命中，未为凑零篡改原文。

本轮仓库改动仅本目录 4 个文件与 docs/02 决策表 1 行；未修改 Java、前端、根 README、其他文档或 `.gitignore`，未执行 Git 写操作。

agent 自行增加的业务功能/端点/文档：无。实现时自行选定的参数为默认置信度阈值 `0.8`（可配置）及本地读取根目录限制（防止越界读取）；PDF 支持与 10 MiB 上限沿用 Java 现有材料边界，boto3 用于既定私有 S3 读取，未引入额外业务模块。

## T103 实测与 MinIO 落地记录（2026-12-02）

初轮真实样例 OCR → DeepSeek 原生 API → Python 规则及 MinIO 私有读取已跑通；初轮完整验收未通过，原因是 8 个 IT 类因项目 MySQL 不可用报错，另有 3 行既有文档不满足当时扫描口径。以下保留初轮记录；2026-12-02 后续决定、三类样例实测和最新 BLOCKED 状态见本节末尾，不代替独立审查或用户批准。

### 一、提示词要求的工作与结果

#### 环境、秘密与健康检查

- 使用现有 uv 管理的 Python 3.12.14 和现有用户包目录；未新建虚拟环境、测试工程、数据库或分支，未安装或升级依赖。
- 从用户指定配置文件只读取得密钥，仅注入本轮 AI 服务进程环境；未写入项目 `.env`、源码、报告或日志。原文件未修改。
- 原服务 PID 24720 的 `GET http://127.0.0.1:18081/health` 为 HTTP 200、`{"status":"ok"}`。只重启了该 AI 服务以加载秘密和修正后的代码；最终服务 PID 32668，监听地址仍为 `127.0.0.1:18081`。
- 原生地址使用 `https://api.deepseek.com`，账号级 `GET /models` 为 HTTP 200，可用模型包括 `deepseek-flash` 和 `deepseek-v4-pro`；本轮固定使用已列出的 `deepseek-flash`，未自动切换模型。
- 服务仅临时输出 HTTP 客户端 INFO 级的方法、端点及状态码，用于核实原生调用；未启用请求头、请求体、响应原文或访问日志。样例调用期间实际观察到 `GET https://api.deepseek.com/models`、`POST https://api.deepseek.com/chat/completions` 均为 HTTP 200。

#### MinIO 策略 A

- 经用户确认，正式使用 `infra/docker/compose.yaml` 及同目录 `.env`。现有 Compose 已有 MinIO 服务及 `minio-data:/data`，**本轮未改 Compose**，保留原有其他修改。文件 SHA-256 前后均为 `843ab47fa7306f4f011e806549bc68468136b865429dc446b106b9591984e59c`。
- 仅向已有 `.env` 追加缺失项，保留原有 MySQL、Redis 配置字节；MinIO 访问键和秘密键用安全随机数生成，不在此披露。追加项为 `MINIO_IMAGE`、`MINIO_API_HOST_PORT`、`MINIO_CONSOLE_HOST_PORT`、`MINIO_ROOT_USER`、`MINIO_ROOT_PASSWORD`、`MINIO_ENDPOINT`、`MINIO_BUCKET`、`APP_OBJECT_STORAGE_ENDPOINT`、`APP_OBJECT_STORAGE_BUCKET`、`APP_OBJECT_STORAGE_ACCESS_KEY`、`APP_OBJECT_STORAGE_SECRET_KEY`、`APP_OBJECT_STORAGE_REGION`、`SLICE2_REAL_S3_IT`，对象存储参数同时供现有 Python/Java 测试契约使用。
- 默认镜像 `quay.io/minio/minio:RELEASE.2025-09-07T16-13-09Z` 拉取返回 401；没有持续等待，改用本机已有固定版本 `minio/minio:RELEASE.2025-04-08T15-41-24Z`，只修正本轮新追加的镜像项，未覆盖任何任务前已有值。镜像 ID 为 `sha256:8834ae47a2de3509b83e0e70da9369c24bbbc22de42f2a2eddc530eee88acd1b`。
- PowerShell 7 启动命令：`docker compose --project-directory infra/docker -f infra/docker/compose.yaml up -d --no-deps minio`。只创建本任务获准的 MinIO 容器及其 Compose 网络、命名卷，未创建 MySQL、Redis 或其他容器。
- 容器 `food-market-platform-dev-minio-1` 为 healthy；`GET http://127.0.0.1:19000/minio/health/ready` 为 HTTP 200。实际挂载类型是 `volume`，名称 `food-market-platform-dev_minio-data`，容器目标 `/data`，没有项目目录或 Windows 共享目录 bind mount。
- 创建私有桶 `food-market-platform-private`，未配置公开桶策略，匿名访问返回 HTTP 403；API 地址为 `http://127.0.0.1:19000`，控制台端口为 `19001`。
- 用户样例上传后的地址为 `s3://food-market-platform-private/obj_f3704b987d324ad0b90537edd9d3cd21`。使用真实 boto3 GET 与原图做逐字节比对，结果一致；随后使用同一地址调用真实 `/api/v1/verify`，见 R4。该测试对象保留在私有桶内，未删除。

#### 图片来源与真实请求

仓库扫描仅找到 `frontend/src/assets/hero.png`（抽象界面素材，无证照内容），未找到三类证照样例。用户随后提供 `D:\Users\22364\Downloads\business-license-sample.png`：1280×960，187469 B，SHA-256 为 `f100670a4771d25dfef62fa847dddad0c8d802df47be085e74494b1d5dd92392`。图上明确标有“样本”“测试样例・虚构数据・仅供本地测试使用”。**这是用户提供的虚构数据样例，真实的是 OCR 和 API 执行，不是官方证照验真或真实商户效果验证。** 本轮没有自行生成图片，也未复制或修改原图。

初轮已测试营业执照样例。后续用户提供的食品经营许可证、健康证图片也已分别经 MinIO 完成真实核验，三类证照均有样例和实际调用记录；新增两次的脱敏 JSON 与结论见末尾后续跟进记录。本节初轮 R1–R4 使用 `certificateType=BUSINESS_LICENSE` 和既有示例关联引用 `mer_11111111111111111111111111111111`、`scert_22222222222222222222222222222222`，不代表数据库中存在对应商户或提交。

| 请求 | source / 场景 | HTTP / Pydantic | 耗时 | 结论 | 置信度 | 实际执行边界 |
|---|---|---|---|---|---|---|
| R1 | `frontend/src/assets/hero.png`，修正前 | 200 / 通过 | 35.953 s | 需人工 | 0.0 | 真实 OCR 抛异常，未执行 LLM |
| R2 | 用户提供图片的本地绝对路径 | 200 / 通过 | 0.047 s | 需人工 | 0.0 | 被本地根目录限制拒绝，未执行 OCR/LLM |
| R3 | `frontend/src/assets/hero.png`，修正后 | 200 / 通过 | 12.859 s | 需人工 | 0.0 | 真实 OCR 执行完成、文字为空，未执行 LLM |
| R4 | 上述私有 MinIO 对象地址 | 200 / 通过 | 23.828 s | 通过 | 0.8812490701675415 | 真实取对象、OCR、原生 DeepSeek 提取及三条规则均完成 |

以下为本轮各次 HTTP 调用的真实响应；R4 对名称、证号、人员、地址和签发机构做了脱敏，其余值保留实际返回。每次都用服务定义的 `VerifyResponse.model_validate_json` 重新校验成功，没有使用 mock 替代这些调用。

R1：

```json
{"conclusion":"需人工","reasons":["OCR失败，转人工"],"fields":null,"confidence":0.0,"rules":[]}
```

R2：

```json
{"conclusion":"需人工","reasons":["取文件失败，转人工"],"fields":null,"confidence":0.0,"rules":[]}
```

R3：

```json
{"conclusion":"需人工","reasons":["OCR 文字为空"],"fields":null,"confidence":0.0,"rules":[]}
```

R4：

```json
{
  "conclusion": "通过",
  "reasons": ["全部辅助规则通过，最终认证仍须人工复核"],
  "fields": {
    "name": "[已脱敏]",
    "document_number": "[已脱敏]",
    "holder": "[已脱敏]",
    "address": "[已脱敏]",
    "business_scope": "餐饮服务；食品销售；食品经营；企业管理咨询。（依法须经批准的项目，经相关部门批准后方可开展经营活动)",
    "valid_from": "2023-03-15",
    "valid_until": "2043-03-14",
    "long_term": false,
    "issuing_authority": "[已脱敏]"
  },
  "confidence": 0.8812490701675415,
  "rules": [
    {"name": "required_fields", "passed": true, "reason": "必填字段齐全"},
    {"name": "validity", "passed": true, "reason": "有效期内（到期日当天有效）"},
    {"name": "food_scope", "passed": true, "reason": "经营范围含食品相关项目（仅文字提示）"}
  ]
}
```

R4 的 `fields` 来自未 mock 的 `extract_fields`：真实 OCR 文本经原生 `/chat/completions` 返回 JSON，再经 `Extraction` / `CertificateFields` 校验，最后由 Python 规则形成辅助结果。日志只证明实际请求与状态，未记录秘密或完整模型响应。

#### T100 两项保留参数的影响

- 默认 `AI_MIN_CONFIDENCE=0.8` 保留，未调低或移除。R4 最终置信度 `0.8812490701675415` 高于阈值，未把本张规则通过样例转为人工；这不能证明其他证照不存在低分误转人工。
- `AI_LOCAL_FILE_ROOT` 保留为项目根目录。用户 Downloads 图片直接作为本地 source 时被拒绝（R2），是该限制的实际影响；没有放宽根目录、复制原图或绕过检查。相同图经配置私有桶正常读取并完成核验（R4）。
- OCR 异常、取文件失败及 OCR 空文均实际返回“需人工”；低置信度、LLM 失败、超时的既有 mock 单测通过，不冒充本轮真实故障注入。Python 没有业务数据库写权限，本轮未改变认证结论或 Java 接入状态。

#### pytest 与 8 个 IT 类

以下命令均在 PowerShell 7 中使用 README 已指定的 Python 3.12.14 执行。最终修正后运行 `python -B -m pytest ai-service/test_verify.py -q -p no:cacheprovider`：**50 passed，0 failed，6.79 秒**。这些是既有单测，含 mock；与上面的真实 HTTP 记录分开计算。

使用现有 `infra/docker/.env` 在测试子进程中映射 `APP_DB_*`、`APP_REDIS_*`、`APP_OBJECT_STORAGE_*`，启用既有真实 S3 IT 开关，并在 `backend/` 执行 `mvn -B -ntp "-Dtest=*IT" test`。实际耗时 46.79 秒，Maven 退出码 1，**8 个 IT 类、28 个报告项：0 通过、0 断言失败、28 错误、0 跳过**。

| IT 类 | 报告项数 | 通过 | 断言失败 | 错误 |
|---|---:|---:|---:|---:|
| `MySqlConnectionIT` | 1 | 0 | 0 | 1 |
| `IdentityMapperIT` | 2 | 0 | 0 | 2 |
| `Slice0MapperIT` | 1 | 0 | 0 | 1 |
| `OrganizerCertificationCaseIT` | 4 | 0 | 0 | 4 |
| `Slice2MySqlIT` | 1 | 0 | 0 | 1 |
| `Slice0FullStackMySqlIT` | 1 | 0 | 0 | 1 |
| `Slice2RuntimeMySqlIT` | 14 | 0 | 0 | 14 |
| `S3CompatibleObjectStoreIT` | 4 | 0 | 0 | 4 |

项目 MySQL、Redis 容器不存在，`127.0.0.1:13306`、`127.0.0.1:16379` 均未监听；Spring/Flyway 初始化报 `Communications link failure`、`Connection refused`。S3 IT 也被同一数据库前置依赖阻断，**不能据 Python MinIO 联调通过就声称 Java S3 IT 通过**。遵守本轮容器边界，未新建非 MinIO 容器或另建测试数据库。

现有 `Slice0FullStackMySqlIT` 的准备代码会清空 11 张业务表；本轮未向测试子进程提供 `SLICE0_GATE_ROOT_PASSWORD`，且已在数据库连接阶段失败，没有执行测试清表。后续重跑需先明确该现有测试的数据重置边界。

#### 初轮全仓名称扫描与验收差异（后续口径见末尾）

使用不区分大小写的两种禁用编排库名称扫描全仓，包含隐藏、忽略路径，仅排除 `.git`；二进制按工具默认跳过。**代码、requirements 和本 README 均为 0 命中；文档共 4 行，其中只有 1 行是本轮允许的移除决策记录，另外 3 行使文档验收不满足。** 未为凑零删除决策记录，也未越界改其他文档。为保持本 README 的零命中要求，下表列出处与内容摘要，原始命中全文见本轮终端输出及最终交付消息。

| 原始位置 | 类型与内容摘要 | 是否为允许的决策行 |
|---|---|---|
| `docs/02-系统架构与技术决策.md:33` | 文档：既有 AI 服务方向，仍列旧编排技术方向 | 否，保留并报告未满足 |
| `docs/02-系统架构与技术决策.md:37` | 文档：已退出基线清单，含旧 Java 编排库名称 | 否，保留并报告未满足 |
| `docs/02-系统架构与技术决策.md:79` | 文档：2026-11-30 移除旧编排库、改原生直调的决策记录 | 是，保留 |
| `JAVA-CODING-STANDARD.md:58` | 文档：禁止重新引入旧 Java 编排库等技术的规范行 | 否，保留并报告未满足 |

### 二、agent 自行增加的定向修正（用户已确认保留）

没有新增业务功能、端点、抽象层、依赖、图片文件或其他文档；为完成真实联调，作了以下两项未在提示词逐行指定的 Python 修正。用户于 2026-12-02 明确确认两项均保留、不删除；该决定仅覆盖这两项修复，不代表完整验收已通过：

1. `main.py/read_file`：真实 boto3 S3 客户端不支持上下文管理器，诊断实际出现 `TypeError: 'S3' object does not support the context manager protocol`。将 `with client` 改为复用已有 `contextlib.closing(client)`，保留关闭行为；对应两个现有参数化单测改为不提供上下文管理器能力的受限 mock，并断言 `close()`。证据：真实 MinIO GET 与原件逐字节一致，R4 完成；最终 50 个单测全过。**用户确认保留原因：这是真实测试暴露的 boto3 问题，保留 `closing(client)` 修复。**
2. `main.py/read_ocr`：Windows 实测抛出 `NotImplementedError: ConvertPirAttribute2RuntimeAttribute not support [pir::ArrayAttribute<pir::DoubleAttribute>]`，来自 oneDNN 执行器。仅增加 `enable_mkldnn=False` 关闭该 CPU 优化，保留现有 OCR 模型与规则；该参数见 [PaddleOCR 3.4.1 官方参数文档](https://www.paddleocr.ai/v3.4.1/en/version3.x/pipeline_usage/OCR.html)。证据：R3 已真实执行并正确返回空文，R4 真正完成字段提取，总耗时 23.828 秒。CPU 性能在其他材料上尚未验证。**用户确认保留原因：`enable_mkldnn=False` 是当前服务在 Windows 上运行必需的 PaddleOCR 参数。**

本轮实际文件写入仅 `ai-service/main.py`、`ai-service/test_verify.py`、本 README 及已忽略的 `infra/docker/.env`；正常测试产生的 `backend/target` 报告另计。未修改 Java、前端、其他文档、`.gitignore`、原图或密钥来源文件，未回退既有改动、删除文件或执行 Git 写操作。未结束无关进程，最终 AI 服务和 MinIO 保留运行。


### T103 后续跟进（2026-12-02，用户已定）

**当前状态：两张新增样例真实核验已完成；MySQL/IT 为 BLOCKED，已按要求停止后续执行。** 三类证照均有用户提供的样例和真实 `/verify` 调用，不能再将新增两类写成没有图片。所有样例均标有“样本”“测试样例・虚构数据・仅供本地测试使用”；真实的是 OCR、原生 API 和规则执行，不代表官方验真。

#### 一、提示词要求的工作

- 两项修复已由用户明确确认保留，保留理由已补入上面的“用户已确认保留”小节：S3 关闭方式修复真实 boto3 问题；关闭 oneDNN 的参数是当前 Windows 服务运行所必需。本轮未再修改 Python 实现或测试代码。
- `docs/02-系统架构与技术决策.md:33` 已按用户提供原文完整替换为 PaddleOCR、DeepSeek 原生直调的新方向；`:37`、`:79` 和 `JAVA-CODING-STANDARD.md:58` 原样保留。仅修改该文档一行，未修改其他文档。
- 修改后再次全仓扫描两种旧编排库名称（不区分大小写，含隐藏/忽略路径，仅排除 `.git`，二进制按工具默认跳过）：代码、requirements、本 README 仍为 0 命中。文档仍为 4 行，逐行列于下表。用户本轮明确要求保留这些文字，因此初轮“另三行不满足”的记录是历史口径，不再将这四行列为本轮待删除项；原始命中全文见终端与本轮最终报告。

| 命中位置 | 本轮内容与处置 | 是否为移除决策记录 |
|---|---|---|
| `docs/02-系统架构与技术决策.md:33` | 新服务方向，显式声明不使用两种旧编排库；按用户指定原文更新 | 否，用户本轮要求保留该声明 |
| `docs/02-系统架构与技术决策.md:37` | 已退出基线清单；原样保留 | 否，用户本轮要求保留 |
| `docs/02-系统架构与技术决策.md:79` | 2026-11-30 移除决策；原样保留 | 是，用户本轮要求保留 |
| `JAVA-CODING-STANDARD.md:58` | 禁止重新引入项；原样保留 | 否，用户本轮要求保留 |

新增图片来源均为用户指定目录 `ai-service/test/`，未创建、复制或修改图片。健康检查确认 AI `/health` 返回 HTTP 200、`{"status":"ok"}`，MinIO ready 返回 HTTP 200。每张图仅实际调用一次 `/api/v1/verify`，采用下表对应 `certificateType`、示例 `merchantRef=mer_11111111111111111111111111111111`、`submissionRef=qcert_22222222222222222222222222222222`。两张图均实际上传至既有私有桶，并通过真实 GET 与本地图逐字节比对一致；测试对象保留，未删除。

| 请求 | 用户样例 / certificateType | 尺寸 / 大小 | MinIO 地址 | HTTP / Pydantic | 耗时 | 结论 / 置信度 |
|---|---|---|---|---|---|---|
| R5 | `ai-service/test/food-business-license-sample.png` / `FOOD_BUSINESS_LICENSE` | 1280×960 / 177347 B | `s3://food-market-platform-private/obj_edeca18ad9ca4393bb347ebb6ee94d75` | 200 / 通过 | 26.890 s | 通过 / 0.95 |
| R6 | `ai-service/test/health-certificate-sample.png` / `HEALTH_CERTIFICATE` | 960×1280 / 143285 B | `s3://food-market-platform-private/obj_c223cf0e2e794d19a4cab2759c1f3c47` | 200 / 通过 | 22.203 s | 通过 / 0.95 |

R5 图 SHA-256：`d3359d806d3b59e897e694884c4d1a08b35cd11ca7f9c9c50ecc8c50abfdd6dc`；R6 图 SHA-256：`b3865c0db4bd56932f1b121103937a6c0b9f2e0ebf8333176cecedd847e3f439`。

两次调用均使用真实 PaddleOCR、现有 `deepseek-flash` 原生字段提取及 Python 规则，没有 mock。服务 HTTP 客户端日志实际观察到各一次 `/models` 和 `/chat/completions`，共两次 GET、两次 POST，均为 HTTP 200；没有记录密钥、完整认证头或模型响应原文。每次返回均再次通过 `VerifyResponse.model_validate_json`，字段 JSON 已由服务的提取 schema 校验。

R5 真实响应脱敏版：

```json
{
  "conclusion": "通过",
  "reasons": ["全部辅助规则通过，最终认证仍须人工复核"],
  "fields": {
    "name": "[已脱敏]",
    "document_number": "[已脱敏]",
    "holder": "[已脱敏]",
    "address": "[已脱敏]",
    "business_scope": "热食类食品制售；冷食类食品制售；自制饮品制售（不含使用自动设备现制现售）；预包装食品销售（不含冷藏冷冻食品）",
    "valid_from": "2023-03-15",
    "valid_until": "2028-03-14",
    "long_term": false,
    "issuing_authority": "[已脱敏]"
  },
  "confidence": 0.95,
  "rules": [
    {"name":"required_fields","passed":true,"reason":"必填字段齐全"},
    {"name":"validity","passed":true,"reason":"有效期内（到期日当天有效）"},
    {"name":"food_scope","passed":true,"reason":"经营范围含食品相关项目（仅文字提示）"}
  ]
}
```

R6 真实响应脱敏版：

```json
{
  "conclusion": "通过",
  "reasons": ["全部辅助规则通过，最终认证仍须人工复核"],
  "fields": {
    "name": "[已脱敏]",
    "document_number": "[已脱敏]",
    "holder": null,
    "address": null,
    "business_scope": null,
    "valid_from": "2026-01-15",
    "valid_until": "2027-01-14",
    "long_term": false,
    "issuing_authority": "[已脱敏]"
  },
  "confidence": 0.95,
  "rules": [
    {"name":"required_fields","passed":true,"reason":"必填字段齐全"},
    {"name":"validity","passed":true,"reason":"有效期内（到期日当天有效）"},
    {"name":"food_scope","passed":true,"reason":"健康证不适用经营范围规则"}
  ]
}
```

三类样例结论汇总：营业执照初轮 R4 为“通过 / 0.8812490701675415”，本轮食品经营许可证 R5、健康证 R6 均为“通过 / 0.95”。默认阈值 0.8、本地根目录限制均未改动，本轮两张图未因低置信度被转人工；没有直接修改业务认证结论。

#### MySQL 启动与 IT 阻塞

按用户要求，仅使用现有 Compose 执行以下 **PowerShell 7** 命令，没有使用会创建容器的启动方式：

```powershell
docker compose --project-directory infra/docker -f infra/docker/compose.yaml start mysql
```

命令退出码为 0、无输出，但随后只读核对 `compose ps -a -q mysql` 返回 **0 个项目 MySQL 容器**，`127.0.0.1:13306` 未监听，MySQL 实际未启动且不可连接。现有 Compose 服务定义不等于已存在容器；在本轮“不得新建容器”的边界下不能补建，故标记 **BLOCKED**，立即停止后续测试，仅记录结果。

**本轮 8 个 IT 类未重跑；通过数、失败数、错误数均为“不适用（未执行）”，不能填零来表示成功。** 上面的“0 通过、0 断言失败、28 错误”仅为初轮历史结果，不作为本轮重跑结果。没有执行清表、创建数据库或绕过测试前置条件。本轮未修改代码，不额外重复 pytest；初轮修正后的 50 passed 也仅作为历史记录保留。

受保护文件 SHA-256 前后保持一致：`infra/docker/compose.yaml` 为 `843ab47fa7306f4f011e806549bc68468136b865429dc446b106b9591984e59c`，`infra/docker/.env` 为 `e7d5651daaef571fe75c9f3ef818845da1ec4d3769e27e52bbd1ada44ba5c0cf`。未创建新容器，未修改秘密文件，未重新将密钥写入任何文件或日志。

#### 二、agent 自己加的

本轮没有自行增加功能、修复、端点、依赖或新文档文件。仅按本次指令更新本 README 和架构文档第 33 行，保留所有无关既有改动；未修改 Java、前端、`.gitignore`、Compose 或 `.env`，未执行 Git 写操作。前轮两项修复现已取得用户明确保留决定，不再处于待用户选择状态。
