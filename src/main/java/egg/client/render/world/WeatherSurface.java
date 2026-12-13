package egg.client.render.world;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

final class WeatherSurface {
    private static final int SIZE = 97;
    private final short[] heights = new short[SIZE * SIZE];
    private final byte[] flags = new byte[SIZE * SIZE];
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private ClientLevel world;
    private int originX;
    private int originZ;
    private long nextUpdate;

    void update(ClientLevel world, Vec3 center) {
        int x = Mth.floor(center.x);
        int z = Mth.floor(center.z);
        int half = SIZE / 2;
        long now = System.nanoTime();
        if (this.world == world && now < nextUpdate
                && Math.abs(x - originX - half) <= 6 && Math.abs(z - originZ - half) <= 6) return;

        this.world = world;
        originX = x - half;
        originZ = z - half;
        nextUpdate = now + 450_000_000L;
        for (int dz = 0; dz < SIZE; dz++) {
            for (int dx = 0; dx < SIZE; dx++) {
                int worldX = originX + dx;
                int worldZ = originZ + dz;
                int index = dz * SIZE + dx;
                if (!world.getChunkSource().hasChunk(worldX >> 4, worldZ >> 4)) {
                    heights[index] = Short.MIN_VALUE;
                    flags[index] = 0;
                    continue;
                }
                int top = world.getHeight(Heightmap.Types.MOTION_BLOCKING, worldX, worldZ);
                heights[index] = (short) top;
                BlockState state = world.getBlockState(pos.set(worldX, top - 1, worldZ));
                boolean solid = state.isFaceSturdy(world, pos, Direction.UP)
                        && state.getFluidState().isEmpty();
                flags[index] = (byte) (solid ? 1 : 0);
            }
        }
    }

    int height(int x, int z) {
        int index = index(x, z);
        return index < 0 ? Short.MIN_VALUE : heights[index];
    }

    boolean solid(int x, int z) {
        int index = index(x, z);
        return index >= 0 && (flags[index] & 1) != 0;
    }

    boolean supportsSnow(double x, double z, int top) {
        int cellX = Mth.floor(x);
        int cellZ = Mth.floor(z);
        return height(cellX, cellZ) == top && solid(cellX, cellZ);
    }

    private int index(int x, int z) {
        x -= originX;
        z -= originZ;
        return x < 0 || z < 0 || x >= SIZE || z >= SIZE ? -1 : z * SIZE + x;
    }

}
