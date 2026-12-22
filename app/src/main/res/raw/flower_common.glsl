// Shared by every vertex shader of the bloom. Model space: the flower's axis is +z (towards the camera), the
// receptacle sits at the origin and a resting bloom is about one unit in radius.

const float PI = 3.14159265;
const float GOLDEN_ANGLE = 2.39996323;
const int HISTORY = 32;

uniform float uTime;            // seconds
uniform vec2 uCount;            // corolla lobes, styles (level of detail)
uniform vec4 uCamera;           // tilt x, tilt y, spin, distance
uniform vec4 uFrame;            // clip scale x, clip scale y, clip offset x, clip offset y
uniform vec4 uGrow;             // bloom 0..1, fold 0..1, length gain, floret width
uniform vec4 uMotion;           // flow amplitude, swirl angle, swirl strength, breath
uniform vec4 uWave;             // level -> length, level -> splay, wave delay to the rim (history samples), speaking rings
uniform float uLevel[HISTORY];  // smoothed level, newest first
uniform float uLevelShift;      // fraction of a sample elapsed since uLevel[0]

struct Floret {
    vec3 base;      // where it leaves the receptacle
    vec3 axis;      // resting direction
    vec3 eOut;      // unit vector that opens the floret away from the axis
    vec3 eTan;      // unit vector around the bloom
    float len;
    float width;
    float f;        // 0 centre .. 1 rim
    float open;     // this floret's own bloom 0..1
    float level;    // voice level reaching this floret now
    float swirl;    // 0..1 nearness of the thinking swirl
    float style;    // 0 = corolla lobe (pale, broad), 1 = style and anther tube (slender, dark, pollen at the tip)
    float pollen;   // share of the style's length crusted with pollen
    vec4 rnd;
};

uint hash(uint x) {
    x ^= x >> 16;
    x *= 0x7feb352dU;
    x ^= x >> 15;
    x *= 0x846ca68bU;
    x ^= x >> 16;
    return x;
}

float rnd(int id, int k) {
    return float(hash(uint(id) * 16U + uint(k)) >> 8) * (1.0 / 16777216.0);
}

// The level as it was `delay` samples ago.
float levelAt(float delay) {
    float d = clamp(delay + uLevelShift, 0.0, float(HISTORY) - 1.001);
    int i = int(d);
    return mix(uLevel[i], uLevel[i + 1], d - float(i));
}

// Speaking: rings leave the core at a steady pace, each as strong as the voice was when it set out. 0..1 at distance
// r from the axis.
float ringAt(float r) {
    float crest = 0.5 + 0.5 * sin(r * 10.5 - uTime * 6.3);
    return uWave.w * crest * crest * (0.35 + 0.65 * levelAt(r * uWave.z));
}

// The current: a slow field of travelling waves, so neighbours lean together and the lean wanders over the bloom.
vec2 flow(vec2 p, float t) {
    vec2 w = vec2(0.0);
    w += vec2(0.80, 0.60) * sin(dot(p, vec2(1.30, 0.70)) - t * 0.90);
    w += vec2(-0.50, 0.85) * sin(dot(p, vec2(-0.90, 1.60)) - t * 0.63 + 1.7);
    w += vec2(0.30, -0.95) * 0.7 * sin(dot(p, vec2(2.10, -1.20)) - t * 1.31 + 4.1);
    w += vec2(-p.y, p.x) * 0.9 * sin(t * 0.37 + length(p) * 1.9);
    return w;
}

Floret floret(int id) {
    Floret fl;
    // Two interleaved spirals: the pale corolla lobes first, then the slender styles that stand a little above them.
    float style = step(uCount.x, float(id) + 0.5);
    float i = float(id) - style * uCount.x;
    float f = (i + 0.5) / mix(uCount.x, uCount.y, style);
    vec4 r = vec4(rnd(id, 0), rnd(id, 1), rnd(id, 2), rnd(id, 3));
    float phi = i * GOLDEN_ANGLE + style * 1.9 + (r.x - 0.5) * 0.5;
    vec2 radial = vec2(cos(phi), sin(phi));

    // The centre opens first; the rim follows.
    float open = clamp(uGrow.x * 1.6 - f * 0.6, 0.0, 1.15);
    open = open * open * (3.0 - 2.0 * min(open, 1.0));

    // Listening: the voice runs out from the core as crests, not as one swell.
    float crest = 0.5 + 0.5 * sin(f * 9.0 - uTime * 7.5 + r.x * 0.9);
    float level = levelAt(f * uWave.z) * mix(1.0, 0.25 + 0.95 * crest, 1.0 - uWave.w);
    float dPhi = abs(fract((phi - uMotion.y) / (2.0 * PI) + 0.5) - 0.5) * 2.0;
    float swirl = uMotion.z * exp(-dPhi * dPhi * 9.0);

    // Upright in the middle, splaying past the horizontal at the rim.
    float breath = uMotion.w * sin(uTime * 0.62 - f * 1.4);
    float theta = 1.78 * pow(f, 1.05) * (0.84 + 0.32 * r.y) + (r.z - 0.5) * 0.30;
    theta *= mix(0.07, 1.0, open) * (1.0 + 0.035 * breath);
    theta += uWave.y * level * (0.25 + 0.75 * f) - uGrow.y * 0.52 * f;

    float st = sin(theta);
    float ct = cos(theta);
    fl.axis = vec3(radial * st, ct);
    fl.eOut = vec3(radial * ct, -st);
    fl.eTan = vec3(-radial.y, radial.x, 0.0);
    // No two florets point quite the same way.
    fl.axis = normalize(fl.axis + fl.eTan * (rnd(id, 7) - 0.5) * 0.60 * open);

    float spread = mix(0.45, 1.0, open);
    fl.base = vec3(radial * 0.30 * sqrt(f) * spread, -0.12 * f);

    // Lengths vary a good deal, and a few strays reach well past the rest.
    float len = mix(0.44, 0.80, smoothstep(0.0, 0.70, f)) * mix(0.60 + 0.66 * r.z, 1.32, step(0.92, r.w) * f);
    len *= mix(1.0 - 0.05 * f, 1.10 + 0.08 * f, style);
    len *= mix(0.42, 1.0, open) * uGrow.z;
    len *= 1.0 + uWave.x * level + 0.02 * breath - 0.14 * uGrow.y;
    fl.len = len;

    fl.width = uGrow.w * mix(1.12, 0.92, f) * (0.86 + 0.28 * r.x) * mix(1.0, 0.52, style);
    fl.style = style;
    // About a third of the styles have shed their pollen already.
    fl.pollen = style * step(0.30, rnd(id, 5)) * (0.12 + 0.30 * rnd(id, 5) * rnd(id, 6)) * (1.0 - 0.30 * f);
    fl.f = f;
    fl.open = open;
    fl.level = level;
    fl.swirl = swirl;
    fl.rnd = r;
    return fl;
}

// Point on the floret's midline at s (0 base .. 1 tip). Bending keeps the chord length, so florets never stretch.
vec3 curve(Floret fl, float s) {
    float s2 = s * s;
    // Mass and lag: heavier florets answer later, and every tip trails its own base.
    float lag = (0.25 + 0.55 * fl.rnd.y) * s;
    vec2 w = flow(fl.base.xy * 2.2 + fl.axis.xy * 0.9, uTime - lag);
    float flex = uMotion.x * (0.55 + 0.75 * fl.rnd.z) * (0.35 + 0.65 * fl.f) * fl.open;
    float lean = dot(w, fl.eOut.xy) * flex;
    float sway = dot(w, fl.eTan.xy) * flex;

    // Resting shape: a soft outward arc and a slight personal curl.
    float arc = (0.04 + 0.22 * fl.f) * (0.6 + 0.8 * fl.rnd.w) * fl.open;
    float curl = (fl.rnd.x - 0.5) * 0.30;
    // Thinking: the whole bloom winds into a slow spiral and eases back, and leans further where the swirl passes.
    // Listening: a passing crest parts neighbours to either side. Error: the tips fold back in.
    float twist = fl.swirl * 0.22 + uMotion.z * (0.62 + 0.20 * sin(uTime * 0.85 - fl.f * 2.2));
    float part = (step(0.5, fl.rnd.x) - 0.5) * 3.2 * uWave.y * fl.level;
    float fold = uGrow.y * (0.10 + 0.62 * fl.f);

    // No floret is quite straight.
    float wavy = 0.07 * sin(s * (2.0 + 2.6 * fl.rnd.w) + fl.rnd.x * 6.3) * s * fl.open;
    float out_ = (arc + lean - fold) * s2 + 0.05 * fl.level * sin(s * 5.0 - uTime * 7.0 + fl.rnd.x * 6.3) * s
        + wavy * (fl.rnd.y - 0.5) * 2.0;
    float tan_ = (curl + sway + twist + part) * s2 + wavy;
    vec3 dir = normalize(fl.axis + fl.eOut * out_ * 0.62 + fl.eTan * tan_ * 0.62);
    vec3 p = fl.base + dir * (fl.len * s);
    // Speaking: a passing ring lifts the florets and pushes them outward, so it shows as a ripple across the bloom.
    float ripple = ringAt(length(p.xy)) * s * fl.open;
    return p + vec3(normalize(p.xy + 1e-4) * 0.055, 0.070) * ripple;
}

// How wide the floret is at s, as a share of its width: lobes broaden a little towards the top, styles thin out.
float profile(float s, float style) {
    return mix(mix(0.80, 1.0, smoothstep(0.0, 0.45, s)) * (1.0 - 0.22 * smoothstep(0.55, 1.0, s)), 1.0 - 0.22 * s, style);
}

// Midline point and a frame around it: t along the floret, n1 and n2 across.
void frame(Floret fl, float s, out vec3 c, out vec3 t, out vec3 n1, out vec3 n2) {
    c = curve(fl, s);
    t = normalize(curve(fl, s + 0.03) - c);
    n1 = normalize(cross(t, fl.eTan));
    n2 = cross(t, n1);
}

// Height of the bloom's outer surface above the receptacle at distance r from the axis.
float canopy(float r) {
    return 0.46 - 0.16 * r * r - 0.20 * r * r * r * r * r * r;
}

// How much daylight reaches a point: less the deeper it sits under the bloom's surface.
float occlusionAt(vec3 p, float s) {
    float depth = max(canopy(length(p.xy)) - p.z, 0.0);
    float shade = exp(-depth * 5.2) * mix(0.40, 1.0, smoothstep(0.0, 0.6, s));
    // The core is lit from inside, so its gaps never go dark.
    return mix(shade, 1.0, exp(-dot(p.xy, p.xy) * 7.0) * 0.6);
}

// Model space to clip space: a slow tilt and spin, then a perspective camera looking down the axis.
vec3 toView(vec3 p) {
    float cz = cos(uCamera.z), sz = sin(uCamera.z);
    p = vec3(p.x * cz - p.y * sz, p.x * sz + p.y * cz, p.z);
    float cx = cos(uCamera.x), sx = sin(uCamera.x);
    p = vec3(p.x, p.y * cx - p.z * sx, p.y * sx + p.z * cx);
    float cy = cos(uCamera.y), sy = sin(uCamera.y);
    p = vec3(p.x * cy + p.z * sy, p.y, -p.x * sy + p.z * cy);
    return p;
}

vec3 normalToView(vec3 n) {
    return toView(n);
}

vec4 toClip(vec3 v) {
    float d = uCamera.w;
    float zc = d - v.z;
    float near = d - 2.2;
    float far = d + 2.2;
    float z = (far + near) / (far - near) * zc - 2.0 * far * near / (far - near);
    return vec4(v.x * d * uFrame.x + uFrame.z * zc, v.y * d * uFrame.y + uFrame.w * zc, z, zc);
}
