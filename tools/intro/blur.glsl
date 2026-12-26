#version 330
in vec2 q; out vec4 o; uniform sampler2D s; uniform vec2 d; uniform float thr;
void main(){ vec2 uv=q*.5+.5; vec3 c=vec3(0); float w=0.; for(int i=-6;i<=6;i++){ float g=exp(-float(i*i)/14.); vec3 x=texture(s,uv+d*float(i)).rgb; if(thr>0.){ float l=max(x.r,max(x.g,x.b)); x*=smoothstep(thr*.4,thr*1.6,l); x=min(x,vec3(thr*14.)); } c+=x*g; w+=g; } o=vec4(c/w,1.); }
