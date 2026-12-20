-- Local rx_preview only. Keep existing decisions, including disabled rules.
INSERT INTO rx_indication(diagnosis_code,drug_id,allowed,reason)
SELECT 'G44.2',d.id,TRUE,'紧张型头痛急性期候选 · NICE CG150 · 说明书索引「头痛」'
FROM rx_drug d
JOIN rx_indication h ON h.drug_id=d.id AND h.diagnosis_code='R51' AND h.allowed=TRUE
LEFT JOIN rx_indication g ON g.drug_id=d.id AND g.diagnosis_code='G44.2'
WHERE DATABASE()='rx_preview' AND d.drug_code IN ('TW-DHY05106239400','TW-DHY00103966207') AND g.id IS NULL;
