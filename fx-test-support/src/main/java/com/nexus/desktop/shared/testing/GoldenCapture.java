package com.nexus.desktop.shared.testing;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares the golden images one screenshot test captures, by exact filename.
 *
 * <p>The declaration is the only claim {@link GoldenBaselines} accepts: an image counts as covered
 * because a running test says it captures that file, not because some source text mentions its name.
 * A capture helper can build its filenames by concatenation — the test still lists the exact
 * {@code light}/{@code dark} pairs it writes.
 *
 * <p>Only attaches to JUnit test methods. A claim on a method JUnit never runs, or on a
 * {@code @Disabled} test, is reported as uncovered rather than counted as coverage.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface GoldenCapture {

    /** Exact basenames, such as {@code "accounts-light.png"}, in the order the test writes them. */
    String[] value();
}
