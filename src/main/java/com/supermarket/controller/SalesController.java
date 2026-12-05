package com.supermarket.controller;

import com.supermarket.model.Account;
import com.supermarket.model.Customer;
import com.supermarket.model.InvoiceLine;
import com.supermarket.model.InvoicePayment;
import com.supermarket.model.PaymentMethod;
import com.supermarket.model.PaymentStatus;
import com.supermarket.model.Product;
import com.supermarket.service.BusinessException;
import com.supermarket.service.DebtService;
import com.supermarket.service.ProductService;
import com.supermarket.service.SaleDraft;
import com.supermarket.service.SaleService;
import com.supermarket.service.SalesDraftService;
import com.supermarket.util.DbValues;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.util.Duration;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public class SalesController {

    private static final int MAX_SUGGESTIONS = 8;
    private static final int QUICK_PRODUCTS = 12;
    // Shorter codes could be the start of a longer one, so they still need Enter.
    private static final int MIN_AUTO_BARCODE = 6;
    private final PauseTransition barcodePause = new PauseTransition(Duration.millis(300));
    private static final double CARD_WIDTH = 103;
    // Below this the invoice lines would be squeezed, so the product cards step aside.
    private static final double MIN_WIDTH_WITH_CARDS = 890;
    private static final double PRICE_WIDTH = 68;
    private static final double QUANTITY_WIDTH = 150;
    private static final double TOTAL_WIDTH = 72;
    private static final double REMOVE_WIDTH = 30;

    @FXML
    private BorderPane root;
    @FXML
    private VBox quickPanel;
    @FXML
    private ListView<List<Product>> quickRows;
    @FXML
    private TextField scanField;
    @FXML
    private Label message;
    @FXML
    private HBox header;
    @FXML
    private ListView<Long> rows;
    @FXML
    private ListView<Product> suggestions;
    @FXML
    private Label totalLabel;
    @FXML
    private Label countLabel;
    @FXML
    private Button clearButton;
    @FXML
    private ToggleGroup method;
    @FXML
    private ToggleButton cashButton;
    @FXML
    private ToggleButton electronicButton;
    @FXML
    private ToggleButton mixedButton;
    @FXML
    private HBox accountRow;
    @FXML
    private ComboBox<Account> accountCombo;
    @FXML
    private Button addAccountButton;
    @FXML
    private CheckBox creditCheck;
    @FXML
    private Button customerButton;
    @FXML
    private HBox amounts;
    @FXML
    private TextField cashField;
    @FXML
    private TextField electronicField;
    @FXML
    private Label restLabel;
    @FXML
    private Button saveButton;
    @FXML
    private Button holdButton;
    @FXML
    private HBox methods;
    @FXML
    private Label heldLabel;
    @FXML
    private Button transferButton;
    @FXML
    private Button printButton;
    private long lastSaved;
    // Earlier electronic payments moved to another account: payment id to account id.
    private final Map<Long, Long> newAccounts = new HashMap<>();

    private final SaleDraft draft = new SaleDraft();
    private final Map<Long, Row> rowsByProduct = new HashMap<>();
    private ProductService products;
    private SaleService saleService;
    private Customer customer;
    private final ReadOnlyStringWrapper customerName = new ReadOnlyStringWrapper("");
    // Null while typing a new sale.
    private SaleService.Editable editing;
    private Runnable editDone;
    // Draft persistence: when set, every change is saved to the database for crash recovery.
    private SalesDraftService drafts;
    private long draftId;
    private Long targetPendingInvoiceId;
    // Money already received on the pending invoice this basket continues.
    private BigDecimal deposit = BigDecimal.ZERO;
    // Skip persistence while loading a draft from the DB, or saves would cycle.
    private boolean loadingDraft;

    /** The widgets of one invoice line. They are updated in place so that a click is never lost. */
    private record Row(HBox box, Label name, TextField price, TextField quantity, Label total) {
    }

    @FXML
    private void initialize() {
        header.getChildren().addAll(
                grow(new Label("المنتج")),
                sized(new Label("السعر"), PRICE_WIDTH),
                sized(new Label("الكمية"), QUANTITY_WIDTH),
                sized(new Label("المجموع"), TOTAL_WIDTH),
                sized(new Label(), REMOVE_WIDTH));

        rows.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(Long productId, boolean empty) {
                super.updateItem(productId, empty);
                Row row = empty || productId == null ? null : rowsByProduct.get(productId);
                setGraphic(row == null ? null : row.box());
            }
        });

        // A list of card pairs: a ScrollPane does not paint its content in right-to-left.
        quickRows.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(List<Product> pair, boolean empty) {
                super.updateItem(pair, empty);
                setGraphic(empty || pair == null ? null
                        : new HBox(6, pair.stream()
                        .map(product -> card(product, () -> addProduct(product)))
                        .toArray(Button[]::new)));
            }
        });
        quickPanel.managedProperty().bind(quickPanel.visibleProperty());
        // Deferred: a change made in the middle of a layout pass is not laid out.
        root.widthProperty().addListener((property, previous, width) ->
                Platform.runLater(() -> quickPanel.setVisible(root.getWidth() >= MIN_WIDTH_WITH_CARDS)));

        suggestions.setPlaceholder(new Label("لا يوجد منتج مطابق"));
        suggestions.setFocusTraversable(false);
        suggestions.managedProperty().bind(suggestions.visibleProperty());
        suggestions.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(Product product, boolean empty) {
                super.updateItem(product, empty);
                setText(empty || product == null ? null
                        : product.name() + "   |   " + DbValues.formatPrice(product.salePrice()) + " شيكل");
            }
        });
        suggestions.setOnMouseClicked(event -> {
            Product picked = suggestions.getSelectionModel().getSelectedItem();
            if (picked != null) {
                addProduct(picked);
            }
        });

        scanField.textProperty().addListener((property, previous, text) -> {
            suggest(text);
            // Restarted on every character, so only a finished barcode is looked up.
            barcodePause.stop();
            String code = normalizeDigits(text);
            if (code.length() >= MIN_AUTO_BARCODE && code.chars().allMatch(Character::isDigit)) {
                barcodePause.playFromStart();
            }
        });
        barcodePause.setOnFinished(event -> addByBarcode());
        scanField.addEventFilter(KeyEvent.KEY_PRESSED, this::onScanKey);
        root.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.F9) {
                save();
                event.consume();
            } else if (event.getCode() == KeyCode.F10) {
                if (editing == null) {
                    hold();
                }
                event.consume();
            } else if (event.getCode() == KeyCode.F2) {
                focusScan();
                event.consume();
            } else if (event.getCode().isDigitKey()
                    && !(root.getScene().getFocusOwner() instanceof TextInputControl)) {
                // A scan while nothing is selected still belongs in the search box.
                scanField.requestFocus();
            }
        });
        accountCombo.setConverter(new StringConverter<>() {
            @Override
            public String toString(Account account) {
                return account == null ? "" : account.owner() + " - " + account.name();
            }

            @Override
            public Account fromString(String text) {
                return null;
            }
        });
        addAccountButton.setGraphic(Icons.of(Icons.PLUS));
        method.selectedToggleProperty().addListener((property, previous, selected) -> {
            if (selected == null) {
                method.selectToggle(previous);
            } else {
                showPayment();
            }
        });
        cashField.textProperty().addListener((property, previous, text) -> showRest());
        electronicField.textProperty().addListener((property, previous, text) -> showRest());
        creditCheck.selectedProperty().addListener((property, previous, credit) -> showPayment());
        method.selectToggle(electronicButton);
        showCustomer(null);
        showPayment();
        refreshTotals();
    }

    void setUp(ProductService products, SaleService saleService) {
        this.products = products;
        this.saleService = saleService;
        try {
            accountCombo.getItems().setAll(saleService.accounts());
        } catch (SQLException e) {
            databaseError(e);
        }
        // Save state to the backing draft whenever payment inputs change.
        cashField.textProperty().addListener((property, previous, text) -> persistDraft());
        electronicField.textProperty().addListener((property, previous, text) -> persistDraft());
        method.selectedToggleProperty().addListener((property, previous, selected) -> persistDraft());
        creditCheck.selectedProperty().addListener((property, previous, selected) -> persistDraft());
        accountCombo.valueProperty().addListener((property, previous, account) -> persistDraft());
        refreshQuickProducts();
        focusScan();
    }

    /** Binds this view to a persistent draft. All changes are written through for crash recovery. */
    void bindDraft(long draftId, Long targetInvoiceId, SalesDraftService drafts) {
        this.draftId = draftId;
        this.targetPendingInvoiceId = targetInvoiceId;
        this.drafts = drafts;
    }

    /** Empty until a customer is chosen. */
    ReadOnlyStringProperty customerName() {
        return customerName.getReadOnlyProperty();
    }

    long draftId() {
        return draftId;
    }

    Long targetInvoiceId() {
        return targetPendingInvoiceId;
    }

    /** What the buyer still has to pay for this basket. */
    private BigDecimal due() {
        return draft.total().subtract(deposit).max(BigDecimal.ZERO);
    }

    /** Replaces the view's contents from a saved draft. Persistence is paused while loading. */
    void loadDraft(com.supermarket.model.SalesDraft d) {
        loadingDraft = true;
        try {
            reset();
            if (d.customerId() != null) {
                try {
                    saleService.searchCustomers("").stream()
                            .filter(cu -> cu.id() == d.customerId())
                            .findFirst().ifPresent(this::showCustomer);
                } catch (SQLException e) {
                    databaseError(e);
                }
            }
            if (d.accountId() != null) {
                accountCombo.getItems().stream()
                        .filter(a -> a.id() == d.accountId())
                        .findFirst().ifPresent(accountCombo.getSelectionModel()::select);
            }
            switch (d.paymentMethod()) {
                case "electronic" -> method.selectToggle(electronicButton);
                case "mixed" -> method.selectToggle(mixedButton);
                default -> method.selectToggle(cashButton);
            }
            creditCheck.setSelected(d.creditMode());
            if (d.cash().signum() > 0) {
                cashField.setText(DbValues.formatPrice(d.cash()));
            }
            if (d.electronic().signum() > 0) {
                electronicField.setText(DbValues.formatPrice(d.electronic()));
            }
            if (!d.lines().isEmpty()) {
                draft.load(d.lines());
                for (InvoiceLine line : d.lines()) {
                    rowsByProduct.put(line.productId(), createRow(line.productId()));
                    show(line);
                    rows.getItems().add(line.productId());
                }
            }
            if (targetPendingInvoiceId != null) {
                try {
                    deposit = saleService.deposit(targetPendingInvoiceId);
                    heldLabel.setText("المقبوض سابقاً: " + money(deposit));
                    visible(heldLabel, true);
                } catch (BusinessException e) {
                    showMessage(e.getMessage(), true);
                } catch (SQLException e) {
                    databaseError(e);
                }
                saveButton.setText("حفظ وإكمال (F9)");
                holdButton.setText("حفظ معلقة");
                showMessage("متابعة فاتورة معلقة", false);
            }
            refreshTotals();
        } finally {
            loadingDraft = false;
        }
    }

    /** Called after every mutation to keep the on-disk draft in sync. */
    private void persistDraft() {
        if (loadingDraft || drafts == null || draftId == 0 || editing != null) {
            return;
        }
        try {
            String methodName = method.getSelectedToggle() == electronicButton ? "electronic"
                    : method.getSelectedToggle() == mixedButton ? "mixed" : "cash";
            Account account = accountCombo.getValue();
            BigDecimal cash = cashField.getText().isBlank() ? BigDecimal.ZERO : parseOrZero(cashField.getText());
            BigDecimal electronic = electronicField.getText().isBlank() ? BigDecimal.ZERO
                    : parseOrZero(electronicField.getText());
            drafts.save(draftId, customer == null ? null : customer.id(), cash, electronic,
                    account == null ? null : account.id(), methodName, creditCheck.isSelected(), draft.lines());
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    private static BigDecimal parseOrZero(String text) {
        try {
            return new BigDecimal(normalizeDigits(text));
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    /** Called again when products, prices or the sales ranking may have changed. */
    void refreshQuickProducts() {
        try {
            List<Product> best = products.mostSold(QUICK_PRODUCTS);
            List<List<Product>> pairs = new ArrayList<>();
            for (int i = 0; i < best.size(); i += 2) {
                pairs.add(best.subList(i, Math.min(i + 2, best.size())));
            }
            quickRows.getItems().setAll(pairs);
        } catch (SQLException e) {
            databaseError(e);
        }
    }

    static Button card(Product product, Runnable onClick) {
        Label name = new Label(product.name());
        name.getStyleClass().add("card-name");
        name.setWrapText(true);
        name.setMaxHeight(40);
        Label price = new Label(DbValues.formatPrice(product.salePrice()) + " شيكل");
        price.getStyleClass().add("card-price");
        VBox content = new VBox(2, name, price);
        content.setAlignment(Pos.CENTER);
        Button card = new Button(null, content);
        card.getStyleClass().add("product-card");
        card.setMinSize(CARD_WIDTH, 70);
        card.setPrefSize(CARD_WIDTH, 70);
        card.setMaxSize(CARD_WIDTH, 70);
        card.setAccessibleText(product.name());
        card.setFocusTraversable(false);
        card.setOnAction(event -> onClick.run());
        return card;
    }

    /** Turns this screen into the editor of a saved invoice. */
    void edit(SaleService.Editable invoice, Runnable done) {
        editing = invoice;
        editDone = done;
        draft.load(invoice.invoice().lines());
        for (InvoiceLine line : draft.lines()) {
            rowsByProduct.put(line.productId(), createRow(line.productId()));
            show(line);
            rows.getItems().add(line.productId());
        }
        showCustomer(invoice.customer());
        visible(creditCheck, false);
        visible(holdButton, false);
        visible(heldLabel, true);
        heldLabel.setText("المقبوض سابقاً: " + money(invoice.held()));
        saveButton.setText("حفظ التعديل (F9)");
        clearButton.setText("إلغاء التعديل");
        showMessage("تعديل الفاتورة رقم " + invoice.invoice().invoiceNumber(), false);
        refreshTotals();
        showTransfers();
    }

    private List<InvoicePayment> transfers() {
        return editing.invoice().payments().stream()
                .filter(p -> p.method() == PaymentMethod.ELECTRONIC && p.status() == PaymentStatus.ACTIVE)
                .toList();
    }

    private void showTransfers() {
        List<InvoicePayment> transfers = transfers();
        visible(transferButton, !transfers.isEmpty());
        if (transfers.size() == 1) {
            long id = newAccounts.getOrDefault(transfers.getFirst().id(), transfers.getFirst().accountId());
            String name = accountCombo.getItems().stream().filter(a -> a.id() == id)
                    .map(a -> accountCombo.getConverter().toString(a)).findFirst().orElse("");
            transferButton.setText("حساب التحويل: " + name + " (تغيير)");
        } else {
            transferButton.setText("تغيير حسابات التحويل");
        }
    }

    @FXML
    private void changeTransferAccounts() {
        ButtonType apply = new ButtonType("تم", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = new ButtonType("إلغاء", ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert dialog = Dialogs.alert(root, Alert.AlertType.NONE, "", apply, cancel);
        VBox form = new VBox(8);
        form.setPrefWidth(380);
        Map<Long, ComboBox<Account>> chosen = new HashMap<>();
        for (InvoicePayment payment : transfers()) {
            ComboBox<Account> combo = new ComboBox<>();
            combo.setConverter(accountCombo.getConverter());
            combo.setMaxWidth(Double.MAX_VALUE);
            combo.getItems().setAll(accountCombo.getItems());
            long current = newAccounts.getOrDefault(payment.id(), payment.accountId());
            combo.getItems().stream().filter(a -> a.id() == current).findFirst().ifPresent(combo::setValue);
            chosen.put(payment.id(), combo);
            form.getChildren().addAll(new Label("تحويل " + money(payment.amount()) + " شيكل وصل إلى:"), combo);
        }
        Button add = new Button("حساب جديد");
        add.getStyleClass().add("secondary");
        add.setOnAction(event -> Dialogs.newAccount(root).ifPresent(entered -> {
            try {
                saleService.addAccount(entered.name(), entered.owner());
                List<Account> all = saleService.accounts();
                accountCombo.getItems().setAll(all);
                for (ComboBox<Account> combo : chosen.values()) {
                    Account kept = combo.getValue();
                    combo.getItems().setAll(all);
                    combo.setValue(kept);
                }
            } catch (BusinessException e) {
                showMessage(e.getMessage(), true);
            } catch (SQLException e) {
                databaseError(e);
            }
        }));
        form.getChildren().add(add);
        dialog.getDialogPane().setContent(form);
        if (dialog.showAndWait().filter(apply::equals).isPresent()) {
            for (InvoicePayment payment : transfers()) {
                Account account = chosen.get(payment.id()).getValue();
                if (account != null && account.id() != payment.accountId()) {
                    newAccounts.put(payment.id(), account.id());
                } else {
                    newAccounts.remove(payment.id());
                }
            }
            showTransfers();
            showMessage(newAccounts.isEmpty() ? "" : "اضغط حفظ التعديل لتثبيت الحساب الجديد.", false);
        }
        focusScan();
    }

    /** While editing: positive is still to be collected, negative must be given back. */
    private BigDecimal difference() {
        return draft.total().subtract(editing.held());
    }

    /** Shows only the boxes the chosen method needs. */
    private void showPayment() {
        Toggle selected = method.getSelectedToggle();
        if (editing != null) {
            int due = difference().signum();
            visible(methods, due != 0);
            visible(accountRow, due != 0 && selected != cashButton);
            visible(customerButton, true);
            visible(amounts, due > 0);
            visible(electronicField, due > 0 && selected == mixedButton);
            cashField.setPromptText(selected == mixedButton ? "نقدي" : "المقبوض الآن");
            showRest();
            return;
        }
        boolean credit = creditCheck.isSelected();
        boolean mixed = selected == mixedButton;
        visible(accountRow, selected != cashButton);
        visible(customerButton, true);
        visible(amounts, credit || mixed);
        // On credit one box holds what is paid now. A mixed credit sale needs both parts.
        visible(electronicField, credit && mixed);
        cashField.setPromptText(!credit || mixed ? "نقدي" : "المدفوع الآن");
        showRest();
    }

    /** Under the boxes: the electronic part of a mixed sale, or the debt of a credit sale. */
    private void showRest() {
        String text = "";
        try {
            if (editing != null) {
                if (difference().signum() < 0) {
                    text = "يرجع للزبون: " + money(difference().negate());
                } else if (difference().signum() > 0) {
                    Paid paid = typedPayment();
                    text = "الباقي دين: " + money(difference().subtract(paid.cash()).subtract(paid.electronic()));
                }
            } else if (creditCheck.isSelected()) {
                Paid paid = typedPayment();
                text = "الباقي دين: " + money(due().subtract(paid.cash()).subtract(paid.electronic()));
            } else if (method.getSelectedToggle() == mixedButton && !cashField.getText().isBlank()) {
                text = "إلكتروني: " + money(due().subtract(parse(cashField.getText())));
            }
        } catch (BusinessException e) {
            text = e.getMessage();
        }
        restLabel.setText(text);
        visible(restLabel, !text.isEmpty());
    }

    private record Paid(BigDecimal cash, BigDecimal electronic) {
    }

    private Paid typedPayment() {
        Toggle selected = method.getSelectedToggle();
        BigDecimal total = due();
        if (editing != null) {
            BigDecimal due = difference();
            if (due.signum() == 0) {
                return new Paid(BigDecimal.ZERO, BigDecimal.ZERO);
            }
            if (due.signum() < 0) {
                if (selected == mixedButton) {
                    throw new BusinessException("الإرجاع يكون نقدياً أو إلكترونياً.");
                }
                return selected == cashButton ? new Paid(due.negate(), BigDecimal.ZERO)
                        : new Paid(BigDecimal.ZERO, due.negate());
            }
        } else if (!creditCheck.isSelected()) {
            if (selected == cashButton) {
                return new Paid(total, BigDecimal.ZERO);
            }
            if (selected == electronicButton) {
                return new Paid(BigDecimal.ZERO, total);
            }
            BigDecimal cash = amount(cashField);
            return new Paid(cash, total.subtract(cash));
        }
        if (selected == cashButton) {
            return new Paid(amount(cashField), BigDecimal.ZERO);
        }
        if (selected == electronicButton) {
            return new Paid(BigDecimal.ZERO, amount(cashField));
        }
        return new Paid(amount(cashField), amount(electronicField));
    }

    /** An empty box means nothing was paid that way. */
    private static BigDecimal amount(TextField field) {
        if (field.getText().isBlank()) {
            return BigDecimal.ZERO;
        }
        BigDecimal value = parse(field.getText());
        if (value.signum() < 0 || value.stripTrailingZeros().scale() > 2) {
            throw new BusinessException("المبلغ المدفوع غير صحيح.");
        }
        return value;
    }

    private static String money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static void visible(Region node, boolean show) {
        node.setVisible(show);
        node.setManaged(show);
    }

    @FXML
    private void chooseCustomer() {
        CustomerPicker.choose(root, saleService).ifPresent(this::showCustomer);
        focusScan();
    }

    private void showCustomer(Customer chosen) {
        customer = chosen;
        customerButton.setText(chosen == null ? "اختر الزبون (اختياري)" : CustomerPicker.describe(chosen));
        customerName.set(chosen == null ? "" : chosen.name());
        persistDraft();
    }

    @FXML
    private void addAccount() {
        Dialogs.newAccount(root).ifPresent(entered -> {
            try {
                long id = saleService.addAccount(entered.name(), entered.owner());
                accountCombo.getItems().setAll(saleService.accounts());
                accountCombo.getItems().stream().filter(a -> a.id() == id).findFirst()
                        .ifPresent(accountCombo.getSelectionModel()::select);
            } catch (BusinessException e) {
                showMessage(e.getMessage(), true);
            } catch (SQLException e) {
                databaseError(e);
            }
        });
        focusScan();
    }

    @FXML
    private void save() {
        if (draft.lines().isEmpty()) {
            return;
        }
        try {
            applyTypedValues();
            if (editing != null) {
                saveEdit();
                return;
            }
            BigDecimal total = draft.total();
            boolean credit = creditCheck.isSelected();
            Paid paid = typedPayment();
            BigDecimal debt = due().subtract(paid.cash()).subtract(paid.electronic());
            if (!credit && method.getSelectedToggle() == mixedButton
                    && (paid.cash().signum() <= 0 || paid.electronic().signum() <= 0)) {
                throw new BusinessException("المبلغ النقدي يجب أن يكون أكبر من صفر وأقل من الإجمالي.");
            }
            if (credit && debt.signum() <= 0) {
                throw new BusinessException("المدفوع يغطي الفاتورة. ألغِ خيار البيع بالدين.");
            }
            Account account = accountCombo.getValue();
            Long accountId = paid.electronic().signum() > 0 && account != null ? account.id() : null;
            Customer debtor = credit ? customer : null;
            if (!acceptWarnings(null)) {
                return;
            }
            long number;
            if (targetPendingInvoiceId != null) {
                saleService.completeFromPending(targetPendingInvoiceId, draft.lines(), paid.cash(),
                        paid.electronic(), accountId, customer == null ? null : customer.id());
                number = saleService.receiptById(targetPendingInvoiceId).invoice().invoiceNumber();
            } else {
                number = saleService.save(draft.lines(), paid.cash(), paid.electronic(), accountId,
                        customer == null ? null : customer.id());
            }
            commitDone(number);
            lastSaved = number;
            printButton.setText("طباعة إيصال الفاتورة " + number);
            visible(printButton, true);
            String done = "تم حفظ الفاتورة رقم " + number + " بمبلغ " + DbValues.formatPrice(total) + " شيكل";
            if (debtor != null) {
                done += "، دين على " + debtor.name() + ": " + money(debt);
            }
            showMessage(done, false);
        } catch (BusinessException e) {
            showMessage(e.getMessage(), true);
        } catch (SQLException e) {
            databaseError(e);
        }
        focusScan();
    }

    private boolean acceptWarnings(Long editingId) throws SQLException {
        List<String> warnings = saleService.warnings(draft.lines(), editingId);
        return warnings.isEmpty()
                || Dialogs.confirm(root, String.join("\n", warnings) + "\n\nمتابعة الحفظ؟", "متابعة");
    }

    /** Saves the current basket as pending: nothing counts until it becomes completed. */
    @FXML
    private void hold() {
        if (draft.lines().isEmpty()) {
            return;
        }
        try {
            applyTypedValues();
            // Holding takes no money unless an amount was typed: a plain cash basket is not paid yet.
            Paid paid = creditCheck.isSelected() ? typedPayment() : new Paid(BigDecimal.ZERO, BigDecimal.ZERO);
            Account account = accountCombo.getValue();
            Long accountId = paid.electronic().signum() > 0 && account != null ? account.id() : null;
            Long customerId = customer == null ? null : customer.id();
            long number;
            if (targetPendingInvoiceId != null) {
                saleService.updatePending(targetPendingInvoiceId, draft.lines(), paid.cash(), paid.electronic(),
                        accountId, customerId);
                number = saleService.receiptById(targetPendingInvoiceId).invoice().invoiceNumber();
            } else {
                number = saleService.hold(draft.lines(), paid.cash(), paid.electronic(), accountId, customerId);
            }
            commitDone(number);
            showMessage("عُلّقت الفاتورة رقم " + number + ". اعرضها لاحقاً من قائمة الفواتير.", false);
        } catch (BusinessException e) {
            showMessage(e.getMessage(), true);
        } catch (SQLException e) {
            databaseError(e);
        }
        focusScan();
    }

    /** Empties the basket after it was saved or held. A tab stays open and gets a fresh draft. */
    private void commitDone(long number) throws SQLException {
        long done = draftId;
        draftId = 0;
        if (drafts != null && done > 0) {
            drafts.delete(done);
        }
        reset();
        if (drafts != null) {
            targetPendingInvoiceId = null;
            deposit = BigDecimal.ZERO;
            visible(heldLabel, false);
            saveButton.setText("حفظ الفاتورة (F9)");
            holdButton.setText("تعليق (F10)");
            draftId = drafts.createEmpty(0, null);
        }
        refreshQuickProducts();
    }

    @FXML
    private void printLast() {
        try {
            ReceiptPrinter.print(root, saleService.receipt(lastSaved));
        } catch (BusinessException e) {
            showMessage(e.getMessage(), true);
        } catch (SQLException e) {
            databaseError(e);
        }
        focusScan();
    }

    private void saveEdit() throws SQLException {
        Paid paid = typedPayment();
        if (difference().signum() < 0 && !Dialogs.confirm(root,
                "سيُسجَّل إرجاع " + money(difference().negate()) + " شيكل للزبون. حفظ التعديل؟", "حفظ")) {
            return;
        }
        Account account = accountCombo.getValue();
        Long customerId = customer == null ? null : customer.id();
        BigDecimal unpaid = difference().subtract(paid.cash()).subtract(paid.electronic()).max(BigDecimal.ZERO);
        BigDecimal back = saleService.excessAfter(editing.invoice().id(), customerId, unpaid);
        DebtService.RefundBy debtRefund = null;
        if (back.signum() > 0) {
            var chosen = DebtsDialog.askRefund(root, saleService.accounts(), back);
            if (chosen.isEmpty()) {
                return;
            }
            debtRefund = chosen.get();
        }
        if (!acceptWarnings(editing.invoice().id())) {
            return;
        }
        saleService.edit(editing.invoice().id(), draft.lines(), paid.cash(), paid.electronic(),
                paid.electronic().signum() > 0 && account != null ? account.id() : null,
                customerId, newAccounts, debtRefund);
        editDone.run();
    }

    /** F9 can be pressed while a box still holds a value that was not applied yet. */
    private void applyTypedValues() {
        for (InvoiceLine line : draft.lines()) {
            Row row = rowsByProduct.get(line.productId());
            if (!row.price().getText().equals(row.price().getUserData())) {
                show(draft.setPrice(line.productId(), parse(row.price().getText())));
            }
            if (!row.quantity().getText().equals(row.quantity().getUserData())) {
                show(draft.setQuantity(line.productId(), parse(row.quantity().getText())));
            }
        }
    }

    /** Back to an empty cash invoice. */
    private void reset() {
        // Rows leave the draft first, so a box that loses focus now has nothing to apply.
        draft.clear();
        rows.getItems().clear();
        rowsByProduct.clear();
        scanField.clear();
        cashField.clear();
        electronicField.clear();
        creditCheck.setSelected(false);
        showCustomer(null);
        accountCombo.getSelectionModel().clearSelection();
        method.selectToggle(electronicButton);
        refreshTotals();
    }

    /** Accounts may have been added or renamed on their own page since this screen was built. */
    void refreshAccounts() {
        Account chosen = accountCombo.getValue();
        try {
            accountCombo.getItems().setAll(saleService.accounts());
        } catch (SQLException e) {
            databaseError(e);
            return;
        }
        if (chosen != null) {
            accountCombo.getItems().stream().filter(a -> a.id() == chosen.id()).findFirst()
                    .ifPresent(accountCombo.getSelectionModel()::select);
        }
    }

    void focusScan() {
        Platform.runLater(() -> {
            scanField.requestFocus();
            scanField.selectAll();
        });
    }

    private void onScanKey(KeyEvent event) {
        switch (event.getCode()) {
            case ENTER -> submit();
            case ESCAPE -> {
                scanField.clear();
                showMessage("", false);
            }
            case DOWN -> moveSelection(1);
            case UP -> moveSelection(-1);
            default -> {
                return;
            }
        }
        event.consume();
    }

    private void moveSelection(int step) {
        int size = suggestions.getItems().size();
        if (!suggestions.isVisible() || size == 0) {
            return;
        }
        int next = Math.clamp(suggestions.getSelectionModel().getSelectedIndex() + step, 0, size - 1);
        suggestions.getSelectionModel().select(next);
        suggestions.scrollTo(next);
    }

    private void suggest(String text) {
        String wanted = normalizeDigits(text);
        if (wanted.isEmpty() || products == null) {
            suggestions.setVisible(false);
            return;
        }
        showMessage("", false);
        try {
            List<Product> found = products.search(wanted, null);
            suggestions.getItems().setAll(found.subList(0, Math.min(found.size(), MAX_SUGGESTIONS)));
            suggestions.getSelectionModel().clearSelection();
            // Digits are a barcode: part of a barcode must never pick a product by itself.
            if (!wanted.chars().allMatch(Character::isDigit)) {
                suggestions.getSelectionModel().selectFirst();
            }
            suggestions.setVisible(true);
        } catch (SQLException e) {
            databaseError(e);
        }
    }

    /** A complete barcode adds its product without Enter. Anything else waits for the cashier. */
    private void addByBarcode() {
        try {
            products.findByBarcode(normalizeDigits(scanField.getText())).ifPresent(this::addProduct);
        } catch (SQLException e) {
            databaseError(e);
        }
    }

    private void submit() {
        String text = normalizeDigits(scanField.getText());
        if (text.isEmpty()) {
            return;
        }
        try {
            Product product = products.findByBarcode(text)
                    .orElseGet(() -> suggestions.getSelectionModel().getSelectedItem());
            if (product == null) {
                suggestions.setVisible(false);
                showMessage("لا يوجد منتج بالباركود أو الاسم: " + text, true);
                // Selected, so the next scan replaces it.
                scanField.selectAll();
                return;
            }
            addProduct(product);
        } catch (SQLException e) {
            databaseError(e);
        }
    }

    /** True if this basket has at least one line. */
    boolean hasLines() {
        return !draft.lines().isEmpty();
    }

    void addProduct(Product product) {
        attempt(() -> {
            InvoiceLine line = draft.add(product);
            Row row = rowsByProduct.computeIfAbsent(line.productId(), this::createRow);
            show(line);
            if (!rows.getItems().contains(line.productId())) {
                rows.getItems().add(line.productId());
            }
            rowsByProduct.values().forEach(other -> other.box().getStyleClass().remove("recent"));
            row.box().getStyleClass().add("recent");
            showMessage("أضيف: " + line.productName() + " × " + plain(line.quantity()), false);
            rows.scrollTo(Long.valueOf(line.productId()));
            persistDraft();
        });
        scanField.clear();
        focusScan();
    }

    private Row createRow(long productId) {
        Label name = new Label();
        TextField price = new TextField();
        TextField quantity = new TextField();
        Label total = new Label();
        name.setWrapText(true);
        price.getStyleClass().add("line-field");
        quantity.getStyleClass().add("line-field");
        price.setAccessibleText("سعر الوحدة");
        quantity.setAccessibleText("الكمية");

        onCommit(price, value -> show(draft.setPrice(productId, value)), productId);
        onCommit(quantity, value -> show(draft.setQuantity(productId, value)), productId);

        Button less = iconButton(Icons.MINUS, "إنقاص الكمية", () -> step(productId, BigDecimal.ONE.negate()));
        Button more = iconButton(Icons.PLUS, "زيادة الكمية", () -> step(productId, BigDecimal.ONE));
        Button remove = iconButton(Icons.CLOSE, "حذف السطر", () -> removeLine(productId));
        HBox stepper = new HBox(4, more, quantity, less);
        stepper.setAlignment(Pos.CENTER);
        // The wrapped name needs its real width, or the row is measured far too tall.
        name.prefWidthProperty().bind(rows.widthProperty().subtract(
                PRICE_WIDTH + QUANTITY_WIDTH + TOTAL_WIDTH + REMOVE_WIDTH + 52));
        quantity.setPrefWidth(10);
        HBox.setHgrow(quantity, Priority.ALWAYS);

        name.setMinWidth(60);
        name.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(name, Priority.ALWAYS);
        HBox box = new HBox(name, sized(price, PRICE_WIDTH), sized(stepper, QUANTITY_WIDTH),
                sized(total, TOTAL_WIDTH), sized(remove, REMOVE_WIDTH));
        box.getStyleClass().add("sale-row");
        total.getStyleClass().add("line-total");
        return new Row(box, name, price, quantity, total);
    }

    /** Enter or leaving the box applies the value. A bad value is explained and the old one comes back. */
    private void onCommit(TextField field, Consumer<BigDecimal> apply, long productId) {
        Runnable commit = () -> {
            InvoiceLine line = find(productId);
            // Untouched boxes have nothing to apply, and must not wipe an error message.
            if (line == null || field.getText().equals(field.getUserData())) {
                return;
            }
            attempt(() -> {
                apply.accept(parse(field.getText()));
                showMessage("", false);
                persistDraft();
            });
            show(find(productId));
        };
        field.setOnAction(event -> {
            commit.run();
            focusScan();
        });
        field.focusedProperty().addListener((property, was, focused) -> {
            if (!focused) {
                commit.run();
            }
        });
    }

    private void step(long productId, BigDecimal change) {
        BigDecimal next = find(productId).quantity().add(change);
        if (next.signum() > 0) {
            attempt(() -> {
                show(draft.setQuantity(productId, next));
                persistDraft();
            });
        }
    }

    private void removeLine(long productId) {
        draft.remove(productId);
        rows.getItems().remove(Long.valueOf(productId));
        rowsByProduct.remove(productId);
        showMessage("", false);
        refreshTotals();
        persistDraft();
        focusScan();
    }

    @FXML
    private void clearInvoice() {
        if (editing != null) {
            if (Dialogs.confirm(root, "الخروج دون حفظ التعديل؟", "خروج")) {
                editDone.run();
            }
            return;
        }
        if (Dialogs.confirm(root, "تفريغ كل أسطر الفاتورة؟", "تفريغ")) {
            reset();
            showMessage("", false);
        }
        focusScan();
    }

    private void show(InvoiceLine line) {
        Row row = rowsByProduct.get(line.productId());
        row.name().setText(line.unit().isBlank() ? line.productName() : line.productName() + " (" + line.unit() + ")");
        row.price().setText(DbValues.formatPrice(line.unitPrice()));
        row.quantity().setText(plain(line.quantity()));
        row.total().setText(DbValues.formatPrice(line.lineTotal()));
        row.price().setUserData(row.price().getText());
        row.quantity().setUserData(row.quantity().getText());
        refreshTotals();
    }

    private void refreshTotals() {
        int count = draft.lines().size();
        totalLabel.setText(DbValues.formatPrice(draft.total()));
        countLabel.setText("عدد الأصناف: " + count);
        clearButton.setDisable(editing == null && count == 0);
        saveButton.setDisable(count == 0);
        showPayment();
    }

    private InvoiceLine find(long productId) {
        return draft.lines().stream().filter(line -> line.productId() == productId).findFirst().orElse(null);
    }

    private void attempt(Runnable action) {
        try {
            action.run();
        } catch (BusinessException e) {
            showMessage(e.getMessage(), true);
        }
    }

    private void showMessage(String text, boolean error) {
        message.setText(text);
        message.getStyleClass().remove("error");
        if (error) {
            message.getStyleClass().add("error");
        }
    }

    private void databaseError(SQLException e) {
        e.printStackTrace();
        showMessage("تعذر الوصول إلى قاعدة البيانات.", true);
    }

    private static BigDecimal parse(String text) {
        try {
            return new BigDecimal(normalizeDigits(text));
        } catch (NumberFormatException e) {
            throw new BusinessException("اكتب رقماً صحيحاً.");
        }
    }

    /** Arabic keyboard digits and decimal marks become the ordinary ones. */
    static String normalizeDigits(String text) {
        StringBuilder result = new StringBuilder();
        for (char ch : text.strip().toCharArray()) {
            if (ch >= '٠' && ch <= '٩') {
                result.append((char) ('0' + ch - '٠'));
            } else {
                result.append(ch == '٫' ? '.' : ch);
            }
        }
        return result.toString();
    }

    private static String plain(BigDecimal quantity) {
        return quantity.stripTrailingZeros().toPlainString();
    }

    private static Button iconButton(String icon, String label, Runnable action) {
        Button button = new Button(null, Icons.of(icon));
        button.getStyleClass().addAll("secondary", "icon-button");
        button.setAccessibleText(label);
        // Focus stays where it is, so the scanner keeps working after a click.
        button.setFocusTraversable(false);
        button.setOnAction(event -> action.run());
        return button;
    }

    private static <T extends Region> T grow(T node) {
        node.setMinWidth(60);
        node.setPrefWidth(60);
        node.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(node, Priority.ALWAYS);
        return node;
    }

    private static <T extends Region> T sized(T node, double width) {
        node.setMinWidth(width);
        node.setPrefWidth(width);
        node.setMaxWidth(width);
        return node;
    }
}
