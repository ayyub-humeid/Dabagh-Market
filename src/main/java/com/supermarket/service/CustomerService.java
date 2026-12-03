package com.supermarket.service;

import com.supermarket.dao.CustomerDao;
import com.supermarket.dao.DebtDao;
import com.supermarket.dao.DebtPaymentDao;
import com.supermarket.dao.RefundDao;
import com.supermarket.database.DatabaseManager;
import com.supermarket.model.Customer;
import com.supermarket.model.Debt;
import com.supermarket.model.DebtPayment;
import com.supermarket.model.PaymentMethod;
import com.supermarket.model.PaymentStatus;
import com.supermarket.model.RecordStatus;
import com.supermarket.model.Refund;
import com.supermarket.model.RefundSource;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class CustomerService {

    /** A customer and what they owe now. */
    public record Account(Customer customer, BigDecimal balance) {
    }

    private final DatabaseManager database;
    private final CustomerDao customers = new CustomerDao();
    private final DebtDao debts = new DebtDao();
    private final DebtPaymentDao payments = new DebtPaymentDao();
    private final RefundDao refunds = new RefundDao();

    public CustomerService(DatabaseManager database) {
        this.database = database;
    }

    public List<Customer> search(String text) throws SQLException {
        try (Connection c = database.getConnection()) {
            return customers.search(c, text);
        }
    }

    public List<Account> accounts(String text) throws SQLException {
        try (Connection c = database.getConnection()) {
            List<Account> result = new ArrayList<>();
            for (Customer customer : customers.search(c, text)) {
                result.add(new Account(customer, balance(c, customer.id())));
            }
            return result;
        }
    }

    public Customer add(String name, String phone, String notes) throws SQLException {
        return database.inTransaction(c -> {
            Customer customer = valid(c, 0, name, phone, notes);
            long id = customers.insert(c, customer);
            return new Customer(id, customer.name(), customer.phone(), customer.notes());
        });
    }

    public void update(long id, String name, String phone, String notes) throws SQLException {
        database.inTransaction(c -> {
            customers.update(c, valid(c, id, name, phone, notes));
            return null;
        });
    }

    /** A customer with any invoice, debt or payment stays, so no account history is lost. */
    public void delete(long id) throws SQLException {
        try {
            database.inTransaction(c -> {
                customers.delete(c, id);
                return null;
            });
        } catch (SQLException e) {
            if (String.valueOf(e.getMessage()).contains("FOREIGN KEY")) {
                throw new BusinessException("لا يمكن حذف زبون له فواتير أو ديون أو دفعات.");
            }
            throw e;
        }
    }

    /** Debts minus payments, plus money given back on debts. Never stored. */
    BigDecimal balance(Connection c, long customerId) throws SQLException {
        BigDecimal owed = debts.findByCustomer(c, customerId).stream()
                .filter(debt -> debt.status() == RecordStatus.ACTIVE)
                .map(Debt::amount)
                .reduce(new BigDecimal("0.00"), BigDecimal::add);
        BigDecimal paid = payments.findByCustomer(c, customerId).stream()
                .filter(payment -> payment.status() == PaymentStatus.ACTIVE)
                .map(DebtPayment::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal returned = refunds.findByCustomer(c, customerId).stream()
                .filter(refund -> refund.sourceType() == RefundSource.DEBT)
                .map(Refund::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return owed.subtract(paid).add(returned);
    }

    /**
     * Run after a debt was lowered or removed. If the customer has now paid more than all their
     * debts, the difference is returned and recorded as money out; otherwise payments already made
     * simply count against the other debts.
     */
    void giveBackExcess(Connection c, long customerId, long debtId, DebtService.RefundBy by, LocalDateTime now)
            throws SQLException {
        BigDecimal excess = balance(c, customerId).negate();
        if (excess.signum() <= 0) {
            return;
        }
        if (by == null || by.method() == null) {
            throw new BusinessException("يجب تحديد طريقة إرجاع المبلغ للزبون.");
        }
        if (by.method() == PaymentMethod.ELECTRONIC && by.accountId() == null) {
            throw new BusinessException("اختر الحساب الذي خرج منه المبلغ.");
        }
        refunds.insert(c, new Refund(0, RefundSource.DEBT, debtId, customerId, excess, by.method(),
                by.method() == PaymentMethod.ELECTRONIC ? by.accountId() : null, now, null, null));
    }

    private Customer valid(Connection c, long id, String name, String phone, String notes) throws SQLException {
        String customerName = name.strip();
        String customerPhone = phone.isBlank() ? null : phone.strip();
        if (customerName.isEmpty()) {
            throw new BusinessException("اكتب اسم الزبون.");
        }
        // Two identical customers would split one person's debts between two records.
        boolean taken = customers.search(c, customerName).stream()
                .anyMatch(other -> other.id() != id && other.name().equals(customerName)
                        && Objects.equals(other.phone(), customerPhone));
        if (taken) {
            throw new BusinessException("يوجد زبون بنفس الاسم والهاتف.");
        }
        return new Customer(id, customerName, customerPhone, notes.isBlank() ? null : notes.strip());
    }
}
