package com.nexus.desktop.admin;

import com.nexus.desktop.shared.testing.GoldenBaselines;
import org.junit.jupiter.api.Test;

/**
 * Fails when an admin capture method disappears but its images stay behind, when a declared image is
 * missing from either baseline directory, or when the two directories disagree.
 */
class GoldenBaselineCoverageFxTest {

    @Test
    void everyAdminBaselineIsClaimedAndEveryClaimExists() throws Exception {
        GoldenBaselines.assertClaimed("desktop-admin", AdminGoldenScreenshotFxTest.class);
    }
}
