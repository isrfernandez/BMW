#version 330
in vec3 P, H, Q; flat in vec3 N, E0, E1, E2, F; flat in float M; out vec4 o;
uniform vec3 eyeS; uniform float t, mir, rnd, core, hexl, amb; uniform float k1, k2, gen; uniform int nl;
uniform vec3 Lp[16], Lu[16], Lv[16], Lc[16], Cp[10], Cc[10]; uniform vec3 piv;
#ifdef LOOP
// Bucle de 10 s: cada velocidad es un número entero de vueltas, así el último fotograma enlaza con el primero.
const float W1=.62831853; const float R1=W1, R2=W1, R3=2.*W1, R4=3.*W1, R5=.5, R6=2.*W1, R7=W1;
float cs_(float h){ return W1*(1.+step(.62,h)); }
#else
const float R1=.7, R2=.6, R3=1.25, R4=1.9, R5=.55, R6=1.6, R7=.8;
float cs_(float h){ return .5+.6*h; }
#endif
const vec3 BLUE=vec3(.045,.30,1.);
float hs(vec2 p){ p=fract(p*vec2(.1031,.1137)); p+=dot(p,p.yx+33.33); return fract((p.x+p.y)*p.x*7.13); }
float n2(vec2 p){ vec2 i=floor(p),f=fract(p); f=f*f*(3.-2.*f); return mix(mix(hs(i),hs(i+vec2(1,0)),f.x),mix(hs(i+vec2(0,1)),hs(i+vec2(1,1)),f.x),f.y); }
float n3(vec3 p){ float z=floor(p.z),f=fract(p.z); f=f*f*(3.-2.*f); return mix(n2(p.xy+z*17.3),n2(p.xy+(z+1.)*17.3),f); }
float vein(vec3 p){ float s=0.,a=.6; for(int i=0;i<3;i++){ s+=a*pow(1.-abs(2.*n3(p)-1.),7.); p=p.yzx*1.9+vec3(3.1,7.7,1.9); a*=.55; } return s; }
// Focos rectangulares a distancia finita: el reflejo corre por la pieza.
vec3 env(vec3 p, vec3 r, float rough){
  vec3 c=vec3(0);
  for(int i=0;i<nl;i++){
    vec3 u=Lu[i],v=Lv[i],nn=normalize(cross(u,v)); float dn=dot(r,nn); if(abs(dn)<1e-3) continue;
    float s=dot(Lp[i]-p,nn)/dn; if(s<=0.) continue; vec3 q=p+r*s-Lp[i]; float lu=length(u),lv=length(v);
    vec2 a=vec2(abs(dot(q,u))/lu-lu, abs(dot(q,v))/lv-lv); float sf=.18+rough*s;
    vec2 k=1./(1.+exp(clamp(a/vec2(sf*1.6,sf)*3.,-20.,20.))); c+=Lc[i]*k.x*k.y;
  }
  return c;
}
float gs(float x){ return (x-.5)*2.*(.6+.7*abs(x-.5)*2.); }
// Tejido vivo: células que se deforman y respiran. x, distancia a la membrana; y, identidad de la célula.
vec2 hs2(vec2 p){ return vec2(hs(p),hs(p+41.7)); }
vec2 cells(vec2 p){
  p+=.16*vec2(sin(p.y*2.1+t*R1),cos(p.x*1.8-t*R2)); vec2 i=floor(p),f=fract(p),mr=vec2(0),mg=vec2(0); float md=9.,id=0.;
  for(int y=-1;y<=1;y++)for(int x=-1;x<=1;x++){ vec2 g=vec2(x,y),h=hs2(i+g),o=.5+.38*sin(t*cs_(h.x)+6.283*h); vec2 r=g+o-f; float d=dot(r,r); if(d<md){ md=d; mr=r; mg=g; id=h.x; } }
  float a=0.; for(int y=-2;y<=2;y++)for(int x=-2;x<=2;x++){ vec2 g=mg+vec2(x,y),h=hs2(i+g),o=.5+.38*sin(t*cs_(h.x)+6.283*h); vec2 r=g+o-f; if(dot(mr-r,mr-r)>1e-5) a+=exp(-14.*dot(.5*(mr+r),normalize(r-mr))); }
  return vec2(-log(a)/14.,id);
}
float seg(vec2 p,vec2 a,vec2 b){ p-=a; b-=a; return length(p-b*clamp(dot(p,b)/dot(b,b),0.,1.)); }
// Doble hélice a lo largo de la pata: gira despacio y la energía la recorre. rgb emitido; w, cobertura.
vec4 helix(vec2 p){
  const vec2 c0=vec2(.52,5.66),c1=vec2(5.22,.98); vec2 d=c1-c0; float L=length(d); d/=L; vec2 q=p-c0; float a=dot(q,d),b=dot(q,vec2(-d.y,d.x)); float u=a/L; if(u<-.02||u>1.02) return vec4(0);
  b+=.05*sin(a*1.7-t*R7); float amp=.07+.44*smoothstep(.02,.72,u)*(1.-.35*smoothstep(.75,1.,u)), k=2.7, ph=a*k-t*R3;
#ifdef LOOP
  // El ADN se deforma: el eje ondula, el ancho respira y la torsión se aprieta y se suelta.
  float ev=smoothstep(.10,.35,u); b+=ev*(.10*sin(a*1.05-t*W1+.6)+.045*sin(a*2.2+t*2.*W1)); amp*=1.+.20*ev*sin(a*.85-t*2.*W1+1.); ph+=.42*sin(a*.75+t*W1);
#endif
  float sn=sin(ph), cs=cos(ph), sl=sqrt(1.+pow(amp*k*cs,2.));
  float en=smoothstep(-.02,.06,u)*smoothstep(1.02,.90,u), run=.13+1.05*pow(.5+.5*sin(a*.80-t*R4),7.); vec4 o=vec4(0);
  for(int i=0;i<2;i++){
    float g=i==0?1.:-1., z=g*cs, w=.026*(1.+.35*z), x=abs(b-g*amp*sn)/sl; float m=exp(-x*x/(w*w)), gl=exp(-x/.07)*.16; vec3 c=i==0?vec3(.09,.42,1.):vec3(1.,.40,.17);
    o+=vec4(c*(m*1.5+gl)*(.62+.38*z)*run,m*(.6+.4*z));
  }
  float n=ph/.5236, fr=abs(fract(n)-.5)*.5236/k, h=abs(amp*sn), in_=smoothstep(h,h-.03,abs(b)); float rg=exp(-fr*fr/(.011*.011))*in_*step(.05,h);
  vec3 rc=mix(vec3(1.,.40,.17),vec3(.09,.42,1.),smoothstep(-h,h,b*sign(sn))); float id=floor(n);
#ifdef LOOP
  id=mod(id,24.); float tk=floor(mod(t*3.+id*.37,30.));
#else
  float tk=floor(t*3.+id*.37);
#endif
  float bit=step(.45,hs(vec2(id,tk))), mb=abs(b);
  o+=vec4(rc*rg*.55*run*(1.-smoothstep(.055,.04,mb)*step(.16,h)),rg*.5);
  o+=vec4(mix(vec3(.10,.42,1.),vec3(.7,.9,1.),bit)*smoothstep(.034,.024,max(mb,fr*1.0))*step(.16,h)*(.10+.75*bit)*run*1.4,0.);
  float nd=length(vec2(fr,abs(b)-h)); o+=vec4(mix(rc,vec3(1.),.45)*exp(-nd*nd/(.034*.034))*1.3*run*step(.05,h),0.);
  // Pistas de circuito ancladas al tejido: salen de la hélice, giran a 45 grados y acaban en un contacto.
  float C=.86, ci=floor(a/C); for(int e=-1;e<=1;e+=2){ float se=float(e), h0=hs(vec2(ci,se*3.+5.)); if(h0<.58||ci<2.) continue; vec2 l=vec2(a-ci*C-.10,b*se-amp-.05);
    vec2 A=vec2(0.,0.),B=vec2(.16+.12*h0,0.),D=B+vec2(.13,.13),E=D+vec2(.14,0.); float d0=min(seg(l,A,B),min(seg(l,B,D),seg(l,D,E))), pad=abs(length(l-E-vec2(.035,0.))-.030);
    float pr=fract(t*R5+h0*7.), run2=exp(-pow((l.x-pr*1.1+.1)/.07,2.)); vec3 tc=e<0?vec3(.09,.42,1.):vec3(1.,.40,.17);
    o+=vec4(tc*(smoothstep(.013,.005,d0)*(.05+1.1*run2)+smoothstep(.013,.005,pad)*(.08+1.0*smoothstep(.45,.7,pr)*(1.-pr)*2.)),0.); }
  return o*en;
}
void main(){
  vec3 V=normalize(P-eyeS); vec3 n=normalize(N);
  // Cantos biselados.
  float w=.055; vec3 k=clamp(1.-H/w,0.,1.)*F; float ed=max(k.x,max(k.y,k.z));
  vec3 en=k.x>=ed?E0:k.y>=ed?E1:E2; if(ed>0.) n=normalize(mix(n,en,smoothstep(0.,.75,ed)));
  float j=fract(hs(gl_FragCoord.xy)+k1), j2=fract(hs(gl_FragCoord.yx+31.)+k2);
  vec3 c=vec3(0);
  if(M<3.5){
    float sd=sign(P.x); vec3 al=normalize(vec3(sd*6.9,-8.92,-.2)); if(M>.5&&M<1.5) al=normalize(vec3(sd*1.1,-1.6,.0));
    al=normalize(al-n*dot(al,n)); vec3 ac=cross(n,al); vec2 b=vec2(dot(P,al),dot(P,ac));
    float g=n2(vec2(b.x*1.4,b.y*95.))*.6+n2(vec2(b.x*3.,b.y*230.)+7.)*.4;
    vec3 F0; float an,ro; 
    if(M<.5){ F0=vec3(.15,.27,.52); an=.17; ro=.035; } else if(M<1.5){ F0=vec3(.98,.47,.24); an=.10; ro=.03; }
    else if(M<2.5){ F0=vec3(.045,.05,.06); an=.012; ro=.012; } else { F0=vec3(.16,.17,.20); an=.10; ro=.03; }
    vec3 nn=n+ac*(gs(j)*an+(g-.5)*an*.55*(M>1.5&&M<2.5?0.:1.))+al*gs(j2)*ro;
    if(ed>0.) nn=mix(nn,n+ac*gs(j)*.03,ed);
    vec2 hx=vec2(1.); float line=0.; vec4 dna=vec4(0);
    if(M>1.5&&M<2.5){ vec2 pq=vec2(abs(P.x),P.y); hx=cells(pq*1.75+vec2(sd*3.,0.)); line=smoothstep(.10,.015,hx.x)*(1.-ed); dna=helix(pq)*(1.-ed); line*=.75; nn+=vec3(dFdx(hx.x),dFdy(hx.x),0.)*0.+line*.22*vec3(gs(hx.y),.4,0.)+(1.-line)*vec3(hx.y-.5,fract(hx.y*7.)-.5,0.)*.05; F0=mix(F0,vec3(.40,.23,.15),line*.6); }
    nn=normalize(nn); float nv=max(dot(-V,nn),0.); vec3 fr=F0+(1.-F0)*pow(1.-nv,5.)*.6; vec3 R=reflect(V,nn);
    float gr=.72+.5*g; c=env(P,R,ro+an*.25)*fr*(M<1.5||M>2.5?gr:1.);
    c+=env(P,R,ro)*ed*mix(vec3(.55,.60,.70),vec3(1.,.66,.45),M>.5&&M<1.5?1.:.35)*.55;
    // Luz del núcleo y de los puntos donde tocan los rayos.
    for(int i=0;i<10;i++){ vec3 l=Cp[i]-P; float d2=dot(l,l); l/=sqrt(d2); float sp=pow(max(dot(R,l),0.),14.), df=max(dot(nn,l)*.7+.3,0.); c+=Cc[i]*(sp*1.5+df*.10+ed*.35)*(F0+.04)/(d2+.10); }
    if(M>1.5&&M<2.5){ float w1=.35+.65*pow(.5+.5*sin(hx.y*40.+t*R6),3.);
      c=c*(1.-.6*dna.w)+dna.rgb*gen*1.15+env(P,R,.05)*dna.w*.5;
      c+=mix(BLUE,vec3(1.,.36,.15),smoothstep(3.,6.2,abs(P.x)+hx.y*1.6))*(line*.060+exp(-hx.x*9.)*.008)*w1*(gen*.55+hexl*.35); }
    c+=F0*amb*(.5+.5*n.y);
  } else {
    // Cristal: reflejo en la piel y energía moviéndose dentro.
    float nv=abs(dot(V,n)); vec3 R=reflect(V,n); float fr=.05+.95*pow(1.-nv,4.); vec3 rf=refract(V,n,.66);
#ifdef LOOP
    vec3 fl=vec3(.25*sin(t*W1*2.),-.75*sin(t*W1),.75*cos(t*W1));
#else
    vec3 fl=vec3(0.,-t*.35,t*.22);
#endif
    float e=0.,hz=0.; for(int i=0;i<6;i++){ vec3 q=Q+rf*(float(i)+j)*.13; float f=vein(q*1.15+fl); e+=f; hz+=exp(-dot(q,q)*1.6); }
    e/=6.; hz/=6.; float sh=.55+.45*dot(n,normalize(vec3(-.4,.7,.6)));
    c=env(P,R,.02)*(fr*.9+.06)+core*(BLUE*(e*2.1+hz*.42)+vec3(.35,.75,1.)*(pow(e,2.)*3.2+pow(hz,4.)*.7))*sh*sh*1.15;
    c+=ed*(env(P,R,.05)*.5+core*vec3(.25,.62,1.)*1.1+vec3(.004,.008,.016)*amb*20.);
  }
  float a=1.; if(mir>.5) c*=(M>1.5&&M<2.5?.15:.27)*exp(-P.y*.42);
  o=vec4(c,1.);
}
