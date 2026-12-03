package com.supermarket.controller;

import com.supermarket.model.Expense;
import com.supermarket.service.ExpenseService;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** The expense log. */
final class ExpensesView {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final String EVERY = "كل الأنواع";

    private final ExpenseService service;
    private final DatePicker from = Ui.day("من تاريخ", this::reload);
    private final DatePicker to = Ui.day("إلى تاريخ", this::reload);
    private final ComboBox<String> filterCategory = new ComboBox<>();
    private final TableView<Expense> table = Ui.table("لا توجد مصاريف");
    private final TextField amount = Ui.field("0.00", 100);
    private final ComboBox<String> category = new ComboBox<>();
    private final DatePicker date = new DatePicker();
    private final TextField notes = Ui.field("", 160);
    private final Label formTitle = new Label();
    private final Button save = Ui.button("", null, this::save);
    private final Button cancel = Ui.button("إلغاء", "secondary", this::clear);
    private final Label stats = Ui.stats();
    private final VBox root;
    private long editing;
    private boolean loading;

    ExpensesView(ExpenseService service) {
        this.service = service;
        filterCategory.setPrefWidth(200);
        filterCategory.valueProperty().addListener((property, previous, value) -> reload());
        Ui.column(table, "التاريخ", 130, e -> e.dateTime().format(DAY));
        Ui.column(table, "النوع", 160, Expense::category);
        Ui.column(table, "المبلغ", 110, e -> Ui.money(e.amount()));
        Ui.column(table, "ملاحظات", 240, e -> Ui.text(e.notes()));

        // Typed freely; earlier kinds are offered again.
        category.setEditable(true);
        category.setPromptText("مثل: كهرباء");
        category.setPrefWidth(150);
        DebtsDialog.dayPicker(date);
        date.setPrefWidth(135);
        amount.setOnAction(event -> save());
        notes.setOnAction(event -> save());

        Button edit = Ui.button("تعديل", "secondary", this::edit);
        Button delete = Ui.button("حذف", "danger", this::delete);
        var nothing = table.getSelectionModel().selectedItemProperty().isNull();
        edit.disableProperty().bind(nothing);
        delete.disableProperty().bind(nothing);

        VBox form = Ui.formBox(formTitle, Ui.row(Ui.labelled("المبلغ (شيكل)", amount),
                Ui.labelled("النوع", category), Ui.labelled("التاريخ", date),
                Ui.labelled("ملاحظات (اختياري)", notes)), Ui.row(save, cancel));
        root = new VBox(8, Ui.period(from, to), filterCategory, table,
                Ui.row(edit, delete, Ui.spring(), stats), form);
        clear();
        reload();
    }

    VBox node() {
        return root;
    }

    private void reload() {
        // Refilling the category list changes its value, which would call back in here.
        if (!loading && table != null && stats != null) {
            Ui.run(table, this::load);
        }
    }

    private void load() throws SQLException {
        loading = true;
        try {
            List<String> kinds = service.categories();
            String chosen = filterCategory.getValue() != null && kinds.contains(filterCategory.getValue())
                    ? filterCategory.getValue() : EVERY;
            filterCategory.getItems().setAll(EVERY);
            filterCategory.getItems().addAll(kinds);
            filterCategory.setValue(chosen);
            String typed = category.getEditor().getText();
            category.getItems().setAll(kinds);
            category.getEditor().setText(typed);
            List<Expense> rows = service.search(from.getValue(), to.getValue(),
                    chosen.equals(EVERY) ? null : chosen);
            table.getItems().setAll(rows);
            BigDecimal total = rows.stream().map(Expense::amount).reduce(Ui.zero(), BigDecimal::add);
            stats.setText("العدد: " + rows.size() + "    المجموع: " + Ui.money(total) + " شيكل");
        } finally {
            loading = false;
        }
    }

    private void save() {
        Ui.run(table, () -> {
            service.save(editing, Ui.amount(amount), category.getEditor().getText(), date.getValue(),
                    notes.getText());
            clear();
            load();
        });
    }

    private void edit() {
        Expense expense = table.getSelectionModel().getSelectedItem();
        editing = expense.id();
        amount.setText(Ui.money(expense.amount()));
        category.getEditor().setText(expense.category());
        date.setValue(expense.dateTime().toLocalDate());
        notes.setText(expense.notes() == null ? "" : expense.notes());
        formTitle.setText("تعديل مصروف");
        save.setText("حفظ التعديل");
        cancel.setVisible(true);
    }

    private void delete() {
        Expense expense = table.getSelectionModel().getSelectedItem();
        if (Dialogs.confirm(table, "حذف مصروف " + expense.category() + " بمبلغ "
                + Ui.money(expense.amount()) + " شيكل؟", "حذف")) {
            Ui.run(table, () -> {
                service.delete(expense.id());
                clear();
                load();
            });
        }
    }

    private void clear() {
        editing = 0;
        amount.clear();
        category.setValue(null);
        category.getEditor().clear();
        date.setValue(LocalDate.now());
        notes.clear();
        formTitle.setText("مصروف جديد");
        save.setText("إضافة");
        cancel.setVisible(false);
    }
}
