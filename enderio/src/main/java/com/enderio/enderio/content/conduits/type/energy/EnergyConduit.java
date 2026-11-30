package com.enderio.enderio.content.conduits.type.energy;

import com.enderio.core.common.capability.CapabilityUtil;
import com.enderio.core.common.util.TooltipUtil;
import com.enderio.enderio.api.conduits.Conduit;
import com.enderio.enderio.api.conduits.ConduitCapabilityAccessor;
import com.enderio.enderio.api.conduits.ConduitType;
import com.enderio.enderio.api.conduits.connection.ConnectionReader;
import com.enderio.enderio.api.conduits.connection.ConnectionStatus;
import com.enderio.enderio.api.conduits.connection.path.ConnectionPathProperty;
import com.enderio.enderio.api.conduits.connection.path.ConnectionPathPropertyConsumer;
import com.enderio.enderio.api.conduits.network.node.ConduitNode;
import com.enderio.enderio.api.io.RedstoneControl;
import com.enderio.enderio.config.conduits.ConduitsConfig;
import com.enderio.enderio.content.conduits.ConduitLang;
import com.enderio.enderio.init.EIOConduitTypes;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import com.enderio.core.common.serialization.ComponentCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.energy.EmptyEnergyStorage;
import net.minecraftforge.energy.IEnergyStorage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.function.Consumer;

public record EnergyConduit(ResourceLocation texture, Component description, int transferRatePerTick)
        implements Conduit<EnergyConduit, EnergyConduitConnectionConfig> {

    public static final MapCodec<EnergyConduit> CODEC = RecordCodecBuilder.mapCodec(builder -> builder
            .group(ResourceLocation.CODEC.fieldOf("texture").forGetter(EnergyConduit::texture),
                    ComponentCodecs.COMPONENT.fieldOf("description").forGetter(EnergyConduit::description),
                    Codec.INT.fieldOf("transfer_rate").forGetter(EnergyConduit::transferRatePerTick))
            .apply(builder, EnergyConduit::new));

    public static final ConnectionPathProperty<Integer> PATH_MAX_TRANSFER_RATE = ConnectionPathProperty.minInt(0);
    
    @Override
    public ConduitType<EnergyConduit, EnergyConduitConnectionConfig> type() {
        return EIOConduitTypes.ENERGY.get();
    }

    @Override
    public boolean hasMenu() {
        return true;
    }

    @Override
    public boolean canConnectToConduit(EnergyConduit other) {
        return this == other || ConduitsConfig.COMMON.CAN_MIX_ENERGY_CONDUIT_TIERS.get();
    }

    @Override
    public boolean canReplaceConduit(EnergyConduit otherConduit) {
        return compareTo(otherConduit) > 0;
    }

    @Override
    public boolean shouldCheckConnectionsOnNeighborChange() {
        // A newly placed neighbor may not have had an energy capability to invalidate.
        return true;
    }

    @Override
    public boolean canConnectToBlock(Level level, ConduitCapabilityAccessor capabilityAccessor, BlockPos conduitPos, Direction direction) {
        IEnergyStorage capability = capabilityAccessor.getSidedCapability(ForgeCapabilities.ENERGY, direction);
        return capability != null;
    }

    @Override
    public void collectNodePathProperties(ConduitNode node, ConnectionPathPropertyConsumer consumer) {
        consumer.accept(PATH_MAX_TRANSFER_RATE, transferRatePerTick());
    }

    @SuppressWarnings("unchecked")
    @Override
    public @Nullable <TCapability> TCapability proxyCapability(Level level, ConnectionReader connectionReader, @Nullable ConduitNode node,
        Capability<TCapability> capability, @Nullable Direction context) {

        if (ForgeCapabilities.ENERGY == capability && context != null) {
            Direction side = context;
            // Disabled, do not offer the capability (so if we're disconnected we allow auto connect).
            // Note that this will introduce a minor quirk - if disabled, the cap will be invisible until re-enabled.
            // in the case of Energizer rods in Powah, you will not be able to place one against the disabled conduit.
            // This is necessary however, because many cables will retain a 'connected' appearance if the capability is still exposed.
            // See GH-1184 for the original bug report.
            // TODO: Review whether not hiding a disconnected cap could have other unforseen issues, such as cables attaching to conduits weirdly.
            if (connectionReader.getConnectionStatus(side) == ConnectionStatus.DISABLED) {
                return null;
            }

            if (node != null) {
                // If this conduit can be pushed into, provide the full cap
                var config = connectionReader.getConnectionConfig(side, EnergyConduitConnectionConfig.TYPE);
                if (config.isExtract()) {
                    return (TCapability) new EnergyConduitStorage(level, side, node);
                }
            }

            // Return an empty cap if we're not pushing energy, so that blocks know they can connect
            return (TCapability) EnergyConduitStorageStub.INSTANCE;
        }

        return null;
    }

    @Override
    public void onRemoved(ConduitNode node, Level level, BlockPos pos) {
        CapabilityUtil.refresh(level, pos);
    }

    @Override
    public EnergyConduitConnectionConfig convertConnection(boolean isInsert, boolean isExtract, DyeColor inputChannel,
            DyeColor outputChannel, RedstoneControl redstoneControl, DyeColor redstoneChannel) {
        return new EnergyConduitConnectionConfig(isInsert, isExtract, redstoneControl, redstoneChannel, 0);
    }

    @Override
    public void addToTooltip(@Nullable Level level, Consumer<Component> tooltipAdder,
            TooltipFlag tooltipFlag) {
        String transferLimitFormatted = String.format("%,d", transferRatePerTick());
        tooltipAdder.accept(TooltipUtil.styledWithArgs(ConduitLang.ENERGY_RATE_TOOLTIP, transferLimitFormatted));
    }

    @Override
    public int compareTo(@NotNull EnergyConduit o) {
        if (transferRatePerTick() < o.transferRatePerTick()) {
            return -1;
        } else if (transferRatePerTick() > o.transferRatePerTick()) {
            return 1;
        }

        return 0;
    }
}
