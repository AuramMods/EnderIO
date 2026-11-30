package com.enderio.enderio.datagen.client.models.block;

import com.enderio.enderio.EnderIO;
import net.minecraftforge.client.model.generators.CustomLoaderBuilder;
import net.minecraftforge.client.model.generators.ModelBuilder;
import net.minecraftforge.common.data.ExistingFileHelper;

public class CapacitorBankSurfaceModelBuilder<T extends ModelBuilder<T>> extends CustomLoaderBuilder<T> {
    public static <T extends ModelBuilder<T>> CapacitorBankSurfaceModelBuilder<T> begin(T parent, ExistingFileHelper existingFileHelper) {
        return new CapacitorBankSurfaceModelBuilder<>(parent, existingFileHelper);
    }

    private CapacitorBankSurfaceModelBuilder(T parent, ExistingFileHelper existingFileHelper) {
        super(EnderIO.rl("capacitor_bank_surface"), parent, existingFileHelper);
    }
}
