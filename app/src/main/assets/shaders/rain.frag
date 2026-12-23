#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
varying vec2 vUv;
uniform sampler2D uTex;
uniform vec2 uFallA;
uniform vec2 uFallB;
uniform float uSlant;
uniform float uAspect;
uniform float uAmount;
uniform vec3 uColor;
void main() {
    vec2 p = vec2(vUv.x * uAspect + vUv.y * uSlant, vUv.y);
    float a = texture2D(uTex, p * vec2(1.5, 1.1) - uFallA).r;
    float b = texture2D(uTex, p * vec2(2.6, 2.0) - uFallB).r;
    float v = (a * 0.42 + b * 0.26) * uAmount;
    gl_FragColor = vec4(uColor * v, v * 0.6);
}
