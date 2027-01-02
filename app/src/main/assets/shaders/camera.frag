#extension GL_OES_EGL_image_external : require
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
// What the cameras see around the car, drawn by 360 Viewer. Its colours are already multiplied with their alpha.
varying vec2 vUv;
varying vec2 vPx;
uniform samplerExternalOES uTex;
uniform mat4 uCrop;
uniform float uAlpha;
uniform float uStudio;   // 1 while parking: what is further away loses its colour
uniform vec4 uInset;     // centre and half size of the rear camera's picture in it, which gets round corners
uniform vec2 uUnit;      // one design pixel in vUv
const float ROUND = 40.0;

vec4 seen(vec2 uv) { return texture2D(uTex, (uCrop * vec4(uv.x, 1.0 - uv.y, 0.0, 1.0)).xy); }

vec4 far(vec4 c) {
    return vec4(mix(dot(c.rgb, vec3(0.30, 0.59, 0.11)) * vec3(0.47, 0.49, 0.53), c.rgb, smoothstep(0.25, 0.85, c.a)), c.a);
}

void main() {
    vec4 c = seen(vUv);
    if (uStudio > 0.5) {
        vec2 p = vPx - uInset.xy;
        vec2 q = abs(p) - uInset.zw;
        float inset = max(q.x, q.y) < 0.0 ? smoothstep(1.0, -1.0, length(max(q + ROUND, 0.0)) - ROUND) : 0.0;
        // beside the round corners the road goes on, which is hidden there: what is beyond the edge stands in for it
        vec2 over = max(q.x, q.y) < 0.0 ? sign(p) * -2.0 * (q.x > q.y ? vec2(q.x, 0.0) : vec2(0.0, q.y)) : vec2(0.0);
        c = inset > 0.99 ? c : mix(far(seen(vUv + over * uUnit)), c, inset);
    }
    gl_FragColor = c * uAlpha;
}
