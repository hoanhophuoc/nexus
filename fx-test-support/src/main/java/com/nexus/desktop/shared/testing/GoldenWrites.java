package com.nexus.desktop.shared.testing;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Records the golden files a test writes so the running test can be held to its own
 * {@link GoldenCapture} declaration.
 *
 * <p>{@link GoldenBaselines} proves that the committed files and the declarations agree, but a
 * declaration is written by hand: removing one capture call while leaving its name declared would
 * otherwise leave a baseline that no test compares any more. The capture helper records each name it
 * writes and the suite compares that with the declaration after every test, in both directions.
 *
 * <p>Suite pattern, one pair of hooks per screenshot suite:
 *
 * <pre>{@code
 * @BeforeEach void recordOnlyThisTestsGoldens() { GoldenWrites.reset(); }
 * @AfterEach  void writtenGoldensMatchTheDeclaration(TestInfo info) {
 *     info.getTestMethod().ifPresent(GoldenWrites::assertMatchesDeclaration);
 * }
 * }</pre>
 *
 * <p>The record is per thread, so parallel test execution cannot mix two tests' writes.
 */
public final class GoldenWrites {

    private static final ThreadLocal<Set<String>> WRITTEN = ThreadLocal.withInitial(TreeSet::new);

    private GoldenWrites() {
    }

    /** Clears the record before a test starts. */
    public static void reset() {
        WRITTEN.get().clear();
    }

    /** Records one golden filename the running test has just written. */
    public static void record(String filename) {
        WRITTEN.get().add(filename);
    }

    /**
     * Fails when the running test wrote a golden it did not declare, or declared one it never wrote.
     * A test that neither declares nor writes anything, such as the coverage checks themselves, passes.
     */
    public static void assertMatchesDeclaration(Method method) {
        GoldenCapture declaration = method.getAnnotation(GoldenCapture.class);
        Set<String> declared = declaration == null
                ? Set.of()
                : new TreeSet<>(List.of(declaration.value()));
        Set<String> written = new TreeSet<>(WRITTEN.get());
        if (declared.isEmpty() && written.isEmpty()) return;

        List<String> problems = new ArrayList<>();
        for (String image : written) {
            if (!declared.contains(image)) {
                problems.add(image + " was written but is not in the @GoldenCapture declaration");
            }
        }
        for (String image : declared) {
            if (!written.contains(image)) {
                problems.add(image + " is declared but the test never wrote it");
            }
        }
        if (problems.isEmpty()) return;

        throw new AssertionError(method.getDeclaringClass().getSimpleName() + "." + method.getName()
                + " does not match its @GoldenCapture declaration:\n  " + String.join("\n  ", problems)
                + "\nDeclare every golden the test writes, and delete the name of any capture the test"
                + " no longer takes.");
    }
}
