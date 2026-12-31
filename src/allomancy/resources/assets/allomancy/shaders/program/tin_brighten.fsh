#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 InSize;
uniform float Gain;
uniform float Glare;
uniform float Floor;

in vec2 texCoord;
out vec4 fragColor;

const vec3 LUMA = vec3(0.299, 0.587, 0.114);
const float TONE = 3.0;
const float DAZZLE = 6.0;

void main() {
    vec3 color = texture(DiffuseSampler, texCoord).rgb;
    vec3 lit = color;

    if (Glare > 0.0) {
        vec2 step = (1.0 + 7.0 * Glare) / InSize;
        vec2 diag = step * 0.7071;
        vec3 bleed = texture(DiffuseSampler, texCoord + vec2(step.x, 0.0)).rgb
                + texture(DiffuseSampler, texCoord - vec2(step.x, 0.0)).rgb
                + texture(DiffuseSampler, texCoord + vec2(0.0, step.y)).rgb
                + texture(DiffuseSampler, texCoord - vec2(0.0, step.y)).rgb
                + texture(DiffuseSampler, texCoord + diag).rgb
                + texture(DiffuseSampler, texCoord - diag).rgb
                + texture(DiffuseSampler, texCoord + vec2(diag.x, -diag.y)).rgb
                + texture(DiffuseSampler, texCoord + vec2(-diag.x, diag.y)).rgb;
        lit = mix(lit, max(lit, bleed * 0.125), Glare);
    }

    float luma = dot(lit, LUMA);
    float t = clamp((luma - Floor) / max(1.0 - Floor, 1e-4), 0.0, 1.0);

    float open = TONE * Gain + DAZZLE * Glare;
    float toned = Floor + (1.0 - Floor) * pow(t, 1.0 / (1.0 + open));
    lit *= (luma > Floor) ? max(1.0, toned / max(luma, 1e-4)) : 1.0;

    float gain = Gain * t;
    lit = mix(vec3(dot(lit, LUMA)), lit, 1.0 / (1.0 + 0.45 * gain + 0.9 * Glare));
    lit = mix(lit, vec3(1.0), 0.85 * Glare / (1.0 + 0.55 * Glare));

    fragColor = vec4(lit, 1.0);
}
