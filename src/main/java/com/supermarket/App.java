package com.supermarket;

import com.supermarket.controller.MainController;
import com.supermarket.database.DatabaseManager;
import com.supermarket.service.AccountService;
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
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.geometry.NodeOrientation;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class App extends Application {

    static {
        // JavaFX's cached glyph drawing cuts off Arabic below the baseline (dots, tails of letters).
        // Drawing text as outlines avoids it. This must be set before JavaFX starts.
        System.setProperty("prism.fontSizeLimit", "1");
    }

    private DatabaseManager database;

    @Override
    public void init() throws Exception {
        database = new DatabaseManager(DatabaseManager.defaultDatabaseFile());
        database.initialize();
    }

    @Override
    public void start(Stage stage) throws Exception {
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/MainView.fxml"));
        Parent root = loader.load();
        Scene scene = new Scene(root, 1200, 750);
        scene.setNodeOrientation(NodeOrientation.RIGHT_TO_LEFT);
        loader.<MainController>getController().setUpMoney(new AccountService(database),
                new SupplierService(database), new PurchaseService(database), new ExpenseService(database),
                new ReportService(database));
        loader.<MainController>getController().setUp(new SettingsService(database), new CategoryService(database), new ProductService(database),
                new SaleService(database), new InvoiceService(database),
                new CustomerService(database), new DebtService(database));

        stage.setTitle("السوبرماركت");
        stage.setScene(scene);
        stage.setMinWidth(1000);
        stage.setMinHeight(600);
        stage.show();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
