#version 300 es
precision highp float;
in vec2 uv;
layout(location=0) out vec4 color;
uniform sampler2D inputFrame;
uniform vec2 stepUV;
uniform int downsample;

// Prefilter 4x4 dengan empat pembacaan bilinear. Dua pass Gaussian berikutnya
// memakai pasangan tap bilinear untuk mendekati konvolusi 25 tap.
void main() {
    if (downsample != 0) {
        vec2 a = stepUV;
        vec2 b = vec2(-a.x,a.y);
        color = (texture(inputFrame,uv-a) + texture(inputFrame,uv+a)
               + texture(inputFrame,uv-b) + texture(inputFrame,uv+b))*.25;
    } else {
        color=texture(inputFrame,uv)*0.0838748815
            +(texture(inputFrame,uv-1.48372970*stepUV)+texture(inputFrame,uv+1.48372970*stepUV))*0.1589754227
            +(texture(inputFrame,uv-3.46209543*stepUV)+texture(inputFrame,uv+3.46209543*stepUV))*0.1282636361
            +(texture(inputFrame,uv-5.44060297*stepUV)+texture(inputFrame,uv+5.44060297*stepUV))*0.0871549244
            +(texture(inputFrame,uv-7.41933087*stepUV)+texture(inputFrame,uv+7.41933087*stepUV))*0.0498756195
            +(texture(inputFrame,uv-9.39835443*stepUV)+texture(inputFrame,uv+9.39835443*stepUV))*0.0240371474
            +(texture(inputFrame,uv-11.37774469*stepUV)+texture(inputFrame,uv+11.37774469*stepUV))*0.0097558092;
    }
}
