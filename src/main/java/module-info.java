module com.supermarket {
    requires java.net.http;
    requires javafx.controls;
    requires javafx.fxml;
    requires java.sql;
    requires org.xerial.sqlitejdbc;

    opens com.supermarket to javafx.fxml;
    opens com.supermarket.controller to javafx.fxml;
    opens com.supermarket.model to javafx.base;

    exports com.supermarket;
}
