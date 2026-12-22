// Pollen: small clumps of grains crusting the top of the styles. Each clump is a camera-facing quad laid along its
// style; the fragment shader draws the grains in it.

layout(location = 0) in vec2 aCorner;  // -1..1

uniform vec4 uGrain;  // clump half-width in style widths, clumps per style, share of the styles that carry pollen

out vec2 vLocal;       // position in the clump, in clump half-widths, so grains stay round
out vec4 vShade;       // occlusion, random, level, swirl
flat out float vSeed;  // which clump

void main() {
    int per = int(uGrain.y);
    int k = gl_InstanceID / per;
    int g = gl_InstanceID - k * per;
    int id = int(uCount.x) + k;
    Floret fl = floret(id);
    int seed = gl_InstanceID + 70001;
    float h1 = rnd(seed, 1);
    float h2 = rnd(seed, 2);
    float h3 = rnd(seed, 3);

    float s = 1.0 - fl.pollen * (float(g) + 0.15 + 0.7 * h1) / float(per);
    vec3 c, t, n1, n2;
    frame(fl, s, c, t, n1, n2);
    vec3 v = toView(c);
    vec3 vt = toView(t);
    float seen = length(vt.xy);
    vec2 along = vt.xy / max(seen, 1e-3);
    vec2 across = vec2(-along.y, along.x);
    // Clumps of every size, most of them small, clinging to one side of the style or the other. A closed bud and a
    // style that has shed its pollen show none, and a small bloom keeps it on a few styles only: at that size more
    // of it is no longer seen as pollen.
    float halfWidth = fl.width * uGrain.x * (0.40 + 1.25 * h2 * h2) * (1.0 - 0.25 * fl.f) * smoothstep(0.15, 0.8, fl.open)
        * step(0.001, fl.pollen) * step(rnd(id, 8), uGrain.z);
    float halfLength = clamp(fl.pollen * fl.len / float(per) * 0.85 * seen, halfWidth, halfWidth * 1.7) * (0.8 + 0.5 * h3);
    v.xy += across * (h3 - 0.5) * fl.width * 1.5;
    v.xy += along * aCorner.x * halfLength + across * aCorner.y * halfWidth;
    v.z += fl.width * 1.2;

    vLocal = aCorner * vec2(halfLength / max(halfWidth, 1e-5), 1.0);
    vShade = vec4(occlusionAt(c, s), h3, fl.level, fl.swirl);
    vSeed = float(seed);
    gl_Position = toClip(v);
}
