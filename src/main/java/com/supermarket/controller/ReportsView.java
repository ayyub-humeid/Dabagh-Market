package com.supermarket.controller;

import com.supermarket.dao.ReportDao;
import com.supermarket.model.Product;
import com.supermarket.service.CustomerService;
import com.supermarket.service.ProductService;
import com.supermarket.service.ReportService;
import com.supermarket.service.SupplierService;
import com.supermarket.util.DbValues;
import javafx.beans.property.SimpleStringProperty;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.function.Function;

/** Sales, money received, profit, expenses and debts for a day, a month or any period. */
final class ReportsView {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final ReportService service;
    private final ProductService products;
    private final SupplierService suppliers;
    private final DatePicker from = Ui.day("من تاريخ", this::load);
    private final DatePicker to = Ui.day("إلى تاريخ", this::load);
    private final VBox sales = card();
    private final VBox money = card();
    private final VBox profit = card();
    private final VBox debts = card();
    private final VBox detailArea = new VBox(10);
    private final TableView<CustomerService.Account> debtors = Ui.table("لا توجد ديون");
    private final VBox root;
    private boolean loading;
    // The report open under the cards, redrawn when the period changes.
    private Runnable openReport;
    private Product movementOf;

    ReportsView(ReportService service, ProductService products, SupplierService suppliers) {
        this.service = service;
        this.products = products;
        this.suppliers = suppliers;

        HBox period = Ui.period(from, to);
        // The shop's week runs from Saturday.
        Button week = Ui.button("هذا الأسبوع", "secondary",
                () -> show(LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.SATURDAY)), LocalDate.now()));
        Button month = Ui.button("هذا الشهر", "secondary",
                () -> show(LocalDate.now().withDayOfMonth(1), LocalDate.now()));
        period.getChildren().addAll(week, month);

        Ui.column(debtors, "الزبون", 260, a -> a.customer().name());
        Ui.column(debtors, "الهاتف", 160, a -> Ui.text(a.customer().phone()));
        Ui.column(debtors, "الدين", 120, a -> Ui.money(a.balance()));

        FlowPane buttons = reportButtons();
        buttons.getStyleClass().add("toolbar");

        root = new VBox(10, period, new HBox(10, sales, money, profit, debts),
                buttons, detailArea,
                new Label("الزبائن المدينون الآن"), debtors);
        show(LocalDate.now(), LocalDate.now());
    }

    ReportsView(ReportService service) {
        this(service, null, null);
    }

    VBox node() {
        return root;
    }

    private void show(LocalDate first, LocalDate last) {
        loading = true;
        from.setValue(first);
        to.setValue(last);
        loading = false;
        load();
    }

    private void load() {
        if (loading) {
            return;
        }
        Ui.run(debtors, () -> {
            ReportService.Report report = service.report(from.getValue(), to.getValue());
            fill(sales, "المبيعات", report.sales().total(),
                    line("عدد الفواتير", String.valueOf(report.sales().count())),
                    line("نقدي", report.salesPaid().cash()),
                    line("إلكتروني", report.salesPaid().electronic()),
                    line("دين وقت البيع", report.sales().credit()));
            BigDecimal received = report.invoiceMoney().total().add(report.debtCollections().total())
                    .subtract(report.refunds().total());
            fill(money, "المقبوض فعلياً (صافي)", received,
                    line("من المبيعات", report.invoiceMoney().total()),
                    line("من تحصيل الديون", report.debtCollections().total()),
                    line("إرجاع للزبائن", report.refunds().total()),
                    line("صافي النقدي", report.invoiceMoney().cash().add(report.debtCollections().cash())
                            .subtract(report.refunds().cash())),
                    line("صافي الإلكتروني", report.invoiceMoney().electronic()
                            .add(report.debtCollections().electronic()).subtract(report.refunds().electronic())));
            String profitTitle = "صافي الربح" + (report.profitApproximate() ? " (تقريبي)" : "");
            fill(profit, profitTitle, report.netProfit(),
                    line("إجمالي المبيعات", report.sales().total()),
                    line("تكلفة البضاعة المباعة", report.cogs().total()),
                    line("مصاريف يومية", report.expenses().daily()),
                    line("حصة المصاريف الشهرية", report.expenses().monthly()));
            BigDecimal owed = report.debtors().stream().map(CustomerService.Account::balance)
                    .reduce(Ui.zero(), BigDecimal::add);
            fill(debts, "الديون المستحقة الآن", owed,
                    line("عدد المدينين", String.valueOf(report.debtors().size())),
                    line("المحصّل في الفترة", report.debtCollections().total()),
                    line("منه نقدي", report.debtCollections().cash()),
                    line("منه إلكتروني", report.debtCollections().electronic()));
            debtors.getItems().setAll(report.debtors());
        });
        if (openReport != null) {
            openReport.run();
        }
    }

    private FlowPane reportButtons() {
        FlowPane pane = new FlowPane(8, 8);
        pane.getChildren().addAll(
                reportBtn("الأكثر مبيعاً", this::showTopSellers),
                reportBtn("الأكثر ربحاً", this::showMostProfitable),
                reportBtn("بضاعة راكدة", this::showSlowMoving),
                reportBtn("مخزون منخفض", this::showLowStock),
                reportBtn("مستحقات الموردين", this::showSupplierOwed),
                reportBtn("حركة منتج", this::showMovement));
        return pane;
    }

    private Button reportBtn(String text, Runnable action) {
        return Ui.button(text, "action", () -> {
            openReport = action;
            action.run();
        });
    }

    private void showTopSellers() {
        Ui.run(root, () -> {
            List<ReportDao.ProductSales> rows = service.topSellers(from.getValue(), to.getValue(), 20);
            TableView<ReportDao.ProductSales> table = Ui.table("لا توجد مبيعات");
            productSalesColumns(table);
            table.getItems().setAll(rows);
            showDetail("الأكثر مبيعاً في الفترة", table);
        });
    }

    private void showMostProfitable() {
        Ui.run(root, () -> {
            List<ReportDao.ProductProfit> rows = service.mostProfitable(from.getValue(), to.getValue(), 20);
            TableView<ReportDao.ProductProfit> table = Ui.table("لا توجد مبيعات");
            col(table, "المنتج", 200, ReportDao.ProductProfit::productName);
            col(table, "الإيراد", 120, r -> Ui.money(r.revenue()));
            col(table, "التكلفة", 120, r -> Ui.money(r.cost()));
            col(table, "الربح", 120, r -> Ui.money(r.profit()));
            table.getItems().setAll(rows);
            showDetail("الأكثر ربحاً في الفترة", table);
        });
    }

    private void showSlowMoving() {
        Ui.run(root, () -> {
            List<ReportDao.ProductSales> rows = service.slowMoving(from.getValue(), to.getValue(), 30);
            TableView<ReportDao.ProductSales> table = Ui.table("كل المنتجات تباع");
            productSalesColumns(table);
            table.getItems().setAll(rows);
            showDetail("بضاعة راكدة (لم تُباع في الفترة)", table);
        });
    }

    private void showLowStock() {
        if (products == null) return;
        Ui.run(root, () -> {
            List<com.supermarket.model.Product> all = products.search("", null);
            List<com.supermarket.model.Product> low = all.stream()
                    .filter(p -> p.quantity().compareTo(new BigDecimal("5")) <= 0)
                    .sorted(java.util.Comparator.comparing(com.supermarket.model.Product::quantity))
                    .toList();
            TableView<com.supermarket.model.Product> table = Ui.table("لا توجد منتجات بمخزون منخفض");
            col(table, "المنتج", 250, com.supermarket.model.Product::name);
            col(table, "الكمية", 120, p -> DbValues.formatQuantity(p.quantity()) + " " + p.unit());
            col(table, "سعر الشراء", 120, p -> Ui.money(p.purchasePrice()));
            col(table, "سعر البيع", 120, p -> Ui.money(p.salePrice()));
            table.getItems().setAll(low);
            showDetail("مخزون منخفض (5 أو أقل)", table);
        });
    }

    private void showSupplierOwed() {
        if (suppliers == null) return;
        Ui.run(root, () -> {
            List<SupplierService.Account> unpaid = suppliers.accounts("").stream()
                    .filter(a -> a.owed().signum() > 0)
                    .sorted(java.util.Comparator.comparing(SupplierService.Account::owed).reversed())
                    .toList();
            TableView<SupplierService.Account> table = Ui.table("لا توجد مستحقات للموردين");
            col(table, "المورد", 250, a -> a.supplier().name());
            col(table, "الهاتف", 150, a -> Ui.text(a.supplier().phone()));
            col(table, "المبلغ المستحق", 150, a -> Ui.money(a.owed()));
            table.getItems().setAll(unpaid);
            BigDecimal total = unpaid.stream().map(SupplierService.Account::owed).reduce(Ui.zero(), BigDecimal::add);
            showDetail("مستحقات الموردين: " + Ui.money(total) + " شيكل", table);
        });
    }

    private void showMovement() {
        if (products == null) return;
        Ui.run(root, () -> {
            ComboBox<Product> product = new ComboBox<>();
            product.setPromptText("اختر المنتج");
            product.setPrefWidth(280);
            Ui.names(product, Product::name);
            product.getItems().setAll(products.search("", null));
            TableView<ReportDao.Movement> table = Ui.table("اختر منتجاً لعرض حركته في الفترة");
            col(table, "التاريخ", 160, m -> m.dateTime().format(WHEN));
            col(table, "الحركة", 180, ReportDao.Movement::type);
            col(table, "رقم الفاتورة", 100, m -> m.number() == 0 ? "—" : String.valueOf(m.number()));
            col(table, "دخل", 100, m -> m.quantity().signum() > 0
                    ? DbValues.formatQuantity(m.quantity()) : "—");
            col(table, "خرج", 100, m -> m.quantity().signum() < 0
                    ? DbValues.formatQuantity(m.quantity().negate()) : "—");
            Label stock = new Label();
            product.valueProperty().addListener((property, previous, chosen) -> Ui.run(root, () -> {
                movementOf = chosen;
                table.getItems().setAll(service.productMovement(chosen.id(), from.getValue(), to.getValue()));
                table.setPlaceholder(new Label("لا توجد حركة في الفترة"));
                stock.setText("المخزون الحالي: " + DbValues.formatQuantity(chosen.quantity()) + " " + chosen.unit());
            }));
            showDetail("حركة منتج", table);
            ((VBox) detailArea.getChildren().getFirst()).getChildren().add(1, Ui.row(product, stock));
            if (movementOf != null) {
                product.getItems().stream().filter(p -> p.id() == movementOf.id()).findFirst()
                        .ifPresent(product::setValue);
            }
        });
    }

    private void showDetail(String title, TableView<?> table) {
        Label heading = new Label(title);
        heading.getStyleClass().add("label-bold");
        Button close = Ui.button("إغلاق", "secondary", () -> {
            openReport = null;
            detailArea.getChildren().clear();
        });
        VBox box = new VBox(8, Ui.row(heading, Ui.spring(), close), table);
        box.getStyleClass().add("form-box");
        detailArea.getChildren().setAll(box);
    }

    private <T> void productSalesColumns(TableView<T> table) {
        @SuppressWarnings("unchecked")
        TableView<ReportDao.ProductSales> t = (TableView<ReportDao.ProductSales>) table;
        col(t, "المنتج", 250, ReportDao.ProductSales::productName);
        col(t, "الكمية", 120, r -> DbValues.formatQuantity(r.quantity()) + " " + r.unit());
        col(t, "الإيراد", 120, r -> Ui.money(r.revenue()));
    }

    private static <T> void col(TableView<T> table, String title, double width, Function<T, String> value) {
        TableColumn<T, String> column = new TableColumn<>(title);
        column.setPrefWidth(width);
        column.setCellValueFactory(cell -> new SimpleStringProperty(value.apply(cell.getValue())));
        table.getColumns().add(column);
    }

    private static VBox card() {
        VBox card = new VBox(4);
        card.getStyleClass().add("form-box");
        card.setPrefWidth(10);
        card.setMinHeight(Region.USE_PREF_SIZE);
        HBox.setHgrow(card, Priority.ALWAYS);
        return card;
    }

    private static void fill(VBox card, String title, BigDecimal total, HBox... lines) {
        Label heading = new Label(title);
        heading.getStyleClass().add("summary-caption");
        Label big = new Label(Ui.money(total) + " شيكل");
        big.getStyleClass().add("report-total");
        card.getChildren().setAll(heading, big);
        card.getChildren().addAll(lines);
    }

    private static HBox line(String name, BigDecimal amount) {
        return line(name, Ui.money(amount));
    }

    private static HBox line(String name, String value) {
        Label amount = new Label(value);
        amount.getStyleClass().add("line-total");
        return Ui.row(new Label(name), Ui.spring(), amount);
    }
}
