# V3 处方组开发约定

开始前阅读 docs/RX-TEAM.md、docs/development/12-联合开发规范.md 和 docs/api/10-跨模块调用规范.md。优先遵循三组最新已确认的接口与模块边界。V3 组内分支及独立预览不代表联合仓库已接受新增契约。

- 在个人 feature/rx/* 分支开发，组内 PR 目标见组内指南。不要直接推 main 或其他组仓库。
- 使用现有 Vue 路由、共享类型和 Spring Boot 模块，数据写入 rx_ 表。不得复制公共模型或直接操作其他组的表。跨组变更先列出影响和兼容方案，按联合规范共同评审。
- 模拟身份及跨组服务只放测试源码。不要提交密钥、环境文件、运行目录、真实病例。用虚构数据测试。
- 提交前检查 git diff --check、frontend 的 pnpm check 和 pnpm build、backend 的 mvn test。说明实际运行及跳过的测试，更新受影响的文档。
