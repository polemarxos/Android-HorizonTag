#!/usr/bin/env python3
"""Builds the map data of HorizonTag: names and terrain, in 1 x 1 degree tiles.

  data.py base OUT              the data inside the app (Greece, the land around it and Cyprus)
  data.py packs OUT [IT FR ..]  one zip for each country, and packs.json

Needs land.parquet and div.parquet (fetch.py), the Copernicus GLO-90 tiles in DEM, and prom (g++ -O2 -o prom prom.cpp).
"""
import duckdb,numpy as np,re,struct,gzip,sys,json,unicodedata,os,zlib,subprocess,zipfile,hashlib,collections,time
import rasterio, rasterio.features as rf, rasterio.transform as rt
from scipy.spatial import cKDTree
from scipy.ndimage import maximum_filter, uniform_filter, label
from shapely import wkb
HERE=os.path.dirname(os.path.abspath(__file__))
DEM=os.environ.get("DEM","dem"); SRC=os.environ.get("SRC","."); TMP=os.environ.get("TMP_DATA",".")
# --- names
T={'α':'a','β':'v','γ':'g','δ':'d','ε':'e','ζ':'z','η':'i','θ':'th','ι':'i','κ':'k','λ':'l','μ':'m','ν':'n','ξ':'x','ο':'o','π':'p','ρ':'r','σ':'s','ς':'s','τ':'t','υ':'y','φ':'f','χ':'ch','ψ':'ps','ω':'o'}
def strip(s): return ''.join(ch for ch in unicodedata.normalize('NFD',s) if unicodedata.category(ch)!='Mn')
def translit(s):
    n=unicodedata.normalize('NFD',s); base=[];mk=[]
    for ch in n:
        if unicodedata.category(ch)=='Mn': mk[-1]+=ch
        else: base.append(ch);mk.append('')
    out='';i=0
    while i<len(base):
        c=base[i];l=c.lower();nx=base[i+1].lower() if i+1<len(base) else '';nm=mk[i+1] if i+1<len(base) else ''
        up=c!=l; r=None;st=1
        dia='\u0308' in nm
        if l in 'αεη' and nx=='υ' and not dia and not mk[i].count('\u0301'):
            a=base[i+2].lower() if i+2<len(base) else ' '
            r=T[l]+('f' if a in 'θκξπστςφχψ ' else 'v');st=2
        elif l=='ο' and nx=='υ' and not dia: r='ou';st=2
        elif l=='γ' and nx in('γ','ξ','χ'): r={'γ':'ng','ξ':'nx','χ':'nch'}[nx];st=2
        elif l=='μ' and nx=='π' and (i==0 or not base[i-1].isalpha()): r='b';st=2
        elif l in T: r=T[l]
        else: r=c;up=False
        if up: r=r[0].upper()+r[1:]
        out+=r;i+=st
    return out
EX=dict(zip('іїєґыэёў',['i','yi','ye','g','y','e','yo','w']))
CY=dict(zip('абвгдежзийклмнопрстуфхцчшщъьѓѕјљњќџ',['a','b','v','g','d','e','zh','z','i','y','k','l','m','n','o','p','r','s','t','u','f','h','ts','ch','sh','sht','a','y','gj','dz','j','lj','nj','kj','dj']))
CY.update(EX)
def cyr(s): return ''.join((CY[c.lower()].capitalize() if c!=c.lower() else CY[c]) if c.lower() in CY else ('ya' if c=='я' else 'Ya' if c=='Я' else 'yu' if c=='ю' else c) for c in s)
GRK=re.compile('[\u0370-\u03ff\u1f00-\u1fff]'); LAT=re.compile('[A-Za-z]')
H=dict(zip("AaBEeHIiKMNoOPpTvXxYyZu","ΑαΒΕεΗΙιΚΜΝοΟΡρΤνΧχΥυΖυ"))
def clean(s):
    if not s: return ''
    s=s.replace('ϵ','ε').replace('ϑ','θ').replace('ϕ','φ').replace('µ','μ').replace('’',"'").strip(" '\"-")
    s=re.sub(r'\s+',' ',s.split(';')[0].split(' / ')[0])
    # words that mix the two alphabets
    s=' '.join(''.join(H.get(c,c) for c in w) if GRK.search(w) and LAT.search(w) else w for w in s.split(' '))
    if GRK.search(s): s=re.sub(r'\s*\([^)]*[A-Za-z][^)]*\)','',s)
    s=re.sub(r'\s*\(?\d{3,4}\s*(m|μ|μ\.|m\.)?\)?$','',s).strip()
    if s.isupper() and len(s)>3: s=s.title()
    return s
def names(nm,gr):
    p=nm['primary'] or ''; co=nm['common'] or {}
    if isinstance(co,list): co=dict(co)
    el=clean(co.get('el')); en=clean(co.get('en')); p=clean(p)
    if not el and GRK.search(p): el=p
    if not en or GRK.search(en): en=p if (LAT.search(p) and not GRK.search(p)) else (translit(el) if el else '')
    if not el: el=en or p
    if not en: en=p
    return cyr(el)[:60],cyr(en)[:60]

con=duckdb.connect()
VERSION="2026.12"

class Region:
    """Terrain and names of a box: n x n points per degree at 3 (m3) and 6 (g) arc seconds."""
    def __init__(s,S,N,W,E,tiles,tag):
        s.S,s.N,s.W,s.E,s.tiles=S,N,W,E,tiles
        s.K=np.cos(np.radians((S+N)/2))*111.32
        s.h3,s.w3=(N-S)*1200+1,(E-W)*1200+1; s.h,s.w=(N-S)*600+1,(E-W)*600+1
        s.f3=f"{TMP}/{tag}.m3"; s.f6=f"{TMP}/{tag}.g6"
        s.m3=np.memmap(s.f3,np.int16,"w+",shape=(s.h3,s.w3)); s.g=np.zeros((s.h,s.w),np.int16)
        for la,lo in tiles:
            p=f"{DEM}/{la}_{lo}.tif"
            if not os.path.exists(p): continue
            with rasterio.open(p) as d: a=d.read(1)
            if a.shape[1]!=1200:  # fewer columns far north
                n=a.shape[1]; x=np.arange(1200)*n/1200; i=x.astype(int); j=np.minimum(i+1,n-1); f=(x-i).astype(np.float32); a=a[:,i]*(1-f)+a[:,j]*f
            a=np.where(a<-420,0,a); r=(N-la-1)*1200; c=(lo-W)*1200
            s.m3[r:r+1200,c:c+1200]=np.rint(a)
        for la,lo in tiles:
            r=(N-la-1)*1200; c=(lo-W)*1200; r0,c0=max(0,r-2),max(0,c-2); w=np.array(s.m3[r0:r+1203,c0:c+1203],np.float32)
            v=0.5*maximum_filter(w,3)[::2,::2]+0.5*(mn:=uniform_filter(w,3)[::2,::2]); v[(w[::2,::2]<=0.3)&(mn<1.5)]=0
            y,x=(r-r0)//2,(c-c0)//2; v=np.rint(v[y:y+601,x:x+601]).astype(np.int16); s.g[r//2:r//2+v.shape[0],c//2:c//2+v.shape[1]]=v
        s.g.tofile(s.f6); pf=f"{TMP}/{tag}.prom"
        subprocess.run([HERE+"/prom",s.f6,str(s.h),str(s.w),pf],check=True)
        P=np.loadtxt(pf,dtype=int,ndmin=2).reshape(-1,4); s.P=P; os.remove(pf); os.remove(s.f6)
        s.pt=cKDTree(np.c_[(N-P[:,0]/600)*111.2,(W+P[:,1]/600)*s.K]) if len(P) else None
    def close(s): del s.m3; os.remove(s.f3)
    def km(s,la,lo): return (la*111.2,lo*s.K)
    def far(s,a,b): return np.hypot((a[0]-b[0])*111.2,(a[1]-b[1])*s.K)
    def has(s,la,lo): return (int(np.floor(la)),int(np.floor(lo))) in s.tiles
    def height(s,la,lo): return int(s.g[int(round((s.N-la)*600)),int(round((lo-s.W)*600))])
    def top(s,la,lo,rad=3):
        r=int(round((s.N-la)*1200)); c=int(round((lo-s.W)*1200)); return float(s.m3[max(0,r-rad):r+rad+1,max(0,c-rad):c+rad+1].max())
    def tile(s,la,lo,coarse):
        r=(s.N-1-la)*600;q=(lo-s.W)*600;t=s.g[r:r+601,q:q+601].astype(np.int32)
        if t.max()<=0 and t.min()>=0: return None
        if coarse: t=np.where(t==1,2,2*np.floor_divide(t+1,2))
        d=t.copy(); d[:,1:]-=t[:,:-1]; d[1:,0]-=t[:-1,0]
        d2=d.copy(); d2[1:,1:]-=d[:-1,1:]
        z=((d2<<1)^(d2>>31)).astype(np.uint16); b=np.concatenate([(z>>8).astype(np.uint8).ravel(),(z&255).astype(np.uint8).ravel()]).tobytes()
        c=zlib.compressobj(9,zlib.DEFLATED,15,9); return c.compress(b)+c.flush()

    def massif(s,p):
        """Points of the same mountain, for when its summit itself is hidden."""
        if not p['f'] and p['pr']<500: return None
        r=int((s.N-p['la'])*600);c0=int((p['lo']-s.W)*600);R=45;r0=max(0,r-R);q0=max(0,c0-R); w=s.g[r0:r+R+1,q0:c0+R+1]
        lb,n=label(w>p['e']-0.6*max(500,min(p['pr'],1200))); a=lb[min(r-r0,w.shape[0]-1),min(c0-q0,w.shape[1]-1)]
        if not a: return None
        w=np.where(lb==a,w,0); sm=[]
        for i in range(0,w.shape[0],7):
            for j in range(0,w.shape[1],7):
                t=w[i:i+7,j:j+7]
                if t.max()>0:
                    x,y=np.unravel_index(t.argmax(),t.shape); sm.append((float(t.max()),s.N-(r0+i+x)/600,s.W+(q0+j+y)/600))
        return dict(area=0,sm=sorted(sm,reverse=True)[1:90],ol=[])

    def places(s,famous):
        B=f"between {s.S} and {s.N} and"
        dv=con.execute(f"select names,class,country,population,x,y from '{SRC}/div.parquet' where y {B} x between {s.W} and {s.E}").fetchall()
        ct=cKDTree([s.km(r[5],r[4]) for r in dv]); cc=[r[2] or '' for r in dv]
        country=lambda la,lo: cc[ct.query(s.km(la,lo))[1]]
        out=[]; P=s.P; pk=[]
        for nm,e,lo,la in con.execute(f"select names,elevation,(x0+x1)/2 x,(y0+y1)/2 y from '{SRC}/land.parquet' where class in ('peak','volcano','hill') and y {B} x between {s.W} and {s.E}").fetchall():
            if not s.has(la,lo): continue
            el,en=names(nm,None)
            if not el or re.fullmatch(r'[\d.,mμ ]+',el): continue
            if re.search(r'high point|^\(|^[A-ZΓКГ]?\d+|\d/\d',el+'|'+en) or el.startswith('('): continue
            d=s.top(la,lo); d0=s.top(la,lo,0); ap=0
            if e is None or not(-25<=e-d<=130 or -20<=e-d0<=90): e=round(d); ap=1
            if e<5 or strip(el).lower().startswith('θολος λαβας'): continue
            pr=max([P[j,3] for j in s.pt.query_ball_point(s.km(la,lo),0.45) if P[j,2]>=d-60],default=12) if s.pt else 12
            pk.append(dict(el=el,en=en,se='',sn='',la=la,lo=lo,e=int(e),ap=ap,pr=int(pr),f=0))
        tk=cKDTree([s.km(p['la'],p['lo']) for p in pk]) if pk else None
        for l in (open(HERE+"/famous.txt",encoding="utf-8") if famous else ()):
            force=l.startswith('!'); pos,el,en,sub,ele=l.rstrip("\n").lstrip('!').split("|"); la,lo=map(float,pos.split(','))
            if not el or not s.has(la,lo): continue
            near=sorted(tk.query_ball_point(s.km(la,lo),1.6),key=lambda j:(-(strip(sub or '~').lower() in strip(pk[j]['el']).lower()),-(strip(el.split(' (')[0]).lower() in strip(pk[j]['el']).lower()),-pk[j]['e']+300*s.far((la,lo),(pk[j]['la'],pk[j]['lo']))))
            pr=max([P[j,3] for j in s.pt.query_ball_point(s.km(la,lo),1.2)],default=100)
            if near and not force:
                p=pk[near[0]]; osm,osn=p['el'],p['en']; a=strip(osm).lower(); b=strip(el).lower()
                x,xn=(osm,osn) if not(a in b or b in a or strip(el.split(' (')[0]).lower() in a) else ('','')
                if sub and not x and strip(sub).lower() not in b: x,xn=sub,translit(sub)
                if ele and abs(int(ele)-p['e'])>60: print("ELE?",el,ele,p)
                p.update(el=el,en=en,se=x if GRK.search(x) else (sub or x),sn=xn if x else '',f=1); p['pr']=max(p['pr'],int(pr))
                if ele: p['e']=int(ele);p['ap']=0
            else:
                r0=int(round((s.N-la)*1200));c0=int(round((lo-s.W)*1200)); w=s.m3[r0-14:r0+15,c0-14:c0+15]; r,q=np.unravel_index(np.argmax(w),w.shape)
                pk.append(dict(el=el,en=en,se=sub,sn=translit(sub),la=s.N-(r0-14+r)/1200,lo=s.W+(c0-14+q)/1200,e=int(ele) if ele else int(w.max()),ap=0 if ele else 1,pr=int(pr),f=1))
        # the same name twice next to each other
        pk.sort(key=lambda p:(-p['f'],-p['pr'],-p['e'])); keep=[]; seen={}; fam=[p for p in pk if p['f']]
        for p in pk:
            at=(p['la'],p['lo'])
            if not p['f'] and any(s.far(at,(o['la'],o['lo']))<0.35 for o in fam): continue
            q=seen.setdefault(strip(p['en']).lower().replace('h',''),[])
            if any(s.far(at,o)<1.0 for o in q): continue
            q.append(at); keep.append(p)
        pk=keep; grid=collections.defaultdict(list)
        for p in pk:
            grid[int(p['la']*50),int(p['lo']*50)].append(p)
            out.append((0,p['la'],p['lo'],p['e'],p['ap'],country(p['la'],p['lo']),p['pr']+0.15*p['e']+(150 if p['f'] else 0),p['el'],p['en'],p['se'],p['sn'],s.massif(p)))
        isl=[]
        for nm,g_ in con.execute(f"select names,g from '{SRC}/land.parquet' where class in('island','islet') and y0>={s.S} and y1<={s.N} and x0>={s.W} and x1<={s.E}").fetchall():
            q=wkb.loads(bytes(g_)); el,en=names(nm,None)
            if not el or q.geom_type not in('Polygon','MultiPolygon'): continue
            b=q.bounds; ce=q.representative_point(); area=q.area*111.2*111.32*np.cos(np.radians(ce.y))
            if area<0.02 or area>400000: continue
            r0=max(0,int((s.N-b[3])*1200)-1);r1=int((s.N-b[1])*1200)+2;c0=max(0,int((b[0]-s.W)*1200)-1);c1=int((b[2]-s.W)*1200)+2
            w=np.array(s.m3[r0:r1,c0:c1]); mk=rf.rasterize([q],out_shape=w.shape,transform=rt.from_origin(s.W+(c0-.5)/1200,s.N-(r0-.5)/1200,1/1200,1/1200),all_touched=True)>0
            w=np.where(mk,w,-1); hi=float(w.max())
            if hi<0: continue
            st=max(1,int(max(12,(np.sqrt(area)*1000/92)/6))); sm=[]
            if area>20000: st=st//2
            for i in range(0,w.shape[0],st):
                for j in range(0,w.shape[1],st):
                    t=w[i:i+st,j:j+st]
                    if t.max()>=max(3,hi*0.04): a,b_=np.unravel_index(np.argmax(t),t.shape); sm.append((float(t.max()),s.N-(r0+i+a)/1200,s.W+(c0+j+b_)/1200))
            sm.sort(reverse=True); top=sm[0] if sm else (max(1.,hi),ce.y,ce.x); sm=sm or [top]
            sim=q.simplify(min(0.01,0.0006*np.sqrt(area)+0.0002) if area>3000 else min(0.004,0.0006*np.sqrt(area)+0.0002)); po=max(getattr(sim,'geoms',[sim]),key=lambda z:z.area)
            isl.append(dict(el=el,en=en,area=area,top=top,sm=sm[:200],ol=list(po.exterior.coords) if not po.is_empty else []))
        isl.sort(key=lambda i:-i['area']); tops=set()
        for i in isl:
            e,la,lo=i['top']
            if (la,lo) in tops or not s.has(la,lo): continue
            tops.add((la,lo)); cand=[]
            if e>30: cand=[p['e'] for x in(-1,0,1) for y in(-1,0,1) for p in grid.get((int(la*50)+x,int(lo*50)+y),()) if abs(p['la']-la)<.006 and abs(p['lo']-lo)<.007 and not p['ap']]
            if cand: e=max(cand)
            out.append((1,la,lo,round(e),0 if cand else 1,country(la,lo),0.6*e+60*np.sqrt(i['area'])+(40 if i['area']>1 else 0),i['el'],i['en'],'','',i))
        CW={'city':1500,'town':600,'village':130,'hamlet':45,None:60}; vs=[]
        for nm,cl,co,pop,lo,la in dv:
            if not s.has(la,lo): continue
            el,en=names(nm,None)
            if el: vs.append((CW.get(cl,60)+min(3000,(pop or 0)*(0.2 if cl=='village' else 0.01)),la,lo,co or '',el,en))
        vs.sort(key=lambda v:-v[0]); sn={}
        for v in vs:
            q=sn.setdefault(strip(v[4]).lower(),[])
            if any(s.far((v[1],v[2]),o)<1.5 for o in q): continue
            q.append((v[1],v[2])); out.append((2,v[1],v[2],max(0,s.height(v[1],v[2])),1,v[3],v[0],v[4],v[5],'','',None))
        return out

def u(s): b=s.encode(); return struct.pack(">H",len(b))+b
def record(id_,o):
    t,la,lo,e,ap,co,w,el,en,se,sn,i=o
    b=struct.pack(">qBiihb2sf",id_,t,round(la*1e5),round(lo*1e5),int(e),ap,co.encode().ljust(2)[:2],w)+u(el)+u('' if en==el else en)+u(se)+u('' if sn==se else sn)
    if t==0: b+=struct.pack('>B',1 if i else 0)
    if i:
        b+=struct.pack(">fH",i['area'],len(i['sm']))+b''.join(struct.pack(">iih",round(a*1e5),round(c*1e5),round(h)) for h,a,c in i['sm'])
        b+=struct.pack(">H",len(i['ol']))+b''.join(struct.pack(">ii",round(y*1e5),round(x*1e5)) for x,y in i['ol'])
    return b
def files(r,places,tiles,coarse):
    """name -> bytes: dem/<lat>_<lon>.bin, places/<lat>_<lon>.bin and top.bin, the best known places for the search."""
    f={}; by=collections.defaultdict(list); top=[]
    for o in places: by[int(np.floor(o[1])),int(np.floor(o[2]))].append(o)
    pack=lambda recs: gzip.compress(struct.pack(">I",len(recs))+b''.join(recs),9,mtime=0)
    for la,lo in sorted(tiles):
        d=r.tile(la,lo,coarse)
        if d: f[f"dem/{la}_{lo}.bin"]=d
        recs=[]
        for n,o in enumerate(by.get((la,lo),())):
            b=record((la*1000+lo+500)*1000000+n,o); recs.append(b)
            if o[6]>=(400 if coarse else 0): top.append(b)
        if recs: f[f"places/{la}_{lo}.bin"]=pack(recs)
    f["top.bin"]=pack(top); return f
def summary(tag,pl): print(tag,"peaks/islands/villages",[sum(o[0]==t for o in pl) for t in range(3)],flush=True)

BASE=[(34,42,19,30),(34,38,32,35)]   # Greece and around it; Cyprus and the coast of Turkey that it sees
def base_tiles(): return {(a,o) for S,N,W,E in BASE for a in range(S,N) for o in range(W,E)}
def base(out):
    for d in("dem","places"): os.makedirs(f"{out}/{d}",exist_ok=True)
    tops=[]
    for n,(S,N,W,E) in enumerate(BASE):
        T={(a,o) for a in range(S,N) for o in range(W,E)}; r=Region(S,N,W,E,T,f"base{n}"); pl=r.places(True); summary(f"base{n}",pl)
        for k,b in files(r,pl,T,False).items():
            if k=="top.bin": continue
            open(f"{out}/{k}","wb").write(b)
        r.close()
EXTRA={"XI":("Κανάρια Νησιά","Canary Islands"),"XA":("Αζόρες και Μαδέρα","Azores and Madeira"),"MK":("Βόρεια Μακεδονία","North Macedonia"),"XK":("Κόσοβο","Kosovo")}
LIST="AL AD AT BE BA BG HR CZ DK EE FI FR DE HU IS IE IT XK LV LT LU MT MD ME NL MK NO PL PT RO RS SK SI ES SE CH TR UA GB XI XA".split()
def cores():
    c=collections.defaultdict(set)
    for co,la,lo,n in con.execute(f"select country,floor(y)::int,floor(x)::int,count(*) from '{SRC}/div.parquet' where country is not null group by all").fetchall():
        if co=="ES" and la<30: co="XI"
        if co=="PT" and lo<-12: co="XA"
        c[co].add((la,lo))
    return c
def pack_tiles(core):
    t={(a+x,o+y) for a,o in core for x in(-1,0,1) for y in(-1,0,1)}
    return {(a,o) for a,o in t if 27<=a<=71 and -32<=o<=44}-base_tiles()
def packs(out,which):
    os.makedirs(out,exist_ok=True); C=cores()
    for co in which:
        t0=time.time(); T=pack_tiles(C[co]); core=C[co]-base_tiles()
        a=[t[0] for t in T];o=[t[1] for t in T]; r=Region(min(a),max(a)+1,min(o),max(o)+1,T,co); pl=r.places(False); summary(co,pl)
        f=files(r,pl,T,True); r.close(); p=f"{out}/{co}.zip"
        with zipfile.ZipFile(p,"w",zipfile.ZIP_STORED) as z:
            for k in sorted(f): z.writestr(zipfile.ZipInfo(k,(2026,12,31,0,0,0)),f[k])
        j=dict(id=co,version=VERSION,size=os.path.getsize(p),sha256=hashlib.sha256(open(p,"rb").read()).hexdigest(),
               places=sum(1 for x in pl if x[5]==(co if co[0]!="X" or co=="XK" else {"XI":"ES","XA":"PT"}[co])),core=sorted(map(list,core)),tiles=sorted(map(list,T)))
        if co in EXTRA: j["el"],j["en"]=EXTRA[co]
        json.dump(j,open(f"{out}/{co}.json","w")); print(co,len(T),"tiles",round(j["size"]/1e6,1),"MB",round(time.time()-t0),"s",flush=True)
    al=[json.load(open(f"{out}/{co}.json")) for co in LIST if os.path.exists(f"{out}/{co}.json")]
    open(f"{out}/packs.json","w").write(json.dumps(dict(format=1,packs=al),ensure_ascii=False,separators=(",",":")))
if __name__=="__main__":
    if sys.argv[1]=="base": base(sys.argv[2])
    elif sys.argv[1]=="packs": packs(sys.argv[2],sys.argv[3:] or LIST)
    elif sys.argv[1]=="tiles":
        C=cores(); print("\n".join(f"{a} {o}" for a,o in sorted(base_tiles()|set().union(*(pack_tiles(C[c]) for c in LIST)))))
