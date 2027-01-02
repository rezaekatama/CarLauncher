#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
// Around the car while parking: a dark floor with a soft pool of light under the car.
varying vec2 vPx;
uniform vec4 uPool;   // centre and half size in design pixels
uniform float uAlpha;
void main() {
    vec2 d = (vPx - uPool.xy) / uPool.zw;
    vec3 c = vec3(0.043, 0.047, 0.059) + vec3(0.173, 0.184, 0.208) * exp(-dot(d, d));
    // so dark a gradient would show its steps
    c += (fract(sin(dot(fract(vPx / 97.0), vec2(12.99, 78.23))) * 437.58) - 0.5) / 255.0;
    gl_FragColor = vec4(c, 1.0) * uAlpha;
}
