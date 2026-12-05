package com.supermarket.controller;

import com.supermarket.model.Account;
import com.supermarket.model.Invoice;
import com.supermarket.model.InvoiceLine;
import com.supermarket.model.InvoicePayment;
import com.supermarket.model.PaymentMethod;
import com.supermarket.model.PaymentStatus;
import com.supermarket.model.RecordStatus;
import com.supermarket.service.BusinessException;
import com.supermarket.service.InvoiceService;
import com.supermarket.service.SaleService;
import com.supermarket.util.DbValues;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.function.Function;
import java.util.function.LongConsumer;

public class InvoicesController {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @FXML
    private DatePicker fromDate;
    @FXML
    private DatePicker toDate;
    @FXML
    private TextField customerField;
    @FXML
    private ComboBox<String> statusCombo;
    @FXML
    private ComboBox<Account> accountCombo;
    @FXML
    private TableView<InvoiceService.Row> table;
    @FXML
    private TableColumn<InvoiceService.Row, String> numberColumn;
    @FXML
    private TableColumn<InvoiceService.Row, String> dateColumn;
    @FXML
    private TableColumn<InvoiceService.Row, String> customerColumn;
    @FXML
    private TableColumn<InvoiceService.Row, String> totalColumn;
    @FXML
    private TableColumn<InvoiceService.Row, String> paidColumn;
    @FXML
    private TableColumn<InvoiceService.Row, String> debtColumn;
    @FXML
    private TableColumn<InvoiceService.Row, String> statusColumn;
    @FXML
    private Label summaryLabel;
    @FXML
    private ListView<String> details;
    @FXML
    private Button printButton;
    @FXML
    private Button editButton;
    @FXML
    private Button continueButton;
    @FXML
    private Button toggleStateButton;
    @FXML
    private Button cancelButton;
    @FXML
    private Button deleteButton;
    private SaleService saleService;
    private LongConsumer onContinuePending;

    private final ObservableList<InvoiceService.Row> invoices = FXCollections.observableArrayList();
    private final FilteredList<InvoiceService.Row> visible = new FilteredList<>(invoices);
    private InvoiceService service;
    private LongConsumer onEdit;
    // Set while the code changes a filter itself, so that it does not load a second time.
    private boolean loading;

    @FXML
    private void initialize() {
        column(numberColumn, row -> String.valueOf(row.invoice().invoiceNumber()));
        column(dateColumn, row -> row.invoice().dateTime().format(MINUTE));
        column(customerColumn, row -> row.customer() == null ? "زبون نقدي" : row.customer().name());
        column(totalColumn, row -> DbValues.formatPrice(row.invoice().total()));
        column(paidColumn, row -> DbValues.formatPrice(row.invoice().paid()));
        column(debtColumn, row -> row.pending() ? "—" : DbValues.formatPrice(row.invoice().remaining()));
        column(statusColumn, row -> row.pending() ? "معلقة" : statusName(row.invoice().status()));
        statusColumn.setCellFactory(column -> new TableCell<>() {
            @Override
            protected void updateItem(String name, boolean empty) {
                super.updateItem(name, empty);
                setText(empty ? null : name);
                // Cells are reused, so the previous colour is removed first.
                getStyleClass().removeIf(style -> style.startsWith("status-"));
                InvoiceService.Row row = empty || getTableRow() == null ? null : getTableRow().getItem();
                if (row != null) {
                    String style = row.pending() ? "pending" : row.invoice().status().dbValue();
                    getStyleClass().add("status-" + style);
                }
            }
        });
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setItems(visible);
        table.setPlaceholder(new Label("لا توجد فواتير مطابقة"));
        table.getSelectionModel().selectedItemProperty().addListener((property, previous, row) -> {
            boolean closed = row == null || row.invoice().status() != RecordStatus.ACTIVE;
            boolean pending = row != null && row.pending();
            printButton.setDisable(closed || pending);
            // Edit uses the saved-invoice path, which only applies to completed invoices.
            editButton.setDisable(closed || pending);
            // Continue only makes sense on pending invoices.
            continueButton.setDisable(!pending);
            toggleStateButton.setDisable(closed);
            toggleStateButton.setText(pending ? "جعلها مكتملة" : "جعلها معلقة");
            cancelButton.setDisable(closed);
            deleteButton.setDisable(closed);
            showDetails(row);
        });

        statusCombo.getItems().add("كل الحالات");
        for (RecordStatus status : RecordStatus.values()) {
            statusCombo.getItems().add(statusName(status));
        }
        statusCombo.getSelectionModel().selectFirst();
        statusCombo.getSelectionModel().selectedIndexProperty().addListener((property, previous, index) -> load());

        accountCombo.setConverter(new StringConverter<>() {
            @Override
            public String toString(Account account) {
                return account == null || account.id() == 0 ? "كل الحسابات" : account.owner() + " - " + account.name();
            }

            @Override
            public Account fromString(String text) {
                return null;
            }
        });
        accountCombo.valueProperty().addListener((property, previous, account) -> {
            if (!loading) {
                load();
            }
        });

        StringConverter<LocalDate> converter = new StringConverter<>() {
            @Override
            public String toString(LocalDate date) {
                return date == null ? "" : date.format(DAY);
            }

            @Override
            public LocalDate fromString(String text) {
                try {
                    return text == null || text.isBlank() ? null : LocalDate.parse(text.strip(), DAY);
                } catch (DateTimeParseException e) {
                    return null;
                }
            }
        };
        for (DatePicker picker : new DatePicker[]{fromDate, toDate}) {
            picker.setConverter(converter);
            picker.setPromptText("كل التواريخ");
            picker.valueProperty().addListener((property, previous, date) -> {
                if (!loading) {
                    load();
                }
            });
        }

        customerField.textProperty().addListener((property, previous, text) -> filterCustomer(text));
    }

    void setUp(InvoiceService service, SaleService saleService, LongConsumer onEdit,
               LongConsumer onContinuePending) {
        this.service = service;
        this.saleService = saleService;
        this.onEdit = onEdit;
        this.onContinuePending = onContinuePending;
        today();
    }

    @FXML
    private void continueSelected() {
        InvoiceService.Row row = table.getSelectionModel().getSelectedItem();
        if (row != null && row.pending() && onContinuePending != null) {
            onContinuePending.accept(row.invoice().id());
        }
    }

    @FXML
    private void toggleState() {
        InvoiceService.Row row = table.getSelectionModel().getSelectedItem();
        if (row == null || row.invoice().status() != RecordStatus.ACTIVE) {
            return;
        }
        try {
            if (row.pending()) {
                // Pending → completed: stock goes out and any remaining becomes the customer's debt.
                List<String> warnings = saleService.warnings(
                        saleService.receiptById(row.invoice().id()).invoice().lines(), null);
                if (!Dialogs.confirm(table, (warnings.isEmpty() ? "" : String.join("\n", warnings) + "\n\n")
                        + "جعل الفاتورة مكتملة؟ سيُخصم المخزون ويُسجَّل الدين إن وجد.", "إكمال")) {
                    return;
                }
                saleService.toCompleted(row.invoice().id());
            } else {
                // Completed → pending: products return to stock, debt is cancelled, money paid is held.
                if (!Dialogs.confirm(table, "جعل الفاتورة معلقة؟ يعود المخزون "
                        + "ويُلغى دينها، ويبقى المبلغ المدفوع محجوزاً.", "تعليق")) {
                    return;
                }
                saleService.toPending(row.invoice().id(), null);
            }
            load();
        } catch (BusinessException e) {
            Dialogs.error(table, e.getMessage());
        } catch (SQLException e) {
            databaseError(e);
        }
    }

    @FXML
    private void today() {
        showRange(LocalDate.now(), LocalDate.now());
    }

    @FXML
    private void allDates() {
        showRange(null, null);
    }

    private void showRange(LocalDate from, LocalDate to) {
        loading = true;
        fromDate.setValue(from);
        toDate.setValue(to);
        loading = false;
        load();
    }

    @FXML
    private void editSelected() {
        InvoiceService.Row row = table.getSelectionModel().getSelectedItem();
        if (row != null) {
            onEdit.accept(row.invoice().id());
        }
    }

    @FXML
    private void printSelected() {
        InvoiceService.Row row = table.getSelectionModel().getSelectedItem();
        if (row == null) {
            return;
        }
        try {
            ReceiptPrinter.print(table, saleService.receipt(row.invoice().invoiceNumber()));
        } catch (BusinessException e) {
            Dialogs.error(table, e.getMessage());
        } catch (SQLException e) {
            databaseError(e);
        }
    }

    @FXML
    private void cancelSelected() {
        close(RecordStatus.CANCELLED, "إلغاء");
    }

    @FXML
    private void deleteSelected() {
        close(RecordStatus.DELETED, "حذف");
    }

    private void close(RecordStatus status, String verb) {
        InvoiceService.Row row = table.getSelectionModel().getSelectedItem();
        if (row == null) {
            return;
        }
        try {
            SaleService.Editable invoice = saleService.openForEdit(row.invoice().id());
            if (CloseInvoiceDialog.confirm(table, saleService, invoice, status, verb)) {
                load();
            }
        } catch (BusinessException e) {
            Dialogs.error(table, e.getMessage());
        } catch (SQLException e) {
            databaseError(e);
        }
    }

    void load() {
        if (service == null) {
            return;
        }
        int status = statusCombo.getSelectionModel().getSelectedIndex();
        try {
            table.getSelectionModel().clearSelection();
            Long accountId = refreshAccounts();
            invoices.setAll(service.search(fromDate.getValue(), toDate.getValue(),
                    status <= 0 ? null : RecordStatus.values()[status - 1], accountId));
            showSummary();
        } catch (SQLException e) {
            databaseError(e);
        }
    }

    /** Reloads the list so new accounts appear. Returns the chosen account's id, or null for all. */
    private Long refreshAccounts() throws SQLException {
        long chosen = accountCombo.getValue() == null ? 0 : accountCombo.getValue().id();
        Account all = new Account(0, "", "", null);
        loading = true;
        accountCombo.getItems().setAll(all);
        accountCombo.getItems().addAll(service.accounts());
        accountCombo.setValue(accountCombo.getItems().stream().filter(a -> a.id() == chosen).findFirst().orElse(all));
        loading = false;
        return chosen == 0 ? null : chosen;
    }

    private void filterCustomer(String text) {
        String wanted = text.strip().toLowerCase();
        table.getSelectionModel().clearSelection();
        visible.setPredicate(row -> wanted.isEmpty() || row.customer() != null
                && (row.customer().name().toLowerCase().contains(wanted)
                || row.customer().phone() != null && row.customer().phone().contains(wanted)));
        showSummary();
    }

    /** Cancelled and deleted invoices are listed but never counted. */
    private void showSummary() {
        var counted = visible.stream().filter(row -> !row.pending()).map(InvoiceService.Row::invoice)
                .filter(invoice -> invoice.status() == RecordStatus.ACTIVE).toList();
        summaryLabel.setText("الفواتير الفعّالة: " + counted.size()
                + "    المبيعات: " + sum(counted.stream().map(Invoice::total).toList())
                + "    المدفوع وقت البيع: " + sum(counted.stream().map(Invoice::paid).toList())
                + "    الدين: " + sum(counted.stream().map(Invoice::remaining).toList()) + " شيكل"
                + (accountCombo.getValue() == null || accountCombo.getValue().id() == 0 ? ""
                : "\nوصل إلى الحساب من هذه الفواتير: " + sum(visible.stream()
                .filter(row -> row.invoice().status() == RecordStatus.ACTIVE && !row.pending())
                .map(InvoiceService.Row::toAccount).toList()) + " شيكل"));
    }

    private void showDetails(InvoiceService.Row row) {
        details.getItems().clear();
        if (row == null) {
            return;
        }
        try {
            InvoiceService.Details found = service.details(row.invoice().id());
            for (InvoiceLine line : found.invoice().lines()) {
                details.getItems().add(line.productName() + "    "
                        + line.quantity().stripTrailingZeros().toPlainString()
                        + (line.unit().isBlank() ? "" : " " + line.unit())
                        + " × " + DbValues.formatPrice(line.unitPrice())
                        + " = " + DbValues.formatPrice(line.lineTotal()));
            }
            for (InvoicePayment payment : found.invoice().payments()) {
                String text = payment.method() == PaymentMethod.CASH ? "دفعة نقدية: " : "دفعة إلكترونية: ";
                text += DbValues.formatPrice(payment.amount());
                Account account = found.accounts().get(payment.accountId());
                if (account != null) {
                    text += "    الحساب: " + account.owner() + " - " + account.name();
                }
                if (payment.status() == PaymentStatus.CORRECTED) {
                    text += "    (مصححة)";
                }
                details.getItems().add(text);
            }
        } catch (BusinessException e) {
            Dialogs.error(table, e.getMessage());
        } catch (SQLException e) {
            databaseError(e);
        }
    }

    private void databaseError(SQLException e) {
        e.printStackTrace();
        summaryLabel.setText("تعذر الوصول إلى قاعدة البيانات.");
    }

    private static String sum(java.util.List<BigDecimal> amounts) {
        return DbValues.formatPrice(amounts.stream().reduce(new BigDecimal("0.00"), BigDecimal::add));
    }

    private static String statusName(RecordStatus status) {
        return switch (status) {
            case ACTIVE -> "فعّالة";
            case CANCELLED -> "ملغاة";
            case DELETED -> "محذوفة";
        };
    }

    private static void column(TableColumn<InvoiceService.Row, String> column,
                               Function<InvoiceService.Row, String> text) {
        column.setCellValueFactory(cell -> new SimpleStringProperty(text.apply(cell.getValue())));
    }
}
