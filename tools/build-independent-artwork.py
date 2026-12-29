#!/usr/bin/env python3
"""Build only independent official TMDB image references matched by exact title and year.
No JustWatch requests, no downloaded/rehosted image binaries, no private IPTV URLs.
Run only with the owner's properly licensed TMDB application read token and attribution.
"""
import argparse, gzip, json, os, re, sys, time, unicodedata, urllib.parse, urllib.request, urllib.error
API="https://api.themoviedb.org/3"
NAMES=("VOL·İ","Jai Bhim","Dövüş Kulübü","Forrest Gump","Yüzüklerin Efendisi: Yüzük Kardeşliği","Yüzüklerin Efendisi: İki Kule","Yüzüklerin Efendisi: Kralın Dönüşü")
def norm(s):
    return "".join(c for c in unicodedata.normalize("NFKC",s or "").casefold().replace("\u0307","").replace("ı","i") if c.isalnum())
def main():
    p=argparse.ArgumentParser()
    p.add_argument("--source",default="paketler/stream.json.gz")
    p.add_argument("--output",default="paketler/tmdb-independent-artwork.json.gz")
    p.add_argument("--limit",type=int,default=4500)
    p.add_argument("--license-confirmed",action="store_true")
    args=p.parse_args()
    token=os.environ.get("TMDB_READ_ACCESS_TOKEN") or os.environ.get("TMDB_TOKEN")
    if not token or not args.license_confirmed:
        raise SystemExit("BLOCKED: owner-authorized TMDB application read token and appropriate license confirmation required.")
    def api(path,params=None):
        url=API+path+("?" + urllib.parse.urlencode(params) if params else "")
        for attempt in range(4):
            try:
                req=urllib.request.Request(url,headers={"Authorization":"Bearer "+token,"Accept":"application/json"})
                with urllib.request.urlopen(req,timeout=15) as response:
                    result=json.load(response)
                time.sleep(.3)
                return result
            except urllib.error.HTTPError as e:
                if e.code in (401,403):raise SystemExit("TMDB credential/permission rejected; no alternate credentials used.")
                if e.code==429 or e.code>=500:
                    delay=e.headers.get("Retry-After","")
                    time.sleep(min(60,int(delay) if delay.isdigit() else 3+attempt*3));continue
                return {}
            except (OSError,ValueError):
                time.sleep(2+attempt);continue
        return {}
    conf=api("/configuration").get("images",{})
    base=conf.get("secure_base_url")
    if base!="https://image.tmdb.org/t/p/" or "w342" not in conf.get("poster_sizes",[]) or "w1280" not in conf.get("backdrop_sizes",[]):
        raise SystemExit("Official TMDB image configuration unavailable or changed; stop.")
    with gzip.open(args.source,"rt",encoding="utf-8") as f:old=json.load(f)
    unique={}
    for section in ("meta","items"):
        for a in old.get(section,[]):
            t=a.get("t");y=a.get("y");kind="tv" if a.get("k")=="show" else "movie"
            if not isinstance(t,str) or not isinstance(y,int) or y<1980:continue
            k=(kind,norm(t),y)
            entry=unique.setdefault(k,{"t":t,"o":a.get("o"),"y":y,"kind":kind,"votes":0})
            entry["votes"]=max(entry["votes"],int(a.get("n") or 0))
            if not entry["o"] and a.get("o"):entry["o"]=a["o"]
    priority={norm(t):i for i,t in enumerate(NAMES)}
    entries=sorted(unique.values(),key=lambda e:(priority.get(norm(e["t"]),999),-e["votes"],e["t"]))
    result={};matched=set();ambiguous=0
    def path(x):
        return x if isinstance(x,str) and re.fullmatch(r"/[A-Za-z0-9_-]+\.(jpg|jpeg|png|webp)",x,re.I) else None
    for i,e in enumerate(entries[:max(1,args.limit)]):
        wanted={norm(e["t"]),norm(e["o"])}-{""}
        candidates={}
        for query in dict.fromkeys([e.get("o"),e["t"]]):
            if not query:continue
            params={"query":query,"language":"tr-TR","include_adult":"false",
                    ("first_air_date_year" if e["kind"]=="tv" else "year"):e["y"]}
            r=api("/search/"+e["kind"],params)
            for item in r.get("results",[]):
                title=item.get("title") or item.get("name")
                original=item.get("original_title") or item.get("original_name")
                date=item.get("release_date") or item.get("first_air_date") or ""
                if str(e["y"])!=date[:4] or not wanted.intersection({norm(title),norm(original)}):continue
                if not item.get("id") or item.get("adult") or not path(item.get("poster_path")):continue
                candidates[item["id"]]=item
        if len(candidates)>1:ambiguous+=1
        if len(candidates)==1:
            item=next(iter(candidates.values()))
            aliases={e["t"],e.get("o"),item.get("title") or item.get("name"),item.get("original_title") or item.get("original_name")}-{None,""}
            for alias in sorted(aliases):
                # Only official API paths; no ratings or other catalogue fields are changed.
                key=f'{e["kind"]}:{item["id"]}:{norm(alias)}:{e["y"]}'
                result[key]={"t":alias,"y":e["y"],"p":path(item.get("poster_path")),"b":path(item.get("backdrop_path"))}
            matched.add(norm(e["t"]))
        if (i+1)%100==0:print(f"checked={i+1} matched={len(matched)} ambiguous={ambiguous}",flush=True)
    missing=[t for t in NAMES if norm(t) not in matched]
    if missing:raise SystemExit("Required reported titles not verified in independent metadata; stop without claiming repair: "+", ".join(missing))
    data={"v":1,"built":int(time.time()),"img":base,"source":"TMDB official API, exact title and release year","items":result}
    tmp=args.output+".tmp"
    with gzip.open(tmp,"wt",encoding="utf-8") as z:json.dump(data,z,ensure_ascii=False,separators=(",",":"))
    os.replace(tmp,args.output)
    print(f"matched={len(matched)} independent_art_refs={len(result)} ambiguous_rejected={ambiguous}")
if __name__=="__main__":main()
