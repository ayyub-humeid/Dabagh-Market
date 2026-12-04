package com.supermarket.controller;

import com.supermarket.model.Product;
import com.supermarket.model.SalesDraft;
import com.supermarket.service.BusinessException;
import com.supermarket.service.ProductService;
import com.supermarket.service.SaleService;
import com.supermarket.service.SalesDraftService;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.sql.SQLException;

/**
 * Several sales baskets open at once, one buyer per tab. Each tab is backed by a draft in the
 * database, so it survives a crash or a close. There is always at least one tab.
 */
final class SalesTabs {

    private final TabPane pane = new TabPane();
    private final VBox root;
    private final SalesDraftService drafts;
    private final ProductService products;
    private final SaleService saleService;
    private int opened;

    SalesTabs(SalesDraftService drafts, ProductService products, SaleService saleService) {
        this.drafts = drafts;
        this.products = products;
        this.saleService = saleService;
        pane.setTabClosingPolicy(TabPane.TabClosingPolicy.ALL_TABS);
        Button add = Ui.button("+ فاتورة جديدة", "secondary", () -> Ui.run(pane, () -> newTab(null)));
        add.setFocusTraversable(false);
        root = new VBox(6, add, pane);
        VBox.setVgrow(pane, Priority.ALWAYS);
        Ui.run(root, () -> {
            for (SalesDraft draft : drafts.all()) {
                addTab(draft);
            }
        });
        pane.getSelectionModel().selectedItemProperty().addListener((property, previous, tab) -> focusCurrent());
    }

    VBox node() {
        return root;
    }

    void onOpen() {
        if (pane.getTabs().isEmpty()) {
            Ui.run(root, () -> newTab(null));
        }
        focusCurrent();
    }

    void addProductToCurrent(Product product) {
        current().addProduct(product);
    }

    /** Opens a pending invoice in its own tab, or goes to the tab that already has it. */
    void continuePending(long invoiceId) {
        for (Tab tab : pane.getTabs()) {
            if (Long.valueOf(invoiceId).equals(controller(tab).targetInvoiceId())) {
                pane.getSelectionModel().select(tab);
                return;
            }
        }
        Ui.run(root, () -> newTab(invoiceId));
    }

    private void newTab(Long invoiceId) throws SQLException {
        // Read first, so a refusal leaves no empty draft behind.
        SaleService.Receipt receipt = invoiceId == null ? null : saleService.receiptById(invoiceId);
        long id = drafts.createEmpty(pane.getTabs().size(), invoiceId);
        if (receipt != null) {
            drafts.save(id, receipt.customer() == null ? null : receipt.customer().id(), BigDecimal.ZERO,
                    BigDecimal.ZERO, null, "electronic", false, receipt.invoice().lines());
        }
        SalesDraft draft = drafts.find(id).orElseThrow(() -> new BusinessException("تعذر فتح الفاتورة."));
        pane.getSelectionModel().select(addTab(draft));
    }

    private Tab addTab(SalesDraft draft) {
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/SalesView.fxml"));
        Parent view;
        try {
            view = loader.load();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        SalesController controller = loader.getController();
        controller.setUp(products, saleService);
        controller.bindDraft(draft.id(), draft.targetInvoiceId(), drafts);
        controller.loadDraft(draft);
        Tab tab = new Tab(null, view);
        String numbered = "زبون " + ++opened;
        tab.textProperty().bind(controller.customerName().map(name -> name.isEmpty() ? numbered : name)
                .orElse(numbered));
        tab.setUserData(controller);
        tab.setOnCloseRequest(event -> {
            // Removed here rather than by the TabPane, so a replacement can be opened afterwards.
            event.consume();
            close(tab);
        });
        pane.getTabs().add(tab);
        return tab;
    }

    private void close(Tab tab) {
        SalesController controller = controller(tab);
        if (controller.hasLines()
                && !Dialogs.confirm(pane, "إغلاق هذه الفاتورة بدون حفظ؟ سيضيع ما لم يُحفظ.", "إغلاق")) {
            return;
        }
        Ui.run(root, () -> {
            drafts.delete(controller.draftId());
            pane.getTabs().remove(tab);
            if (pane.getTabs().isEmpty()) {
                newTab(null);
            }
        });
    }

    private void focusCurrent() {
        if (pane.getSelectionModel().getSelectedItem() != null) {
            current().refreshAccounts();
            current().refreshQuickProducts();
            current().focusScan();
        }
    }

    private SalesController current() {
        return controller(pane.getSelectionModel().getSelectedItem());
    }

    private static SalesController controller(Tab tab) {
        return (SalesController) tab.getUserData();
    }
}
