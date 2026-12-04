package com.supermarket.controller;

import com.supermarket.model.MonthlyExpense;
import com.supermarket.service.BusinessException;
import com.supermarket.service.ExpenseService;
import com.supermarket.service.ExpenseService.Recurring;
import javafx.beans.property.SimpleStringProperty;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Manages recurring monthly expenses: rent, electricity, salaries. */
final class MonthlyExpensesDialog {

    private static final DateTimeFormatter MONTH_AR = DateTimeFormatter.ofPattern("yyyy-MM");

    private final ExpenseService service;
    private final TableView<Recurring> table = Ui.table("لا توجد مصاريف شهرية");
    private final TextField category = Ui.field("مثل: إيجار", 160);
    private final TextField amount = Ui.field("0.00", 100);
    private final TextField day = Ui.field("1-28", 60);
    private final CheckBox active = new CheckBox("مفعّل");
    private final TextField notes = Ui.field("", 160);
    private final Label formTitle = new Label("قالب جديد");
    private final Label message = new Label();
    private final Button save = Ui.button("إضافة", null, this::save);
    private final Button cancelEdit = Ui.button("إلغاء", "secondary", this::clear);
    private long editing;
    private Runnable afterPayment;

    private MonthlyExpensesDialog(ExpenseService service) {
        this.service = service;
    }

    /** Opens the dialog. afterPayment runs when the user paid one, so the caller can refresh its own view. */
    static void show(Node owner, ExpenseService service, Runnable afterPayment) {
        MonthlyExpensesDialog dialog = new MonthlyExpensesDialog(service);
        dialog.afterPayment = afterPayment;
        dialog.open(owner);
    }

    private void open(Node owner) {
        Alert dialog = Dialogs.alert(owner, Alert.AlertType.NONE,
                "المصاريف الشهرية: شهر " + YearMonth.now().format(MONTH_AR),
                new ButtonType("إغلاق", ButtonBar.ButtonData.CANCEL_CLOSE));
        dialog.setTitle("المصاريف الشهرية");

        Ui.column(table, "النوع", 150, r -> r.template().category());
        Ui.column(table, "المبلغ", 100, r -> Ui.money(r.template().amount()));
        Ui.column(table, "اليوم", 70, r -> "يوم " + r.template().dayOfMonth());
        Ui.column(table, "الحالة", 110,
                r -> !r.template().active() ? "موقوف" : r.paidThisMonth() ? "دُفع هذا الشهر" : "مستحق");
        payColumn();
        active.setSelected(true);
        cancelEdit.setVisible(false);
        amount.setOnAction(event -> save());
        day.setOnAction(event -> save());
        message.getStyleClass().addAll("sale-message", "error");

        Button edit = Ui.button("تعديل", "secondary", this::edit);
        Button delete = Ui.button("حذف", "danger", this::delete);
        var nothing = table.getSelectionModel().selectedItemProperty().isNull();
        edit.disableProperty().bind(nothing);
        delete.disableProperty().bind(nothing);

        VBox form = Ui.formBox(formTitle,
                Ui.row(Ui.labelled("النوع", category), Ui.labelled("المبلغ (شيكل)", amount),
                        Ui.labelled("اليوم من الشهر", day)),
                Ui.row(active, Ui.labelled("ملاحظات (اختياري)", notes)),
                Ui.row(save, cancelEdit));
        VBox content = new VBox(10, table, Ui.row(edit, delete, Ui.spring()), message, form);
        content.setPrefSize(720, 520);
        dialog.getDialogPane().setContent(content);
        reload();
        dialog.showAndWait();
    }

    private void payColumn() {
        TableColumn<Recurring, String> column = new TableColumn<>("إجراء");
        column.setPrefWidth(150);
        column.setCellValueFactory(cell -> new SimpleStringProperty(""));
        column.setCellFactory(c -> new TableCell<>() {
            private final Button pay = Ui.button("دفع هذا الشهر", "primary", () -> payRow(getTableRow().getItem()));

            @Override
            protected void updateItem(String ignored, boolean empty) {
                super.updateItem(ignored, empty);
                Recurring row = empty ? null : getTableRow().getItem();
                if (row == null || !row.template().active() || row.paidThisMonth()) {
                    setGraphic(null);
                } else {
                    setGraphic(pay);
                }
            }
        });
        table.getColumns().add(column);
    }

    private void payRow(Recurring row) {
        if (row == null) {
            return;
        }
        if (!Dialogs.confirm(table, "تسجيل دفع " + row.template().category() + " بمبلغ "
                + Ui.money(row.template().amount()) + " شيكل لهذا الشهر؟", "دفع")) {
            return;
        }
        Ui.run(table, () -> {
            service.payMonthly(row.template().id());
            reload();
            if (afterPayment != null) {
                afterPayment.run();
            }
        });
    }

    private void save() {
        try {
            int d = Integer.parseInt(day.getText().strip());
            service.saveTemplate(editing, category.getText(), Ui.amount(amount), d, active.isSelected(),
                    notes.getText());
            clear();
            reload();
            message.setText("");
        } catch (NumberFormatException e) {
            message.setText("اليوم من الشهر رقم بين 1 و 28.");
        } catch (BusinessException e) {
            message.setText(e.getMessage());
        } catch (SQLException e) {
            e.printStackTrace();
            message.setText("تعذر الوصول إلى قاعدة البيانات.");
        }
    }

    private void edit() {
        Recurring selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        MonthlyExpense template = selected.template();
        editing = template.id();
        category.setText(template.category());
        amount.setText(Ui.money(template.amount()));
        day.setText(String.valueOf(template.dayOfMonth()));
        active.setSelected(template.active());
        notes.setText(template.notes() == null ? "" : template.notes());
        formTitle.setText("تعديل القالب");
        save.setText("حفظ التعديل");
        cancelEdit.setVisible(true);
    }

    private void delete() {
        Recurring selected = table.getSelectionModel().getSelectedItem();
        if (selected == null || !Dialogs.confirm(table, "حذف قالب \""
                + selected.template().category() + "\"؟", "حذف")) {
            return;
        }
        Ui.run(table, () -> {
            service.deleteTemplate(selected.template().id());
            clear();
            reload();
        });
    }

    private void clear() {
        editing = 0;
        category.clear();
        amount.clear();
        day.clear();
        active.setSelected(true);
        notes.clear();
        formTitle.setText("قالب جديد");
        save.setText("إضافة");
        cancelEdit.setVisible(false);
        message.setText("");
    }

    private void reload() {
        Ui.run(table, () -> {
            List<Recurring> rows = service.monthlyThisMonth();
            table.getItems().setAll(rows);
        });
    }
}
