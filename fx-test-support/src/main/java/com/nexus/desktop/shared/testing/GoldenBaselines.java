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
 * test deleted while its images stay on disk, a claim for an image nobody committed, or the two
 * committed directories drifting apart in either direction.
 *
 * <p>Claims come from {@link GoldenCapture} on JUnit test methods only; source text is never read, so
 * a comment cannot make an image look covered and deleting the method removes the claim.
 *
 * <p>{@code golden/} and {@code golden-ci/} are compared by filename, not bytes: the same screen
 * rasterizes slightly differently on a developer machine and the hosted runner, but the set of
 * screens must match.
 */
public final class GoldenBaselines {

    static final String JUNIT_TEST = "org.junit.jupiter.api.Test";
    static final String JUNIT_DISABLED = "org.junit.jupiter.api.Disabled";

    private static final String LOCAL = "golden";
    private static final String HOSTED = "golden-ci";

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
        Set<String> local = imagesIn(resources.resolve(LOCAL), problems);
        Set<String> hosted = imagesIn(resources.resolve(HOSTED), problems);

        for (String image : local) {
            if (!hosted.contains(image)) problems.add(image + " is in " + LOCAL + "/ but not " + HOSTED + "/");
        }
        for (String image : hosted) {
            if (!local.contains(image)) problems.add(image + " is in " + HOSTED + "/ but not " + LOCAL + "/");
        }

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
            if (!local.contains(image)) problems.add("a test claims " + image + " but " + LOCAL + "/ does not hold it");
            if (!hosted.contains(image)) {
                problems.add("a test claims " + image + " but " + HOSTED + "/ does not hold it");
            }
            if (!claimed.containsKey(image)) {
                problems.add(image + " is not covered: its only capture, " + disabled.get(image) + ", is @Disabled");
            }
        }

        Set<String> committed = new TreeSet<>(local);
        committed.addAll(hosted);
        for (String image : committed) {
            if (!declared.contains(image)) {
                problems.add("no test claims " + image + "; a capture was removed or the method that"
                        + " used it was deleted");
            }
        }

        if (!problems.isEmpty()) {
            throw new AssertionError(moduleDirectory.getFileName() + " golden baselines are inconsistent ("
                    + problems.size() + "):\n  " + String.join("\n  ", problems)
                    + "\nEvery image in " + LOCAL + "/ must exist in " + HOSTED + "/ with the same name,"
                    + " every committed image must be declared by a running @Test's @GoldenCapture,"
                    + " and every declared image must be committed to both.");
        }
    }

    /** Reads one baseline directory, reporting a missing directory instead of treating it as empty. */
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
