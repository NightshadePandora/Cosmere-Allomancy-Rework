#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 InSize;
uniform float Gain;
uniform float Glare;
uniform float Floor;

in vec2 texCoord;
out vec4 fragColor;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);

void main() {
    vec3 color = texture(DiffuseSampler, texCoord).rgb;
    float luma = dot(color, LUMA);
    vec3 lit = color;

    float bright = smoothstep(0.10, 1.0, luma);
    float hi = smoothstep(0.45, 1.0, luma);
    // Don't blow out sky/near-white pixels
    float skyMask = 1.0 - smoothstep(0.82, 0.98, luma);

    // Neighbor bloom on bright areas
    if (Glare > 0.001) {
        vec2 step = (1.0 + 6.0 * Glare) / InSize;
        vec3 b = texture(DiffuseSampler, texCoord + vec2(step.x, 0.0)).rgb
               + texture(DiffuseSampler, texCoord - vec2(step.x, 0.0)).rgb
               + texture(DiffuseSampler, texCoord + vec2(0.0, step.y)).rgb
               + texture(DiffuseSampler, texCoord - vec2(0.0, step.y)).rgb;
        vec3 blur = b * 0.25;
        float bloomAmt = (0.2 + 0.8 * hi) * Glare * skyMask;
        lit += blur * bloomAmt;
    }

    // Brighten bright pixels only (no dark lift)
    float lift = Gain * (0.15 + 1.35 * bright) * skyMask;
    lit += color * bright * lift;
    // Extra shine on highlights
    lit += vec3(hi * Gain * (0.10 + 0.40 * Glare) * skyMask);

    fragColor = vec4(clamp(lit, 0.0, 2.5), 1.0);
}
