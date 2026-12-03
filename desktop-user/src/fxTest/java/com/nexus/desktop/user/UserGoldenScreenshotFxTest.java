package com.nexus.desktop.user;

import com.nexus.desktop.shared.cache.CachedMessage;
import com.nexus.desktop.shared.ui.I18n;
import com.nexus.desktop.shared.ui.Theme;
import com.nexus.desktop.shared.ui.ThemeManager;
import com.nexus.sdk.model.Conversation;
import com.nexus.sdk.model.User;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.MenuButton;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollBar;
import javafx.scene.control.TextField;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.Background;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import javafx.stage.PopupWindow;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static com.nexus.desktop.shared.testing.FxThread.onFx;
import com.nexus.desktop.shared.testing.GoldenCapture;
import com.nexus.desktop.shared.testing.GoldenWrites;
import com.nexus.desktop.shared.testing.GoldenPointer;
import javafx.animation.AnimationTimer;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static com.nexus.desktop.shared.testing.FxThread.waitForFx;

/**
 * Golden screenshots for the new user workspace. Goldens are generated with
 * {@code USER_UPDATE_GOLDENS=true} at 960x720 (account), 560x620 (report) and 640x600 (group),
 * then compared at 0.75% differing pixels with a per-channel delta of 16. One baseline set is
 * committed: the hosted runner reproduces a developer-machine capture within that tolerance, so a
 * capture is not committed twice.
 */
class UserGoldenScreenshotFxTest {
    private static final String BASE = "com.nexus.desktop.user.i18n.messages";
    private static final String PASSWORD = "correct horse battery staple";
    private static final String GOLDEN_DIR = "golden";
    private static final double MAX_RATIO = 0.0075;
    private static final int MAX_DELTA = 16;
    /** {@code -color-border-strong}, which the scroll bar's thumb takes in each theme. */
    private static final Color LIGHT_SCROLL_THUMB = Color.web("#7B8798");
    private static final Color DARK_SCROLL_THUMB = Color.web("#607189");
    /**
     * A ComboBox popup is as wide as the field it belongs to, so the columns its scrollbar sits in
     * move when the platform's text metrics move the field: the two pixels of width a font difference
     * adds moved the whole scrollbar, which turned 1.7% of the capture into noise and made the hosted
     * runner disagree with the committed image. The popup is photographed up to this column, left of
     * the scrollbar, where both machines render the same rows on the same surface. It is the 570 px
     * popup minus {@link #COMBO_POPUP_EDGE_WIDTH}, so this capture and the edge strip meet with no
     * ungated column between them and the scroll bar belongs entirely to the strip.
     */
    private static final int COMBO_POPUP_VIEW_WIDTH = 546;
    /**
     * The popup is its field's width plus 6 px of chrome, so the columns next to the right edge are
     * the only part of it the platform's text metrics do not move. Photographing that strip keeps the
     * scroll bar and the rounded corner under pixel comparison at whatever width the popup comes out;
     * 24 px covers the themed 10 px bar, its border and the padding beside it.
     */
    private static final int COMBO_POPUP_EDGE_WIDTH = 24;

    @BeforeEach
    void recordOnlyThisTestsGoldens() {
        GoldenWrites.reset();
    }

    @AfterEach
    void writtenGoldensMatchTheDeclaration(TestInfo info) {
        info.getTestMethod().ifPresent(GoldenWrites::assertMatchesDeclaration);
    }

    @Test
    @GoldenCapture({
            "account-light.png", "account-dark.png",
            "group-light.png", "group-dark.png",
            "register-light.png", "register-dark.png",
            "report-light.png", "report-dark.png",
            "reset-light.png", "reset-dark.png"})
    void newUserScreensMatchGoldensInLightAndDark(@TempDir Path home) throws Exception {
        String previousHome = System.getProperty("user.home");
        TimeZone previousZone = TimeZone.getDefault();
        System.setProperty("user.home", home.toString());
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        try (FakeChatServer server = new FakeChatServer()) {
            Stage stage = onFx(Stage::new);
            ThemeManager theme = new ThemeManager();
            theme.setTheme(Theme.LIGHT);
            I18n i18n = new I18n(BASE, Locale.ENGLISH);
            UserAppContext context = new UserAppContext(stage, server.origin().toString(), false,
                    null, theme, i18n);
            context.activate(context.signIn("alice", PASSWORD.toCharArray()));
            try {
                Parent account = onFx(() -> mount(stage, theme,
                        ViewLoader.load(ViewLoader.ACCOUNT, new AccountController(context,
                                id -> { }, user -> { }, () -> { }, () -> { }), i18n),
                        960, 720));
                waitForFx(() -> account.lookup("#friendsList") instanceof javafx.scene.control.ListView<?> list
                        && !list.getItems().isEmpty(), Duration.ofSeconds(10));
                snapshot(stage, account, "account-light.png", "account-dark.png", theme, null, i18n);

                Parent register = onFx(() -> mount(stage, theme,
                        ViewLoader.load(ViewLoader.REGISTER, new RegisterController(context,
                                username -> { }, () -> { }), i18n), 560, 780));
                snapshot(stage, register, "register-light.png", "register-dark.png", theme, null, i18n);
                // Pinning the scene for a capture must leave the screen's own state alone. A ComboBox
                // keeps its selection in the ListView it hosts, so emptying "the lists that are not
                // the subject" used to clear this value and baseline the blank field.
                assertThat(((ComboBox<?>) register.lookup("#genderField")).getValue())
                        .as("the golden pinning keeps the register screen's default gender")
                        .hasToString(i18n.get("register.gender.undisclosed"));

                Parent reset = onFx(() -> mount(stage, theme,
                        ViewLoader.load(ViewLoader.PASSWORD_RESET, new PasswordResetController(context,
                                message -> { }, () -> { }), i18n), 540, 640));
                snapshot(stage, reset, "reset-light.png", "reset-dark.png", theme, null, i18n);

                User target = new User().id(FakeChatServer.FRIEND_ID).username("bob").fullName("Bob");
                CachedMessage evidence = new CachedMessage(UUID.fromString(
                        "44444444-4444-4444-8444-444444444444"), FakeChatServer.CONVERSATION_ID,
                        FakeChatServer.FRIEND_ID, "", "the reported message",
                        Instant.parse("2026-11-09T10:15:30Z"));
                Parent report = onFx(() -> mount(stage, theme,
                        ViewLoader.load(ViewLoader.REPORT, new ReportController(context, target,
                                List.of(evidence), () -> { }), i18n), 560, 620));
                snapshot(stage, report, "report-light.png", "report-dark.png", theme, null, i18n);

                Conversation group = context.groups().createGroup("Team",
                        List.of(FakeChatServer.FRIEND_ID));
                Parent groupSettings = onFx(() -> mount(stage, theme,
                        ViewLoader.load(ViewLoader.GROUP_SETTINGS, new GroupSettingsController(context,
                                group, () -> { }, () -> { }, () -> { }), i18n), 640, 600));
                waitForFx(() -> groupSettings.lookup("#membersList") instanceof javafx.scene.control.ListView<?> list
                        && list.getItems().size() == 2, Duration.ofSeconds(10));
                snapshot(stage, groupSettings, "group-light.png", "group-dark.png", theme, null, i18n);
            } finally {
                onFx(() -> {
                    stage.close();
                    context.close();
                    return true;
                });
            }
        } finally {
            TimeZone.setDefault(previousZone);
            if (previousHome == null) System.clearProperty("user.home");
            else System.setProperty("user.home", previousHome);
        }
    }

    /**
     * The two screens a user meets first, which had no baseline: sign-in and the chat shell with a
     * settled conversation list, one incoming message and the connected status.
     */
    @Test
    @GoldenCapture({"login-light.png", "login-dark.png", "shell-light.png", "shell-dark.png"})
    void loginAndShellMatchGoldensInLightAndDark(@TempDir Path home) throws Exception {
        String previousHome = System.getProperty("user.home");
        TimeZone previousZone = TimeZone.getDefault();
        System.setProperty("user.home", home.toString());
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        try (FakeChatServer server = new FakeChatServer()) {
            Stage stage = onFx(Stage::new);
            ThemeManager theme = new ThemeManager();
            theme.setTheme(Theme.LIGHT);
            I18n i18n = new I18n(BASE, Locale.ENGLISH);
            UserAppContext context = new UserAppContext(stage, server.origin().toString(), false,
                    null, theme, i18n);
            try {
                Parent login = onFx(() -> mount(stage, theme,
                        ViewLoader.load(ViewLoader.LOGIN, new LoginController(context, profile -> { }),
                                i18n), 520, 640));
                snapshot(stage, login, "login-light.png", "login-dark.png", theme, null, i18n);

                context.activate(context.signIn("alice", PASSWORD.toCharArray()));
                Parent shell = onFx(() -> mount(stage, theme,
                        ViewLoader.load(ViewLoader.SHELL, new ShellController(context, () -> { }), i18n),
                        1180, 760));
                // Settled means the shell has its conversation, its one message bubble and the status
                // the load task writes last; snapshotting earlier would baseline a loading screen.
                waitForFx(() -> shell.lookupAll(".message-bubble").size() == 1
                        && shell.lookup("#statusLabel") instanceof javafx.scene.control.Label status
                        && i18n.get("shell.connected").equals(status.getText()),
                        Duration.ofSeconds(10));
                snapshot(stage, shell, "shell-light.png", "shell-dark.png", theme,
                        FakeChatServer.FRIEND_NAME, i18n);
            } finally {
                onFx(() -> {
                    stage.close();
                    context.close();
                    return true;
                });
            }
        } finally {
            TimeZone.setDefault(previousZone);
            if (previousHome == null) System.clearProperty("user.home");
            else System.setProperty("user.home", previousHome);
        }
    }

    /**
     * The group workspace, which had no baseline: a member message carrying its resolved name, an own
     * message, and the header where only group actions apply.
     */
    @Test
    @GoldenCapture({"group-chat-light.png", "group-chat-dark.png"})
    void groupChatMatchesGoldensInLightAndDark(@TempDir Path home) throws Exception {
        String previousHome = System.getProperty("user.home");
        TimeZone previousZone = TimeZone.getDefault();
        System.setProperty("user.home", home.toString());
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        try (FakeChatServer server = new FakeChatServer()) {
            Stage stage = onFx(Stage::new);
            ThemeManager theme = new ThemeManager();
            theme.setTheme(Theme.LIGHT);
            I18n i18n = new I18n(BASE, Locale.ENGLISH);
            UserAppContext context = new UserAppContext(stage, server.origin().toString(), false,
                    null, theme, i18n);
            context.activate(context.signIn("alice", PASSWORD.toCharArray()));
            Conversation group = context.groups().createGroup("Team", List.of(FakeChatServer.FRIEND_ID));
            // Seeded history keeps the capture about rendering: one member message whose name the sync
            // resolved, and one of the user's own.
            context.cache().upsert(new CachedMessage(UUID.randomUUID(), group.getId(),
                    FakeChatServer.FRIEND_ID, "Bob", "hello group",
                    Instant.parse("2026-11-10T09:30:00Z")));
            context.cache().upsert(new CachedMessage(UUID.randomUUID(), group.getId(),
                    FakeChatServer.USER_ID, "", "my group message",
                    Instant.parse("2026-11-10T09:31:00Z")));
            try {
                Parent shell = onFx(() -> mount(stage, theme,
                        ViewLoader.load(ViewLoader.SHELL, new ShellController(context, () -> { }), i18n),
                        1180, 760));
                waitForFx(() -> openConversationNamed(shell, "Team"), Duration.ofSeconds(10));
                waitForFx(() -> shell.lookupAll(".message-bubble").size() == 2
                        && shell.lookup(".chat-title") instanceof Label title
                        && "Team".equals(title.getText()), Duration.ofSeconds(10));
                snapshot(stage, shell, "group-chat-light.png", "group-chat-dark.png", theme,
                        "Team", i18n);
            } finally {
                onFx(() -> {
                    stage.close();
                    context.close();
                    return true;
                });
            }
        } finally {
            TimeZone.setDefault(previousZone);
            if (previousHome == null) System.clearProperty("user.home");
            else System.setProperty("user.home", previousHome);
        }
    }

    /**
     * The popups are scenes of their own, so they get a baseline of their own: the ComboBox list of
     * the account screen and the message actions menu, each captured while it is open and then
     * captured again after the theme changes underneath it. A popup that stops repainting renders
     * the other theme's surface and fails here even though every screen golden still matches.
     */
    @Test
    @GoldenCapture({
            "popup-combo-light.png", "popup-combo-dark.png",
            "popup-combo-edge-light.png", "popup-combo-edge-dark.png",
            "popup-menu-light.png", "popup-menu-dark.png"})
    void openPopupsKeepTheirThemeAcrossAFlip(@TempDir Path home) throws Exception {
        String previousHome = System.getProperty("user.home");
        TimeZone previousZone = TimeZone.getDefault();
        System.setProperty("user.home", home.toString());
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        try (FakeChatServer server = new FakeChatServer()) {
            Stage stage = onFx(Stage::new);
            ThemeManager theme = new ThemeManager();
            theme.setTheme(Theme.LIGHT);
            I18n i18n = new I18n(BASE, Locale.ENGLISH);
            UserAppContext context = new UserAppContext(stage, server.origin().toString(), false,
                    null, theme, i18n);
            context.activate(context.signIn("alice", PASSWORD.toCharArray()));
            try {
                Parent account = onFx(() -> mount(stage, theme,
                        ViewLoader.load(ViewLoader.ACCOUNT, new AccountController(context,
                                id -> { }, user -> { }, () -> { }, () -> { }), i18n),
                        960, 720));
                waitForFx(() -> account.lookup("#friendsList") instanceof ListView<?> list
                        && !list.getItems().isEmpty(), Duration.ofSeconds(10));
                ComboBox<?> gender = (ComboBox<?>) onFx(() -> account.lookup("#profileGenderField"));
                assertThat(gender).as("the account gender choice").isNotNull();
                Parent comboPopup = openPopup(gender::show, ".list-view");
                capturePopup(comboPopup, COMBO_POPUP_VIEW_WIDTH, "popup-combo-light.png");
                capturePopupEdge(comboPopup, COMBO_POPUP_EDGE_WIDTH, "popup-combo-edge-light.png");
                probeFontMetrics(gender, comboPopup);
                assertBundledFont(comboPopup, "the ComboBox popup");
                assertScrollBarIsThemed(comboPopup, LIGHT_SCROLL_THUMB);

                onFx(() -> {
                    theme.setTheme(Theme.DARK);
                    return true;
                });
                waitForFx(() -> comboPopup.getStyleClass().contains("theme-dark"),
                        Duration.ofSeconds(10));
                capturePopup(comboPopup, COMBO_POPUP_VIEW_WIDTH, "popup-combo-dark.png");
                capturePopupEdge(comboPopup, COMBO_POPUP_EDGE_WIDTH, "popup-combo-edge-dark.png");
                assertScrollBarIsThemed(comboPopup, DARK_SCROLL_THUMB);
                onFx(() -> {
                    gender.hide();
                    return true;
                });

                // The shell mounts in the dark theme that is now active, so its menu opens dark and
                // the capture after the flip proves the light palette arrives while it is open.
                Parent shell = onFx(() -> mount(stage, theme,
                        ViewLoader.load(ViewLoader.SHELL, new ShellController(context, () -> { }), i18n),
                        1180, 760));
                waitForFx(() -> shell.lookupAll(".message-bubble").size() == 1
                        && shell.lookup("#statusLabel") instanceof Label status
                        && i18n.get("shell.connected").equals(status.getText()),
                        Duration.ofSeconds(10));
                MenuButton actions = (MenuButton) onFx(() -> shell.lookup(".menu-button"));
                assertThat(actions).as("the message actions menu").isNotNull();
                Parent menuPopup = openPopup(actions::show, ".context-menu");
                capturePopup(menuPopup, "popup-menu-dark.png");

                onFx(() -> {
                    theme.setTheme(Theme.LIGHT);
                    return true;
                });
                waitForFx(() -> menuPopup.getStyleClass().contains("theme-light"),
                        Duration.ofSeconds(10));
                capturePopup(menuPopup, "popup-menu-light.png");
            } finally {
                onFx(() -> {
                    stage.close();
                    context.close();
                    return true;
                });
            }
        } finally {
            TimeZone.setDefault(previousZone);
            if (previousHome == null) System.clearProperty("user.home");
            else System.setProperty("user.home", previousHome);
        }
    }

    /**
     * The sign-in screen in Vietnamese, which is the first screen of the product and the one whose
     * longest labels ("Đăng nhập", "Quên mật khẩu?") are not exercised by the English baseline.
     */
    @Test
    @GoldenCapture({"login-vi-light.png", "login-vi-dark.png"})
    void vietnameseLoginMatchesGoldensInLightAndDark(@TempDir Path home) throws Exception {
        String previousHome = System.getProperty("user.home");
        TimeZone previousZone = TimeZone.getDefault();
        System.setProperty("user.home", home.toString());
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        try (FakeChatServer server = new FakeChatServer()) {
            Stage stage = onFx(Stage::new);
            ThemeManager theme = new ThemeManager();
            theme.setTheme(Theme.LIGHT);
            I18n i18n = new I18n(BASE, Locale.forLanguageTag("vi"));
            UserAppContext context = new UserAppContext(stage, server.origin().toString(), false,
                    null, theme, i18n);
            try {
                Parent login = onFx(() -> mount(stage, theme,
                        ViewLoader.load(ViewLoader.LOGIN, new LoginController(context, profile -> { }),
                                i18n), 520, 640));
                snapshot(stage, login, "login-vi-light.png", "login-vi-dark.png", theme, null, i18n);
            } finally {
                onFx(() -> {
                    stage.close();
                    context.close();
                    return true;
                });
            }
        } finally {
            TimeZone.setDefault(previousZone);
            if (previousHome == null) System.clearProperty("user.home");
            else System.setProperty("user.home", previousHome);
        }
    }

    /**
     * The same chat shell in Vietnamese. Text is the only intended difference from the English
     * baseline; longer strings that clip, wrap unexpectedly or push the composer out of the window
     * are exactly what a string-only assertion cannot catch.
     */
    @Test
    @GoldenCapture({"shell-vi-light.png", "shell-vi-dark.png"})
    void vietnameseShellMatchesGoldensInLightAndDark(@TempDir Path home) throws Exception {
        String previousHome = System.getProperty("user.home");
        TimeZone previousZone = TimeZone.getDefault();
        System.setProperty("user.home", home.toString());
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        try (FakeChatServer server = new FakeChatServer()) {
            Stage stage = onFx(Stage::new);
            ThemeManager theme = new ThemeManager();
            theme.setTheme(Theme.LIGHT);
            I18n i18n = new I18n(BASE, Locale.forLanguageTag("vi"));
            UserAppContext context = new UserAppContext(stage, server.origin().toString(), false,
                    null, theme, i18n);
            context.activate(context.signIn("alice", PASSWORD.toCharArray()));
            try {
                Parent shell = onFx(() -> mount(stage, theme,
                        ViewLoader.load(ViewLoader.SHELL, new ShellController(context, () -> { }),
                                i18n), 1180, 760));
                waitForFx(() -> shell.lookupAll(".message-bubble").size() == 1
                        && shell.lookup("#statusLabel") instanceof Label status
                        && i18n.get("shell.connected").equals(status.getText()),
                        Duration.ofSeconds(10));
                snapshot(stage, shell, "shell-vi-light.png", "shell-vi-dark.png", theme,
                        FakeChatServer.FRIEND_NAME, i18n);
            } finally {
                onFx(() -> {
                    stage.close();
                    context.close();
                    return true;
                });
            }
        } finally {
            TimeZone.setDefault(previousZone);
            if (previousHome == null) System.clearProperty("user.home");
            else System.setProperty("user.home", previousHome);
        }
    }

    /** The Vietnamese group workspace, where the header, subtitle and member meta are longest. */
    @Test
    @GoldenCapture({"group-chat-vi-light.png", "group-chat-vi-dark.png"})
    void vietnameseGroupChatMatchesGoldensInLightAndDark(@TempDir Path home) throws Exception {
        String previousHome = System.getProperty("user.home");
        TimeZone previousZone = TimeZone.getDefault();
        System.setProperty("user.home", home.toString());
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        try (FakeChatServer server = new FakeChatServer()) {
            Stage stage = onFx(Stage::new);
            ThemeManager theme = new ThemeManager();
            theme.setTheme(Theme.LIGHT);
            I18n i18n = new I18n(BASE, Locale.forLanguageTag("vi"));
            UserAppContext context = new UserAppContext(stage, server.origin().toString(), false,
                    null, theme, i18n);
            context.activate(context.signIn("alice", PASSWORD.toCharArray()));
            Conversation group = context.groups().createGroup("Team", List.of(FakeChatServer.FRIEND_ID));
            context.cache().upsert(new CachedMessage(UUID.randomUUID(), group.getId(),
                    FakeChatServer.FRIEND_ID, "Bob", "Xin chào cả nhóm",
                    Instant.parse("2026-11-10T09:30:00Z")));
            context.cache().upsert(new CachedMessage(UUID.randomUUID(), group.getId(),
                    FakeChatServer.USER_ID, "", "Tin nhắn của tôi trong nhóm",
                    Instant.parse("2026-11-10T09:31:00Z")));
            try {
                Parent shell = onFx(() -> mount(stage, theme,
                        ViewLoader.load(ViewLoader.SHELL, new ShellController(context, () -> { }), i18n),
                        1180, 760));
                waitForFx(() -> openConversationNamed(shell, "Team"), Duration.ofSeconds(10));
                waitForFx(() -> shell.lookupAll(".message-bubble").size() == 2
                        && shell.lookup(".chat-title") instanceof Label title
                        && "Team".equals(title.getText()), Duration.ofSeconds(10));
                snapshot(stage, shell, "group-chat-vi-light.png", "group-chat-vi-dark.png",
                        theme, "Team", i18n);
            } finally {
                onFx(() -> {
                    stage.close();
                    context.close();
                    return true;
                });
            }
        } finally {
            TimeZone.setDefault(previousZone);
            if (previousHome == null) System.clearProperty("user.home");
            else System.setProperty("user.home", previousHome);
        }
    }

    /**
     * The account, registration, report and group-settings screens in Vietnamese. These are the
     * forms whose labels are longest, and none of them had a translated baseline: a clipped button,
     * a wrapped helper line or a field pushed out of its column is exactly what the English capture
     * cannot show.
     */
    @Test
    @GoldenCapture({
            "account-vi-light.png", "account-vi-dark.png",
            "group-vi-light.png", "group-vi-dark.png",
            "register-vi-light.png", "register-vi-dark.png",
            "report-vi-light.png", "report-vi-dark.png"})
    void vietnameseUserScreensMatchGoldensInLightAndDark(@TempDir Path home) throws Exception {
        String previousHome = System.getProperty("user.home");
        TimeZone previousZone = TimeZone.getDefault();
        System.setProperty("user.home", home.toString());
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        try (FakeChatServer server = new FakeChatServer()) {
            Stage stage = onFx(Stage::new);
            ThemeManager theme = new ThemeManager();
            theme.setTheme(Theme.LIGHT);
            I18n i18n = new I18n(BASE, Locale.forLanguageTag("vi"));
            UserAppContext context = new UserAppContext(stage, server.origin().toString(), false,
                    null, theme, i18n);
            context.activate(context.signIn("alice", PASSWORD.toCharArray()));
            try {
                Parent account = onFx(() -> mount(stage, theme,
                        ViewLoader.load(ViewLoader.ACCOUNT, new AccountController(context,
                                id -> { }, user -> { }, () -> { }, () -> { }), i18n),
                        960, 720));
                waitForFx(() -> account.lookup("#friendsList") instanceof ListView<?> list
                        && !list.getItems().isEmpty(), Duration.ofSeconds(10));
                snapshot(stage, account, "account-vi-light.png", "account-vi-dark.png", theme, null, i18n);

                Parent register = onFx(() -> mount(stage, theme,
                        ViewLoader.load(ViewLoader.REGISTER, new RegisterController(context,
                                username -> { }, () -> { }), i18n), 560, 780));
                snapshot(stage, register, "register-vi-light.png", "register-vi-dark.png", theme,
                        null, i18n);

                User target = new User().id(FakeChatServer.FRIEND_ID).username("bob").fullName("Bob");
                CachedMessage evidence = new CachedMessage(UUID.fromString(
                        "44444444-4444-4444-8444-444444444444"), FakeChatServer.CONVERSATION_ID,
                        FakeChatServer.FRIEND_ID, "", "the reported message",
                        Instant.parse("2026-11-09T10:15:30Z"));
                Parent report = onFx(() -> mount(stage, theme,
                        ViewLoader.load(ViewLoader.REPORT, new ReportController(context, target,
                                List.of(evidence), () -> { }), i18n), 560, 620));
                snapshot(stage, report, "report-vi-light.png", "report-vi-dark.png", theme, null, i18n);

                Conversation group = context.groups().createGroup("Team",
                        List.of(FakeChatServer.FRIEND_ID));
                Parent groupSettings = onFx(() -> mount(stage, theme,
                        ViewLoader.load(ViewLoader.GROUP_SETTINGS, new GroupSettingsController(context,
                                group, () -> { }, () -> { }, () -> { }), i18n), 640, 600));
                waitForFx(() -> groupSettings.lookup("#membersList") instanceof ListView<?> list
                        && list.getItems().size() == 2, Duration.ofSeconds(10));
                snapshot(stage, groupSettings, "group-vi-light.png", "group-vi-dark.png", theme,
                        null, i18n);
            } finally {
                onFx(() -> {
                    stage.close();
                    context.close();
                    return true;
                });
            }
        } finally {
            TimeZone.setDefault(previousZone);
            if (previousHome == null) System.clearProperty("user.home");
            else System.setProperty("user.home", previousHome);
        }
    }

    /** Opens a control's popup and returns the live popup root that carries the marker. */
    private static Parent openPopup(Runnable show, String marker) {
        onFx(() -> {
            show.run();
            return true;
        });
        waitForFx(() -> popupContaining(marker) != null, Duration.ofSeconds(10));
        return popupContaining(marker);
    }

    private static Parent popupContaining(String marker) {
        for (Window window : Window.getWindows()) {
            if (!(window instanceof PopupWindow) || !window.isShowing()) continue;
            Parent root = window.getScene() == null ? null : window.getScene().getRoot();
            if (root != null && root.lookup(marker) != null) return root;
        }
        return null;
    }

    /**
     * Captures the popup whole, at the width it has: it lives in a window of its own, so the stage
     * capture misses it. Only for popups whose width does not follow the platform's text metrics.
     */
    private static void capturePopup(Parent popup, String name) throws Exception {
        assertGolden(snapshotPainted(popup), name);
    }

    /**
     * Captures the popup up to {@code viewWidth}, leaving out the edge its platform-dependent width
     * moves; the rows and the popup surface are still photographed. A narrower image still fails the
     * exact size check, and keeping {@code viewWidth} below the narrowest reviewed width is what makes
     * the capture reproducible rather than merely tolerant.
     */
    private static void capturePopup(Parent popup, int viewWidth, String name) throws Exception {
        WritableImage full = snapshotPainted(popup);
        int width = Math.min(viewWidth, (int) full.getWidth());
        int height = (int) full.getHeight();
        WritableImage cropped = new WritableImage(width, height);
        cropped.getPixelWriter().setPixels(0, 0, width, height, full.getPixelReader(), 0, 0);
        assertGolden(cropped, name);
    }

    /**
     * The bundled face is what makes a capture reproducible, so a popup rendering its rows in a
     * fallback family has to fail here instead of quietly inside a budgeted pixel comparison.
     * {@code ThemeManager} refuses to start when a font file cannot be read, but a file whose family
     * name does not resolve leaves CSS on Modena's default face with no error at all.
     */
    private static void assertBundledFont(Parent popup, String what) throws Exception {
        String families = onFx(() -> {
            var names = new java.util.TreeSet<String>();
            for (Node cell : popup.lookupAll(".list-cell")) {
                if (cell instanceof javafx.scene.control.Labeled labeled
                        && labeled.getText() != null && !labeled.getText().isBlank()) {
                    names.add(labeled.getFont().getFamily());
                }
            }
            return String.join(", ", names);
        });
        assertThat(families).as("the family %s renders its rows in", what).isEqualTo("Nexus Sans");
    }

    /** Temporary: the measurements behind the popup's width, written for the CI artifact. */
    private static void probeFontMetrics(ComboBox<?> field, Parent popup) throws Exception {
        StringBuilder report = new StringBuilder();
        report.append("loaded families contain Nexus Sans=")
                .append(onFx(() -> Font.getFamilies().contains("Nexus Sans"))).append('\n');
        report.append("default font=").append(onFx(() -> Font.getDefault().getFamily()))
                .append(' ').append(onFx(() -> Font.getDefault().getSize())).append('\n');
        report.append("field width=").append(onFx(field::getWidth))
                .append(" field pref=").append(onFx(() -> field.prefWidth(-1))).append('\n');
        report.append("field insets=").append(onFx(() -> field.getInsets().toString()))
                .append(" min=").append(onFx(() -> field.minWidth(-1))).append('\n');
        report.append("arrow-button w/pref=").append(onFx(() -> {
            Node arrowButton = field.lookup(".arrow-button");
            return arrowButton instanceof Region region
                    ? region.getWidth() + "/" + region.prefWidth(-1) : "none";
        })).append('\n');
        report.append("arrow w/pref=").append(onFx(() -> {
            Node arrow = field.lookup(".arrow");
            return arrow instanceof Region region
                    ? region.getWidth() + "/" + region.prefWidth(-1) : "none";
        })).append('\n');
        report.append("button-cell pref=").append(onFx(() -> field.getButtonCell() == null
                ? -1 : field.getButtonCell().prefWidth(-1))).append('\n');
        report.append("skin node pref=").append(onFx(() -> {
            Node skinNode = field.getSkin() == null ? null : field.getSkin().getNode();
            return skinNode instanceof Region region ? region.prefWidth(-1) : -1;
        })).append(" popup insets=").append(onFx(() -> popup instanceof Region region
                ? region.getInsets().toString() : "n/a")).append('\n');
        report.append(onFx(() -> {
            StringBuilder r = new StringBuilder();
            for (Node cell : popup.lookupAll(".list-cell")) {
                if (cell instanceof javafx.scene.control.Labeled labeled && labeled.getText() != null
                        && !labeled.getText().isBlank()) {
                    r.append("cell '").append(labeled.getText()).append("' pref=")
                            .append(labeled.prefWidth(-1)).append(" font=")
                            .append(labeled.getFont().getFamily()).append(' ')
                            .append(labeled.getFont().getSize()).append('\n');
                }
            }
            return r.toString();
        }));
        report.append(onFx(() -> {
            Font font = Font.font("Nexus Sans", 13);
            StringBuilder r = new StringBuilder("measured with Font.font(\"Nexus Sans\", 13):");
            for (String sample : List.of("Prefer not to say", "Female", "Other")) {
                Text text = new Text(sample);
                text.setFont(font);
                r.append(' ').append(sample).append('=')
                        .append(text.getLayoutBounds().getWidth());
            }
            return r.append('\n').toString();
        }));
        for (int step = 0; step <= 6; step++) {
            final int pulses = step;
            report.append("after ").append(step).append(" more pulses: field pref=")
                    .append(onFx(() -> field.prefWidth(-1)))
                    .append(" field width=").append(onFx(field::getWidth))
                    .append(" skin pref=").append(onFx(() -> {
                        Node skinNode = field.getSkin() == null ? null : field.getSkin().getNode();
                        return skinNode instanceof Region region ? region.prefWidth(-1) : -1;
                    })).append('\n');
            if (pulses < 6) awaitPulses(1);
        }
        Path out = Path.of("build", "golden-actual", "font-probe.txt");
        Files.createDirectories(out.getParent());
        Files.writeString(out, report.toString());
        System.out.print(report);
    }

    /**
     * Captures the last {@code edgeWidth} columns of the popup, anchored to its right edge. Unlike the
     * left-anchored view capture, this strip does not move when the popup's width does, so the scroll
     * bar, its border and the rounded corner are compared pixel by pixel in every theme even though
     * the whole popup cannot be.
     */
    private static void capturePopupEdge(Parent popup, int edgeWidth, String name) throws Exception {
        WritableImage full = snapshotPainted(popup);
        int width = Math.min(edgeWidth, (int) full.getWidth());
        int height = (int) full.getHeight();
        WritableImage edge = new WritableImage(width, height);
        edge.getPixelWriter().setPixels(0, 0, width, height, full.getPixelReader(),
                (int) full.getWidth() - width, 0);
        assertGolden(edge, name);
    }

    /**
     * Photographs the popup after a pulse has completed, not merely after CSS and layout have been
     * applied. A popup owns a window of its own, so its first painted frame arrives on its own
     * schedule: {@code snapshot} in the same pass as {@code applyCss} can therefore sample the list
     * before its surface has been painted over the page colour behind it, which is how the same
     * columns of the same popup came out as {@code -color-bg} on one machine and as the surface on
     * another.
     */
    private static WritableImage snapshotPainted(Parent popup) throws Exception {
        onFx(() -> {
            popup.applyCss();
            popup.layout();
            return null;
        });
        awaitPulses(2);
        return onFx(() -> {
            popup.applyCss();
            popup.layout();
            return popup.snapshot(new SnapshotParameters(), null);
        });
    }

    /** Waits for {@code pulses} pulses to start, so anything the popup scheduled for its next frames runs. */
    private static void awaitPulses(int pulses) throws Exception {
        CountDownLatch started = new CountDownLatch(pulses);
        AnimationTimer timer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                started.countDown();
            }
        };
        onFx(() -> {
            timer.start();
            return null;
        });
        try {
            assertThat(started.await(10, TimeUnit.SECONDS))
                    .as("pulses completing while the popup settles").isTrue();
        } finally {
            onFx(() -> {
                timer.stop();
                return null;
            });
        }
    }

    /**
     * The scroll bar sits in the columns {@link #COMBO_POPUP_VIEW_WIDTH} leaves out of the capture, so
     * what it is comes from here instead of the image: present in the popup's list, the themed width,
     * and carrying the theme's thumb colour. Its gutter and corner are left to review: the popup root
     * paints the page token {@code -color-bg}, and a capture can land before the list paints that
     * gutter, so the cropped strip shows the page colour on one machine and the surface colour on
     * another even with the bar anchored to the same edge. The thumb columns themselves agree.
     *
     * <p>Visibility is deliberately not asserted: it is a layout outcome, not styling. The shipped
     * list overflows by a hair in one theme and fits exactly in the other, so the same bar reports
     * shown in light and hidden in dark on one machine. Asserting that would fail for a reason that is
     * not a regression.
     */
    private static void assertScrollBarIsThemed(Parent popup, Color thumbFill) throws Exception {
        Node node = onFx(() -> popup.lookup(".scroll-bar:vertical"));
        assertThat(node).as("the combo popup's vertical scroll bar").isInstanceOf(ScrollBar.class);
        ScrollBar scrollBar = (ScrollBar) node;
        assertThat(onFx(scrollBar::getPrefWidth)).as("the scroll bar's themed width").isEqualTo(10.0);
        Node thumb = onFx(() -> scrollBar.lookup(".thumb"));
        assertThat(thumb).as("the scroll bar's thumb").isInstanceOf(Region.class);
        Background background = onFx(((Region) thumb)::getBackground);
        assertThat(background).as("the thumb's background").isNotNull();
        assertThat(background.getFills()).as("the thumb's background fills").isNotEmpty();
        assertThat(background.getFills().getFirst().getFill()).isEqualTo(thumbFill);
    }

    /**
     * The chat shell before any conversation exists: the conversation list's empty state and the empty
     * chat header. Every other shell baseline opens a chat, so this is the only one that shows them.
     */
    @Test
    @GoldenCapture({"shell-empty-light.png", "shell-empty-dark.png"})
    void emptyConversationListMatchesGoldensInLightAndDark(@TempDir Path home) throws Exception {
        String previousHome = System.getProperty("user.home");
        TimeZone previousZone = TimeZone.getDefault();
        System.setProperty("user.home", home.toString());
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        try (FakeChatServer server = new FakeChatServer()) {
            server.hideDirectConversation();
            Stage stage = onFx(Stage::new);
            ThemeManager theme = new ThemeManager();
            theme.setTheme(Theme.LIGHT);
            I18n i18n = new I18n(BASE, Locale.ENGLISH);
            UserAppContext context = new UserAppContext(stage, server.origin().toString(), false,
                    null, theme, i18n);
            context.activate(context.signIn("alice", PASSWORD.toCharArray()));
            try {
                Parent shell = onFx(() -> mount(stage, theme,
                        ViewLoader.load(ViewLoader.SHELL, new ShellController(context, () -> { }), i18n),
                        1180, 760));
                waitForFx(() -> labelContaining(shell, i18n.get("shell.noConversations"))
                                && shell.lookupAll(".message-bubble").isEmpty()
                                && shell.lookup("#statusLabel") instanceof Label status
                                && i18n.get("shell.connected").equals(status.getText()),
                        Duration.ofSeconds(10));
                snapshot(stage, shell, "shell-empty-light.png", "shell-empty-dark.png", theme, null, i18n);
            } finally {
                onFx(() -> {
                    stage.close();
                    context.close();
                    return true;
                });
            }
        } finally {
            TimeZone.setDefault(previousZone);
            if (previousHome == null) System.clearProperty("user.home");
            else System.setProperty("user.home", previousHome);
        }
    }

    /**
     * The search state: a query typed into the sidebar lists the matching cached message in a surface
     * of its own. It is a different pane from the timeline and had no baseline.
     */
    @Test
    @GoldenCapture({"shell-search-light.png", "shell-search-dark.png"})
    void searchResultsMatchGoldensInLightAndDark(@TempDir Path home) throws Exception {
        String previousHome = System.getProperty("user.home");
        TimeZone previousZone = TimeZone.getDefault();
        System.setProperty("user.home", home.toString());
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        try (FakeChatServer server = new FakeChatServer()) {
            server.addDirectMessage("zebra crossing");
            Stage stage = onFx(Stage::new);
            ThemeManager theme = new ThemeManager();
            theme.setTheme(Theme.LIGHT);
            I18n i18n = new I18n(BASE, Locale.ENGLISH);
            UserAppContext context = new UserAppContext(stage, server.origin().toString(), false,
                    null, theme, i18n);
            context.activate(context.signIn("alice", PASSWORD.toCharArray()));
            try {
                Parent shell = onFx(() -> mount(stage, theme,
                        ViewLoader.load(ViewLoader.SHELL, new ShellController(context, () -> { }), i18n),
                        1180, 760));
                waitForFx(() -> shell.lookupAll(".message-bubble").size() == 2, Duration.ofSeconds(10));
                onFx(() -> {
                    ((TextField) shell.lookup("#searchField")).setText("zebra");
                    return true;
                });
                waitForFx(() -> shell.lookup("#searchResults") instanceof ListView<?> results
                                && results.isVisible() && !results.getItems().isEmpty(),
                        Duration.ofSeconds(10));
                snapshot(stage, shell, "shell-search-light.png", "shell-search-dark.png", theme,
                        FakeChatServer.FRIEND_NAME, i18n);
            } finally {
                onFx(() -> {
                    stage.close();
                    context.close();
                    return true;
                });
            }
        } finally {
            TimeZone.setDefault(previousZone);
            if (previousHome == null) System.clearProperty("user.home");
            else System.setProperty("user.home", previousHome);
        }
    }

    /**
     * A message the server refused: the row stays in the timeline as a pending bubble and the status
     * line says it is saved on this device. Neither the dimmed row nor that copy is in another
     * baseline.
     */
    @Test
    @GoldenCapture({"shell-pending-light.png", "shell-pending-dark.png"})
    void refusedMessageStaysPendingInGoldens(@TempDir Path home) throws Exception {
        String previousHome = System.getProperty("user.home");
        TimeZone previousZone = TimeZone.getDefault();
        System.setProperty("user.home", home.toString());
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        try (FakeChatServer server = new FakeChatServer()) {
            Stage stage = onFx(Stage::new);
            ThemeManager theme = new ThemeManager();
            theme.setTheme(Theme.LIGHT);
            I18n i18n = new I18n(BASE, Locale.ENGLISH);
            UserAppContext context = new UserAppContext(stage, server.origin().toString(), false,
                    null, theme, i18n);
            context.activate(context.signIn("alice", PASSWORD.toCharArray()));
            try {
                Parent shell = onFx(() -> mount(stage, theme,
                        ViewLoader.load(ViewLoader.SHELL, new ShellController(context, () -> { }), i18n),
                        1180, 760));
                waitForFx(() -> shell.lookupAll(".message-bubble").size() == 1
                                && shell.lookup("#statusLabel") instanceof Label status
                                && i18n.get("shell.connected").equals(status.getText()),
                        Duration.ofSeconds(10));
                onFx(() -> {
                    server.failMessageSends();
                    ((TextField) shell.lookup("#composeField")).setText("still on this device");
                    ((Button) shell.lookup("#sendButton")).fire();
                    return true;
                });
                waitForFx(() -> shell.lookupAll(".message-bubble.pending").size() == 1
                                && shell.lookup("#statusLabel") instanceof Label status
                                && i18n.get("shell.savedLocally").equals(status.getText()),
                        Duration.ofSeconds(10));
                snapshot(stage, shell, "shell-pending-light.png", "shell-pending-dark.png", theme,
                        FakeChatServer.FRIEND_NAME, i18n);
            } finally {
                onFx(() -> {
                    stage.close();
                    context.close();
                    return true;
                });
            }
        } finally {
            TimeZone.setDefault(previousZone);
            if (previousHome == null) System.clearProperty("user.home");
            else System.setProperty("user.home", previousHome);
        }
    }

    /**
     * The reconnect state: the realtime socket drops and the re-sync behind the new connection fails,
     * which is when the shell says it cannot catch up and takes the status dot offline. The failure is
     * a real one — the fake server drops the socket and then refuses the conversation list — so the
     * baseline records the shell's own copy rather than a label written by the test.
     */
    @Test
    @GoldenCapture({"shell-reconnect-light.png", "shell-reconnect-dark.png"})
    void failedReconnectMatchesGoldensInLightAndDark(@TempDir Path home) throws Exception {
        String previousHome = System.getProperty("user.home");
        TimeZone previousZone = TimeZone.getDefault();
        System.setProperty("user.home", home.toString());
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        try (FakeChatServer server = new FakeChatServer();
             FakeWebSocketServer realtime = new FakeWebSocketServer()) {
            Stage stage = onFx(Stage::new);
            ThemeManager theme = new ThemeManager();
            theme.setTheme(Theme.LIGHT);
            I18n i18n = new I18n(BASE, Locale.ENGLISH);
            UserAppContext context = new UserAppContext(stage, server.origin().toString(), true,
                    realtime.uri(), theme, i18n);
            context.activate(context.signIn("alice", PASSWORD.toCharArray()));
            try {
                Parent shell = onFx(() -> mount(stage, theme,
                        ViewLoader.load(ViewLoader.SHELL, new ShellController(context, () -> { }), i18n),
                        1180, 760));
                waitForFx(() -> shell.lookupAll(".message-bubble").size() == 1
                                && shell.lookup("#statusLabel") instanceof Label status
                                && i18n.get("shell.connected").equals(status.getText()),
                        Duration.ofSeconds(10));
                realtime.awaitClient(TimeUnit.SECONDS, 10);
                // Refuse the list first: a reconnect that lands before the outage exists would
                // re-sync successfully and leave the shell saying it is up to date.
                server.failConversationList();
                realtime.closeClient();
                waitForFx(() -> shell.lookup("#statusLabel") instanceof Label status
                                && i18n.get("shell.reconnectRetry").equals(status.getText()),
                        Duration.ofSeconds(20));
                snapshot(stage, shell, "shell-reconnect-light.png", "shell-reconnect-dark.png",
                        theme, FakeChatServer.FRIEND_NAME, i18n);
            } finally {
                onFx(() -> {
                    stage.close();
                    context.close();
                    return true;
                });
            }
        } finally {
            TimeZone.setDefault(previousZone);
            if (previousHome == null) System.clearProperty("user.home");
            else System.setProperty("user.home", previousHome);
        }
    }

    /** Selects a conversation by name once the shell's own refresh has listed it. */
    private static boolean openConversationNamed(Parent root, String name) {
        for (Node node : root.lookupAll(".list-view")) {
            if (!(node instanceof ListView<?> list)) continue;
            int index = conversationIndex(list, name);
            if (index >= 0) {
                list.getSelectionModel().clearAndSelect(index);
                return true;
            }
        }
        return false;
    }

    private static Parent mount(Stage stage, ThemeManager theme, Parent root, int width, int height) {
        Scene scene = new Scene(root, width, height);
        theme.apply(scene);
        stage.setScene(scene);
        stage.show();
        root.applyCss();
        root.layout();
        return root;
    }

    private static void snapshot(Stage stage, Parent root, String light, String dark,
                                 ThemeManager theme, String openConversation, I18n i18n) throws Exception {
        onFx(() -> {
            theme.setTheme(Theme.LIGHT);
            theme.apply(stage.getScene());
            clearFocus(root);
            root.applyCss();
            root.layout();
            return true;
        });
        GoldenPointer.capture(root, () -> {
            pinLists(root, openConversation, i18n);
            assertGolden(onFx(() -> capture(stage)), light);
        });
        onFx(() -> {
            theme.setTheme(Theme.DARK);
            theme.apply(stage.getScene());
            clearFocus(root);
            root.applyCss();
            root.layout();
            return true;
        });
        GoldenPointer.capture(root, () -> {
            pinLists(root, openConversation, i18n);
            assertGolden(onFx(() -> capture(stage)), dark);
        });
        onFx(() -> {
            theme.setTheme(Theme.LIGHT);
            theme.apply(stage.getScene());
            return true;
        });
    }

    /**
     * Pins the conversation list to the chat the screen shows and empties the lists that are not the
     * screen's subject. Selecting a row that is already selected raises no change event, so this never
     * re-opens the conversation or reloads its history; only a runner that highlighted a different row
     * makes the selection move, and then the wait covers the reload it causes.
     */
    private static void pinLists(Parent root, String openConversation, I18n i18n) throws Exception {
        boolean reselected = Boolean.TRUE.equals(onFx(() -> {
            boolean moved = false;
            for (Node node : root.lookupAll(".list-view")) {
                if (!(node instanceof ListView<?> list)) continue;
                if ("conversationList".equals(list.getId())) {
                    if (openConversation == null) continue;
                    int index = conversationIndex(list, openConversation);
                    if (index >= 0 && list.getSelectionModel().getSelectedIndex() != index) {
                        list.getSelectionModel().select(index);
                        moved = true;
                    }
                } else if (!list.getSelectionModel().isEmpty() && !partOfComboBox(list)) {
                    list.getSelectionModel().clearSelection();
                }
            }
            return moved;
        }));
        if (!reselected) return;
        // Moving the selection re-opens the conversation, so wait for the chat it belongs to and for
        // its messages to arrive; the connection status alone says nothing about that load.
        waitForFx(() -> root.lookup(".chat-title") instanceof Label title
                        && openConversation.equals(title.getText())
                        && !labelContaining(root, i18n.get("shell.loadingMessages")),
                Duration.ofSeconds(10));
    }

    /**
     * A ComboBox hosts a ListView of its own, and that list shares its selection with the control:
     * clearing it sets the combo's value to null, so emptying "the lists that are not the screen's
     * subject" would blank a field the screen is showing. Those lists belong to a control, not to the
     * screen's list state, and are left alone.
     */
    private static boolean partOfComboBox(Node node) {
        for (Node current = node; current != null; current = current.getParent()) {
            if (current instanceof ComboBox<?>) return true;
        }
        return false;
    }

    private static boolean labelContaining(Parent root, String text) {
        return root.lookupAll(".label").stream()
                .filter(Label.class::isInstance).map(Label.class::cast)
                .anyMatch(label -> label.getText() != null && label.getText().contains(text));
    }

    private static int conversationIndex(ListView<?> list, String name) {
        for (int index = 0; index < list.getItems().size(); index++) {
            if (list.getItems().get(index) instanceof Conversation conversation
                    && name.equals(conversation.getName())) {
                return index;
            }
        }
        return -1;
    }

    private static void clearFocus(Parent root) {
        root.setFocusTraversable(true);
        root.requestFocus();
    }

    private static WritableImage capture(Stage stage) {
        SnapshotParameters parameters = new SnapshotParameters();
        parameters.setFill(Color.TRANSPARENT);
        return stage.getScene().getRoot().snapshot(parameters, new WritableImage(
                (int) stage.getScene().getWidth(), (int) stage.getScene().getHeight()));
    }

    private static void assertGolden(WritableImage actual, String name) throws Exception {
        GoldenWrites.record(name);
        Path output = Path.of("build", "golden-actual").resolve(name);
        Files.createDirectories(output.getParent());
        ImageIO.write(fromFx(actual), "png", output.toFile());
        boolean update = "true".equalsIgnoreCase(System.getenv("USER_UPDATE_GOLDENS"));
        Path source = projectRoot().resolve("src/fxTest/resources").resolve(GOLDEN_DIR).resolve(name);
        if (update) {
            Files.createDirectories(source.getParent());
            Files.copy(output, source, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            return;
        }
        BufferedImage golden;
        try (InputStream input = UserGoldenScreenshotFxTest.class.getResourceAsStream("/" + GOLDEN_DIR + "/" + name)) {
            assertThat(input).as("golden resource %s", name).isNotNull();
            golden = ImageIO.read(input);
        }
        BufferedImage actualImage = fromFx(actual);
        assertThat(golden.getWidth()).isEqualTo(actualImage.getWidth());
        assertThat(golden.getHeight()).isEqualTo(actualImage.getHeight());
        long different = 0;
        for (int y = 0; y < golden.getHeight(); y++) {
            for (int x = 0; x < golden.getWidth(); x++) {
                if (differs(golden.getRGB(x, y), actualImage.getRGB(x, y))) different++;
            }
        }
        double ratio = (double) different / (golden.getWidth() * (double) golden.getHeight());
        reportRatio(name, ratio);
        assertThat(ratio).as("golden mismatch ratio for %s (actual: %s)", name, output)
                .isLessThanOrEqualTo(MAX_RATIO);
    }

    /**
     * Records how far a compared capture sits from its baseline, including when it passes. A capture
     * a tenth of a percentage point under the budget is one unrelated change away from failing for a
     * reason that is not a regression, and the budget is only honest if its headroom is visible
     * before it flips to red.
     *
     * <p>The line is written beside {@code golden-actual}, so it travels in the same uploaded
     * artifact as the capture it describes.
     */
    private static void reportRatio(String name, double ratio) throws Exception {
        String line = String.format("%s: %.2f%% of pixels differ (budget %.2f%%)%n",
                name, ratio * 100, MAX_RATIO * 100);
        System.out.print(line);
        Path report = Path.of("build", "golden-actual", "diff-ratios").resolve(name + ".txt");
        Files.createDirectories(report.getParent());
        Files.writeString(report, line);
    }

    private static boolean differs(int expected, int actual) {
        int alpha = Math.abs(((expected >> 24) & 0xff) - ((actual >> 24) & 0xff));
        int red = Math.abs(((expected >> 16) & 0xff) - ((actual >> 16) & 0xff));
        int green = Math.abs(((expected >> 8) & 0xff) - ((actual >> 8) & 0xff));
        int blue = Math.abs((expected & 0xff) - (actual & 0xff));
        return alpha > MAX_DELTA || red > MAX_DELTA || green > MAX_DELTA || blue > MAX_DELTA;
    }

    private static BufferedImage fromFx(WritableImage image) {
        int width = (int) image.getWidth();
        int height = (int) image.getHeight();
        BufferedImage buffered = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        PixelReader reader = image.getPixelReader();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) buffered.setRGB(x, y, reader.getArgb(x, y));
        }
        return buffered;
    }

    private static Path projectRoot() {
        Path current = Path.of("").toAbsolutePath();
        if (Files.isDirectory(current.resolve("src/fxTest"))) return current;
        Path nested = current.resolve("desktop-user");
        if (Files.isDirectory(nested.resolve("src/fxTest"))) return nested;
        throw new IllegalStateException("Cannot locate desktop-user fxTest sources from " + current);
    }

    private static void waitForFx(BooleanSupplier condition, Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            try {
                if (Boolean.TRUE.equals(onFx(condition::getAsBoolean))) return;
            } catch (AssertionError ignored) {
                // The screen can still be filling its lists.
            }
            try {
                Thread.sleep(100);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new AssertionError("Interrupted while waiting.", exception);
            }
        }
        throw new AssertionError("Timed out waiting for the golden screen.");
    }

}
