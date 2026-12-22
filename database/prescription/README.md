# 处方模块数据库

在 MySQL 8.4 数据库中，按顺序执行 `001_prescription.sql`、`003_evidence.sql`、`006_diagnosis_alias.sql` 和 `007_calamine_training.sql`。建表脚本用于新库，已有库请勿重复执行。

药品目录和诊断关联由 `training/seed.py` 生成 SQL，建表后导入同一数据库即可；该导入用于空药库，不要重复导入。
