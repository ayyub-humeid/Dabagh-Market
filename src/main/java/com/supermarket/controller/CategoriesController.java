package com.supermarket.controller;

import com.supermarket.model.Category;
import com.supermarket.service.BusinessException;
import com.supermarket.service.CategoryService;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;

import java.sql.SQLException;

public class CategoriesController {

    @FunctionalInterface
    private interface Action {
        void run() throws SQLException;
    }

    @FXML
    private TextField nameField;
    @FXML
    private TextField searchField;
    @FXML
    private Button saveButton;
    @FXML
    private Button cancelButton;
    @FXML
    private Button editButton;
    @FXML
    private Button deleteButton;
    @FXML
    private TableView<Category> table;
    @FXML
    private TableColumn<Category, String> nameColumn;

    private final ObservableList<Category> categories = FXCollections.observableArrayList();
    private final FilteredList<Category> visible = new FilteredList<>(categories);
    private CategoryService service;
    private Category editing;

    @FXML
    private void initialize() {
        nameColumn.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().name()));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setItems(visible);
        table.setPlaceholder(new Label("لا توجد تصنيفات"));
        searchField.textProperty().addListener((property, previous, text) -> {
            String wanted = text.strip().toLowerCase();
            visible.setPredicate(category -> category.name().toLowerCase().contains(wanted));
        });
        var nothingSelected = table.getSelectionModel().selectedItemProperty().isNull();
        editButton.disableProperty().bind(nothingSelected);
        deleteButton.disableProperty().bind(nothingSelected);
        table.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                edit();
            }
        });
        table.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                edit();
            }
        });
        cancelEdit();
    }

    void setUp(CategoryService service) {
        this.service = service;
        run(this::reload);
    }

    @FXML
    private void save() {
        run(() -> {
            if (editing == null) {
                service.add(nameField.getText());
            } else {
                service.rename(editing.id(), nameField.getText());
            }
            cancelEdit();
            reload();
        });
        nameField.requestFocus();
    }

    @FXML
    private void edit() {
        Category selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        editing = selected;
        nameField.setText(selected.name());
        saveButton.setText("حفظ التعديل");
        cancelButton.setVisible(true);
        cancelButton.setManaged(true);
        nameField.requestFocus();
    }

    @FXML
    private void cancelEdit() {
        editing = null;
        nameField.clear();
        saveButton.setText("إضافة");
        cancelButton.setVisible(false);
        cancelButton.setManaged(false);
    }

    @FXML
    private void delete() {
        Category selected = table.getSelectionModel().getSelectedItem();
        if (selected == null
                || !Dialogs.confirm(table, "حذف التصنيف \"" + selected.name() + "\"؟", "حذف")) {
            return;
        }
        run(() -> {
            service.delete(selected.id());
            cancelEdit();
            reload();
        });
    }

    private void reload() throws SQLException {
        categories.setAll(service.findAll());
        table.getSelectionModel().clearSelection();
    }

    private void run(Action action) {
        try {
            action.run();
        } catch (BusinessException e) {
            Dialogs.error(table, e.getMessage());
        } catch (SQLException e) {
            e.printStackTrace();
            Dialogs.error(table, "تعذر الوصول إلى قاعدة البيانات.");
        }
    }
}
