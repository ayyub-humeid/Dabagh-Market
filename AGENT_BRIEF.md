# Agent Brief: Supermarket Management System

## 1. Your task
Plan this project and divide it into tasks. **Do not write code yet.**

**Goal:** a simple, reliable system that serves the shop and prevents lost or wrong accounts and debts.

**Top priority:** customer debts and collections.

## 2. Working rules
- Keep it simple. This is not an ERP.
- Do not add features or invent business rules.
- If something is unclear, ask **one question at a time**.
- Label your suggestions as proposals until the user approves them.
- Discuss each planning part with the user step by step.

## 3. Scope
Desktop app for one supermarket on one computer.

1. Sales and invoices
2. Products and categories
3. Stock and product movements
4. Purchases and suppliers
5. Customers and their accounts
6. Debts and collections
7. Payments and electronic transfers
8. Expenses
9. Reports
10. Backup and restore
11. Login

## 4. Requirements

### Products and stock
- Fields: name, barcode, category, purchase price, sale price, quantity, unit.
- Each product has its own barcode and one unit.
- Add, edit, search by name or barcode, view quantity and movements, including quantities from sales and purchases.
- No warehouse management.

### Sales
- Create invoice, add products, set quantity and price, calculate line and invoice totals, choose payment, save, update stock.
- Line: item number or code, product name, quantity, unit, unit price, line total.
- Invoice: number, date and time, customer if needed, total, paid, remaining, payment method(s).
- Print invoices and view previous ones.
- Invoices can be **edited, cancelled or deleted**.
- Payment: cash, credit, electronic, or mixed.
- For credit or partial payment, select a customer or add one during the sale. The remainder becomes that customer's debt and appears on their statement.

### Customers and debts
- Fields: name, phone (optional), notes (optional), outstanding balance.
- Debt from a sales invoice.
- Direct debt without an invoice, including old debts, amounts agreed outside a sale, and opening balances.
- Collections linked to an invoice, or applied to the total balance.
- Each payment has: date, amount, method, optional notes.
- Statement: invoice debts, direct debts, payments, date of each movement, balance before and after, current balance.
- **Outstanding balance = total debts - total payments.** The plan must define how edited, cancelled and deleted records affect it.
- Movements must be clear and reviewable. Nothing may be counted twice.

### Suppliers and purchases
- Supplier: name, phone (optional), notes (optional).
- Purchase invoice: supplier, products, quantities, prices, total, paid, remaining.
- Purchases update stock.
- Basic supplier statement and amount owed only.

### Expenses
- Rent, electricity and other expenses.

### Bank and wallet accounts
- The shop keeps bank and wallet accounts in the system.
- No external integration.
- Link electronic transactions to their account and related operation, such as a sale, purchase or debt payment, so money can be tracked.
- Record: wallet or app, amount, date and time, sender or recipient if needed, reference or transfer details if any.

### Reports
- Daily and monthly sales, total sales, cash sales, electronic sales, credit sales.
- Collected debts and total outstanding debts.
- Customer and supplier statements.
- Purchases, product movements, previous invoices.
- Electronic money movements.
- Keep **sales value, collected money and outstanding debts** separate.

### Login and backup
- Owner login and data protection.
- Create and restore backups.

### Hardware
- The barcode reader has been tested. It works as a keyboard, with no camera or special integration.
- A scan finds the product and adds it. Scanning it again increases the quantity.
- After each scan, clear the barcode field and return focus to it.
- Show a clear message for an unknown barcode.
- Sales invoice printing is required. Printer details are decided during implementation.

## 5. Core integrity rules
- Each financial movement must be clear and reviewable.
- Keep the sale-time price on each invoice line.
- Update stock when a sale is approved, not when a barcode is scanned.
- Save the sale and its stock update together: both succeed or both fail.

## 6. Out of scope
Product returns, multiple units per product, shifts or daily cash drawer, detailed supplier credit accounting, and external wallet or bank integration.

## 7. Technology
- Windows desktop, VS Code
- Java 25 (Eclipse Temurin JDK)
- JavaFX 25.0.5 with FXML (Scene Builder optional)
- SQLite through `sqlite-jdbc` 3.54.1.0, using JDBC
- Maven 3.10.2, `javafx-maven-plugin` 0.0.8
- No Spring or Hibernate

**Current state:** project folder is `C:\projects\supermarket-pos`. `mvn dependency:resolve` ended with `BUILD SUCCESS`. No application code or database tables have been created in our discussion. The app has not been run.

## 8. Architecture
`FXML view -> Controller -> Service -> DAO -> SQLite`

- **Controller:** user actions and screen updates; no SQL or business rules.
- **Service:** business rules, calculations, transactions.
- **DAO:** SQL.
- **Model:** data.
- Packages under `com.supermarket`: `controller`, `service`, `dao`, `model`, `database`, `util`. FXML goes in `src/main/resources`.
- All writes in one operation use the same connection and transaction.
- Add Java interfaces only when useful.

## 9. Technical proposals (confirm during planning)
- `BigDecimal` for money in Java; whole numbers in the smallest currency unit in SQLite.
- Enable SQLite foreign key checks.
- Use SQLite's backup function and keep a copy on another drive.
- Package with `jpackage`, including the Java runtime.
- Keep a history of edited, cancelled and deleted records, including old values.

## 10. Open decisions (do not assume answers)
- How do edit, cancel and delete each affect stock, payments and debts?
- What happens to money already paid when an invoice is changed, cancelled or deleted?
- What history must be kept after these actions?
- How are data protection needs met? A login screen alone does not protect the database file.

Raise other gaps only when they block the planning work.

## 11. Deliverables, in order
Start with the actual work cycle, especially **sales, debts and collections**. Confirm it with the user, then produce:

1. System sections
2. Use cases and work scenarios
3. Business rules and financial calculations
4. Database tables and relationships
5. Gradual implementation plan
6. Task breakdown

## 12. Task format
For each task give: ID, title, description, dependencies, priority, and acceptance criteria (how to check it works).

Keep tasks small and ordered by dependency. Give debt accuracy priority, and include tests for balances, mixed payments, double counting, transaction rollback, and invoice edit, cancel and delete.

**First step:** briefly state your understanding of the sales and debt cycle, then ask your first question. Wait for the answer.
