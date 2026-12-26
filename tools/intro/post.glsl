#version 330
in vec2 q; out vec4 o; uniform sampler2D a,b1,b2,b3; uniform float fade;
void main(){ vec2 u=q*.5+.5;
  vec3 c=texture(a,u).rgb+texture(b1,u).rgb*.30+texture(b2,u).rgb*.22+texture(b3,u).rgb*vec3(.10,.16,.26);
  c*=1.-.30*pow(length(q*vec2(.62,.75)),3.);
  c=1.-exp(-c*1.2); float l=dot(c,vec3(.25,.6,.15)); c=max(mix(vec3(l),c,1.28),0.); c=pow(c,vec3(1./2.2)); c=mix(c,c*c*(3.-2.*c),.55);
  c=max(c-.018,0.)*1.018*fade; 
  // Tramado mínimo: evita bandas en los degradados sin engordar el vídeo.
  float n=fract(sin(dot(gl_FragCoord.xy,vec2(12.9898,78.233)))*43758.5453)-.5; o=vec4(c+n/255.*step(.004,c.b+c.r),1.); }
