"""Emit MySQL seed on stdout for a fresh, isolated training DB only."""
import json
from pathlib import Path
import sys

sys.stdout.reconfigure(encoding="utf8")
root = Path(__file__).resolve().parent
codes = {l.split()[0]: l.split()[1] for l in (root/"rules.txt").read_text(encoding="utf-8-sig").splitlines()}
seen = set()


def literal(value):
    # Treat imported labels as data regardless of sql_mode.
    return "CONVERT(X'%s' USING utf8mb4)" % value.encode().hex()


print("START TRANSACTION;")
for line in (root/"catalog.jsonl").read_text(encoding="utf8").splitlines():
    row = json.loads(line)
    if "--supplement" in sys.argv and not row.get("supplement"):
        continue
    form = row["form"]
    unit = "支" if "膏" in form else "瓶" if "眼液" in form else "粒" if "胶囊" in form else "片"
    name = row["generic"]+"·"+row["trade"]
    key = "TW-"+row["code"]
    if name in seen or len(name)>128:
        raise ValueError(name)
    seen.add(name)
    values = [key,name,form+" · "+row["ingredient"],unit,row["generic"],"TFDA "+row["license"]]
    print("INSERT INTO rx_drug(drug_code,name,specification,unit,ingredient,source_version) SELECT "+
          ",".join(map(literal,values)) +
          (" WHERE DATABASE()='rx_preview' AND NOT EXISTS (SELECT 1 FROM rx_drug WHERE drug_code="+literal(key)+")"
           if "--supplement" in sys.argv else "")+";")
    print("SET @drug=LAST_INSERT_ID();")
    # Existing databases receive supplement associations through the separate migration.
    if "--supplement" in sys.argv:
        continue
    for code, phrase in row["hits"].items():
        if not phrase or phrase not in row["label"]:
            raise ValueError(code)
        reason = codes[code]+" · 说明书索引「"+phrase+"」"
        if code == "G44.2":
            reason = "紧张型头痛急性期候选 · NICE CG150 · 说明书索引「头痛」"
        print("INSERT INTO rx_indication(diagnosis_code,drug_id,allowed,reason) VALUES ("+
              literal(code)+",@drug,TRUE,"+literal(reason)+");")
print("COMMIT;")
