#version 300 es
precision highp float;
out vec2 uv;
#ifdef CAMERA_OES
uniform mat4 frameToBuffer, producer, queueInverse;
out highp vec2 sensorUV;
#endif
void main() {
    // Satu segitiga menutupi viewport, tanpa VBO dan tanpa sambungan diagonal.
    uv = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
#ifdef CAMERA_OES
    // The camera crop, orthogonal basis and producer transform are affine.
    // Evaluate them three times per frame and interpolate in high precision.
    vec4 point=frameToBuffer*vec4(uv.x,1.-uv.y,0.,1.);
    sensorUV=(producer*(queueInverse*point)).xy;
#endif
    gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
}
