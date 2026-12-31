"""Copernicus GLO-90 terrain of the tiles that data.py lists: data.py tiles | getdem.py"""
import concurrent.futures as f,urllib.request,os,sys
D=os.environ.get("DEM","dem")+"/"
def g(a):
    la,lo=a; p=f"{D}{la}_{lo}.tif"
    if os.path.exists(p) or os.path.exists(p+".none"): return 0
    n=f"Copernicus_DSM_COG_30_N{la:02d}_00_{'E' if lo>=0 else 'W'}{abs(lo):03d}_00_DEM"
    for t in range(5):
        try:
            urllib.request.urlretrieve(f"https://copernicus-dem-90m.s3.amazonaws.com/{n}/{n}.tif",p+".t"); os.rename(p+".t",p); return 1
        except urllib.error.HTTPError as e:
            if e.code==404: open(p+".none","w"); return 2
        except Exception as e: pass
    return ("ERR",a)
T=[tuple(map(int,l.split())) for l in sys.stdin]
with f.ThreadPoolExecutor(12) as x: r=list(x.map(g,T))
print("new",r.count(1),"sea",r.count(2),"err",[i for i in r if isinstance(i,tuple)])
