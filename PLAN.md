# Supermarket POS — 2-Day Implementation Plan

## Confirmed Business Rules

### Sales & Invoices

- Invoice: number, date/time, customer (optional), lines, total, paid, remaining, payment method(s).
- Line: product, quantity, unit, unit price (frozen at sale time), line total.
- Payment: cash, electronic, credit (debt), or mixed.
- Electronic payment links to an account (bank/wallet).
- Credit/partial payment requires a customer. Remainder becomes debt.
- Stock updates on save, in one transaction (both succeed or both fail).
- Invoices can be edited, cancelled, or deleted.

### Invoice Edit

- Revert old (stock + debt), apply new.
- If customer overpaid after edit → refund (money out).
- If customer underpaid after edit → new debt.
- Save old invoice snapshot in history.

### Invoice Cancel/Delete

- Return items to stock.
- Remove the debt.
- Refund money actually received → record as money out.
- Keep full history.
- No credit option — refund only.

### Customers & Debts

- Customer: name, phone (optional), notes (optional), outstanding balance.
- Debt sources: invoice remainder, or direct debt (old balances, agreed amounts).
- Collections: linked to invoice, or applied to total balance.
- Payment record: date, amount, method, notes (optional), account if electronic.
- Statement: all debts, all payments, date, balance before/after, current balance.
- Outstanding balance = total debts − total payments.
- Direct debt edit/delete: same logic minus stock. Refund only if total payments exceed total debts.
- Mistaken payment (no money received): correction entry with history, not refund.

### Accounts (Banks & Wallets)

- Admin registers accounts: name + owner (e.g. "Baraa - JawwalPay", "Nidal - Bank of Palestine").
- Every electronic transaction links to an account.
- Account screen: list transactions, filter by date/range/today, show sum.
- Tracks: sales income, purchase payments, debt collections, refunds — all linked.

### Suppliers & Purchases

- Supplier: name, phone (optional), notes (optional).
- Purchase invoice: supplier, products, quantities, prices, total, paid, remaining.
- Purchases update stock.
- Basic supplier statement and amount owed.

### Expenses

- Simple log: amount, date, category, notes.
- No account linking.

### Reports

- Daily/monthly sales: total, cash, electronic, credit.
- Collected debts and outstanding debts.
- Customer and supplier statements.
- Purchases, product movements, previous invoices.
- Electronic transactions by account.
- Sales value, collected money, and outstanding debts always separate.

### Login & Backup

- Single owner account with password.
- Create and restore backups (SQLite backup to another drive).

### Hardware

- Barcode reader works as keyboard input.
- Scan → find product → add to invoice (scan again → increase qty).
- Clear barcode field + return focus after scan.
- Unknown barcode → clear message.
- Thermal receipt printing (80mm).

### Technical

- Currency: Israeli Shekel (ILS). Store as agorot (integer) in SQLite, BigDecimal in Java.
- SQLite foreign keys enabled.
- History table for edited/cancelled/deleted records with old values.

---

## Database Schema

Full definition: `src/main/resources/db/schema.sql`

- Money: `*_agorot` integers. Quantity: `*_milli` integers (thousandths, so 1.250 kg is possible).
- Customer and supplier balances are calculated from movements, never stored.
- General debt payments apply to the total balance, so a debt has no stored remaining amount.
- Mistaken payments are marked `corrected` and kept, with a history record.

Tables: category, product, customer, supplier, account, invoice, invoice_line, invoice_payment, debt, debt_payment, purchase_invoice, purchase_line, purchase_payment, expense, refund, history, user, app_settings.

Database file: `%USERPROFILE%\.supermarket-pos\supermarket.db`

---

## UI Design System

**Colors:** the current values are in `src/main/resources/css/light.css` and `dark.css` (these replace the table below: dark mode is neutral charcoal with a green sidebar, not navy).

**Language:** the whole system is Arabic: all screen text, right-to-left layout, receipts and reports. Font: IBM Plex Sans Arabic, bundled in `src/main/resources/fonts` (OFL licence); this replaces Inter.

### Palette

| Role       | Light Mode | Dark Mode |
| ---------- | ---------- | --------- |
| Background | #FAFAFA    | #1A1A2E   |
| Surface    | #FFFFFF    | #222240   |
| Primary    | #2D6A4F    | #40916C   |
| Accent     | #E07A2F    | #F4A261   |
| Text       | #1A1A1A    | #E8E8E8   |
| Muted text | #6B7280    | #9CA3AF   |
| Border     | #E5E7EB    | #3A3A5C   |
| Danger     | #DC2626    | #EF4444   |
| Success    | #16A34A    | #22C55E   |

Forest green primary — professional, calm, associated with money/commerce. Orange accent for actions and highlights. No blue.

### Typography

- **Font**: Inter (UI), system fallback. One family, weight variation only.
- **Scale**: 13px body, 15px subhead, 20px page title, 11px caption.
- **RTL-ready**: CSS logical properties, text alignment adapts.

### Layout

- Sidebar navigation (collapsible), main content area.
- Tables with inline filters (search, date range, status).
- Forms in modal dialogs or side panels.
- Cards for dashboard/summary stats only.
- Left-aligned content (RTL flips automatically).

### Principles

- Dense but not cluttered — cashier needs info fast.
- High contrast text, large click targets.
- Keyboard-friendly (barcode scanner workflow).
- No decorative elements. Every pixel earns its place.

---

## Task Breakdown — Day 1

### Phase 1: Foundation

| ID  | Task                   | Description                                                                                                                                                     | Depends  | Priority |
| --- | ---------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------- | -------- | -------- |
| T01 | Project structure      | Create packages: model, dao, service, controller, database, util. Create App.java entry point and MainView.fxml shell.                                          | —        | P0       |
| T02 | Database manager       | DatabaseManager class: connect, enable FK, create all tables, indexes. Single connection management.                                                            | T01      | P0       |
| T03 | Base models            | Product, Category, Customer, Supplier, Account, Invoice, InvoiceLine, InvoicePayment, Debt, DebtPayment, Expense, Refund, History. All money fields BigDecimal. | T01      | P0       |
| T04 | Base DAO layer         | CRUD DAOs for all models. Transaction support (pass connection).                                                                                                | T02, T03 | P0       |
| T05 | App shell + navigation | Main window with sidebar nav, content area, light/dark toggle. CSS theme system.                                                                                | T01      | P0       |

### Phase 2: Products & Categories

| ID  | Task                | Description                                                              | Depends  | Priority |
| --- | ------------------- | ------------------------------------------------------------------------ | -------- | -------- |
| T06 | Category management | CRUD screen for categories.                                              | T04, T05 | P1       |
| T07 | Product management  | Add/edit/search products. Search by name or barcode. Table with filters. | T04, T05 | P0       |

### Phase 3: Sales (Core)

| ID  | Task                   | Description                                                                                                              | Depends  | Priority |
| --- | ---------------------- | ------------------------------------------------------------------------------------------------------------------------ | -------- | -------- |
| T08 | Sales invoice — create | New invoice screen: barcode scan input, product search, add lines, set qty/price, calculate totals.                      | T07      | P0       |
| T09 | Sales — payment & save | Payment section: cash/electronic/mixed. Account selector for electronic. Save invoice + update stock in one transaction. | T08      | P0       |
| T10 | Sales — credit payment | If credit/partial: require customer (select or add inline). Create debt for remainder.                                   | T09      | P0       |
| T11 | Sales — invoice list   | View previous invoices. Filter by date, customer, status.                                                                | T09      | P0       |
| T12 | Sales — edit invoice   | Edit existing invoice. Revert old (stock+debt+payments), apply new. Refund if overpaid. History snapshot.                | T10, T11 | P0       |
| T13 | Sales — cancel/delete  | Cancel or delete invoice. Revert stock, remove debt, refund received payments. Record refund as money out. Keep history. | T12      | P0       |

---

## Task Breakdown — Day 2

### Phase 4: Customers & Debts

| ID  | Task                | Description                                                                                      | Depends  | Priority |
| --- | ------------------- | ------------------------------------------------------------------------------------------------ | -------- | -------- |
| T14 | Customer management | CRUD screen. Search/filter. Show balance.                                                        | T04, T05 | P0       |
| T15 | Direct debt         | Add debt without invoice (old balances, agreed amounts). Edit/delete with history.               | T14      | P0       |
| T16 | Debt collection     | Record payment against specific invoice debt or general balance. Method + account if electronic. | T14, T15 | P0       |
| T17 | Customer statement  | Full statement: debts, payments, dates, balance before/after each movement, current balance.     | T16      | P0       |
| T18 | Debt correction     | Mistaken payment: correction entry with history. Not treated as refund.                          | T16      | P1       |

### Phase 5: Accounts, Purchases, Expenses

| ID
| Task | Description | Depends | Priority |
|----|------|-------------|---------|----------|
| T19 | Account management | CRUD for bank/wallet accounts. | T04, T05 | P0 |
| T20 | Account transactions | View all transactions for an account. Filter by date/today/range. Show sum. | T19, T09 | P0 |
| T21 | Supplier management | CRUD for suppliers. | T04, T05 | P1 |
| T22 | Purchase invoices | Create purchase invoice, update stock. Payment with account linking. Basic supplier statement. | T21, T07 | P1 |
| T23 | Expenses | Simple expense log. Add/edit/delete. Filter by date/category. | T04, T05 | P1 |

### Phase 6: Reports, Print, Login, Backup

| ID  | Task                  | Description                                                                                | Depends  | Priority |
| --- | --------------------- | ------------------------------------------------------------------------------------------ | -------- | -------- |
| T24 | Sales dashboard & quick actions | Dashboard with "New Sale" button. Product cards (top 8–12 by frequency or favorites) for fast click-add. Keep barcode input as primary. | T09, T11 | P0 |
| T25 | Reports dashboard     | Daily/monthly sales, cash/electronic/credit breakdown. Outstanding debts. Collected debts. | T13, T17 | P0       |
| T26 | Thermal receipt print | Print invoice to 80mm thermal printer.                                                     | T09      | P1       |
| T27 | Login screen          | Single owner login with hashed password.                                                   | T04, T05 | P1       |
| T28 | Backup & restore      | SQLite backup to specified drive. Restore from backup file.                                | T02      | P1       |

---

## Acceptance Criteria (Key Tests)

| Test                     | What to verify                                                                     |
| ------------------------ | ---------------------------------------------------------------------------------- |
| Mixed payment            | Invoice paid 50% cash + 50% electronic → correct debt, correct account transaction |
| Double counting          | Same payment never appears in two places                                           |
| Edit invoice down        | Total reduced, overpayment refunded, stock reverted, debt updated, history saved   |
| Edit invoice up          | Total increased, new debt created for difference                                   |
| Cancel with payments     | Stock returned, debt removed, refund recorded as money out                         |
| Direct debt + collection | Add direct debt, collect partial, verify balance = debt − payments                 |
| Account filter           | Electronic payment → shows in correct account with date filter                     |
| Transaction rollback     | Kill mid-save → neither invoice nor stock changes persist                          |
| Balance integrity        | Customer balance always equals SUM(debts) − SUM(payments)                          |
| Barcode scan             | Scan → product found → added. Scan again → qty +1. Unknown → clear message         |

---

## Day 1 Summary

Foundation + Products + Full Sales Cycle (create, pay, credit, edit, cancel/delete).

## Day 2 Summary

Customers + Debts + Accounts + Purchases + Expenses + Reports + Print + Login + Backup.
