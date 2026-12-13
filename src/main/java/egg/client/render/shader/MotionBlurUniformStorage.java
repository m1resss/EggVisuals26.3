package egg.client.render.shader;

import com.mojang.renderpearl.api.buffers.GpuBuffer;

import net.minecraft.client.renderer.DynamicGpuDataStorageMapped;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import net.minecraft.client.renderer.DynamicGpuDataStorage;

public final class MotionBlurUniformStorage {
    private static final int CAPACITY = 16;
    private static DynamicGpuDataStorage<MotionBlurUniforms> storage;

    private MotionBlurUniformStorage() {
    }

    public static void init() {
        if (storage == null) {
            storage = new DynamicGpuDataStorageMapped<>("EggMotionBlur", 304, GpuBuffer.USAGE_UNIFORM, 16);
        }
    }

    public static GpuBufferSlice write(MotionBlurUniforms motionBlurUniforms) {
        if (storage == null) {
            init();
        }
        return storage.writeData(motionBlurUniforms);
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
