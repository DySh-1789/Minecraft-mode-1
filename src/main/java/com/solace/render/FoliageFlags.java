package com.solace.render;

import net.minecraft.block.AzaleaBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.CaveVines;
import net.minecraft.block.DeadBushBlock;
import net.minecraft.block.HangingRootsBlock;
import net.minecraft.block.RootsBlock;
import net.minecraft.block.ShortPlantBlock;
import net.minecraft.block.SporeBlossomBlock;
import net.minecraft.block.SproutsBlock;
import net.minecraft.block.SugarCaneBlock;
import net.minecraft.block.SweetBerryBushBlock;
import net.minecraft.block.TallPlantBlock;
import net.minecraft.block.TwistingVinesBlock;
import net.minecraft.block.TwistingVinesPlantBlock;
import net.minecraft.block.VineBlock;
import net.minecraft.block.WeepingVinesBlock;
import net.minecraft.block.WeepingVinesPlantBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.registry.tag.BlockTags;

/**
 * Extra bit flags packed into the unused upper bits (bits 3..7) of Sodium's
 * 8-bit {@code _material_params} vertex attribute.
 *
 * <p>Sodium uses bit 0 for mip bias and bits 1..2 for alpha cutoff.
 */
public final class FoliageFlags {
    public static final int MAT_WAVING_LEAVES = 1 << 3; // 0x08
    public static final int MAT_WAVING_PLANT = 1 << 4;  // 0x10
    public static final int MAT_EMISSIVE = 1 << 5;      // 0x20
    public static final int MAT_PLANT_TOP = 1 << 6;     // 0x40
    public static final int MAT_WATER = 1 << 7;         // 0x80
    public static final int CUSTOM_BITS_MASK = 0xF8;

    private static final ThreadLocal<Integer> PENDING_MATERIAL_BITS = ThreadLocal.withInitial(() -> 0);
    private static final ThreadLocal<Integer> ACTIVE_SPLIT_WRITE_BITS = ThreadLocal.withInitial(() -> 0);

    private FoliageFlags() {
    }

    public static void setPendingMaterialBits(int bits) {
        PENDING_MATERIAL_BITS.set(bits & CUSTOM_BITS_MASK);
    }

    public static int getPendingMaterialBits() {
        return PENDING_MATERIAL_BITS.get();
    }

    public static void setActiveSplitWriteBits(int bits) {
        ACTIVE_SPLIT_WRITE_BITS.set(bits & CUSTOM_BITS_MASK);
    }

    public static int getActiveSplitWriteBits() {
        return ACTIVE_SPLIT_WRITE_BITS.get();
    }

    public static int classify(BlockState state) {
        if (state == null) {
            return 0;
        }

        int flags = 0;
        if (state.getLuminance() >= 10) {
            flags |= MAT_EMISSIVE;
        }

        Block block = state.getBlock();
        if (state.isIn(BlockTags.LEAVES)
                || block instanceof VineBlock
                || block instanceof CaveVines
                || block instanceof WeepingVinesBlock
                || block instanceof WeepingVinesPlantBlock
                || block instanceof TwistingVinesBlock
                || block instanceof TwistingVinesPlantBlock
                || block instanceof HangingRootsBlock
                || block instanceof SporeBlossomBlock) {
            return flags | MAT_WAVING_LEAVES;
        }

        if (block instanceof TallPlantBlock) {
            flags |= MAT_WAVING_PLANT;
            if (state.contains(TallPlantBlock.HALF) && state.get(TallPlantBlock.HALF) == DoubleBlockHalf.UPPER) {
                flags |= MAT_PLANT_TOP;
            }
            return flags;
        }

        if (state.isIn(BlockTags.FLOWERS)
                || state.isIn(BlockTags.SAPLINGS)
                || state.isIn(BlockTags.CROPS)
                || block instanceof ShortPlantBlock
                || block instanceof SugarCaneBlock
                || block instanceof SweetBerryBushBlock
                || block instanceof DeadBushBlock
                || block instanceof SproutsBlock
                || block instanceof RootsBlock
                || block instanceof AzaleaBlock) {
            return flags | MAT_WAVING_PLANT;
        }

        return flags;
    }
}
