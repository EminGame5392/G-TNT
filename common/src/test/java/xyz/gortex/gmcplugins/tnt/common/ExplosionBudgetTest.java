// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only
// gortex | https://g-world.fun

package xyz.gortex.gmcplugins.tnt.common;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExplosionBudgetTest {
    @Test
    void doesNotExceedBlockLimitAndAllowsExplicitZero() {
        assertTrue(new ExplosionBudget(2).permitsNext(1));
        assertFalse(new ExplosionBudget(2).permitsNext(2));
        assertFalse(new ExplosionBudget(0).permitsNext(0));
        assertThrows(IllegalArgumentException.class, () -> new ExplosionBudget(4097));
    }
}
