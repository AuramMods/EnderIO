package com.enderio.enderio.client.content.machines;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraftforge.client.model.IQuadTransformer;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;
import net.minecraftforge.client.model.geometry.StandaloneGeometryBakingContext;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static net.minecraft.core.Direction.*;
import static org.junit.jupiter.api.Assertions.*;

class CapacitorBankSurfaceModelTests {
    private static final BlockPos POS = new BlockPos(15, 80, 15);
    private static Field bootstrapFlag;
    private static boolean previousBootstrapFlag;
    private final Map<ResourceLocation, TextureAtlasSprite> sprites = new HashMap<>();

    @BeforeAll
    static void enableVanillaRegistriesForBake() throws ReflectiveOperationException {
        // FaceBakery initializes ForgeHooksClient. Its chat types require vanilla registry keys,
        // while the complete Forge bootstrap requires a transformed launch environment.
        SharedConstants.tryDetectVersion();
        bootstrapFlag = Bootstrap.class.getDeclaredField("isBootstrapped");
        bootstrapFlag.setAccessible(true);
        previousBootstrapFlag = bootstrapFlag.getBoolean(null);
        bootstrapFlag.setBoolean(null, true);
        Class.forName(BuiltInRegistries.class.getName());
    }

    @AfterAll
    static void restoreBootstrapFlag() throws IllegalAccessException {
        bootstrapFlag.setBoolean(null, previousBootstrapFlag);
    }

    @AfterEach
    void closeSprites() {
        sprites.values().forEach(sprite -> sprite.contents().close());
    }

    @Test
    void seamsAndCornersFollowEachFacesTextureOrientation() {
        var model = bake(BlockModelRotation.X0_Y0);
        assertFace(model, DOWN, EAST, NORTH);
        assertFace(model, UP, EAST, SOUTH);
        assertFace(model, NORTH, WEST, DOWN);
        assertFace(model, SOUTH, EAST, DOWN);
        assertFace(model, WEST, SOUTH, DOWN);
        assertFace(model, EAST, NORTH, DOWN);
    }

    @Test
    void rotatedModelConnectsAlongItsRotatedTextureAxes() {
        var rotation = BlockModelRotation.X0_Y90;
        var matrix = rotation.getRotation().getMatrix();
        assertFace(bake(rotation), Direction.rotate(matrix, SOUTH), Direction.rotate(matrix, EAST), DOWN);
    }

    @Test
    void modelDataRefreshKeepsBordersForDifferentTiersAndCoveredFaces() {
        var model = bake(BlockModelRotation.X0_Y0);
        var bank = new Block(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK)) {
            @Override
            public boolean supportsExternalFaceHiding(BlockState state) {
                // The unit harness has no FML launch environment.
                return false;
            }
        }.defaultBlockState();
        var differentTier = Blocks.GOLD_BLOCK.defaultBlockState();
        var east = POS.east();
        var level = new TestLevel(new HashMap<>(Map.of(POS, bank, east, bank)));
        var overlayProperty = new ModelProperty<String>();
        var baseData = ModelData.builder().with(overlayProperty, "push_pull").build();
        var random = RandomSource.create(42);

        var connected = model.getModelData(level, POS, bank, baseData);
        assertEquals("push_pull", connected.get(overlayProperty));
        assertEquals(List.of("all", "horizontal", "all", "horizontal"),
            textures(model.getQuads(bank, SOUTH, random, connected, null)));

        level.states().put(east, differentTier);
        var mixed = model.getModelData(level, POS, bank, connected);
        assertEquals(List.of("all"), textures(model.getQuads(bank, SOUTH, random, mixed, null)));

        level.states().put(east, bank);
        level.states().put(east.south(), Blocks.STONE.defaultBlockState());
        var covered = model.getModelData(level, POS, bank, baseData);
        assertEquals(List.of("all"), textures(model.getQuads(bank, SOUTH, random, covered, null)));
    }

    private static void assertFace(CapacitorBankSurfaceModel model, Direction face, Direction right, Direction down) {
        BlockPos east = POS.relative(right);
        BlockPos west = POS.relative(right.getOpposite());
        BlockPos north = POS.relative(down.getOpposite());
        BlockPos south = POS.relative(down);
        BlockPos diagonal = east.relative(down.getOpposite());
        assertNull(model.connect(face, POS, Set.of(diagonal)::contains), "a diagonal alone preserves the border");
        assertEquals(List.of("all"), textures(model.getQuads(null, face, RandomSource.create(42))));
        assertEquals(List.of("horizontal"), textures(model.connect(face, POS, Set.of(east, west)::contains)));
        assertEquals(List.of("vertical"), textures(model.connect(face, POS, Set.of(north, south)::contains)));
        assertEquals(List.of("vertical", "center", "all", "horizontal"),
            textures(model.connect(face, POS, Set.of(east, north)::contains)));
        var closed = model.connect(face, POS, Set.of(east, north, diagonal)::contains);
        assertEquals(List.of("vertical", "empty", "all", "horizontal"), textures(closed));
        assertEquals(List.of("empty"), textures(model.connect(face, POS, Set.of(east, west, north, south, diagonal,
            north.relative(right.getOpposite()), south.relative(right), south.relative(right.getOpposite()))::contains)));

        for (int part = 0; part < 4; part++) {
            BakedQuad quad = closed.get(part);
            assertEquals(face, quad.getDirection());
            assertTrue(quad.isShade());
            int vertices = 0;
            for (int vertex = 0; vertex < 4; vertex++) {
                int offset = vertex * IQuadTransformer.STRIDE + IQuadTransformer.POSITION;
                var pos = new float[] {Float.intBitsToFloat(quad.getVertices()[offset]),
                    Float.intBitsToFloat(quad.getVertices()[offset + 1]), Float.intBitsToFloat(quad.getVertices()[offset + 2])};
                assertEquals(face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0,
                    pos[face.getAxis().ordinal()], 0.000001f);
                float u = coordinate(pos, right);
                float v = coordinate(pos, down);
                float uMin = (part % 2) * 0.5f;
                float vMin = (part / 2) * 0.5f;
                int column = u > uMin + 0.25f ? 1 : 0;
                int row = v > vMin + 0.25f ? 1 : 0;
                assertEquals(uMin + column * 0.5f, u, 0.000001f);
                assertEquals(vMin + row * 0.5f, v, 0.000001f);
                int uvOffset = vertex * IQuadTransformer.STRIDE + IQuadTransformer.UV0;
                var sprite = quad.getSprite();
                float shrink = sprite.uvShrinkRatio();
                // FaceBakery adds a subpixel inset to the sprite's atlas shrink.
                float uvTolerance = 0.02f / 256;
                assertEquals(sprite.getU(16 * Mth.lerp(shrink, u, uMin + 0.25f)),
                    Float.intBitsToFloat(quad.getVertices()[uvOffset]), uvTolerance);
                assertEquals(sprite.getV(16 * Mth.lerp(shrink, v, vMin + 0.25f)),
                    Float.intBitsToFloat(quad.getVertices()[uvOffset + 1]), uvTolerance);
                vertices |= 1 << (row * 2 + column);
            }
            assertEquals(0b1111, vertices, "the quadrant covers all four corners without overlap");
        }
    }

    private static float coordinate(float[] position, Direction direction) {
        float value = position[direction.getAxis().ordinal()];
        return direction.getAxisDirection() == Direction.AxisDirection.POSITIVE ? value : 1 - value;
    }

    private static List<String> textures(List<BakedQuad> quads) {
        return quads.stream().map(quad -> quad.getSprite().contents().name().getPath()).toList();
    }

    private CapacitorBankSurfaceModel bake(BlockModelRotation rotation) {
        var materials = new HashMap<String, ResourceLocation>();
        for (String name : List.of("all", "center", "empty", "horizontal", "vertical")) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("enderio_test", name);
            materials.put(name, id);
            sprites.put(id, new TestSprite(id));
        }
        var context = StandaloneGeometryBakingContext.create(materials);
        var modelLocation = ResourceLocation.fromNamespaceAndPath("enderio_test", "capacitor_bank");
        return new CapacitorBankSurfaceModel.Loader().read(null, null)
            .bake(context, null, material -> sprites.get(material.texture()), rotation, ItemOverrides.EMPTY, modelLocation);
    }

    private static final class TestSprite extends TextureAtlasSprite {
        TestSprite(ResourceLocation id) {
            super(id, new SpriteContents(id, new FrameSize(16, 16), new NativeImage(16, 16, false),
                AnimationMetadataSection.EMPTY, null), 256, 256, 32, 64);
        }
    }

    private record TestLevel(Map<BlockPos, BlockState> states) implements BlockAndTintGetter {
        @Override
        public BlockState getBlockState(BlockPos pos) {
            return states.getOrDefault(pos, Blocks.AIR.defaultBlockState());
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }

        @Override
        public BlockEntity getBlockEntity(BlockPos pos) {
            return null;
        }

        @Override
        public int getMinBuildHeight() {
            return 0;
        }

        @Override
        public int getHeight() {
            return 256;
        }

        @Override
        public float getShade(Direction direction, boolean shade) {
            return 1;
        }

        @Override
        public LevelLightEngine getLightEngine() {
            throw new UnsupportedOperationException();
        }

        @Override
        public int getBlockTint(BlockPos pos, ColorResolver resolver) {
            return -1;
        }
    }
}
