# AI 与 Tool Calling 规范

## 接入边界

默认 AI_MODE=mock，AiClient.chat 只返回离线提示，无需密钥，不实现问诊和工具逻辑。切换 AI_MODE=openai 后从环境读取 AI_BASE_URL、AI_MODEL、AI_API_KEY。默认协议为 OpenAI Chat Completions，基础地址填服务根地址，客户端追加 /v1/chat/completions。提供商路径不兼容时由公共维护人调整。模型必须支持工具调用，联调前用虚构输入验证。禁止在前端、提示词、日志和 Git 保存密钥。

当前 AiClient 是文本示例。实现工具时由公共维护人将 AiConfig 中的 OpenAiChatModel 提取为可复用 Bean，业务组使用 Spring AI 的 ChatClient 按请求绑定本组工具。不得通过拼接模型输出伪造工具执行成功。模型返回的参数须视为不可信输入。

## 工具契约

| 提供方 / 工具 | 输入 | 成功结果 | 约束 |
|---|---|---|---|
| 一组 queryAvailableDoctors | departmentId、visitDate | DoctorMatch[] | 只取有余号排班，空集合提示换日期 |
| 一组 createRegistration | sessionId、scheduleId | RegistrationDTO | 患者确认，校验会话归属、日期和余号 |
| 二组 searchDrugKnowledge | keyword | DrugDTO[] | 未命中不生成虚构药品 |
| 二组 checkDrugInteraction | encounterId、diagnosisId、items | SafetyResult | 结合过敏史、已用药和新方案，未知信息标为 UNKNOWN |
| 二组 savePrescription | prescriptionId、version | PrescriptionDTO | 接诊医生确认当前版本，服务端重新执行安全检查，只有 PASS 可提交 |
| 三组 getPatientHealthProfile | patientId | HealthProfileDTO | 先验证医生接诊关系 |
| 三组 getConfirmedPrescriptions | encounterId | PrescriptionDTO[] | 通过二组查询，区分无处方与查询失败 |
| 三组 archiveMedicalRecord | recordId、version | RecordResult | 医生复核，同次就诊，版本与处方快照一致 |

## 一次安全调用

1. 模块服务从受信上下文取得操作者和授权范围。仅传最小必要的脱敏信息，所有教学样例使用虚构数据。流程解析只能选择允许的动作，禁止模型任意执行 SQL、脚本或访问 URL。
2. 模型提出工具和参数，后端按白名单校验工具、参数结构与所有权。用户确认须绑定精确的对象和版本，不能采用模型生成的 confirmed、角色或用户编号作为授权。
3. 挂号、确认处方、归档使用原 HTTP 请求的幂等键，工具层调用同一业务服务。写事务内复核版本和状态。事务外等待模型，模型失败不回滚已提交的真实结果。
4. 记录 traceId、工具名、耗时和结果码。工具不可用返回 502，超时返回 504，禁止无条件重试写操作。对 UNKNOWN、BLOCK、WARNING 提示医生补充资料或调整方案后复查。AI 只提供辅助意见。
