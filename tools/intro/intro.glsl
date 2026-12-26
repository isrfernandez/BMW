#version 330
// Intro «Avanzado» de Athoox: vuelo raso, arcos con la forma del emblema, explosión y entrada en el núcleo.
in vec2 q; out vec4 o;
uniform float t, camZ, speed, foc, roll, horizon, curve, tunnel, hero, flash, emScale, emAlpha, sweep, dive, suck;
uniform float gates[16];
uniform sampler2D emb, word;
const vec3 RED = vec3(1.0,.07,.05), BLUE = vec3(.06,.42,1.0), ICE = vec3(.45,.8,1.0), GOLD = vec3(1.0,.52,.2);
float h1(float n){ return fract(sin(n*127.1+3.7)*43758.5453); }
vec2 bend(float dz){ return vec2(sin(camZ*.013)*curve*dz*dz, 0.); }

// Estelas paralelas al camino. rough: ensancha y apaga (reflejo en el suelo mojado).
vec3 trails(vec3 ro, vec3 rd, float rough){
  vec3 c = vec3(0);
  float k = dot(rd.xy,rd.xy)+1e-5;
  for(int i=0;i<46;i++){
    float f=float(i), side = i%2==0 ? -1. : 1.;
    float a=h1(f), b=h1(f+50.), e=h1(f+90.);
    vec2 l = vec2(side*(1.9+7.5*a*a), -.86+3.6*b*b);
    if(i>33){ float an=6.283*a; l=vec2(cos(an)*(3.2+3.*b)*1.35, abs(sin(an))*(3.2+3.*b)-.5); }
    vec2 tl=l; float s=0.;
    for(int j=0;j<2;j++){ s=dot(tl-ro.xy,rd.xy)/k; tl=l+bend(clamp(s,0.,90.)*rd.z); }
    if(s<.15) continue;
    vec3 p=ro+rd*s; float d=length(p.xy-tl);
    float per=26.+30.*e, z=fract((p.z + camZ*0. - t*side*-4.*(1.+e))/per + e*7.);
    float len=.22+.35*b;
    float seg=smoothstep(len,0.,z)*smoothstep(0.,.012,z);
    float w=.010+.004*s*.25+rough*.05*s*.3;
    float g=w*w/(d*d+w*w) + .05*w/(d+w);
    vec3 col = side<0. ? mix(RED,GOLD,step(.8,e)*.8) : mix(BLUE,ICE,step(.6,e)*.8);
    c += col*g*seg*exp(-s*.028)*(1.6+1.6*e)*(1.-rough*.55) + vec3(1.)*pow(g,3.)*seg*smoothstep(.1,0.,z)*exp(-s*.03)*(1.-rough);
  }
  return c;
}
float seg(vec2 p, vec2 a, vec2 b){ vec2 e=b-a, w=p-a; return length(w-e*clamp(dot(w,e)/dot(e,e),0.,1.)); }
vec3 gateLight(vec3 ro, vec3 rd, float rough){
  vec3 c=vec3(0);
  for(int i=0;i<16;i++){
    float dz=gates[i]-camZ; if(dz<.05||dz>95.) continue;
    float s=(gates[i]-ro.z)/rd.z; if(s<=0.) continue;
    vec2 p=(ro+rd*s).xy-bend(dz);
    vec2 A=vec2(0,2.9),B=vec2(-3.1,-1.),C=vec2(3.1,-1.);
    float d=min(seg(p,A,B),seg(p,A,C));
    float d2=min(seg(p,A*vec2(1,.72),B*vec2(.72,1)),seg(p,A*vec2(1,.72),C*vec2(.72,1)));
    float w=.018+.0022*dz+rough*.1;
    float fog=exp(-dz*.036)*smoothstep(95.,70.,dz)*smoothstep(0.,14.,(t-.45)*48.-dz);   // se encienden en cadena
    float near=smoothstep(0.,2.5,dz);
    float metal=smoothstep(.17,.1,d)*(.35+.65*fract(p.y*.6+p.x*.3+t*.5));
    vec3 tint = mix(mix(RED,GOLD,.18+.15*sin(float(i))),BLUE,smoothstep(-.35,.35,p.x));
    c += (tint*(w*w/(d*d+w*w)*2.6+.06*w/(d+w)) + vec3(.8,.9,1.)*pow(w/(d+w),6.)*1.2
        + ICE*w*w/(d2*d2+w*w)*.7 + vec3(.25,.3,.38)*metal*.35)*fog*mix(.35,1.,near)*(1.-rough*.5);
  }
  return c;
}
// Suelo de hexágonos.
float hexa(vec2 p, out vec2 id){
  const vec2 s=vec2(1.,1.7320508); vec4 hc=floor(vec4(p,p-vec2(.5,1.))/s.xyxy)+.5;
  vec4 h=vec4(p-hc.xy*s,p-(hc.zw+.5)*s);
  vec2 r; if(dot(h.xy,h.xy)<dot(h.zw,h.zw)){r=h.xy;id=hc.xy;}else{r=h.zw;id=hc.zw+.5;}
  r=abs(r); return .5-max(dot(r,s*.5),r.x);
}
vec3 world(vec2 uv){
  float cr=cos(roll),sr=sin(roll); uv=mat2(cr,-sr,sr,cr)*uv; uv.y-=horizon;
  vec3 ro=vec3(0,0,camZ), rd=normalize(vec3(uv,foc)); vec3 c=vec3(0);
  // Halo en el horizonte: el sitio al que se va.
  float hz=exp(-abs(uv.y)*9.)*exp(-abs(uv.x)*.55);
  c+=BLUE*hz*.10*(tunnel+hero*1.3); c+=ICE*.0035/(dot(uv,uv)+.004)*tunnel*(.5+speed*.012);
  if(tunnel>0.) c+=(trails(ro,rd,0.)*smoothstep(1.,7.,speed)+gateLight(ro,rd,0.))*tunnel;
  if(rd.y<-.002){
    float s=-1./rd.y; vec3 p=ro+rd*s; vec2 id; vec2 fp=p.xz-vec2(bend(s*rd.z).x,0.);
    float e=hexa(fp*1.15,id), fade=exp(-s*.055);
    float aa=.012+s*.006, line=smoothstep(aa,0.,e);
    vec3 rr=vec3(rd.x,-rd.y,rd.z);
    float fres=.25+.6*pow(1.-abs(rd.y),4.);
    if(tunnel>0.) c+=(trails(p,rr,1.)*smoothstep(1.,7.,speed)+gateLight(p,rr,1.))*fres*tunnel;
    float rnd=h1(id.x*13.1+id.y*7.7);
    c+=mix(RED,BLUE,smoothstep(-1.2,1.2,fp.x))*line*fade*.16*tunnel*smoothstep(.0,.8,t-.5);
    if(hero>0.){
      float r=length(fp-vec2(0.,camZ+4.6)), T=max(t-5.9,0.);
      float R=22.*(1.-exp(-T*1.1)), ring=exp(-pow((r-R)*1.1,2.))*exp(-T*.8);
      float R2=18.*fract((t-7.4)/2.6), ring2=t>7.4?exp(-pow((r-R2)*1.6,2.))*exp(-R2*.16)*.55:0.;
      float glow=exp(-r*.3);
      vec3 tc=mix(BLUE,RED,smoothstep(1.5,7.,-fp.x)*.85);
      c+=hero*fade*(tc*line*(.16+.5*glow+5.*ring+2.2*ring2)+tc*step(.72,rnd)*(ring*1.6+ring2*.8+.10*glow*(.5+.5*sin(t*3.+rnd*40.)))+tc*glow*.05);
    }
  }
  return c;
}
// Corrientes de luz de lado a lado y cometas que pasan cerca.
vec3 streams(vec2 uv){
  vec3 c=vec3(0); float T=t-6.05; if(T<0.) return c;
  for(int i=0;i<14;i++){
    float f=float(i), sd=i%2==0?-1.:1., a=h1(f+7.), x=uv.x*sd;
    float y=.30+.26*sin(x*(1.1+.5*a)-t*(.9+.5*a)+f*.35)*smoothstep(.1,1.6,x)+(a-.5)*.42*smoothstep(.2,2.6,x)-.13*x*sin(f);
    float d=abs(uv.y-y), w=.0035+.006*a*a;
    float head=T*2.3-.12*f, env=smoothstep(head,head-.5,x)*smoothstep(.35,1.0,x);
    float pulse=pow(.5+.5*sin(x*3.2-t*5.+f*2.1),8.);
    c+=(sd<0.?vec3(1.,.035,.09):BLUE)*(w/(d+w)*.34+pow(w/(d+w),3.)*2.4*pulse)*env*(.35+.65*a);
  }
  return c*hero;
}
vec3 comet(vec2 uv, float t0, float dir, vec3 col, float y0){
  float T=(t-t0)/.95; if(T<0.||T>1.6) return vec3(0);
  float hx=dir*(mix(-3.4,3.6,T)), x=(hx-uv.x)*dir;
  float y=y0+.22*sin(uv.x*1.1+t0), d=abs(uv.y-y);
  float tail=x>0.?exp(-x*.9):exp(x*22.);
  float w=.012+.010*exp(-x*x*2.);
  return (col*(w*w/(d*d+w*w)+.25*w/(d+w)*smoothstep(-.05,.9,x)*exp(-d*3.))*2.+vec3(1.)*pow(w/(length(vec2(x,d))+w),2.)*2.5)*tail;
}
uniform vec4 shard[90]; uniform float shardW[90]; uniform float shardOn;
vec3 shards(vec2 uv){
  if(shardOn<=0.) return vec3(0); vec3 c=vec3(0);
  for(int i=0;i<90;i++){
    float w=shardW[i]; if(w<=0.) continue;
    float d=seg(uv,shard[i].xy,shard[i].zw);
    c+=(i%3==0?RED:(i%3==1?ICE:GOLD))*(w*w/(d*d+w*w))*shardOn;
  }
  return c;
}
void main(){
  vec2 uv=q*vec2(1920./720.,1.);
  vec2 px=vec2(960.+uv.x*360.,360.-uv.y*360.);
  // Aspiración hacia el punto justo antes del golpe.
  vec2 wuv=uv*(1.+suck*3.5);
  vec2 C=vec2(960.,310.);
  vec2 sp=C+(px-C)/emScale;            // punto del emblema (en píxeles del vídeo original)
  vec2 duv=vec2((sp.x-960.)/360.,(360.-sp.y)/360.);
  if(dive>0.) wuv=mix(wuv,duv,step(1.001,emScale)); 
  vec3 c=world(wuv)*(1.-suck);
  c+=streams(dive>0.?duv:uv)+shards(uv);
  if(emAlpha>0.){
    vec2 e=sp/vec2(1920.,720.);
    float s1=(sp.y-33.)*(347./445.)-abs(sp.x-960.);           // triángulo exterior
    float arch=min(min(480.-sp.y, 1000.), s1);
    float hole=(sp.y-375.)*1.62-abs(sp.x-962.);               // hueco entre las patas
    float m=smoothstep(-1.,3.,arch)*(1.-smoothstep(-4.,4.,hole));
    c*=1.-m*emAlpha;
    if(e.x>0.&&e.x<1.&&e.y>0.&&e.y<1.){
      vec3 em=pow(texture(emb,e).rgb,vec3(2.2)); em=max(em-.0008,0.);
      em=mix(em,dot(em,vec3(.3,.4,.3))*vec3(.05,.42,1.35),dive);   // al entrar en el núcleo, todo azul
      c+=em*1.25*emAlpha*(1.+flash*2.)*(1.-.92*dive);
      // Rótulo: se enciende de izquierda a derecha.
      vec3 wd=pow(texture(word,e).rgb,vec3(2.2)); float edge=sweep*2300.-200.-sp.x;
      float on=smoothstep(0.,90.,edge); float hot=exp(-pow((edge-30.)/60.,2.));
      c=mix(c,vec3(0),clamp(max(wd.r,max(wd.g,wd.b))*2.,0.,1.)*on);
      c+=wd*on*1.35+wd*hot*5.+ICE*hot*.05*smoothstep(70.,0.,abs(sp.y-558.))*step(sweep,.99);
      float ln=abs(sp.y-617.); c+=BLUE*on*(1.6/(ln*ln*.5+1.6)+.05*exp(-ln*.05))*exp(-abs(sp.x-960.)/330.);
    }
  }
  c+=comet(uv,7.75,1.,BLUE,-.05)+comet(uv,8.95,-1.,RED,.12);
  // Destello del golpe y luz del núcleo al entrar.
  vec2 cu=uv-vec2(0,.13);
  c+=flash*(vec3(.35,.6,1.)*(.08/(dot(cu,cu)+.05)+.07)+ICE*.03/(abs(cu.y)+.012)*exp(-abs(cu.x)*.6));
  c+=suck*ICE*.004/(dot(cu,cu)+.0015);
  c+=dive*dive*(BLUE*.55+ICE*.05)*(.15+.9*exp(-dot(uv,uv)*.8));
  o=vec4(max(c,0.),1.);
}
