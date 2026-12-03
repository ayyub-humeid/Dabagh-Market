package com.supermarket.controller;

import com.supermarket.model.Account;
import com.supermarket.service.BusinessException;
import com.supermarket.util.DbValues;
import javafx.beans.property.SimpleStringProperty;
import javafx.event.ActionEvent;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.function.Function;
import java.util.function.IntConsumer;

/** The pieces the money screens share. */
final class Ui {

    @FunctionalInterface
    interface Action {
        void run() throws SQLException;
    }

    private Ui() {
    }

    /** Shows refusals and database errors instead of letting them vanish into the console. */
    static void run(Node owner, Action action) {
        try {
            action.run();
        } catch (BusinessException e) {
            Dialogs.error(owner, e.getMessage());
        } catch (SQLException e) {
            e.printStackTrace();
            Dialogs.error(owner, "تعذر الوصول إلى قاعدة البيانات.");
        }
    }

    static <T> TableView<T> table(String empty) {
        TableView<T> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(new Label(empty));
        table.setMinHeight(80);
        table.setPrefHeight(200);
        VBox.setVgrow(table, Priority.ALWAYS);
        return table;
    }

    static <T> void column(TableView<T> table, String title, double width, Function<T, String> value) {
        TableColumn<T, String> column = new TableColumn<>(title);
        column.setPrefWidth(width);
        column.setCellValueFactory(cell -> new SimpleStringProperty(value.apply(cell.getValue())));
        table.getColumns().add(column);
    }

    static Button button(String text, String style, Runnable onClick) {
        Button button = new Button(text);
        if (style != null) {
            button.getStyleClass().add(style);
        }
        button.setMinWidth(Region.USE_PREF_SIZE);
        button.setOnAction(event -> onClick.run());
        return button;
    }

    static HBox row(Node... nodes) {
        HBox row = new HBox(8, nodes);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    static Region spring() {
        Region spring = new Region();
        HBox.setHgrow(spring, Priority.ALWAYS);
        return spring;
    }

    static Label caption(String text) {
        Label label = new Label(text);
        label.setMinWidth(Region.USE_PREF_SIZE);
        return label;
    }

    static TextField field(String prompt, double width) {
        TextField field = new TextField();
        field.setPromptText(prompt);
        field.setPrefWidth(width);
        return field;
    }

    /** A field with its name above it. */
    static VBox labelled(String name, Node field) {
        VBox box = new VBox(4, new Label(name), field);
        HBox.setHgrow(box, Priority.ALWAYS);
        return box;
    }

    static VBox formBox(Label title, Node... rows) {
        title.getStyleClass().add("label-bold");
        VBox box = new VBox(8, title);
        box.getChildren().addAll(rows);
        box.getStyleClass().add("form-box");
        return box;
    }

    static Label stats() {
        Label label = new Label();
        label.getStyleClass().add("stats");
        return label;
    }

    static DatePicker day(String prompt, Runnable onChange) {
        DatePicker picker = new DatePicker();
        DebtsDialog.dayPicker(picker);
        picker.setPromptText(prompt);
        picker.setPrefWidth(135);
        picker.valueProperty().addListener((property, previous, value) -> onChange.run());
        return picker;
    }

    /** "From, to, today, all" in one line. */
    static HBox period(DatePicker from, DatePicker to) {
        Button today = button("اليوم", "secondary", () -> {
            from.setValue(java.time.LocalDate.now());
            to.setValue(java.time.LocalDate.now());
        });
        Button all = button("الكل", "secondary", () -> {
            from.setValue(null);
            to.setValue(null);
        });
        return row(caption("من"), from, caption("إلى"), to, today, all);
    }

    /** Two toggle buttons, one view showing at a time. onSwitch runs after each press. */
    static VBox views(String first, Node firstView, String second, Node secondView, IntConsumer onSwitch) {
        ToggleButton a = new ToggleButton(first);
        ToggleButton b = new ToggleButton(second);
        HBox bar = new HBox(a, b);
        bar.getStyleClass().add("methods");
        VBox root = new VBox(8, bar, firstView, secondView);
        VBox.setVgrow(firstView, Priority.ALWAYS);
        VBox.setVgrow(secondView, Priority.ALWAYS);
        IntConsumer show = index -> {
            a.setSelected(index == 0);
            b.setSelected(index == 1);
            firstView.setVisible(index == 0);
            firstView.setManaged(index == 0);
            secondView.setVisible(index == 1);
            secondView.setManaged(index == 1);
        };
        a.addEventHandler(ActionEvent.ACTION, event -> {
            show.accept(0);
            onSwitch.accept(0);
        });
        b.addEventHandler(ActionEvent.ACTION, event -> {
            show.accept(1);
            onSwitch.accept(1);
        });
        show.accept(0);
        return root;
    }

    static <T> void names(ComboBox<T> combo, Function<T, String> name) {
        combo.setConverter(new StringConverter<>() {
            @Override
            public String toString(T value) {
                return value == null ? "" : name.apply(value);
            }

            @Override
            public T fromString(String text) {
                return combo.getValue();
            }
        });
    }

    static ComboBox<Account> accounts(String prompt) {
        ComboBox<Account> combo = new ComboBox<>();
        combo.setPromptText(prompt);
        names(combo, account -> account.owner() + " - " + account.name());
        return combo;
    }

    /** A typed amount, Arabic digits included. An empty box is zero. */
    static BigDecimal amount(TextField field) {
        String text = SalesController.normalizeDigits(field.getText()).strip();
        try {
            return text.isEmpty() ? BigDecimal.ZERO : new BigDecimal(text);
        } catch (NumberFormatException e) {
            throw new BusinessException("اكتب رقماً صحيحاً.");
        }
    }

    static BigDecimal zero() {
        return new BigDecimal("0.00");
    }

    static String money(BigDecimal value) {
        return DbValues.formatPrice(value);
    }

    /** For table columns where nothing reads better as a dash than as 0.00. */
    static String moneyOrDash(BigDecimal value) {
        return value.signum() == 0 ? "—" : DbValues.formatPrice(value);
    }

    static String text(String value) {
        return value == null ? "—" : value;
    }
}
