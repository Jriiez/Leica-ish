#version 300 es
precision highp float;
in vec2 uv;
layout(location=0) out vec4 color;
uniform sampler2D frame, prior;
uniform int turn, transition;
uniform float fade, scale, drift;
vec4 held(sampler2D image, vec2 point) {
    if(drift<=0.001) return texture(image,point);
    vec2 uvHold=.5+(point-.5)*(1.-.024*drift);
    vec2 d=vec2(1.75*drift)/vec2(textureSize(image,0));
    vec2 e=d*vec2(-1.,1.);
    return texture(image,uvHold)*.4+
        .15*(texture(image,uvHold+d)+texture(image,uvHold-d)+
             texture(image,uvHold+e)+texture(image,uvHold-e));
}
// Keep both images inside their native field of view during a lens change.
void main() {
    vec2 p = turn == 1 ? vec2(uv.y,1.-uv.x) : uv;
    if (transition == 0) { color = held(frame,p); return; }
    float t=smoothstep(0.,1.,fade);
    vec2 q=(p-.5)*mix(1.,min(1.,scale),t)+.5;
    vec2 r=(p-.5)*mix(min(1.,1./max(scale,.01)),1.,t)+.5;
    color=mix(held(prior,q),texture(frame,r),t);
}
