-- 虚构教学环境药品资料；不代表医院库存或任何生产企业的产品。
-- 国家药品标准（成分及剂型）：https://yjj.gxzf.gov.cn/yp/ypbz/P020201027638393959056.pdf
-- 北京市卫健委（用途和注意事项）：https://wjw.beijing.gov.cn/bmfw_20143/jkzs/jksh/202406/t20240613_3711490.html
-- 对应商品说明书示例（注意事项以实际产品为准）：https://www.zjhpyy.com/goods/48538.jhtml
START TRANSACTION;
INSERT INTO rx_drug(drug_code,name,specification,unit,ingredient,source_version)
SELECT 'CN-CALAMINE-LOTION','炉甘石洗剂','洗剂，规格以实物为准','瓶','炉甘石','国家药品标准/北京市卫健委'
WHERE NOT EXISTS (SELECT 1 FROM rx_drug WHERE drug_code='CN-CALAMINE-LOTION');

INSERT INTO rx_ingredient_edge(drug_id,ingredient,source_version)
SELECT d.id,'氧化锌','国家药品标准' FROM rx_drug d
WHERE d.drug_code='CN-CALAMINE-LOTION'
AND NOT EXISTS (SELECT 1 FROM rx_ingredient_edge e WHERE e.drug_id=d.id AND e.ingredient='氧化锌');

INSERT INTO rx_ingredient_edge(drug_id,ingredient,source_version)
SELECT d.id,'甘油','国家药品标准' FROM rx_drug d
WHERE d.drug_code='CN-CALAMINE-LOTION'
AND NOT EXISTS (SELECT 1 FROM rx_ingredient_edge e WHERE e.drug_id=d.id AND e.ingredient='甘油');

INSERT INTO rx_indication(diagnosis_code,drug_id,allowed,reason)
SELECT 'L50.9',d.id,TRUE,'急性瘙痒性皮肤病（含荨麻疹）；局部外用，用前摇匀；避免接触眼和黏膜，皮肤破损或渗出、成分过敏者不适用。依据：北京市卫健委公开资料；具体以实际产品说明书为准。'
FROM rx_drug d WHERE d.drug_code='CN-CALAMINE-LOTION'
AND NOT EXISTS (SELECT 1 FROM rx_indication i WHERE i.diagnosis_code='L50.9' AND i.drug_id=d.id);
COMMIT;
