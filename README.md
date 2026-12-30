<h1 align="center">Cordys CRM</h1>
<h3 align="center">新一代的开源 AI CRM 系统</h3>
<p align="center">
  <a href="https://trendshift.io/repositories/15469" target="_blank"><img src="https://trendshift.io/api/badge/repositories/15469" alt="1Panel-dev%2FCordysCRM | Trendshift" style="width: 240px; height: auto;" /></a>
</p>
<p align="center">
  <a href="https://github.com/1Panel-dev/CordysCRM/releases"><img src="https://img.shields.io/github/v/release/1Panel-dev/CordysCRM" alt="Latest release"></a>
  <a href="https://github.com/1Panel-dev/CordysCRM"><img src="https://img.shields.io/github/stars/1Panel-dev/CordysCRM?color=%231890FF&style=flat-square" alt="Stars"></a>    
  <a href="https://hub.docker.com/r/1panel/cordys-crm"><img src="https://img.shields.io/docker/pulls/1panel/cordys-crm?label=downloads" alt="Download"></a><br/>
</p>

<hr/>

## 什么是 Cordys CRM？

**Cordys CRM** 是新一代的开源 AI CRM 系统，是集信息化、数字化、智能化于一体的「客户关系管理系统」，由 [飞致云](https://fit2cloud.com/) 匠心出品。

<img alt="Cordys CRM Overview" src="https://cordys.cn/images/cordyscrm-202612.png" />

## 核心优势

- **灵活配置 · 高效协同**：现代化架构，操作简洁流畅；精细权限与模块化配置，无缝集成主流办公平台，赋能团队高效协同；
- **安全自主 · 深度可控**：为私有化部署而生，数据100%自主可控；开放API与标准接口，支持深度集成与定制开发，筑牢安全与发展基石；
- **智能 BI · 决策赋能**：深度融合 DataEase 分析引擎，销售数据可视化呈现；支持自助探索与实时洞察，驱动精准决策与业绩增长；
- **AI 赋能 · 智能提效**：全面开放 MCP Server，内置 Agent Harness 架构，持续迭代 Skills 技能，让 AI 深入销售每个环节。

## AI 与 API Key

开源版可使用 AI 对话、模型配置、术语库、MCP 和个人 API Key。CRM 不限制个人密钥数量或每日 API 调用次数。用户权限、组织范围、密钥有效期和模型提供方的配额仍然生效。

- 在个人中心配置个人模型和 API Key。管理员可在系统设置中维护组织模型和术语。外部部署需配置 Cockpit 和 MCP 服务，内置模式默认连接同一容器内的服务。
- 从使用 XPack 的版本升级时，请同步更新扩展或移除旧扩展，避免重复注册控制器。原有会话、模型、个人选模偏好和密钥继续保留。
- 升级前请先停止所有旧版 CRM 实例，并备份数据库。[清理迁移](backend/crm/src/main/resources/migration/1.10.3/ddl/V1.10.3_5__remove_agent_tasks_and_model_strategy.sql) 会删除模型路由策略、全局任务、任务执行记录、行动建议和行动审批这五张表及相关 Quartz 作业。旧 AI 工作台及以上功能的接口同步下线。
- 默认配置下，Flyway 会在 CRM 主库清理调度记录。如果 `spring.datasource.quartz.url` 指向独立的调度库，请在停机期间备份该库，并在该库单独执行上述迁移中的 `DELETE` 语句，跳过末尾的 `DROP TABLE`。
- 升级时执行 [术语发现迁移](backend/crm/src/main/resources/migration/1.10.3/ddl/V1.10.3_3__agent_term_discovery_scope.sql)。单组织实例自动关联历史候选术语。多组织实例保留原有归属，未标明组织的候选术语在确认归属前不会展示。
- 首次主动对话时，若本人没有密钥，CRM 会初始化一把个人密钥。停用或过期的密钥不会被自动替换。

### Agent 接口升级

升级时同步更新 CRM、Web、移动端、Cockpit 和 MCP，并重启 MCP 重新加载 OpenAPI。自行对接的客户端请根据 `/v3/api-docs` 刷新操作标识和请求结构。历史客户端可继续使用下表的旧查询和提交路径。旧版 GET 写操作已停用。

| 用途 | 当前调用 | 兼容说明 |
| --- | --- | --- |
| 个人模型 | `/agent-personal-model/*` | 原前缀为 `/user-model` |
| 上传对话附件 | `POST /agent/chat/attachments` | 兼容 `/agent/chat/file/upload`，文件字段仍为 `files` |
| 回复追问或确认操作 | `POST /agent/chat/interactions/{interactionId}/response` | 兼容 `/agent/confirm/{dialogId}`。回执的 `dialogId` 必须匹配，`expired` 表示明确失效 |
| 取消运行 | `POST /agent/chat/cancel` | 用 `requestId` 补查原请求，已知运行时传 `runId`，兼容旧字段 `sessionId` |
| 模型和术语启停 | `PUT /{资源}/status/{id}`，请求体为 `{"enable":true}` 或 `{"enable":false}` | 替换原 GET 切换接口。重复提交同一状态不会反转 |
| 删除资源 | `DELETE /{资源}/delete/{id}` | 沿用对应资源的删除路径 |
| 忽略发现词 | `POST /agent-term-discovery/ignore/{id}` | 原 GET 改为 POST |

对话未指定模型时，优先使用当前用户的有效选模偏好。没有有效偏好时，使用当前组织中创建最早的可用系统模型。运行提交后，断线恢复使用原请求号，避免重复发起业务操作。

## 快速开始

### 安装部署

准备一台 Linux 服务器，安装好 [Docker](https://docs.docker.com/get-docker/) 后，执行以下一键安装脚本。

```bash
docker run -d \
  --name cordys-crm \
  --restart unless-stopped \
  -p 8081:8081 \
  -p 8082:8082 \
  -v ~/cordys:/opt/cordys \
  1panel/cordys-crm
```

你也可以通过 [1Panel 应用商店](https://docs.fit2cloud.com/cordys/installation/1panel_installtion/) 来安装部署 Cordys CRM。

在无法联网的环境中，还可以通过 [离线安装包](https://docs.fit2cloud.com/cordys/installation/offline_installtion/) 来安装部署 Cordys CRM。

### 访问方式

- 在浏览器中打开: http://<你的服务器IP>:8081/
- 用户名: `admin`
- 密码: `CordysCRM`

### 联系我们

安装完成后，可以参考 [在线文档](https://docs.fit2cloud.com/cordys/) 来使用 Cordys CRM。

你可以通过下方的微信交流群，与 Cordys CRM 开源项目组进行交流和反馈。

<image height="150px" width="150px" alt="Cordys CRM QRCode" src="https://github.com/user-attachments/assets/a8ee0c57-1d2f-431e-bc3a-41804ae93f44" />

## UI 展示

<table style="border-collapse: collapse; border: 1px solid black;">
  <tr>
    <td style="padding: 5px;background-color:#fff;"><img src= "https://resource.fit2cloud.com/1panel/cordys-crm/img/setting.png" alt="Settings" /></td>
    <td style="padding: 5px;background-color:#fff;"><img src= "https://resource.fit2cloud.com/1panel/cordys-crm/img/rbac.png" alt="RBAC" /></td>
  </tr>
  <tr>
    <td style="padding: 5px;background-color:#fff;"><img src= "https://resource.fit2cloud.com/1panel/cordys-crm/img/opportunity.png" alt="Opportunity List" /></td>
    <td style="padding: 5px;background-color:#fff;"><img src= "https://resource.fit2cloud.com/1panel/cordys-crm/img/opportunity-detail.png" alt="Opportunity Detail" /></td>
  </tr>
  <tr>
    <td style="padding: 5px;background-color:#fff;"><img src= "https://resource.fit2cloud.com/1panel/cordys-crm/img/bi.png" alt="BI" /></td>
    <td style="padding: 5px;background-color:#fff;"><img src= "https://cordys.cn/images/blog/cordys-25.png" alt="WorkBuddy集成" /></td>
  </tr>  
</table>

## Roadmap

- [x] 2026.12：[首个 LTS 版本发布！](https://github.com/1Panel-dev/CordysCRM/releases/tag/v1.10.0-lts)
- [x] 2026.09：[v1.9.0 内置 Agent Harness](https://github.com/1Panel-dev/CordysCRM/releases/tag/v1.9.0)
- [x] 2026.07：[Cordys x WorkBuddy：飞致云 AI CRM 案例发布](https://cordys.cn/blog/fit2cloud-ai-crm-case-study.html) 
- [x] 2026.06: Cordys CRM 下载量突破 30 万次
- [x] 2026.05.29：[v1.7.0 新增审批流、审批记录功能](https://github.com/1Panel-dev/CordysCRM/releases/tag/v1.7.0) 发布
- [x] 2026.03.26：[v1.6.0 新增订单模块、计算组件函数功能增强](https://github.com/1Panel-dev/CordysCRM/releases/tag/v1.6.0) 发布
- [x] 2026.03.11：[Cordys CRM Skills 正式发布](https://github.com/1Panel-dev/CordysCRM-skills)
- [x] 2026.01.29：[v1.5.0 新增工商抬头管理、发票管理、回款管理](https://github.com/1Panel-dev/CordysCRM/releases/tag/v1.5.0)
- [x] 2025.12.18：[v1.4.0 新增标讯、报价和合同模块](https://github.com/1Panel-dev/CordysCRM/releases/tag/v1.4.0)
- [x] 2025.12.12：[v1.3.6](https://github.com/1Panel-dev/CordysCRM/releases/tag/v1.3.6) 发布
- [x] 2025.12.04：[v1.3.5](https://github.com/1Panel-dev/CordysCRM/releases/tag/v1.3.5) 发布
- [x] 2025.11.28：[v1.3.4](https://github.com/1Panel-dev/CordysCRM/releases/tag/v1.3.4) 发布
- [x] 2025.11.21：[v1.3.3](https://github.com/1Panel-dev/CordysCRM/releases/tag/v1.3.3) 发布
- [x] 2025.11.14：[v1.3.2](https://github.com/1Panel-dev/CordysCRM/releases/tag/v1.3.2) 发布
- [x] 2025.11.05：[v1.3.1](https://github.com/1Panel-dev/CordysCRM/releases/tag/v1.3.1) 发布
- [x] 2025.11.03：[v1.3.0](https://github.com/1Panel-dev/CordysCRM/releases/tag/v1.3.0) 发布，代码正式开源
- [x] 2025.10.17：[v1.2.3](https://github.com/1Panel-dev/CordysCRM/releases/tag/v1.2.3) 发布
- [x] 2025.10.11：[v1.2.2](https://github.com/1Panel-dev/CordysCRM/releases/tag/v1.2.2) 发布
- [x] 2025.09.26：[v1.2.1](https://github.com/1Panel-dev/CordysCRM/releases/tag/v1.2.1) 发布
- [x] 2025.09.22：Cordys CRM 下载量突破 10 万次
- [x] 2025.09.19：[v1.2.0](https://github.com/1Panel-dev/CordysCRM/releases/tag/v1.2.0) 发布，开放 MCP Server
- [x] 2025.09.12：[v1.1.9](https://github.com/1Panel-dev/CordysCRM/releases/tag/v1.1.9) 发布
- [x] 2025.09.05：[v1.1.8](https://github.com/1Panel-dev/CordysCRM/releases/tag/v1.1.8) 发布
- [x] 2025.09.01：[v1.1.7](https://github.com/1Panel-dev/CordysCRM/releases/tag/v1.1.7) 发布
- [x] 2025.08.27：[v1.1.6](https://github.com/1Panel-dev/CordysCRM/releases/tag/v1.1.6) 发布
- [x] 2025.08.27：[v1.1.5](https://github.com/1Panel-dev/CordysCRM/releases/tag/v1.1.5) 发布，开始公测
- [x] 2025.08：完成与 DataEase 的对接
- [x] 2025.07：吃自己的狗粮，成功替换飞致云使用 7 年的 Salesforce CRM
- [x] 2025.06：v1.0 开发完成
- [x] 2024.09：写下第一行代码

## 技术栈

-  后端：[Spring Boot](https://spring.io/projects/spring-boot)
-  前端：[Vue.js](https://vuejs.org/) 、[Naive-UI](https://www.naiveui.com/) 、[Vant-UI](https://vant-ui.github.io/)
-  中间件：[MySQL](https://www.mysql.com/) , [Redis](https://redis.com/)
-  基础设施：[Docker](https://www.docker.com/)

## 飞致云旗下的其他明星项目

- [JumpServer](https://github.com/jumpserver/jumpserver/) - 广受欢迎的开源堡垒机
- [1Panel](https://github.com/1panel-dev/1panel/) - 现代化、开源的 Linux 服务器运维管理面板
- [DataEase](https://github.com/dataease/dataease/) - 人人可用的开源 BI 工具
- [SQLBot](https://github.com/dataease/SQLBot/) - 基于大模型和 RAG 的智能问数系统
- [MeterSphere](https://github.com/metersphere/metersphere/) - 新一代的开源持续测试工具
- [Halo](https://github.com/halo-dev/halo/) - 强大易用的开源建站工具

## License

本仓库遵循 [FIT2CLOUD Open Source License](LICENSE) 开源协议，该许可证本质上是 GPLv3，但有一些额外的限制。

你可以基于 Cordys CRM 的源代码进行二次开发，但是需要遵守以下规定：

- 不能替换和修改 Cordys CRM 的 Logo 和版权信息；
- 二次开发后的衍生作品必须遵守 GPL V3 的开源义务。
