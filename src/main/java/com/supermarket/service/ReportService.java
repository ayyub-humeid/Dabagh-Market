package com.supermarket.service;

import com.supermarket.dao.ReportDao;
import com.supermarket.database.DatabaseManager;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

public class ReportService {

    /** Sales value, money that moved, profit, and outstanding debts are kept apart on purpose. */
    public record Report(ReportDao.Sales sales, ReportDao.Split salesPaid, ReportDao.Split invoiceMoney,
                         ReportDao.Split debtCollections, ReportDao.Split refunds, ReportDao.Split supplierMoney,
                         List<CustomerService.Account> debtors,
                         ReportDao.Cogs cogs, ReportDao.Expenses expenses) {
        public java.math.BigDecimal netProfit() {
            return sales.total().subtract(cogs.total()).subtract(expenses.total());
        }
        public boolean profitApproximate() {
            return cogs.approximate();
        }
    }

    private final DatabaseManager database;
    private final CustomerService customers;
    private final ReportDao reports = new ReportDao();

    public ReportService(DatabaseManager database) {
        this.database = database;
        this.customers = new CustomerService(database);
    }

    public List<ReportDao.ProductSales> topSellers(LocalDate fromDay, LocalDate toDay, int limit) throws SQLException {
        java.time.LocalDateTime from = fromDay == null ? null : fromDay.atStartOfDay();
        java.time.LocalDateTime to = toDay == null ? null : toDay.plusDays(1).atStartOfDay();
        try (Connection c = database.getConnection()) {
            return reports.topSellers(c, from, to, limit);
        }
    }

    public List<ReportDao.ProductProfit> mostProfitable(LocalDate fromDay, LocalDate toDay, int limit) throws SQLException {
        java.time.LocalDateTime from = fromDay == null ? null : fromDay.atStartOfDay();
        java.time.LocalDateTime to = toDay == null ? null : toDay.plusDays(1).atStartOfDay();
        try (Connection c = database.getConnection()) {
            return reports.mostProfitable(c, from, to, limit);
        }
    }

    public List<ReportDao.ProductSales> slowMoving(LocalDate fromDay, LocalDate toDay, int limit) throws SQLException {
        java.time.LocalDateTime from = fromDay == null ? null : fromDay.atStartOfDay();
        java.time.LocalDateTime to = toDay == null ? null : toDay.plusDays(1).atStartOfDay();
        try (Connection c = database.getConnection()) {
            return reports.slowMoving(c, from, to, limit);
        }
    }

    public List<ReportDao.Movement> productMovement(long productId, LocalDate fromDay, LocalDate toDay)
            throws SQLException {
        LocalDateTime from = fromDay == null ? null : fromDay.atStartOfDay();
        LocalDateTime to = toDay == null ? null : toDay.plusDays(1).atStartOfDay();
        try (Connection c = database.getConnection()) {
            return reports.productMovement(c, productId, from, to);
        }
    }

    public List<ReportDao.Day> days() throws SQLException {
        try (Connection c = database.getConnection()) {
            return reports.days(c);
        }
    }

    /** App money received that belongs to pending invoices. */
    public java.math.BigDecimal pendingElectronic() throws SQLException {
        try (Connection c = database.getConnection()) {
            return new com.supermarket.dao.InvoicePendingDao().held(c, "electronic");
        }
    }

    /** Cash now in the drawer that belongs to pending invoices. */
    public java.math.BigDecimal pendingCash() throws SQLException {
        try (Connection c = database.getConnection()) {
            return new com.supermarket.dao.InvoicePendingDao().held(c, "cash");
        }
    }

    /** Both days are included; null leaves that side open. Debtors are as of now. */
    public Report report(LocalDate fromDay, LocalDate toDay) throws SQLException {
        LocalDateTime from = fromDay == null ? null : fromDay.atStartOfDay();
        LocalDateTime to = toDay == null ? null : toDay.plusDays(1).atStartOfDay();
        List<CustomerService.Account> debtors = customers.accounts("").stream()
                .filter(a -> a.balance().signum() > 0)
                .sorted(Comparator.comparing(CustomerService.Account::balance).reversed())
                .toList();
        try (Connection c = database.getConnection()) {
            return new Report(reports.sales(c, from, to), reports.salesPaid(c, from, to),
                    reports.invoiceMoney(c, from, to), reports.debtCollections(c, from, to),
                    reports.refunds(c, from, to), reports.supplierMoney(c, from, to), debtors,
                    reports.cogs(c, from, to), reports.expenses(c, from, to));
        }
    }
}
