package com.supermarket.service;

import com.supermarket.dao.CategoryDao;
import com.supermarket.dao.ProductDao;
import com.supermarket.database.DatabaseManager;
import com.supermarket.model.Category;
import com.supermarket.model.Product;
import com.supermarket.util.DbValues;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

public class ProductService {

    private final DatabaseManager database;
    private final ProductDao products = new ProductDao();
    private final CategoryDao categories = new CategoryDao();

    public ProductService(DatabaseManager database) {
        this.database = database;
    }

    public List<Category> allCategories() throws SQLException {
        try (Connection c = database.getConnection()) {
            return categories.findAll(c);
        }
    }

    public Optional<Product> findByBarcode(String barcode) throws SQLException {
        try (Connection c = database.getConnection()) {
            return products.findByBarcode(c, barcode);
        }
    }

    public List<Product> search(String nameOrBarcode, Long categoryId) throws SQLException {
        try (Connection c = database.getConnection()) {
            return products.search(c, nameOrBarcode, categoryId);
        }
    }

    public List<Product> mostSold(int limit) throws SQLException {
        try (Connection c = database.getConnection()) {
            return products.mostSold(c, limit);
        }
    }

    public void add(String barcode, String name, Long categoryId, BigDecimal purchasePrice,
                    BigDecimal salePrice, BigDecimal quantity, String unit) throws SQLException {
        final String barcodeStr = barcode.strip();
        final String nameStr = name.strip();
        final String unitStr = unit.strip();
        if (quantity == null || quantity.signum() < 0) {
            throw new BusinessException("الكمية لا يمكن أن تكون سالبة.");
        }
        database.inTransaction(c -> {
            validate(c, barcodeStr, nameStr, purchasePrice, salePrice, unitStr, 0);
            products.insert(c, new Product(0, barcodeStr, nameStr, categoryId, purchasePrice, salePrice, quantity, unitStr));
            return null;
        });
    }

    public void edit(long id, String barcode, String name, Long categoryId, BigDecimal purchasePrice,
                     BigDecimal salePrice, String unit) throws SQLException {
        final String barcodeStr = barcode.strip();
        final String nameStr = name.strip();
        final String unitStr = unit.strip();
        database.inTransaction(c -> {
            validate(c, barcodeStr, nameStr, purchasePrice, salePrice, unitStr, id);
            Optional<Product> old = products.findById(c, id);
            if (old.isEmpty()) {
                throw new BusinessException("المنتج غير موجود.");
            }
            products.update(c, new Product(id, barcodeStr, nameStr, categoryId, purchasePrice, salePrice,
                    old.get().quantity(), unitStr));
            return null;
        });
    }

    /**
     * Sets the stock to what was counted on the shelf. Only the quantity changes: no money, sales or
     * profit. The old quantity and the reason are kept.
     */
    public void adjustStock(long id, BigDecimal counted, String reason) throws SQLException {
        if (counted == null || counted.signum() < 0 || counted.compareTo(new BigDecimal("1000000")) > 0
                || counted.stripTrailingZeros().scale() > 3) {
            throw new BusinessException("الكمية غير صحيحة.");
        }
        if (reason == null || reason.isBlank()) {
            throw new BusinessException("اكتب سبب التعديل.");
        }
        database.inTransaction(c -> {
            Product product = products.findById(c, id)
                    .orElseThrow(() -> new BusinessException("المنتج غير موجود."));
            BigDecimal change = counted.subtract(product.quantity());
            if (change.signum() == 0) {
                throw new BusinessException("الكمية لم تتغير.");
            }
            products.adjustQuantity(c, id, change);
            products.logAdjustment(c, id, product.quantity(), counted, reason.strip(),
                    LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
            return null;
        });
    }

    public void delete(long id) throws SQLException {
        try {
            database.inTransaction(c -> {
                products.delete(c, id);
                return null;
            });
        } catch (SQLException e) {
            // Invoice lines point at their product, so a sold product must stay.
            if (String.valueOf(e.getMessage()).contains("FOREIGN KEY")) {
                throw new BusinessException("لا يمكن حذف منتج له فواتير.");
            }
            throw e;
        }
    }

    private void validate(Connection c, String barcode, String name, BigDecimal purchasePrice,
                          BigDecimal salePrice, String unit, long ownId) throws SQLException {
        if (barcode.isEmpty()) {
            throw new BusinessException("اكتب رمز المنتج.");
        }
        if (name.isEmpty()) {
            throw new BusinessException("اكتب اسم المنتج.");
        }
        if (purchasePrice == null || purchasePrice.signum() <= 0) {
            throw new BusinessException("سعر الشراء يجب أن يكون أكبر من صفر، ليحسب الربح بدقة.");
        }
        if (salePrice == null || salePrice.signum() < 0) {
            throw new BusinessException("سعر البيع يجب أن يكون موجب.");
        }
        if (purchasePrice.scale() > 2 || salePrice.scale() > 2) {
            throw new BusinessException("السعر يصل إلى فلسين فقط.");
        }

        boolean barcodeTaken = products.search(c, barcode, null).stream()
                .anyMatch(p -> p.id() != ownId && p.barcode().equals(barcode));
        if (barcodeTaken) {
            throw new BusinessException("رمز هذا المنتج موجود.");
        }
    }
}
