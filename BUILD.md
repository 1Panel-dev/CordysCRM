# 构建过程说明

本项目包含多个模块，构建分为基础配置安装、后端构建、前端构建和整体打包四个部分。

---

## 🔧 1. 安装基础 POM

该命令会将 `parent pom` 安装到本地 Maven 仓库，使其他外部子工程可以获取最新的 `<properties>` 配置。

```bash
# 如果遇到网络问题，可以使用阿里云镜像加速
./mvnw install -N
```
 这是多模块项目的必要步骤，确保所有子模块能正确继承父POM的配置。
---

## 🖥️ 2. 后端构建

执行以下命令构建后端模块（如 `backend` 中的 `framework`、`crm`、`app` 等）并安装到本地仓库：

```bash
./mvnw clean install -DskipTests -DskipAntRunForJenkins --file backend/pom.xml
```

> ✅ 参数说明：
>
> * `-DskipTests`: 跳过测试用例执行。
> * `-DskipAntRunForJenkins`: 跳过 Jenkins 使用的 Ant 任务。

---

## 💻 3. 前端构建

前端构建请参考 [`/frontend/REDEME.md`](./frontend/REDEME.md) 中的具体说明！

> 📌 提示：确保运行环境已正确安装 Node.js 和依赖环境!

---

## 📦 4. 整体打包

使用以下命令进行完整的构建与打包：

```bash
./mvnw clean package
```
> ✅ 备注：
> mvnw 为项目自带打包工具，也可使用本地部署的 mvn

## 5. 构建内置 AI 的开源镜像

CRM 后端直接包含 AI 和 API Key，无需引入 XPack。使用内置服务时，先在相邻的 MCP Server 和 Cockpit 工程生成运行文件。Cockpit 使用 Node.js 26.12.1 及以上的 26.x 版本和 npm 12，CRM 后端和 MCP 使用 JDK 21。以下命令在 CRM 仓库根目录执行，构建目录应为干净的检出。

```bash
(cd ../CordysCRM-mcp-server && ./mvnw clean package -DskipTests)
(cd ../CordysCRM-cockpit && npm ci --ignore-scripts && npm test)
mkdir -p installer/mcp installer/cockpit
cp ../CordysCRM-mcp-server/target/cordys-crm-mcp-server-*.jar installer/mcp/cordys-crm-mcp-server.jar
cp -R ../CordysCRM-cockpit/bundle ../CordysCRM-cockpit/skills installer/cockpit/
docker build -f installer/Dockerfile -t cordys-crm:local .
```

只打包 Cockpit 的 `bundle` 和 `skills`。开发页、`.env` 和本地密钥不进入镜像。独立部署时，CRM 用 `CORDYS_CRM_COCKPIT` 指向 Cockpit，Cockpit 用 `CORDYS_CRM_URL` 和 `CORDYS_MCP_URL` 指向 CRM 与 MCP。使用自定义 MCP 接口排除列表的环境需合并新版默认排除项，避免把模型和密钥管理接口作为工具提供。
