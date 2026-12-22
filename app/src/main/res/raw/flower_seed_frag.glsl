// A pappus seed seen against the light: a bright grain in a disc of fine hairs.

in vec2 vCorner;
in vec2 vSeed;

uniform vec4 uLook;  // glow, desaturate, brighten, alpha

out vec4 fragColor;

void main() {
    float r = length(vCorner);
    float a = atan(vCorner.y, vCorner.x);
    float hairs = pow(abs(sin(a * 11.0 + vSeed.x * 6.3)), 8.0) + 0.6 * pow(abs(sin(a * 19.0 + 1.7)), 14.0);
    float hair = hairs * smoothstep(1.0, 0.25, r) * smoothstep(0.02, 0.10, r);
    float grain = exp(-r * r * 90.0);
    float haze = exp(-r * r * 5.0) * 0.22;
    float light = (hair * 0.60 + grain + haze) * vSeed.y * uLook.w;
    vec3 color = mix(vec3(1.0, 0.84, 1.0), vec3(1.0), grain + hair * 0.5);
    // Mostly added light, so the seeds glow over dark and light apps alike.
    fragColor = vec4(color * light, light * 0.55);
}
