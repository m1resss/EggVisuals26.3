package egg.client.render.shader;

import java.nio.ByteBuffer;
import net.minecraft.client.renderer.DynamicGpuDataStorage.DynamicGpuData;

public record AccumBlurUniforms(float factor) implements DynamicGpuData {
    public static final int BLOCK_SIZE = 16;

    @Override
    public void write(ByteBuffer byteBuffer) {
        byteBuffer.putFloat(this.factor);
        byteBuffer.putFloat(0.0F);
        byteBuffer.putFloat(0.0F);
        byteBuffer.putFloat(0.0F);
    }
}
