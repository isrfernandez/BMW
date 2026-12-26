#version 330
// Emblema: proyecta la malla; con mir=1 dibuja su reflejo en el suelo negro.
in vec3 p, n, h, e0, e1, e2, fl; in float m;
uniform vec3 eye, fwd, rgt, up; uniform float foc, focus, mir; uniform vec2 lens, aa; uniform mat3 rot; uniform vec3 piv; uniform float rnd;
out vec3 P, H; flat out vec3 N, E0, E1, E2, F; flat out float M; out vec3 Q;
void main(){
  bool c=m>3.5; vec3 w=c?rot*(p-piv)+piv:p; P=w; Q=p-piv; H=h; F=fl; M=m;
  N=c?rot*n:n; E0=c?rot*e0:e0; E1=c?rot*e1:e1; E2=c?rot*e2:e2;
  vec3 v=w; if(mir>.5){ v.y=-v.y; v.x+=(rnd-.5)*.05*w.y; v.y*=1.+(fract(rnd*7.3)-.5)*.05; }
  vec3 d=v-eye; float z=dot(d,fwd); vec2 s=vec2(dot(d,rgt),dot(d,up)); s=(s-lens)+lens*(z/focus);
  gl_Position=vec4((s*foc/vec2(1920./720.,1.))+aa*z, (z-1.)/79.*z*2.-z, z);
}
