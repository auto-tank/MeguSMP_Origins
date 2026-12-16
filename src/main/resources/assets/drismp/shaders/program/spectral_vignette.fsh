#version 150

// Forma espectral do Fragmentado: o centro da tela fica normal e as bordas vão desbotando (menos cor, menos contraste,
// puxadas para um cinza claro). Inner e Outer são distâncias do centro (1 = meio das bordas, 1.41 = cantos): até
// Inner nada muda, a partir de Outer o desbotado é total.

uniform sampler2D DiffuseSampler;

in vec2 texCoord;

uniform vec3 Gray;
uniform float Inner;
uniform float Outer;
uniform float Saturation;
uniform vec3 ColorScale;
uniform vec3 Offset;

out vec4 fragColor;

void main() {
    vec3 color = texture(DiffuseSampler, texCoord).rgb;

    vec3 faded = color * ColorScale + Offset;
    float luma = dot(faded, Gray);
    faded = (faded - luma) * Saturation + luma;

    float edge = smoothstep(Inner, Outer, length((texCoord - 0.5) * 2.0));
    fragColor = vec4(mix(color, faded, edge), 1.0);
}
