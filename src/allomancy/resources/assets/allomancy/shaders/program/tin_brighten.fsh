#version 150

uniform sampler2D DiffuseSampler;
uniform float Strength;
uniform float Flaring;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec4 c = texture(DiffuseSampler, texCoord);
    float lum = dot(c.rgb, vec3(0.2126, 0.7152, 0.0722));

    // Dark stays near baseline; bright ramps extremely hard.
    float brightRamp = pow(smoothstep(0.08, 1.0, lum), 2.2);
    float bloomMask = smoothstep(0.35, 1.0, lum);

    float lift = Strength * brightRamp * (0.6 + lum * 3.5);
    float bloom = Strength * bloomMask * (0.35 + 1.25 * Flaring) * (0.4 + brightRamp * 1.6);

    vec3 rgb = c.rgb + (c.rgb * lift) + vec3(bloom);
    // slight contrast push so dark areas don't wash out as much
    rgb = mix(rgb, rgb * rgb, 0.08 * Strength);
    fragColor = vec4(clamp(rgb, 0.0, 4.0), c.a);
}
