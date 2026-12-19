# 自由病例演练

本目录只用于独立的教学数据库。不得与原 LAB48 样例或真实患者库混用。资料按地区、产品和日期区分，无法替代临床审方。

## 来源和边界

本项目使用卫生福利部食品药物管理署提供的 [未注销药品许可证](https://data.gov.tw/dataset/9123) 和 [药品详细处方成分](https://data.gov.tw/dataset/9121)，依[政府资料开放授权条款第一版](https://data.gov.tw/license)整理、繁简转换并重新编排。快照筛选日为 2026-12-19。简体检索名、ICD-10 关联和演练规则由项目整理，未经临床验证。

catalog.jsonl 保留许可证、原商品名、英文成分、成分代码和适应症文本。127 条产品中有 34 条进入 60 条索引关系，覆盖 41 个诊断或症状编码。适应症命中不代表适合某位患者。未覆盖组合保留未知状态。没有完整相互作用、剂量或特殊人群审查。新目录的模型只选择资料编号，初始数量 1 是接口占位，不代表实际用量。

## 在空库复现

1. 依次导入上一级的 001 和 003 脚本。执行 python seed.py 生成 UTF-8 SQL，核对目标库后导入一次。禁止导入生产库。
2. mysql 配置启动时将 rx.training-rules 指向本目录 rules.txt 的绝对路径。使用原有后端 AI 环境配置。用虚构身份与接诊记录。模型调用会发送输入内容，不能填写真实病历。
3. 本机独立预览注入 rx-training 数据并实现 /new-case 跳转。联合工程使用导诊组传入的 encounterId，默认不提供演练入口。
4. 更新快照前安装 opencc-python-reimplemented==0.1.7。使用 python extract.py 37.zip 43.zip --date YYYY/MM/DD --output review.jsonl 生成待审文件。按许可证及来源原文复核命中条件后再替换快照，不能直接定时发布。

建议回归用例包括过敏性鼻炎、足癣和便秘。另测名称与编码矛盾、未收录诊断、同成分重复、组合未知和未核定用法拦截。

## 三阶段 AI 初版

工作台沿用诊断建议接口，医生确认后按以下顺序调用两个处方模块扩展。联合 OpenAPI 尚未收录，合并前需要三组评审。原有接口保留。

- POST /api/v1/prescriptions/ai-recommendations 接收 clinical（ClinicalInfoDTO）及 diagnosisId。后端按已确认诊断、过敏史和当前用药初筛。模型对可用候选排序，返回含 drug 和 reason 的列表。不得把列表当作联合用药方案。
- POST /api/v1/prescriptions/ai-plan 额外接收按推荐顺序排列的 drugIds 和 Idempotency-Key 请求头。后端重新验证候选和药物关系，模型选择单个候选并给出 assessment 与 reviewPoints。返回 prescription 和 decision。模型文字只在本次页面展示，修改后失效，重放请求只返回已保存处方。
- 所有用法用量均待医生核定。编辑后复查并明确确认才可在演练库完成保存。用药核对只覆盖现有规则，资料不足时不允许提交。
