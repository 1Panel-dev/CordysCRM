# 后端约定

- 使用 Java 21，包名位于 `cn.cordys`，日志沿用 `@Slf4j`。
- Java 代码和注释统一遵循 [代码格式规范](code-style.md)，排版配置见根目录 `.editorconfig`。
- 保持 `app -> crm -> framework`；`app` 负责启动与装配，`framework` 不依赖 CRM 业务。跨领域通过 Service 协作，Controller 不直接调用其他领域的 Mapper。
- 新增 Maven 依赖优先复用父 POM 或 BOM 管理的版本。项目自行管理的版本在根 `pom.xml` 中通过版本属性和 `dependencyManagement` 统一声明，使用模块只声明坐标和所需的 scope。仅由应用装配、通过 SPI 等机制在运行时加载的依赖（例如 ImageIO Reader）在 `backend/app/pom.xml` 中声明为 `runtime`。
- 请求与响应模型分离，不直接暴露持久化实体；复用现有公共模型。自定义 Mapper 与对应 `Ext*Mapper.xml` 保持同包同名，字段别名与模型一致。
- 运行时自定义 SQL 写在 MyBatis Mapper XML 中，业务 Java 持有类型化参数和事务编排。SQL 值使用 `#{}` 绑定，动态表名和列名从代码内置映射取得。
- 多处使用的业务状态、类型、来源等有限取值定义为枚举。数据库或接口已有取值时，保留已发布的值并明确映射。
- 迁移放在 `backend/crm/src/main/resources/migration/<version>/ddl` 或 `dml`，沿用 `V<version>_<sequence>__<description>.sql`；权限数据使用对应 permission 脚本。已发布迁移通过新增脚本修复。
- 后端行为变化补针对性测试，使用现有 JUnit 5、Spring Boot Test、Testcontainers。CRM 业务测试位于 `backend/crm/src/test`，应用运行时装配测试位于 `backend/app/src/test`。类名为 `*Test.java`，包结构对应生产代码；SQL 夹具沿用 `init_*_test.sql`、`cleanup_*_test.sql`。
