#version 150

// Corrompido sem o cristal: o centro da tela fica normal e as bordas vão embaçando, perdendo cor e puxando para o roxo
// da corrupção. Inner e Outer são distâncias do centro (1 = meio das bordas, 1.41 = cantos): até Inner nada muda, a
// partir de Outer o efeito é total. Blur é o raio do embaçado em pixels (nas bordas).

uniform sampler2D DiffuseSampler;

in vec2 texCoord;
in vec2 oneTexel;

uniform float Inner;
uniform float Outer;
uniform float Blur;
uniform float Saturation;
uniform vec3 Tint;
uniform float TintStrength;

out vec4 fragColor;

void main() {
    vec3 base = texture(DiffuseSampler, texCoord).rgb;
    float edge = smoothstep(Inner, Outer, length((texCoord - 0.5) * 2.0));

    vec2 r = oneTexel * Blur * edge;
    vec3 sum = base;
    sum += texture(DiffuseSampler, texCoord + vec2(r.x, 0.0)).rgb;
    sum += texture(DiffuseSampler, texCoord - vec2(r.x, 0.0)).rgb;
    sum += texture(DiffuseSampler, texCoord + vec2(0.0, r.y)).rgb;
    sum += texture(DiffuseSampler, texCoord - vec2(0.0, r.y)).rgb;
    sum += texture(DiffuseSampler, texCoord + r * 0.7).rgb;
    sum += texture(DiffuseSampler, texCoord - r * 0.7).rgb;
    sum += texture(DiffuseSampler, texCoord + vec2(r.x, -r.y) * 0.7).rgb;
    sum += texture(DiffuseSampler, texCoord + vec2(-r.x, r.y) * 0.7).rgb;
    vec3 blurred = sum / 9.0;

    float luma = dot(blurred, vec3(0.3, 0.59, 0.11));
    vec3 faded = mix(vec3(luma), blurred, Saturation);
    vec3 tinted = mix(faded, faded * Tint, TintStrength);

    fragColor = vec4(mix(base, tinted, edge), 1.0);
}
