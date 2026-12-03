package com.supermarket.service;

import com.supermarket.dao.AccountDao;
import com.supermarket.dao.CustomerDao;
import com.supermarket.dao.InvoiceDao;
import com.supermarket.database.DatabaseManager;
import com.supermarket.model.Account;
import com.supermarket.model.Customer;
import com.supermarket.model.Invoice;
import com.supermarket.model.RecordStatus;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Reading saved invoices. */
public class InvoiceService {

    /** An invoice header with its customer, who is null for a walk-in sale. */
    public record Row(Invoice invoice, Customer customer) {
    }

    /** One invoice with its lines and payments, and the accounts those payments name. */
    public record Details(Invoice invoice, Map<Long, Account> accounts) {
    }

    private final DatabaseManager database;
    private final InvoiceDao invoices = new InvoiceDao();
    private final CustomerDao customers = new CustomerDao();
    private final AccountDao accounts = new AccountDao();

    public InvoiceService(DatabaseManager database) {
        this.database = database;
    }

    /** Both days are included. A null day or status does not filter. Newest first. */
    public List<Row> search(LocalDate from, LocalDate to, RecordStatus status) throws SQLException {
        try (Connection c = database.getConnection()) {
            Map<Long, Customer> byId = customers.search(c, "").stream()
                    .collect(Collectors.toMap(Customer::id, customer -> customer));
            return invoices.search(c, from == null ? null : from.atStartOfDay(),
                            to == null ? null : to.plusDays(1).atStartOfDay(), null, status)
                    .stream()
                    .map(invoice -> new Row(invoice,
                            invoice.customerId() == null ? null : byId.get(invoice.customerId())))
                    .toList();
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
