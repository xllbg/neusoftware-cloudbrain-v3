"""Rebuild the curated snapshot from TFDA 37/43 CSV ZIPs, not from live patient data."""
import argparse
import csv
import io
import json
import re
import unicodedata
import zipfile
from collections import Counter, defaultdict
from pathlib import Path

from opencc import OpenCC

here = Path(__file__).resolve().parent
parser = argparse.ArgumentParser()
parser.add_argument("products", type=Path)
parser.add_argument("ingredients", type=Path)
parser.add_argument("--date", required=True, help="YYYY/MM/DD")
parser.add_argument("--output", type=Path, required=True)
parser.add_argument("--extended", action="store_true")
args = parser.parse_args()
cc = OpenCC("t2s")


def rows(path):
    with zipfile.ZipFile(path) as archive:
        entry, = [name for name in archive.namelist() if name.endswith(".csv")]
        with io.TextIOWrapper(archive.open(entry), encoding="utf-8-sig") as csvfile:
            reader = csv.reader(csvfile)
            next(reader)
            yield from reader


def norm(text):
    return cc.convert(unicodedata.normalize("NFKC", text)).strip()


ingredients = defaultdict(list)
for row in rows(args.ingredients):
    ingredients[row[0]].append(row[1:])
meds = dict(l.split() for l in (here/"names.txt").read_text(encoding="utf-8-sig").splitlines())
rules = [l.split() for l in (here/"rules.txt").read_text(encoding="utf-8-sig").splitlines()]
bucket = defaultdict(list)
for source in rows(args.products):
    license_no, code = source[0], source[8]
    if source[1] or source[4] < args.date or source[15] or not source[11] or len(ingredients[license_no]) != 1:
        continue
    item, = ingredients[license_no]
    forms = "錠|膠囊|乳膏|軟膏|眼液|鼻噴|糖漿|顆粒|懸液|吸入"
    if not item[1] or not item[2] or ";;" in source[16] or not re.search(forms, source[12]):
        continue
    key = item[1].upper().split()[0]
    if (not args.extended and key not in meds) or not re.fullmatch("[A-Z0-9]+", code) or len(source[11]) > 800:
        continue
    trade, form, label = map(norm, (source[9],source[12],source[11]))
    if re.search("阴道|栓剂|口腔黏|牙科", form+trade):
        continue
    if key == "HYDROCORTISONE" and item[1] not in ("HYDROCORTISONE","HYDROCORTISONE ACETATE"):
        continue
    if key in ("TERBINAFINE","KETOCONAZOLE","ACYCLOVIR","CLOTRIMAZOLE","HYDROCORTISONE","BUTENAFINE") and "膏" not in form:
        continue
    if key == "OLOPATADINE" and "眼" not in form:
        continue
    if key in ("IBUPROFEN","ACETAMINOPHEN","CETYLPYRIDINIUM","DEXTROMETHORPHAN","METFORMIN") and "锭" not in form:
        continue
    hits = {dx: match[0] for dx,_,_,keys,pattern in rules
            if key in keys.split(",") and (match := re.search(pattern,label))}
    ingredient = norm(item[1])
    generic = meds.get(key, ingredient.split("(")[0].strip().title())[:100]
    bucket[key].append(dict(code=code,license=license_no,trade=trade,original=source[9],
        english=source[10],form=form,ingredient=ingredient[:128],ingredientCode=item[2],generic=generic,
        validThrough=source[4],label=label,hits=hits))

if args.extended:
    counts = Counter(row["code"] for group in bucket.values() for row in group)
    known = {json.loads(line)["code"] for line in (here/"catalog.jsonl").read_text(encoding="utf8").splitlines()}
    with args.output.open("x", encoding="utf8") as out:
        for group in bucket.values():
            for row in group:
                if counts[row["code"]] == 1 and row["code"] not in known and row["trade"] and row["license"] and row["ingredientCode"]:
                    print(json.dumps(row, ensure_ascii=False), file=out)
    raise SystemExit

# Keep one product per ingredient plus any product with additional indication evidence.
selected = []
for key, group in sorted(bucket.items()):
    covered = set()
    for row in sorted(group,key=lambda r:(-len(r["hits"]),len(r["label"]),len(r["trade"]),r["code"])):
        if not covered or row["hits"].keys()-covered:
            selected.append(row)
            covered.update(row["hits"] or ["catalog"])
# Additional single-ingredient labels selected from the same snapshot.
supplement = set("""
DHY05106095909 DHA00202462908 DHY00103400804 DHY00100522502 DHY00104344208
DHY00102864802 DHY00100262602 DHY00100755201 DHY00102139901 DHY00102649101
DHA05202654301 DHY00102668307
""".split())
for key in sorted(bucket):
    for row in sorted(bucket[key], key=lambda r: r["code"]):
        if row["code"] in supplement and not row["hits"] and all(r["code"] != row["code"] for r in selected):
            selected.append(dict(row,supplement=True))
if len(set(r["code"] for r in selected)) != len(selected):
    raise ValueError("Duplicate product code")
if set(dx for r in selected for dx in r["hits"]) != {r[0] for r in rules}:
    raise ValueError("Review uncovered indications before using a new release")
with args.output.open("x",encoding="utf8",newline="\n") as out:
    for row in selected:
        print(json.dumps(row,ensure_ascii=False),file=out)
print(len(selected),len(bucket),sum(len(r["hits"]) for r in selected))
