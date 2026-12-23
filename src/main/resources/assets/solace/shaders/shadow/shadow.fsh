#version 330 core

#ifndef MAX_TEXTURE_LOD_BIAS
#define MAX_TEXTURE_LOD_BIAS 4
#endif

#import <sodium:include/chunk_material.glsl>

in vec2 v_TexCoord;
in float v_VertexAlpha;
flat in uint v_Material;

uniform sampler2D u_BlockTex;

void main() {
    float lodBias = _material_use_mips(v_Material) ? 0.0 : float(-MAX_TEXTURE_LOD_BIAS);
    float alpha = texture(u_BlockTex, v_TexCoord, lodBias).a * v_VertexAlpha;
    if (alpha < _material_alpha_cutoff(v_Material)) {
        discard;
    }
}
