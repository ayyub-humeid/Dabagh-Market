package com.supermarket.controller;

import com.supermarket.model.Account;
import com.supermarket.model.InvoiceLine;
import com.supermarket.model.Product;
import com.supermarket.service.BusinessException;
import com.supermarket.service.ProductService;
import com.supermarket.service.SaleDraft;
import com.supermarket.service.SaleService;
import com.supermarket.util.DbValues;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public class SalesController {

    private static final int MAX_SUGGESTIONS = 8;
    private static final double PRICE_WIDTH = 68;
    private static final double QUANTITY_WIDTH = 120;
    private static final double TOTAL_WIDTH = 72;
    private static final double REMOVE_WIDTH = 30;

    @FXML
    private BorderPane root;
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
    private VBox mixedBox;
    @FXML
    private TextField cashField;
    @FXML
    private Label restLabel;
    @FXML
    private Button saveButton;

    private final SaleDraft draft = new SaleDraft();
    private final Map<Long, Row> rowsByProduct = new HashMap<>();
    private ProductService products;
    private SaleService saleService;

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

        scanField.textProperty().addListener((property, previous, text) -> suggest(text));
        scanField.addEventFilter(KeyEvent.KEY_PRESSED, this::onScanKey);
        root.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.F9) {
                save();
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
                showMethod(selected);
            }
        });
        cashField.textProperty().addListener((property, previous, text) -> showRest());
        method.selectToggle(cashButton);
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
        focusScan();
    }

    private void showMethod(Toggle selected) {
        boolean usesAccount = selected != cashButton;
        accountRow.setVisible(usesAccount);
        accountRow.setManaged(usesAccount);
        mixedBox.setVisible(selected == mixedButton);
        mixedBox.setManaged(selected == mixedButton);
        showRest();
    }

    /** In a mixed payment, what is not cash is electronic. */
    private void showRest() {
        String text = "";
        if (!cashField.getText().isBlank()) {
            try {
                BigDecimal rest = draft.total().subtract(parse(cashField.getText()));
                text = "إلكتروني: " + rest.setScale(2, RoundingMode.HALF_UP).toPlainString();
            } catch (BusinessException e) {
                text = e.getMessage();
            }
        }
        restLabel.setText(text);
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
            BigDecimal total = draft.total();
            BigDecimal cash = total;
            if (method.getSelectedToggle() == electronicButton) {
                cash = BigDecimal.ZERO;
            } else if (method.getSelectedToggle() == mixedButton) {
                cash = parse(cashField.getText());
                if (cash.signum() <= 0 || cash.compareTo(total) >= 0 || cash.stripTrailingZeros().scale() > 2) {
                    throw new BusinessException("المبلغ النقدي يجب أن يكون أكبر من صفر وأقل من الإجمالي.");
                }
            }
            BigDecimal electronic = total.subtract(cash);
            Account account = accountCombo.getValue();
            Long accountId = electronic.signum() > 0 && account != null ? account.id() : null;
            long number = saleService.save(draft.lines(), cash, electronic, accountId);
            reset();
            showMessage("تم حفظ الفاتورة رقم " + number + " بمبلغ " + DbValues.formatPrice(total) + " شيكل", false);
        } catch (BusinessException e) {
            showMessage(e.getMessage(), true);
        } catch (SQLException e) {
            databaseError(e);
        }
        focusScan();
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
        accountCombo.getSelectionModel().clearSelection();
        method.selectToggle(cashButton);
        refreshTotals();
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

    private void addProduct(Product product) {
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
            attempt(() -> show(draft.setQuantity(productId, next)));
        }
    }

    private void removeLine(long productId) {
        draft.remove(productId);
        rows.getItems().remove(Long.valueOf(productId));
        rowsByProduct.remove(productId);
        showMessage("", false);
        refreshTotals();
        focusScan();
    }

    @FXML
    private void clearInvoice() {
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
        clearButton.setDisable(count == 0);
        saveButton.setDisable(count == 0);
        showRest();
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
    private static String normalizeDigits(String text) {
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
