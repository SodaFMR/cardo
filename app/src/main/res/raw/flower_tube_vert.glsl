// One floret part: a tapered, bent tube, instanced once per part.

layout(location = 0) in vec2 aGrid;  // along the floret (0 base .. 1 top of the body .. 2 tip of the cap), angle around it

out vec3 vNormal;   // view space
out vec3 vModel;    // model space position
out vec4 vFloret;   // s, f, random, style
out vec4 vLight;    // occlusion, voice light (level and speaking rings), swirl, pollen share
out vec4 vCurrent;  // light current tint and strength

vec4 currents(vec3 p, float t) {
    float a = sin(p.x * 1.7 + p.y * 0.9 + t * 0.50 + 1.5 * sin(p.y * 1.3 - t * 0.31));
    float b = sin(-p.x * 1.1 + p.y * 1.9 - t * 0.41 + 1.5 * sin(p.x * 1.6 + t * 0.23) + 2.0);
    float c = sin(length(p.xy) * 3.2 - t * 0.70 + a * 1.2);
    vec3 magenta = vec3(1.00, 0.30, 0.86);
    vec3 violet = vec3(0.80, 0.34, 1.00);
    vec3 pink = vec3(1.00, 0.62, 0.88);
    vec3 blue = vec3(0.42, 0.48, 1.00);
    vec3 tint = mix(magenta, violet, 0.5 + 0.5 * a);
    tint = mix(tint, pink, smoothstep(0.1, 0.9, b) * 0.7);
    tint = mix(tint, blue, smoothstep(0.55, 1.0, c) * 0.40);
    float glow = 0.5 + 0.5 * sin(a * 1.6 + b * 1.3 + c);
    return vec4(tint, glow);
}

void main() {
    Floret fl = floret(gl_InstanceID);
    // Lobes end in a long rounded tip, styles in a short one.
    float cap = min(fl.width * mix(3.2, 1.2, fl.style) / fl.len, 0.3);
    float x = clamp(aGrid.x - 1.0, 0.0, 1.0);
    float s = min(aGrid.x, 1.0) * (1.0 - cap) + x * cap;
    vec3 c, t, n1, n2;
    frame(fl, s, c, t, n1, n2);
    // Lobes are straps lying broad side up; styles are round.
    float thick = mix(0.58, 1.0, fl.style);
    float ca = cos(aGrid.y);
    float sa = sin(aGrid.y);
    float round_ = sqrt(max(1.0 - x * x, 0.0));
    vec3 normal = normalize((ca * n1 + sa * n2 * thick) * round_ + t * x * 0.45);
    vec3 p = c + (ca * n1 * thick + sa * n2) * (fl.width * profile(s, fl.style) * round_);

    vNormal = toView(normal);
    vModel = p;
    vFloret = vec4(s, fl.f, fl.rnd.z, fl.style);
    // Speaking: each ring also carries light, by distance from the axis, so it reads as a ring.
    vLight = vec4(occlusionAt(p, s), fl.level + 3.8 * ringAt(length(p.xy)), fl.swirl, fl.pollen);
    vCurrent = currents(p, uTime);
    gl_Position = toClip(toView(p));
}
