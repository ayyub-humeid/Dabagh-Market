package com.supermarket.controller;

import com.supermarket.service.CustomerService;
import com.supermarket.service.ReportService;
import javafx.scene.control.Button;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Sales, money received and debts for a day, a month or any period. */
final class ReportsView {

    private final ReportService service;
    private final DatePicker from = Ui.day("من تاريخ", this::load);
    private final DatePicker to = Ui.day("إلى تاريخ", this::load);
    private final VBox sales = card();
    private final VBox money = card();
    private final VBox debts = card();
    private final TableView<CustomerService.Account> debtors = Ui.table("لا توجد ديون");
    private final VBox root;
    private boolean loading;

    ReportsView(ReportService service) {
        this.service = service;
        HBox period = Ui.period(from, to);
        Button month = Ui.button("هذا الشهر", "secondary",
                () -> show(LocalDate.now().withDayOfMonth(1), LocalDate.now()));
        period.getChildren().add(month);

        Ui.column(debtors, "الزبون", 260, a -> a.customer().name());
        Ui.column(debtors, "الهاتف", 160, a -> Ui.text(a.customer().phone()));
        Ui.column(debtors, "الدين", 120, a -> Ui.money(a.balance()));

        root = new VBox(10, period, new HBox(10, sales, money, debts),
                new Label("الزبائن المدينون الآن"), debtors);
        show(LocalDate.now(), LocalDate.now());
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
            BigDecimal owed = report.debtors().stream().map(CustomerService.Account::balance)
                    .reduce(Ui.zero(), BigDecimal::add);
            fill(debts, "الديون المستحقة الآن", owed,
                    line("عدد المدينين", String.valueOf(report.debtors().size())),
                    line("المحصّل في الفترة", report.debtCollections().total()),
                    line("منه نقدي", report.debtCollections().cash()),
                    line("منه إلكتروني", report.debtCollections().electronic()));
            debtors.getItems().setAll(report.debtors());
        });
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
