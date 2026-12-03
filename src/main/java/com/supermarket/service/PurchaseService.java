package com.supermarket.service;

import com.supermarket.dao.HistoryDao;
import com.supermarket.dao.ProductDao;
import com.supermarket.dao.PurchaseInvoiceDao;
import com.supermarket.dao.SupplierDao;
import com.supermarket.database.DatabaseManager;
import com.supermarket.model.History;
import com.supermarket.model.HistoryAction;
import com.supermarket.model.PaymentMethod;
import com.supermarket.model.Product;
import com.supermarket.model.PurchaseInvoice;
import com.supermarket.model.PurchaseLine;
import com.supermarket.model.PurchasePayment;
import com.supermarket.model.Supplier;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class PurchaseService {

    private static final BigDecimal MAX_QUANTITY = new BigDecimal("100000");

    public record Row(PurchaseInvoice invoice, Supplier supplier, boolean cancelled) {
    }

    private final DatabaseManager database;
    private final PurchaseInvoiceDao purchases = new PurchaseInvoiceDao();
    private final SupplierDao suppliers = new SupplierDao();
    private final ProductDao products = new ProductDao();
    private final HistoryDao history = new HistoryDao();

    public PurchaseService(DatabaseManager database) {
        this.database = database;
    }

    /** A checked line, its total rounded to the agora as sales lines are. */
    public static PurchaseLine line(Product product, BigDecimal quantity, BigDecimal unitPrice) {
        if (quantity == null || quantity.signum() <= 0 || quantity.compareTo(MAX_QUANTITY) > 0
                || quantity.stripTrailingZeros().scale() > 3) {
            throw new BusinessException("الكمية غير صحيحة.");
        }
        Checks.money(unitPrice, true, "سعر الشراء غير صحيح.");
        return new PurchaseLine(0, 0, product.id(), product.name(), quantity, product.unit(), unitPrice,
                quantity.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP));
    }

    /**
     * Saves the purchase, its payments, the added stock and each product's new purchase price, all
     * or nothing. What is not paid is owed to the supplier. Returns the purchase number.
     */
    public long save(Long supplierId, List<PurchaseLine> lines, BigDecimal cash, BigDecimal electronic,
                     Long accountId, String notes) throws SQLException {
        check(supplierId, lines, cash, electronic, accountId);
        BigDecimal total = lines.stream().map(PurchaseLine::lineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal paid = cash.add(electronic);
        if (paid.compareTo(total) > 0) {
            throw new BusinessException("المدفوع أكبر من إجمالي الفاتورة.");
        }
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        return database.inTransaction(c -> {
            long number = purchases.nextNumber(c);
            long id = purchases.insert(c, new PurchaseInvoice(0, number, supplierId, now, total, paid,
                    total.subtract(paid), Checks.optional(notes), List.of(), List.of()));
            for (PurchaseLine line : lines) {
                receive(c, id, line);
            }
            payment(c, id, cash, PaymentMethod.CASH, null, now);
            payment(c, id, electronic, PaymentMethod.ELECTRONIC, accountId, now);
            return number;
        });
    }

    /**
     * Replaces a purchase's contents, all or nothing. cash and electronic are paid to the supplier
     * now. If the new total is below what was already paid, the supplier returns the difference by
     * returnMethod.
     */
    public void edit(long purchaseId, Long supplierId, List<PurchaseLine> lines, BigDecimal cash,
                     BigDecimal electronic, Long accountId, String notes, PaymentMethod returnMethod,
                     Long returnAccount) throws SQLException {
        check(supplierId, lines, cash, electronic, accountId);
        BigDecimal total = lines.stream().map(PurchaseLine::lineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        database.inTransaction(c -> {
            PurchaseInvoice old = standing(c, purchaseId);
            if (supplierId != old.supplierId() && !old.payments().isEmpty()) {
                throw new BusinessException("لا يمكن تغيير المورد بعد الدفع. ألغِ الفاتورة وأدخلها من جديد.");
            }
            BigDecimal back = old.paid().subtract(total).max(BigDecimal.ZERO);
            BigDecimal paid = old.paid().subtract(back).add(cash).add(electronic);
            if (paid.compareTo(total) > 0) {
                throw new BusinessException("المدفوع أكبر من إجمالي الفاتورة.");
            }
            history.insert(c, new History(0, "purchase_invoice", purchaseId, HistoryAction.EDIT, old.toString(),
                    null, now));
            for (PurchaseLine line : old.lines()) {
                products.adjustQuantity(c, line.productId(), line.quantity().negate());
            }
            purchases.deleteLines(c, old.lines());
            for (PurchaseLine line : lines) {
                receive(c, purchaseId, line);
            }
            purchases.update(c, new PurchaseInvoice(purchaseId, old.invoiceNumber(), supplierId, old.dateTime(),
                    total, paid, total.subtract(paid), Checks.optional(notes), List.of(), List.of()));
            giveBack(c, purchaseId, back, returnMethod, returnAccount, now);
            payment(c, purchaseId, cash, PaymentMethod.CASH, null, now);
            payment(c, purchaseId, electronic, PaymentMethod.ELECTRONIC, accountId, now);
            return null;
        });
    }

    /**
     * Cancels a purchase, all or nothing: its stock is taken out again and everything paid for it is
     * recorded as returned by the supplier. The purchase is kept. Purchase prices stay as they are.
     */
    public void cancel(long purchaseId, PaymentMethod returnMethod, Long returnAccount) throws SQLException {
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        database.inTransaction(c -> {
            PurchaseInvoice old = standing(c, purchaseId);
            history.insert(c, new History(0, "purchase_invoice", purchaseId, HistoryAction.CANCEL, old.toString(),
                    null, now));
            for (PurchaseLine line : old.lines()) {
                products.adjustQuantity(c, line.productId(), line.quantity().negate());
            }
            giveBack(c, purchaseId, old.paid(), returnMethod, returnAccount, now);
            purchases.cancel(c, purchaseId, now);
            return null;
        });
    }

    /** Pays part or all of what is still owed on one purchase. */
    public void pay(long purchaseId, BigDecimal amount, PaymentMethod method, Long accountId) throws SQLException {
        Checks.money(amount, false, "مبلغ الدفعة غير صحيح.");
        if (method == PaymentMethod.ELECTRONIC && accountId == null) {
            throw new BusinessException("اختر الحساب الذي خرج منه المبلغ.");
        }
        database.inTransaction(c -> {
            PurchaseInvoice invoice = standing(c, purchaseId);
            if (amount.compareTo(invoice.remaining()) > 0) {
                throw new BusinessException("المبلغ أكبر من الباقي على الفاتورة.");
            }
            purchases.setPaid(c, purchaseId, invoice.paid().add(amount), invoice.remaining().subtract(amount));
            payment(c, purchaseId, amount, method, method == PaymentMethod.ELECTRONIC ? accountId : null,
                    LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
            return null;
        });
    }

    /** All purchases with their lines, newest first. */
    public List<Row> all() throws SQLException {
        try (Connection c = database.getConnection()) {
            List<Row> result = new ArrayList<>();
            for (Supplier supplier : suppliers.search(c, "")) {
                for (PurchaseInvoice header : purchases.findBySupplier(c, supplier.id())) {
                    result.add(new Row(purchases.findById(c, header.id()).orElseThrow(), supplier,
                            purchases.cancelledAt(c, header.id()).isPresent()));
                }
            }
            result.sort(Comparator.comparing((Row row) -> row.invoice().invoiceNumber()).reversed());
            return result;
        }
    }

    private static void check(Long supplierId, List<PurchaseLine> lines, BigDecimal cash, BigDecimal electronic,
                              Long accountId) {
        if (supplierId == null) {
            throw new BusinessException("اختر المورد.");
        }
        if (lines.isEmpty()) {
            throw new BusinessException("أضف منتجاً واحداً على الأقل.");
        }
        Checks.money(cash, true, "المبلغ النقدي غير صحيح.");
        Checks.money(electronic, true, "المبلغ الإلكتروني غير صحيح.");
        if (electronic.signum() > 0 && accountId == null) {
            throw new BusinessException("اختر الحساب الذي خرج منه المبلغ.");
        }
    }

    private PurchaseInvoice standing(Connection c, long purchaseId) throws SQLException {
        PurchaseInvoice invoice = purchases.findById(c, purchaseId)
                .orElseThrow(() -> new BusinessException("الفاتورة غير موجودة."));
        if (purchases.cancelledAt(c, purchaseId).isPresent()) {
            throw new BusinessException("هذه الفاتورة ملغاة.");
        }
        return invoice;
    }

    /** Adds a line and its stock. An older purchase does not overwrite a newer purchase price. */
    private void receive(Connection c, long purchaseId, PurchaseLine line) throws SQLException {
        Product product = products.findById(c, line.productId()).orElseThrow(
                () -> new BusinessException("المنتج \"" + line.productName() + "\" لم يعد موجوداً."));
        purchases.insertLine(c, purchaseId, line);
        if (!purchases.boughtLater(c, purchaseId, product.id())) {
            products.update(c, new Product(product.id(), product.barcode(), product.name(), product.categoryId(),
                    line.unitPrice(), product.salePrice(), product.quantity(), product.unit()));
        }
        products.adjustQuantity(c, product.id(), line.quantity());
    }

    private void giveBack(Connection c, long purchaseId, BigDecimal amount, PaymentMethod method, Long accountId,
                          LocalDateTime when) throws SQLException {
        if (amount.signum() == 0) {
            return;
        }
        if (method == null) {
            throw new BusinessException("حدد كيف أرجع المورد المبلغ.");
        }
        if (method == PaymentMethod.ELECTRONIC && accountId == null) {
            throw new BusinessException("اختر الحساب الذي رجع إليه المبلغ.");
        }
        purchases.insertReturn(c, purchaseId, amount, method,
                method == PaymentMethod.ELECTRONIC ? accountId : null, when);
    }

    private void payment(Connection c, long purchaseId, BigDecimal amount, PaymentMethod method, Long accountId,
                         LocalDateTime when) throws SQLException {
        if (amount.signum() > 0) {
            purchases.insertPayment(c,
                    new PurchasePayment(0, purchaseId, amount, method, accountId, when, null, null));
        }
    }
}
