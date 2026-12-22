-- Synthetic classroom fixtures only. No clinical drug or dosage data.
START TRANSACTION;
INSERT INTO rx_drug(drug_code,name,specification,unit,ingredient,source_version) VALUES
 ('DEMO-A','模拟药物甲','模拟规格','片','模拟成分甲','教学规则-v1'),
 ('DEMO-B','模拟药物乙','模拟规格','片','模拟成分乙','教学规则-v1'),
 ('DEMO-C','模拟药物丙','模拟规格','片','模拟成分丙','教学规则-v1');
INSERT INTO rx_indication(diagnosis_code,drug_id,allowed,reason)
 SELECT 'DEMO01',id,TRUE,'匹配模拟诊断 DEMO01' FROM rx_drug WHERE drug_code IN ('DEMO-A','DEMO-B','DEMO-C');
INSERT INTO rx_interaction(drug_a_id,drug_b_id,risk,reason)
 SELECT LEAST(a.id,b.id),GREATEST(a.id,b.id),
 IF(b.drug_code='DEMO-B','BLOCK','WARNING'),
 IF(b.drug_code='DEMO-B','教学规则 AB 禁止组合','教学规则 AC 需要调整')
 FROM rx_drug a JOIN rx_drug b ON b.drug_code IN ('DEMO-B','DEMO-C') WHERE a.drug_code='DEMO-A';
COMMIT;
