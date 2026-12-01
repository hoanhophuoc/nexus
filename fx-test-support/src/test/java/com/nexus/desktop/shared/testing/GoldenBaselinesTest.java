package com.nexus.desktop.shared.testing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Drives {@link GoldenBaselines} against synthetic module directories, so every failure mode is
 * proven without touching the repository's real goldens.
 */
class GoldenBaselinesTest {

    @TempDir
    Path module;

    @Test
    void matchingDirectoriesWithCompleteClaimsPass() throws IOException {
        both("accounts-light.png", "accounts-dark.png");

        assertThatCode(() -> check(Accounts.class)).doesNotThrowAnyException();
    }

    @Test
    void imageOnlyInGoldenIsReportedAsMissingFromGoldenCi() throws IOException {
        images("golden", "accounts-light.png", "accounts-dark.png");
        images("golden-ci", "accounts-dark.png");

        assertThat(failure(Accounts.class).getMessage())
                .contains("accounts-light.png is in golden/ but not golden-ci/");
    }

    @Test
    void imageOnlyInGoldenCiIsReportedAsMissingFromGolden() throws IOException {
        images("golden", "accounts-dark.png");
        images("golden-ci", "accounts-light.png", "accounts-dark.png");

        assertThat(failure(Accounts.class).getMessage())
                .contains("accounts-light.png is in golden-ci/ but not golden/");
    }

    @Test
    void committedBaselineWithNoClaimFails() throws IOException {
        both("accounts-light.png", "accounts-dark.png", "reset-light.png");

        assertThat(failure(Accounts.class).getMessage()).contains("no test claims reset-light.png");
    }

    @Test
    void declaredImageMissingFromBothDirectoriesFails() throws IOException {
        both("accounts-light.png", "accounts-dark.png");

        assertThat(failure(Reports.class).getMessage())
                .contains("a test claims report-dark.png but golden/ does not hold it")
                .contains("a test claims report-dark.png but golden-ci/ does not hold it");
    }

    @Test
    void sourceTextAndCommentsDoNotClaimAnImage() throws IOException {
        both("login-light.png");
        Path sources = module.resolve("src/fxTest/java/com/example");
        Files.createDirectories(sources);
        Files.writeString(sources.resolve("Decoy.java"),
                "// login-light.png is mentioned here on purpose\n"
                        + "class Decoy {\n"
                        + "    String label = \"login\";\n"
                        + "    String file = \"login-light.png\";\n"
                        + "}\n");

        assertThat(failure(NoClaims.class).getMessage()).contains("no test claims login-light.png");
    }

    @Test
    void concatenatedNamesAreCoveredByTheDeclaration() throws IOException {
        both("accounts-light.png", "accounts-dark.png");

        assertThatCode(() -> check(Concatenated.class)).doesNotThrowAnyException();

        Files.delete(module.resolve("src/fxTest/resources/golden-ci/accounts-dark.png"));
        assertThat(failure(Concatenated.class).getMessage())
                .contains("accounts-dark.png is in golden/ but not golden-ci/")
                .contains("a test claims accounts-dark.png but golden-ci/ does not hold it");
    }

    @Test
    void disabledCaptureIsReportedAsUncovered() throws IOException {
        both("accounts-light.png");

        assertThat(failure(DisabledCapture.class).getMessage()).contains(
                "accounts-light.png is not covered: its only capture,"
                        + " DisabledCapture.capturesAccounts, is @Disabled");
    }

    @Test
    void claimOnAMethodJUnitNeverRunsIsReported() throws IOException {
        both("accounts-light.png");

        assertThat(failure(NotATest.class).getMessage())
                .contains("is on NotATest.captures, which is not a JUnit @Test method");
    }

    @Test
    void duplicateClaimIsReported() throws IOException {
        both("accounts-light.png");

        assertThat(failure(TwoClaimants.class).getMessage())
                .contains("accounts-light.png is claimed by both"
                        + " TwoClaimants.first and TwoClaimants.second");
    }

    private void check(Class<?>... suites) throws IOException {
        GoldenBaselines.assertClaimed(module, suites);
    }

    private AssertionError failure(Class<?>... suites) {
        AssertionError error = catchThrowableOfType(AssertionError.class, () -> check(suites));
        assertThat(error).as("expected the baseline guard to fail").isNotNull();
        return error;
    }

    private void both(String... images) throws IOException {
        images("golden", images);
        images("golden-ci", images);
    }

    private void images(String directory, String... names) throws IOException {
        Path resolved = module.resolve("src/fxTest/resources").resolve(directory);
        Files.createDirectories(resolved);
        for (String name : names) {
            Files.writeString(resolved.resolve(name), name);
        }
    }

    private static int declaredImages(Class<?> suite, String method) throws NoSuchMethodException {
        GoldenCapture capture = suite.getDeclaredMethod(method).getAnnotation(GoldenCapture.class);
        return capture == null ? 0 : capture.value().length;
    }

    /** A well-formed suite whose declaration matches the committed images. */
    static class Accounts {
        @Test
        @GoldenCapture({"accounts-light.png", "accounts-dark.png"})
        void capturesAccounts() throws NoSuchMethodException {
            assertThat(declaredImages(Accounts.class, "capturesAccounts")).isEqualTo(2);
        }
    }

    /** Declares an image the synthetic directories do not hold. */
    static class Reports {
        @Test
        @GoldenCapture({"report-dark.png"})
        void capturesReport() throws NoSuchMethodException {
            assertThat(declaredImages(Reports.class, "capturesReport")).isEqualTo(1);
        }
    }

    /** Builds the filenames by concatenation, yet declares the exact names it writes. */
    static class Concatenated {
        @Test
        @GoldenCapture({"accounts-light.png", "accounts-dark.png"})
        void buildsNamesByConcatenation() {
            for (String suffix : List.of("light", "dark")) {
                String name = "accounts-" + suffix + ".png";
                assertThat(name).endsWith(".png");
            }
        }
    }

    static class DisabledCapture {
        @Test
        @Disabled("an inactive capture must not count as coverage")
        @GoldenCapture({"accounts-light.png"})
        void capturesAccounts() {
        }
    }

    static class NotATest {
        @GoldenCapture({"accounts-light.png"})
        void captures() {
        }
    }

    static class NoClaims {
    }

    static class TwoClaimants {
        @Test
        @GoldenCapture({"accounts-light.png"})
        void first() throws NoSuchMethodException {
            assertThat(declaredImages(TwoClaimants.class, "first")).isEqualTo(1);
        }

        @Test
        @GoldenCapture({"accounts-light.png"})
        void second() throws NoSuchMethodException {
            assertThat(declaredImages(TwoClaimants.class, "second")).isEqualTo(1);
        }
    }
}
