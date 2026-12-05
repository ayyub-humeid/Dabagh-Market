package com.supermarket.controller;

import com.supermarket.dao.ReportDao;
import com.supermarket.model.Product;
import com.supermarket.service.CustomerService;
import com.supermarket.service.DebtService;
import com.supermarket.service.ExpenseService;
import com.supermarket.service.ProductService;
import com.supermarket.service.ReportService;
import com.supermarket.service.SupplierService;
import com.supermarket.util.DbValues;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TableView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** What the owner needs on opening: today's money, profit by day, who owes, and what needs attention. */
final class DashboardView {

    private static final int DEBTORS_SHOWN = 5;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    record Services(ReportService reports, DebtService debts, SupplierService suppliers, ProductService products,
                    ExpenseService expenses) {
    }

    private final Services services;
    private final Consumer<Section> open;
    private final Consumer<Product> sell;
    // A list scrolls a short window; a ScrollPane does not paint its content in right-to-left.
    private final ListView<Region> root = new ListView<>();

    DashboardView(Services services, Consumer<Section> open, Consumer<Product> sell) {
        this.services = services;
        this.open = open;
        this.sell = sell;
        root.getStyleClass().addAll("sale-list", "dashboard");
        root.setFocusTraversable(false);
        root.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(Region section, boolean empty) {
                super.updateItem(section, empty);
                if (!empty && section != null) {
                    section.prefWidthProperty().bind(root.widthProperty().subtract(24));
                    section.setMaxWidth(Region.USE_PREF_SIZE);
                }
                setGraphic(empty ? null : section);
            }
        });
        load();
    }

    Region node() {
        return root;
    }

    private void load() {
        Ui.run(root, () -> {
            LocalDate today = LocalDate.now();
            ReportService.Report report = services.reports().report(today, today);
            VBox side = new VBox(12, dailyProfit(), debts(report.debtors()), attention());
            HBox.setHgrow(side, Priority.ALWAYS);
            HBox middle = new HBox(12, slip(report, today), side);
            middle.setAlignment(Pos.TOP_LEFT);
            root.getItems().setAll(actions(), middle);
            List<Product> best = services.products().mostSold(12);
            if (!best.isEmpty()) {
                root.getItems().add(quickProducts(best));
            }
        });
    }

    private Region actions() {
        Button sale = new Button("فاتورة جديدة", Icons.of(Icons.SALES));
        sale.getStyleClass().add("quick-action");
        sale.setOnAction(event -> open.accept(Section.SALES));
        HBox row = Ui.row(sale,
                action("تحصيل دين", Icons.CUSTOMERS, Section.CUSTOMERS),
                action("فاتورة شراء", Icons.PURCHASES, Section.PURCHASES),
                action("تسجيل مصروف", Icons.EXPENSES, Section.EXPENSES));
        sale.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(sale, Priority.ALWAYS);
        row.setFillHeight(true);
        return row;
    }

    private Button action(String text, String icon, Section section) {
        Button button = new Button(text, Icons.of(icon));
        button.getStyleClass().addAll("action", "dash-action");
        button.setMinWidth(Region.USE_PREF_SIZE);
        button.setMaxHeight(Double.MAX_VALUE);
        button.setOnAction(event -> open.accept(section));
        return button;
    }

    /** Today laid out like a till slip. App money leads: it is how most buyers pay. */
    private Region slip(ReportService.Report report, LocalDate today) throws SQLException {
        ReportDao.Split sold = report.invoiceMoney();
        ReportDao.Split collected = report.debtCollections();
        ReportDao.Split returned = report.refunds();
        ReportDao.Split supplied = report.supplierMoney();
        BigDecimal cash = sold.cash().add(collected.cash()).subtract(returned.cash()).subtract(supplied.cash());
        BigDecimal app = sold.electronic().add(collected.electronic())
                .subtract(returned.electronic()).subtract(supplied.electronic());

        Label title = new Label("حساب اليوم");
        title.getStyleClass().add("slip-title");
        Label date = new Label(today.format(DAY));
        date.getStyleClass().add("summary-caption");
        VBox head = new VBox(title, date);
        head.setAlignment(Pos.CENTER);

        VBox paper = new VBox(5, head, rule(),
                total("صافي التطبيق اليوم", app),
                line("من المبيعات", sold.electronic()),
                line("من تحصيل الديون", collected.electronic()),
                line("أرجعنا للزبائن", returned.electronic().negate()),
                line("دفعنا للموردين", supplied.electronic().negate()),
                line("منه محجوز لفواتير معلقة", services.reports().pendingElectronic()),
                rule(),
                total("صافي ربح اليوم" + (report.profitApproximate() ? " (تقريبي)" : ""), report.netProfit()),
                line("المبيعات (" + report.sales().count() + " فاتورة)", report.sales().total()),
                line("منها دين", report.sales().credit()),
                line("تكلفة البضاعة المباعة", report.cogs().total().negate()),
                line("مصاريف يومية", report.expenses().daily().negate()),
                line("حصة المصاريف الشهرية", report.expenses().monthly().negate()),
                rule(),
                line("صافي النقد", cash),
                line("نقد محجوز لفواتير معلقة", services.reports().pendingCash()));
        paper.getStyleClass().add("slip");
        Region torn = new Region();
        torn.getStyleClass().add("slip-edge");
        VBox slip = new VBox(paper, torn);
        slip.setMinWidth(290);
        slip.setPrefWidth(290);
        slip.setMaxWidth(290);
        return slip;
    }

    private static Region total(String name, BigDecimal amount) {
        Label value = new Label(Ui.money(amount) + " ₪");
        value.getStyleClass().add("slip-total");
        if (amount.signum() < 0) {
            value.getStyleClass().add("loss");
        }
        value.setNodeOrientation(javafx.geometry.NodeOrientation.LEFT_TO_RIGHT);
        VBox box = new VBox(new Label(name), value);
        box.setAlignment(Pos.CENTER);
        return box;
    }

    private Region dailyProfit() throws SQLException {
        TableView<ReportDao.Day> table = Ui.table("لا توجد مبيعات أو مصاريف بعد");
        table.getStyleClass().add("daily-profit");
        Ui.column(table, "اليوم", 130, d -> d.date() + (d.approximate() ? " *" : ""));
        Ui.column(table, "المبيعات", 90, d -> Ui.money(d.sales()));
        Ui.column(table, "التكلفة", 90, d -> Ui.money(d.cost()));
        Ui.column(table, "المصاريف", 90, d -> Ui.money(d.expenses()));
        Ui.column(table, "صافي الربح", 100, d -> (d.profit().signum() < 0 ? "خسارة " : "")
                + Ui.money(d.profit().abs()));
        table.getItems().setAll(services.reports().days());
        table.setPrefHeight(260);
        VBox panel = panel(heading("صافي الربح لكل يوم"));
        panel.getChildren().add(table);
        if (table.getItems().stream().anyMatch(ReportDao.Day::approximate)) {
            panel.getChildren().add(muted("* ربح تقريبي: تكلفة بعض الأصناف غير مسجلة وقت البيع."));
        }
        return panel;
    }

    private Region debts(List<CustomerService.Account> debtors) {
        BigDecimal owed = debtors.stream().map(CustomerService.Account::balance).reduce(Ui.zero(), BigDecimal::add);
        Label total = new Label(Ui.money(owed) + " ₪");
        total.getStyleClass().add("report-total");
        VBox panel = panel(Ui.row(heading("الديون على الزبائن"), Ui.spring(), total));
        if (debtors.isEmpty()) {
            panel.getChildren().add(muted("لا توجد ديون على أحد."));
            return panel;
        }
        for (CustomerService.Account debtor : debtors.stream().limit(DEBTORS_SHOWN).toList()) {
            Label amount = new Label(Ui.money(debtor.balance()));
            amount.getStyleClass().add("line-total");
            Button collect = Ui.button("تحصيل", "action", () -> Ui.run(root, () -> {
                if (CollectDialog.show(root, services.debts(), debtor.customer())) {
                    load();
                }
            }));
            HBox row = Ui.row(new Label(debtor.customer().name()), Ui.spring(), amount, collect);
            row.getStyleClass().add("dash-row");
            panel.getChildren().add(row);
        }
        if (debtors.size() > DEBTORS_SHOWN) {
            panel.getChildren().add(Ui.button("عرض الكل (" + debtors.size() + ")", "secondary",
                    () -> open.accept(Section.CUSTOMERS)));
        }
        return panel;
    }

    private Region attention() throws SQLException {
        VBox panel = panel(heading("يحتاج انتباهك"));
        List<Product> all = services.products().search("", null);
        List<Product> empty = all.stream().filter(p -> p.quantity().signum() <= 0).toList();
        if (!empty.isEmpty()) {
            String names = empty.stream().limit(3).map(Product::name).collect(Collectors.joining("، "));
            panel.getChildren().add(alert("منتجات نفدت من المخزون: " + empty.size(),
                    names + (empty.size() > 3 ? " وغيرها" : ""), "المنتجات", Section.PRODUCTS));
        }
        // Without a purchase price there is no cost, so profit for these goods looks like the whole sale.
        List<Product> noCost = all.stream().filter(p -> p.purchasePrice().signum() <= 0).toList();
        if (!noCost.isEmpty()) {
            String names = noCost.stream().limit(3).map(Product::name).collect(Collectors.joining("، "));
            panel.getChildren().add(alert("منتجات بدون سعر شراء: " + noCost.size(),
                    names + (noCost.size() > 3 ? " وغيرها" : "") + " (الربح غير دقيق)",
                    "المنتجات", Section.PRODUCTS));
        }
        List<SupplierService.Account> unpaid = services.suppliers().accounts("").stream()
                .filter(a -> a.owed().signum() > 0)
                .toList();
        if (!unpaid.isEmpty()) {
            BigDecimal sum = unpaid.stream().map(SupplierService.Account::owed).reduce(Ui.zero(), BigDecimal::add);
            panel.getChildren().add(alert("علينا للموردين: " + DbValues.formatPrice(sum) + " ₪",
                    "عدد الموردين: " + unpaid.size(), "الموردون", Section.SUPPLIERS));
        }
        List<ExpenseService.Recurring> dueMonthly = services.expenses().dueNow();
        if (!dueMonthly.isEmpty()) {
            BigDecimal sum = dueMonthly.stream().map(r -> r.template().amount()).reduce(Ui.zero(), BigDecimal::add);
            String names = dueMonthly.stream().limit(3).map(r -> r.template().category())
                    .collect(Collectors.joining("، "));
            panel.getChildren().add(alert("مصاريف شهرية مستحقة: " + DbValues.formatPrice(sum) + " ₪",
                    names + (dueMonthly.size() > 3 ? " وغيرها" : ""), "المصاريف", Section.EXPENSES));
        }
        if (panel.getChildren().size() == 1) {
            panel.getChildren().add(muted("لا شيء يحتاج انتباهك الآن."));
        }
        return panel;
    }

    private Region alert(String title, String detail, String button, Section section) {
        VBox text = new VBox(new Label(title), muted(detail));
        HBox.setHgrow(text, Priority.ALWAYS);
        text.setMinWidth(0);
        HBox row = Ui.row(text, Ui.button(button, "secondary", () -> open.accept(section)));
        row.getStyleClass().add("dash-row");
        return row;
    }

    private Region quickProducts(List<Product> best) {
        FlowPane cards = new FlowPane(8, 8);
        for (Product product : best) {
            cards.getChildren().add(SalesController.card(product, () -> sell.accept(product)));
        }
        return new VBox(8, heading("بيع سريع: الأكثر مبيعاً"), cards);
    }

    private static VBox panel(javafx.scene.Node header) {
        VBox panel = new VBox(6, header);
        panel.getStyleClass().add("dash-panel");
        return panel;
    }

    private static Label heading(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("dash-heading");
        return label;
    }

    private static Label muted(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("summary-caption");
        return label;
    }

    private static HBox line(String name, BigDecimal amount) {
        Label value = new Label(Ui.money(amount));
        value.getStyleClass().add("line-total");
        // Keeps the minus sign in front of the number inside right-to-left text.
        value.setNodeOrientation(javafx.geometry.NodeOrientation.LEFT_TO_RIGHT);
        return Ui.row(new Label(name), Ui.spring(), value);
    }

    private static Region rule() {
        Region rule = new Region();
        rule.getStyleClass().add("slip-rule");
        return rule;
    }
}
