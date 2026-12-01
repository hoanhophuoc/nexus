package com.nexus.desktop.shared.testing;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Guards a desktop module's golden screenshots against both halves of the same mistake: an image
 * committed with no test that captures it, and a test that names an image no baseline holds.
 *
 * <p>A capture is claimed by a literal image name ({@code "login-light.png"}) or by the stem it is
 * built from ({@code captureLightAndDark(..., "accounts")} producing {@code accounts-light.png} and
 * {@code accounts-dark.png}). Deleting a capture method therefore fails this check with the images
 * it orphaned, instead of leaving them on disk where nothing verifies them and no reviewer notices.
 */
public final class GoldenBaselines {

    private static final Pattern CLAIMED_IMAGE =
            Pattern.compile("\"([A-Za-z0-9][A-Za-z0-9._-]*\\.png)\"");
    private static final List<String> BASELINE_DIRECTORIES = List.of("golden", "golden-ci");
    private static final List<String> THEME_SUFFIXES = List.of("-light", "-dark");

    private GoldenBaselines() {
    }

    /**
     * Fails when {@code module}'s {@code golden/} and {@code golden-ci/} disagree, when either holds
     * an image no onwards test claims, or when a test claims an image either directory lacks.
     *
     * @param module the Gradle module directory, such as {@code desktop-user}
     */
    public static void assertClaimed(String module) throws IOException {
        Path moduleDirectory = moduleDirectory(module);
        String sources = sourcesOf(moduleDirectory.resolve("src/fxTest/java"));

        Set<String> baselines = new TreeSet<>();
        List<String> problems = new ArrayList<>();
        for (String directory : BASELINE_DIRECTORIES) {
            Set<String> images = imagesIn(moduleDirectory.resolve("src/fxTest/resources").resolve(directory));
            if (images.isEmpty()) {
                problems.add("src/fxTest/resources/" + directory + " holds no golden images");
            }
            for (String claimed : stringsMatching(sources)) {
                if (!images.contains(claimed)) {
                    problems.add("a test captures " + claimed + " but src/fxTest/resources/"
                            + directory + " does not hold it");
                }
            }
            baselines.addAll(images);
            if (!directory.equals(BASELINE_DIRECTORIES.get(0))) {
                Set<String> first = imagesIn(moduleDirectory.resolve("src/fxTest/resources")
                        .resolve(BASELINE_DIRECTORIES.get(0)));
                for (String onlyHere : new TreeSet<>(images)) {
                    if (!first.contains(onlyHere)) {
                        problems.add(onlyHere + " is in " + directory + " only; both directories are committed");
                    }
                }
            }
        }

        for (String baseline : baselines) {
            if (!claimed(baseline, sources)) {
                problems.add("no test claims " + baseline + "; a capture was removed or the method that"
                        + " used it was deleted");
            }
        }

        if (!problems.isEmpty()) {
            throw new AssertionError(module + " golden baselines are inconsistent (" + problems.size()
                    + "):\n  " + String.join("\n  ", problems)
                    + "\nEvery committed baseline must be captured by a test, and every captured image"
                    + " must be committed to both golden/ and golden-ci/.");
        }
    }

    /** Whether any test text names {@code image}, whole or as the stem a capture helper suffixes. */
    private static boolean claimed(String image, String sources) {
        if (sources.contains("\"" + image + "\"")) return true;
        String stem = image.substring(0, image.length() - ".png".length());
        if (sources.contains("\"" + stem + "\"")) return true;
        for (String suffix : THEME_SUFFIXES) {
            if (stem.endsWith(suffix)
                    && sources.contains("\"" + stem.substring(0, stem.length() - suffix.length()) + "\"")) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> stringsMatching(String sources) {
        Set<String> names = new TreeSet<>();
        Matcher matcher = CLAIMED_IMAGE.matcher(sources);
        while (matcher.find()) names.add(matcher.group(1));
        return names;
    }

    private static Set<String> imagesIn(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) return Set.of();
        Set<String> names = new TreeSet<>();
        try (Stream<Path> paths = Files.list(directory)) {
            paths.filter(path -> path.getFileName().toString().endsWith(".png"))
                    .forEach(path -> names.add(path.getFileName().toString()));
        }
        return names;
    }

    private static String sourcesOf(Path sourceDirectory) throws IOException {
        if (!Files.isDirectory(sourceDirectory)) {
            throw new IllegalStateException("No fxTest sources at " + sourceDirectory);
        }
        StringBuilder sources = new StringBuilder();
        try (Stream<Path> paths = Files.walk(sourceDirectory)) {
            for (Path path : paths.filter(file -> file.toString().endsWith(".java")).toList()) {
                sources.append(Files.readString(path, StandardCharsets.UTF_8)).append('\n');
            }
        }
        return sources.toString();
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
