// Shades a floret part: colour along its length, soft daylight from above, glow from inside the bloom.

in vec3 vNormal;
in vec3 vModel;
in vec4 vFloret;   // s, f, random, style
in vec4 vLight;    // occlusion, voice light (level and speaking rings), swirl, pollen share
in vec4 vCurrent;

uniform vec4 uLook;   // glow, desaturate, brighten, alpha
uniform vec4 uTint;   // cool (thinking), warm (speaking), current strength, level -> glow

out vec4 fragColor;

const vec3 PALE = vec3(0.970, 0.680, 0.965);
const vec3 PINK = vec3(0.870, 0.430, 0.865);
const vec3 MAGENTA = vec3(0.760, 0.150, 0.740);
const vec3 VIOLET = vec3(0.560, 0.080, 0.600);
const vec3 DEEP = vec3(0.300, 0.020, 0.330);
const vec3 POLLEN = vec3(0.985, 0.950, 0.990);

void main() {
    float s = vFloret.x;
    float f = vFloret.y;
    float r = vFloret.z;
    float style = vFloret.w;
    vec3 n = normalize(vNormal);

    // Corolla lobes: pale at the core, pink and then vivid magenta towards the rim, lighter at their rounded tips.
    float where = f + (r - 0.5) * 0.3;
    vec3 lobe = mix(mix(PALE, vec3(1.0), 0.22), PALE, smoothstep(0.0, 0.30, where));
    lobe = mix(lobe, PINK, smoothstep(0.22, 0.90, where) * 0.80);
    lobe = mix(lobe, MAGENTA, smoothstep(0.70, 1.10, where) * 0.55);
    lobe = mix(lobe * mix(MAGENTA, vec3(1.0), 0.35), lobe, smoothstep(0.0, 0.6, s));
    lobe = mix(lobe, mix(lobe, mix(PALE, vec3(1.0), 0.25), 0.7), smoothstep(0.72, 1.0, s));
    // Styles: saturated magenta with a darker violet band below the tip, pale where the pollen sits.
    vec3 stem = mix(MAGENTA, VIOLET, 0.15 + 0.35 * r);
    stem = mix(stem, VIOLET * 0.85, smoothstep(0.50, 0.72, s) * (1.0 - smoothstep(0.90, 0.98, s)) * 0.75);
    stem = mix(stem, mix(PINK, POLLEN, 0.5), smoothstep(1.0 - vLight.w, 1.0, s) * 0.8);
    vec3 albedo = mix(lobe, stem, style);

    // Light currents drifting through the bloom.
    albedo = mix(albedo, albedo * vCurrent.rgb * 1.45, uTint.z * 0.55);

    // Soft daylight from above and to the left, with light wrapping round each floret.
    vec3 key = normalize(vec3(-0.38, 0.52, 0.76));
    float diffuse = pow(clamp(dot(n, key) * 0.5 + 0.5, 0.0, 1.0), 1.3);
    float occlusion = vLight.x;
    float facing = clamp(n.z, 0.0, 1.0);
    // The side of the bloom turned away from the light sits in soft shade.
    float side = dot(normalize(vModel + vec3(0.0, 0.0, 0.4)), vec3(-0.45, 0.62, 0.64));
    // Lit tops are pale; away from the light a petal does not go grey, it goes deeper and more saturated.
    float light = (0.30 + 0.80 * diffuse) * mix(0.08, 1.0, occlusion) * (0.90 + 0.16 * side);
    vec3 rich = albedo * albedo * mix(vec3(1.0), albedo, 0.5);
    vec3 color = mix(rich, albedo, smoothstep(0.20, 0.80, light)) * mix(0.27, 0.93, smoothstep(0.15, 0.92, light));
    // Petals are thin: where light is blocked it still seeps through, saturated and dark.
    color += albedo * albedo * DEEP * 2.2 * (1.0 - occlusion);
    // Light scatters inside them too, so their edges turn richer, not greyer.
    float edge = pow(1.0 - facing, 2.0);
    color = mix(color, color * mix(vec3(0.62, 0.30, 0.64), vec3(0.85), style), edge * mix(0.55, 0.85, smoothstep(0.1, 0.5, f)));
    color += mix(PINK, PALE, 0.6) * edge * 0.22 * occlusion * style;
    // A soft sheen along the top.
    vec3 h = normalize(key + vec3(0.0, 0.0, 1.0));
    color += vec3(1.0, 0.94, 1.0) * pow(max(dot(n, h), 0.0), 18.0) * 0.12 * occlusion;

    // The core glows as if lit from inside.
    float core = exp(-dot(vModel.xy, vModel.xy) * 5.5);
    color += PALE * core * (0.03 + 0.10 * uLook.x) * (0.4 + 0.6 * occlusion);
    // Voice, swirl and currents add light of their own.
    float tip = smoothstep(0.35, 1.0, s);
    color += mix(MAGENTA, PALE, 0.55) * vLight.y * uTint.w * (0.25 + 0.75 * tip);
    color += vec3(0.50, 0.52, 1.0) * vLight.z * (0.30 + 0.70 * tip) * 0.42;
    color += vCurrent.rgb * vCurrent.a * uTint.z * 0.16 * (0.3 + 0.7 * occlusion);

    // State tints: thinking cools towards blue-violet, speaking warms towards rose.
    color = mix(color, vec3(color.r * 0.62, color.g + 0.05, min(color.b * 1.12 + 0.08, 1.0)), uTint.x);
    color = mix(color, color * vec3(1.12, 0.90, 0.90) + vec3(0.05, 0.0, 0.0), uTint.y);
    color += (PALE - color) * uLook.z * 0.22 + color * uLook.z * 0.10;
    float luma = dot(color, vec3(0.299, 0.587, 0.114));
    color = mix(color, vec3(luma) * vec3(1.0, 0.94, 1.02), uLook.y);

    fragColor = vec4(clamp(color, 0.0, 1.0) * uLook.w, uLook.w);
}
