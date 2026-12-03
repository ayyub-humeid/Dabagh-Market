# Supermarket Management System

A lightweight Windows desktop app for one supermarket on one computer.
**Top priority: customer debts and collections.**

> **Status:** planning. Dependencies resolve successfully. The app has no code yet.

## Features (planned)

- Sales and invoices (cash, electronic, credit, mixed), with printing
- Products, categories and stock movements
- Purchases, suppliers and basic supplier statements
- Customers, invoice debts, direct debts, collections and statements
- Electronic payment tracking by bank or wallet account (no external integration)
- Expenses: rent, electricity and others
- Reports
- Login, backup and restore
- Barcode reader support (works as a keyboard)

**Out of scope:** product returns, multiple units per product, shifts or cash drawer, detailed supplier credit accounting, external bank or wallet integration.

## Key business rules

- Outstanding balance = total debts - total payments (net of refunds). Cancelled and deleted debts are not counted.
- **Cancel or delete a sale invoice:** return items to stock, remove its debt, refund the money actually received for it, record the refund as money out, and keep the history.
- **Edit a sale invoice:** update stock and recalculate the debt. Real payments stay unchanged. Refund only the amount paid above the new total. Keep the old values.
- **Edit or delete a direct debt:** no stock change. Recalculate the balance and keep the history. Refund only if total payments exceed total debts.
- Debt requires a registered customer.
- Invoice lines keep the price at the time of sale.
- Related changes are saved in one transaction: all succeed or all fail.
- Reports keep sales value, collected money and outstanding debts separate.

## Tech stack

| Tool                       | Version  |
| -------------------------- | -------- |
| Java (Eclipse Temurin JDK) | 25       |
| JavaFX with FXML           | 25.0.5   |
| SQLite via `sqlite-jdbc`   | 3.54.1.0 |
| Maven                      | 3.10.2   |
| `javafx-maven-plugin`      | 0.0.8    |

## Setup

1. Install JDK 25 and Maven, and check them with `mvn -version`.
2. In VS Code, install **Extension Pack for Java** (Microsoft).
3. In the project folder, run:

```
mvn dependency:resolve
```

SQLite needs no separate installation. Once the `com.supermarket.App` class exists, run the app with `mvn javafx:run`.

## Architecture

`FXML view -> Controller -> Service -> DAO -> SQLite`

- **Controller:** user actions and screen updates
- **Service:** business rules, calculations and transactions
- **DAO:** SQL
- **Model:** data

Planned structure:

```
supermarket-pos/
├── pom.xml
├── README.md
├── AGENT_BRIEF.md
└── src/main/
    ├── java/com/supermarket/
    │   ├── controller/
    │   ├── service/
    │   ├── dao/
    │   ├── model/
    │   ├── database/
    │   └── util/
    └── resources/        (FXML files)
```

## UI layout (recommended)

A sidebar for navigation and a thin top bar for the page title and logout, using `BorderPane`.

## Documentation

See `AGENT_BRIEF.md` for the full requirements. The business rules above are newer than the brief's open decisions.
