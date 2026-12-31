"""Names of Europe from Overture Maps (OpenStreetMap): div.parquet and land.parquet"""
import re,urllib.request,duckdb,time
base="https://overturemaps-us-west-2.s3.amazonaws.com/"; rel="2026-12-16.0"
def files(p):
    x=urllib.request.urlopen(base+"?list-type=2&prefix="+p).read().decode()
    return [base+k for k in re.findall(r"<Key>([^<]+\.parquet)</Key>",x)]
c=duckdb.connect(); c.execute("install httpfs; load httpfs; install spatial; load spatial; set threads=8; set memory_limit='4GB'; set preserve_insertion_order=false; set http_retries=8;")
B="bbox.xmin between -32 and 45.5 and bbox.ymin between 27 and 72"
t=time.time()
c.execute(f"""copy (select names,subtype,class,country,population,bbox.xmin x,bbox.ymin y from read_parquet($1) where {B} and subtype='locality' and names is not null) to 'div.parquet'""",[files(f"release/{rel}/theme=divisions/type=division/")]); print("div",time.time()-t,flush=True)
c.execute(f"""copy (select names,class,elevation,bbox.xmin x0,bbox.ymin y0,bbox.xmax x1,bbox.ymax y1,ST_AsWKB(geometry) g
 from read_parquet($1) where {B} and names is not null and class in ('peak','volcano','island','islet','hill')) to 'land.parquet'""",[files(f"release/{rel}/theme=base/type=land/")]); print("land",time.time()-t,flush=True)
