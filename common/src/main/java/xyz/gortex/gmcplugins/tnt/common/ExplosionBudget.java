// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only
// gortex | https://g-world.fun

package xyz.gortex.gmcplugins.tnt.common;

public final class ExplosionBudget {
    private final int maxBlocks;

    public ExplosionBudget(int maxBlocks) {
        if (maxBlocks < 0 || maxBlocks > 4096) {
            throw new IllegalArgumentException("max-blocks должен быть в диапазоне 0–4096.");
        }
        this.maxBlocks = maxBlocks;
    }

    public boolean permitsNext(int accepted) {
        return accepted < maxBlocks;
    }
}
