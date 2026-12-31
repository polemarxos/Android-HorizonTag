#include <bits/stdc++.h>
using namespace std; // How much every summit stands out from the land around it.
int H,W; vector<int16_t> g; vector<int> par;
int fnd(int x){while(par[x]!=x){par[x]=par[par[x]];x=par[x];}return x;}
int main(int c_,char**v){H=atoi(v[2]);W=atoi(v[3]);size_t n=(size_t)H*W;g.resize(n);par.resize(n);FILE*f=fopen(v[1],"rb");if(fread(g.data(),2,n,f)!=n)return 1;fclose(f);
 vector<int> o;for(size_t i=0;i<n;i++){par[i]=-1;if(g[i]>0)o.push_back(i);}
 sort(o.begin(),o.end(),[&](int a,int b){return g[a]!=g[b]?g[a]>g[b]:a<b;});
  FILE*u=fopen(v[4],"w");
 for(int i:o){par[i]=i;int r=i/W,c=i%W;
  for(int dr=-1;dr<=1;dr++)for(int dc=-1;dc<=1;dc++){int rr=r+dr,cc=c+dc;if((!dr&&!dc)||rr<0||cc<0||rr>=H||cc>=W)continue;int j=rr*W+cc;if(par[j]<0)continue;
   int a=fnd(i),b=fnd(j);if(a==b)continue; if(g[a]<g[b])swap(a,b); int p=g[b]-g[i]; if(p>=15)fprintf(u,"%d %d %d %d\n",b/W,b%W,g[b],p); par[b]=a;}}
 for(int i:o)if(par[i]==i&&g[i]>=15)fprintf(u,"%d %d %d %d\n",i/W,i%W,g[i],g[i]);
 fclose(u);return 0;}
