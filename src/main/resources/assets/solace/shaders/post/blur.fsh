#version 330 core

in vec2 v_Uv;

uniform sampler2D u_ColorTex;
uniform vec2 u_TexelDir;

out vec4 fragColor;

void main() {
    vec3 sum = texture(u_ColorTex, v_Uv).rgb * 0.227027;
    sum += texture(u_ColorTex, v_Uv + u_TexelDir * 1.384615).rgb * 0.316216;
    sum += texture(u_ColorTex, v_Uv - u_TexelDir * 1.384615).rgb * 0.316216;
    sum += texture(u_ColorTex, v_Uv + u_TexelDir * 3.230769).rgb * 0.070270;
    sum += texture(u_ColorTex, v_Uv - u_TexelDir * 3.230769).rgb * 0.070270;
    fragColor = vec4(sum, 1.0);
}
