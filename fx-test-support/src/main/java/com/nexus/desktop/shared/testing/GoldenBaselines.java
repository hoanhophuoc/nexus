package com.nexus.desktop.shared.testing;

import java.io.IOException;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * Guards a module's golden screenshots against every way a baseline stops being verified: a capture
 * test deleted while its images stay on disk, or a claim for an image nobody committed.
 *
 * <p>Claims come from {@link GoldenCapture} on JUnit test methods only; source text is never read, so
 * a comment cannot make an image look covered and deleting the method removes the claim.
 *
 * <p>Each module commits one baseline set in {@code golden/}. It used to commit two, {@code golden/}
 * and {@code golden-ci/}, but the sets were measured against each other and every image agreed well
 * inside the pixel tolerance, so the second copy added no signal and only meant a capture had to be
 * committed twice.
 */
public final class GoldenBaselines {

    static final String JUNIT_TEST = "org.junit.jupiter.api.Test";
    static final String JUNIT_DISABLED = "org.junit.jupiter.api.Disabled";

    private static final String BASELINES = "golden";

    private GoldenBaselines() {
    }

    /**
     * Fails when {@code module}'s baselines and the claims declared by {@code captureSuites} disagree.
     *
     * @param module the Gradle module directory, such as {@code desktop-user}
     * @param captureSuites the test classes carrying {@link GoldenCapture} declarations
     */
    public static void assertClaimed(String module, Class<?>... captureSuites) throws IOException {
        assertClaimed(moduleDirectory(module), captureSuites);
    }

    /** The form {@link GoldenBaselinesTest} drives with a synthetic module directory. */
    static void assertClaimed(Path moduleDirectory, Class<?>... captureSuites) throws IOException {
        List<String> problems = new ArrayList<>();
        Path resources = moduleDirectory.resolve("src/fxTest/resources");
        Set<String> committed = imagesIn(resources.resolve(BASELINES), problems);

        Map<String, String> claimed = new TreeMap<>();
        Map<String, String> disabled = new TreeMap<>();
        List<String> duplicates = new ArrayList<>();
        for (Class<?> suite : captureSuites) {
            boolean suiteDisabled = hasAnnotation(suite.getAnnotations(), JUNIT_DISABLED);
            for (Method method : suite.getDeclaredMethods()) {
                GoldenCapture capture = method.getAnnotation(GoldenCapture.class);
                if (capture == null) continue;
                String claimant = suite.getSimpleName() + "." + method.getName();
                if (!hasAnnotation(method.getAnnotations(), JUNIT_TEST)) {
                    problems.add("@" + GoldenCapture.class.getSimpleName() + " is on " + claimant
                            + ", which is not a JUnit @Test method, so JUnit never runs it");
                }
                boolean inactive = suiteDisabled || hasAnnotation(method.getAnnotations(), JUNIT_DISABLED);
                for (String image : capture.value()) {
                    if (inactive) {
                        disabled.putIfAbsent(image, claimant);
                        continue;
                    }
                    String previous = claimed.putIfAbsent(image, claimant);
                    if (previous != null) {
                        duplicates.add(image + " is claimed by both " + previous + " and " + claimant);
                    }
                }
            }
        }
        problems.addAll(duplicates);

        Set<String> declared = new TreeSet<>(claimed.keySet());
        declared.addAll(disabled.keySet());
        for (String image : declared) {
            if (!committed.contains(image)) {
                problems.add("a test claims " + image + " but " + BASELINES + "/ does not hold it");
            }
            if (!claimed.containsKey(image)) {
                problems.add(image + " is not covered: its only capture, " + disabled.get(image) + ", is @Disabled");
            }
        }

        for (String image : committed) {
            if (!declared.contains(image)) {
                problems.add("no test claims " + image + "; a capture was removed or the method that"
                        + " used it was deleted");
            }
        }

        if (!problems.isEmpty()) {
            throw new AssertionError(moduleDirectory.getFileName() + " golden baselines are inconsistent ("
                    + problems.size() + "):\n  " + String.join("\n  ", problems)
                    + "\nEvery committed image must be declared by a running @Test's @GoldenCapture,"
                    + " and every declared image must be committed to " + BASELINES + "/.");
        }
    }

    /** Reads the baseline directory, reporting a missing directory instead of treating it as empty. */
    private static Set<String> imagesIn(Path directory, List<String> problems) throws IOException {
        Set<String> images = new TreeSet<>();
        if (!Files.isDirectory(directory)) {
            problems.add("src/fxTest/resources/" + directory.getFileName() + " does not exist");
            return images;
        }
        try (Stream<Path> paths = Files.list(directory)) {
            paths.filter(path -> path.getFileName().toString().endsWith(".png"))
                    .forEach(path -> images.add(path.getFileName().toString()));
        }
        return images;
    }

    private static boolean hasAnnotation(Annotation[] annotations, String type) {
        for (Annotation annotation : annotations) {
            if (annotation.annotationType().getName().equals(type)) return true;
        }
        return false;
    }

    /** The module directory, whether the tests run from the repository root or from the module. */
    private static Path moduleDirectory(String module) {
        Path current = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        if (Files.isDirectory(current.resolve("src/fxTest"))) return current;
        Path nested = current.resolve(module);
        if (Files.isDirectory(nested.resolve("src/fxTest"))) return nested;
        throw new IllegalStateException("Cannot locate the " + module
                + " fxTest sources from " + current);
    }
}
