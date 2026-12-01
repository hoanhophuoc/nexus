package com.nexus.desktop.admin;

import com.nexus.desktop.shared.testing.GoldenBaselines;
import org.junit.jupiter.api.Test;

/**
 * Fails when an admin capture method disappears but its images stay behind, so a dropped test
 * cannot leave a baseline that nothing verifies.
 */
class GoldenBaselineCoverageFxTest {

    @Test
    void everyAdminBaselineIsClaimedAndEveryClaimExists() throws Exception {
        GoldenBaselines.assertClaimed("desktop-admin");
    }
}
