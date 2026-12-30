#version 300 es
precision highp float;
in vec2 uv;
layout(location=0) out vec4 color;
uniform sampler2D frame, prior;
uniform int turn, transition;
uniform float fade, scale;
// Keep both images inside their native field of view during a lens change.
void main() {
    vec2 p = turn == 1 ? vec2(uv.y,1.-uv.x) : uv;
    if (transition == 0) { color = texture(frame,p); return; }
    float t=smoothstep(0.,1.,fade);
    vec2 q=(p-.5)*mix(1.,min(1.,scale),t)+.5;
    vec2 r=(p-.5)*mix(min(1.,1./max(scale,.01)),1.,t)+.5;
    color=mix(texture(prior,q),texture(frame,r),t);
}
