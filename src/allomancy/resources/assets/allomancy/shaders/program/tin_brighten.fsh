#version 150

uniform sampler2D DiffuseSampler;
uniform float Strength;
uniform float Flaring;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec4 c = texture(DiffuseSampler, texCoord);
    float lum = dot(c.rgb, vec3(0.2126, 0.7152, 0.0722));
    // brighten more in brighter areas, with extra flare on bright pixels
    float flare = smoothstep(0.45, 1.0, lum) * (0.25 + 0.35 * Flaring);
    float lift = Strength * (0.15 + lum * 1.25);
    vec3 rgb = c.rgb + (c.rgb * lift) + vec3(flare * Strength);
    fragColor = vec4(clamp(rgb, 0.0, 1.8), c.a);
}
