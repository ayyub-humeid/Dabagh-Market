package com.supermarket.controller;

import com.supermarket.service.BusinessException;
import com.supermarket.service.LoginService;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.sql.SQLException;

/**
 * The first screen: creates the owner account on first run, afterwards signs in. A forgotten
 * password is replaced with the recovery code.
 */
public final class LoginView {

    @FunctionalInterface
    private interface Step {
        void run() throws SQLException;
    }

    private final LoginService service;
    private final Runnable signedIn;
    private final VBox box = new VBox(8);
    private final Label message = new Label();
    private final StackPane root = new StackPane(box);

    public LoginView(LoginService service, Runnable signedIn) throws SQLException {
        this.service = service;
        this.signedIn = signedIn;
        message.getStyleClass().addAll("sale-message", "error");
        message.setWrapText(true);
        message.setMinHeight(24);
        box.getStyleClass().add("login-box");
        box.setAlignment(Pos.CENTER_LEFT);
        box.setMaxSize(360, Region.USE_PREF_SIZE);
        root.getStyleClass().add("main-area");
        if (service.hasOwner()) {
            showSignIn();
        } else {
            showCreate();
        }
    }

    public Parent node() {
        return root;
    }

    private void showCreate() {
        TextField username = new TextField();
        PasswordField password = new PasswordField();
        PasswordField repeated = new PasswordField();
        show("أول تشغيل: أنشئ حساب المالك",
                Ui.labelled("اسم المستخدم", username),
                Ui.labelled("كلمة المرور", password),
                Ui.labelled("أعد كتابة كلمة المرور", repeated),
                message,
                primary("إنشاء الحساب", () -> showCode(
                        service.createOwner(username.getText(), password.getText(), repeated.getText()))));
        focus(username);
    }

    private void showSignIn() {
        TextField username = new TextField();
        PasswordField password = new PasswordField();
        Button forgot = new Button("نسيت كلمة المرور؟");
        forgot.getStyleClass().add("secondary");
        forgot.setMaxWidth(Double.MAX_VALUE);
        forgot.setOnAction(event -> run(this::showReset));
        show("تسجيل الدخول",
                Ui.labelled("اسم المستخدم", username),
                Ui.labelled("كلمة المرور", password),
                message,
                primary("دخول", () -> {
                    if (!service.login(username.getText(), password.getText())) {
                        password.clear();
                        password.requestFocus();
                        throw new BusinessException("اسم المستخدم أو كلمة المرور غير صحيحة.");
                    }
                    if (service.hasRecoveryCode()) {
                        signedIn.run();
                    } else {
                        showCode(service.newRecoveryCode());
                    }
                }),
                forgot);
        focus(username);
    }

    private void showReset() throws SQLException {
        TextField code = new TextField();
        code.setPromptText("XXXX-XXXX-XXXX");
        PasswordField password = new PasswordField();
        PasswordField repeated = new PasswordField();
        Button back = new Button("رجوع");
        back.getStyleClass().add("secondary");
        back.setMaxWidth(Double.MAX_VALUE);
        back.setCancelButton(true);
        back.setOnAction(event -> showSignIn());
        show("استرداد كلمة المرور للمستخدم: " + service.ownerName(),
                Ui.labelled("رمز الاسترداد", code),
                Ui.labelled("كلمة المرور الجديدة", password),
                Ui.labelled("أعد كتابة كلمة المرور", repeated),
                message,
                primary("تغيير كلمة المرور", () -> showCode(
                        service.reset(code.getText(), password.getText(), repeated.getText()))),
                back);
        focus(code);
    }

    /** The only time the code can be seen. Enter does not skip past it by accident. */
    private void showCode(String code) {
        TextField shown = new TextField(code);
        shown.setEditable(false);
        shown.getStyleClass().add("recovery-code");
        Label warning = new Label("اكتب هذا الرمز على ورقة واحفظها في مكان آمن. "
                + "تحتاجه إذا نسيت كلمة المرور، ولن يظهر مرة أخرى.");
        warning.setWrapText(true);
        warning.setMinHeight(Region.USE_PREF_SIZE);
        Button done = new Button("كتبت الرمز، متابعة");
        done.setMaxWidth(Double.MAX_VALUE);
        done.setOnAction(event -> signedIn.run());
        show("رمز الاسترداد", shown, warning, done);
    }

    private void show(String hint, javafx.scene.Node... content) {
        Label title = new Label("الدباغ ماركت");
        title.getStyleClass().add("page-title");
        Label subtitle = new Label(hint);
        subtitle.getStyleClass().add("summary-caption");
        message.setText("");
        box.getChildren().setAll(title, subtitle);
        box.getChildren().addAll(content);
    }

    private Button primary(String text, Step step) {
        Button button = new Button(text);
        button.setDefaultButton(true);
        button.setMaxWidth(Double.MAX_VALUE);
        button.setOnAction(event -> run(step));
        return button;
    }

    private void run(Step step) {
        try {
            step.run();
        } catch (BusinessException e) {
            message.setText(e.getMessage());
        } catch (SQLException e) {
            e.printStackTrace();
            message.setText("تعذر الوصول إلى قاعدة البيانات.");
        }
    }

    private static void focus(TextField field) {
        Platform.runLater(field::requestFocus);
    }
}
