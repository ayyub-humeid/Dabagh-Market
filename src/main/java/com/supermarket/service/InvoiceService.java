package com.supermarket.service;

import com.supermarket.dao.AccountDao;
import com.supermarket.dao.CustomerDao;
import com.supermarket.dao.InvoiceDao;
import com.supermarket.dao.InvoicePaymentDao;
import com.supermarket.dao.InvoicePendingDao;
import com.supermarket.dao.RefundDao;
import com.supermarket.database.DatabaseManager;
import com.supermarket.model.PaymentStatus;
import com.supermarket.model.Refund;
import com.supermarket.model.RefundSource;
import com.supermarket.model.Account;
import com.supermarket.model.Customer;
import com.supermarket.model.Invoice;
import com.supermarket.model.InvoicePayment;
import com.supermarket.model.RecordStatus;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Reading saved invoices. */
public class InvoiceService {

    /** An invoice header, its customer (null for a walk-in), what it sent to the filtered account,
     *  and whether it is pending (not counted as a sale). */
    public record Row(Invoice invoice, Customer customer, BigDecimal toAccount, boolean pending) {
    }

    /** One invoice with its lines and payments, and the accounts those payments name. */
    public record Details(Invoice invoice, Map<Long, Account> accounts) {
    }

    private final DatabaseManager database;
    private final InvoiceDao invoices = new InvoiceDao();
    private final CustomerDao customers = new CustomerDao();
    private final AccountDao accounts = new AccountDao();
    private final InvoicePaymentDao payments = new InvoicePaymentDao();
    private final InvoicePendingDao pending = new InvoicePendingDao();
    private final RefundDao refunds = new RefundDao();

    public InvoiceService(DatabaseManager database) {
        this.database = database;
    }

    public List<Account> accounts() throws SQLException {
        try (Connection c = database.getConnection()) {
            return accounts.findAll(c);
        }
    }

    /** Both days are included. A null day, status or account does not filter. Newest first. */
    public List<Row> search(LocalDate from, LocalDate to, RecordStatus status, Long accountId) throws SQLException {
        try (Connection c = database.getConnection()) {
            Map<Long, Customer> byId = customers.search(c, "").stream()
                    .collect(Collectors.toMap(Customer::id, customer -> customer));
            Map<Long, BigDecimal> received = accountId == null ? Map.of()
                    : payments.findByAccount(c, accountId).stream().collect(Collectors.toMap(
                            InvoicePayment::invoiceId, InvoicePayment::amount, BigDecimal::add));
            java.util.Set<Long> pendingIds = new java.util.HashSet<>(pending.allPending(c));
            return invoices.search(c, from == null ? null : from.atStartOfDay(),
                            to == null ? null : to.plusDays(1).atStartOfDay(), null, status)
                    .stream()
                    .filter(invoice -> accountId == null || received.containsKey(invoice.id()))
                    .map(invoice -> new Row(pendingIds.contains(invoice.id()) ? withDeposit(c, invoice) : invoice,
                            invoice.customerId() == null ? null : byId.get(invoice.customerId()),
                            received.getOrDefault(invoice.id(), BigDecimal.ZERO),
                            pendingIds.contains(invoice.id())))
                    .toList();
        }
    }

    /** A pending header is stored as fully paid, so show what was really received instead. */
    private Invoice withDeposit(Connection c, Invoice i) {
        try {
            BigDecimal received = payments.findByInvoice(c, i.id()).stream()
                    .filter(p -> p.status() == PaymentStatus.ACTIVE)
                    .map(InvoicePayment::amount)
                    .reduce(new BigDecimal("0.00"), BigDecimal::add);
            BigDecimal returned = refunds.findBySource(c, RefundSource.INVOICE, i.id()).stream()
                    .map(Refund::amount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal held = received.subtract(returned);
            return new Invoice(i.id(), i.invoiceNumber(), i.dateTime(), i.customerId(), i.total(), held,
                    i.total().subtract(held), i.status(), i.notes(), i.lines(), i.payments());
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    public Details details(long invoiceId) throws SQLException {
        try (Connection c = database.getConnection()) {
            Invoice invoice = invoices.findById(c, invoiceId)
                    .orElseThrow(() -> new BusinessException("الفاتورة غير موجودة."));
            Map<Long, Account> byId = accounts.findAll(c).stream()
                    .collect(Collectors.toMap(Account::id, account -> account));
            return new Details(invoice, byId);
        }
    }
}
