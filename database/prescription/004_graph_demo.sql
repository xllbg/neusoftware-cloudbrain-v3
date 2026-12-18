-- Optional classroom examples. Run once after 002 and 003 in a demo database only.
START TRANSACTION;
INSERT INTO rx_drug(drug_code,name,specification,unit,ingredient,source_version) VALUES
 ('LAB-481','云杉片','12 片 / 盒','片','成分 K','RX-LAB-2'),
 ('LAB-482','溪桥片','18 片 / 盒','片','成分 M','RX-LAB-2'),
 ('LAB-483','青禾片','10 片 / 盒','片','成分 N','RX-LAB-2'),
 ('LAB-484','星原片','20 片 / 盒','片','成分 P','RX-LAB-2');
INSERT INTO rx_ingredient_edge(drug_id,ingredient,source_version)
 SELECT id,'成分 K','RX-LAB-2' FROM rx_drug WHERE drug_code='LAB-482';
INSERT INTO rx_indication(diagnosis_code,drug_id,allowed,reason)
 SELECT 'LAB48',id,TRUE,'教学案例 48 候选集' FROM rx_drug WHERE drug_code IN ('LAB-481','LAB-482','LAB-483','LAB-484');
INSERT INTO rx_interaction(drug_a_id,drug_b_id,risk,reason)
 SELECT LEAST(a.id,b.id),GREATEST(a.id,b.id),
 CASE b.drug_code WHEN 'LAB-482' THEN 'BLOCK' WHEN 'LAB-483' THEN 'WARNING' ELSE 'PASS' END,
 CASE b.drug_code WHEN 'LAB-482' THEN '课堂规则 K1：禁止组合' WHEN 'LAB-483' THEN '课堂规则 K2：需要调整' ELSE '课堂规则 K3：允许组合' END
 FROM rx_drug a JOIN rx_drug b ON b.drug_code IN ('LAB-482','LAB-483','LAB-484') WHERE a.drug_code='LAB-481';
COMMIT;
