package com.supermarket.controller;

import com.supermarket.service.BackupService;
import com.supermarket.service.BusinessException;
import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;

final class BackupView {

    private final BackupService service;
    private final Label result = new Label();
    private final VBox root;

    BackupView(BackupService service) {
        this.service = service;
        Button create = Ui.button("إنشاء نسخة احتياطية", null, this::create);
        Button restore = Ui.button("استعادة من نسخة", "danger", this::restore);
        result.setWrapText(true);
        result.setMinHeight(Region.USE_PREF_SIZE);
        result.getStyleClass().add("stats");
        result.setVisible(false);

        root = new VBox(16,
                Ui.formBox(new Label("حفظ نسخة"),
                        text("احفظ النسخة على قرص آخر، مثل فلاشة، حتى لا تضيع إذا تعطل الجهاز."), create),
                Ui.formBox(new Label("استعادة البيانات"),
                        text("الاستعادة تستبدل كل البيانات الحالية ببيانات النسخة، ثم يُغلق البرنامج."), restore),
                result);
    }

    VBox node() {
        return root;
    }

    private static Label text(String value) {
        Label label = new Label(value);
        label.setWrapText(true);
        label.setMinHeight(Region.USE_PREF_SIZE);
        return label;
    }

    private void create() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("اختر مكان حفظ النسخة");
        File folder = chooser.showDialog(root.getScene().getWindow());
        if (folder == null) {
            return;
        }
        Ui.run(root, () -> {
            Path file = service.backup(folder.toPath());
            result.setText("تم حفظ النسخة: " + file);
            result.setVisible(true);
        });
    }

    private void restore() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("اختر ملف النسخة الاحتياطية");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("نسخة احتياطية (*.db)", "*.db"));
        File file = chooser.showOpenDialog(root.getScene().getWindow());
        if (file == null || !Dialogs.confirm(root, "استبدال كل البيانات الحالية ببيانات النسخة \""
                + file.getName() + "\"؟ كل ما سُجّل بعد تاريخها سيختفي.", "استعادة")) {
            return;
        }
        try {
            Path safety = service.restore(file.toPath());
            Dialogs.alert(root, Alert.AlertType.INFORMATION,
                    "تمت الاستعادة. حُفظت البيانات السابقة في:\n" + safety + "\nسيُغلق البرنامج الآن، افتحه من جديد.",
                    new ButtonType("إغلاق البرنامج", ButtonBar.ButtonData.OK_DONE)).showAndWait();
            Platform.exit();
        } catch (BusinessException e) {
            Dialogs.error(root, e.getMessage());
        } catch (SQLException | IOException e) {
            e.printStackTrace();
            Dialogs.error(root, "تعذرت الاستعادة.");
        }
    }
}
