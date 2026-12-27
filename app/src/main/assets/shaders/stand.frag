#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
// What stands beside a road in the city: trees, the planter, a bus stop, and the buildings across the street.
varying vec2 vUv;
varying vec2 vSide;
uniform sampler2D uTex;    // premultiplied
uniform sampler2D uGlow;   // the lights and the glow around them, on black
uniform vec3 uHaze;
uniform vec3 uTint;
uniform vec3 uFar;         // how fast it fades into the haze, how much of it at most, how blurred it is by the speed
uniform float uLamp;       // street lights
uniform float uLights;
void main() {
    vec4 t = texture2D(uTex, vUv, uFar.z);
    if (t.a < 0.004) discard;
    vec3 c = t.rgb * uTint;
    if (uLamp > 0.0) {
        float q = mod(vSide.y, 24.0) - 12.0;
        c += uLamp * t.rgb * (0.22 + exp(-q * q * 0.03)) * vec3(1.0, 0.66, 0.34);
    }
    c = mix(c, uHaze * t.a, clamp(1.0 - exp(-vSide.x * uFar.x), 0.0, uFar.y));
    if (uLights > 0.0) c += texture2D(uGlow, vUv).rgb * uLights;
    gl_FragColor = vec4(c, t.a);
}
