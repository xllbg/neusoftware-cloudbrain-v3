# 处方模块数据库

在三组共用的 MySQL 8.4 测试库中，按顺序执行 `001_prescription.sql`、`003_evidence.sql`、`006_diagnosis_alias.sql` 和 `007_calamine_training.sql`。其中 007 是炉甘石洗剂教学资料，可以重复执行；其他建表脚本用于新库，请勿在已有表的库中重复执行。

药品目录和诊断关联由 `training/seed.py` 读取 `training/catalog.jsonl` 与 `training/rules.txt` 生成 SQL。新库在建表后将脚本输出导入同一数据库；该导入用于空药库，不要重复导入。资料来源和用法见 [training 说明](training/README.md)。

例如从仓库根目录运行（将用户名和数据库名换成自己的）：

```powershell
python database/prescription/training/seed.py | mysql --default-character-set=utf8mb4 -u YOUR_USER -p YOUR_DATABASE
```

`backend/src/test/resources/prescription/002_demo.sql` 和 `004_graph_demo.sql` 仅供自动测试使用，不作为联合演示药库。004 依赖 002 和 003。

处方模块通过共享接口读取接诊、健康资料和归档状态；病历模块通过 `DiagnosisQueryApi`、`PrescriptionQueryApi` 读取已确认的数据。其他组不需要直接查询 `rx_` 表。确认保存仍需接入公共身份、幂等和工具调用能力。
