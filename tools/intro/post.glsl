#version 330
in vec2 q; out vec4 o; uniform sampler2D acc, b0, b1, b2, b3, word; uniform vec2 hz; uniform float n, t, off, sweep, glow, flash, wt, sheen;
float hs(vec2 p){ p=fract(p*vec2(.1031,.1137)); p+=dot(p,p.yx+33.33); return fract((p.x+p.y)*p.x*7.13); }
float n2(vec2 p){ vec2 i=floor(p),f=fract(p); f=f*f*(3.-2.*f); return mix(mix(hs(i),hs(i+vec2(1,0)),f.x),mix(hs(i+vec2(0,1)),hs(i+vec2(1,1)),f.x),f.y); }
vec3 aces(vec3 x){ return clamp(x*(2.51*x+.03)/(x*(2.43*x+.59)+.14),0.,1.); }
const vec2 CORE=vec2(960.,291.);
// Onda del núcleo: primero encoge el espacio, luego una cresta se abre y deja dos ecos. x, desplazamiento radial en px; y, brillo de la cresta.
vec2 wave(float r){
  if(wt<-.22) return vec2(0);
  if(wt<0.){ float k=smoothstep(-.22,0.,wt); return vec2(k*k*16.*exp(-r*r/(210.*210.))*r/120.,0.); }
  float R=1500.*(1.-exp(-wt*1.05)), w=78.+110.*wt, x=(r-R)/w, d=exp(-wt*.95);
  float a=-exp(-x*x)*x*1.9*20.; float x2=(r-R+2.7*w)/(w*.8), x3=(r-R+4.8*w)/(w*.7);
  a+=-exp(-x2*x2)*x2*1.9*7.-exp(-x3*x3)*x3*1.9*2.5; a-=exp(-x*x*.8)*9.*smoothstep(0.,160.,r);
  float in_=16.*exp(-wt*22.)*exp(-r*r/44100.)*r/120.;
  return vec2(a*d*smoothstep(0.,130.,r)+in_, (exp(-x*x*2.2)+.35*exp(-x2*x2*2.2)+.15*exp(-x3*x3*2.2))*d*smoothstep(0.,.05,wt)*smoothstep(10.,120.,r));
}
// Letras de metal cepillado: vetas horizontales y una luz que resbala por ellas. rgb; w, máscara.
vec4 letters(vec2 p){
  if(p.y<508.||p.y>606.) return vec4(0);
  vec3 m=texture(word,p/vec2(1920.,720.)).rgb; float a=clamp(m.r+m.g,0.,1.); if(a<.004) return vec4(0);
  float g=n2(vec2(p.x*.030,p.y*2.3))*.55+n2(vec2(p.x*.011+9.,p.y*1.15+3.))*.30+n2(vec2(p.x*.09,p.y*3.1+7.))*.15;
  float y=(p.y-519.)/75.; float base=.30+.50*pow(1.-clamp(y,0.,1.),1.4)+.16*sin(p.x*.0065+t*.55+1.+y*.8);
  float an=(p.x-sheen-(p.y-557.)*.55+(g-.5)*120.)/95.; float hl=exp(-an*an);
  float v=base*(.42+1.12*g)+hl*(.42+.85*g);
  // Azul cepillado con el cobre insinuado: entra en diagonal, por vetas, y se desplaza muy despacio.
  float cu=smoothstep(.42,1.02,y*.62+.30*sin(p.x*.0405-y*1.2+t*.5+2.2)+.22+(g-.5)*.95), cx=smoothstep(.55,.95,y+(g-.5)*.7)*.75;
  vec3 st=mix(vec3(.17,.29,.56),vec3(.92,.42,.22),cu*.62); st=mix(st,vec3(1.,.95,.90),hl*.55);
  vec3 bx=mix(vec3(.03,.30,.92),vec3(.95,.42,.2),cx*.35);
  vec3 c=m.r*st*v*(.98-.18*cu)+m.g*(bx*v*1.6+vec3(.30,.75,1.)*(hl*.7+pow(g,3.)*.3));
  c+=m.b*(m.r*mix(vec3(.55,.72,1.),vec3(1.,.66,.45),cu)+m.g*vec3(.15,.65,1.))*(.35+hl*1.2)*mix(1.1,.35,clamp(y,0.,1.));
  float ed=sweep*1500.+330.-p.x, on=smoothstep(0.,260.,ed), hot=exp(-pow((ed-90.)/80.,2.))*step(sweep,.995)*step(.001,sweep);
  return vec4(c*(on*.95+hot*2.4),a*on);
}
vec3 scene(vec2 px){ return texture(acc,vec2(px.x/1920.,1.-px.y/720.)).rgb/n; }
void main(){
  vec2 uv=q*.5+.5, px=vec2(uv.x*1920.,720.-uv.y*720.), dv=px-CORE; float r=length(dv)+1e-3; vec2 dir=dv/r, W=wave(r);
  vec2 dp=dir*W.x, s=px+dp; float ca=abs(W.x)*.045+W.y*.5;
  vec3 c=vec3(scene(s+dir*ca).r,scene(s).g,scene(s-dir*ca).b);
  vec2 g=(s-vec2(960.,330.))/vec2(430.,250.); c+=(vec3(.0006,.0018,.0052)*exp(-dot(g,g)*1.6))*glow*mix(1.6,.45*exp(-max(s.y-480.,0.)/90.),step(480.,s.y));
  c+=vec3(.010,.030,.075)*exp(-abs(s.y-480.)*.9)*exp(-pow((s.x-960.)/520.,2.))*glow;
  vec4 l=letters(s), l1=letters(s+dir*ca), l2=letters(s-dir*ca); vec2 m=vec2(s.x+sin(s.y*.35+t)*.8,1220.-s.y); vec4 lr=letters(m);
  c=c*(1.-l.a)+vec3(l1.r,l.g,l2.b)+lr.rgb*.09*smoothstep(515.,606.,m.y);
  // La trama del espacio solo se ve donde la onda la tensa.
  if(W.y>.002){ vec2 gp=(s+dp*1.6-CORE)/48.; vec2 f=abs(fract(gp+.5)-.5)*48.; float ln=exp(-f.x*f.x*.9)+exp(-f.y*f.y*.9); float nd=exp(-dot(f,f)*.12);
    vec3 tc=mix(vec3(.10,.40,1.),vec3(1.,.42,.18),smoothstep(.55,.95,n2(dir*2.5+wt)));
    c+=tc*(ln*.014+nd*.060)*W.y*(1.-l.a)+tc*pow(W.y,3.)*.012; }
  vec2 bu=vec2(s.x/1920.,1.-s.y/720.); c+=(texture(b0,bu).rgb*.30+texture(b1,bu).rgb*.28+texture(b2,bu).rgb*.24+texture(b3,bu).rgb*.20)/n;
  c*=1.+flash; c*=1.-.32*pow(length(q*vec2(.62,.78)),2.6);
  vec2 k=(px-CORE)/360.; float f=1.-smoothstep(0.,1.,off*1.75-.75*exp(-dot(k,k)*1.6)); c*=f*f;
  // Lo último que se ve: la energía se aleja por la línea del suelo.
  if(hz.y>.001){ float d=hz.x-abs(px.x-960.), y=px.y-480.; c+=hz.y*(vec3(.10,.42,1.)*(d>0.?exp(-d/120.):exp(-d*d/40.))*(exp(-abs(y)*.95)*.75+exp(-y*y/160.)*.035)+vec3(.55,.80,1.)*exp(-(d*d+y*y*3.)/14.)*.9); }
  c=aces(c*1.05); c=pow(c,vec3(1./2.2)); c=max(c-.012,0.)/.988;
  c+=(hs(px+fract(t)*97.)+hs(px.yx+fract(t*1.7)*53.)-1.)*.0075*smoothstep(0.,.05,max(c.r,max(c.g,c.b)));
  o=vec4(c,1.);
}
