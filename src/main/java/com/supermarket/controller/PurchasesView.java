package com.supermarket.controller;

import com.supermarket.model.Account;
import com.supermarket.model.PaymentMethod;
import com.supermarket.model.Product;
import com.supermarket.model.PurchaseInvoice;
import com.supermarket.model.PurchaseLine;
import com.supermarket.model.Supplier;
import com.supermarket.service.AccountService;
import com.supermarket.service.BusinessException;
import com.supermarket.service.ProductService;
import com.supermarket.service.PurchaseService;
import com.supermarket.service.SupplierService;
import com.supermarket.util.DbValues;
import javafx.event.ActionEvent;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

/** Entering a purchase from a supplier, and looking back through earlier ones. */
final class PurchasesView {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final PurchaseService service;
    private final SupplierService supplierService;
    private final ProductService products;
    private final AccountService accountService;

    // New purchase
    private final ComboBox<Supplier> supplier = new ComboBox<>();
    private final TextField notes = Ui.field("رقم فاتورة المورد أو ملاحظة", 220);
    private final TextField search = Ui.field("باركود أو اسم المنتج", 180);
    private final ListView<Product> suggestions = new ListView<>();
    private final TextField quantity = Ui.field("1", 90);
    private final TextField price = Ui.field("0.00", 80);
    private final TableView<PurchaseLine> lines = Ui.table("أضف المنتجات المشتراة");
    private final TextField cash = Ui.field("0.00", 90);
    private final TextField electronic = Ui.field("0.00", 90);
    private final ComboBox<Account> account = Ui.accounts("من أي حساب؟");
    private final Label total = Ui.stats();
    private final Label message = new Label();
    private Product picked;
    // Null while entering a new purchase.
    private PurchaseInvoice editing;
    private final Label editNote = new Label();
    private Button saveButton;
    private Button clearButton;

    // Earlier purchases
    private final ComboBox<Supplier> bySupplier = new ComboBox<>();
    private final DatePicker from = Ui.day("من تاريخ", this::reloadList);
    private final DatePicker to = Ui.day("إلى تاريخ", this::reloadList);
    private final CheckBox unpaid = new CheckBox("غير المسددة فقط");
    private final TableView<PurchaseService.Row> list = Ui.table("لا توجد فواتير شراء");
    private final Label details = new Label();
    private final Label stats = Ui.stats();
    private final VBox root;
    private boolean loading;

    PurchasesView(PurchaseService service, SupplierService supplierService, ProductService products,
                  AccountService accountService) {
        this.service = service;
        this.supplierService = supplierService;
        this.products = products;
        this.accountService = accountService;
        // Reload on every switch, so each side sees what the other changed.
        root = Ui.views("فاتورة شراء جديدة", entry(), "فواتير الشراء", history(), index -> reload());
        reload();
    }

    VBox node() {
        return root;
    }

    private VBox entry() {
        Ui.names(supplier, Supplier::name);
        supplier.setPromptText("اختر المورد");
        supplier.setPrefWidth(200);
        HBox.setHgrow(notes, Priority.ALWAYS);

        suggestions.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(Product product, boolean empty) {
                super.updateItem(product, empty);
                setText(empty ? null : product.name() + "  (" + product.barcode() + ")");
            }
        });
        suggestions.setPrefHeight(90);
        suggestions.setMinHeight(60);
        showSuggestions(false);
        search.textProperty().addListener((property, previous, text) -> {
            if (picked != null && text.equals(picked.name())) {
                return;
            }
            picked = null;
            Ui.run(search, () -> {
                List<Product> found = text.isBlank() ? List.of() : products.search(text.strip(), null);
                suggestions.getItems().setAll(found);
                showSuggestions(!found.isEmpty());
            });
        });
        search.setOnAction(event -> Ui.run(search, this::submitSearch));
        suggestions.setOnMouseClicked(event -> {
            Product chosen = suggestions.getSelectionModel().getSelectedItem();
            if (chosen != null) {
                pick(chosen);
            }
        });
        HBox.setHgrow(search, Priority.ALWAYS);
        quantity.setOnAction(event -> addLine());
        price.setOnAction(event -> addLine());

        Ui.column(lines, "المنتج", 220, PurchaseLine::productName);
        Ui.column(lines, "الكمية", 90, l -> DbValues.formatQuantity(l.quantity()));
        Ui.column(lines, "سعر الشراء", 100, l -> Ui.money(l.unitPrice()));
        Ui.column(lines, "المجموع", 100, l -> Ui.money(l.lineTotal()));
        Button remove = Ui.button("إزالة السطر", "secondary", () -> {
            lines.getItems().remove(lines.getSelectionModel().getSelectedItem());
            showTotal();
        });
        remove.disableProperty().bind(lines.getSelectionModel().selectedItemProperty().isNull());

        account.setPrefWidth(160);
        account.disableProperty().bind(electronic.textProperty().isEmpty());
        message.getStyleClass().add("sale-message");
        showTotal();

        saveButton = Ui.button("حفظ فاتورة الشراء", null, this::save);
        clearButton = Ui.button("تفريغ", "secondary", this::clear);
        editNote.getStyleClass().add("label-bold");
        editNote.managedProperty().bind(editNote.textProperty().isNotEmpty());

        return new VBox(8, editNote,
                Ui.row(Ui.caption("المورد"), supplier, notes),
                Ui.row(search, Ui.caption("الكمية"), quantity, Ui.caption("السعر"), price,
                        Ui.button("إضافة", null, this::addLine)),
                suggestions, lines,
                Ui.row(remove, Ui.spring(), total),
                Ui.row(Ui.caption("دفعنا نقداً"), cash, Ui.caption("إلكترونياً"), electronic, account),
                Ui.row(saveButton, clearButton, message));
    }

    private VBox history() {
        Ui.names(bySupplier, Supplier::name);
        bySupplier.setPromptText("كل الموردين");
        bySupplier.setPrefWidth(200);
        bySupplier.valueProperty().addListener((property, previous, value) -> reloadList());
        unpaid.selectedProperty().addListener((property, previous, value) -> reloadList());
        Ui.column(list, "الرقم", 60, r -> String.valueOf(r.invoice().invoiceNumber()));
        Ui.column(list, "التاريخ", 110, r -> r.invoice().dateTime().format(DAY));
        Ui.column(list, "المورد", 160, r -> r.supplier().name());
        Ui.column(list, "الإجمالي", 90, r -> Ui.money(r.invoice().total()));
        Ui.column(list, "المدفوع", 90, r -> r.cancelled() ? "—" : Ui.money(r.invoice().paid()));
        Ui.column(list, "الباقي", 90, r -> r.cancelled() ? "—" : Ui.money(r.invoice().remaining()));
        Ui.column(list, "الحالة", 70, r -> r.cancelled() ? "ملغاة" : "فعّالة");
        details.setWrapText(true);
        details.setMinHeight(40);
        Button pay = Ui.button("تسديد دفعة", "action", this::pay);
        pay.setDisable(true);
        Button change = Ui.button("تعديل", "secondary", this::startEdit);
        Button cancel = Ui.button("إلغاء الفاتورة", "danger", this::cancelPurchase);
        change.setDisable(true);
        cancel.setDisable(true);
        list.getSelectionModel().selectedItemProperty().addListener((property, previous, row) -> {
            boolean closed = row == null || row.cancelled();
            pay.setDisable(closed || row.invoice().remaining().signum() == 0);
            change.setDisable(closed);
            cancel.setDisable(closed);
            details.setText(row == null ? "" : describe(row.invoice()));
        });
        Button everyone = Ui.button("مسح المورد", "secondary", () -> bySupplier.setValue(null));
        return new VBox(8, Ui.period(from, to), Ui.row(bySupplier, everyone, unpaid), list, details,
                Ui.row(pay, change, cancel, Ui.spring(), stats));
    }

    private static String describe(PurchaseInvoice invoice) {
        String bought = String.join("، ", invoice.lines().stream()
                .map(l -> l.productName() + " × " + DbValues.formatQuantity(l.quantity())
                        + " بسعر " + Ui.money(l.unitPrice()))
                .toList());
        return bought + (invoice.notes() == null ? "" : "\nملاحظات: " + invoice.notes());
    }

    private void reload() {
        Ui.run(supplier, () -> {
            loading = true;
            try {
                List<Supplier> all = supplierService.accounts("").stream()
                        .map(SupplierService.Account::supplier).toList();
                refill(supplier, all);
                refill(bySupplier, all);
                Account chosen = account.getValue();
                account.getItems().setAll(accountService.all());
                account.setValue(chosen);
            } finally {
                loading = false;
            }
            loadList();
        });
    }

    private static void refill(ComboBox<Supplier> combo, List<Supplier> all) {
        Supplier before = combo.getValue();
        combo.getItems().setAll(all);
        combo.setValue(before == null ? null
                : all.stream().filter(s -> s.id() == before.id()).findFirst().orElse(null));
    }

    private void reloadList() {
        if (!loading && list != null && stats != null) {
            Ui.run(list, this::loadList);
        }
    }

    private void loadList() throws SQLException {
        List<PurchaseService.Row> rows = service.all().stream()
                .filter(r -> bySupplier.getValue() == null || r.supplier().id() == bySupplier.getValue().id())
                .filter(r -> from.getValue() == null
                        || !r.invoice().dateTime().toLocalDate().isBefore(from.getValue()))
                .filter(r -> to.getValue() == null || !r.invoice().dateTime().toLocalDate().isAfter(to.getValue()))
                .filter(r -> !unpaid.isSelected() || !r.cancelled() && r.invoice().remaining().signum() > 0)
                .toList();
        list.getItems().setAll(rows);
        BigDecimal sum = rows.stream().filter(r -> !r.cancelled()).map(r -> r.invoice().total()).reduce(Ui.zero(), BigDecimal::add);
        BigDecimal left = rows.stream().filter(r -> !r.cancelled()).map(r -> r.invoice().remaining()).reduce(Ui.zero(), BigDecimal::add);
        stats.setText("المشتريات: " + Ui.money(sum) + "    الباقي: " + Ui.money(left) + " شيكل");
    }

    /** Enter in the search box: a barcode reader lands here. */
    private void submitSearch() throws SQLException {
        Optional<Product> exact = products.findByBarcode(SalesController.normalizeDigits(search.getText()).strip());
        if (exact.isPresent()) {
            pick(exact.get());
        } else if (suggestions.getItems().size() == 1) {
            pick(suggestions.getItems().getFirst());
        } else if (suggestions.getItems().isEmpty()) {
            say("لا يوجد منتج بهذا الرمز أو الاسم. أضفه من صفحة المنتجات.", true);
        }
    }

    private void pick(Product product) {
        picked = product;
        search.setText(product.name());
        showSuggestions(false);
        quantity.setText("1");
        price.setText(Ui.money(product.purchasePrice()));
        say("", false);
        quantity.requestFocus();
        quantity.selectAll();
    }

    /** The same product again adds to its line, at the latest price typed. */
    private void addLine() {
        try {
            if (picked == null) {
                throw new BusinessException("اختر المنتج أولاً.");
            }
            BigDecimal count = Ui.amount(quantity);
            int at = -1;
            for (int i = 0; i < lines.getItems().size(); i++) {
                if (lines.getItems().get(i).productId() == picked.id()) {
                    at = i;
                    count = count.add(lines.getItems().get(i).quantity());
                }
            }
            PurchaseLine line = PurchaseService.line(picked, count, Ui.amount(price));
            if (at < 0) {
                lines.getItems().add(line);
            } else {
                lines.getItems().set(at, line);
            }
            picked = null;
            search.clear();
            quantity.clear();
            price.clear();
            say("", false);
            showTotal();
            search.requestFocus();
        } catch (BusinessException e) {
            say(e.getMessage(), true);
        }
    }

    private void save() {
        try {
            Supplier seller = supplier.getValue();
            BigDecimal transfer = Ui.amount(electronic);
            Long supplierId = seller == null ? null : seller.id();
            Long paidFrom = transfer.signum() > 0 && account.getValue() != null ? account.getValue().id() : null;
            String done;
            if (editing == null) {
                long number = service.save(supplierId, List.copyOf(lines.getItems()), Ui.amount(cash), transfer,
                        paidFrom, notes.getText());
                done = "تم حفظ فاتورة الشراء رقم " + number;
            } else {
                BigDecimal back = editing.paid().subtract(linesTotal()).max(BigDecimal.ZERO);
                Returned returned = new Returned(null, null);
                if (back.signum() > 0) {
                    Optional<Returned> answer = askReturn(back);
                    if (answer.isEmpty()) {
                        return;
                    }
                    returned = answer.get();
                }
                service.edit(editing.id(), supplierId, List.copyOf(lines.getItems()), Ui.amount(cash), transfer,
                        paidFrom, notes.getText(), returned.method(), returned.accountId());
                done = "تم تعديل فاتورة الشراء رقم " + editing.invoiceNumber();
            }
            clear();
            reload();
            say(done, false);
        } catch (BusinessException e) {
            say(e.getMessage(), true);
        } catch (SQLException e) {
            e.printStackTrace();
            say("تعذر الوصول إلى قاعدة البيانات.", true);
        }
    }

    private void pay() {
        PurchaseInvoice invoice = list.getSelectionModel().getSelectedItem().invoice();
        Ui.run(list, () -> {
            ButtonType yes = new ButtonType("حفظ الدفعة", ButtonBar.ButtonData.OK_DONE);
            Alert dialog = Dialogs.alert(list, Alert.AlertType.NONE, "", yes,
                    new ButtonType("تراجع", ButtonBar.ButtonData.CANCEL_CLOSE));
            Label owed = Ui.stats();
            owed.setText("الباقي على الفاتورة: " + Ui.money(invoice.remaining()) + " شيكل");
            TextField paying = Ui.field("0.00", 200);
            ToggleGroup method = new ToggleGroup();
            RadioButton inCash = new RadioButton("نقدي");
            RadioButton transfer = new RadioButton("إلكتروني");
            inCash.setToggleGroup(method);
            transfer.setToggleGroup(method);
            inCash.setSelected(true);
            ComboBox<Account> source = Ui.accounts("من أي حساب؟");
            source.setMaxWidth(Double.MAX_VALUE);
            source.getItems().setAll(accountService.all());
            source.disableProperty().bind(inCash.selectedProperty());
            Label error = new Label();
            error.getStyleClass().addAll("sale-message", "error");
            VBox form = new VBox(8, owed, new Label("المبلغ (شيكل)"), paying, Ui.row(inCash, transfer),
                    source, error);
            form.setPrefWidth(340);
            dialog.getDialogPane().setContent(form);
            dialog.setOnShown(event -> paying.requestFocus());
            // A refused payment keeps the pop-up open with the reason.
            dialog.getDialogPane().lookupButton(yes).addEventFilter(ActionEvent.ACTION, event -> {
                try {
                    service.pay(invoice.id(), Ui.amount(paying),
                            transfer.isSelected() ? PaymentMethod.ELECTRONIC : PaymentMethod.CASH,
                            source.getValue() == null ? null : source.getValue().id());
                } catch (BusinessException e) {
                    error.setText(e.getMessage());
                    event.consume();
                } catch (SQLException e) {
                    e.printStackTrace();
                    error.setText("تعذر الوصول إلى قاعدة البيانات.");
                    event.consume();
                }
            });
            dialog.showAndWait();
            loadList();
        });
    }

    private record Returned(PaymentMethod method, Long accountId) {
    }

    /** Asks how the supplier gave the money back. Empty if the user backs out. */
    private Optional<Returned> askReturn(BigDecimal amount) throws SQLException {
        ButtonType yes = new ButtonType("تأكيد", ButtonBar.ButtonData.OK_DONE);
        Alert dialog = Dialogs.alert(root, Alert.AlertType.NONE, "", yes,
                new ButtonType("تراجع", ButtonBar.ButtonData.CANCEL_CLOSE));
        Label owed = Ui.stats();
        owed.setText("يُرجع المورد: " + Ui.money(amount) + " شيكل");
        ToggleGroup method = new ToggleGroup();
        RadioButton inCash = new RadioButton("نقدي");
        RadioButton transfer = new RadioButton("إلكتروني");
        inCash.setToggleGroup(method);
        transfer.setToggleGroup(method);
        inCash.setSelected(true);
        ComboBox<Account> into = Ui.accounts("إلى أي حساب؟");
        into.setMaxWidth(Double.MAX_VALUE);
        into.getItems().setAll(accountService.all());
        into.disableProperty().bind(inCash.selectedProperty());
        VBox form = new VBox(8, owed, Ui.row(inCash, transfer), into);
        form.setPrefWidth(340);
        dialog.getDialogPane().setContent(form);
        dialog.getDialogPane().lookupButton(yes).disableProperty()
                .bind(transfer.selectedProperty().and(into.valueProperty().isNull()));
        if (dialog.showAndWait().filter(yes::equals).isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(inCash.isSelected() ? new Returned(PaymentMethod.CASH, null)
                : new Returned(PaymentMethod.ELECTRONIC, into.getValue().id()));
    }

    private void startEdit() {
        PurchaseInvoice invoice = list.getSelectionModel().getSelectedItem().invoice();
        if (editing == null && !lines.getItems().isEmpty()
                && !Dialogs.confirm(list, "توجد فاتورة شراء لم تُحفظ. تجاهلها؟", "تجاهل")) {
            return;
        }
        clear();
        editing = invoice;
        supplier.setValue(supplier.getItems().stream().filter(s -> s.id() == invoice.supplierId())
                .findFirst().orElse(null));
        notes.setText(invoice.notes() == null ? "" : invoice.notes());
        lines.getItems().setAll(invoice.lines());
        editNote.setText("تعديل فاتورة الشراء رقم " + invoice.invoiceNumber() + "    المدفوع سابقاً: "
                + Ui.money(invoice.paid()) + " شيكل. المبالغ أدناه تُدفع الآن.");
        saveButton.setText("حفظ التعديل");
        clearButton.setText("إلغاء التعديل");
        showTotal();
        // The first of the two toggle buttons shows the entry form.
        ((ToggleButton) ((HBox) root.getChildren().getFirst()).getChildren().getFirst()).fire();
    }

    private void cancelPurchase() {
        PurchaseInvoice invoice = list.getSelectionModel().getSelectedItem().invoice();
        Ui.run(list, () -> {
            if (!Dialogs.confirm(list, "إلغاء فاتورة الشراء رقم " + invoice.invoiceNumber()
                    + "؟ ستُخصم كمياتها من المخزون.", "إلغاء الفاتورة")) {
                return;
            }
            Returned returned = new Returned(null, null);
            if (invoice.paid().signum() > 0) {
                Optional<Returned> answer = askReturn(invoice.paid());
                if (answer.isEmpty()) {
                    return;
                }
                returned = answer.get();
            }
            service.cancel(invoice.id(), returned.method(), returned.accountId());
            // The invoice open in the editor may be the one just cancelled.
            if (editing != null && editing.id() == invoice.id()) {
                clear();
            }
            loadList();
        });
    }

    private BigDecimal linesTotal() {
        return lines.getItems().stream().map(PurchaseLine::lineTotal).reduce(Ui.zero(), BigDecimal::add);
    }

    private void showSuggestions(boolean show) {
        suggestions.setVisible(show);
        suggestions.setManaged(show);
    }

    private void showTotal() {
        total.setText("الإجمالي: " + Ui.money(lines.getItems().stream().map(PurchaseLine::lineTotal)
                .reduce(Ui.zero(), BigDecimal::add)) + " شيكل");
    }

    private void say(String text, boolean error) {
        message.getStyleClass().remove("error");
        if (error) {
            message.getStyleClass().add("error");
        }
        message.setText(text);
    }

    private void clear() {
        editing = null;
        editNote.setText("");
        saveButton.setText("حفظ فاتورة الشراء");
        clearButton.setText("تفريغ");
        lines.getItems().clear();
        picked = null;
        search.clear();
        quantity.clear();
        price.clear();
        cash.clear();
        electronic.clear();
        notes.clear();
        account.setValue(null);
        say("", false);
        showTotal();
    }
}
