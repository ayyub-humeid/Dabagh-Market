package com.supermarket.service;

import com.supermarket.dao.PurchaseInvoiceDao;
import com.supermarket.dao.SupplierDao;
import com.supermarket.database.DatabaseManager;
import com.supermarket.model.PurchaseInvoice;
import com.supermarket.model.PurchasePayment;
import com.supermarket.model.Supplier;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

public class SupplierService {

    /** A supplier and what we owe them now. */
    public record Account(Supplier supplier, BigDecimal owed) {
    }

    /** One line of a statement: bought raises what we owe, paid lowers it. */
    public record Line(LocalDateTime dateTime, String details, BigDecimal bought, BigDecimal paid,
                       BigDecimal after) {
    }

    private final DatabaseManager database;
    private final SupplierDao suppliers = new SupplierDao();
    private final PurchaseInvoiceDao purchases = new PurchaseInvoiceDao();

    public SupplierService(DatabaseManager database) {
        this.database = database;
    }

    public List<Account> accounts(String text) throws SQLException {
        try (Connection c = database.getConnection()) {
            List<Account> result = new ArrayList<>();
            for (Supplier supplier : suppliers.search(c, text)) {
                BigDecimal owed = new BigDecimal("0.00");
                for (PurchaseInvoice invoice : purchases.findBySupplier(c, supplier.id())) {
                    if (purchases.cancelledAt(c, invoice.id()).isEmpty()) {
                        owed = owed.add(invoice.remaining());
                    }
                }
                result.add(new Account(supplier, owed));
            }
            return result;
        }
    }

    /** id 0 adds a new supplier. */
    public void save(long id, String name, String phone, String notes) throws SQLException {
        String supplierName = name.strip();
        if (supplierName.isEmpty()) {
            throw new BusinessException("اكتب اسم المورد.");
        }
        Supplier supplier = new Supplier(id, supplierName, Checks.optional(phone), Checks.optional(notes));
        database.inTransaction(c -> {
            if (suppliers.search(c, supplierName).stream().anyMatch(other -> other.id() != id
                    && other.name().equals(supplierName) && Objects.equals(other.phone(), supplier.phone()))) {
                throw new BusinessException("يوجد مورد بنفس الاسم والهاتف.");
            }
            if (id == 0) {
                suppliers.insert(c, supplier);
            } else {
                suppliers.update(c, supplier);
            }
            return null;
        });
    }

    public void delete(long id) throws SQLException {
        try {
            database.inTransaction(c -> {
                suppliers.delete(c, id);
                return null;
            });
        } catch (SQLException e) {
            if (String.valueOf(e.getMessage()).contains("FOREIGN KEY")) {
                throw new BusinessException("لا يمكن حذف مورد له فواتير شراء.");
            }
            throw e;
        }
    }

    /** Purchases and payments, oldest first, with the amount owed after each. */
    public List<Line> statement(long supplierId) throws SQLException {
        try (Connection c = database.getConnection()) {
            List<Line> rows = new ArrayList<>();
            BigDecimal none = BigDecimal.ZERO;
            for (PurchaseInvoice header : purchases.findBySupplier(c, supplierId)) {
                PurchaseInvoice invoice = purchases.findById(c, header.id()).orElseThrow();
                String number = "فاتورة شراء رقم " + invoice.invoiceNumber();
                rows.add(new Line(invoice.dateTime(), number, invoice.total(), none, none));
                for (PurchasePayment p : invoice.payments()) {
                    rows.add(new Line(p.dateTime(), "دفعة على " + number, none, p.amount(), none));
                }
                for (PurchaseInvoiceDao.Return r : purchases.findReturns(c, invoice.id())) {
                    rows.add(new Line(r.dateTime(), "إرجاع مبلغ من " + number, none, r.amount().negate(), none));
                }
                purchases.cancelledAt(c, invoice.id()).ifPresent(when ->
                        rows.add(new Line(when, "إلغاء " + number, invoice.total().negate(), none, none)));
            }
            rows.sort(Comparator.comparing(Line::dateTime));
            BigDecimal owed = new BigDecimal("0.00");
            List<Line> result = new ArrayList<>();
            for (Line line : rows) {
                owed = owed.add(line.bought()).subtract(line.paid());
                result.add(new Line(line.dateTime(), line.details(), line.bought(), line.paid(), owed));
            }
            return result;
        }
    }
}
