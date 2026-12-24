// The car on its springs: like flat.vert, but the body moves up and down while the tyres stay on the road.
// Needs the fine mesh when uMove is not zero.
attribute vec2 aPos;
uniform vec4 uRect;   // x, y, w, h
uniform vec4 uPart;   // the part of the texture that goes there: x, y, w, h
uniform vec4 uView;   // design px -> NDC: scale.xy, offset.zw
uniform vec2 uMove;   // design px upwards, front and rear
varying vec2 vUv;

// 0 inside an ellipse, 1 a little outside: the dark gap in the wheel arch takes up the difference
float outside(vec2 p, vec2 centre, vec2 size, float gap) {
    return smoothstep(1.0, gap, length((p - centre) / size));
}
void main() {
    vUv = uPart.xy + aPos * uPart.zw;
    vec2 p = uRect.xy + aPos * uRect.zw;
    // face and tread of the front and the rear tyre
    float w = min(outside(p, vec2(1242.0, 550.5), vec2(59.0, 102.0), 1.16),
                  outside(p, vec2(1202.0, 620.5), vec2(47.0, 30.0), 1.35));
    w = min(w, min(outside(p, vec2(1556.0, 475.5), vec2(30.0, 71.0), 1.18),
                   outside(p, vec2(1534.5, 523.0), vec2(37.0, 25.0), 1.30)));
    // nothing moves at the edge of the mesh
    w *= smoothstep(722.0, 748.0, p.x) * smoothstep(1622.0, 1596.0, p.x)
        * smoothstep(128.0, 148.0, p.y) * smoothstep(652.0, 622.0, p.y);
    // light mode has the horizon in the same picture: it stays straight right up to the car
    float level = smoothstep(236.0, 250.0, p.y) * smoothstep(392.0, 366.0, p.y);
    float left = mix(905.0, 795.0, smoothstep(286.0, 350.0, p.y));
    w *= 1.0 - level * (1.0 - smoothstep(left - 28.0, left - 6.0, p.x) * smoothstep(1584.0, 1564.0, p.x));
    p.y -= w * mix(uMove.x, uMove.y, clamp((p.x - 1000.0) / 560.0, 0.0, 1.0));
    gl_Position = vec4(p * uView.xy + uView.zw, 0.0, 1.0);
}
