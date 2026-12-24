package com.farfield.mod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.feature.HugeFungusConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.HugeMushroomFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.RandomBooleanFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.RandomFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.SimpleRandomFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.RarityFilter;
import net.minecraft.world.level.levelgen.placement.RepeatingPlacement;

import java.util.ArrayList;
import java.util.List;

/**
 * Trees for land nobody has generated: as many as the biome would get and of the same kinds, but not at the same places. Read from the biome's own list of features,
 * so trees of other mods come along if they are made like the game's.
 */
final class Trees {
    /** Heights above the ground: the trunk up to {@code leaves}, the crown from there to {@code top}, {@code radius} blocks wide on each side; pointed: narrower the higher. */
    private record Kind(double share, int log, int leaf, int leaves, int top, int radius, boolean pointed) {}

    static final Trees NONE = new Trees();
    private final List<Kind> kinds = new ArrayList<>();
    private double each;              // so many blocks along a side have one tree
    private int widest;

    private Trees() {}

    static Trees of(List<HolderSet<PlacedFeature>> steps) {
        Trees t = new Trees();
        double all = 0;
        for (var step : steps) for (Holder<PlacedFeature> f : step) {
            RandomSource r = RandomSource.create(42);          // the same answer in every world
            double count = count(f.value(), r);
            if (count > 0.004) try { t.add(f.value(), count, r, 0); } catch (RuntimeException e) { /* a feature that wants a real world */ }
        }
        for (Kind k : t.kinds) { all += k.share; t.widest = Math.max(t.widest, k.radius); }
        if (t.kinds.isEmpty()) return NONE;
        t.each = Math.max(3, 16 / Math.sqrt(all));
        List<Kind> sums = new ArrayList<>();
        double sum = 0;
        for (Kind k : t.kinds) sums.add(new Kind(sum += k.share / all, k.log, k.leaf, k.leaves, k.top, k.radius, k.pointed));
        t.kinds.clear();
        t.kinds.addAll(sums);
        return t;
    }

    /** How often the game tries it in a chunk, on average. */
    private static double count(PlacedFeature f, RandomSource r) {
        double all = 1;
        for (var m : f.placement()) if (m instanceof RepeatingPlacement || m instanceof RarityFilter) {
            long n = 0;
            for (int i = 0; i < 64; i++) n += m.getPositions(null, r, new BlockPos(r.nextInt(1 << 16), 64, r.nextInt(1 << 16))).count();
            all *= n / 64.0;
        }
        return all;
    }

    private void add(PlacedFeature placed, double share, RandomSource r, int deep) {
        var c = placed.feature().value().config();
        if (deep > 4) return;
        if (c instanceof RandomFeatureConfiguration l) {
            for (var w : l.features) { add(w.feature.value(), share * w.chance, r, deep + 1); share *= 1 - w.chance; }
            add(l.defaultFeature.value(), share, r, deep + 1);
        } else if (c instanceof SimpleRandomFeatureConfiguration l) { for (var f : l.features) add(f.value(), share / l.features.size(), r, deep + 1); }
        else if (c instanceof RandomBooleanFeatureConfiguration l) { add(l.featureTrue.value(), share / 2, r, deep + 1); add(l.featureFalse.value(), share / 2, r, deep + 1); }
        else if (c instanceof TreeConfiguration t) {
            for (int i = 0; i < 4; i++) {                       // four of each, of different heights
                int h = t.trunkPlacer.getTreeHeight(r), wide = Math.clamp(t.foliagePlacer.foliageRadius(r, h), 1, 6), crown = Math.clamp(t.foliagePlacer.foliageHeight(r, h, t) + 1, 2, h);
                kinds.add(new Kind(share / 4, Block.getId(t.trunkProvider.getState(r, BlockPos.ZERO)), Block.getId(t.foliageProvider.getState(r, BlockPos.ZERO)),
                        h + 1 - crown, h + 1, wide, crown > 2 * wide));
            }
        } else if (c instanceof HugeFungusConfiguration f) {
            for (int i = 0; i < 4; i++) { int h = 4 + r.nextInt(9); kinds.add(new Kind(share / 4, Block.getId(f.stemState), Block.getId(f.hatState), h - 3, h + 1, 3, false)); }
        } else if (c instanceof HugeMushroomFeatureConfiguration m)
            kinds.add(new Kind(share, Block.getId(m.stemProvider.getState(r, BlockPos.ZERO)), Block.getId(m.capProvider.getState(r, BlockPos.ZERO)), 5, 6, m.foliageRadius, false));
    }

    /** What stands over a column. */
    static final class Column { int log, leaf, trunk, from, to; }

    /** false: open sky. trunk: its height, 0 beside it; from, to: the crown. */
    boolean at(long seed, int x, int z, Column out) {
        if (kinds.isEmpty()) return false;
        out.trunk = out.to = 0;
        int cx0 = (int) Math.floor((x - widest) / each), cx1 = (int) Math.floor((x + widest) / each), cz0 = (int) Math.floor((z - widest) / each), cz1 = (int) Math.floor((z + widest) / each);
        for (int cz = cz0; cz <= cz1; cz++) for (int cx = cx0; cx <= cx1; cx++) {
            long h = mix(seed ^ mix(cx * 0x9E3779B97F4A7C15L ^ cz * 0xC2B2AE3D27D4EB4FL));
            int tx = (int) Math.floor((cx + (h & 1023) / 1024.0) * each), tz = (int) Math.floor((cz + (h >>> 10 & 1023) / 1024.0) * each);
            int dx = x - tx, dz = z - tz, d2 = dx * dx + dz * dz;
            if (d2 > widest * widest + 1) continue;
            Kind k = kind((h >>> 20 & 0xFFFFF) / (double) (1 << 20));
            if (d2 == 0) { out.trunk = k.leaves; out.log = k.log; }
            if (d2 > k.radius * k.radius + 1) continue;
            int to = k.pointed ? k.top - (int) ((k.top - k.leaves) * Math.sqrt(d2) / (k.radius + 1)) : d2 >= k.radius * k.radius ? k.top - 1 : k.top;
            if (to > out.to) { out.to = to; out.from = Math.min(k.leaves, to - 1); out.leaf = k.leaf; }
        }
        return out.to > 0 || out.trunk > 0;
    }

    private Kind kind(double p) {
        for (Kind k : kinds) if (p < k.share) return k;
        return kinds.getLast();
    }

    private static long mix(long h) {
        h = (h ^ h >>> 33) * 0xFF51AFD7ED558CCDL;
        h = (h ^ h >>> 33) * 0xC4CEB9FE1A85EC53L;
        return h ^ h >>> 33;
    }
}
