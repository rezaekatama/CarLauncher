#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
// Rice fields in every stage: just planted with the sky in the water, green, and ripening. Grassy banks between them.
varying vec2 vTexR;       // repeats every 96 m along the road
varying vec3 vMisc;
varying float vScrX;
uniform sampler2D uTex;
uniform sampler2D uSkyA;
uniform sampler2D uSkyB;
uniform float uMix;
uniform float uPan;
uniform vec3 uHaze;
uniform vec3 uTint;
uniform float uFog;
uniform float uSmear;
void main() {
    // on the edge of a triangle, antialiasing can look past the horizon
    float z = vMisc.z > 0.0 ? min(vMisc.z, 2000.0) : 2000.0;
    vec2 d = texture2D(uTex, vTexR * 0.5).rg;
    float grain = (mix(d.r, d.g, uSmear) - 0.5) / (1.0 + z * 0.02);
    float soft = texture2D(uTex, vTexR / vec2(24.0, 12.0)).b - 0.5;
    // terraces of 12 m, each a step higher than the last, cut into plots of 24 m; the banks wander
    float bend = sin(vTexR.x * 0.0654498 + vTexR.y * 0.05);
    float wave = sin(vTexR.x * 0.1963495 - vTexR.y * 0.13);
    float row = (vTexR.y - 11.0 + 2.6 * bend + 0.9 * wave) / 12.0;
    float r = floor(row);
    float col = (vTexR.x + r * 7.0 + 1.5 * sin(vTexR.y * 0.5)) / 24.0;
    float kind = fract(sin(mod(floor(col), 4.0) * 12.99 + mod(r, 9.0) * 78.23) * 43.76);
    vec2 e = fract(vec2(col, row));
    // a pixel covers more ground further out: the banks widen into it and fade
    float px = z * z / 2300.0;
    float wall = 1.0 - smoothstep(0.7, 0.9 + px, e.y * 12.0);           // the step up from the plot before
    float side = 1.0 - smoothstep(0.35, 0.5 + px, 12.0 - abs(e.x - 0.5) * 24.0);
    float lip = 1.0 - smoothstep(0.35, 0.5 + px, (1.0 - e.y) * 12.0);   // its edge, in the light
    float fade = min(1.0, 1.6 / (0.8 + px * px * 0.5));

    float ripe = smoothstep(0.80, 0.86, kind);
    float young = 1.0 - smoothstep(0.34, 0.40, kind);
    float blend = smoothstep(2.0, 9.0, px);                             // too small to tell apart
    ripe = mix(ripe, 0.18, blend);
    young = mix(young, 0.30, blend);
    float v = clamp(0.5 + 1.3 * grain + 0.6 * soft, 0.0, 1.0);
    vec3 rice = mix(vec3(0.13, 0.24, 0.05), vec3(0.34, 0.50, 0.12), v);
    rice = mix(rice, mix(vec3(0.40, 0.36, 0.09), vec3(0.66, 0.56, 0.18), v), ripe * 0.85);
    vec3 c = rice * uTint;
    // young plots: rows of tufts in still water; seen flatter and flatter, the tufts hide the water
    float drop = 1473.0 / z;
    vec2 sv = vec2(vScrX / vMisc.z / 1827.0 - uPan, 0.95 - clamp(drop / 460.0 + grain * 0.03, 0.0, 0.5));
    vec3 sky = texture2D(uSkyA, sv, 2.0).rgb;
    if (uMix > 0.0) sky = mix(sky, texture2D(uSkyB, sv, 2.0).rgb, uMix);
    vec3 pond = mix(vec3(0.16, 0.14, 0.09) * uTint, mix(sky, uHaze, 0.2), 0.78);
    float line = 0.5 + 0.5 * sin(vTexR.y * 12.5664) / (1.0 + px * px * 40.0);
    float tuft = clamp(line * 0.7 + 1.8 * grain + 0.5 * soft + 0.0015 * z - 0.08, 0.0, 0.62);
    c = mix(c, mix(pond, vec3(0.26, 0.42, 0.10) * uTint, tuft), young);
    vec3 grass = mix(vec3(0.17, 0.23, 0.06), vec3(0.42, 0.47, 0.17), clamp(0.5 + 1.6 * grain, 0.0, 1.0)) * uTint;
    c = mix(c, grass, max(side, lip) * fade);
    c = mix(c, grass * vec3(0.60, 0.56, 0.60), wall * fade);
    gl_FragColor = vec4(mix(c, uHaze, clamp(1.0 - exp(-z * (0.0035 + 0.06 * uFog)), 0.0, 0.60 + 0.40 * uFog)), 1.0);
}
