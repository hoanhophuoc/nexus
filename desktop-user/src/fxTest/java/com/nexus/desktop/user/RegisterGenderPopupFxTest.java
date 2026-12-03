package com.nexus.desktop.user;

import com.nexus.desktop.shared.testing.ComboPopupRows;
import com.nexus.desktop.shared.testing.FxWindow;
import com.nexus.desktop.shared.ui.I18n;
import com.nexus.desktop.shared.ui.Theme;
import javafx.scene.Parent;
import javafx.scene.control.ComboBox;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

import static com.nexus.desktop.shared.testing.FxThread.onFx;

/**
 * Pins the registration screen's gender list to the popup it opens.
 *
 * <p>The popup takes the field's width, so the Vietnamese "Không muốn tiết lộ" is the longest string
 * the rows have to hold on the narrowest form in the product. The item list still carries the whole
 * label when the row is clipped, so this asserts what the popup draws and the width each row needs
 * against the width its cell was given, in both languages.</p>
 */
class RegisterGenderPopupFxTest {
    private static final String BASE = "com.nexus.desktop.user.i18n.messages";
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
        try (FakeChatServer server = new FakeChatServer(); FxWindow window = FxWindow.open()) {
            window.theme().setTheme(Theme.LIGHT);
            I18n i18n = new I18n(BASE, locale);
            UserAppContext context = new UserAppContext(window.stage(), server.origin().toString(),
                    false, null, window.theme(), i18n);
            try {
                // The registration screen is reached from the signed-in shell, and that is the state
                // whose field width this list has to fit.
                context.activate(context.signIn("alice", PASSWORD.toCharArray()));
                Parent register = onFx(() -> ViewLoader.load(ViewLoader.REGISTER,
                        new RegisterController(context, username -> { }, () -> { }), i18n));
                window.show(register, 560, 780, scene -> { });

                ComboBox<?> gender = (ComboBox<?>) onFx(() -> register.lookup("#genderField"));
                ComboPopupRows.assertRowsFit(gender, List.of(
                                i18n.get("register.gender.female"),
                                i18n.get("register.gender.male"),
                                i18n.get("register.gender.other"),
                                i18n.get("register.gender.undisclosed")),
                        "registration screen's gender list");
                // The screen selects the longest option by default, so the closed field is the one
                // a narrow form would visibly shorten.
                ComboPopupRows.assertClosedFieldShowsSelection(gender,
                        i18n.get("register.gender.undisclosed"),
                        "registration screen's gender field");
            } finally {
                onFx(() -> {
                    context.close();
                    return true;
                });
            }
        }
    }
}
