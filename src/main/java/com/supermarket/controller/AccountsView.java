package com.supermarket.controller;

import com.supermarket.model.Account;
import com.supermarket.model.Movement;
import com.supermarket.service.AccountService;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Bank and wallet accounts, and what went through each. */
final class AccountsView {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final AccountService service;
    private final TableView<Account> table = Ui.table("لا توجد حسابات");
    private final TextField name = Ui.field("مثل: جوال باي", 180);
    private final TextField owner = Ui.field("مثل: براء", 160);
    private final TextField notes = Ui.field("", 160);
    private final Label formTitle = new Label();
    private final Button save = Ui.button("", null, this::save);
    private final Button cancel = Ui.button("إلغاء", "secondary", this::clear);
    private final ComboBox<Account> chosen = Ui.accounts("اختر الحساب");
    private final DatePicker from = Ui.day("من تاريخ", this::reloadMovements);
    private final DatePicker to = Ui.day("إلى تاريخ", this::reloadMovements);
    private final TableView<Movement> movements = Ui.table("لا توجد حركات");
    private final Label stats = Ui.stats();
    private final VBox root;
    private long editing;
    private boolean loading;

    AccountsView(AccountService service) {
        this.service = service;

        Ui.column(table, "اسم الحساب", 200, Account::name);
        Ui.column(table, "صاحبه", 180, Account::owner);
        Ui.column(table, "ملاحظات", 200, account -> Ui.text(account.notes()));
        Button edit = Ui.button("تعديل", "secondary", this::edit);
        Button delete = Ui.button("حذف", "danger", this::delete);
        var nothing = table.getSelectionModel().selectedItemProperty().isNull();
        edit.disableProperty().bind(nothing);
        delete.disableProperty().bind(nothing);
        VBox form = Ui.formBox(formTitle, Ui.row(Ui.labelled("اسم الحساب", name), Ui.labelled("صاحب الحساب", owner),
                Ui.labelled("ملاحظات (اختياري)", notes)), Ui.row(save, cancel));
        VBox list = new VBox(8, table, Ui.row(edit, delete), form);

        chosen.setPrefWidth(260);
        chosen.valueProperty().addListener((property, previous, value) -> reloadMovements());
        Ui.column(movements, "التاريخ", 140, m -> m.dateTime().format(WHEN));
        movements.getColumns().getFirst().setMinWidth(145);
        movements.getColumns().getFirst().setMaxWidth(160);
        Ui.column(movements, "الحركة", 90, Movement::type);
        Ui.column(movements, "التفاصيل", 280, Movement::details);
        Ui.column(movements, "داخل", 65, m -> Ui.moneyOrDash(m.amount().max(BigDecimal.ZERO)));
        Ui.column(movements, "خارج", 65, m -> Ui.moneyOrDash(m.amount().negate().max(BigDecimal.ZERO)));
        // Fixed narrow columns leave the room to the details.
        for (int i : new int[]{1, 3, 4}) {
            movements.getColumns().get(i).setMinWidth(i == 1 ? 95 : 65);
            movements.getColumns().get(i).setMaxWidth(i == 1 ? 110 : 80);
        }
        VBox history = new VBox(8, chosen, Ui.period(from, to), movements, stats);

        // Reload on every switch, so the movements follow the account just selected.
        root = Ui.views("الحسابات", list, "حركات الحساب", history, index -> Ui.run(table, this::load));
        clear();
        Ui.run(chosen, this::load);
    }

    VBox node() {
        return root;
    }

    private void load() throws SQLException {
        loading = true;
        try {
            List<Account> accounts = service.all();
            Account selected = table.getSelectionModel().getSelectedItem();
            Account before = chosen.getValue();
            long wanted = selected != null ? selected.id() : before != null ? before.id() : 0;
            table.getItems().setAll(accounts);
            chosen.getItems().setAll(accounts);
            chosen.setValue(accounts.stream().filter(a -> a.id() == wanted).findFirst()
                    .orElse(accounts.isEmpty() ? null : accounts.getFirst()));
        } finally {
            loading = false;
        }
        loadMovements();
    }

    private void reloadMovements() {
        if (!loading && movements != null && stats != null) {
            Ui.run(movements, this::loadMovements);
        }
    }

    private void loadMovements() throws SQLException {
        List<Movement> rows = chosen.getValue() == null ? List.of()
                : service.movements(chosen.getValue().id(), from.getValue(), to.getValue());
        movements.getItems().setAll(rows);
        BigDecimal in = rows.stream().map(Movement::amount).filter(a -> a.signum() > 0)
                .reduce(Ui.zero(), BigDecimal::add);
        BigDecimal out = rows.stream().map(Movement::amount).filter(a -> a.signum() < 0)
                .reduce(Ui.zero(), BigDecimal::add).negate();
        stats.setText("داخل: " + Ui.money(in) + "    خارج: " + Ui.money(out)
                + "    الصافي: " + Ui.money(in.subtract(out)) + " شيكل");
    }

    private void save() {
        Ui.run(table, () -> {
            service.save(editing, name.getText(), owner.getText(), notes.getText());
            clear();
            load();
        });
    }

    private void edit() {
        Account account = table.getSelectionModel().getSelectedItem();
        editing = account.id();
        name.setText(account.name());
        owner.setText(account.owner());
        notes.setText(account.notes() == null ? "" : account.notes());
        formTitle.setText("تعديل حساب");
        save.setText("حفظ التعديل");
        cancel.setVisible(true);
    }

    private void delete() {
        Account account = table.getSelectionModel().getSelectedItem();
        if (Dialogs.confirm(table, "حذف الحساب \"" + account.name() + "\"؟", "حذف")) {
            Ui.run(table, () -> {
                service.delete(account.id());
                clear();
                load();
            });
        }
    }

    private void clear() {
        editing = 0;
        name.clear();
        owner.clear();
        notes.clear();
        formTitle.setText("حساب جديد");
        save.setText("إضافة");
        cancel.setVisible(false);
    }
}
