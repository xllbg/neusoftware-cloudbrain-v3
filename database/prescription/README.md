# T4-2 智慧处方 · 第 48 组

业务入口为前端 /prescription/:encounterId，使用统一的 /api/v1 和[处方接口](../../docs/api/08-处方助手接口文档.md)。点击接诊后由导诊组传本次 encounterId。请勿传 patientId 或 registrationId 代替。处方模块只在 mysql 或 prod 配置下加载，默认 dev 仍是联合骨架。

## 初始化与回滚

1. 按[数据库设计](../../docs/database/05-数据库设计规范.md)准备独立、空的 MySQL 8.4 LTS 测试库。核实当前库与时区，备份已有数据。依次执行 001_prescription.sql 和 002_demo.sql。二者均只执行一次。
2. 前者创建七张 rx_ 表，rx_indication 补充诊断编码与教学药品的适用关系。后者只适用于虚构课堂病例 DEMO01。A 与 B 冲突，A 与 C 警告，B 与 C 缺少规则。单项候选通过不代表组合通过。过敏史或当前用药为 null 表示未知，空列表表示明确没有。
3. 脚本未配置自动迁移。新库验收失败时先停止写入，恢复执行前备份。已共享的表不直接删除或重写，新增脚本从 003 开始。不要在非测试库执行样例。
4. 后端运行需按仓库根 README 设置 DB_URL、DB_USERNAME、DB_PASSWORD。集成测试仅在 RX_IT=true 时启用。使用空的独立测试库，保持就诊 601 无已有处方。测试中模拟跨组接口和 ChatModel，单个测试事务结束回滚。Windows 在 backend 下执行以下命令。

```powershell
$env:RX_IT='true'
.\mvnw.cmd test
Remove-Item Env:RX_IT
```

## 业务与交接

|提供方|模块调用方式|仍需联合确认|
|---|---|---|
|导诊组|EncounterApi.getEncounter、withWriteLock，安全上下文读取 CurrentUserDTO|实际 principal 类型。将公共 sys_idempotency 能力接入本模块 ReceiptPort 的 replay 和 once，同键同内容返回原响应，不同内容拒绝。写入必须与回执同事务|
|病历组|HealthProfileQueryApi.getHealthProfile、MedicalRecordQueryApi.isArchived|过敏及在用药品的结构化名称或编码。未覆盖条目返回 UNKNOWN。取不到资料不放行|
|处方组|RxQueries 实现 DiagnosisQueryApi 和 PrescriptionQueryApi|病历组使用 listConfirmedDiagnoses、listConfirmedPrescriptions、hasDrafts，禁止直接读取 rx_ 表。草稿不进入确认集合|
|公共 AI|RxAssistant 读取 Spring AI ChatModel，调用模型时不持有就诊锁|现有公共配置只暴露 AiClient，还需公共组提供 ChatModel Bean。未改公共配置或读取真实密钥|

- 诊断建议只供医生复核。候选来自教学库。保存前按实际处方编号及版本限制 savePrescription 调用，复核就诊、医生、归档、版本和当前健康资料。仅 PASS 允许提交。模型失败时不自动确认。
- 页面从后端查询诊断与处方，手动输入的主诉、现病史和体征目前只用于本次请求，刷新会清空。医生仍需通过联合工作流传递临床信息。
- 真实模型工具往返、公共认证和幂等实现、并发锁、跨组归档、MySQL 8.4 环境均需联合复测。本机 MySQL 8.0.26 兼容测试通过。测试替身不参与生产启动，教学数据不能用于实际诊疗。

## 已验证的复查路径

1. 使用虚构就诊和 DEMO01 诊断创建草稿，读到第 1 版。
2. 加入冲突条目并保存修改，得到第 2 版。检查 BLOCK，确认按钮禁用。
3. 移除冲突条目并复查，第 3 版 PASS 后确认。重新读取第 4 版 CONFIRMED。
4. 另测错误医生、归档后禁写、版本过期、资料发生变化、模型请求错误处方编号和病历查询隔离。浏览器本机体验用了隔离的测试身份与工具响应，不代表已完成真实模型或三组联调。
