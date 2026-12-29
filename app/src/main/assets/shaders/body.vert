// The car on its springs: like flat.vert, but the body moves up and down while the tyres stay on the road.
// Needs the fine mesh when uMove is not zero.
attribute vec2 aPos;
uniform vec4 uRect;   // x, y, w, h
uniform vec4 uPart;   // the part of the texture that goes there: x, y, w, h
uniform vec4 uView;   // design px -> NDC: scale.xy, offset.zw
uniform vec2 uMove;   // design px upwards, front and rear
uniform vec4 uTyres[4];   // centre and half size: face and tread of the front and the rear tyre
uniform vec3 uOutline;    // the edge of the car: left above and below the horizon, right
varying vec2 vUv;

// 0 inside an ellipse, 1 a little outside: the dark gap in the wheel arch takes up the difference
float outside(vec2 p, vec4 tyre, float gap) {
    return smoothstep(1.0, gap, length((p - tyre.xy) / tyre.zw));
}
void main() {
    vUv = uPart.xy + aPos * uPart.zw;
    vec2 p = uRect.xy + aPos * uRect.zw;
    float w = min(outside(p, uTyres[0], 1.16), outside(p, uTyres[1], 1.35));
    w = min(w, min(outside(p, uTyres[2], 1.18), outside(p, uTyres[3], 1.30)));
    // nothing moves at the edge of the mesh
    w *= smoothstep(736.0, 756.0, p.x) * smoothstep(1622.0, 1596.0, p.x)
        * smoothstep(128.0, 148.0, p.y) * smoothstep(652.0, 622.0, p.y);
    // light mode has the horizon in the same picture: it stays straight right up to the car
    float level = smoothstep(236.0, 250.0, p.y) * smoothstep(392.0, 366.0, p.y);
    float left = mix(uOutline.x, uOutline.y, smoothstep(286.0, 350.0, p.y));
    w *= 1.0 - level * (1.0 - smoothstep(left - 28.0, left - 6.0, p.x) * smoothstep(uOutline.z, uOutline.z - 20.0, p.x));
    p.y -= w * mix(uMove.x, uMove.y, clamp((p.x - 1000.0) / 560.0, 0.0, 1.0));
    gl_Position = vec4(p * uView.xy + uView.zw, 0.0, 1.0);
}
