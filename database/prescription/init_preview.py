"""Create a fresh local preview schema. Never replace an existing schema."""
import argparse
import getpass
import os
from pathlib import Path
import subprocess
import sys

root = Path(__file__).resolve().parents[2]
parser = argparse.ArgumentParser()
parser.add_argument("--user", required=True)
parser.add_argument("--port", type=int, default=3306)
args = parser.parse_args()
seed = subprocess.check_output([sys.executable, str(root / "database/prescription/training/seed.py")])
sql = b"CREATE DATABASE rx_preview CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;\nUSE rx_preview;\n"
for name in ("001_prescription.sql", "003_evidence.sql", "006_diagnosis_alias.sql"):
    sql += (root / "database/prescription" / name).read_bytes() + b"\n"
sql += seed + b"\n" + (root / "database/prescription/007_calamine_training.sql").read_bytes()
sql += b"\nSELECT COUNT(*) AS products FROM rx_drug;\n"
password = os.environ.get("DB_PASSWORD") or getpass.getpass("Local MySQL password: ")
subprocess.run(["mysql", "--no-defaults", "--host=127.0.0.1", "--port="+str(args.port),
                "--user="+args.user, "--default-character-set=utf8mb4"], input=sql,
               env=dict(os.environ, MYSQL_PWD=password), check=True)
