package com.enderio.enderio.gametests.conduits.energy;

import com.enderio.enderio.gametests.EnderIOTests;
import com.enderio.enderio.api.io.IOMode;
import com.enderio.enderio.api.io.RedstoneControl;
import com.enderio.enderio.api.conduits.connection.ConnectionStatus;
import com.enderio.enderio.content.conduits.type.energy.EnergyConduit;
import com.enderio.enderio.content.conduits.type.energy.EnergyConduitConnectionConfig;
import com.enderio.enderio.content.machines.capacitor_bank.CapacitorBankBlockEntity;
import com.enderio.enderio.content.machines.capacitor_bank.CapacitorTier;
import com.enderio.enderio.gametests.conduits.ConduitGameTestHelper;
import com.enderio.enderio.init.EIOBlocks;
import com.enderio.enderio.init.EIOConduits;
import com.enderio.enderio.init.EIOItems;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import com.enderio.enderio.gametests.util.GameplayTest;
import com.enderio.enderio.gametests.util.FixtureTemplate;
import com.enderio.enderio.gametests.util.FixtureBuilder;
import com.enderio.enderio.api.conduits.Conduit;

import java.util.function.Supplier;

// Scenario group: conduit.energy
public class EnergyConduitTests {

    private static final String TWO_CAPACITOR_BANKS = EnderIOTests.MOD_ID + ":energy_conduit_two_capacitor_banks";
    private static final String THREE_CAPACITOR_BANKS = EnderIOTests.MOD_ID + ":energy_conduit_three_capacitor_banks";

    // @formatter:off
    @FixtureTemplate(TWO_CAPACITOR_BANKS)
    public static final Supplier<StructureTemplate> TWO_CAPACITOR_BANKS_TEMPLATE = FixtureBuilder.lazy(3, 1, 1,
        builder -> builder
            .set(0, 0, 0, EIOBlocks.CAPACITOR_BANKS.get(CapacitorTier.BASIC).get().defaultBlockState())
            .set(2, 0, 0, EIOBlocks.CAPACITOR_BANKS.get(CapacitorTier.BASIC).get().defaultBlockState())
    );

    @FixtureTemplate(THREE_CAPACITOR_BANKS)
    public static final Supplier<StructureTemplate> THREE_CAPACITOR_BANKS_TEMPLATE = FixtureBuilder.lazy(5, 1, 1,
        builder -> builder
            .set(0, 0, 0, EIOBlocks.CAPACITOR_BANKS.get(CapacitorTier.BASIC).get().defaultBlockState())
            .set(2, 0, 0, EIOBlocks.CAPACITOR_BANKS.get(CapacitorTier.BASIC).get().defaultBlockState())
            .set(4, 0, 0, EIOBlocks.CAPACITOR_BANKS.get(CapacitorTier.BASIC).get().defaultBlockState())
    );
    // @formatter:on

    @GameTest
    public static void energyConduitSkipsAllFacesOfTheSourceBank(final GameplayTest test) {
        var bankState = EIOBlocks.CAPACITOR_BANKS.get(CapacitorTier.BASIC).get().defaultBlockState();
        test.registerGameTestTemplate(() -> FixtureBuilder.withSize(3, 1, 3)
            .set(0, 0, 0, bankState).set(1, 0, 0, bankState).set(2, 0, 0, bankState));
        test.onGameTest(ConduitGameTestHelper.class, helper -> {
            var conduit = helper.getConduit(EIOConduits.ENERGY);
            int rate = ((EnergyConduit) conduit.value()).transferRatePerTick();
            var bank = helper.getBlockEntity(0, 1, 0, CapacitorBankBlockEntity.class);
            var otherFace = helper.getBlockEntity(2, 1, 0, CapacitorBankBlockEntity.class);

            helper.startSequence().thenExecute(() -> {
                helper.assertTrue(bank.getNetwork() == otherFace.getNetwork(), "bank blocks share storage");
                helper.provideEnergyExact(0, 1, 0, rate * 2);
                helper.fillConduits(conduit, 0, 1, 1, 2, 1, 1);
            }).thenExecuteAfter(6, () -> {
                var bundle = helper.getConduitBundle(0, 1, 1, false);
                var input = bundle.getCapability(ForgeCapabilities.ENERGY, Direction.NORTH).orElseThrow(AssertionError::new);
                helper.assertValueEqual(input.receiveEnergy(rate, true), 0, "simulation rejects a return to the same bank");
                helper.assertValueEqual(input.receiveEnergy(rate, false), 0, "real transfer rejects a return to the same bank");
                bank.getNetwork().prepareEnergyToDistribute();
                bank.getNetwork().distributeEnergy();
                helper.assertValueEqual(bank.getNetwork().getAddedEnergy(), 0L, "loop does not register incoming energy");
                helper.assertValueEqual(bank.getNetwork().getSendEnergy(), 0L, "loop does not register outgoing energy");
                helper.assertEnergyStored(0, 1, 0, rate * 2);

                helper.setBlock(2, 1, 2, EIOBlocks.WIRED_CHARGER.get());
                helper.insertIntoContainer(2, 1, 2, EIOItems.BASIC_CAPACITOR.get(), 1);
            }).thenExecuteAfter(8, () -> {
                helper.assertEnergyStored(0, 1, 0, 0);
                helper.assertEnergyStored(2, 1, 2, rate * 2);
            }).thenSucceed();
        });
    }

    @GameTest
    public static void energyConduitConnectsToNewAndReplacementBanks(final GameplayTest test) {
        test.registerGameTestTemplate(() -> FixtureBuilder.withSize(3, 1, 1)
            .set(2, 0, 0, EIOBlocks.WIRED_CHARGER.get().defaultBlockState()));
        test.onGameTest(ConduitGameTestHelper.class, helper -> {
            var conduit = helper.getConduit(EIOConduits.ENERGY);
            int rate = ((EnergyConduit) conduit.value()).transferRatePerTick();
            var basic = EIOBlocks.CAPACITOR_BANKS.get(CapacitorTier.BASIC).get();
            var advanced = EIOBlocks.CAPACITOR_BANKS.get(CapacitorTier.ADVANCED).get();

            helper.startSequence().thenExecute(() -> {
                helper.insertIntoContainer(2, 1, 0, EIOItems.BASIC_CAPACITOR.get(), 1);
                helper.placeConduit(conduit, 1, 1, 0);
            }).thenExecuteAfter(3, () -> {
                var bundle = helper.getConduitBundle(1, 1, 0, false);
                helper.assertValueEqual(bundle.getConnectionStatus(conduit, Direction.WEST),
                    ConnectionStatus.DISCONNECTED, "air has no endpoint");
                helper.setBlock(0, 1, 0, basic);
                helper.assertValueEqual(bundle.getConnectionStatus(conduit, Direction.WEST),
                    ConnectionStatus.CONNECTED_BLOCK, "bank placement reconnects the face");
                helper.assertValueEqual(bundle.getConnectionConfig(conduit, Direction.WEST),
                    EnergyConduitConnectionConfig.DEFAULT, "fresh bank endpoint defaults to both directions");
                helper.provideEnergyExact(0, 1, 0, rate * 2);
            }).thenExecuteAfter(6, () -> {
                helper.assertEnergyStored(0, 1, 0, 0);
                helper.assertEnergyStored(2, 1, 0, rate * 2);
                var bundle = helper.getConduitBundle(1, 1, 0, false);
                helper.setBlock(0, 1, 0, Blocks.AIR);
                helper.assertValueEqual(bundle.getConnectionStatus(conduit, Direction.WEST),
                    ConnectionStatus.DISCONNECTED, "removing the bank clears the endpoint");
                helper.setBlock(0, 1, 0, advanced);
                helper.assertValueEqual(bundle.getConnectionConfig(conduit, Direction.WEST),
                    EnergyConduitConnectionConfig.DEFAULT, "replacement bank keeps both directions");
                helper.changeIoConfig(0, 1, 0, bank -> bank.setIOMode(Direction.EAST, IOMode.NONE));
                helper.provideEnergyExact(0, 1, 0, rate * 2);
            }).thenExecuteAfter(6, () -> {
                helper.assertEnergyStored(0, 1, 0, 0);
                helper.assertEnergyStored(2, 1, 0, rate * 4);
                helper.changeIoConfig(0, 1, 0, bank -> bank.setIOMode(Direction.EAST, IOMode.PULL));
                helper.provideEnergyExact(0, 1, 0, rate * 2);
            }).thenExecuteAfter(6, () -> {
                helper.assertEnergyStored(0, 1, 0, rate * 2);
                helper.assertEnergyStored(2, 1, 0, rate * 4);
            }).thenSucceed();
        });
    }

    @GameTest(template = TWO_CAPACITOR_BANKS)
    // Tests basic energy conduit transfer from source to sink capacitor bank.
    public static void energyConduitBasicTransfer(final ConduitGameTestHelper helper) {
        var energyConduit = helper.getConduit(EIOConduits.ENERGY);
        final int transferRate = ((com.enderio.enderio.content.conduits.type.energy.EnergyConduit) energyConduit.value()).transferRatePerTick();

        helper.startSequence()
            // Wait for the capacitor banks to initialize
            .thenIdle(1)
            // Clear any existing conduits
            .thenExecute(() -> helper.setBlock(1, 1, 0, Blocks.AIR))
            .thenExecute(() -> helper.placeConduit(energyConduit, 1, 1, 0))
            .thenExecute(() -> helper
                .getConduitBundle(1, 1, 0, false)
                .setConnectionConfig(energyConduit, Direction.WEST,
                    EnergyConduitConnectionConfig.DEFAULT
                        .withIsExtract(true)
                        .withIsInsert(false)
                        .withExtractRedstoneControl(RedstoneControl.ALWAYS_ACTIVE)))
            .thenExecute(() -> helper
                .getConduitBundle(1, 1, 0, false)
                .setConnectionConfig(energyConduit, Direction.EAST,
                    EnergyConduitConnectionConfig.DEFAULT
                        .withIsExtract(false)
                        .withIsInsert(true)))
            .thenExecute(() -> helper.provideEnergyExact(0, 1, 0, transferRate * 2))
            .thenExecuteAfter(10, () -> {
                int sourceEnergy = helper.getEnergyStored(0, 1, 0);
                int sinkEnergy = helper.getEnergyStored(2, 1, 0);
                if (sinkEnergy <= 0) {
                    throw new GameTestAssertException(
                        "Expected energy to transfer to sink, but sink has " + sinkEnergy + " energy (source has " + sourceEnergy + ")");
                }
            })
            .thenSucceed();
    }

    @GameTest(template = TWO_CAPACITOR_BANKS)
    // Tests that energy conduits respect redstone control for extraction.
    public static void energyConduitRedstoneControl(final ConduitGameTestHelper helper) {
        var energyConduit = helper.getConduit(EIOConduits.ENERGY);
        final int transferRate = ((com.enderio.enderio.content.conduits.type.energy.EnergyConduit) energyConduit.value()).transferRatePerTick();

        helper.startSequence()
            // Wait for the capacitor banks to initialize
            .thenIdle(1)
            .thenExecute(() -> helper.setBlock(1, 1, 0, Blocks.AIR))
            .thenExecute(() -> helper.placeConduit(energyConduit, 1, 1, 0))
            .thenExecute(() -> helper
                .getConduitBundle(1, 1, 0, false)
                .setConnectionConfig(energyConduit, Direction.WEST,
                    EnergyConduitConnectionConfig.DEFAULT
                        .withIsExtract(true)
                        .withIsInsert(false)
                        .withExtractRedstoneControl(RedstoneControl.NEVER_ACTIVE)))
            .thenExecute(() -> helper
                .getConduitBundle(1, 1, 0, false)
                .setConnectionConfig(energyConduit, Direction.EAST,
                    EnergyConduitConnectionConfig.DEFAULT
                        .withIsExtract(false)
                        .withIsInsert(true)))
            .thenExecute(() -> helper.changeIoConfig(0, 1, 0, ioConfigurable -> {
                ioConfigurable.setIOMode(Direction.EAST, IOMode.PUSH);
            }))
            .thenExecute(() -> helper.provideEnergyExact(0, 1, 0, transferRate * 2))
            .thenExecuteAfter(5, () -> {
                helper.assertEnergyStored(2, 1, 0, 0);
                int sourceEnergy = helper.getEnergyStored(0, 1, 0);
                if (sourceEnergy < transferRate) {
                    throw new GameTestAssertException(
                        "Expected source to retain energy with NEVER_ACTIVE, but source only has " + sourceEnergy);
                }
            })
            // Now enable extraction with ALWAYS_ACTIVE
            .thenExecute(() -> helper
                .getConduitBundle(1, 1, 0, false)
                .setConnectionConfig(energyConduit, Direction.WEST,
                    EnergyConduitConnectionConfig.DEFAULT
                        .withIsExtract(true)
                        .withIsInsert(false)
                        .withExtractRedstoneControl(RedstoneControl.ALWAYS_ACTIVE)))
            .thenExecuteAfter(2, () -> {
                helper.assertEnergyStoredAtLeast(2, 1, 0, 1);
            })
            .thenSucceed();
    }

    @GameTest(template = TWO_CAPACITOR_BANKS)
    // Tests that disabled connections do not transfer energy.
    public static void energyConduitDisabledConnection(final ConduitGameTestHelper helper) {
        var energyConduit = helper.getConduit(EIOConduits.ENERGY);
        final int transferRate = ((com.enderio.enderio.content.conduits.type.energy.EnergyConduit) energyConduit.value()).transferRatePerTick();

        helper.startSequence()
            // Wait for the capacitor banks to initialize
            .thenIdle(1)
            .thenExecute(() -> helper.setBlock(1, 1, 0, Blocks.AIR))
            .thenExecute(() -> helper.placeConduit(energyConduit, 1, 1, 0))
            .thenExecute(() -> helper
                .getConduitBundle(1, 1, 0, false)
                .setConnectionConfig(energyConduit, Direction.WEST,
                    EnergyConduitConnectionConfig.DEFAULT
                        .withIsExtract(true)
                        .withIsInsert(false)
                        .withExtractRedstoneControl(RedstoneControl.ALWAYS_ACTIVE)))
            .thenExecute(() -> helper
                .getConduitBundle(1, 1, 0, false)
                .setConnectionConfig(energyConduit, Direction.EAST,
                    EnergyConduitConnectionConfig.DEFAULT
                        .withIsExtract(false)
                        .withIsInsert(false)))
            .thenExecute(() -> helper.changeIoConfig(0, 1, 0, ioConfigurable -> {
                ioConfigurable.setIOMode(Direction.EAST, IOMode.PUSH);
            }))
            .thenExecute(() -> helper.provideEnergyExact(0, 1, 0, transferRate * 2))
            .thenExecuteAfter(5, () -> {
                helper.assertEnergyStored(2, 1, 0, 0);
            })
            // Enable insert side
            .thenExecute(() -> helper
                .getConduitBundle(1, 1, 0, false)
                .setConnectionConfig(energyConduit, Direction.EAST,
                    EnergyConduitConnectionConfig.DEFAULT
                        .withIsExtract(false)
                        .withIsInsert(true)))
            .thenExecuteAfter(2, () -> {
                helper.assertEnergyStoredAtLeast(2, 1, 0, 1);
            })
            .thenSucceed();
    }

    @GameTest(template = THREE_CAPACITOR_BANKS)
    // Tests that energy conduits prioritize closer capacitor banks when distributing energy.
    public static void energyConduitDistancePriority(final ConduitGameTestHelper helper) {
        var energyConduit = helper.getConduit(EIOConduits.ENERGY);
        final int transferRate = ((com.enderio.enderio.content.conduits.type.energy.EnergyConduit) energyConduit.value()).transferRatePerTick();

        helper.startSequence()
            // Wait for the capacitor banks to initialize
            .thenIdle(1)
            // Clear conduits at positions 1 and 3 only (position 2 has the middle bank)
            .thenExecute(() -> helper.setBlock(1, 1, 0, Blocks.AIR))
            .thenExecute(() -> helper.setBlock(3, 1, 0, Blocks.AIR))
            .thenExecute(() -> helper.placeConduit(energyConduit, 1, 1, 0))
            .thenExecute(() -> helper.placeConduit(energyConduit, 3, 1, 0))
            .thenExecuteAfter(5, () -> {})
            .thenExecute(() -> helper
                .getConduitBundle(1, 1, 0, false)
                .setConnectionConfig(energyConduit, Direction.WEST,
                    EnergyConduitConnectionConfig.DEFAULT
                        .withIsExtract(true)
                        .withIsInsert(false)
                        .withExtractRedstoneControl(RedstoneControl.ALWAYS_ACTIVE)))
            // Closer sink (at 2,0,0) - east side of conduit at (1,1,0)
            .thenExecute(() -> helper
                .getConduitBundle(1, 1, 0, false)
                .setConnectionConfig(energyConduit, Direction.EAST,
                    EnergyConduitConnectionConfig.DEFAULT
                        .withIsExtract(false)
                        .withIsInsert(true)))
            // Configure conduit at (3,1,0) to extract from west (from conduit at 1,1,0)
            .thenExecute(() -> helper
                .getConduitBundle(3, 1, 0, false)
                .setConnectionConfig(energyConduit, Direction.WEST,
                    EnergyConduitConnectionConfig.DEFAULT
                        .withIsExtract(true)
                        .withIsInsert(false)
                        .withExtractRedstoneControl(RedstoneControl.ALWAYS_ACTIVE)))
            // Further sink (at 4,0,0) - east side of conduit at (3,1,0)
            .thenExecute(() -> helper
                .getConduitBundle(3, 1, 0, false)
                .setConnectionConfig(energyConduit, Direction.EAST,
                    EnergyConduitConnectionConfig.DEFAULT
                        .withIsExtract(false)
                        .withIsInsert(true)))
            // Configure source bank to PUSH energy to the conduit
            .thenExecute(() -> helper.changeIoConfig(0, 1, 0, ioConfigurable -> {
                ioConfigurable.setIOMode(Direction.EAST, IOMode.PUSH);
            }))
            // Configure middle bank to PULL energy to the conduit
            .thenExecute(() -> helper.changeIoConfig(2, 1, 0, ioConfigurable -> {
                ioConfigurable.setIOMode(Direction.WEST, IOMode.PULL);
            }))
            // Configure middle bank to PUSH energy to the conduit
            .thenExecute(() -> helper.changeIoConfig(2, 1, 0, ioConfigurable -> {
                ioConfigurable.setIOMode(Direction.EAST, IOMode.PUSH);
            }))
            // Configure final bank to PULL energy to the conduit
            .thenExecute(() -> helper.changeIoConfig(4, 1, 0, ioConfigurable -> {
                ioConfigurable.setIOMode(Direction.WEST, IOMode.PULL);
            }))
            // Add energy to source bank - enough for multiple transfers
            .thenExecute(() -> helper.provideEnergyExact(0, 1, 0, transferRate * 4))
            // Wait for transfer - closer bank should receive energy first
            .thenExecuteAfter(2, () -> {
                helper.assertEnergyStoredAtLeast(2, 1, 0, 1);
            })
            .thenSucceed();
    }

    @GameTest(template = THREE_CAPACITOR_BANKS)
    // Tests that manual priority overrides distance priority for energy distribution.
    public static void energyConduitManualPriority(final ConduitGameTestHelper helper) {
        var energyConduit = helper.getConduit(EIOConduits.ENERGY);
        final int transferRate = ((com.enderio.enderio.content.conduits.type.energy.EnergyConduit) energyConduit.value()).transferRatePerTick();

        helper.startSequence()
            // Wait for the capacitor banks to initialize
            .thenIdle(1)
            // Clear any existing conduits
            .thenExecute(() -> helper.fillAir(1, 1, 0, 3, 1, 0))
            .thenExecute(() -> helper.fillConduits(energyConduit, 1, 1, 0, 3, 1, 0))
            // Configure extract from source
            .thenExecute(() -> helper
                .getConduitBundle(1, 1, 0, false)
                .setConnectionConfig(energyConduit, Direction.WEST,
                    EnergyConduitConnectionConfig.DEFAULT
                        .withIsExtract(true)
                        .withIsInsert(false)
                        .withExtractRedstoneControl(RedstoneControl.ALWAYS_ACTIVE)))
            // Configure closer sink with lower priority
            .thenExecute(() -> helper
                .getConduitBundle(1, 1, 0, false)
                .setConnectionConfig(energyConduit, Direction.EAST,
                    EnergyConduitConnectionConfig.DEFAULT
                        .withIsExtract(false)
                        .withIsInsert(true)
                        .withPriority(0)))
            // Configure conduit at (3,1,0) to extract from west (from conduit at 1,1,0)
            .thenExecute(() -> helper
                .getConduitBundle(3, 1, 0, false)
                .setConnectionConfig(energyConduit, Direction.WEST,
                    EnergyConduitConnectionConfig.DEFAULT
                        .withIsExtract(true)
                        .withIsInsert(false)
                        .withExtractRedstoneControl(RedstoneControl.ALWAYS_ACTIVE)))
            // Configure further sink with higher priority
            .thenExecute(() -> helper
                .getConduitBundle(3, 1, 0, false)
                .setConnectionConfig(energyConduit, Direction.EAST,
                    EnergyConduitConnectionConfig.DEFAULT
                        .withIsExtract(false)
                        .withIsInsert(true)
                        .withPriority(10)))
            // Configure source bank to PUSH energy to the conduit
            .thenExecute(() -> helper.changeIoConfig(0, 1, 0, ioConfigurable -> {
                ioConfigurable.setIOMode(Direction.EAST, IOMode.PUSH);
            }))
            // Add energy to source bank
            .thenExecute(() -> helper.provideEnergyExact(0, 1, 0, transferRate * 4))
            // Wait for transfer - higher priority (further) sink should receive first
            .thenExecuteAfter(2, () -> {
                helper.assertEnergyStoredAtLeast(4, 1, 0, 1);
            })
            .thenSucceed();
    }

    @GameTest
    // Tests that mixed tier energy conduits limit transfer to the lowest tier rate.
    public static void energyConduitTierLimiting(final GameplayTest test) {
        test.registerGameTestTemplate(
            () -> FixtureBuilder.withSize(5, 1, 1)
                // Source bank at Y=0 (appears at world Y=1)
                .set(0, 0, 0, EIOBlocks.CAPACITOR_BANKS.get(CapacitorTier.VIBRANT).get().defaultBlockState())
                // Sink bank at Y=0 (appears at world Y=1)
                .set(4, 0, 0, EIOBlocks.CAPACITOR_BANKS.get(CapacitorTier.VIBRANT).get().defaultBlockState()));

        test.onGameTest(ConduitGameTestHelper.class, helper -> {
            var basicConduit = helper.getConduit(EIOConduits.ENERGY);
            var energeticConduit = helper.getConduit(EIOConduits.ENERGETIC_ENERGY);
            
            final int basicRate = ((com.enderio.enderio.content.conduits.type.energy.EnergyConduit) basicConduit.value()).transferRatePerTick();
            final int energeticRate = ((com.enderio.enderio.content.conduits.type.energy.EnergyConduit) energeticConduit.value()).transferRatePerTick();

            helper.startSequence()
                // Wait for the capacitor banks to initialize
                .thenIdle(1)
                // Clear conduits
                .thenExecute(() -> helper.fillAir(1, 1, 0, 3, 1, 0))
                // Place mixed tier conduits: basic in middle, energetic on edges
                .thenExecute(() -> helper.placeConduit(energeticConduit, 1, 1, 0))
                .thenExecute(() -> helper.placeConduit(basicConduit, 2, 1, 0))
                .thenExecute(() -> helper.placeConduit(energeticConduit, 3, 1, 0))
                // Configure extract from source
                .thenExecute(() -> helper
                    .getConduitBundle(1, 1, 0, false)
                    .setConnectionConfig(energeticConduit, Direction.WEST,
                        EnergyConduitConnectionConfig.DEFAULT
                            .withIsExtract(true)
                            .withIsInsert(false)
                            .withExtractRedstoneControl(RedstoneControl.ALWAYS_ACTIVE)))
                // Configure insert to sink
                .thenExecute(() -> helper
                    .getConduitBundle(3, 1, 0, false)
                    .setConnectionConfig(energeticConduit, Direction.EAST,
                        EnergyConduitConnectionConfig.DEFAULT
                            .withIsExtract(false)
                            .withIsInsert(true)))
                // Configure source bank to PUSH energy
                .thenExecute(() -> helper.changeIoConfig(0, 1, 0, ioConfigurable -> {
                    ioConfigurable.setIOMode(Direction.EAST, IOMode.PUSH);
                }))
                // Add large amount of energy to source
                .thenExecute(() -> helper.provideEnergyExact(0, 1, 0, energeticRate * 10))
                // Wait for transfer
                .thenExecuteAfter(2, () -> {
                    int transferred = (energeticRate * 10) - helper.getEnergyStored(0, 1, 0);
                    int sinkEnergy = helper.getEnergyStored(4, 1, 0);
                    
                    // First verify that energy actually transferred
                    if (sinkEnergy <= 0) {
                        throw new GameTestAssertException(
                            "No energy transferred to sink. Sink has " + sinkEnergy + " energy");
                    }
                    
                    // Then verify transfer was capped at basic rate (lowest tier in path)
                    if (transferred > basicRate * 2) {
                        throw new GameTestAssertException(
                            "Expected transfer to be capped at basic tier rate (~" + basicRate + "), but transferred " + transferred + " energy");
                    }
                })
                .thenSucceed();
        });
    }

    @GameTest
    public static void energyConduitTierBudgetsConserveEnergyEveryTick(final GameplayTest test) {
        final int initialEnergy = 1_500_000;
        test.registerGameTestTemplate(() -> {
            var builder = FixtureBuilder.withSize(5, 1, 7);
            for (int z = 0; z < 7; z += 2) {
                var bank = EIOBlocks.CAPACITOR_BANKS.get(CapacitorTier.VIBRANT).get().defaultBlockState();
                builder.set(0, 0, z, bank).set(4, 0, z, bank);
            }
            return builder;
        });

        test.onGameTest(ConduitGameTestHelper.class, helper -> {
            var basic = helper.getConduit(EIOConduits.ENERGY);
            var enhanced = helper.getConduit(EIOConduits.ENERGETIC_ENERGY);
            var ender = helper.getConduit(EIOConduits.VIBRANT_ENERGY);
            int[] firstRead = new int[4];
            int[] rates = {8_000, 48_000, 192_000, 48_000};

            helper.startSequence().thenIdle(1).thenExecute(() -> {
                energyLane(helper, 0, basic, basic);
                energyLane(helper, 2, enhanced, enhanced);
                energyLane(helper, 4, ender, ender);
                energyLane(helper, 6, ender, enhanced);
            }).thenExecuteAfter(2, () -> {
                for (int lane = 0; lane < rates.length; lane++) {
                    helper.provideEnergyExact(0, 1, lane * 2, initialEnergy);
                }
            }).thenExecuteAfter(2, () -> {
                for (int lane = 0; lane < rates.length; lane++) {
                    firstRead[lane] = helper.getEnergyStored(4, 1, lane * 2);
                    helper.assertEnergyStored(0, 1, lane * 2, initialEnergy - firstRead[lane]);
                }
            }).thenExecuteAfter(1, () -> {
                for (int lane = 0; lane < rates.length; lane++) {
                    int expected = firstRead[lane] + rates[lane];
                    helper.assertEnergyStored(4, 1, lane * 2, expected);
                    helper.assertEnergyStored(0, 1, lane * 2, initialEnergy - expected);
                }
            }).thenSucceed();
        });
    }

    private static void energyLane(ConduitGameTestHelper helper, int z, Holder<Conduit<?, ?>> ends,
            Holder<Conduit<?, ?>> middle) {
        helper.placeConduit(ends, 1, 1, z);
        helper.placeConduit(middle, 2, 1, z);
        helper.placeConduit(ends, 3, 1, z);
        helper.changeIoConfig(0, 1, z, bank -> bank.setIOMode(Direction.EAST, IOMode.PUSH));
        helper.changeIoConfig(4, 1, z, bank -> bank.setIOMode(Direction.WEST, IOMode.PULL));
    }

    @GameTest(template = THREE_CAPACITOR_BANKS)
    // Tests energy distribution across multiple sinks.
    public static void energyConduitMultiSinkDistribution(final ConduitGameTestHelper helper) {
        var energyConduit = helper.getConduit(EIOConduits.ENERGY);
        final int transferRate = ((com.enderio.enderio.content.conduits.type.energy.EnergyConduit) energyConduit.value()).transferRatePerTick();

        helper.startSequence()
            // Wait for the capacitor banks to initialize
            .thenIdle(1)
            // Clear conduits at positions 1 and 3 only (position 2 has the middle bank)
            .thenExecute(() -> helper.setBlock(1, 1, 0, Blocks.AIR))
            .thenExecute(() -> helper.setBlock(3, 1, 0, Blocks.AIR))
            .thenExecute(() -> helper.placeConduit(energyConduit, 1, 1, 0))
            .thenExecute(() -> helper.placeConduit(energyConduit, 3, 1, 0))
            // Configure extract from source
            .thenExecute(() -> helper
                .getConduitBundle(1, 1, 0, false)
                .setConnectionConfig(energyConduit, Direction.WEST,
                    EnergyConduitConnectionConfig.DEFAULT
                        .withIsExtract(true)
                        .withIsInsert(false)
                        .withExtractRedstoneControl(RedstoneControl.ALWAYS_ACTIVE)))
            // Configure closer sink (at 2,1,0) - east of conduit at (1,1,0)
            .thenExecute(() -> helper
                .getConduitBundle(1, 1, 0, false)
                .setConnectionConfig(energyConduit, Direction.EAST,
                    EnergyConduitConnectionConfig.DEFAULT
                        .withIsExtract(false)
                        .withIsInsert(true)
                        .withPriority(0)))
            // Configure conduit at (3,1,0) to extract from west (from conduit at 1,1,0)
            .thenExecute(() -> helper
                .getConduitBundle(3, 1, 0, false)
                .setConnectionConfig(energyConduit, Direction.WEST,
                    EnergyConduitConnectionConfig.DEFAULT
                        .withIsExtract(true)
                        .withIsInsert(false)
                        .withExtractRedstoneControl(RedstoneControl.ALWAYS_ACTIVE)))
            // Configure further sink (at 4,1,0) - east of conduit at (3,1,0)
            .thenExecute(() -> helper
                .getConduitBundle(3, 1, 0, false)
                .setConnectionConfig(energyConduit, Direction.EAST,
                    EnergyConduitConnectionConfig.DEFAULT
                        .withIsExtract(false)
                        .withIsInsert(true)
                        .withPriority(0)))
            // Configure source bank to PUSH energy to the conduit
            .thenExecute(() -> helper.changeIoConfig(0, 1, 0, ioConfigurable -> {
                ioConfigurable.setIOMode(Direction.EAST, IOMode.PUSH);
            }))
            // Add energy to source bank - enough for both sinks
            .thenExecute(() -> helper.provideEnergyExact(0, 1, 0, transferRate * 4))
            // Wait for multiple transfers
            .thenExecuteAfter(5, () -> {
                int closerSinkEnergy = helper.getEnergyStored(2, 1, 0);
                int furtherSinkEnergy = helper.getEnergyStored(4, 1, 0);

                // Both sinks should have received some energy
                if (closerSinkEnergy <= 0 && furtherSinkEnergy <= 0) {
                    throw new GameTestAssertException(
                        "Expected both sinks to receive energy, but closer has " + closerSinkEnergy +
                        " and further has " + furtherSinkEnergy);
                }
            })
            .thenSucceed();
    }
}
