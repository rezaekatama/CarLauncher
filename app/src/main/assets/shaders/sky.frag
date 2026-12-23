#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
varying vec2 vUv;
uniform sampler2D uSkyA;
uniform sampler2D uSkyB;
uniform float uMix;
uniform float uPan;
uniform float uSpan;
uniform vec3 uHaze;
uniform float uFog;
uniform float uFlash;
void main() {
    vec2 uv = vec2(vUv.x * uSpan - uPan, 0.35 + 0.64 * vUv.y);
    vec3 c = texture2D(uSkyA, uv).rgb;
    if (uMix > 0.0) c = mix(c, texture2D(uSkyB, uv).rgb, uMix);   // only while the sky changes
    float low = vUv.y * vUv.y;
    c = mix(c, uHaze, clamp(low * low * 0.55 + uFog * (0.55 + 0.45 * low), 0.0, 1.0));
    c += uFlash * vec3(0.55, 0.60, 0.75) * (0.4 + 0.6 * low);
    gl_FragColor = vec4(c, 1.0);
}
