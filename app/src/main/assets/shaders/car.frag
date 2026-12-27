#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
varying vec2 vUv;
uniform sampler2D uTex;
uniform vec3 uTint;
uniform vec3 uLift;      // ambient bounce
uniform float uSat;
uniform float uFlash;
uniform sampler2D uGloss;  // r: metres along the car / 4, g: what it mirrors (road .. sky), b: how shiny
uniform float uMirror;     // light paint hardly shows what it mirrors
uniform sampler2D uEnv;    // blurred surroundings, tiling in x
uniform vec2 uShine;       // offset of the surroundings, of the street lights
uniform vec3 uHaze;
uniform float uLamp;
uniform vec4 uAround;       // colour of the trees, hills or water beside the road, and how much of it shows
void main() {
    vec4 t = texture2D(uTex, vUv);   // premultiplied
    float l = dot(t.rgb, vec3(0.30, 0.59, 0.11));
    vec3 c = mix(vec3(l), t.rgb, uSat) * uTint;
    c += t.rgb * uLift * (1.0 - vUv.y);
    c += t.rgb * uFlash * 0.8;
    // surroundings and street lights sliding over paint and glass, front to back
    vec3 g = texture2D(uGloss, vUv).rgb;
    g.b *= uMirror;
    float e = texture2D(uEnv, vec2(g.r * 0.9 - uShine.x, 1.0 - g.g)).r - 0.5;
    float q = fract(g.r * 1.15 - uShine.y) - 0.5;
    float band = max(1.0 - q * q * 45.0, 0.0);
    band *= band * uLamp * g.g;
    c *= 1.0 + g.b * e * 1.25;
    c += g.b * (max(e, 0.0) * 0.34 * uHaze + band * (t.rgb + 0.09) * vec3(1.0, 0.70, 0.40));
    // they colour whatever faces the horizon: doors, flanks and windows
    float side = g.b * uAround.a * max(1.0 - abs(g.g - 0.42) * 1.7, 0.0);
    c = mix(c, uAround.rgb * t.a * (1.0 + e * 1.6), side);
    gl_FragColor = vec4(min(c, vec3(t.a)), t.a);
}
