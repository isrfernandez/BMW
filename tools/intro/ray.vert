#version 330
in vec2 v; in vec3 a, b, col; in float w;
uniform vec3 eye, fwd, rgt, up; uniform float foc, focus, mir; uniform vec2 lens, aa; out vec2 q; out vec3 C; out float q2;
vec3 pr(vec3 p){ if(mir>.5) p.y=-p.y; vec3 d=p-eye; float z=dot(d,fwd); vec2 s=vec2(dot(d,rgt),dot(d,up)); s=(s-lens)+lens*(z/focus); return vec3(s*foc/z,z); }
void main(){ vec3 A=pr(a),B=pr(b); vec2 d=B.xy-A.xy; float l=length(d)+1e-6; d/=l; vec2 n=vec2(-d.y,d.x);
  bool pt=w<0.; float W=abs(w)*foc/A.z, X=max(W,pt?.0032:.0016); if(pt){ d=vec2(1,0); n=vec2(0,1); } C=col*(pt?1.:W/X); q2=pt?1.:0.; if(mir>.5) C*=.22*exp(-a.y*.42);
  vec3 P=mix(A,B,v.x*.5+.5); vec2 s=P.xy+n*v.y*X*3.+d*v.x*X*(pt?3.:.6); q=v; float z=P.z; gl_Position=vec4((s/vec2(1920./720.,1.)+aa)*z,(z-1.)/79.*z*2.-z-.03*z,z); }
