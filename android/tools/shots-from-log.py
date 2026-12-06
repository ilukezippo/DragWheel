"""Put the screenshots printed by shots.sh back together: python shots-from-log.py job.log out_dir"""
import base64, sys, os, re
from collections import defaultdict
parts = defaultdict(list)
for line in open(sys.argv[1], encoding="utf-8", errors="ignore"):
    m = re.search(r"SHOT (\S+) ([A-Za-z0-9+/=]+)\s*$", line)
    if m: parts[m.group(1)].append(m.group(2))
os.makedirs(sys.argv[2], exist_ok=True)
for n, p in parts.items():
    open(os.path.join(sys.argv[2], n + ".webp"), "wb").write(base64.b64decode("".join(p)))
    print(n)
