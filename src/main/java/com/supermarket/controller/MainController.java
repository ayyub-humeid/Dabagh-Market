package com.supermarket.controller;

import com.supermarket.service.AccountService;
import com.supermarket.service.BackupService;
import com.supermarket.service.BusinessException;
import com.supermarket.service.ExpenseService;
import com.supermarket.service.PurchaseService;
import com.supermarket.service.ReportService;
import com.supermarket.service.SupplierService;
import com.supermarket.service.CategoryService;
import com.supermarket.service.CustomerService;
import com.supermarket.service.DebtService;
import com.supermarket.service.InvoiceService;
import com.supermarket.service.ProductService;
import com.supermarket.service.SaleService;
import com.supermarket.service.SettingsService;
import com.supermarket.util.Theme;
import com.supermarket.model.Product;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.layout.FlowPane;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.Parent;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.SQLException;
import java.util.List;

public class MainController {

    @FXML
    private VBox sidebar;

    @FXML
    private Label pageTitle;

    @FXML
    private Button themeButton;

    @FXML
    private Button menuButton;

    @FXML
    private StackPane contentArea;

    private final ToggleGroup navigation = new ToggleGroup();
    private SettingsService settings;
    private CategoryService categories;
    private ProductService products;
    private SaleService saleService;
    private InvoiceService invoices;
    private CustomerService customers;
    private DebtService debts;
    private AccountService accounts;
    private SupplierService suppliers;
    private PurchaseService purchases;
    private ExpenseService expenses;
    private ReportService reports;
    private BackupService backups;
    private Theme theme;
    // Kept while the app runs, so an unfinished invoice survives a visit to another section.
    private Parent salesView;
    private SalesController sales;

    @FXML
    private void initialize() {
        menuButton.setGraphic(Icons.of(Icons.MENU));
        for (Section section : Section.values()) {
            if (section == Section.BACKUP) {
                Region gap = new Region();
                VBox.setVgrow(gap, Priority.ALWAYS);
                sidebar.getChildren().add(gap);
            }
            ToggleButton item = new ToggleButton(section.title, Icons.of(section.icon));
            item.getStyleClass().setAll("nav-item");
            item.setMaxWidth(Double.MAX_VALUE);
            item.setToggleGroup(navigation);
            item.setUserData(section);
            sidebar.getChildren().add(item);
        }
        navigation.selectedToggleProperty().addListener((property, previous, selected) -> {
            if (selected == null) {
                // Clicking the active item must not leave nothing selected.
                navigation.selectToggle(previous);
            } else {
                show((Section) selected.getUserData());
            }
        });
        navigation.selectToggle(navigation.getToggles().getFirst());
    }

    /** Call once, after the view is placed in a scene. */
    public void setUp(SettingsService settings, CategoryService categories, ProductService products,
                      SaleService saleService, InvoiceService invoices,
                      CustomerService customers, DebtService debts) throws SQLException {
        this.settings = settings;
        this.categories = categories;
        this.products = products;
        this.saleService = saleService;
        this.invoices = invoices;
        this.customers = customers;
        this.debts = debts;
        applyTheme(settings.loadTheme());
        // The first page was selected before the services arrived.
        show((Section) navigation.getSelectedToggle().getUserData());
    }

    /** The services behind purchases, suppliers, accounts and expenses. */
    public void setUpMoney(AccountService accounts, SupplierService suppliers, PurchaseService purchases,
                           ExpenseService expenses, ReportService reports, BackupService backups) {
        this.accounts = accounts;
        this.suppliers = suppliers;
        this.purchases = purchases;
        this.expenses = expenses;
        this.reports = reports;
        this.backups = backups;
    }

    @FXML
    private void toggleSidebar() {
        boolean visible = !sidebar.isVisible();
        sidebar.setVisible(visible);
        sidebar.setManaged(visible);
    }

    @FXML
    private void toggleTheme() {
        applyTheme(theme.other());
        try {
            settings.saveTheme(theme);
        } catch (SQLException e) {
            e.printStackTrace();
            Dialogs.error(contentArea, "تعذر حفظ اختيار المظهر.");
        }
    }

    private void applyTheme(Theme newTheme) {
        theme = newTheme;
        theme.applyTo(contentArea.getScene().getStylesheets());
        // The button names the mode it switches to.
        themeButton.setText(theme == Theme.LIGHT ? "الوضع الليلي" : "الوضع النهاري");
        themeButton.setGraphic(Icons.of(theme == Theme.LIGHT ? Icons.MOON : Icons.SUN));
    }

    private void show(Section section) {
        pageTitle.setText(section.title);
        if (section == Section.DASHBOARD) {
            showDashboard();
            return;
        }
        if (section == Section.SALES) {
            showSales();
            return;
        }
        if (section == Section.INVOICES) {
            showInvoices();
            return;
        }
        if (section == Section.CUSTOMERS) {
            showCustomers();
            return;
        }
        if (section == Section.PRODUCTS) {
            showProducts();
            return;
        }
        if (section == Section.CATEGORIES) {
            showCategories();
            return;
        }
        Parent view = switch (section) {
            case PURCHASES -> new PurchasesView(purchases, suppliers, products, accounts).node();
            case SUPPLIERS -> new SuppliersView(suppliers).node();
            case ACCOUNTS -> new AccountsView(accounts).node();
            case EXPENSES -> new ExpensesView(expenses).node();
            case REPORTS -> new ReportsView(reports).node();
            case BACKUP -> new BackupView(backups).node();
            default -> null;
        };
        if (view != null) {
            contentArea.getChildren().setAll(view);
            return;
        }
        Label placeholder = new Label("قسم " + section.title + " قيد الإعداد", Icons.of(section.icon));
        placeholder.setContentDisplay(ContentDisplay.TOP);
        placeholder.getStyleClass().add("empty-text");
        contentArea.getChildren().setAll(placeholder);
    }

    private void showDashboard() {
        Button newSale = new Button("فاتورة جديدة", Icons.of(Icons.SALES));
        newSale.getStyleClass().add("quick-action");
        newSale.setContentDisplay(ContentDisplay.TOP);
        newSale.setOnAction(event -> openSales());

        FlowPane cards = new FlowPane(8, 8);
        cards.setAlignment(Pos.CENTER);
        cards.setMaxWidth(680);
        try {
            // Not there yet on the first draw; setUp draws this page again.
            for (Product product : products == null ? List.<Product>of() : products.mostSold(12)) {
                cards.getChildren().add(SalesController.card(product, () -> {
                    openSales();
                    sales.addProduct(product);
                }));
            }
        } catch (SQLException e) {
            e.printStackTrace();
            Dialogs.error(contentArea, "تعذر الوصول إلى قاعدة البيانات.");
        }
        VBox home = new VBox(24, newSale, cards);
        home.setAlignment(Pos.CENTER);
        contentArea.getChildren().setAll(home);
    }

    private void openSales() {
        navigation.getToggles().stream()
                .filter(item -> item.getUserData() == Section.SALES)
                .findFirst().ifPresent(navigation::selectToggle);
    }

    private void showSales() {
        if (salesView == null) {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/SalesView.fxml"));
            try {
                salesView = loader.load();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            sales = loader.getController();
            sales.setUp(products, saleService);
        }
        contentArea.getChildren().setAll(salesView);
        sales.refreshAccounts();
        sales.refreshQuickProducts();
        sales.focusScan();
    }

    private void showInvoices() {
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/InvoicesView.fxml"));
        try {
            Parent view = loader.load();
            contentArea.getChildren().setAll(view);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        InvoicesController list = loader.getController();
        Parent listView = (Parent) contentArea.getChildren().getFirst();
        list.setUp(invoices, saleService, id -> editInvoice(id, listView, list));
    }

    /** The list stays loaded behind the editor, so its filters are still there afterwards. */
    private void editInvoice(long invoiceId, Parent listView, InvoicesController list) {
        try {
            SaleService.Editable invoice = saleService.openForEdit(invoiceId);
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/SalesView.fxml"));
            Parent editor = loader.load();
            SalesController controller = loader.getController();
            contentArea.getChildren().setAll(editor);
            pageTitle.setText("تعديل فاتورة");
            controller.setUp(products, saleService);
            controller.edit(invoice, () -> {
                pageTitle.setText(Section.INVOICES.title);
                contentArea.getChildren().setAll(listView);
                list.load();
            });
        } catch (BusinessException e) {
            Dialogs.error(contentArea, e.getMessage());
        } catch (SQLException e) {
            e.printStackTrace();
            Dialogs.error(contentArea, "تعذر الوصول إلى قاعدة البيانات.");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void showCustomers() {
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/CustomersView.fxml"));
        try {
            Parent view = loader.load();
            contentArea.getChildren().setAll(view);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        loader.<CustomersController>getController().setUp(customers, debts);
    }

    private void showCategories() {
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/CategoriesView.fxml"));
        try {
            Parent view = loader.load();
            contentArea.getChildren().setAll(view);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        loader.<CategoriesController>getController().setUp(categories);
    }

    private void showProducts() {
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/ProductsView.fxml"));
        try {
            Parent view = loader.load();
            contentArea.getChildren().setAll(view);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        loader.<ProductsController>getController().setUp(products);
    }
}
