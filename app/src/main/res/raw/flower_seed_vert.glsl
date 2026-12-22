// Success: a few pappus seeds leave the bloom and drift up the screen. They live in view space, so "up" stays up
// whatever the bloom's tilt.

layout(location = 0) in vec2 aCorner;  // -1..1

uniform vec4 uSeeds;  // flight progress 0..1, seed count

out vec2 vCorner;
out vec2 vSeed;  // random, brightness

void main() {
    int seed = gl_InstanceID + 9001;
    float h1 = rnd(seed, 1);
    float h2 = rnd(seed, 2);
    float h3 = rnd(seed, 3);
    float h4 = rnd(seed, 4);

    // Each seed lets go a little after the last and slows as it climbs.
    float t = clamp((uSeeds.x - h1 * 0.22) / 0.78, 0.0, 1.0);
    float climb = 1.0 - (1.0 - t) * (1.0 - t);
    float a = PI * 0.5 + (h2 - 0.5) * 2.6;
    vec2 from = vec2(cos(a), sin(a)) * (0.20 + 0.40 * h3);
    vec2 p = from + vec2(cos(a), sin(a)) * 0.25 * climb;
    p += vec2((h4 - 0.5) * 0.55 * climb + 0.07 * sin(t * 8.0 + h1 * 6.3), 0.85 * climb * (0.65 + 0.6 * h2));

    float size = 0.115 * (0.7 + 0.6 * h3) * smoothstep(0.0, 0.18, t);
    float turn = h4 * 6.3 + t * 1.6 * (h1 - 0.5);
    vec2 corner = vec2(aCorner.x * cos(turn) - aCorner.y * sin(turn), aCorner.x * sin(turn) + aCorner.y * cos(turn));

    vCorner = aCorner;
    vSeed = vec2(h1, smoothstep(0.0, 0.12, t) * (1.0 - smoothstep(0.62, 1.0, t)));
    gl_Position = toClip(vec3(p + corner * size, 0.55 + 0.5 * climb));
}
