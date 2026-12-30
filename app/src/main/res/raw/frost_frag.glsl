#version 300 es
precision highp float;
in vec2 uv;
layout(location=0) out vec4 color;
uniform sampler2D inputFrame;
uniform vec2 stepUV;
uniform int downsample;

// Prefilter 4x4 dengan empat pembacaan bilinear. Dua pass Gaussian berikutnya
// memakai pasangan tap bilinear untuk mendekati konvolusi tiga belas tap.
void main() {
    if (downsample != 0) {
        vec2 a = stepUV;
        vec2 b = vec2(-a.x,a.y);
        color = (texture(inputFrame,uv-a) + texture(inputFrame,uv+a)
               + texture(inputFrame,uv-b) + texture(inputFrame,uv+b))*.25;
    } else {
        color=texture(inputFrame,uv)*0.1727786339
            +(texture(inputFrame,uv-1.43077593*stepUV)+texture(inputFrame,uv+1.43077593*stepUV))*0.2766067889
            +(texture(inputFrame,uv-3.34292925*stepUV)+texture(inputFrame,uv+3.34292925*stepUV))*0.1139678646
            +(texture(inputFrame,uv-5.26466740*stepUV)+texture(inputFrame,uv+5.26466740*stepUV))*0.0230360296;
    }
}
