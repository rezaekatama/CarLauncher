#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
// The pattern of a turning tyre, over the plain one in the picture of the car: blended as 2 * src * dst, 0.5 changes nothing.
varying vec2 vUv;
uniform sampler2D uMap;    // 2 cells, front and rear tyre: cosine and sine of the place round the axle, 0 off the tyre; the way across it
uniform sampler2D uTread;  // 1/16 of a turn: red as it is, green as the eye sees it at speed
uniform float uCell;
uniform float uTurn;       // in sixteenths
uniform float uMix;
void main() {
    vec3 m = texture2D(uMap, vec2(vUv.x * 0.5 + uCell, vUv.y)).rgb;
    vec2 d = m.rg * 2.0 - 1.0;
    float on = smoothstep(0.25, 0.85, length(d));
    // the seam of atan is at the back of the wheel
    vec2 t = texture2D(uTread, vec2(atan(d.y, -d.x) * 2.546479 + uTurn, m.b)).rg;
    gl_FragColor = vec4(vec3(0.5 + (mix(t.r, t.g, uMix) - 0.502) * on), 0.5);
}
