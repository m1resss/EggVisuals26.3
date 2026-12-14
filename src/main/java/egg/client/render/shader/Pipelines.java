package egg.client.render.shader;

import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.EggClient;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

public final class Pipelines {
    private Pipelines() {
    }

    private static RenderPipeline register(RenderPipeline pipeline) {
        return RenderPipelines.register(pipeline);
    }

    public static final RenderPipeline ARMOR_HURT = armorHurt("armor_hurt", DepthStencilState.DEFAULT);
    public static final RenderPipeline ARMOR_HURT_DECAL = armorHurt("armor_hurt_decal", new DepthStencilState(CompareOp.EQUAL, false));
    public static final RenderPipeline ARMOR_HURT_GLINT = register(
            RenderPipeline.builder(RenderPipelines.ENTITY_SNIPPET, RenderPipelines.GLINT_SNIPPET)
                    .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/armor_hurt_glint"))
                    .withShaderDefine("ALPHA_CUTOUT", 0.1f)
                    .withShaderDefine("PER_FACE_LIGHTING")
                    .withBindGroupLayout(BindGroupLayouts.SAMPLER1)
                    .withCull(false)
                    .withColorTargetState(ColorTargetState.DEFAULT)
                    .build());

    private static RenderPipeline armorHurt(String name, DepthStencilState depthState) {
        return register(RenderPipeline.builder(RenderPipelines.ENTITY_SNIPPET)
                .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/" + name))
                .withShaderDefine("ALPHA_CUTOUT", 0.1f)
                .withShaderDefine("PER_FACE_LIGHTING")
                .withBindGroupLayout(BindGroupLayouts.SAMPLER1)
                .withCull(false)
                .withColorTargetState(ColorTargetState.DEFAULT)
                .withDepthStencilState(depthState)
                .build());
    }

    public static final RenderPipeline LIGHTNING = register(
        RenderPipelineBuilder.builder(RenderPipelines.LINES_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/lightning"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/line"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/lightning"))
            .withBlend(new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE, BlendFactor.ONE, BlendFactor.ZERO))
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .build()
    );

    public static final RenderPipeline LIGHTNING_DEPTH = register(
        RenderPipelineBuilder.builder(RenderPipelines.LINES_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/lightning_depth"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/line"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/lightning"))
            .withBlend(new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE, BlendFactor.ONE, BlendFactor.ZERO))
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .build()
    );

    public static final RenderPipeline TRAJECTORY_LINE = register(
        RenderPipelineBuilder.builder(RenderPipelines.LINES_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/trajectory_line"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/line"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/line"))
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .build()
    );

    public static final RenderPipeline JUMP_CAUSTIC = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/jump_caustic"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withUniform("CausticUniforms", UniformType.UNIFORM_BUFFER)
            .withBlend(new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE, BlendFactor.ONE, BlendFactor.ZERO))
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline JUMP_PHASE = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/jump_phase"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_phase"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withUniform("CausticUniforms", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline JUMP_FROST = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/jump_frost"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_frost"))
            .withSampler("Sampler0")
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withUniform("CausticUniforms", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline PEARL_RIFT = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/pearl_rift"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/pearl_rift"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withUniform("CausticUniforms", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline TRAJECTORY_IMPACT = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/trajectory_impact"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/trajectory_impact"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withUniform("CausticUniforms", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline AURA_BLOOM = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/aura_bloom"))
            .withVertexShader("core/position_tex_color")
            .withFragmentShader("core/position_tex_color")
            .withSampler("Sampler0")
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE, BlendFactor.ONE, BlendFactor.ZERO))
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline AURA_BLOOM_DEPTH = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/aura_bloom_depth"))
            .withVertexShader("core/position_tex_color")
            .withFragmentShader("core/position_tex_color")
            .withSampler("Sampler0")
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE, BlendFactor.ONE, BlendFactor.ZERO))
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline TOTEM_SOUL = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/totem_soul"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/glow/composite"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/fullscreen/totem_soul"))
            .withSampler("Sampler0")
            .withUniform("EggFlame", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline TOTEM_SILHOUETTE = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/totem_silhouette"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/glow/composite"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/fullscreen/totem_silhouette"))
            .withSampler("Sampler0")
            .withUniform("EggFlame", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline TOTEM_VOXEL = register(
        RenderPipelineBuilder.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/totem_voxel"))
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(true)
            .withCull(true)
            .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline AURA_TEXTURE = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/aura_texture"))
            .withVertexShader("core/position_tex_color")
            .withFragmentShader("core/position_tex_color")
            .withSampler("Sampler0")
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline AURA_TEXTURE_DEPTH = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/aura_texture_depth"))
            .withVertexShader("core/position_tex_color")
            .withFragmentShader("core/position_tex_color")
            .withSampler("Sampler0")
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline TARGET_ARC = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/target_arc"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/target_arc"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/target_arc"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(new BlendFunction(BlendFactor.ONE, BlendFactor.ONE, BlendFactor.ZERO, BlendFactor.ONE))
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline TARGET_SWIFTS = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/target_swifts"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/target_swifts"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline TARGET_BRACKETS = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/target_brackets"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/target_brackets"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(true)
            .withCull(true)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline TARGET_BRACKETS_FLAT = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/target_brackets_flat"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/target_brackets"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline REACH_CIRCLE = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/reach_circle"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/reach_circle"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline BLOCK_OVERLAY_FACE = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/block_overlay_face"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/block_overlay_face"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline BLOCK_OVERLAY_FACE_DEPTH = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/block_overlay_face_depth"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/block_overlay_face"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline SHAHED_FIRE = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/shahed_fire"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/shahed_fire"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline TARGET_IRON_DUST = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/target_iron_dust"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/target_iron_dust"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline TARGET_STARS = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/target_stars"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/target_star"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline TARGET_CHAINS = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/target_chains"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/target_chain"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/target_chain"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(true)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline CHAIN_HALO = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/chain_halo"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/chain_halo"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE, BlendFactor.ZERO, BlendFactor.ONE))
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline HIT_SLASH = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/hit_slash"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/hit_slash"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE, BlendFactor.ONE, BlendFactor.ZERO))
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline HIT_GLASS = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/hit_glass"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/hit_glass"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline HIT_IMPACT = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/hit_impact"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/hit_impact"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE, BlendFactor.ONE, BlendFactor.ZERO))
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline COLOR_COPY = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/color_copy"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/fullscreen/pass"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/fullscreen/copy"))
            .withSampler("Sampler0")
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(CustomVertexFormats.POSITION_TEX_LINE_WIDTH, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline TARGET_FOCUS = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/target_focus"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/target_focus"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/target_focus"))
            .withSampler("Sampler0")
            .withSampler("Sampler1")
            .withSampler("Sampler2")
            .withSampler("Sampler3")
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline ICE_FRACTURE_MODEL = register(
        RenderPipelineBuilder.builder(RenderPipelines.ENTITY_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/ice_fracture_model"))
            .withShaderDefine("ALPHA_CUTOUT", 0.1f)
            .withShaderDefine("NO_OVERLAY")
            .withCull(false)
            .build()
    );

    public static final RenderPipeline ICE_FREEZE = killModel("ice_freeze", true);
    public static final RenderPipeline ASH_MODEL = killModel("ash_model", true);
    public static final RenderPipeline LOTUS_MODEL = killModel("lotus_model", true);
    public static final RenderPipeline PLAYER_ECHO = killModel("player_echo", false);
    public static final RenderPipeline FORTNITE_SCAN = killModel("fortnite_scan", true);

    private static RenderPipeline killModel(String name, boolean depthWrite) {
        return register(RenderPipelineBuilder.builder()
                .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/" + name))
                .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/ice_freeze"))
                .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/" + name))
                .withSampler("Sampler0")
                .withSampler("Sampler1")
                .withSampler("Sampler2")
                .withUniform("KillModelUniforms", UniformType.UNIFORM_BUFFER)
                .withBlend(BlendFunction.TRANSLUCENT)
                .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
                .withDepthWrite(depthWrite)
                .withCull(false)
                .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
                .build());
    }

    public static final RenderPipeline ASH_EFFECT = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/ash_effect"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/ash_effect"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withUniform("AshFireUniforms", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline ICE_CRYSTAL = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/ice_crystal"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/ice_crystal"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline BLOCK_PRISM = surface("block_prism", false);
    public static final RenderPipeline BLOCK_PRISM_DEPTH = surface("block_prism", true);
    public static final RenderPipeline BLOCK_NEWYEAR = surface("block_newyear", false);
    public static final RenderPipeline BLOCK_NEWYEAR_DEPTH = surface("block_newyear", true);
    public static final RenderPipeline BREAK_FRACTURE = surface("break_fracture", true);

    private static RenderPipeline surface(String name, boolean depth) {
        boolean fracture = name.equals("break_fracture");
        return register(RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/" + name + (depth ? "_depth" : "")))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, fracture ? "core/world/break_fracture" : "core/world/block_surface"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/" + name))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(depth ? CompareOp.GREATER_THAN_OR_EQUAL : CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(fracture ? DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL : DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build());
    }

    public static final RenderPipeline TRAIL_COMIC = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/trail_comic"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/trail_comic"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline TRAIL_WINTER = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/trail_winter"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/trail_winter"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline MAMA_BIRD = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/mama_bird"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/mama_bird"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withSampler("Sampler0")
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline ICE_RIME = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/ice_rime"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/ice_rime"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withSampler("Sampler0")
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline WORLD_LYRICS = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/world_lyrics"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/lyrics_paint"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withUniform("LyricPaint", UniformType.UNIFORM_BUFFER)
            .withSampler("Sampler0")
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline DISCHARGE_SHELL = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/discharge_shell"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/glow/composite"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/glow/discharge"))
            .withSampler("Sampler0")
            .withSampler("Sampler1")
            .withUniform("EggFlame", UniformType.UNIFORM_BUFFER)
            .withBlend(new BlendFunction(BlendFactor.ONE, BlendFactor.ONE_MINUS_SRC_ALPHA, BlendFactor.ONE, BlendFactor.ONE_MINUS_SRC_ALPHA))
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline GLOW_MASK = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/glow_mask"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/fullscreen/pass"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/glow/mask"))
            .withSampler("Sampler0")
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(CustomVertexFormats.POSITION_TEX_LINE_WIDTH, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline GLOW_BLUR = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/glow_blur"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/fullscreen/pass"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/glow/blur"))
            .withSampler("Sampler0")
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(CustomVertexFormats.POSITION_TEX_LINE_WIDTH, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline PARTICLE_FLUFF_COMPOSITE = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/fluff_composite"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/glow/composite"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/particle/fluff_composite"))
            .withSampler("Sampler0")
            .withBlend(new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE, BlendFactor.ONE, BlendFactor.ONE))
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline CLAMP_COPY = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/clamp_copy"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/fullscreen/pass"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/fullscreen/clamp_copy"))
            .withSampler("Sampler0")
            .withUniform("EggBlurRect", UniformType.UNIFORM_BUFFER)
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(CustomVertexFormats.POSITION_TEX_LINE_WIDTH, PrimitiveTopology.QUADS)
            .build()
    );
    public static final RenderPipeline WEATHER_SNOW = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/weather_snow"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/snow/vertex"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/snow/fragment"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withUniform("EggSnowData", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(true)
            .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline MOTION_BLUR = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/motion_blur"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/fullscreen/pass"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/fullscreen/motion_blur"))
            .withSampler("Sampler0")
            .withSampler("Sampler1")
            .withUniform("EggMotionBlur", UniformType.UNIFORM_BUFFER)
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(CustomVertexFormats.POSITION_TEX_LINE_WIDTH, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline MOTION_BLUR_ACCUM = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/motion_blur_accum"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/fullscreen/pass"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/fullscreen/motion_blur_accum"))
            .withSampler("Sampler0")
            .withSampler("Sampler1")
            .withUniform("EggAccumBlur", UniformType.UNIFORM_BUFFER)
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(CustomVertexFormats.POSITION_TEX_LINE_WIDTH, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline MENU_ASCII_FIELD = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/menu_ascii_field"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/menu/menu_bg"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/menu/menu_ascii_field"))
            .withUniform("MenuAsciiFieldData", UniformType.UNIFORM_BUFFER)
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline MENU_ASCII_AUX = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/menu_ascii_aux"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/menu/menu_bg"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/menu/menu_ascii_aux"))
            .withUniform("MenuAsciiAuxData", UniformType.UNIFORM_BUFFER)
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline MENU_ASCII_HALO = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/menu_ascii_halo"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/menu/menu_bg"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/menu/menu_ascii_halo"))
            .withSampler("Sampler0")
            .withSampler("Sampler1")
            .withSampler("Sampler2")
            .withUniform("MenuAsciiHaloData", UniformType.UNIFORM_BUFFER)
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline MENU_ASCII_BLUR = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/menu_ascii_blur"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/menu/menu_bg"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/menu/menu_ascii_blur"))
            .withSampler("Sampler0")
            .withUniform("MenuAsciiBlurData", UniformType.UNIFORM_BUFFER)
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline MENU_BG = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/menu_bg"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/menu/menu_bg"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/menu/menu_bg"))
            .withSampler("Sampler0")
            .withSampler("Sampler1")
            .withSampler("Sampler2")
            .withSampler("Sampler3")
            .withUniform("MenuBgData", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline MENU_SIDE_RAYS = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/menu_side_rays"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/menu/menu_bg"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/menu/menu_side_rays"))
            .withUniform("MenuSideRaysData", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline PS_WALLPAPER = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/ps_wallpaper"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/glow/composite"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/menu/ps_wallpaper"))
            .withUniform("PsWallpaperUniforms", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline MENU_LIGHT_RAYS = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/menu_light_rays"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/menu/menu_bg"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/menu/menu_light_rays"))
            .withUniform("MenuLightRaysData", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline MENU_GLYPHS = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/menu_glyphs"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/menu/menu_glyphs"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/menu/menu_glyphs"))
            .withSampler("Sampler0")
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline HAND_FROST = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/hand_frost"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/ice_freeze"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/hand_frost"))
            .withSampler("Sampler0")
            .withSampler("Sampler1")
            .withSampler("Sampler2")
            .withUniform("HandFrostUniforms", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline HAND_VAPOR_MASK = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/hand_vapor_mask"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/glow/composite"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/hand_vapor_mask"))
            .withSampler("Sampler0")
            .withSampler("Sampler1")
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline HAND_VAPOR_BLUR = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/hand_vapor_blur"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/glow/composite"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/hand_vapor_blur"))
            .withSampler("Sampler0")
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline HAND_VAPOR = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/hand_vapor"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/glow/composite"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/hand_vapor"))
            .withSampler("Sampler0")
            .withSampler("Sampler1")
            .withUniform("HandVaporUniforms", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline SCREEN_DROPLETS = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/screen_droplets"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/glow/composite"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/screen_droplets"))
            .withSampler("Sampler0")
            .withUniform("ScreenDropletsUniforms", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline WORLD_ECHO = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/world_echo"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/ice_freeze"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/world_echo"))
            .withSampler("Sampler0")
            .withUniform("EchoParams", UniformType.UNIFORM_BUFFER)
            .withBlend(new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE, BlendFactor.ZERO, BlendFactor.ONE))
            .withDepthTestFunction(CompareOp.ALWAYS_PASS)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline TRAIL_AURORA = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/trail_aurora"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/trail_aurora"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withUniform("CausticUniforms", UniformType.UNIFORM_BUFFER)
            .withBlend(new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE, BlendFactor.ONE, BlendFactor.ZERO))
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );

    public static final RenderPipeline LOOT_PILLAR = register(
        RenderPipelineBuilder.builder()
            .withLocation(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "pipeline/loot_pillar"))
            .withVertexShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(EggClient.MOD_ID, "core/world/loot_pillar"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withUniform("CausticUniforms", UniformType.UNIFORM_BUFFER)
            .withBlend(new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE, BlendFactor.ONE, BlendFactor.ZERO))
            .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build()
    );
}
