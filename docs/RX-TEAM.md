# 处方模块联调说明

- 前端入口为 `/prescription/:encounterId`，与其他模块使用同一 Vue 应用；接诊后传入就诊编号。
- 后端使用 `/api/v1/prescriptions` 和 `shared.api` 约定，数据库脚本见[处方数据库说明](../database/prescription/README.md)。
- 处方组提供已确认诊断、已确认处方和草稿状态查询；导诊组提供就诊和身份，病历组提供健康资料与归档状态。
- 联合运行前需接入公共认证、`EncounterApi`、病历查询、幂等 `ReceiptPort` 及支持工具调用的模型。页面和模型测试使用虚构病例。
- 本组的 AI 推荐、草稿、风险检查和图谱等附加接口目前由处方页面使用，尚未加入公共 OpenAPI；跨组使用前需一起确认。

提交前执行 `git diff --check`、前端 `pnpm check` 和 `pnpm build`、后端 `mvn test`。数据库集成用例需要独立测试库和 `RX_IT=true`。
