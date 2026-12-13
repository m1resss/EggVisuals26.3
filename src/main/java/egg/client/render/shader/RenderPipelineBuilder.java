package egg.client.render.shader;

import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.Map;

public final class RenderPipelineBuilder {
    public static final RenderPipeline.Snippet MATRICES_PROJECTION = RenderPipeline.builder()
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
                    .withUniform("Projection", UniformType.UNIFORM_BUFFER)
                    .build())
            .buildSnippet();

    private final RenderPipeline.Builder builder;
    private final Map<String, UniformType> inheritedUniforms = new LinkedHashMap<>();
    private final Map<String, UniformType> uniforms = new LinkedHashMap<>();
    private DepthStencilState inheritedDepth;
    private CompareOp depthTest;
    private Boolean depthWrite;
    private boolean hasColorTarget;

    private RenderPipelineBuilder(RenderPipeline.Snippet... snippets) {
        builder = RenderPipeline.builder(snippets);
        for (RenderPipeline.Snippet snippet : snippets) {
            hasColorTarget |= snippet != MATRICES_PROJECTION && java.util.Arrays.stream(snippet.colorTargetStates()).anyMatch(java.util.Objects::nonNull);
            snippet.depthStencilState().ifPresent(state -> inheritedDepth = state);
            snippet.bindGroupLayouts().ifPresent(layouts -> layouts.forEach(layout ->
                    layout.uniforms().forEach(uniform -> inheritedUniforms.put(uniform.name(), uniform.type()))));
        }
    }

    public static RenderPipelineBuilder builder(RenderPipeline.Snippet... snippets) {
        return new RenderPipelineBuilder(snippets);
    }

    public RenderPipelineBuilder withLocation(Identifier id) {
        builder.withLocation(id);
        return this;
    }

    public RenderPipelineBuilder withLocation(String id) {
        builder.withLocation(id);
        return this;
    }

    public RenderPipelineBuilder withVertexShader(Identifier shader) {
        builder.withVertexShader(shader);
        return this;
    }

    public RenderPipelineBuilder withVertexShader(String shader) {
        builder.withVertexShader(shader);
        return this;
    }

    public RenderPipelineBuilder withFragmentShader(Identifier shader) {
        builder.withFragmentShader(shader);
        return this;
    }

    public RenderPipelineBuilder withFragmentShader(String shader) {
        builder.withFragmentShader(shader);
        return this;
    }

    public RenderPipelineBuilder withUniform(String name, UniformType type) {
        if (inheritedUniforms.get(name) != type) {
            uniforms.put(name, type);
        }
        return this;
    }

    public RenderPipelineBuilder withSampler(String name) {
        return withUniform(name, UniformType.COMBINED_IMAGE_SAMPLER);
    }

    public RenderPipelineBuilder withDepthTestFunction(CompareOp compare) {
        depthTest = compare;
        return this;
    }

    public RenderPipelineBuilder withDepthWrite(boolean write) {
        depthWrite = write;
        return this;
    }

    public RenderPipelineBuilder withBlend(BlendFunction blend) {
        builder.withColorTargetState(new ColorTargetState(blend));
        hasColorTarget = true;
        return this;
    }

    public RenderPipelineBuilder withCull(boolean cull) {
        builder.withCull(cull);
        return this;
    }

    public RenderPipelineBuilder withVertexFormat(VertexFormat format, PrimitiveTopology mode) {
        builder.withVertexBinding(0, format).withPrimitiveTopology(mode);
        return this;
    }

    public RenderPipelineBuilder withShaderDefine(String flag) {
        builder.withShaderDefine(flag);
        return this;
    }

    public RenderPipelineBuilder withShaderDefine(String flag, float value) {
        builder.withShaderDefine(flag, value);
        return this;
    }

    public RenderPipeline build() {
        if (!hasColorTarget) builder.withColorTargetState(ColorTargetState.DEFAULT);
        if (!uniforms.isEmpty()) {
            var layout = BindGroupLayout.builder();
            uniforms.forEach(layout::withUniform);
            builder.withBindGroupLayout(layout.build());
        }
        if (depthTest != null || depthWrite != null) {
            DepthStencilState inherited = inheritedDepth == null ? DepthStencilState.DEFAULT : inheritedDepth;
            CompareOp compare = depthTest == null ? inherited.depthTest() : depthTest;
            boolean write = depthWrite == null ? inherited.writeDepth() : depthWrite;
            builder.withDepthStencilState(new DepthStencilState(compare, write,
                    inherited.depthBiasScaleFactor(), inherited.depthBiasConstant()));
        }
        return builder.build();
    }
}
