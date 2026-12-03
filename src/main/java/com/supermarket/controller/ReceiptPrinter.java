package com.supermarket.controller;

import com.supermarket.model.InvoiceLine;
import com.supermarket.model.PaymentMethod;
import com.supermarket.model.PaymentStatus;
import com.supermarket.service.BusinessException;
import com.supermarket.service.SaleService;
import com.supermarket.util.DbValues;
import javafx.geometry.Pos;
import javafx.print.PageLayout;
import javafx.print.PageOrientation;
import javafx.print.Printer;
import javafx.print.PrinterJob;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.transform.Scale;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * The 80mm sales receipt. It is laid out left to right with the Arabic aligned by hand, because
 * printing does not reliably keep a mirrored layout.
 */
final class ReceiptPrinter {

    private static final String SHOP = "الدباغ ماركت";
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    // The printable width of an 80mm roll, in points.
    private static final double WIDTH = 204;

    private ReceiptPrinter() {
    }

    /** Asks for the printer, then prints. Does nothing if the dialog is closed. */
    static void print(Node owner, SaleService.Receipt receipt) {
        PrinterJob job = PrinterJob.createPrinterJob();
        if (job == null) {
            throw new BusinessException("لا توجد طابعة معرّفة على الجهاز.");
        }
        if (!job.showPrintDialog(owner.getScene().getWindow())) {
            return;
        }
        Printer printer = job.getPrinter();
        PageLayout layout = printer.createPageLayout(job.getJobSettings().getPageLayout().getPaper(),
                PageOrientation.PORTRAIT, Printer.MarginType.HARDWARE_MINIMUM);
        double scale = Math.min(1, layout.getPrintableWidth() / WIDTH);
        for (VBox page : pages(receipt, layout.getPrintableHeight() / scale)) {
            page.getTransforms().add(new Scale(scale, scale));
            if (!job.printPage(layout, page)) {
                job.cancelJob();
                throw new BusinessException("تعذرت الطباعة. تأكد من الطابعة والورق.");
            }
        }
        job.endJob();
    }

    /** Splits the receipt wherever the next block would pass the page height. */
    private static List<VBox> pages(SaleService.Receipt receipt, double height) {
        List<VBox> pages = new ArrayList<>();
        VBox page = page();
        double used = 0;
        for (Region block : blocks(receipt)) {
            VBox probe = page();
            probe.getChildren().add(block);
            new Scene(new Group(probe));
            probe.applyCss();
            probe.layout();
            double tall = probe.prefHeight(WIDTH);
            probe.getChildren().clear();
            if (used + tall > height && used > 0) {
                pages.add(page);
                page = page();
                used = 0;
            }
            page.getChildren().add(block);
            used += tall;
        }
        pages.add(page);
        for (VBox done : pages) {
            new Scene(new Group(done));
            done.applyCss();
            done.layout();
        }
        return pages;
    }

    private static VBox page() {
        VBox page = new VBox();
        page.setMinWidth(WIDTH);
        page.setPrefWidth(WIDTH);
        page.setMaxWidth(WIDTH);
        page.setStyle("-fx-background-color: white;");
        return page;
    }

    private static List<Region> blocks(SaleService.Receipt receipt) {
        var invoice = receipt.invoice();
        List<Region> blocks = new ArrayList<>();
        blocks.add(centered(SHOP, 15, true));
        blocks.add(centered("فاتورة رقم " + invoice.invoiceNumber(), 10, true));
        blocks.add(centered(invoice.dateTime().format(WHEN), 9, false));
        if (receipt.customer() != null) {
            blocks.add(centered("الزبون: " + receipt.customer().name(), 9, false));
        }
        blocks.add(rule());
        for (InvoiceLine line : invoice.lines()) {
            Label name = text(line.productName(), 9, false);
            name.setWrapText(true);
            name.setMinWidth(WIDTH);
            name.setMaxWidth(WIDTH);
            name.setAlignment(Pos.CENTER_RIGHT);
            String amount = line.quantity().stripTrailingZeros().toPlainString()
                    + " × " + DbValues.formatPrice(line.unitPrice());
            blocks.add(new VBox(name, pair(DbValues.formatPrice(line.lineTotal()), amount, 9, false)));
        }
        blocks.add(rule());
        blocks.add(pair(DbValues.formatPrice(invoice.total()) + " ₪", "الإجمالي", 12, true));
        blocks.add(pair(DbValues.formatPrice(invoice.paid()), "المدفوع", 9, false));
        if (invoice.remaining().signum() > 0) {
            blocks.add(pair(DbValues.formatPrice(invoice.remaining()), "الباقي دين", 10, true));
        }
        String methods = invoice.payments().stream()
                .filter(p -> p.status() == PaymentStatus.ACTIVE)
                .map(p -> p.method() == PaymentMethod.CASH ? "نقدي" : "إلكتروني")
                .distinct()
                .collect(Collectors.joining(" + "));
        if (invoice.remaining().signum() > 0) {
            methods = methods.isEmpty() ? "دين" : methods + " + دين";
        }
        blocks.add(centered("طريقة الدفع: " + methods, 9, false));
        blocks.add(rule());
        blocks.add(centered("شكراً لزيارتكم", 10, false));
        return blocks;
    }

    private static Label text(String value, double size, boolean bold) {
        Label label = new Label(value);
        label.setStyle("-fx-font-family: 'IBM Plex Sans Arabic" + (bold ? "" : " Medium") + "';"
                + "-fx-font-weight: " + (bold ? "bold" : "normal") + ";"
                + "-fx-font-size: " + size + "px; -fx-text-fill: black;");
        return label;
    }

    private static Label centered(String value, double size, boolean bold) {
        Label label = text(value, size, bold);
        label.setWrapText(true);
        label.setMinWidth(WIDTH);
        label.setMaxWidth(WIDTH);
        label.setAlignment(Pos.CENTER);
        return label;
    }

    private static HBox pair(String left, String right, double size, boolean bold) {
        Region gap = Ui.spring();
        HBox row = new HBox(text(left, size, bold), gap, text(right, size, bold));
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private static Region rule() {
        Region line = new Region();
        line.setStyle("-fx-border-color: black transparent transparent transparent; -fx-border-style: dashed;");
        line.setMinHeight(1);
        VBox box = new VBox(line);
        box.setStyle("-fx-padding: 4 0 3 0;");
        return box;
    }
}
