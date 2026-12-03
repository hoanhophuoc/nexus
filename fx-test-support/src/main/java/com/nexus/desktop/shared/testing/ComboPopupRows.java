package com.nexus.desktop.shared.testing;

import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Labeled;
import javafx.scene.layout.Region;
import javafx.scene.text.Text;
import javafx.stage.PopupWindow;
import javafx.stage.Window;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static com.nexus.desktop.shared.testing.FxThread.onFx;
import static com.nexus.desktop.shared.testing.FxThread.waitForFx;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins what a ComboBox popup actually draws, not just what its items hold.
 *
 * <p>A popup is laid out at its field's width, and JavaFX widens it to the widest row when a label
 * does not fit, so a translation longer than the field, or a field narrowed below its rows, is the
 * case that matters — and a {@code getItems()} assertion would still pass, because the item still
 * carries the whole string. These checks read the popup's own cells after it
 * is shown: the row order and text the items produce, the text the skin ended up drawing (an
 * ellipsis is a different string), the width each row needs against the width its cell was given,
 * and that width against the field, since JavaFX otherwise grows the popup to the widest row.</p>
 */
public final class ComboPopupRows {
    /**
     * The popup is its field's laid-out width plus this much chrome, three pixels either side. The
     * bound is on the field's width rather than on its own because JavaFX widens the popup to the
     * widest row when the rows do not fit, which would otherwise let a longer label through
     * unnoticed: the popup would no longer be the field's width, and the screens' goldens assume it
     * is.
     */
    private static final double POPUP_CHROME = 6;

    private ComboPopupRows() {
    }

    /**
     * Shows {@code combo}'s popup and asserts every row carries {@code expectedLabels} in order,
     * draws that text without an ellipsis, fits inside the cell width it was laid out at, and leaves
     * the popup no wider than the field it belongs to.
     *
     * @param what names the screen and list in failure messages
     */
    public static void assertRowsFit(ComboBox<?> combo, List<String> expectedLabels, String what) {
        assertThat(combo).as("the %s", what).isNotNull();
        onFx(() -> {
            combo.show();
            return true;
        });
        double fieldWidth = onFx(combo::getWidth);
        List<Row> rows;
        try {
            waitForFx(() -> popupFor(combo) != null
                    && rowsOf(popupFor(combo)).size() == expectedLabels.size()
                    && rowsOf(popupFor(combo)).stream().allMatch(row -> row.width() > 0),
                    Duration.ofSeconds(10));
            rows = onFx(() -> rowsOf(popupFor(combo)));
        } finally {
            onFx(() -> {
                combo.hide();
                return true;
            });
        }

        assertThat(rows).as("the rows %s shows", what).hasSize(expectedLabels.size());
        assertThat(rows.stream().map(Row::label).toList())
                .as("the labels %s lists, in order", what)
                .containsExactlyElementsOf(expectedLabels);
        for (Row row : rows) {
            assertThat(row.drawn())
                    .as("the text %s draws for \"%s\"; an ellipsis means the row is clipped",
                            what, row.label())
                    .isEqualTo(row.label());
            assertThat(row.needed())
                    .as("the width \"%s\" needs on %s against the width its cell was given",
                            row.label(), what)
                    .isLessThanOrEqualTo(row.width() + 0.5);
        }
        Row widest = rows.stream().max(Comparator.comparingDouble(Row::needed)).orElseThrow();
        assertThat(widest.width())
                .as("the popup row width on %s against its field, for \"%s\" (the longest row): the "
                                + "popup must stay its field's width instead of growing with a "
                                + "longer label",
                        what, widest.label())
                .isLessThanOrEqualTo(fieldWidth + POPUP_CHROME);
    }

    /**
     * Asserts the label the closed field draws for its selected value is that label, whole.
     *
     * <p>The popup grows to its widest row, so it is the closed field — the one the user reads
     * without opening anything — that a value longer than the field actually shortens. A field too
     * narrow draws an ellipsis, which is a different string from the label the converter supplied.</p>
     *
     * @param what names the screen and field in failure messages
     */
    public static void assertClosedFieldShowsSelection(ComboBox<?> combo, String expectedLabel,
                                                       String what) {
        assertThat(combo).as("the %s", what).isNotNull();
        waitForFx(() -> closedFieldText(combo) != null, Duration.ofSeconds(10));
        // The button cell redraws its label in a layout pass, so a value changed after the scene was
        // laid out is not on screen until one runs.
        String drawn = onFx(() -> {
            combo.applyCss();
            combo.layout();
            return closedFieldText(combo);
        });
        assertThat(drawn)
                .as("the label the closed %s draws for its selected value; an ellipsis means the "
                                + "field is narrower than its value",
                        what)
                .isEqualTo(expectedLabel);
    }

    /** The text the field's own button cell drew, which is what a closed ComboBox shows. */
    private static String closedFieldText(ComboBox<?> combo) {
        if (!(combo.lookup(".list-cell") instanceof Labeled labeled)) return null;
        Node drawn = labeled.lookup(".text");
        return drawn instanceof Text text ? text.getText() : null;
    }

    /** The popup this ComboBox opened, found by ownership and by the list it contains. */
    private static Parent popupFor(ComboBox<?> combo) {
        Window owner = combo.getScene() == null ? null : combo.getScene().getWindow();
        for (Window window : Window.getWindows()) {
            if (!(window instanceof PopupWindow popup) || !window.isShowing()) continue;
            if (owner != null && popup.getOwnerWindow() != owner) continue;
            Parent root = window.getScene() == null ? null : window.getScene().getRoot();
            if (root != null && root.lookup(".list-view") != null) return root;
        }
        return null;
    }

    /** The popup's rows, top to bottom, as the skin has laid them out. */
    private static List<Row> rowsOf(Parent popup) {
        if (popup == null) return List.of();
        popup.applyCss();
        popup.layout();
        List<Region> cells = new ArrayList<>();
        for (Node node : popup.lookupAll(".list-cell")) {
            if (node instanceof Labeled labeled && labeled.getText() != null
                    && !labeled.getText().isBlank() && node instanceof Region region) {
                cells.add(region);
            }
        }
        cells.sort(Comparator.comparingDouble(Region::getLayoutY));
        List<Row> rows = new ArrayList<>(cells.size());
        for (Region cell : cells) {
            Labeled labeled = (Labeled) cell;
            Node drawn = cell.lookup(".text");
            rows.add(new Row(labeled.getText(),
                    drawn instanceof Text text ? text.getText() : null,
                    cell.prefWidth(-1),
                    cell.getWidth()));
        }
        return rows;
    }

    /** One popup row: its item's label, the string its skin drew, and the two widths that matter. */
    private record Row(String label, String drawn, double needed, double width) {
    }
}
