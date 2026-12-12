# 面向浙江省食品类美食市集的多租户商户准入、智能资质核验与现场履约管理平台

## 1. 项目正式名称

面向浙江省食品类美食市集的多租户商户准入、智能资质核验与现场履约管理平台。

## 2. 项目简介

这是个人学习型MVP，面向浙江省食品类美食市集，当前目标是按照企业软件流程逐步建立可追踪、可验证的工程基础。

当前后端已实现 Slice 0—2；前端仅实现 Slice 0，契约仍待修复；Python AI Service 尚未建立。集成验收结果与实现进度分别记录，不将代码已实现视为全部验收通过。

## 3. 当前阶段与工程状态

- 阶段1需求收敛已完成。
- 阶段2架构与详细设计已完成。
- 阶段3工程初始化已完成并正式收口。
- 当前已进入阶段4“迭代开发”。
- 后端 Slice 0—2 已实现（对应提交 `d686f39`、`22142e8`）；当前采用路线 A，先补前端与修缺陷，再进入 Slice 3。

## 4. 当前技术栈

- 后端：Java 21、Spring Boot 3.5.16、Spring MVC、Spring Security、JWT Access/Refresh、MyBatis/MyBatis-Plus 3.5.17、Flyway、MySQL、Maven。
- 前端：Vue 3.5.41、JavaScript、Vite 8.2.0、`@vitejs/plugin-vue` 6.0.8、npm。
- 前端继续使用JavaScript，不使用TypeScript；Slice 0已包含路由配置、认证状态、API客户端及身份、组织、活动授权、通知待办和审计相关页面；本地开发依赖已接入MySQL和Redis，Redis仅提供可失效、可重建热点缓存基础连接能力，尚未实现业务缓存。
- Slice 0已完成Spring Security下的JWT Access/Refresh认证、Refresh Token的MySQL轮换与撤销事实、Cookie/CSRF边界及基于MySQL正式事实的受控授权；Redis不承载登录状态或服务端会话。

## 5. 目录结构

```text
backend/
frontend/
docs/
archive/
infra/
```

## 6. 当前已验证环境

以下为当前已验证环境，不代表所有环境的永久最低版本：

- Windows CMD或PowerShell。
- Git 2.54.0.windows.1。
- JDK/Javac 21.0.11。
- Maven 3.6.3。
- Node.js 22.13.0。
- npm 10.9.2。

## 7. 后端构建、测试和启动

后端目录为`backend/`，Maven坐标为`com.zcx:food-market-platform-backend:0.0.1-SNAPSHOT`，Java根包为`com.zcx`，主启动类为`FoodMarketPlatformApplication`。当前后端已实现 Slice 0—2，包含身份与租户基础、主办组织认证、市集三轴生命周期、活动期公开及商户双认证，配套 OpenAPI、Flyway V1—V9 和测试；不表示真实依赖集成验收已经全部通过。

### 7.1 基础验证

以下命令适用于PowerShell 7；从项目根目录进入`backend/`后执行：

```powershell
Set-Location backend
mvn -B -ntp test
mvn -B -ntp package
```

- `mvn -B -ntp test`成功的判据为`BUILD SUCCESS`，且测试零failure、零error。
- `mvn -B -ntp package`成功的判据为`BUILD SUCCESS`，且测试零failure、零error。

### 7.2 local profile环境变量与启动

启动或执行local profile集成测试前，先按第9节启动Docker本地依赖，并在同一个PowerShell 7会话中设置以下后端连接变量：

```powershell
$env:APP_DB_URL = 'jdbc:mysql://127.0.0.1:13306/<本地MYSQL_DATABASE>'
$env:APP_DB_USERNAME = '<本地MYSQL_USER>'
$env:APP_DB_PASSWORD = '<本地MYSQL_PASSWORD>'
$env:APP_REDIS_HOST = '127.0.0.1'
$env:APP_REDIS_PORT = '16379'
$env:APP_REDIS_PASSWORD = '<本地REDIS_PASSWORD>'
```

其中`<本地MYSQL_DATABASE>`、`<本地MYSQL_USER>`、`<本地MYSQL_PASSWORD>`和`<本地REDIS_PASSWORD>`应与本地`infra/docker/.env`中自行设置的对应值一致；README不提供真实凭据。

在已设置上述变量的PowerShell 7会话中，进入`backend/`后按以下方式启动：

```powershell
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

- 启动成功至少应观察到日志表明`local` profile已激活、Tomcat已成功启动，以及`Started FoodMarketPlatformApplication`。
- 当前根路径未映射，可能返回 404；业务接口位于 `/api/v1`。
- 使用`Ctrl+C`正常退出应用，并释放应用监听端口。

### 7.3 MySQL集成验证

`MySqlConnectionIT`验证Spring local配置可以连接项目Docker MySQL，并验证Flyway V1已创建`user_account`、`business_role`和`account_role`三张表及五个固定业务角色。它需要`APP_DB_URL`、`APP_DB_USERNAME`和`APP_DB_PASSWORD`。

在已设置第7.2节变量、且Docker MySQL正常运行时，于`backend/`目录执行：

```powershell
mvn -B -ntp -Dtest=MySqlConnectionIT test
```

成功判据为`BUILD SUCCESS`、`MySqlConnectionIT`通过、零failure和零error，且数据库连接、三张表和五个固定业务角色的验证均成功。

### 7.4 Identity Mapper集成验证

`IdentityMapperIT`在真实MySQL上验证Spring Boot、Flyway、MyBatis-Plus、三个Identity Mapper和对应持久化对象可以按V1映射读取。它使用只读查询，不修改已有数据；实际验证结果以测试命令输出为准。

在已设置第7.2节数据库变量、且Docker MySQL正常运行时，于`backend/`目录执行：

```powershell
mvn -B -ntp -Dtest=IdentityMapperIT test
```

成功判据为`BUILD SUCCESS`、`IdentityMapperIT`通过、零failure和零error，且三个Mapper可创建、三张表可读取、五个固定业务角色及关键字段映射正确。

Redis当前仅保留普通访问和后续热点缓存所需的基础连接能力；尚未实现业务缓存key、TTL、`@Cacheable`或缓存专项测试。

## 8. 前端安装、构建和启动

前端目录为`frontend/`，npm包名为`food-market-platform-frontend`，仅实现 Slice 0 页面，契约待修复；Slice 1—2 前端尚未实现。

从项目根目录执行：

```cmd
cd frontend
npm ci --no-audit --no-fund
npm run build
npm run dev -- --host 127.0.0.1 --port 5173 --strictPort
```

- `npm ci`依据已提交的`package-lock.json`进行可复现依赖安装。
- 开发服务器启动后，浏览器访问`http://127.0.0.1:5173/`。
- 使用`Ctrl+C`终止前端开发服务器。

## 9. Docker本地依赖、配置与敏感信息边界

项目本地依赖为 MySQL、Redis 和 MinIO，Compose文件位于`infra/docker/compose.yaml`。项目MySQL使用`127.0.0.1:13306 -> 3306`，不是宿主机原有3306；项目Redis使用`127.0.0.1:16379 -> 6379`，不依赖宿主机6379。不要为了本项目停止用户本机原有MySQL。

以下命令适用于PowerShell 7；从项目根目录执行：

```powershell
Set-Location infra/docker
Copy-Item .env.example .env
docker compose up -d
docker compose ps
docker compose stop
```

- `infra/docker/.env.example`是变量模板，只提供安全占位值；新环境必须先复制为`infra/docker/.env`，再按模板填写本地开发值。
- `.env`仅用于本地开发，已被Git忽略，严禁提交；README不得填写真实密码、Token、密钥或其他真实凭据。
- `docker compose up -d`启动本地依赖，`docker compose ps`查看 MySQL、Redis 和 MinIO 状态，`docker compose stop`安全停止本地依赖，不删除MySQL数据卷。
- Compose变量为`MYSQL_HOST_PORT`、`MYSQL_ROOT_PASSWORD`、`MYSQL_DATABASE`、`MYSQL_USER`、`MYSQL_PASSWORD`、`REDIS_HOST_PORT`、`REDIS_PASSWORD`及模板中的 `MINIO_*`，用于启动 Docker 中的 MySQL、Redis 和 MinIO；MinIO API/控制台默认映射 `127.0.0.1:19000/19001`。
- 后端应用和集成测试使用第7.2节的`APP_DB_*`、`APP_REDIS_*`变量连接这些本地依赖；它们与Compose变量用途不同，用户名、密码和数据库名应与本地`infra/docker/.env`中自行设置的对应值一致。

MinIO API/控制台默认仅绑定 `127.0.0.1:19000/19001`。在现有 `infra/docker/.env` 补入模板中的 `MINIO_*` 凭据后启动；不覆盖已有 `.env`。通过控制台创建 `food-market-platform-private` 私有 bucket，再在运行后端/测试的 PowerShell 7 会话中注入对应 `APP_OBJECT_STORAGE_*`。Compose 不会自动向宿主进程导出这些变量；镜像拉取、启动和真实 S3 读写以实际验证为准。

`backend/target/`、`frontend/node_modules/`和`frontend/dist/`属于可重新生成内容，不得提交Git。

本README不新增架构决定、业务需求或部署方案。

## 10. 当前尚未实现的内容

- Slice 3—5 的活动准入、现场履约、归档等业务能力；Slice 1—2 前端与 Slice 0 前端契约修复。
- Redis业务热点缓存实现和专项测试；Redis当前仍不得承载登录状态、正式业务事实、审计、限流或幂等事实源。
- MinIO 真实环境联调（S3 后端与 Compose 编排已具备，启动、私有 bucket 创建和真实读写仍须验证）；Python AI Service 及其受控 Java↔Python 集成。
- Slice 1及后续前后端业务联调和对应E2E验证。
- Nginx和部署配置。

不得在README中增加时间计划、完成日期、未经批准的技术选择或业务能力。
