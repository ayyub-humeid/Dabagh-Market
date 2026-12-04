package com.supermarket.controller;

import com.supermarket.model.Customer;
import com.supermarket.service.DebtService;
import com.supermarket.util.DbValues;
import javafx.beans.property.SimpleStringProperty;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Function;

/** Every customer's debts in one list, filtered by date and name. */
final class DebtsList extends VBox {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final DebtService service;
    private final TextField search = new TextField();
    private final DatePicker from = new DatePicker();
    private final DatePicker to = new DatePicker();
    private final TableView<DebtService.Entry> table = new TableView<>();
    private final Label summary = new Label();

    private final com.supermarket.service.InvoiceService invoiceService;

    DebtsList(DebtService service, com.supermarket.service.InvoiceService invoiceService,
              java.util.function.Consumer<Customer> onOpen) {
        this.service = service;
        this.invoiceService = invoiceService;
        getStyleClass().add("module");

        search.setPromptText("بحث باسم الزبون");
        HBox.setHgrow(search, Priority.ALWAYS);
        DebtsDialog.dayPicker(from);
        DebtsDialog.dayPicker(to);
        from.setPromptText("من تاريخ");
        to.setPromptText("إلى تاريخ");
        search.textProperty().addListener((property, previous, text) -> reload());
        from.valueProperty().addListener((property, previous, day) -> reload());
        to.valueProperty().addListener((property, previous, day) -> reload());
        Button today = new Button("اليوم");
        today.getStyleClass().add("secondary");
        today.setOnAction(event -> filter(LocalDate.now()));
        Button all = new Button("الكل");
        all.getStyleClass().add("secondary");
        all.setOnAction(event -> filter(null));
        HBox filters = new HBox(8, search, new Label("من"), from, new Label("إلى"), to, today, all);
        filters.setAlignment(Pos.CENTER_LEFT);

        column("التاريخ", 120, entry -> entry.debt().dateTime().format(DAY));
        column("الزبون", 200, entry -> entry.customer().name());
        column("مبلغ الدين", 120, entry -> DbValues.formatPrice(entry.debt().amount()));
        column("البيان", 220, entry -> entry.debt().description() == null ? "—" : entry.debt().description());
        column("المصدر", 100, entry -> entry.debt().invoiceId() == null ? "دين مباشر" : "فاتورة");
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setMinHeight(150);
        VBox.setVgrow(table, Priority.ALWAYS);

        Button open = new Button("فتح ديون الزبون");
        open.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        Runnable openSelected = () -> {
            DebtService.Entry selected = table.getSelectionModel().getSelectedItem();
            if (selected != null) {
                onOpen.accept(selected.customer());
                reload();
            }
        };
        open.setOnAction(event -> openSelected.run());
        table.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                openSelected.run();
            }
        });

        Button statementBtn = new Button("كشف حساب");
        statementBtn.getStyleClass().add("secondary");
        statementBtn.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        statementBtn.setOnAction(event -> {
            DebtService.Entry selected = table.getSelectionModel().getSelectedItem();
            if (selected != null) {
                StatementDialog.show(statementBtn, service, invoiceService, selected.customer());
                reload();
            }
        });

        summary.getStyleClass().add("stats");
        getChildren().addAll(filters, table, summary, new HBox(8, open, statementBtn));
    }

    void reload() {
        try {
            String name = search.getText().strip();
            List<DebtService.Entry> entries = service.all().stream()
                    .filter(entry -> entry.customer().name().contains(name))
                    .filter(entry -> DebtsDialog.inRange(entry.debt(), from.getValue(), to.getValue()))
                    .toList();
            table.getItems().setAll(entries);
            table.setPlaceholder(new Label("لا توجد ديون"));
            // Debt amounts as recorded; payments are reflected in each customer's balance.
            BigDecimal total = entries.stream().map(entry -> entry.debt().amount())
                    .reduce(new BigDecimal("0.00"), BigDecimal::add);
            summary.setText("عدد الديون: " + entries.size()
                    + "    مجموع المبالغ المعروضة: " + DbValues.formatPrice(total) + " شيكل");
        } catch (SQLException e) {
            e.printStackTrace();
            Dialogs.error(this, "تعذر الوصول إلى قاعدة البيانات.");
        }
    }

    private void filter(LocalDate day) {
        from.setValue(day);
        to.setValue(day);
    }

    private void column(String title, double width, Function<DebtService.Entry, String> value) {
        TableColumn<DebtService.Entry, String> column = new TableColumn<>(title);
        column.setPrefWidth(width);
        column.setCellValueFactory(cell -> new SimpleStringProperty(value.apply(cell.getValue())));
        table.getColumns().add(column);
    }
}
