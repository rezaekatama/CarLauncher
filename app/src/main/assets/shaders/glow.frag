#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
varying vec2 vUv;
uniform vec3 uColor;
void main() {
    vec2 d = (vUv - 0.5) * 2.0;
    float r = dot(d, d);
    float g = max(0.0, 1.0 - r);
    float core = exp(-r * 40.0);
    gl_FragColor = vec4(uColor * (g * g * g * 0.35 + core), 0.0);
}
