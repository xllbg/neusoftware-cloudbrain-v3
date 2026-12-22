# 48 组 T4-2 开发与独立测试

[联合开发规范](development/12-联合开发规范.md) · [处方接口](api/08-处方助手接口文档.md) · [跨模块调用](api/10-跨模块调用规范.md) · [验收清单](development/13-联调与验收指南.md)

## 第一次拿代码

接受 V3 的协作者邀请后，在 PowerShell 运行。main 目前只包含三组骨架，以下命令会直接取到可测试的处方代码。

```powershell
git clone -b feature/rx/bootstrap https://github.com/xllbg/neusoftware-cloudbrain-v3.git
Set-Location neusoftware-cloudbrain-v3
```

已经克隆的人先保存本地工作，再执行 git fetch origin、git switch feature/rx/bootstrap、git pull --ff-only。只试用无需再开分支。

## 本机启动

准备 JDK 17、Node.js 24、pnpm 11.25.0、Python 3.9+、本机 MySQL 8.4 LTS（服务已启动，mysql 命令在 PATH 中）。后端可用 Maven 3.9.16 的 mvn，或保留联合仓库自带的 mvnw.cmd。首次构建需要联网。每人使用自己的数据库和支持工具调用的模型账号。切勿把口令、密钥、患者资料写进代码或提交 Git。

在仓库根目录打开一个新 PowerShell。示例使用本机 3306，请按实际情况修改。首次初始化的 MySQL 账号需要能创建 rx_preview 库并读写其中的表。

```powershell
$env:DB_USERNAME = Read-Host 'MySQL user'
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new('',(Read-Host 'MySQL password' -AsSecureString)).Password
$env:DB_URL = 'jdbc:mysql://127.0.0.1:3306/rx_preview?connectionTimeZone=Asia/Shanghai'
python database/prescription/init_preview.py --user $env:DB_USERNAME --port 3306
```

**初始化只执行一次**。脚本创建新库，导入 001、003 和 139 个药品，遇到同名库会停止。不要在联合库执行，勿重复导入 002、004。以后重新开终端只需重新设置环境变量。命令报错先排查，不要删除已有库。

```powershell
Set-Location frontend
pnpm install --frozen-lockfile
pnpm check
pnpm build
Set-Location ../backend
$env:AI_BASE_URL = 'https://api.deepseek.com'
$env:AI_MODEL = Read-Host 'DeepSeek model ID'
$env:AI_API_KEY = [System.Net.NetworkCredential]::new('',(Read-Host 'DeepSeek API key' -AsSecureString)).Password
mvn spring-boot:test-run "-Dspring-boot.run.main-class=preview.ClinicPreview"
```

未安装 Maven 时把最后一行的 mvn 换成 .\mvnw.cmd。等日志显示 Started ClinicPreview，打开 [新病例](http://127.0.0.1:18099/new-case) 或 [西替利嗪过敏病例](http://127.0.0.1:18099/prescription/8701)。请使用 127.0.0.1，预览会校验地址。前端修改后在 frontend 再运行 pnpm build，刷新页面。后端修改后停止再启动。Ctrl+C 停止，关闭终端清除本次设置的进程变量。

预览仅限个人电脑。测试类模拟医生、患者、接诊、健康档案和内存幂等回执，使用真实本地 MySQL 和真实模型 API，调用会消耗额度。只输入虚构信息。未配置模型可以构建和运行离线测试，无法完成该预览的 AI 流程。不要把测试类、固定账号或端口移入正式服务。

## 五分钟验收

1. 打开过敏病例，确认顶部显示西替利嗪。8700 至 8799 都带该过敏史，已保存时换一个未使用的编号。新病例默认无此过敏史。
2. 主诉填「反复鼻痒、喷嚏、流清涕一周」。现病史填「打扫房间后出现阵发性喷嚏和鼻痒，晨起加重，偶有鼻塞，无发热」。体格检查填「体温 36.5℃，双侧鼻黏膜苍白水肿，可见清水样分泌物」。
3. AI 辅助诊断 → 勾选符合虚构病例的过敏性鼻炎或手动输入名称并核对 J30.4 → 确认诊断 → AI 推荐药品 → 选择候选 → AI 生成处方草稿。三步分别调用模型，输出可能变化。有成人演练参考时按参考生成；没有参考时，第三次模型可依据一般成人用药知识给出用法建议，界面明确标记为未完成说明书级剂量核验，医生核定后才能确认。
4. 仅在测试库中，手动搜索并添加西替利嗪，补齐必填项，保存修改并复查。应出现过敏拦截和图谱关系。移除这项，再保存修改并复查，核定剩余项目、检查用药风险，通过后确认保存并查看修改记录。缺少同方规则时显示资料不足（UNKNOWN），保留草稿，禁止确认。图谱不画冲突边。
5. 预览只验证处方模块。联合验收另测真实登录、接诊、病历归档、并发写锁和同请求重试。

## 分工和合并

V3 暂无 develop。组内先从最新 origin/feature/rx/bootstrap 开自己的 feature/rx/任务英文名 分支，提交后在 V3 提 PR，目标选 feature/rx/bootstrap，至少一人复核。切勿默认合入 main。正式联合开发按三组约定从最新 develop 分支开工，由组长迁移已审查的处方改动。不要把 V3 整库覆盖到联合仓库。

```powershell
git fetch origin
git switch -c feature/rx/graph-layout origin/feature/rx/bootstrap
# 完成后先检查改动，只暂存本次所需文件
git status --short
git diff --check
git add frontend/src/modules/prescription/views/RiskGraph.vue
git commit -m "feat(rx): 改进图谱布局"
git push -u origin HEAD
```

组员可以分别负责图谱交互、工作台、AI 与审核、药库和回归测试。改同一个文件前先协调。提交前运行 frontend 下的 pnpm check、pnpm build 和 backend 下的 mvn test。默认测试跳过数据库用例，完整测试另建独立测试库，按 [数据库说明](../database/prescription/README.md) 执行，不能用个人预览库替代。

## 联合前必须对齐的差异

- 保留同一个 Vue 应用和 /prescription/:encounterId 路由。导诊接诊后传实际就诊 ID。统一入口由共同部署的前端提供，/api 转发同一个 Spring Boot。18099 和 /new-case 只供本地演练。
- 只改前端 modules/prescription、后端 modules/prescription、对应测试和 database/prescription。数据表用 rx_ 前缀。跨模块用 shared.api，不直读其他组表。医生身份由安全上下文取得。约定真实 EncounterApi、HealthProfileQueryApi、MedicalRecordQueryApi 和 ReceiptPort 实现后联测。公共幂等回执需要与写入同事务。
- 现有 42 项 OpenAPI 之外，本组在 /api/v1/prescriptions 下扩展 POST /ai-recommendations、/ai-plan、/manual-drafts 和 GET /{id}/evidence、/{id}/revisions。前后端目前在本组内调用。三组评审后补 OpenAPI、生成产物和检查基线，再联合合并。pnpm check 通过只能说明现有契约产物同步。
- 第一次联调沿用原版 AiConfig。独立预览通过测试类提供工具调用模型。第二次联调前由公共维护人提供共享 ChatModel，并移除预览专用 Bean，验证处方确认保存。联合环境还需确定药库导入、诊断目录、训练规则及用量开关。不要把演练开关直接带入正式环境。

## 联合接口回归

在独立预览中用以下路径验证。默认端口 18099，可用 RX_PREVIEW_PORT 改端口。

- /prescription/8751 有导诊摘要。8750 至 8799 应预填主诉和现病史，体格检查留空。修改主诉后展开历史病历，查看 510 并引用，检查主诉仍为手改值。
- /prescription/8701 有病历但没有导诊摘要。/prescription/8801 两者皆无。没有摘要时允许手动录入。摘要的就诊编号与路由不符时不回填。
- 使用 encounterSummary、listRecords 和 recordDetail。只在医生展开列表时查询已归档记录，按需加载详情。引用只取归档日期、确诊名称和已确认处方药名，以既往资料写入可编辑的 clinicalInfo.treatmentHistory，清空后不再携带引用内容。三步 AI 共用临床信息，引用前请核对。历史处方不自动添加到本次处方或当前用药。
- 内部 listArchived 只返回索引信息。正式联调需用真实接诊身份验证病历访问权限，并确认无导诊摘要时返回 404。有权限或服务错误时不得伪造数据。

## AI 推荐与旧演练库升级

从仓库根目录运行以下命令，端口和用户名使用自己的本机配置。仅供已有 127 个产品的 rx_preview 库。新建库已包含补充产品。脚本按产品代码补缺，保留已有数据，不覆盖禁用项。更新后重启独立预览。

```powershell
python database/prescription/training/seed.py --supplement | mysql --host=127.0.0.1 --port=3306 --user=$env:DB_USERNAME --password --default-character-set=utf8mb4 rx_preview
```

本地先按确认诊断检索原有目录和可选的 TFDA 扩展索引。若编码已经有关联药品但演练病名未收录，则可额外调用一次模型生成别名。后端仅接受本地目录中已关联到同一编码的别名，并按诊断记录保存。第二次 AI 参考候选药品、成分、已有风险信息和病情，给出建议共同使用的药品清单。医生可逐项选择，第三次 AI 起草一项或多项用药。

第三次模型调用结合病情、当前用药、证据路径和审核结果生成个性化草稿，并说明相互作用规则结果、资料局限和医生复核要点。规则没有发现风险只能表述为“现有规则未发现明确风险”。AI 补充的剂量属于教学建议，不视为说明书核实证据，也不改变规则审核的 PASS、BLOCK、UNKNOWN 结果。确认保存仍由服务端绑定的 `savePrescription` 工具执行，模型不能授权或绕过医生确认。

医生点击检查用药风险时，通过内部 `POST /api/v1/prescriptions/{id}/ai-review` 获取 AI 审核结果，检查结果绑定处方版本并记录当时的健康资料。医生确认时后端核对该版本的最近一次检查结果为 AI_PASS、健康资料未变且用法完整；处方修改或健康资料变更后需要重查。患者资料缺失或模型明确无法判断时为 UNKNOWN；模型调用失败或结果无效返回 502 / 60002，超时返回 504 / 60004，失败后的旧检查结果失效。药物相互作用由模型判断，本地缺少组合规则本身不会阻止确认；模型结果不能视为经过临床验证。

回归时使用虚构病例。眩晕可检验新产品检索，牙齿疼痛可检验同义词、处方草稿和图谱复查，单独乏力应提示缺少依据。演练库未覆盖全部适应证、相互作用或用法用量。

### 可选的外部药品资料
独立预览可在启动前按[扩展索引说明](../database/prescription/training/README.md)下载公开资料并设置 RX_TFDA_INDEX。依旧使用原处方接口和 rx_drug 表。未配置时只使用原有资料。外部来源的使用范围限于教学演练。
