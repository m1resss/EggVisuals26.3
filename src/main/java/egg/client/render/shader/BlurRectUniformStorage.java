package egg.client.render.shader;

import com.mojang.renderpearl.api.buffers.GpuBuffer;

import net.minecraft.client.renderer.DynamicGpuDataStorageMapped;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import net.minecraft.client.renderer.DynamicGpuDataStorage;

public final class BlurRectUniformStorage {
    private static final int CAPACITY = 16;
    private static DynamicGpuDataStorage<BlurRectUniforms> storage;

    private BlurRectUniformStorage() {
    }

    public static void init() {
        if (storage == null) {
            String string = "EggBlurRect";
            storage = new DynamicGpuDataStorageMapped<>(string, 32, GpuBuffer.USAGE_UNIFORM, 16);
        }
    }

    public static GpuBufferSlice write(BlurRectUniforms blurRectUniforms) {
        if (storage == null) {
            init();
        }

        return storage.writeData(blurRectUniforms);
    }

    public static void clear() {
        if (storage != null) {
            storage.endFrame();
        }
    }

    public static void close() {
        if (storage != null) {
            storage.close();
            storage = null;
        }
    }
}
