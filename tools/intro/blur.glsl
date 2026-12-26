#version 330
in vec2 q; out vec4 o; uniform sampler2D a; uniform vec2 d;
void main(){ vec2 u=q*.5+.5; vec3 c=vec3(0); float s=0.; for(int i=-12;i<=12;i++){ float w=exp(-float(i*i)/50.); c+=min(texture(a,u+d*float(i)).rgb,vec3(6.))*w; s+=w; } o=vec4(c/s,1.); }
