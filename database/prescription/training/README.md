# 自由病例演练

本目录只用于独立的教学数据库。不得与原 LAB48 样例或真实患者库混用。资料按地区、产品和日期区分，无法替代临床审方。

## 来源和边界

本项目使用卫生福利部食品药物管理署提供的 [未注销药品许可证](https://data.gov.tw/dataset/9123) 和 [药品详细处方成分](https://data.gov.tw/dataset/9121)，依[政府资料开放授权条款第一版](https://data.gov.tw/license)整理、繁简转换并重新编排。快照筛选日为 2026-12-19。简体检索名、ICD-10 关联和演练规则由项目整理，未经临床验证。

catalog.jsonl 保留许可证、原商品名、英文成分、成分代码和适应症文本。139 条产品中有 48 条进入 85 条索引关系，覆盖 46 个诊断或症状编码。适应症命中不代表适合某位患者。同方组合缺少规则时返回 UNKNOWN，图谱单列资料不足，不绘制冲突边。只有复查 PASS 才能确认。没有完整相互作用、剂量或特殊人群审查。没有通过用法校验时，数量 1 是接口占位，工作台编辑时清空。

扩展索引不再限于原目录的中文通用名词表。当前公开快照可保留 7,886 条去重产品、1,098 个通用名和 1,218 个成分代码；未登记中文通用名的产品保留英文成分名。快速检索按诊断名称及去掉急慢性等限定后的核心词命中完整说明书，保留整段原文作为语境。确认诊断后由本地证据预筛最多 12 个不同成分的产品，再由图谱检查并由一次模型调用选择、排序和解释。只有直接适应证或明确的对症场景才能推荐，伴随症状、联合使用和人群前提必须说明。模型不参与原料准入或最终确认。

## 在空库复现

1. 依次导入上一级的 001 和 003 脚本。执行 python seed.py 生成 UTF-8 SQL，核对目标库后导入一次。禁止导入生产库。
2. mysql 配置启动时将 rx.training-rules 指向本目录 rules.txt 的绝对路径。使用原有后端 AI 环境配置。用虚构身份与接诊记录。模型调用会发送输入内容，不能填写真实病历。

炉甘石洗剂作为独立大陆资料维护于 `../007_calamine_training.sql`：包含炉甘石、氧化锌、甘油、荨麻疹关联和注意事项。新建预览库由 `../init_preview.py` 导入，已有预览库可在备份后对 `rx_preview` 单独执行该幂等脚本。条目是通用教学资料，不代表医院库存或特定厂家的规格；来源链接见 SQL 文件。
3. 本机独立预览注入 rx-training 数据并实现 /new-case 跳转。联合工程使用导诊组传入的 encounterId，默认不提供演练入口。
4. 更新快照前安装 opencc-python-reimplemented==0.1.7。使用 python extract.py 37.zip 43.zip --date YYYY/MM/DD --output review.jsonl 生成待审文件。按许可证及来源原文复核命中条件后再替换快照，不能直接定时发布。

建议回归用例包括过敏性鼻炎、足癣和便秘。另测名称与编码矛盾、未收录诊断、同成分重复、组合未知和未核定用法拦截。

## 三阶段 AI 初版

工作台沿用诊断建议接口，医生确认后按以下顺序调用两个处方模块扩展。联合 OpenAPI 尚未收录，合并前需要三组评审。原有接口保留。

- POST /api/v1/prescriptions/ai-recommendations 接收 clinical（ClinicalInfoDTO）及 diagnosisId。后端按已确认诊断、过敏史和当前用药初筛。模型对可用候选排序，返回含 drug 和 reason 的列表。不得把列表当作联合用药方案。
- POST /api/v1/prescriptions/ai-plan 额外接收按推荐顺序排列的 drugIds 和 Idempotency-Key 请求头。后端重新验证候选和药物关系，模型选择单个候选并给出 assessment 与 reviewPoints。返回 prescription 和 decision。模型文字只在本次页面展示，修改后失效，重放请求只返回已保存处方。
- 所有用法用量均待医生核定。编辑后复查并明确确认才可在演练库完成保存。用药核对只覆盖现有规则，资料不足时不允许提交。

## 医生选择与预填

同一次就诊可逐项确认多条诊断，每张处方绑定一个主诊断。手动开方 POST /api/v1/prescriptions/manual-drafts 接收 encounterId、diagnosisId、drugIds 和 Idempotency-Key，由医生编辑并复查。AI 起草只在勾选范围内选择一项，未勾选时使用剩余备选。

仅独立成人演练启动参数 -Drx.adultDemo=true 配合训练目录时启用以下范围。B35.3 且描述趾间部位的两个指定产品有可编辑预填。TFDA 43 成分资料核对浓度，频次和疗程参考同成分同浓度的美国标签，不能替代具体产品说明书。数量 1 是单包装演练初值，不是按患处面积推算的全疗程量。其余缺乏模板的草稿用法需人工录入，前端将占位内容转换成空值。
- https://dailymed.nlm.nih.gov/dailymed/drugInfo.cfm?setid=5e3de4f6-1470-2c17-e063-6294a90a8f16
- https://www.dailymed.nlm.nih.gov/dailymed/fda/fdaDrugXsl.cfm?setid=89afb1dc-a236-4154-b8b5-2cab6ad421c8&type=display

第三次调用按候选编号接收范围，生成单次量、每日次数、途径、天数和数量。五项一并校验，异常时不采用建议。成人鼻炎的口服演练窗口为 1 至 7 天，偶发便秘为 1 至 3 天。这是本地测试边界，不是说明书规定的疗程。只有模板内的药物可用，须复核具体产品、病情及禁忌。总量按每日次数与天数校验，乳膏按一件演练包装校验。
- https://dailymed.nlm.nih.gov/dailymed/drugInfo.cfm?setid=1dd299e7-dfdd-459b-bb2b-83e37dd2e63d
- https://dailymed.nlm.nih.gov/dailymed/drugInfo.cfm?setid=a462f9c0-45ef-49b1-b0d8-a02a75a4b731
- https://dailymed.nlm.nih.gov/dailymed/drugInfo.cfm?setid=852c8ad2-fc7d-4728-b2c6-f64b960fe2ab
- https://dailymed.nlm.nih.gov/dailymed/drugInfo.cfm?setid=50ccc700-72cf-4d1e-92f6-6dc98c20928a
- https://dailymed.nlm.nih.gov/dailymed/drugInfo.cfm?setid=7d5dd009-c371-43c2-b42d-1b5c7dd09a4d

### 紧张型头痛演练
新库由 seed.py 导入。已有 rx_preview 演练库运行 training/add_g442.sql 后重启预览。该脚本保留已存在的规则。G44.2 独立匹配两个已有说明书含头痛的产品，急性期候选依据见 [NICE CG150](https://www.nice.org.uk/guidance/cg150/chapter/Recommendations)。仅限单次成人虚构演练。R53 无对应规则时明确提示未覆盖。请勿将症状编码替换为其他诊断来绕过筛选。

### 本地说明书补充检索
独立预览启用 rx.training-rules 时，若编码没有候选且名称与编码都不在训练目录，使用同目录 catalog.jsonl 中的说明书适应证。只识别简单列举和指定的止痛说明格式，按完整词及疼痛用字变体匹配。用虚构牙痛病例验证，检查证据中出现“说明书适应证”。仍需数据库启用药品、通过风险核对及医生审核。此处未验证目录外诊断的编码与名称是否一致，需医生核对。不得将命中视作临床适用性证明。


### AI 草稿用法核定

adult-usage.json 按产品编号维护 14 个成人演练参考。原 7 个产品沿用前述参考，另 4 个来自 TFDA 37 数据中同一产品的用法用量字段。其余 3 个为同成分同规格国外参考，见 [Imigran 说明书 4.2](https://www.medicines.org.uk/emc/medicine/751/spc)、[NHS 成人对乙酰氨基酚](https://www.nhs.uk/medicines/paracetamol-for-adults/) 与 [NHS 成人布洛芬](https://www.nhs.uk/medicines/ibuprofen-for-adults/)。资料不等同于当地具体产品完整说明书。演练天数和单次发作窗口是软件模拟边界，不代表临床疗程。counts 中 0 表示仅单次，不安排重复剂次。

AI 按资料选择方案。服务端逐项复核并计算总量，不接受模型自报总量。当前规则只适用每次一片或单件外用包装。未核定字段保留待核定状态，医生完整核对后再复查保存。该功能只在独立成人预览启用，不作为真实患者用药指导。

## 可选的 TFDA 扩展索引

仅在独立演练库启用。先安装 Python 3 和 opencc-python-reimplemented，在仓库根目录用 PowerShell 执行以下命令。需要能访问 data.fda.gov.tw，首次下载可能耗时数分钟。

```powershell
python -m pip install opencc-python-reimplemented
python database/prescription/training/refresh.py .build/tfda.jsonl
if ($LASTEXITCODE -ne 0) { throw "TFDA 下载或校验失败" }
$env:RX_TFDA_INDEX = (Resolve-Path .build/tfda.jsonl).Path
```

在同一终端按原流程启动处方演练后端，保留 rx.training-rules 配置。默认单次同步。需要持续更新时，在单独终端运行以下命令并保持运行。

```powershell
python database/prescription/training/refresh.py .build/tfda.jsonl --weekly
```

每周拉取许可及成分两份公开 CSV，失败一小时后重试。下载仅请求固定数据集，不带患者参数。按原配置的成分词表、单成分、剂型和许可期限过滤，排除原目录及筛选后重复编码。成功后原子替换索引，后端按文件更新时间重读。更新不会覆盖已有药品或更改人工规则。下载失败时沿用上次索引，超过 14 天、许可过期或资料不符就停止采用相应扩展证据。数据库中已缓存的药品仍可搜到，目录记录本身不能作为适应证依据。

AI 推荐时先检索本地资料。原目录没有通过初筛的候选时，对尚未建立本地诊断映射的病例，按确认的诊断全称及有限别名匹配扩展适应证。模型检索词用于优先选择商品，按通用名去重，每次最多缓存五条到 rx_drug。再核对商品、剂型、成分和来源，经过原审核及模型排序才展示。草稿和保存复查复用同一索引。扩展数据不提供完整剂量或相互作用证据，资料不足可能无法起草或确认。仅用于虚构病例演练。

验收可用虚构成人病例，主诉腰痛两天，现病史搬重物后腰部酸痛两天，无发热及下肢麻木。确认腰痛 M54.5 后点击 AI 推荐药品，选择一项生成草稿，核对图谱中的说明书适应证。模型可能拒绝或要求补充资料。
