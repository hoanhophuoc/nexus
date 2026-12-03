package com.nexus.desktop.admin;

import com.nexus.desktop.shared.testing.ComboPopupRows;
import com.nexus.desktop.shared.testing.FxWindow;
import com.nexus.desktop.shared.ui.I18n;
import com.nexus.desktop.shared.ui.Theme;
import javafx.scene.Parent;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TableView;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Locale;

import static com.nexus.desktop.shared.testing.FxThread.onFx;
import static com.nexus.desktop.shared.testing.FxThread.waitForFx;

/**
 * Pins the accounts screen's gender list to the popup it opens.
 *
 * <p>The list is the same four choices as registration but its popup follows a detail column that is
 * narrower inside the shell than when the workspace stands alone, so it is mounted at the shell's
 * 960 px minimum: the narrowest field the list is ever shown in. Both languages are checked, because
 * the Vietnamese rows are the longer ones and an ellipsis is what a plain item assertion misses.</p>
 */
class AccountsGenderPopupFxTest {
    private static final String BASE = "com.nexus.desktop.admin.i18n.messages";
    private static final String PASSWORD = "correct horse battery staple";

    @Test
    void genderListRowsFitInEnglish() throws Exception {
        assertGenderRowsFit(Locale.ENGLISH);
    }

    @Test
    void genderListRowsFitInVietnamese() throws Exception {
        assertGenderRowsFit(Locale.forLanguageTag("vi"));
    }

    private static void assertGenderRowsFit(Locale locale) throws Exception {
        try (FakeAdminServer server = new FakeAdminServer(); FxWindow window = FxWindow.open()) {
            window.theme().setTheme(Theme.LIGHT);
            I18n i18n = new I18n(BASE, locale);
            AdminAppContext context = onFx(() -> new AdminAppContext(window.stage(),
                    server.origin().toString(), window.theme(), i18n));
            try {
                context.activate(context.signIn("admin", PASSWORD.toCharArray()));
                Parent accounts = onFx(() -> AdminViewLoader.load(AdminViewLoader.ACCOUNTS,
                        new AccountsController(context), i18n));
                // The shell's minimum width: the detail column is as narrow as it gets here.
                window.show(accounts, 960, 720, AdminViewLoader::applyStylesheet);
                // A selected row is the state the form is reviewed in; until then the field is
                // disabled and empty, which is not the screen this list belongs to.
                waitForFx(() -> accounts.lookup("#accountsTable") instanceof TableView<?> table
                        && !table.getItems().isEmpty(), Duration.ofSeconds(10));
                onFx(() -> {
                    ((TableView<?>) accounts.lookup("#accountsTable")).getSelectionModel().select(0);
                    return true;
                });

                ComboBox<?> gender = (ComboBox<?>) onFx(() -> accounts.lookup("#genderField"));
                ComboPopupRows.assertRowsFit(gender, List.of(
                                i18n.get("admin.gender.female"),
                                i18n.get("admin.gender.male"),
                                i18n.get("admin.gender.other"),
                                i18n.get("admin.gender.undisclosed")),
                        "accounts screen's gender list");
            } finally {
                onFx(() -> {
                    context.close();
                    return true;
                });
            }
        }
    }
}
