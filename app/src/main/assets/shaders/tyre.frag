// A tyre that needs air. The ones in view get a glowing ring; the ones behind the body are drawn as if it were glass.
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
varying vec2 vPx;
uniform vec2 uCentre;
uniform vec4 uInv;     // design px -> the side of the tyre as a unit disc, row by row
uniform vec2 uSweep;   // from there to the other side of the tread
uniform vec3 uColor;
uniform float uPulse;  // 0..1
uniform float uHidden;

float line(float d, float w) { return 1.0 - smoothstep(w, w + 0.035, abs(d)); }

void main() {
    vec2 d = vPx - uCentre;
    vec2 q = vec2(dot(uInv.xy, d), dot(uInv.zw, d));
    float k = clamp(dot(q, uSweep) / dot(uSweep, uSweep), 0.0, 1.0);
    float r = length(q - k * uSweep);   // 1 at the outline of the whole tyre
    float side = length(q);             // 1 at the edge of its side
    float inside = 1.0 - smoothstep(0.98, 1.02, r);
    float halo = (1.0 - inside) * exp(-max(r - 1.0, 0.0) * 5.0) * smoothstep(1.75, 1.25, r);
    float light;
    float dark = 0.0;
    if (uHidden > 0.5) {
        float spokes = smoothstep(0.30, 0.12, abs(sin(atan(q.y, q.x) * 4.0))) * smoothstep(0.62, 0.58, side) * smoothstep(0.14, 0.18, side);
        float tread = smoothstep(1.0, 1.04, side) * line(fract(k * 3.0) - 0.5, 0.10);
        float ink = max(line(r - 1.0, 0.035), inside * max(max(0.75 * line(side - 0.98, 0.012), 0.75 * line(side - 0.63, 0.02)), max(0.5 * spokes, 0.35 * tread)));
        float on = 0.30 + 0.70 * uPulse;
        light = max(ink, 0.24 * inside * uPulse + 0.55 * halo) * on;
        dark = 0.45 * inside;
    } else {
        light = max(line(r - 1.03, 0.04), 0.10 * inside + 0.60 * halo) * uPulse;
    }
    light = min(light, 1.0);
    gl_FragColor = vec4(uColor * light, light + dark * (1.0 - light));
}
