"""Ajoute la correction de position décrite dans une issue au fichier corrections/positions.json.

L'issue (créée depuis l'appli) contient un bloc :
```json
{"id": "29200015", "lat": 48.41234, "lon": -4.49012}
```
"""
import json
import os
import re
import sys

body = os.environ.get("ISSUE_BODY", "")
m = re.search(r"```json\s*(\{.*?\})\s*```", body, re.S)
if not m:
    sys.exit("Aucun bloc json trouvé dans l'issue")
c = json.loads(m.group(1))
sid = str(c["id"]).strip()
lat, lon = float(c["lat"]), float(c["lon"])
if not (re.fullmatch(r"\d{5,10}", sid) and 41 < lat < 52 and -6 < lon < 10):
    sys.exit(f"Correction invalide : {c}")

path = "corrections/positions.json"
data = json.load(open(path, encoding="utf-8"))
data = [d for d in data if str(d.get("id")) != sid]
data.append({"id": sid, "lat": round(lat, 6), "lon": round(lon, 6),
             "issue": int(os.environ.get("ISSUE_NUMBER", "0"))})
data.sort(key=lambda d: d["id"])
with open(path, "w", encoding="utf-8") as f:
    json.dump(data, f, ensure_ascii=False, indent=1)
    f.write("\n")
print(f"Station {sid} -> {lat}, {lon}")
