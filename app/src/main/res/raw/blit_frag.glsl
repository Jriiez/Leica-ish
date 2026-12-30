#version 300 es
precision highp float;
in vec2 uv;
layout(location=0) out vec4 color;
uniform sampler2D frame;
uniform int turn;
// Store a counter-clockwise quarter turn, then add 90 degrees to the MP4 display hint.
void main() { color = texture(frame,turn == 1 ? vec2(uv.y,1.-uv.x) : uv); }
