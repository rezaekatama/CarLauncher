// A tyre that needs air, seen from above while parking: its outline glows through the body. Widths are in design pixels,
// as the side of a tyre is next to nothing from there.
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
varying vec2 vUv;
varying vec2 vPx;
uniform vec2 uCentre;
uniform vec4 uInv;     // as in tyre.frag
uniform vec2 uSweep;
uniform vec3 uColor;
uniform float uLight;  // 0..1

void main() {
    vec2 d = vPx - uCentre;
    vec2 q = vec2(dot(uInv.xy, d), dot(uInv.zw, d));
    vec2 o = q - clamp(dot(q, uSweep) / dot(uSweep, uSweep), 0.0, 1.0) * uSweep;
    float r = length(o);                // 1 at the outline
    vec2 n = o / max(r, 0.001);
    float px = (r - 1.0) / max(length(vec2(dot(uInv.xz, n), dot(uInv.yw, n))), 0.0001);
    float line = 1.0 - smoothstep(2.5, 4.5, abs(px));
    float inside = smoothstep(1.0, -1.0, px);
    float halo = (1.0 - inside) * exp(-max(px, 0.0) / 11.0) * smoothstep(42.0, 20.0, px);
    // px is too small beyond the ends of a narrow tyre, so the glow has to end before the edge of what is drawn
    vec2 e = smoothstep(0.0, 0.16, min(vUv, 1.0 - vUv));
    halo *= e.x * e.y;
    float light = max(line, 0.32 * inside + 0.65 * halo) * uLight;
    gl_FragColor = vec4(uColor * light, light);
}
