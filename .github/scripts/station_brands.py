"""Enseigne de chaque station du flux officiel des prix des carburants.

Le flux officiel ne donne pas l'enseigne. On la prend dans OpenStreetMap :
toutes les stations-service de France (une seule requête Overpass), rapprochées
des stations officielles par leur identifiant (ref:FR:prix-carburants) ou, à défaut,
par la station OSM la plus proche à moins de 150 m.
Résultat : data/stations-brands.json = {"updated": ..., "stations": {id: [enseigne, Qwikidata]}}."""
import json, math, sys, time, urllib.parse, urllib.request
from datetime import datetime, timezone

UA = "StationsGPL-build/1.0 (https://github.com/LempereurMat29/stations-gpl)"
FUEL = ("https://data.economie.gouv.fr/api/explore/v2.1/catalog/datasets/"
        "prix-des-carburants-en-france-flux-instantane-v2/exports/json?select=id,geom")
OVERPASS = ["https://overpass.openstreetmap.fr/api/interpreter",
            "https://overpass-api.de/api/interpreter",
            "https://overpass.kumi.systems/api/interpreter",
            "https://overpass.private.coffee/api/interpreter"]
# France métropolitaine découpée en carrés de 2° pour des requêtes légères.
TILES = [(la, lo, la + 2, lo + 2) for la in range(41, 51, 2) for lo in range(-6, 10, 2)]


def fetch(url, data=None, timeout=900):
    req = urllib.request.Request(url, data=data, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return r.read()


official = []
for s in json.loads(fetch(FUEL)):
    g = s.get("geom") or {}
    if g.get("lat") is not None and g.get("lon") is not None:
        official.append((str(s["id"]), float(g["lat"]), float(g["lon"])))
print("stations officielles :", len(official))

osm, failed = [], 0
for (s_, w, n, e) in TILES:
    q = f'[out:json][timeout:90];nwr["amenity"="fuel"]({s_},{w},{n},{e});out center tags;'
    for attempt in range(4):
        url = OVERPASS[attempt % len(OVERPASS)]
        try:
            raw = fetch(url, urllib.parse.urlencode({"data": q}).encode(), timeout=120)
            osm += json.loads(raw)["elements"]
            break
        except Exception as ex:
            print("échec", (s_, w), url, ex)
            time.sleep(5 * (attempt + 1))
    else:
        failed += 1
    time.sleep(2)
print("stations OSM :", len(osm), "· carrés en échec :", failed)
if not osm:
    sys.exit("aucune réponse Overpass")

names = json.load(open("app/src/main/assets/brands.json"))["names"]


def qid_for(name):
    n = name.lower().strip()
    if n in names:
        return names[n]
    best = max((k for k in names if len(k) >= 3 and n.startswith(k)), key=len, default=None)
    return names[best] if best else ""


by_ref, grid = {}, {}
for e in osm:
    t = e.get("tags") or {}
    name = (t.get("brand") or t.get("name") or "").strip()
    if not name:
        continue
    lat = e.get("lat", (e.get("center") or {}).get("lat"))
    lon = e.get("lon", (e.get("center") or {}).get("lon"))
    if lat is None or lon is None:
        continue
    q = t.get("brand:wikidata", "")
    q = q if q.startswith("Q") and q[1:].isdigit() else qid_for(name)
    item = (lat, lon, name, q)
    for ref in (t.get("ref:FR:prix-carburants") or "").split(";"):
        if ref.strip():
            by_ref[ref.strip()] = item
    grid.setdefault((round(lat * 100), round(lon * 100)), []).append(item)


def dist(a1, o1, a2, o2):
    x = math.radians(o2 - o1) * math.cos(math.radians((a1 + a2) / 2))
    return 6371000 * math.hypot(x, math.radians(a2 - a1))


out = {}
for sid, lat, lon in official:
    item = by_ref.get(sid)
    if not item:
        gx, gy = round(lat * 100), round(lon * 100)
        near = [(dist(lat, lon, i[0], i[1]), i) for dx in (-1, 0, 1) for dy in (-1, 0, 1)
                for i in grid.get((gx + dx, gy + dy), [])]
        near = [n for n in near if n[0] <= 150]
        if near:
            item = min(near, key=lambda n: n[0])[1]
    if item:
        out[sid] = [item[2], item[3]]

print(f"enseignes trouvées : {len(out)} sur {len(official)} stations")
if len(out) < len(official) * 0.5:
    sys.exit("trop peu de correspondances, fichier non mis à jour")
import os
os.makedirs("data", exist_ok=True)
json.dump({"updated": datetime.now(timezone.utc).strftime("%Y-%m-%d"), "stations": dict(sorted(out.items()))},
          open("data/stations-brands.json", "w"), ensure_ascii=False, separators=(",", ":"))
