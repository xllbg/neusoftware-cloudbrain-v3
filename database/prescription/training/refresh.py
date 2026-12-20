"""Refresh the independent TFDA index. No encounter or prescription data leaves the server."""
import argparse
import datetime as dt
import shutil
import subprocess
import sys
import tempfile
import time
import urllib.request
from pathlib import Path

def refresh(target):
    target.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=target.parent) as temp:
        files = []
        for dataset in (37, 43):
            path = Path(temp)/str(dataset)
            with urllib.request.urlopen(f"https://data.fda.gov.tw/data/opendata/export/{dataset}/csv", timeout=60) as response:
                if not response.url.startswith("https://"):
                    raise ValueError("HTTPS required")
                with path.open("wb") as out:
                    shutil.copyfileobj(response, out)
            files.append(path)
        index = Path(temp)/"index"
        subprocess.run([sys.executable, Path(__file__).with_name("extract.py"), *files,
                        "--extended", "--date", dt.date.today().strftime("%Y/%m/%d"),
                        "--output", index], check=True, timeout=180)
        count = len(index.read_bytes().splitlines())
        if count < 100:
            raise ValueError("Incomplete TFDA export")
        index.replace(target)
        print("TFDA products:", count, flush=True)

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("target", type=Path)
    parser.add_argument("--weekly", action="store_true")
    args = parser.parse_args()
    while True:
        try:
            refresh(args.target)
        except Exception:
            if not args.weekly:
                raise
            print("TFDA refresh failed, retry in 1 hour", file=sys.stderr, flush=True)
            time.sleep(3600)
            continue
        if not args.weekly:
            break
        time.sleep(7*86400)
