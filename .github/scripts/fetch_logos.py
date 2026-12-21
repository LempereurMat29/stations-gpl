"""Télécharge, au moment du build, le logo de chaque enseigne de app/src/main/assets/brands.json
(propriété Wikidata P154, image Wikimedia Commons réduite en PNG) dans assets/logos/<Q>.png.
Un logo introuvable est simplement ignoré : l'appli affiche alors les initiales."""
import json, os, time, urllib.parse, urllib.request

ASSETS = "app/src/main/assets"
UA = "StationsGPL-build/1.0 (https://github.com/LempereurMat29/stations-gpl)"
out = os.path.join(ASSETS, "logos")
os.makedirs(out, exist_ok=True)
qids = sorted(set(json.load(open(os.path.join(ASSETS, "brands.json")))["names"].values()))

def get(url):
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=30) as r:
        return r.read()

files = {}
for i in range(0, len(qids), 40):
    ids = "|".join(qids[i:i + 40])
    data = json.loads(get("https://www.wikidata.org/w/api.php?action=wbgetentities&format=json&props=claims&ids=" + ids))
    for q, ent in data.get("entities", {}).items():
        claims = ent.get("claims", {})
        for prop in ("P8972", "P154"):  # logo réduit, sinon logo
            vals = [c for c in claims.get(prop, []) if c.get("rank") != "deprecated"]
            vals.sort(key=lambda c: c.get("rank") != "preferred")
            if vals and vals[0]["mainsnak"].get("datavalue"):
                files[q] = vals[0]["mainsnak"]["datavalue"]["value"]
                break

ok = 0
for q, name in sorted(files.items()):
    url = "https://commons.wikimedia.org/wiki/Special:FilePath/" + urllib.parse.quote(name.replace(" ", "_")) + "?width=120"
    try:
        png = get(url)
        if png[:8] == b"\x89PNG\r\n\x1a\n" or png[:3] == b"\xff\xd8\xff":
            open(os.path.join(out, q + ".png"), "wb").write(png)
            ok += 1
        else:
            print("pas une image :", q, name)
    except Exception as e:
        print("échec :", q, name, e)
    time.sleep(0.3)
print(f"logos : {ok} téléchargés sur {len(qids)} enseignes ({len(files)} avec un logo sur Wikidata)")
