package nova.visuals;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.client.multiplayer.ClientLevel;

/** Acoustic properties of Minecraft blocks packed into a single int to avoid allocations during ray traversal. */
final class RtxMaterials {
    // Bit layout: absorption[0..7], occlusion[8..15], scattering[16..23], flags[24..31].
    static final int AIR = 0;
    static final int FLAG_SOLID = 1 << 24;
    static final int FLAG_FLUID = 1 << 25;
    static final int FLAG_WATER = 1 << 26;
    static final int FLAG_LAVA = 1 << 27;

    static final int UNIFORM_SOLID = pack(0.20f, 0.88f, 0.35f, FLAG_SOLID);
    private static final int WATER_MAT = pack(0.35f, 0.42f, 0.25f, FLAG_FLUID | FLAG_WATER);
    private static final int LAVA_MAT = pack(0.65f, 0.90f, 0.40f, FLAG_FLUID | FLAG_LAVA);

    private static final int STONE = pack(0.09f, 0.96f, 0.28f, FLAG_SOLID);
    private static final int DEEPSLATE = pack(0.08f, 1.00f, 0.30f, FLAG_SOLID);
    private static final int METAL = pack(0.06f, 0.98f, 0.16f, FLAG_SOLID);
    private static final int GLASS = pack(0.10f, 0.38f, 0.08f, FLAG_SOLID);
    private static final int ICE = pack(0.07f, 0.58f, 0.10f, FLAG_SOLID);
    private static final int WOOD = pack(0.26f, 0.56f, 0.34f, FLAG_SOLID);
    private static final int WOOL = pack(0.86f, 1.00f, 0.90f, FLAG_SOLID);
    private static final int LEAVES = pack(0.60f, 0.24f, 0.85f, FLAG_SOLID);
    private static final int SNOW = pack(0.74f, 0.50f, 0.82f, FLAG_SOLID);
    private static final int DIRT = pack(0.45f, 0.78f, 0.58f, FLAG_SOLID);
    private static final int SAND = pack(0.54f, 0.74f, 0.65f, FLAG_SOLID);
    private static final int GRAVEL = pack(0.42f, 0.72f, 0.62f, FLAG_SOLID);
    private static final int SPONGE = pack(0.90f, 1.00f, 0.92f, FLAG_SOLID);
    private static final int SCULK = pack(0.60f, 0.76f, 0.74f, FLAG_SOLID);
    private static final int AMETHYST = pack(0.05f, 0.84f, 0.14f, FLAG_SOLID);
    private static final int SLIME = pack(0.68f, 0.58f, 0.45f, FLAG_SOLID);
    private static final int PARTIAL_WOOD = pack(0.26f, 0.32f, 0.36f, FLAG_SOLID);
    private static final int PARTIAL_STONE = pack(0.12f, 0.52f, 0.30f, FLAG_SOLID);
    private static final int DEFAULT_SOLID = pack(0.28f, 0.82f, 0.38f, FLAG_SOLID);

    private RtxMaterials() {}

    static int pack(float absorption, float occlusion, float scattering, int flags) {
        int a = Math.round(Math.clamp(absorption, 0f, 1f) * 255f);
        int o = Math.round(Math.clamp(occlusion, 0f, 1f) * 255f);
        int s = Math.round(Math.clamp(scattering, 0f, 1f) * 255f);
        return a | (o << 8) | (s << 16) | flags;
    }

    static float absorption(int mat) { return (mat & 255) * (1f / 255f); }
    static float occlusion(int mat) { return ((mat >>> 8) & 255) * (1f / 255f); }
    static float scattering(int mat) { return ((mat >>> 16) & 255) * (1f / 255f); }
    static boolean solid(int mat) { return (mat & FLAG_SOLID) != 0; }
    static boolean fluid(int mat) { return (mat & FLAG_FLUID) != 0; }
    static boolean water(int mat) { return (mat & FLAG_WATER) != 0; }
    static boolean lava(int mat) { return (mat & FLAG_LAVA) != 0; }

    /** Thread-tolerant chunk lookup without generating chunks. Returns AIR for unloaded/out-of-range cells. */
    static int sample(ClientLevel level, BlockPos.MutableBlockPos pos, int x, int y, int z, boolean useMaterials,
                      ChunkCache cache) {
        if (y < level.getMinY() || y >= level.getMaxY()) return AIR;
        LevelChunk chunk = cache.get(level, x >> 4, z >> 4);
        if (chunk == null) return AIR;
        pos.set(x, y, z);
        BlockState state = chunk.getBlockState(pos);
        if (state.isAir()) return AIR;
        // Light transmission does not distinguish an open passage from a closed door.
        if (state.is(BlockTags.DOORS) || state.is(BlockTags.TRAPDOORS)) {
            if (state.hasProperty(BlockStateProperties.OPEN) && state.getValue(BlockStateProperties.OPEN)) return AIR;
            if (!useMaterials) return PARTIAL_STONE;
            return state.is(BlockTags.WOODEN_DOORS) || state.is(BlockTags.WOODEN_TRAPDOORS) ? WOOD : PARTIAL_STONE;
        }
        var fluid = state.getFluidState();
        if (!fluid.isEmpty()) {
            if (fluid.is(FluidTags.WATER)) return WATER_MAT;
            if (fluid.is(FluidTags.LAVA)) return LAVA_MAT;
        }
        boolean full = state.isSolidRender();
        if (!full) {
            int damp = state.getLightDampening();
            // Open doors, grass, flowers, torches, signs and rails transmit sound freely.
            if (damp == 0 && state.getSoundType() != SoundType.GLASS && !state.is(BlockTags.ICE)) {
                return AIR;
            }
            if (!useMaterials) return pack(0.25f, 0.36f, 0.35f, FLAG_SOLID);
            if (state.is(BlockTags.ICE)) return ICE;
            if (state.is(BlockTags.LEAVES)) return LEAVES;
            SoundType st = state.getSoundType();
            if (st == SoundType.GLASS || st == SoundType.AMETHYST) return GLASS;
            if (st == SoundType.WOOD || st == SoundType.BAMBOO_WOOD || st == SoundType.CHERRY_WOOD || st == SoundType.NETHER_WOOD) return PARTIAL_WOOD;
            if (st == SoundType.WOOL || st == SoundType.MOSS_CARPET) return pack(0.80f, 0.36f, 0.85f, FLAG_SOLID);
            if (st == SoundType.AZALEA_LEAVES || st == SoundType.CHERRY_LEAVES || st == SoundType.POPLAR_LEAVES) return LEAVES;
            if (st == SoundType.SNOW || st == SoundType.POWDER_SNOW) return pack(0.72f, 0.28f, 0.78f, FLAG_SOLID);
            if (st == SoundType.METAL || st == SoundType.COPPER || st == SoundType.IRON || st == SoundType.ANVIL) return pack(0.08f, 0.42f, 0.16f, FLAG_SOLID);
            return damp >= 8 ? PARTIAL_STONE : AIR;
        }
        if (!useMaterials) return UNIFORM_SOLID;
        if (state.is(BlockTags.ICE)) return ICE;
        if (state.is(BlockTags.LEAVES)) return LEAVES;
        return classifySolid(state.getSoundType());
    }

    private static int classifySolid(SoundType st) {
        if (st == SoundType.STONE || st == SoundType.BASALT || st == SoundType.TUFF || st == SoundType.TUFF_BRICKS
                || st == SoundType.POLISHED_TUFF || st == SoundType.CALCITE || st == SoundType.DRIPSTONE_BLOCK
                || st == SoundType.NETHER_BRICKS || st == SoundType.NETHERRACK || st == SoundType.NETHER_ORE
                || st == SoundType.GILDED_BLACKSTONE || st == SoundType.MUD_BRICKS || st == SoundType.RESIN_BRICKS
                || st == SoundType.CINNABAR || st == SoundType.SULFUR) return STONE;
        if (st == SoundType.DEEPSLATE || st == SoundType.DEEPSLATE_BRICKS || st == SoundType.DEEPSLATE_TILES
                || st == SoundType.POLISHED_DEEPSLATE || st == SoundType.ANCIENT_DEBRIS
                || st == SoundType.LODESTONE || st == SoundType.HEAVY_CORE) return DEEPSLATE;
        if (st == SoundType.METAL || st == SoundType.IRON || st == SoundType.COPPER || st == SoundType.COPPER_BULB
                || st == SoundType.NETHERITE_BLOCK || st == SoundType.ANVIL || st == SoundType.CHAIN
                || st == SoundType.SPAWNER || st == SoundType.TRIAL_SPAWNER || st == SoundType.VAULT
                || st == SoundType.COPPER_GOLEM_STATUE) return METAL;
        if (st == SoundType.GLASS || st == SoundType.FROGLIGHT) return GLASS;
        if (st == SoundType.AMETHYST || st == SoundType.AMETHYST_CLUSTER) return AMETHYST;
        if (st == SoundType.WOOL || st == SoundType.STRAW_BED) return WOOL;
        if (st == SoundType.SPONGE || st == SoundType.WET_SPONGE || st == SoundType.COBWEB) return SPONGE;
        if (st == SoundType.WOOD || st == SoundType.BAMBOO_WOOD || st == SoundType.CHERRY_WOOD
                || st == SoundType.NETHER_WOOD || st == SoundType.CHISELED_BOOKSHELF || st == SoundType.SHELF
                || st == SoundType.CREAKING_HEART || st == SoundType.STEM) return WOOD;
        if (st == SoundType.AZALEA_LEAVES || st == SoundType.CHERRY_LEAVES
                || st == SoundType.POPLAR_LEAVES || st == SoundType.WART_BLOCK) return LEAVES;
        if (st == SoundType.SNOW || st == SoundType.POWDER_SNOW) return SNOW;
        if (st == SoundType.GRASS || st == SoundType.WET_GRASS || st == SoundType.MOSS || st == SoundType.NYLIUM
                || st == SoundType.ROOTED_DIRT || st == SoundType.MUD || st == SoundType.PACKED_MUD
                || st == SoundType.SOUL_SOIL || st == SoundType.SHELF_MUSHROOM) return DIRT;
        if (st == SoundType.SAND || st == SoundType.SUSPICIOUS_SAND || st == SoundType.SOUL_SAND) return SAND;
        if (st == SoundType.GRAVEL || st == SoundType.SUSPICIOUS_GRAVEL) return GRAVEL;
        if (st == SoundType.SCULK || st == SoundType.SCULK_CATALYST || st == SoundType.SCULK_SENSOR
                || st == SoundType.SCULK_SHRIEKER) return SCULK;
        if (st == SoundType.SLIME_BLOCK || st == SoundType.HONEY_BLOCK || st == SoundType.RESIN) return SLIME;
        return DEFAULT_SOLID;
    }

    /** Small direct-mapped chunk cache held only for the duration of a single ray-tracing pass. */
    static final class ChunkCache {
        private static final int SIZE = 32, MASK = SIZE - 1;
        private final int[] cx = new int[SIZE];
        private final int[] cz = new int[SIZE];
        private final LevelChunk[] chunks = new LevelChunk[SIZE];
        private final boolean[] present = new boolean[SIZE];

        void reset() {
            for (int i = 0; i < SIZE; i++) {
                chunks[i] = null;
                present[i] = false;
            }
        }

        LevelChunk get(ClientLevel level, int x, int z) {
            int slot = (x * 73856093 ^ z * 19349663) & MASK;
            if (present[slot] && cx[slot] == x && cz[slot] == z) return chunks[slot];
            LevelChunk chunk = level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
            cx[slot] = x;
            cz[slot] = z;
            chunks[slot] = chunk;
            present[slot] = true;
            return chunk;
        }
    }
}
