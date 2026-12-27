// A picture that stands beside the road: a quad in road space, as in world.vert, with its place in the texture.
attribute vec2 aPos;
uniform vec3 uOrg;
uniform vec3 uAxA;
uniform vec3 uAxB;
uniform vec4 uView;
uniform vec4 uUv;     // of the lower left corner, and how much further it is to the opposite one
uniform float uDist;  // travelled distance, wrapped to 24 m
varying vec2 vUv;
varying vec2 vSide;   // depth, and metres along the road from the nearest lamp post
void main() {
    vec3 p = uOrg + aPos.x * uAxA + aPos.y * uAxB;
    float x = 0.627 + p.x * 0.650 - p.y * 0.760;
    float z = 4.140 + p.x * 0.760 + p.y * 0.650;
    vUv = uUv.xy + aPos * uUv.zw;
    vSide = vec2(z, p.x - uDist);
    gl_Position = vec4((1004.0 * z + 1473.0 * x) * uView.x + uView.z * z, (297.0 * z + 1473.0 * (1.006 - p.z)) * uView.y + uView.w * z, z - 1.0, z);
}
