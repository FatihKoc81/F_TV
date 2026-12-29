#!/usr/bin/env python3
"""Build only independent official TMDB image references matched by exact title and year.
No JustWatch requests, no downloaded/rehosted image binaries, no private IPTV URLs.
Run only with the owner's properly licensed TMDB application read token and attribution.
"""
import argparse, gzip, json, os, re, sys, time, unicodedata, urllib.parse, urllib.request, urllib.error, threading
from concurrent.futures import ThreadPoolExecutor
from collections import defaultdict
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
    p.add_argument("--min-top-coverage",type=float,default=.95)
    args=p.parse_args()
    token=os.environ.get("TMDB_READ_ACCESS_TOKEN") or os.environ.get("TMDB_TOKEN")
    if not token or not args.license_confirmed:
        raise SystemExit("BLOCKED: owner-authorized TMDB application read token and appropriate license confirmation required.")
    rate=threading.Lock();next_at=[0.0]
    permission_denied=threading.Event()
    def api(path,params=None):
        url=API+path+("?" + urllib.parse.urlencode(params) if params else "")
        for attempt in range(4):
            if permission_denied.is_set():raise RuntimeError('TMDB permission denied')
            with rate:
                wait=next_at[0]-time.monotonic()
                if wait>0:time.sleep(wait)
                next_at[0]=time.monotonic()+.17 # at most 6 requests/sec across all workers
            try:
                req=urllib.request.Request(url,headers={"Authorization":"Bearer "+token,"Accept":"application/json"})
                with urllib.request.urlopen(req,timeout=15) as response:
                    result=json.load(response)
                return result
            except urllib.error.HTTPError as e:
                if e.code in (401,403):
                    permission_denied.set();raise RuntimeError("TMDB credential/permission rejected; no alternate credentials used.")
                if e.code==429 or e.code>=500:
                    delay=e.headers.get("Retry-After","")
                    pause=min(90,int(delay) if delay.isdigit() else 3+attempt*3)
                    with rate:next_at[0]=max(next_at[0],time.monotonic()+pause)
                    continue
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
            entry=unique.setdefault(k,{"t":t,"o":a.get("o"),"y":y,"kind":kind,"votes":0,"score":0.0,"genres":set()})
            entry["votes"]=max(entry["votes"],int(a.get("n") or 0))
            entry["score"]=max(entry["score"],float(a.get("v")or 0))
            entry["genres"].update(a.get("g")or [])
            if not entry["o"] and a.get("o"):entry["o"]=a["o"]
    priority={norm(t):i for i,t in enumerate(NAMES)}
    entries=sorted(unique.values(),key=lambda e:(priority.get(norm(e["t"]),999),-e["votes"],e["t"]))
    result={};matched=set();matched_ids=set();ambiguous=0
    def path(x):
        return x if isinstance(x,str) and re.fullmatch(r"/[A-Za-z0-9_-]+\.(jpg|jpeg|png|webp)",x,re.I) else None
    def aliases(item):
        return {norm(item.get("title") or item.get("name")),norm(item.get("original_title") or item.get("original_name"))}-{""}
    def itemyear(item):
        s=item.get("release_date") or item.get("first_air_date") or ""
        return int(s[:4]) if s[:4].isdigit() else None
    def eligible(item):
        return item.get("id") and not item.get("adult") and path(item.get("poster_path"))
    # Official bulk discovery provides independent actual image reference paths for
    # thousands of films with far fewer calls than searching every local title.
    discovery=defaultdict(dict)
    jobs=[("movie","vote_average.desc",page) for page in range(1,151)]+[("movie","popularity.desc",page) for page in range(1,101)]+[("tv","popularity.desc",page) for page in range(1,41)]
    def discover(job):
        kind,sort,page=job
        params={"language":"tr-TR","include_adult":"false","sort_by":sort,"page":page}
        if sort=="vote_average.desc":params["vote_count.gte"]=500
        if kind=="movie":params["primary_release_date.gte"]="1980-01-01"
        return kind,api("/discover/"+kind,params).get("results",[])
    with ThreadPoolExecutor(max_workers=8) as pool:
        for kind,rows in pool.map(discover,jobs):
            for item in rows:
                if not eligible(item) or not itemyear(item):continue
                for alias in aliases(item):discovery[(kind,alias,itemyear(item))][item["id"]]=item
    print(f"official discovery identity index={len(discovery)}",flush=True)
    def top_score(e):
        v=e["votes"];m=25000
        return v/(v+m)*e["score"]+m/(v+m)*6.9
    top1000=sorted([e for e in unique.values() if e["kind"]=="movie" and e["votes"]>=10000 and e["score"]>0],key=top_score,reverse=True)[:1000]
    rankkeys={(e["kind"],norm(e["t"]),e["y"]) for e in top1000}
    # Explicit title lookups are required for the reported examples and every
    # high-ranked unmatched/ambiguous film. Do not accept a different release year.
    def search(e):
        wanted={norm(e["t"]),norm(e["o"])}-{""}
        candidates={}
        for alias in wanted:candidates.update(discovery.get((e["kind"],alias,e["y"]),{}))
        required=norm(e["t"]) in priority
        high=(e["kind"],norm(e["t"]),e["y"]) in rankkeys
        if len(candidates)!=1 or required:
            for query in dict.fromkeys([e.get("o"),e["t"]]):
                if not query:continue
                params={"query":query,"language":"tr-TR","include_adult":"false",("first_air_date_year" if e["kind"]=="tv" else "year"):e["y"]}
                r=api("/search/"+e["kind"],params)
                for item in r.get("results",[]):
                    if not eligible(item) or itemyear(item)!=e["y"] or not wanted.intersection(aliases(item)):continue
                    candidates[item["id"]]=item
        return e,candidates
    # Make sure the exact requested ranks and reported titles are included first.
    entries=sorted(unique.values(),key=lambda e:(priority.get(norm(e["t"]),999),0 if (e["kind"],norm(e["t"]),e["y"]) in rankkeys else 1,-e["votes"],e["t"]))
    targets=entries[:max(1,args.limit)]
    with ThreadPoolExecutor(max_workers=8) as pool:
        for i,(e,candidates) in enumerate(pool.map(search,targets)):
            if len(candidates)>1:ambiguous+=1
            if len(candidates)==1:
                item=next(iter(candidates.values()))
                names={e["t"],e.get("o"),item.get("title") or item.get("name"),item.get("original_title") or item.get("original_name")}-{None,""}
                for alias in sorted(names):
                    key=f'{e["kind"]}:{item["id"]}:{norm(alias)}:{e["y"]}'
                    result[key]={"t":alias,"y":e["y"],"p":path(item.get("poster_path")),"b":path(item.get("backdrop_path"))}
                matched.add(norm(e["t"]));matched_ids.add((e["kind"],norm(e["t"]),e["y"]))
            if (i+1)%100==0:print(f"checked={i+1} matched={len(matched_ids)} ambiguous={ambiguous}",flush=True)
    missing=[t for t in NAMES if norm(t) not in matched]
    top_covered=len(rankkeys&matched_ids)
    print(f"TOP coverage={top_covered}/{len(rankkeys)}",flush=True)
    for genre in sorted(set(g for e in top1000 for g in e["genres"])):
        subset={(e["kind"],norm(e["t"]),e["y"]) for e in sorted([a for a in unique.values() if genre in a["genres"] and a["kind"]=="movie"],key=top_score,reverse=True)[:50]}
        if subset:print(f"genre={genre} first50={len(subset&matched_ids)}/{len(subset)}",flush=True)
    if missing:raise SystemExit("Required reported titles not verified in independent metadata; stop without claiming repair: "+", ".join(missing))
    if not rankkeys or top_covered/len(rankkeys)<args.min_top_coverage:raise SystemExit("TOP coverage below required threshold; do not claim full repair.")
    data={"v":1,"built":int(time.time()),"img":base,"source":"TMDB official API, exact title and release year","items":result}
    tmp=args.output+".tmp"
    with gzip.open(tmp,"wt",encoding="utf-8") as z:json.dump(data,z,ensure_ascii=False,separators=(",",":"))
    os.replace(tmp,args.output)
    print(f"matched={len(matched)} independent_art_refs={len(result)} ambiguous_rejected={ambiguous}")
if __name__=="__main__":main()
