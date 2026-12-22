# 药品资料

`catalog.jsonl` 为药品资料，`rules.txt` 为诊断检索关联，`seed.py` 用两者生成数据库导入 SQL。应用可通过 `RX_TRAINING_RULES` 指向 `rules.txt` 的绝对路径。

药品数据来源：[未注销药品许可证](https://data.gov.tw/dataset/9123)、[药品详细处方成分](https://data.gov.tw/dataset/9121)；按[政府资料开放授权条款](https://data.gov.tw/license)整理。
