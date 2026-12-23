#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
varying vec2 vUv;
uniform sampler2D uTex;
uniform float uPan;
uniform float uSpan;
uniform vec3 uHaze;
uniform vec3 uTint;
uniform float uClear;   // 1 = crisp, 0 = lost in haze
uniform float uLights;
void main() {
    vec4 t = texture2D(uTex, vec2(vUv.x * uSpan - uPan, vUv.y));
    vec3 c = mix(uHaze, uTint * t.r, uClear * (1.0 - 0.45 * vUv.y));
    c += t.g * uLights * uLights * vec3(1.0, 0.76, 0.42);
    gl_FragColor = vec4(c, 1.0) * t.a;
}
