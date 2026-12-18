# T4-2 智慧处方 · 第 48 组

业务入口为前端 /prescription/:encounterId，使用统一的 /api/v1 和[处方接口](../../docs/api/08-处方助手接口文档.md)。点击接诊后由导诊组传本次 encounterId。请勿传 patientId 或 registrationId 代替。处方模块只在 mysql 或 prod 配置下加载，默认 dev 仍是联合骨架。

## 初始化与回滚

1. 按[数据库设计](../../docs/database/05-数据库设计规范.md)准备独立、空的 MySQL 8.4 LTS 测试库。核实当前库与时区，备份已有数据。依次执行 001_prescription.sql、002_demo.sql、003_evidence.sql、004_graph_demo.sql。各脚本只执行一次，已有前两项的开发库从 003 开始。正式库不导入 002、004 教学数据。
2. 前者创建七张 rx_ 表，rx_indication 补充诊断编码与教学药品的适用关系。后者只适用于虚构课堂病例 DEMO01。A 与 B 冲突，A 与 C 警告，B 与 C 缺少规则。单项候选通过不代表组合通过。过敏史或当前用药为 null 表示未知，空列表表示明确没有。
3. 脚本未配置自动迁移。新库验收失败时先停止写入，恢复执行前备份。已共享的表不直接删除或重写，新增脚本从 005 开始。不要在非测试库执行样例。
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
|公共 AI|RxAssistant 读取 Spring AI ChatModel，调用模型时不持有就诊锁|配置 openai 时文本生成也可用公共 AiClient。写工具仍需公共组暴露 ChatModel Bean。未改公共配置或读取真实密钥|

- 诊断建议只供医生复核。候选来自教学库。保存前按实际处方编号及版本限制 savePrescription 调用，复核就诊、医生、归档、版本和当前健康资料。仅 PASS 允许提交。模型失败时不自动确认。
- 页面从后端查询诊断与处方，手动输入的主诉、现病史和体征目前只用于本次请求，刷新会清空。医生仍需通过联合工作流传递临床信息。
- 真实模型工具往返、公共认证和幂等实现、并发锁、跨组归档、MySQL 8.4 环境均需联合复测。本机 MySQL 8.0.26 兼容测试通过。测试替身不参与生产启动，教学数据不能用于实际诊疗。

## 已验证的复查路径

1. 使用虚构就诊和 DEMO01 诊断创建草稿，读到第 1 版。
2. 加入冲突条目并保存修改，得到第 2 版。检查 BLOCK，确认按钮禁用。
3. 移除冲突条目并复查，第 3 版 PASS 后确认。重新读取第 4 版 CONFIRMED。
4. 另测错误医生、归档后禁写、版本过期、资料发生变化、模型请求错误处方编号和病历查询隔离。浏览器本机体验用了隔离的测试身份与工具响应，不代表已完成真实模型或三组联调。

## 审核依据与版本

003 增加 rx_ingredient_edge 和 rx_revision。原主成分字段继续可用，额外成分来自关系表。004 提供完全虚构的 LAB48 案例。知识图谱用关系表存边，按诊断、候选药品、成分、过敏记录和相互作用的限定路径查询。共享成分只触发核对，不能由此认定具体致敏成分。资料缺失、无法唯一匹配、组合规则缺失均不放行。

医生打开“审核依据与版本”可比较当前复查结果与历史保存快照。切换到相邻版本查看新增、移除与用法变化。生成草稿、编辑和确认时在同一事务里写入明细与依据。只记录本模块上线后的成功版本，未保存的尝试和旧处方不会补造历史。

两条处方模块只读扩展均鉴权，沿用 ApiResponse，待三组评审后再合入公共 OpenAPI。当前未改共享生成文件。

|请求|响应|
|---|---|
|GET /api/v1/prescriptions/{id}/evidence?version=2|risk、paths。每条路径有 risk、nodes、reason、source。版本不符返回 409|
|GET /api/v1/prescriptions/{id}/revisions|按版本倒序的 action、prescription、evidence 集合。不存在历史时为空|

### 图检索增强与对照实验

候选先按诊断关联检索，再结合过敏记录和当前用药筛选。只将通过初筛的药品、路径和来源交给生成模型，返回候选集外编号即拒绝。模型输出的组合仍需独立审核。此流程没有向量索引或自动建图。真实模型仅允许按公共配置接入，测试不会向外部服务发送病例。

运行上面的 RX_IT 测试。pathEvaluation 使用 9 条手工标注的过敏记录，包括主成分、附加成分、同成分的另一药品名和编码、无关条目、空列表、未知标签和缺失记录。基线只识别本药名称、编码和主成分，缺失列表判为未知。图检索对未覆盖标签也判为未知。两者使用相同的期望标签。

本机样例匹配数为直接匹配 5/9、图检索 9/9。四个差异分别为附加成分、另一个含共有成分的药名及编码、未收录标签。该样例集用于回归验证，不支持真实临床准确率、模型优劣或组间排名的结论。后续模型实验应固定病例、参数和模型版本，分开报告耗时、费用、错引与漏检。
