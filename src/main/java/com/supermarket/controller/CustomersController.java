package com.supermarket.controller;

import com.supermarket.model.Customer;
import com.supermarket.service.BusinessException;
import com.supermarket.service.CustomerService;
import com.supermarket.service.DebtService;
import com.supermarket.util.DbValues;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.input.KeyCode;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.function.Function;

public class CustomersController {

    @FunctionalInterface
    private interface Action {
        void run() throws SQLException;
    }

    @FXML
    private TextField searchField;
    @FXML
    private CheckBox owingOnly;
    @FXML
    private TableView<CustomerService.Account> table;
    @FXML
    private TableColumn<CustomerService.Account, String> nameColumn;
    @FXML
    private TableColumn<CustomerService.Account, String> phoneColumn;
    @FXML
    private TableColumn<CustomerService.Account, String> balanceColumn;
    @FXML
    private TableColumn<CustomerService.Account, String> notesColumn;
    @FXML
    private Label summaryLabel;
    @FXML
    private TextField nameField;
    @FXML
    private TextField phoneField;
    @FXML
    private TextField notesField;
    @FXML
    private Button saveButton;
    @FXML
    private Button cancelButton;
    @FXML
    private Button editButton;
    @FXML
    private Button deleteButton;
    @FXML
    private Button debtsButton;
    @FXML
    private Button statementButton;
    private DebtService debtService;
    private com.supermarket.service.InvoiceService invoiceService;
    @FXML
    private VBox root;
    @FXML
    private VBox customersPane;
    @FXML
    private ToggleButton customersTab;
    @FXML
    private ToggleButton debtsTab;
    @FXML
    private Label formTitle;
    private DebtsList debtsList;

    private final ObservableList<CustomerService.Account> accounts = FXCollections.observableArrayList();
    private final FilteredList<CustomerService.Account> visible = new FilteredList<>(accounts);
    private CustomerService service;
    private Customer editing;

    @FXML
    private void initialize() {
        column(nameColumn, account -> account.customer().name());
        column(phoneColumn, account -> text(account.customer().phone()));
        column(balanceColumn, account -> DbValues.formatPrice(account.balance()));
        column(notesColumn, account -> text(account.customer().notes()));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setItems(visible);
        table.setPlaceholder(new Label("لا يوجد زبائن"));

        searchField.textProperty().addListener((property, previous, text) -> run(this::reload));
        owingOnly.selectedProperty().addListener((property, previous, only) -> {
            table.getSelectionModel().clearSelection();
            visible.setPredicate(account -> !only || account.balance().signum() > 0);
            showSummary();
        });

        var nothingSelected = table.getSelectionModel().selectedItemProperty().isNull();
        editButton.disableProperty().bind(nothingSelected);
        deleteButton.disableProperty().bind(nothingSelected);
        debtsButton.disableProperty().bind(nothingSelected);
        if (statementButton != null) {
            statementButton.disableProperty().bind(nothingSelected);
        }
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

    void setUp(CustomerService service, DebtService debtService) {
        setUp(service, debtService, null);
    }

    void setUp(CustomerService service, DebtService debtService, com.supermarket.service.InvoiceService invoiceService) {
        this.service = service;
        this.debtService = debtService;
        this.invoiceService = invoiceService;
        debtsList = new DebtsList(debtService, invoiceService,
                customer -> DebtsDialog.show(root, debtService, customer));
        VBox.setVgrow(debtsList, Priority.ALWAYS);
        root.getChildren().add(debtsList);
        showCustomers();
        run(this::reload);
    }

    @FXML
    private void showCustomers() {
        show(false);
        run(this::reload);
    }

    @FXML
    private void showDebtsList() {
        show(true);
        debtsList.reload();
    }

    private void show(boolean debts) {
        customersTab.setSelected(!debts);
        debtsTab.setSelected(debts);
        customersPane.setVisible(!debts);
        customersPane.setManaged(!debts);
        debtsList.setVisible(debts);
        debtsList.setManaged(debts);
    }

    @FXML
    private void statement() {
        CustomerService.Account selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) return;
        StatementDialog.show(table, debtService, invoiceService, selected.customer());
        run(this::reload);
    }

    @FXML
    private void save() {
        run(() -> {
            if (editing == null) {
                service.add(nameField.getText(), phoneField.getText(), notesField.getText());
            } else {
                service.update(editing.id(), nameField.getText(), phoneField.getText(), notesField.getText());
            }
            cancelEdit();
            reload();
        });
        nameField.requestFocus();
    }

    @FXML
    private void debts() {
        CustomerService.Account selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        long id = selected.customer().id();
        DebtsDialog.show(table, debtService, selected.customer());
        run(this::reload);
        // Keep the customer selected, to carry on where we were.
        visible.stream().filter(account -> account.customer().id() == id).findFirst()
                .ifPresent(table.getSelectionModel()::select);
    }

    @FXML
    private void edit() {
        CustomerService.Account selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        editing = selected.customer();
        nameField.setText(editing.name());
        phoneField.setText(editing.phone() == null ? "" : editing.phone());
        notesField.setText(editing.notes() == null ? "" : editing.notes());
        saveButton.setText("حفظ التعديل");
        formTitle.setText("تعديل زبون");
        showCancel(true);
        nameField.requestFocus();
    }

    @FXML
    private void cancelEdit() {
        editing = null;
        nameField.clear();
        phoneField.clear();
        notesField.clear();
        saveButton.setText("إضافة");
        formTitle.setText("زبون جديد");
        showCancel(false);
    }

    @FXML
    private void delete() {
        CustomerService.Account selected = table.getSelectionModel().getSelectedItem();
        if (selected == null
                || !Dialogs.confirm(table, "حذف الزبون \"" + selected.customer().name() + "\"؟", "حذف")) {
            return;
        }
        run(() -> {
            service.delete(selected.customer().id());
            cancelEdit();
            reload();
        });
    }

    private void showCancel(boolean show) {
        cancelButton.setVisible(show);
        cancelButton.setManaged(show);
    }

    private void reload() throws SQLException {
        table.getSelectionModel().clearSelection();
        accounts.setAll(service.accounts(searchField.getText()));
        showSummary();
    }

    private void showSummary() {
        BigDecimal owed = visible.stream().map(CustomerService.Account::balance)
                .filter(balance -> balance.signum() > 0)
                .reduce(new BigDecimal("0.00"), BigDecimal::add);
        summaryLabel.setText("عدد الزبائن: " + visible.size()
                + "    مجموع الديون: " + DbValues.formatPrice(owed) + " شيكل");
    }

    private void run(Action action) {
        try {
            action.run();
        } catch (BusinessException e) {
            Dialogs.error(table, e.getMessage());
        } catch (SQLException e) {
            e.printStackTrace();
            Dialogs.error(table, "تعذر الوصول إلى قاعدة البيانات.");
        }
    }

    private static String text(String value) {
        return value == null ? "—" : value;
    }

    private static void column(TableColumn<CustomerService.Account, String> column,
                               Function<CustomerService.Account, String> value) {
        column.setCellValueFactory(cell -> new SimpleStringProperty(value.apply(cell.getValue())));
    }
}
