package com.nexus.desktop.user;

import com.nexus.desktop.shared.testing.GoldenBaselines;
import org.junit.jupiter.api.Test;

/**
 * Fails when a user-screen capture method disappears but its images stay behind, so a dropped test
 * cannot leave a baseline that nothing verifies.
 */
class GoldenBaselineCoverageFxTest {

    @Test
    void everyUserBaselineIsClaimedAndEveryClaimExists() throws Exception {
        GoldenBaselines.assertClaimed("desktop-user");
    }
}
