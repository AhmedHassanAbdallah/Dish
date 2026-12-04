"""Copies channel-files/smarttv into assets/smarttv and writes assets/smarttv/index.json
(brand, folder = TV model or Samsung SEI version, name, asset) for the in-app smart-TV picker.
Run: python3 tools/make_smarttv_index.py"""
import json, os, re, shutil, zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, "..", "channel-files", "smarttv")
DST = os.path.join(HERE, "..", "assets", "smarttv")
os.makedirs(DST, exist_ok=True)
entries = []
for f in sorted(os.listdir(SRC)):
    p = os.path.join(SRC, f)
    if f.lower().endswith(".tll"):
        head = open(p, "rb").read(4096).decode("utf-8", "ignore")
        m = re.search(r"<ModelName[^>]*>([^<]+)</ModelName>", head)
        model = m.group(1).strip() if m else "LG"
        entries.append({"brand": "lg", "folder": "LG " + model, "variant": "", "name": f, "asset": "smarttv/" + f, "family": model})
    elif f.lower().endswith(".zip"):
        sei = ""
        try:
            with zipfile.ZipFile(p) as z:
                meta = z.read("metadata.xml").decode("utf-8", "ignore")
                m = re.search(r"<SEI_VERSION>(\d+)</SEI_VERSION>", meta)
                sei = m.group(1) if m else ""
        except Exception:
            pass
        folder = "Samsung • إصدار " + sei if sei else "Samsung"
        entries.append({"brand": "samsung", "folder": folder, "variant": "", "name": f, "asset": "smarttv/" + f, "family": sei})
    else:
        continue
    shutil.copyfile(p, os.path.join(DST, f))
entries.sort(key=lambda e: (e["brand"], e["folder"], e["name"]))
with open(os.path.join(DST, "index.json"), "w", encoding="utf-8") as o:
    json.dump(entries, o, ensure_ascii=False, indent=1)
print(len(entries), "smart-TV files indexed")
