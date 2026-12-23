#version 330 core

in vec2 v_TexCoord;
in float v_AlphaCutoff;

uniform sampler2D u_BlockTex;
uniform int u_AlphaTest;

void main() {
    if (u_AlphaTest != 0) {
        float alpha = texture(u_BlockTex, v_TexCoord).a;
        if (alpha < max(v_AlphaCutoff, 0.1)) {
            discard;
        }
    }
}
