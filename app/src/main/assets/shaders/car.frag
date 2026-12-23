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
uniform sampler2D uEnv;    // blurred surroundings, tiling in x
uniform vec2 uShine;       // offset of the surroundings, of the street lights
uniform vec3 uHaze;
uniform float uLamp;
void main() {
    vec4 t = texture2D(uTex, vUv);   // premultiplied
    float l = dot(t.rgb, vec3(0.30, 0.59, 0.11));
    vec3 c = mix(vec3(l), t.rgb, uSat) * uTint;
    c += t.rgb * uLift * (1.0 - vUv.y);
    c += t.rgb * uFlash * 0.8;
    // surroundings and street lights sliding over paint and glass, front to back
    vec3 g = texture2D(uGloss, vUv).rgb;
    float e = texture2D(uEnv, vec2(g.r * 0.9 - uShine.x, 1.0 - g.g)).r - 0.5;
    float q = fract(g.r * 1.15 - uShine.y) - 0.5;
    float band = max(1.0 - q * q * 45.0, 0.0);
    band *= band * uLamp * g.g;
    c *= 1.0 + g.b * e * 1.25;
    c += g.b * (max(e, 0.0) * 0.34 * uHaze + band * (t.rgb + 0.09) * vec3(1.0, 0.70, 0.40));
    gl_FragColor = vec4(min(c, vec3(t.a)), t.a);
}
