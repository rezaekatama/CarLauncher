#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
// Tea beside the road: rows of clipped bushes that wander along it, with narrow paths between the plots.
varying vec2 vTexR;       // repeats every 96 m along the road
varying vec3 vMisc;
uniform sampler2D uTex;
uniform vec3 uHaze;
uniform vec3 uTint;
uniform float uFog;
uniform float uSmear;
void main() {
    // on the edge of a triangle, antialiasing can look past the horizon
    float z = vMisc.z > 0.0 ? min(vMisc.z, 2000.0) : 2000.0;
    vec2 d = texture2D(uTex, vTexR * 0.5).rg;
    float leaf = (mix(d.r, d.g, uSmear) - 0.5) / (1.0 + z * 0.02);
    float soft = texture2D(uTex, vTexR / vec2(24.0, 12.0)).b - 0.5;
    float px = z * z / 2300.0;                                          // metres of ground in a pixel
    float bend = sin(vTexR.x * 0.0654498 + vTexR.y * 0.06);
    float wave = sin(vTexR.x * 0.1963495 - vTexR.y * 0.11);
    // plots of about 24 by 19 m, some with young leaves
    vec2 plot = vec2(vTexR.x / 24.0 + 0.10 * wave, (vTexR.y + 2.5 * bend) / 19.0);
    vec2 e = abs(fract(plot) - 0.5);
    float kind = fract(sin(mod(floor(plot.x), 4.0) * 12.99 + mod(floor(plot.y), 9.0) * 78.23) * 43.76);
    float path = max(smoothstep(0.5 - (1.0 + px) / 24.0, 0.5 - 0.6 / 24.0, e.x), smoothstep(0.5 - (1.0 + px) / 19.0, 0.5 - 0.6 / 19.0, e.y));
    path *= min(1.0, 1.5 / (0.8 + px * 0.7));
    // round tops with dark gaps; too small to see further out
    float lump = 0.10 * sin(vTexR.x * 4.18879 + 5.0 * bend) + 0.8 * leaf;
    float row = abs(sin((vTexR.y + 2.6 * bend + 0.9 * wave + 0.5 * lump) * 2.0944));
    float top = mix(0.30 + 0.70 * smoothstep(0.05, 0.60, row), 0.82, smoothstep(0.25, 1.4, px));
    float v = clamp(top * (0.85 + 1.2 * leaf + lump + 0.6 * soft), 0.0, 1.0);
    vec3 c = mix(vec3(0.05, 0.10, 0.03), mix(vec3(0.31, 0.53, 0.15), vec3(0.45, 0.67, 0.18), step(0.68, kind)), v);
    c = mix(c, vec3(0.36, 0.33, 0.20) * (1.0 + leaf), path) * uTint;
    gl_FragColor = vec4(mix(c, uHaze, clamp(1.0 - exp(-z * (0.0045 + 0.06 * uFog)), 0.0, 0.42 + 0.58 * uFog)), 1.0);
}
