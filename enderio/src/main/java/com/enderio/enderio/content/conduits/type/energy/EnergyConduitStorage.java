package com.enderio.enderio.content.conduits.type.energy;

import com.enderio.enderio.api.conduits.connection.ConduitBlockConnection;
import com.enderio.enderio.api.conduits.network.node.ConduitNode;
import com.enderio.enderio.content.machines.capacitor_bank.CapacitorBankBlockEntity;
import net.minecraft.core.BlockPos;
import com.enderio.enderio.init.EIOConduitTypes;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

public record EnergyConduitStorage(Level level, Direction side, ConduitNode node) implements IEnergyStorage {
    @Override
    public int receiveEnergy(int amount, boolean simulate) {
        if (!node.isLoaded() || amount <= 0) {
            return 0;
        }

        if (!node.getConnectionConfig(side, EnergyConduitConnectionConfig.TYPE).canExtract(node)) {
            return 0;
        }

        var source = new ConduitBlockConnection(node, side);
        var inserts = node.getNetwork().insertConnectionsFrom(source);
        var sourceBank = getBank(source.connectedBlockPos());

        int energyToSend = Math.min(amount, getTransferRate());
        int energyAccepted = 0;
        for (var insert : inserts) {
            // TODO: Temp to try and avoid issues with unloaded nodes sneaking through.
            if (!insert.end().node().isLoaded()) {
                continue;
            }

            if (source.equals(insert.end())) {
                continue;
            }

            var energyStorage = insert.end().getSidedCapability(ForgeCapabilities.ENERGY);
            if (energyStorage == null || !energyStorage.canReceive()) {
                continue;
            }

            // Every block in a capacitor bank exposes the same underlying energy pool.
            if (sourceBank != null && sourceBank.sharesEnergyStorageWith(getBank(insert.end().connectedBlockPos()))) {
                continue;
            }

            // Cap to path speed.
            int toSend = Math.min(energyToSend, insert.property(EnergyConduit.PATH_MAX_TRANSFER_RATE));

            int sent = energyStorage.receiveEnergy(toSend, simulate);
            if (!simulate && sent > 0 && level instanceof ServerLevel serverLevel) {
                insert.recordEnergyTransfer(serverLevel, sent);
            }
            energyAccepted += sent;
            energyToSend -= sent;
            if (energyToSend <= 0) {
                return energyAccepted;
            }
        }

        return energyAccepted;
    }

    @Override
    public int extractEnergy(int amount, boolean simulate) {
        return 0;
    }

    @Override
    public int getEnergyStored() {
        return 0;
    }

    @Override
    public int getMaxEnergyStored() {
        return 0;
    }

    @Override
    public boolean canExtract() {
        return false;
    }

    @Override
    public boolean canReceive() {
        return true;
    }

    private int getTransferRate() {
        Holder<EnergyConduit> conduit = node().conduit(EIOConduitTypes.ENERGY.get());
        return conduit.value().transferRatePerTick();
    }

    private @Nullable CapacitorBankBlockEntity getBank(BlockPos pos) {
        if (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof CapacitorBankBlockEntity bank) {
            return bank;
        }
        return null;
    }
}
