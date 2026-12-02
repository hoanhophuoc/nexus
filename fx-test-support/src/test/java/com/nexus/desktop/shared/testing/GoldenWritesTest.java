package com.nexus.desktop.shared.testing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;

/** Holds a test's actual writes against its declaration, in both directions. */
class GoldenWritesTest {

    @Test
    void matchingWritesAndDeclarationPass() throws Exception {
        GoldenWrites.reset();
        GoldenWrites.record("accounts-light.png");
        GoldenWrites.record("accounts-dark.png");

        assertThatCode(() -> GoldenWrites.assertMatchesDeclaration(method("accounts")))
                .doesNotThrowAnyException();
    }

    @Test
    void declaredNameThatIsNeverWrittenFails() throws Exception {
        GoldenWrites.reset();
        GoldenWrites.record("accounts-light.png");

        assertThat(failure("accounts").getMessage()).contains(
                "accounts-dark.png is declared but the test never wrote it");
    }

    @Test
    void writtenNameThatIsNotDeclaredFails() throws Exception {
        GoldenWrites.reset();
        GoldenWrites.record("accounts-light.png");
        GoldenWrites.record("accounts-dark.png");
        GoldenWrites.record("accounts-vi-light.png");

        assertThat(failure("accounts").getMessage())
                .contains("accounts-vi-light.png was written but is not in the @GoldenCapture declaration");
    }

    @Test
    void writingWithNoDeclarationAtAllFails() throws Exception {
        GoldenWrites.reset();
        GoldenWrites.record("shell-light.png");

        assertThat(failure("undeclared").getMessage())
                .contains("shell-light.png was written but is not in the @GoldenCapture declaration");
    }

    @Test
    void declaringAFileTheTestNeverReachesFails() throws Exception {
        GoldenWrites.reset();

        assertThat(failure("unreached").getMessage())
                .contains("report-light.png is declared but the test never wrote it");
    }

    @Test
    void testThatNeitherDeclaresNorWritesPasses() throws Exception {
        GoldenWrites.reset();

        assertThatCode(() -> GoldenWrites.assertMatchesDeclaration(method("nothing")))
                .doesNotThrowAnyException();
    }

    private AssertionError failure(String fixture) throws Exception {
        Method method = method(fixture);
        AssertionError error = catchThrowableOfType(AssertionError.class,
                () -> GoldenWrites.assertMatchesDeclaration(method));
        assertThat(error).as("expected the written and declared goldens to differ").isNotNull();
        return error;
    }

    private static Method method(String name) throws NoSuchMethodException {
        return Fixtures.class.getDeclaredMethod(name);
    }

    /** Fixture methods only; none carries {@code @Test}, so JUnit never runs them. */
    static class Fixtures {

        @GoldenCapture({"accounts-light.png", "accounts-dark.png"})
        void accounts() {
        }

        void undeclared() {
            // no declaration at all, so any write is the mismatch under test
        }

        @GoldenCapture({"report-light.png"})
        void unreached() {
        }

        void nothing() {
        }
    }
}
