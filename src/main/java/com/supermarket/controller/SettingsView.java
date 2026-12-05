package com.supermarket.controller;

import com.supermarket.service.BackupService;
import com.supermarket.service.BusinessException;
import com.supermarket.service.UpdateService;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** The program's version and updating it. */
final class SettingsView {

    private final UpdateService updates;
    private final BackupService backups;
    private final Path dataFolder;
    private final Label status = text("");
    private final Label notes = text("");
    private final Button check = Ui.button("التحقق من التحديثات", "action", this::check);
    private final Button install = Ui.button("تحديث الآن", null, this::install);
    private final VBox root;
    private UpdateService.Release found;

    SettingsView(UpdateService updates, BackupService backups, Path dataFolder) {
        this.updates = updates;
        this.backups = backups;
        this.dataFolder = dataFolder;
        offer(false);
        root = new VBox(16, Ui.formBox(new Label("تحديث البرنامج"),
                text("الإصدار الحالي: " + UpdateService.currentVersion()), check, status, notes, install));
    }

    VBox node() {
        return root;
    }

    private void check() {
        offer(false);
        status.setText("جارٍ التحقق...");
        inBackground(updates::check, release -> {
            if (release.isEmpty()) {
                status.setText("لديك أحدث إصدار.");
                return;
            }
            found = release.get();
            status.setText("يوجد إصدار جديد: " + found.version());
            notes.setText(found.notes());
            offer(true);
        });
    }

    private void install() {
        if (!Dialogs.confirm(root, "سيُحفظ نسخة من البيانات، ثم يُنزَّل الإصدار " + found.version()
                + " ويُغلق البرنامج ليبدأ التثبيت. متابعة؟", "تحديث")) {
            return;
        }
        status.setText("جارٍ تنزيل التحديث... لا تغلق البرنامج.");
        inBackground(() -> updates.download(found), setup -> {
            try {
                // No installing without a copy of the data to go back to.
                backups.backup(dataFolder);
                // "start" lets Windows ask for permission if the installer needs it.
                // No INSTALLDIR here: the setup quotes it wrongly and msiexec then hangs unseen.
                new ProcessBuilder("cmd", "/c", "start", "", setup.toString()).start();
                Platform.exit();
            } catch (BusinessException e) {
                status.setText(e.getMessage());
            } catch (SQLException | IOException e) {
                e.printStackTrace();
                status.setText("تعذر بدء التحديث.");
            }
        });
    }

    /** The network must not freeze the window. */
    private <T> void inBackground(Supplier<T> work, Consumer<T> then) {
        check.setDisable(true);
        install.setDisable(true);
        Task<T> task = new Task<>() {
            @Override
            protected T call() {
                return work.get();
            }
        };
        task.setOnSucceeded(event -> {
            check.setDisable(false);
            install.setDisable(false);
            then.accept(task.getValue());
        });
        task.setOnFailed(event -> {
            check.setDisable(false);
            install.setDisable(false);
            Throwable failure = task.getException();
            if (failure instanceof BusinessException) {
                status.setText(failure.getMessage());
            } else {
                failure.printStackTrace();
                status.setText("حدث خطأ غير متوقع.");
            }
        });
        Thread thread = new Thread(task, "update");
        thread.setDaemon(true);
        thread.start();
    }

    private void offer(boolean show) {
        install.setVisible(show);
        install.setManaged(show);
        if (!show) {
            notes.setText("");
        }
    }

    private static Label text(String value) {
        Label label = new Label(value);
        label.setWrapText(true);
        label.setMinHeight(Region.USE_PREF_SIZE);
        return label;
    }
}
