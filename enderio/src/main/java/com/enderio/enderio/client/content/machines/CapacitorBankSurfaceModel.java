package com.enderio.enderio.client.content.machines;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockFaceUV;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.RenderTypeGroup;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.IModelBuilder;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;
import net.minecraftforge.client.model.geometry.IGeometryBakingContext;
import net.minecraftforge.client.model.geometry.IGeometryLoader;
import net.minecraftforge.client.model.geometry.IUnbakedGeometry;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/** Connects exposed faces of banks of the same tier, independently of their I/O overlays. */
public final class CapacitorBankSurfaceModel extends BakedModelWrapper<BakedModel> {
    private static final ModelProperty<Map<Direction, List<BakedQuad>>> SURFACES = new ModelProperty<>();
    private final Map<Direction, Face> faces;

    private CapacitorBankSurfaceModel(BakedModel base, Map<Direction, Face> faces) {
        super(base);
        this.faces = faces;
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData modelData) {
        var surfaces = new EnumMap<Direction, List<BakedQuad>>(Direction.class);
        for (Direction side : faces.keySet()) {
            List<BakedQuad> quads = connect(side, pos, neighbor -> {
                BlockState other = level.getBlockState(neighbor);
                return other.is(state.getBlock())
                    && Block.shouldRenderFace(other, level, neighbor, side, neighbor.relative(side));
            });
            if (quads != null) {
                surfaces.put(side, quads);
            }
        }
        return surfaces.isEmpty() && !modelData.has(SURFACES)
            ? modelData : modelData.derive().with(SURFACES, surfaces).build();
    }

    @Nullable
    List<BakedQuad> connect(Direction side, BlockPos pos, Predicate<BlockPos> connects) {
        return faces.get(side).connect(pos, connects);
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
                                   ModelData data, @Nullable RenderType layer) {
        var surfaces = data.get(SURFACES);
        if (state != null && side != null && surfaces != null) {
            var quads = surfaces.get(side);
            if (quads != null) {
                return quads;
            }
        }
        return super.getQuads(state, side, random, data, layer);
    }

    private enum Texture {
        BASE("all"), CENTER("center"), EMPTY("empty"), HORIZONTAL("horizontal"), VERTICAL("vertical");

        private final String key;

        Texture(String key) {
            this.key = key;
        }
    }

    private record Face(Direction right, Direction down, BakedQuad[] full, BakedQuad[][] quadrants) {
        @Nullable
        List<BakedQuad> connect(BlockPos pos, Predicate<BlockPos> connects) {
            Direction left = right.getOpposite();
            Direction up = down.getOpposite();
            boolean hasLeft = connects.test(pos.relative(left));
            boolean hasRight = connects.test(pos.relative(right));
            boolean hasUp = connects.test(pos.relative(up));
            boolean hasDown = connects.test(pos.relative(down));
            if (!(hasLeft || hasRight || hasUp || hasDown)) {
                return null;
            }

            Texture topLeft = select(hasLeft, hasUp, pos, left, up, connects);
            Texture topRight = select(hasRight, hasUp, pos, right, up, connects);
            Texture bottomLeft = select(hasLeft, hasDown, pos, left, down, connects);
            Texture bottomRight = select(hasRight, hasDown, pos, right, down, connects);
            if (topLeft == topRight && topLeft == bottomLeft && topLeft == bottomRight) {
                return List.of(full[topLeft.ordinal()]);
            }
            return List.of(quadrants[0][topLeft.ordinal()], quadrants[1][topRight.ordinal()],
                quadrants[2][bottomLeft.ordinal()], quadrants[3][bottomRight.ordinal()]);
        }

        private static Texture select(boolean horizontal, boolean vertical, BlockPos pos,
                                      Direction column, Direction row, Predicate<BlockPos> connects) {
            if (horizontal && vertical) {
                return connects.test(pos.relative(column).relative(row)) ? Texture.EMPTY : Texture.CENTER;
            }
            if (horizontal) {
                return Texture.HORIZONTAL;
            }
            return vertical ? Texture.VERTICAL : Texture.BASE;
        }
    }

    public static final class Geometry implements IUnbakedGeometry<Geometry> {
        @Override
        public CapacitorBankSurfaceModel bake(IGeometryBakingContext context, ModelBaker baker,
                               Function<Material, TextureAtlasSprite> spriteGetter, ModelState state,
                               ItemOverrides overrides, ResourceLocation location) {
            var textures = Texture.values();
            var sprites = new TextureAtlasSprite[textures.length];
            for (Texture texture : textures) {
                sprites[texture.ordinal()] = spriteGetter.apply(context.getMaterial(texture.key));
            }
            ResourceLocation renderType = context.getRenderTypeHint();
            var base = IModelBuilder.of(context.useAmbientOcclusion(), context.useBlockLight(), context.isGui3d(),
                context.getTransforms(), overrides, sprites[Texture.BASE.ordinal()],
                renderType == null ? RenderTypeGroup.EMPTY : context.getRenderType(renderType));
            var faces = new EnumMap<Direction, Face>(Direction.class);
            var bakery = new FaceBakery();
            var rotation = state.getRotation().getMatrix();

            for (Direction side : Direction.values()) {
                // These axes match the U and V orientation used by vanilla cube faces.
                Direction right = switch (side) {
                    case DOWN, UP, SOUTH -> Direction.EAST;
                    case NORTH -> Direction.WEST;
                    case WEST -> Direction.SOUTH;
                    case EAST -> Direction.NORTH;
                };
                Direction down = switch (side) {
                    case DOWN -> Direction.NORTH;
                    case UP -> Direction.SOUTH;
                    default -> Direction.DOWN;
                };
                var full = new BakedQuad[textures.length];
                var quadrants = new BakedQuad[4][textures.length];
                for (Texture texture : textures) {
                    int index = texture.ordinal();
                    full[index] = bakeQuad(bakery, side, right, down, sprites[index], state, location, 0, 0, 16);
                    for (int part = 0; part < quadrants.length; part++) {
                        int u = (part % 2) * 8;
                        int v = (part / 2) * 8;
                        quadrants[part][index] = bakeQuad(bakery, side, right, down, sprites[index], state, location, u, v, 8);
                    }
                }
                Direction worldSide = Direction.rotate(rotation, side);
                base.addCulledFace(worldSide, full[Texture.BASE.ordinal()]);
                faces.put(worldSide, new Face(Direction.rotate(rotation, right), Direction.rotate(rotation, down), full, quadrants));
            }
            return new CapacitorBankSurfaceModel(base.build(), faces);
        }

        private static BakedQuad bakeQuad(FaceBakery bakery, Direction side, Direction right, Direction down,
                                          TextureAtlasSprite sprite, ModelState state, ResourceLocation location,
                                          int u, int v, int size) {
            var from = new Vector3f();
            var to = new Vector3f(16);
            setBounds(from, to, right, u, size);
            setBounds(from, to, down, v, size);
            var uv = new BlockFaceUV(new float[] {u, v, u + size, v + size}, 0);
            var face = new BlockElementFace(side, -1, "", uv);
            return bakery.bakeQuad(from, to, face, sprite, side, state, null, true, location);
        }

        private static void setBounds(Vector3f from, Vector3f to, Direction axis, int start, int size) {
            int component = axis.getAxis().ordinal();
            int min = axis.getAxisDirection() == Direction.AxisDirection.POSITIVE ? start : 16 - start - size;
            from.setComponent(component, min);
            to.setComponent(component, min + size);
        }
    }

    public static final class Loader implements IGeometryLoader<Geometry> {
        @Override
        public Geometry read(JsonObject model, JsonDeserializationContext context) {
            return new Geometry();
        }
    }
}
