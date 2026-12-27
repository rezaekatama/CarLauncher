#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
// keeps white UI text readable on bright skies
varying vec2 vPx;
uniform float uDark;
uniform float uRail;
uniform float uStreet;   // 1 in a city: bright shop windows pass behind the clock
void main() {
    float left = smoothstep(980.0, 120.0, vPx.x) * smoothstep(700.0, 100.0, vPx.y);
    float top = smoothstep(150.0, 0.0, vPx.y);
    float low = smoothstep(560.0, 941.0, vPx.y);
    float a = clamp(left * 0.46 + top * 0.22 + low * 0.34, 0.0, 0.7) * uDark;
    vec2 d = (vPx - vec2(400.0, 205.0)) / vec2(520.0, 215.0);
    a = max(a, uStreet * 0.60 * smoothstep(1.0, 0.25, dot(d, d)));
    float rail = step(vPx.x, uRail);
    a = mix(a, 0.52, rail);
    gl_FragColor = vec4(vec3(0.05, 0.07, 0.13) * a, a);
}
