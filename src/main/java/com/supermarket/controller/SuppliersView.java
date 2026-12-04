package com.supermarket.controller;

import com.supermarket.model.Supplier;
import com.supermarket.service.SupplierService;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Suppliers, what we owe each, and their statements. */
final class SuppliersView {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final SupplierService service;
    private final TextField search = Ui.field("بحث بالاسم أو الهاتف", 300);
    private final TableView<SupplierService.Account> table = Ui.table("لا يوجد موردون");
    private final TextField name = Ui.field("", 180);
    private final TextField phone = Ui.field("", 140);
    private final TextField notes = Ui.field("", 180);
    private final Label formTitle = new Label();
    private final Button save = Ui.button("", null, this::save);
    private final Button cancel = Ui.button("إلغاء", "secondary", this::clear);
    private final Label stats = Ui.stats();
    private final VBox root;
    private long editing;

    SuppliersView(SupplierService service) {
        this.service = service;
        search.textProperty().addListener((property, previous, text) -> reload());
        Ui.column(table, "المورد", 200, a -> a.supplier().name());
        Ui.column(table, "الهاتف", 130, a -> Ui.text(a.supplier().phone()));
        Ui.column(table, "المطلوب له", 120, a -> Ui.money(a.owed()));
        Ui.column(table, "ملاحظات", 180, a -> Ui.text(a.supplier().notes()));
        Button statement = Ui.button("كشف حساب", "action", this::statement);
        Button edit = Ui.button("تعديل", "secondary", this::edit);
        Button delete = Ui.button("حذف", "danger", this::delete);
        var nothing = table.getSelectionModel().selectedItemProperty().isNull();
        statement.disableProperty().bind(nothing);
        edit.disableProperty().bind(nothing);
        delete.disableProperty().bind(nothing);
        VBox form = Ui.formBox(formTitle, Ui.row(Ui.labelled("اسم المورد", name),
                Ui.labelled("الهاتف (اختياري)", phone), Ui.labelled("ملاحظات (اختياري)", notes)),
                Ui.row(save, cancel));
        root = new VBox(8, search, table, Ui.row(statement, edit, delete, Ui.spring(), stats), form);
        clear();
        reload();
    }

    VBox node() {
        return root;
    }

    private void reload() {
        Ui.run(table, this::load);
    }

    private void load() throws SQLException {
        List<SupplierService.Account> rows = service.accounts(search.getText());
        table.getItems().setAll(rows);
        BigDecimal owed = rows.stream().map(SupplierService.Account::owed).reduce(Ui.zero(), BigDecimal::add);
        stats.setText("الموردون: " + rows.size() + "    المطلوب لهم: " + Ui.money(owed));
    }

    private void statement() {
        SupplierService.Account selected = table.getSelectionModel().getSelectedItem();
        Ui.run(table, () -> {
            TableView<SupplierService.Line> lines = Ui.table("لا توجد حركات");
            Ui.column(lines, "التاريخ", 160, l -> l.dateTime().format(WHEN));
            Ui.column(lines, "التفاصيل", 240, SupplierService.Line::details);
            Ui.column(lines, "مشتريات", 90, l -> Ui.moneyOrDash(l.bought()));
            Ui.column(lines, "دفعنا", 90, l -> Ui.moneyOrDash(l.paid()));
            Ui.column(lines, "الباقي له", 90, l -> Ui.money(l.after()));
            lines.setPrefSize(700, 320);
            lines.getItems().setAll(service.statement(selected.supplier().id()));
            Label owed = Ui.stats();
            owed.setText(selected.supplier().name() + "    المطلوب له: " + Ui.money(selected.owed()) + " شيكل");
            Alert dialog = Dialogs.alert(table, Alert.AlertType.NONE, "",
                    new ButtonType("إغلاق", ButtonBar.ButtonData.CANCEL_CLOSE));
            dialog.setTitle("كشف حساب " + selected.supplier().name());
            dialog.getDialogPane().setContent(new VBox(10, owed, lines));
            dialog.showAndWait();
        });
    }

    private void save() {
        Ui.run(table, () -> {
            service.save(editing, name.getText(), phone.getText(), notes.getText());
            clear();
            load();
        });
    }

    private void edit() {
        Supplier supplier = table.getSelectionModel().getSelectedItem().supplier();
        editing = supplier.id();
        name.setText(supplier.name());
        phone.setText(supplier.phone() == null ? "" : supplier.phone());
        notes.setText(supplier.notes() == null ? "" : supplier.notes());
        formTitle.setText("تعديل مورد");
        save.setText("حفظ التعديل");
        cancel.setVisible(true);
    }

    private void delete() {
        Supplier supplier = table.getSelectionModel().getSelectedItem().supplier();
        if (Dialogs.confirm(table, "حذف المورد \"" + supplier.name() + "\"؟", "حذف")) {
            Ui.run(table, () -> {
                service.delete(supplier.id());
                clear();
                load();
            });
        }
    }

    private void clear() {
        editing = 0;
        name.clear();
        phone.clear();
        notes.clear();
        formTitle.setText("مورد جديد");
        save.setText("إضافة");
        cancel.setVisible(false);
    }
}
