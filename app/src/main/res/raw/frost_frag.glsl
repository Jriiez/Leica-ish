#version 300 es
precision highp float;
in vec2 uv;
layout(location=0) out vec4 color;
uniform sampler2D inputFrame;
uniform vec2 stepUV;
uniform int downsample;

// Prefilter 4x4 dengan empat pembacaan bilinear. Dua pass Gaussian berikutnya
// memakai pasangan tap bilinear untuk mendekati konvolusi sembilan tap.
void main() {
    if (downsample != 0) {
        vec2 a = stepUV;
        vec2 b = vec2(-a.x,a.y);
        color = (texture(inputFrame,uv-a) + texture(inputFrame,uv+a)
               + texture(inputFrame,uv-b) + texture(inputFrame,uv+b))*.25;
    } else {
        vec2 nearTap = 1.3846153846*stepUV;
        vec2 farTap  = 3.2307692308*stepUV;
        color = texture(inputFrame,uv)*.2270270270
              + (texture(inputFrame,uv-nearTap)+texture(inputFrame,uv+nearTap))*.3162162162
              + (texture(inputFrame,uv-farTap)+texture(inputFrame,uv+farTap))*.0702702703;
    }
}
