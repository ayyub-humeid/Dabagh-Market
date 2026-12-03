package com.supermarket.service;

import com.supermarket.dao.AccountDao;
import com.supermarket.dao.CustomerDao;
import com.supermarket.dao.DebtDao;
import com.supermarket.dao.InvoiceDao;
import com.supermarket.dao.InvoicePaymentDao;
import com.supermarket.dao.ProductDao;
import com.supermarket.database.DatabaseManager;
import com.supermarket.model.Account;
import com.supermarket.model.Customer;
import com.supermarket.model.Debt;
import com.supermarket.model.Invoice;
import com.supermarket.model.InvoiceLine;
import com.supermarket.model.InvoicePayment;
import com.supermarket.model.PaymentMethod;
import com.supermarket.model.PaymentStatus;
import com.supermarket.model.RecordStatus;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;

public class SaleService {

    private final DatabaseManager database;
    private final InvoiceDao invoices = new InvoiceDao();
    private final InvoicePaymentDao payments = new InvoicePaymentDao();
    private final ProductDao products = new ProductDao();
    private final AccountDao accounts = new AccountDao();
    private final CustomerDao customers = new CustomerDao();
    private final DebtDao debts = new DebtDao();

    public SaleService(DatabaseManager database) {
        this.database = database;
    }

    public List<Account> accounts() throws SQLException {
        try (Connection c = database.getConnection()) {
            return accounts.findAll(c);
        }
    }

    /** Returns the new account's id. */
    public long addAccount(String name, String owner) throws SQLException {
        String accountName = name.strip();
        String accountOwner = owner.strip();
        if (accountName.isEmpty() || accountOwner.isEmpty()) {
            throw new BusinessException("اكتب اسم الحساب واسم صاحبه.");
        }
        return database.inTransaction(c -> {
            boolean taken = accounts.findAll(c).stream()
                    .anyMatch(a -> a.name().equals(accountName) && a.owner().equals(accountOwner));
            if (taken) {
                throw new BusinessException("هذا الحساب موجود.");
            }
            return accounts.insert(c, new Account(0, accountName, accountOwner, null));
        });
    }

    public List<Customer> searchCustomers(String text) throws SQLException {
        try (Connection c = database.getConnection()) {
            return customers.search(c, text);
        }
    }

    public Customer addCustomer(String name, String phone) throws SQLException {
        String customerName = name.strip();
        String customerPhone = phone.isBlank() ? null : phone.strip();
        if (customerName.isEmpty()) {
            throw new BusinessException("اكتب اسم الزبون.");
        }
        return database.inTransaction(c -> {
            // Two identical customers would split one person's debts between two records.
            boolean taken = customers.search(c, customerName).stream()
                    .anyMatch(other -> other.name().equals(customerName)
                            && Objects.equals(other.phone(), customerPhone));
            if (taken) {
                throw new BusinessException("هذا الزبون موجود. اختره من القائمة.");
            }
            long id = customers.insert(c, new Customer(0, customerName, customerPhone, null));
            return new Customer(id, customerName, customerPhone, null);
        });
    }

    /**
     * Saves a sale: invoice, lines, payments, debt and stock, all or nothing.
     * What is not paid becomes the customer's debt.
     * Returns the invoice number.
     */
    public long save(List<InvoiceLine> lines, BigDecimal cash, BigDecimal electronic, Long accountId,
                     Long customerId) throws SQLException {
        if (lines.isEmpty()) {
            throw new BusinessException("الفاتورة فارغة.");
        }
        BigDecimal total = lines.stream().map(InvoiceLine::lineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal paid = cash.add(electronic);
        BigDecimal remaining = total.subtract(paid);
        if (cash.signum() < 0 || electronic.signum() < 0 || remaining.signum() < 0) {
            throw new BusinessException("المبلغ المدفوع أكبر من إجمالي الفاتورة أو غير صحيح.");
        }
        if (remaining.signum() > 0 && customerId == null) {
            throw new BusinessException("اختر الزبون لتسجيل الباقي ديناً عليه.");
        }
        if (electronic.signum() > 0 && accountId == null) {
            throw new BusinessException("اختر الحساب الذي وصل إليه التحويل.");
        }
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        return database.inTransaction(c -> {
            long number = invoices.nextNumber(c);
            long invoiceId = invoices.insert(c, new Invoice(0, number, now, customerId, total, paid,
                    remaining, RecordStatus.ACTIVE, null, List.of(), List.of()));
            for (InvoiceLine line : lines) {
                if (products.findById(c, line.productId()).isEmpty()) {
                    throw new BusinessException("المنتج \"" + line.productName() + "\" لم يعد موجوداً.");
                }
                invoices.insertLine(c, invoiceId, line);
                products.adjustQuantity(c, line.productId(), line.quantity().negate());
            }
            pay(c, invoiceId, cash, PaymentMethod.CASH, null, now);
            pay(c, invoiceId, electronic, PaymentMethod.ELECTRONIC, accountId, now);
            if (remaining.signum() > 0) {
                debts.insert(c, new Debt(0, customerId, invoiceId, remaining, now, "فاتورة رقم " + number,
                        RecordStatus.ACTIVE));
            }
            return number;
        });
    }

    private void pay(Connection c, long invoiceId, BigDecimal amount, PaymentMethod method, Long accountId,
                     LocalDateTime when) throws SQLException {
        if (amount.signum() > 0) {
            payments.insert(c, new InvoicePayment(0, invoiceId, amount, method, accountId, when,
                    null, null, PaymentStatus.ACTIVE));
        }
    }
}
