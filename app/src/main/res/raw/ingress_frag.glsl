#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision highp float;
// SurfaceTexture owns the YUV conversion and the producer matrix. Its output
// goes directly to AHardwareBuffer, never to a client-side bitmap.
uniform highp samplerExternalOES source;
in highp vec2 sensorUV;
layout(location=0) out vec4 color;
void main() { color=vec4(texture(source,sensorUV).rgb,1.); }
