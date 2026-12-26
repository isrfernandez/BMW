#version 330
in vec2 q; in vec3 C; in float q2; out vec4 o;
void main(){ float r=(q2>.5?length(q):abs(q.y))*3.; if(r>3.) discard; float e=1.-smoothstep(2.,3.,r); o=vec4(C*(exp(-r*r*2.2)+.10*exp(-r*1.3))*e,0.); }
