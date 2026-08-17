# 面向浙江省食品类美食市集的多租户商户准入、智能资质核验与现场履约管理平台

## 1. 项目正式名称

面向浙江省食品类美食市集的多租户商户准入、智能资质核验与现场履约管理平台。

## 2. 项目简介

这是个人学习型MVP，面向浙江省食品类美食市集，当前目标是按照企业软件流程逐步建立可追踪、可验证的工程基础。

当前工程不宣称已经具备任何业务功能。

## 3. 当前阶段与工程状态

- 阶段1需求收敛已完成。
- 阶段2架构与详细设计已完成。
- 阶段3工程初始化已完成并正式收口。
- 当前已进入阶段4“迭代开发”。
- 当前尚未实现正式业务功能，尚未开始正式业务闭环实现。

## 4. 当前技术栈

- 后端：Java 21、Spring Boot 3.5.16、Spring MVC、Spring Security、JWT Access/Refresh、MyBatis/MyBatis-Plus 3.5.17、Flyway、MySQL、Maven。
- 前端：Vue 3.5.41、JavaScript、Vite 8.2.0、`@vitejs/plugin-vue` 6.0.8、npm。
- 前端继续使用JavaScript，不使用TypeScript；Slice 0已包含路由配置、认证状态、API客户端及身份、组织、活动授权、通知待办和审计相关页面；本地开发依赖已接入MySQL和Redis，Redis仅提供可失效、可重建热点缓存基础连接能力，尚未实现业务缓存。
- Slice 0已完成Spring Security下的JWT Access/Refresh认证、Refresh Token的MySQL轮换与撤销事实、Cookie/CSRF边界及基于MySQL正式事实的受控授权；Redis不承载登录状态或服务端会话。

## 5. 目录结构

```text
backend/
frontend/
需求分析/
架构与详细设计/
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

后端目录为`backend/`，Maven坐标为`com.zcx:food-market-platform-backend:0.0.1-SNAPSHOT`，Java根包为`com.zcx`，主启动类为`FoodMarketPlatformApplication`。当前已完成Slice 0“平台、身份与租户基础”后端实现，包含认证与当前上下文、组织成员、活动授权、逐场审核责任指定、系统内通知与待办、资源限定审计历史，以及对应OpenAPI和测试。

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
- 当前访问根路径可能返回404，这是尚无业务接口时的预期结果。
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

前端目录为`frontend/`，npm包名为`food-market-platform-frontend`，当前只保留Vite官方Vue演示模板。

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

项目本地依赖为MySQL和Redis，Compose文件位于`infra/docker/compose.yaml`。项目MySQL使用`127.0.0.1:13306 -> 3306`，不是宿主机原有3306；项目Redis使用`127.0.0.1:16379 -> 6379`，不依赖宿主机6379。不要为了本项目停止用户本机原有MySQL。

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
- `docker compose up -d`启动本地依赖，`docker compose ps`查看MySQL和Redis状态，`docker compose stop`安全停止本地依赖，不删除MySQL数据卷。
- Compose变量为`MYSQL_HOST_PORT`、`MYSQL_ROOT_PASSWORD`、`MYSQL_DATABASE`、`MYSQL_USER`、`MYSQL_PASSWORD`、`REDIS_HOST_PORT`和`REDIS_PASSWORD`，用于启动Docker中的MySQL和Redis。
- 后端应用和集成测试使用第7.2节的`APP_DB_*`、`APP_REDIS_*`变量连接这些本地依赖；它们与Compose变量用途不同，用户名、密码和数据库名应与本地`infra/docker/.env`中自行设置的对应值一致。

`backend/target/`、`frontend/node_modules/`和`frontend/dist/`属于可重新生成内容，不得提交Git。

本README不新增架构决定、业务需求或部署方案。

## 10. 当前尚未实现的内容

- Slice 1及后续业务切片中的主办组织认证、市集现实生命周期、商户认证、活动准入、现场履约、归档等业务能力；具体范围以已批准实施设计和后续切片门禁为准。
- Redis业务热点缓存实现和专项测试；Redis当前仍不得承载登录状态、正式业务事实、审计、限流或幂等事实源。
- MinIO/S3对象存储、Python AI Service及其受控Java↔Python集成。
- Slice 1及后续前后端业务联调和对应E2E验证。
- Nginx和部署配置。

不得在README中增加时间计划、完成日期、未经批准的技术选择或业务能力。
