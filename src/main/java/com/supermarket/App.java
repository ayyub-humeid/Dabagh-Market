package com.supermarket;

import com.supermarket.controller.LoginView;
import com.supermarket.controller.MainController;
import com.supermarket.database.DatabaseManager;
import com.supermarket.service.AccountService;
import com.supermarket.service.BackupService;
import com.supermarket.service.ExpenseService;
import com.supermarket.service.PurchaseService;
import com.supermarket.service.ReportService;
import com.supermarket.service.SupplierService;
import com.supermarket.service.CategoryService;
import com.supermarket.service.CustomerService;
import com.supermarket.service.DebtService;
import com.supermarket.service.InvoiceService;
import com.supermarket.service.LoginService;
import com.supermarket.service.ProductService;
import com.supermarket.service.SaleService;
import com.supermarket.service.SalesDraftService;
import com.supermarket.service.SettingsService;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.geometry.NodeOrientation;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.SQLException;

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
        // Nothing of the system is built until the owner has signed in.
        Scene[] scene = new Scene[1];
        LoginView login = new LoginView(new LoginService(database), () -> openMain(scene[0]));
        scene[0] = new Scene(login.node(), 1200, 750);
        scene[0].setNodeOrientation(NodeOrientation.RIGHT_TO_LEFT);
        new SettingsService(database).loadTheme().applyTo(scene[0].getStylesheets());

        stage.setTitle("الدباغ ماركت");
        stage.setScene(scene[0]);
        stage.setMinWidth(1000);
        stage.setMinHeight(600);
        stage.show();
    }

    private void openMain(Scene scene) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/MainView.fxml"));
            Parent root = loader.load();
            scene.setRoot(root);
            MainController main = loader.getController();
            main.setUpMoney(new AccountService(database), new SupplierService(database),
                    new PurchaseService(database), new ExpenseService(database), new ReportService(database),
                    new BackupService(database));
            main.setUp(new SettingsService(database), new CategoryService(database), new ProductService(database),
                    new SaleService(database), new InvoiceService(database), new CustomerService(database),
                    new DebtService(database), new SalesDraftService(database));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
