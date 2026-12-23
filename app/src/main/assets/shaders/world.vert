// Quad in road space, metres: s = along the car (towards its tail), t = across the road, h = up.
// The camera constants were solved from the wheel sizes / contact points in the car photo,
// so the road shares the exact perspective of the car.
attribute vec2 aPos;
uniform vec3 uOrg;
uniform vec3 uAxA;
uniform vec3 uAxB;
uniform vec4 uView;
uniform float uDist;  // travelled distance, wrapped to 24 m
varying vec2 vRoad;   // s, t relative to the car
varying vec2 vTexR;   // world-locked texture coordinates
varying vec3 vMisc;   // world s, height, depth
varying float vScrX;  // design px * depth
void main() {
    vec3 p = uOrg + aPos.x * uAxA + aPos.y * uAxB;
    float x = 0.627 + p.x * 0.650 - p.y * 0.760;
    float z = 4.140 + p.x * 0.760 + p.y * 0.650;
    float px = 1004.0 * z + 1473.0 * x;
    float py = 297.0 * z + 1473.0 * (1.006 - p.z);
    vScrX = px;
    vRoad = p.xy;
    vTexR = vec2(p.x - uDist, p.y + p.z);
    vMisc = vec3(p.x - uDist, p.z, z);
    gl_Position = vec4(px * uView.x + uView.z * z, py * uView.y + uView.w * z, z - 1.0, z);
}
