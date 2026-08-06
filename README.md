# 面向浙江省食品类美食市集的多租户商户准入、智能资质核验与现场履约管理平台

## 1. 项目正式名称

面向浙江省食品类美食市集的多租户商户准入、智能资质核验与现场履约管理平台。

## 2. 项目简介

这是个人学习型MVP，面向浙江省食品类美食市集，当前目标是按照企业软件流程逐步建立可追踪、可验证的工程基础。

当前工程不宣称已经具备任何业务功能。

## 3. 当前阶段与工程状态

- 阶段1需求收敛已完成。
- 阶段2架构与详细设计已完成。
- 当前处于阶段3工程初始化。
- 当前已完成Git基线、后端最小骨架和前端最小骨架。
- 尚未进入业务模块开发。

## 4. 当前技术栈

- 后端：Java 21、Spring Boot 4.1.0、Maven。
- 前端：Vue 3.5.41、JavaScript、Vite 8.2.0、`@vitejs/plugin-vue` 6.0.8、npm。
- 当前不使用TypeScript、Vue Router、Pinia、数据库或业务接口。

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

后端目录为`backend/`，Maven坐标为`com.zcx:food-market-platform-backend:0.0.1-SNAPSHOT`，Java根包为`com.zcx`，主启动类为`FoodMarketPlatformApplication`。当前只有最小启动骨架和上下文加载测试。

从项目根目录执行：

```cmd
cd backend
mvn -B -ntp clean verify
java -jar target/food-market-platform-backend-0.0.1-SNAPSHOT.jar --server.address=127.0.0.1 --server.port=8080
```

- `mvn -B -ntp clean verify`会执行后端编译和当前自动测试。
- 当前尚无业务Controller或业务接口。
- 服务启动成功以日志出现`Started FoodMarketPlatformApplication`为准。
- 当前访问根路径可能返回404，这是尚无业务接口时的预期结果。
- 使用`Ctrl+C`终止本地后端服务。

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

## 9. 配置与敏感信息边界

当前最小工程骨架尚不需要项目级环境变量，因此根目录当前没有`.env.example`。

后续引入数据库、文件存储或AI适配器时，再根据真实配置项建立只包含安全占位值的配置模板。

`.env`、密码、Token、密钥和真实连接信息不得提交Git。

`backend/target/`、`frontend/node_modules/`和`frontend/dist/`属于可重新生成内容，不得提交Git。

本README不新增架构决定、业务需求或部署方案。

## 10. 当前尚未实现的内容

- 数据库连接和数据库迁移。
- OpenAPI。
- Spring Security、服务端会话和安全Cookie。
- 业务模块和业务接口。
- Vue Router、Pinia、API客户端和业务页面。
- 前后端联调。
- Docker、基础CI、Nginx和部署配置。

不得在README中增加时间计划、完成日期、未经批准的技术选择或业务能力。
