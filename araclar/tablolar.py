"""Ekran koruyucu tablo listesini Wikidata'dan üretir: app/src/main/assets/tablolar.tsv
Empresyonist ressamların bilinen (en az 2 Vikipedi maddesi olan) tabloları; görseller Wikimedia Commons'ta, telifsiz.
Sütunlar: dosya, ad, ressam, yıl, müze, boyut (cm), kısa hikâye (İngilizce Vikipedi özetinin ilk 2 cümlesi; yoksa boş).
Çalıştır: python3 araclar/tablolar.py"""
import json, os, re, time, urllib.error, urllib.parse, urllib.request
RESSAMLAR = "Q296 Q39931 Q46373 Q134741 Q40599 Q173223 Q175130 Q105320 Q295144 Q207298 Q436844"
Q = """SELECT ?item ?itemLabel ?creatorLabel (SAMPLE(?image) AS ?img) (MIN(YEAR(?inc)) AS ?yil)
  (SAMPLE(?muzeAd) AS ?muze) (SAMPLE(?boy) AS ?b) (SAMPLE(?en) AS ?e) (SAMPLE(?enw) AS ?vp) WHERE {
  VALUES ?creator { %s }
  ?item wdt:P31 wd:Q3305213; wdt:P170 ?creator; wdt:P18 ?image; wikibase:sitelinks ?links.
  OPTIONAL { ?item wdt:P571 ?inc }
  OPTIONAL { ?item wdt:P195 ?m. ?m rdfs:label ?muzeAd. FILTER(LANG(?muzeAd) = "en") }
  OPTIONAL { ?item p:P2048/psv:P2048 [ wikibase:quantityAmount ?boy; wikibase:quantityUnit wd:Q174728 ] }
  OPTIONAL { ?item p:P2049/psv:P2049 [ wikibase:quantityAmount ?en; wikibase:quantityUnit wd:Q174728 ] }
  OPTIONAL { ?enw schema:about ?item; schema:isPartOf <https://en.wikipedia.org/> }
  FILTER(?links >= 2)
  SERVICE wikibase:label { bd:serviceParam wikibase:language "en". }
} GROUP BY ?item ?itemLabel ?creatorLabel""" % " ".join("wd:" + q for q in RESSAMLAR.split())
url = "https://query.wikidata.org/sparql?" + urllib.parse.urlencode({"query": Q})
req = urllib.request.Request(url, headers={"Accept": "application/sparql-results+json", "User-Agent": "TvAnaEkran-build/1.0"})
d = json.load(urllib.request.urlopen(req, timeout=120))["results"]["bindings"]
UA = {"User-Agent": "TvAnaEkran-build/1.0"}
HATA = []
def hikaye(vp):
    """Vikipedi özetinin ilk iki cümlesi, en fazla ~220 harf."""
    if not vp: return ""
    j = None
    for deneme in range(4):
        try:
            j = json.load(urllib.request.urlopen(urllib.request.Request(
                "https://en.wikipedia.org/api/rest_v1/page/summary/" + vp.rsplit("/", 1)[1], headers=UA), timeout=30))
            time.sleep(0.2); break
        except urllib.error.HTTPError as h:
            if h.code == 404: return ""
            time.sleep(2 * (deneme + 1))
        except Exception: time.sleep(2 * (deneme + 1))
    if not j: HATA.append(vp); return ""
    cumle = re.split(r"(?<=[.!?])\s+(?=[A-Z])", (j.get("extract") or "").strip())
    out = ""
    for c in cumle:
        if out and len(out) + len(c) > 220: break
        out = (out + " " + c).strip()
    if len(out) > 300: out = out[:out.rfind(" ", 0, 280)].rstrip(",;:") + "…"
    return out
def sayi(x, k):
    v = x.get(k, {}).get("value")
    return ("%g" % round(float(v))) if v else ""
satirlar, gor = [], set()
for x in d:
    ad = x["itemLabel"]["value"]
    if ad.startswith("Q") and ad[1:].isdigit(): continue  # adı olmayan
    dosya = urllib.parse.unquote(x["img"]["value"].rsplit("/", 1)[1])
    if dosya in gor or not dosya.lower().endswith((".jpg", ".jpeg", ".png", ".tif", ".tiff")): continue
    gor.add(dosya)
    yil = x.get("yil", {}).get("value", "")
    b, e = sayi(x, "b"), sayi(x, "e")
    boyut = f"{b} × {e} cm" if b and e else ""
    muze = x.get("muze", {}).get("value", "")
    satirlar.append("\t".join(s.replace("\t", " ").replace("\n", " ") for s in
        (dosya, ad, x["creatorLabel"]["value"], yil, muze, boyut, hikaye(x.get("vp", {}).get("value")))))
satirlar.sort()
yol = os.path.join(os.path.dirname(__file__), "..", "app/src/main/assets/tablolar.tsv")
open(yol, "w").write("\n".join(satirlar) + "\n")
print(len(satirlar), "tablo; okunamayan hikâye:", len(HATA))
