package com.nexus.desktop.user;

import com.nexus.desktop.shared.testing.GoldenBaselines;
import org.junit.jupiter.api.Test;

/**
 * Fails when a user-screen capture method disappears but its images stay behind, when a declared
 * image is missing from either baseline directory, or when the two directories disagree.
 */
class GoldenBaselineCoverageFxTest {

    @Test
    void everyUserBaselineIsClaimedAndEveryClaimExists() throws Exception {
        GoldenBaselines.assertClaimed("desktop-user", UserGoldenScreenshotFxTest.class);
    }
}
