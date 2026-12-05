package com.supermarket.controller;

import com.supermarket.model.Category;
import com.supermarket.model.Product;
import com.supermarket.service.BusinessException;
import com.supermarket.service.ProductService;
import com.supermarket.util.DbValues;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

public class ProductsController {

    @FunctionalInterface
    private interface Action {
        void run() throws SQLException;
    }

    @FXML
    private TextField nameOrBarcodeField;
    @FXML
    private ComboBox<Category> categoryCombo;
    @FXML
    private TableView<Product> table;
    @FXML
    private TableColumn<Product, String> barcodeColumn;
    @FXML
    private TableColumn<Product, String> nameColumn;
    @FXML
    private TableColumn<Product, String> categoryColumn;
    @FXML
    private TableColumn<Product, String> purchaseColumn;
    @FXML
    private TableColumn<Product, String> saleColumn;
    @FXML
    private TableColumn<Product, String> quantityColumn;
    @FXML
    private TableColumn<Product, String> unitColumn;

    @FXML
    private TextField barcodeField;
    @FXML
    private TextField productNameField;
    @FXML
    private ComboBox<Category> editCategoryCombo;
    @FXML
    private TextField unitField;
    @FXML
    private TextField purchaseField;
    @FXML
    private TextField saleField;
    @FXML
    private Button saveButton;
    @FXML
    private Button cancelButton;
    @FXML
    private Button editButton;
    @FXML
    private Button deleteButton;
    @FXML
    private Button stockButton;

    private final ObservableList<Product> products = FXCollections.observableArrayList();
    private final FilteredList<Product> visible = new FilteredList<>(products);
    private final ObservableList<Category> categories = FXCollections.observableArrayList();
    private ProductService service;
    private Product editing;

    @FXML
    private void initialize() {
        barcodeColumn.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().barcode()));
        nameColumn.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().name()));
        categoryColumn.setCellValueFactory(cell -> new SimpleStringProperty(
                cell.getValue().categoryId() == null ? "—" :
                        categories.stream().filter(c -> c.id() == cell.getValue().categoryId())
                                .findFirst().map(Category::name).orElse("—")));
        purchaseColumn.setCellValueFactory(cell -> new SimpleStringProperty(
                DbValues.formatPrice(cell.getValue().purchasePrice())));
        saleColumn.setCellValueFactory(cell -> new SimpleStringProperty(
                DbValues.formatPrice(cell.getValue().salePrice())));
        quantityColumn.setCellValueFactory(cell -> new SimpleStringProperty(
                DbValues.formatQuantity(cell.getValue().quantity())));
        unitColumn.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().unit()));

        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setItems(visible);
        table.setPlaceholder(new Label("لا توجد منتجات"));

        categoryCombo.setItems(categories);
        categoryCombo.setConverter(new StringConverter<Category>() {
            @Override
            public String toString(Category c) {
                return c == null ? "الكل" : c.name();
            }

            @Override
            public Category fromString(String s) {
                return null;
            }
        });
        categoryCombo.getSelectionModel().selectFirst();

        editCategoryCombo.setCellFactory(lv -> new ListCell<Category>() {
            @Override
            protected void updateItem(Category item, boolean empty) {
                super.updateItem(item, empty);
                setText(item == null ? "بلا تصنيف" : item.name());
            }
        });
        editCategoryCombo.setConverter(new StringConverter<Category>() {
            @Override
            public String toString(Category c) {
                return c == null ? "بلا تصنيف" : c.name();
            }

            @Override
            public Category fromString(String s) {
                return null;
            }
        });

        nameOrBarcodeField.textProperty().addListener((property, previous, text) -> updateFilter());
        categoryCombo.getSelectionModel().selectedItemProperty().addListener((property, previous, selected) -> updateFilter());

        var nothingSelected = table.getSelectionModel().selectedItemProperty().isNull();
        editButton.disableProperty().bind(nothingSelected);
        deleteButton.disableProperty().bind(nothingSelected);
        stockButton.disableProperty().bind(nothingSelected);

        table.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                edit();
            }
        });
        table.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                edit();
            }
        });
        cancelEdit();
    }

    void setUp(ProductService service) {
        this.service = service;
        run(this::reload);
    }

    @FXML
    private void save() {
        run(() -> {
            String barcode = barcodeField.getText();
            String name = productNameField.getText();
            Category selectedCat = editCategoryCombo.getSelectionModel().getSelectedItem();
            Long categoryId = selectedCat == null ? null : selectedCat.id();
            String unit = unitField.getText();
            BigDecimal purchase = parseMoney(purchaseField.getText());
            if (saleField.getText().isBlank()) {
                throw new BusinessException("اكتب سعر البيع.");
            }
            BigDecimal sale = parseMoney(saleField.getText());

            if (editing == null) {
                service.add(barcode, name, categoryId, purchase, sale, BigDecimal.ZERO, unit);
            } else {
                service.edit(editing.id(), barcode, name, categoryId, purchase, sale, unit);
            }
            cancelEdit();
            reload();
        });
        barcodeField.requestFocus();
    }

    @FXML
    private void edit() {
        Product selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        editing = selected;
        barcodeField.setText(selected.barcode());
        productNameField.setText(selected.name());
        Category catToSelect = selected.categoryId() == null ? null :
                categories.stream().filter(c -> c.id() == selected.categoryId())
                        .findFirst().orElse(null);
        editCategoryCombo.getSelectionModel().select(catToSelect);
        unitField.setText(selected.unit());
        purchaseField.setText(DbValues.formatPrice(selected.purchasePrice()));
        saleField.setText(DbValues.formatPrice(selected.salePrice()));
        saveButton.setText("حفظ التعديل");
        cancelButton.setVisible(true);
        cancelButton.setManaged(true);
        barcodeField.requestFocus();
    }

    @FXML
    private void cancelEdit() {
        editing = null;
        barcodeField.clear();
        productNameField.clear();
        editCategoryCombo.getSelectionModel().selectFirst();
        unitField.clear();
        purchaseField.clear();
        saleField.clear();
        saveButton.setText("إضافة");
        cancelButton.setVisible(false);
        cancelButton.setManaged(false);
    }

    @FXML
    private void delete() {
        Product selected = table.getSelectionModel().getSelectedItem();
        if (selected == null
                || !Dialogs.confirm(table, "حذف المنتج \"" + selected.name() + "\"؟", "حذف")) {
            return;
        }
        run(() -> {
            service.delete(selected.id());
            cancelEdit();
            reload();
        });
    }

    /** For a stock count, damaged goods or a mistake: sets the quantity without a sale or a purchase. */
    @FXML
    private void adjustStock() {
        Product selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        TextField counted = new TextField();
        TextField reason = new TextField();
        reason.setPromptText("مثال: جرد، تالف");
        Label failure = new Label();
        failure.getStyleClass().addAll("sale-message", "error");
        failure.setWrapText(true);
        ButtonType yes = new ButtonType("حفظ", ButtonBar.ButtonData.OK_DONE);
        Alert dialog = Dialogs.alert(table, Alert.AlertType.NONE, "", yes,
                new ButtonType("إلغاء", ButtonBar.ButtonData.CANCEL_CLOSE));
        dialog.setTitle("تعديل المخزون");
        VBox form = new VBox(8,
                new Label(selected.name() + "    المخزون المسجل: "
                        + selected.quantity().stripTrailingZeros().toPlainString() + " " + selected.unit()),
                new Label("الكمية الموجودة فعلياً"), counted, new Label("السبب"), reason, failure);
        form.setPrefWidth(340);
        dialog.getDialogPane().setContent(form);
        dialog.getDialogPane().lookupButton(yes).addEventFilter(ActionEvent.ACTION, event -> {
            try {
                service.adjustStock(selected.id(),
                        new BigDecimal(SalesController.normalizeDigits(counted.getText())), reason.getText());
                return;
            } catch (NumberFormatException e) {
                failure.setText("اكتب الكمية رقماً.");
            } catch (BusinessException e) {
                failure.setText(e.getMessage());
            } catch (SQLException e) {
                e.printStackTrace();
                failure.setText("تعذر الوصول إلى قاعدة البيانات.");
            }
            event.consume();
        });
        dialog.setOnShown(event -> counted.requestFocus());
        dialog.showAndWait();
        run(() -> {
            cancelEdit();
            reload();
        });
    }

    private void updateFilter() {
        String text = nameOrBarcodeField.getText().strip().toLowerCase();
        Category cat = categoryCombo.getSelectionModel().getSelectedItem();
        Long catId = cat == null ? null : cat.id();
        visible.setPredicate(p -> {
            if (!text.isEmpty() && !p.name().toLowerCase().contains(text) && !p.barcode().toLowerCase().contains(text)) {
                return false;
            }
            if (catId != null && catId != -1 && !catId.equals(p.categoryId())) {
                return false;
            }
            return true;
        });
    }

    private void reload() throws SQLException {
        List<Category> cats = service.allCategories();
        Category allOption = new Category(-1, "الكل");
        categories.setAll(cats);
        categories.add(0, allOption);
        categoryCombo.getSelectionModel().select(allOption);
        editCategoryCombo.getItems().setAll(cats);
        editCategoryCombo.getItems().add(0, null);
        editCategoryCombo.getSelectionModel().clearAndSelect(0);

        products.setAll(service.search("", null));
        table.getSelectionModel().clearSelection();
    }

    private void run(Action action) {
        try {
            action.run();
        } catch (BusinessException e) {
            Dialogs.error(table, e.getMessage());
        } catch (SQLException e) {
            e.printStackTrace();
            Dialogs.error(table, "تعذر الوصول إلى قاعدة البيانات.");
        } catch (RuntimeException e) {
            e.printStackTrace();
            Dialogs.error(table, "حدث خطأ غير متوقع.");
        }
    }

    private BigDecimal parseMoney(String text) {
        try {
            return new BigDecimal(text.strip().isEmpty() ? "0" : text.strip());
        } catch (NumberFormatException e) {
            throw new BusinessException("السعر يجب أن يكون رقم.");
        }
    }
}
