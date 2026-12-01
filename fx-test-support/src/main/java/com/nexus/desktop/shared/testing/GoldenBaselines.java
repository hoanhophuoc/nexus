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
 * Guards a desktop module's golden screenshots against every way a baseline can stop being verified:
 * a capture test deleted while its images stay on disk, a test naming an image nobody committed, the
 * two committed directories drifting apart, or a claim sitting on a method that never runs.
 *
 * <p>Claims come from {@link GoldenCapture} on JUnit test methods only. Source text is never read, so
 * a comment or an unrelated string literal cannot make an image look covered, and deleting the test
 * method removes the claim that kept its images alive.
 *
 * <p>{@code golden/} and {@code golden-ci/} are compared by filename only: the same screen legitimately
 * rasterizes to slightly different bytes on a developer machine and the hosted Linux runner, but the
 * set of screens must be identical, in both directions.
 */
public final class GoldenBaselines {

    static final String JUNIT_TEST = "org.junit.jupiter.api.Test";
    static final String JUNIT_REPEATED_TEST = "org.junit.jupiter.api.RepeatedTest";
    static final String JUNIT_PARAMETERIZED_TEST = "org.junit.jupiter.params.ParameterizedTest";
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
        assertClaimed(moduleDirectory(module), module, captureSuites);
    }

    /** The form {@link GoldenBaselinesTest} drives with a synthetic module directory. */
    static void assertClaimed(Path moduleDirectory, String label, Class<?>... captureSuites)
            throws IOException {
        List<String> problems = new ArrayList<>();
        Path resources = moduleDirectory.resolve("src/fxTest/resources");
        Set<String> local = imagesIn(resources.resolve(LOCAL), LOCAL, problems);
        Set<String> hosted = imagesIn(resources.resolve(HOSTED), HOSTED, problems);

        for (String image : new TreeSet<>(local)) {
            if (!hosted.contains(image)) problems.add(image + " is in " + LOCAL + "/ but not " + HOSTED + "/");
        }
        for (String image : new TreeSet<>(hosted)) {
            if (!local.contains(image)) problems.add(image + " is in " + HOSTED + "/ but not " + LOCAL + "/");
        }

        Map<String, String> active = new TreeMap<>();
        Map<String, String> disabled = new TreeMap<>();
        List<String> duplicated = new ArrayList<>();
        for (Class<?> suite : captureSuites) {
            boolean suiteDisabled = hasAnnotation(suite.getAnnotations(), JUNIT_DISABLED);
            for (Method method : suite.getDeclaredMethods()) {
                GoldenCapture capture = method.getAnnotation(GoldenCapture.class);
                if (capture == null) continue;
                String claimant = suite.getSimpleName() + "." + method.getName();
                if (!runsAsTest(method)) {
                    problems.add("@" + GoldenCapture.class.getSimpleName() + " is on " + claimant
                            + ", which JUnit never runs; declare the images on a @Test method");
                }
                if (capture.value().length == 0) {
                    problems.add("@" + GoldenCapture.class.getSimpleName() + " on " + claimant
                            + " declares no images");
                }
                boolean inactive = suiteDisabled || hasAnnotation(method.getAnnotations(), JUNIT_DISABLED);
                for (String image : capture.value()) {
                    if (!image.endsWith(".png")) {
                        problems.add(claimant + " declares " + image + ", which is not a .png filename");
                        continue;
                    }
                    if (inactive) {
                        disabled.putIfAbsent(image, claimant);
                        continue;
                    }
                    String previous = active.putIfAbsent(image, claimant);
                    if (previous != null) {
                        duplicated.add(image + " is claimed by both " + previous + " and " + claimant);
                    }
                }
            }
        }
        problems.addAll(duplicated);

        Set<String> declared = new TreeSet<>(active.keySet());
        declared.addAll(disabled.keySet());
        for (String image : declared) {
            if (!local.contains(image)) {
                problems.add("a test claims " + image + " but " + LOCAL + "/ does not hold it");
            }
            if (!hosted.contains(image)) {
                problems.add("a test claims " + image + " but " + HOSTED + "/ does not hold it");
            }
            String disabledBy = disabled.get(image);
            if (disabledBy != null && !active.containsKey(image)) {
                problems.add(image + " is not covered: its only capture, " + disabledBy + ", is @Disabled");
            }
        }

        Set<String> all = new TreeSet<>(local);
        all.addAll(hosted);
        for (String image : all) {
            if (!declared.contains(image)) {
                problems.add("no test claims " + image + "; a capture was removed or the method that"
                        + " used it was deleted");
            }
        }

        if (!problems.isEmpty()) {
            throw new AssertionError(label + " golden baselines are inconsistent (" + problems.size()
                    + "):\n  " + String.join("\n  ", problems)
                    + "\nEvery image in " + LOCAL + "/ must exist in " + HOSTED + "/ with the same name,"
                    + " every committed image must be declared by a running @Test's @GoldenCapture,"
                    + " and every declared image must be committed to both.");
        }
    }

    /** Reads one baseline directory, reporting a missing or empty directory instead of ignoring it. */
    private static Set<String> imagesIn(Path directory, String name, List<String> problems)
            throws IOException {
        Set<String> images = new TreeSet<>();
        if (!Files.isDirectory(directory)) {
            problems.add("src/fxTest/resources/" + name + " does not exist");
            return images;
        }
        try (Stream<Path> paths = Files.list(directory)) {
            paths.filter(path -> path.getFileName().toString().endsWith(".png"))
                    .forEach(path -> images.add(path.getFileName().toString()));
        }
        if (images.isEmpty()) {
            problems.add("src/fxTest/resources/" + name + " holds no golden images");
        }
        return images;
    }

    private static boolean runsAsTest(Method method) {
        return hasAnnotation(method.getAnnotations(), JUNIT_TEST)
                || hasAnnotation(method.getAnnotations(), JUNIT_REPEATED_TEST)
                || hasAnnotation(method.getAnnotations(), JUNIT_PARAMETERIZED_TEST);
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
