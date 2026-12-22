# 药品资料

本目录的 `catalog.jsonl` 是整理后的台湾食药署开放药品资料，`rules.txt` 是项目整理的诊断检索关联；`seed.py` 用两者生成数据库导入 SQL。应用读取同目录的 `rules.txt`、`catalog.jsonl`，可通过 `RX_TRAINING_RULES` 指向 `rules.txt` 的绝对路径。`adult-usage.json` 是可选的成人教学参考，实际使用取决于服务端配置。

资料来自[未注销药品许可证](https://data.gov.tw/dataset/9123)和[药品详细处方成分](https://data.gov.tw/dataset/9121)，按[政府资料开放授权条款](https://data.gov.tw/license)整理；中文名称及诊断关联经项目处理。`extract.py`、`refresh.py` 和 `names.txt` 用于可选的扩展资料更新，不是初始化新库的必要步骤。

炉甘石洗剂单独保存在 `../007_calamine_training.sql`，来源及说明见该文件。以上目录仅供虚构病例和课程演示，不能代表医院库存或完整药品说明书。
