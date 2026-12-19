# 48 组 · T4-2 智慧处方助手

**首次克隆、独立预览、三步 AI 测试和分支协作请先看 [组内开发指南](docs/RX-TEAM.md)。** 当前测试基线为 feature/rx/bootstrap。下方为联合骨架原说明，仅启动默认 dev 不能进入完整处方工作台。

---

# 云脑诊疗 · 三组联合开发仓库

Spring Boot 模块化单体 + Vue 3 + MySQL **8.4 LTS**。本仓库交付可启动的技术骨架、共享 Java 契约、前端类型和 42 项 HTTP 设计。没有业务 Controller、登录逻辑、业务页面或建表脚本。当前请通过 Apifox 示例联调，直接请求后端不会得到业务结果。

## 首次启动

准备 JDK 17（设置 JAVA_HOME）、Node.js 24 和 pnpm 11.25.0。首次构建需访问 Maven Central 和 npm。Windows PowerShell 分两个终端，从仓库根目录运行。

```powershell
Set-Location backend
.\mvnw.cmd test
.\mvnw.cmd spring-boot:run
```

macOS / Linux 在 backend 使用 `sh mvnw test`、`sh mvnw spring-boot:run`。默认 dev 在 8080 启动，不连接数据库，Spring Security 默认保护请求，尚未实现 JWT。启动成功以日志中的 Started CloudHospitalApplication 为准。

```powershell
Set-Location frontend
pnpm install --frozen-lockfile
pnpm check
pnpm build
pnpm dev
```

访问 http://localhost:5173 查看骨架入口。开发代理转发 /api 至 8080。前端按需导入 Element Plus 组件及样式。

## 第一次领任务

1. 阅读 [任务映射](docs/architecture/01-项目需求分析.md)、[架构](docs/architecture/02-技术栈与架构设计.md)、[三组边界](docs/architecture/03-三组开发边界.md)。
2. 对照 [字段字典](docs/architecture/04-公共数据模型规范.md) 和 [数据库设计](docs/database/05-数据库设计规范.md)，不要另建医生、患者等共享类。
3. 导入 [Apifox JSON](docs/apifox/cloud-hospital.openapi.json)，参阅 [使用指南](docs/apifox/14-Apifox使用指南.md)。分组文档为 [公共](docs/api/06-公共接口文档.md)、[导诊](docs/api/07-AI导诊接口文档.md)、[处方](docs/api/08-处方助手接口文档.md)、[病历](docs/api/09-病历助手接口文档.md)。
4. 开发前核对 [内部调用](docs/api/10-跨模块调用规范.md)、[AI 规范](docs/development/11-AI与ToolCalling规范.md)、[联合开发规范](docs/development/12-联合开发规范.md)，合并前执行 [联调清单](docs/development/13-联调与验收指南.md)。

## 切换环境

[环境变量样例](.env.example) 仅列出变量名，Spring 不自动加载该文件。用 IDE 或当前进程环境注入。默认 AI_MODE=mock。接入真实模型见 AI 规范。准备独立的 cloud_hospital 库后设置 DB_USERNAME、DB_PASSWORD、DB_URL 及 SPRING_PROFILES_ACTIVE=mysql，重新启动。不要同时开启 dev 和 mysql。prod 引用相同数据库配置，仅预留，未作上线交付。仓库不执行初始化 SQL。

变更接口先改 JSON，在 frontend 运行 `pnpm contracts` 更新文档、Java DTO、枚举和 TypeScript，再运行 `pnpm check` 验证同步。变更操作数量时需共同评审并更新检查基线。
