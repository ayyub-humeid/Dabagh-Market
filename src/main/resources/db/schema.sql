-- Money columns (*_agorot) are integers: 1 ILS = 100.
-- Quantity columns (*_milli) are integers in thousandths: 1.250 kg = 1250.
-- Dates are ISO text: yyyy-MM-dd HH:mm:ss.
-- Statements are split on semicolons, so do not use one inside a comment or a value.

CREATE TABLE IF NOT EXISTS category (
    id INTEGER PRIMARY KEY,
    name TEXT NOT NULL UNIQUE
);

CREATE TABLE IF NOT EXISTS product (
    id INTEGER PRIMARY KEY,
    barcode TEXT NOT NULL UNIQUE,
    name TEXT NOT NULL,
    category_id INTEGER REFERENCES category(id),
    purchase_price_agorot INTEGER NOT NULL CHECK (purchase_price_agorot >= 0),
    sale_price_agorot INTEGER NOT NULL CHECK (sale_price_agorot >= 0),
    quantity_milli INTEGER NOT NULL DEFAULT 0,
    unit TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS customer (
    id INTEGER PRIMARY KEY,
    name TEXT NOT NULL,
    phone TEXT,
    notes TEXT
);

CREATE TABLE IF NOT EXISTS supplier (
    id INTEGER PRIMARY KEY,
    name TEXT NOT NULL,
    phone TEXT,
    notes TEXT
);

CREATE TABLE IF NOT EXISTS account (
    id INTEGER PRIMARY KEY,
    name TEXT NOT NULL,
    owner TEXT NOT NULL,
    notes TEXT,
    UNIQUE (name, owner)
);

CREATE TABLE IF NOT EXISTS invoice (
    id INTEGER PRIMARY KEY,
    invoice_number INTEGER NOT NULL UNIQUE,
    date_time TEXT NOT NULL,
    customer_id INTEGER REFERENCES customer(id),
    total_agorot INTEGER NOT NULL CHECK (total_agorot >= 0),
    paid_agorot INTEGER NOT NULL CHECK (paid_agorot >= 0),
    remaining_agorot INTEGER NOT NULL CHECK (remaining_agorot >= 0),
    status TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'cancelled', 'deleted')),
    notes TEXT,
    CHECK (paid_agorot + remaining_agorot = total_agorot),
    CHECK (remaining_agorot = 0 OR customer_id IS NOT NULL)
);

CREATE TABLE IF NOT EXISTS invoice_line (
    id INTEGER PRIMARY KEY,
    invoice_id INTEGER NOT NULL REFERENCES invoice(id),
    product_id INTEGER NOT NULL REFERENCES product(id),
    product_name TEXT NOT NULL,
    quantity_milli INTEGER NOT NULL CHECK (quantity_milli > 0),
    unit TEXT NOT NULL,
    unit_price_agorot INTEGER NOT NULL CHECK (unit_price_agorot >= 0),
    line_total_agorot INTEGER NOT NULL CHECK (line_total_agorot >= 0)
);

CREATE TABLE IF NOT EXISTS invoice_payment (
    id INTEGER PRIMARY KEY,
    invoice_id INTEGER NOT NULL REFERENCES invoice(id),
    amount_agorot INTEGER NOT NULL CHECK (amount_agorot > 0),
    method TEXT NOT NULL CHECK (method IN ('cash', 'electronic')),
    account_id INTEGER REFERENCES account(id),
    date_time TEXT NOT NULL,
    reference TEXT,
    notes TEXT,
    status TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'corrected')),
    CHECK ((method = 'electronic') = (account_id IS NOT NULL))
);

CREATE TABLE IF NOT EXISTS debt (
    id INTEGER PRIMARY KEY,
    customer_id INTEGER NOT NULL REFERENCES customer(id),
    invoice_id INTEGER REFERENCES invoice(id),
    amount_agorot INTEGER NOT NULL CHECK (amount_agorot > 0),
    date_time TEXT NOT NULL,
    description TEXT,
    status TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'cancelled', 'deleted'))
);

CREATE TABLE IF NOT EXISTS debt_payment (
    id INTEGER PRIMARY KEY,
    customer_id INTEGER NOT NULL REFERENCES customer(id),
    debt_id INTEGER REFERENCES debt(id),
    amount_agorot INTEGER NOT NULL CHECK (amount_agorot > 0),
    method TEXT NOT NULL CHECK (method IN ('cash', 'electronic')),
    account_id INTEGER REFERENCES account(id),
    date_time TEXT NOT NULL,
    reference TEXT,
    notes TEXT,
    status TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'corrected')),
    CHECK ((method = 'electronic') = (account_id IS NOT NULL))
);

CREATE TABLE IF NOT EXISTS purchase_invoice (
    id INTEGER PRIMARY KEY,
    invoice_number INTEGER NOT NULL UNIQUE,
    supplier_id INTEGER NOT NULL REFERENCES supplier(id),
    date_time TEXT NOT NULL,
    total_agorot INTEGER NOT NULL CHECK (total_agorot >= 0),
    paid_agorot INTEGER NOT NULL CHECK (paid_agorot >= 0),
    remaining_agorot INTEGER NOT NULL CHECK (remaining_agorot >= 0),
    notes TEXT,
    CHECK (paid_agorot + remaining_agorot = total_agorot)
);

CREATE TABLE IF NOT EXISTS purchase_line (
    id INTEGER PRIMARY KEY,
    purchase_invoice_id INTEGER NOT NULL REFERENCES purchase_invoice(id),
    product_id INTEGER NOT NULL REFERENCES product(id),
    product_name TEXT NOT NULL,
    quantity_milli INTEGER NOT NULL CHECK (quantity_milli > 0),
    unit TEXT NOT NULL,
    unit_price_agorot INTEGER NOT NULL CHECK (unit_price_agorot >= 0),
    line_total_agorot INTEGER NOT NULL CHECK (line_total_agorot >= 0)
);

CREATE TABLE IF NOT EXISTS purchase_payment (
    id INTEGER PRIMARY KEY,
    purchase_invoice_id INTEGER NOT NULL REFERENCES purchase_invoice(id),
    amount_agorot INTEGER NOT NULL CHECK (amount_agorot > 0),
    method TEXT NOT NULL CHECK (method IN ('cash', 'electronic')),
    account_id INTEGER REFERENCES account(id),
    date_time TEXT NOT NULL,
    reference TEXT,
    notes TEXT,
    CHECK ((method = 'electronic') = (account_id IS NOT NULL))
);

CREATE TABLE IF NOT EXISTS purchase_return (
    id INTEGER PRIMARY KEY,
    purchase_invoice_id INTEGER NOT NULL REFERENCES purchase_invoice(id),
    amount_agorot INTEGER NOT NULL CHECK (amount_agorot > 0),
    method TEXT NOT NULL CHECK (method IN ('cash', 'electronic')),
    account_id INTEGER REFERENCES account(id),
    date_time TEXT NOT NULL,
    CHECK ((method = 'electronic') = (account_id IS NOT NULL))
);

CREATE TABLE IF NOT EXISTS purchase_cancel (
    purchase_invoice_id INTEGER PRIMARY KEY REFERENCES purchase_invoice(id),
    date_time TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS expense (
    id INTEGER PRIMARY KEY,
    amount_agorot INTEGER NOT NULL CHECK (amount_agorot > 0),
    category TEXT NOT NULL,
    date_time TEXT NOT NULL,
    notes TEXT
);

-- A pending invoice is stored normally but marked here, so reports can exclude it from sales.
-- Its lines, payments and existence stay; only its "completeness" changes.
CREATE TABLE IF NOT EXISTS invoice_pending (
    invoice_id INTEGER PRIMARY KEY REFERENCES invoice(id),
    marked_at TEXT NOT NULL
);

-- An in-progress tab on the sales screen, kept across restarts. target_invoice_id points at the
-- pending invoice this tab continues, or is null for a brand new basket.
CREATE TABLE IF NOT EXISTS sales_draft (
    id INTEGER PRIMARY KEY,
    customer_id INTEGER REFERENCES customer(id),
    cash_agorot INTEGER NOT NULL DEFAULT 0,
    electronic_agorot INTEGER NOT NULL DEFAULT 0,
    account_id INTEGER REFERENCES account(id),
    payment_method TEXT NOT NULL DEFAULT 'cash' CHECK (payment_method IN ('cash', 'electronic', 'mixed')),
    credit_mode INTEGER NOT NULL DEFAULT 0 CHECK (credit_mode IN (0, 1)),
    target_invoice_id INTEGER REFERENCES invoice(id),
    tab_order INTEGER NOT NULL DEFAULT 0,
    created_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS sales_draft_line (
    id INTEGER PRIMARY KEY,
    draft_id INTEGER NOT NULL REFERENCES sales_draft(id) ON DELETE CASCADE,
    product_id INTEGER NOT NULL REFERENCES product(id),
    product_name TEXT NOT NULL,
    quantity_milli INTEGER NOT NULL CHECK (quantity_milli > 0),
    unit TEXT NOT NULL,
    unit_price_agorot INTEGER NOT NULL CHECK (unit_price_agorot >= 0),
    line_total_agorot INTEGER NOT NULL CHECK (line_total_agorot >= 0)
);

CREATE INDEX IF NOT EXISTS idx_sales_draft_line_draft ON sales_draft_line(draft_id);
CREATE INDEX IF NOT EXISTS idx_sales_draft_target ON sales_draft(target_invoice_id);

CREATE TABLE IF NOT EXISTS monthly_expense (
    id INTEGER PRIMARY KEY,
    category TEXT NOT NULL,
    amount_agorot INTEGER NOT NULL CHECK (amount_agorot > 0),
    day_of_month INTEGER NOT NULL CHECK (day_of_month BETWEEN 1 AND 28),
    active INTEGER NOT NULL DEFAULT 1,
    notes TEXT
);

CREATE TABLE IF NOT EXISTS expense_monthly (
    expense_id INTEGER PRIMARY KEY REFERENCES expense(id),
    template_id INTEGER NOT NULL REFERENCES monthly_expense(id),
    month TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_expense_monthly_template ON expense_monthly(template_id, month);

-- The purchase price of each product at the time of sale, so profit can be calculated later.
-- Old invoices without a row here use the product's current purchase price (approximate).
CREATE TABLE IF NOT EXISTS invoice_cost (
    invoice_id INTEGER NOT NULL REFERENCES invoice(id),
    product_id INTEGER NOT NULL REFERENCES product(id),
    purchase_price_agorot INTEGER NOT NULL CHECK (purchase_price_agorot >= 0),
    PRIMARY KEY (invoice_id, product_id)
);

-- A stock count or correction: what the quantity was, what was found on the shelf, and why.
CREATE TABLE IF NOT EXISTS stock_adjustment (
    id INTEGER PRIMARY KEY,
    product_id INTEGER NOT NULL REFERENCES product(id),
    before_milli INTEGER NOT NULL,
    after_milli INTEGER NOT NULL CHECK (after_milli >= 0),
    reason TEXT NOT NULL,
    date_time TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_stock_adjustment_product ON stock_adjustment(product_id, date_time);

CREATE TABLE IF NOT EXISTS refund (
    id INTEGER PRIMARY KEY,
    source_type TEXT NOT NULL CHECK (source_type IN ('invoice', 'debt')),
    source_id INTEGER NOT NULL,
    customer_id INTEGER REFERENCES customer(id),
    amount_agorot INTEGER NOT NULL CHECK (amount_agorot > 0),
    method TEXT NOT NULL CHECK (method IN ('cash', 'electronic')),
    account_id INTEGER REFERENCES account(id),
    date_time TEXT NOT NULL,
    reference TEXT,
    notes TEXT,
    CHECK ((method = 'electronic') = (account_id IS NOT NULL))
);

CREATE TABLE IF NOT EXISTS history (
    id INTEGER PRIMARY KEY,
    table_name TEXT NOT NULL,
    record_id INTEGER NOT NULL,
    action TEXT NOT NULL CHECK (action IN ('edit', 'cancel', 'delete', 'correct')),
    old_values TEXT NOT NULL,
    new_values TEXT,
    date_time TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS user (
    id INTEGER PRIMARY KEY,
    username TEXT NOT NULL UNIQUE,
    password_hash TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS app_settings (
    key TEXT PRIMARY KEY,
    value TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_product_name ON product(name);
CREATE INDEX IF NOT EXISTS idx_product_category ON product(category_id);
CREATE INDEX IF NOT EXISTS idx_invoice_date ON invoice(date_time);
CREATE INDEX IF NOT EXISTS idx_invoice_customer ON invoice(customer_id);
CREATE INDEX IF NOT EXISTS idx_invoice_status ON invoice(status);
CREATE INDEX IF NOT EXISTS idx_invoice_line_invoice ON invoice_line(invoice_id);
CREATE INDEX IF NOT EXISTS idx_invoice_line_product ON invoice_line(product_id);
CREATE INDEX IF NOT EXISTS idx_invoice_payment_invoice ON invoice_payment(invoice_id);
CREATE INDEX IF NOT EXISTS idx_invoice_payment_account ON invoice_payment(account_id, date_time);
CREATE INDEX IF NOT EXISTS idx_debt_customer ON debt(customer_id);
CREATE INDEX IF NOT EXISTS idx_debt_invoice ON debt(invoice_id);
CREATE INDEX IF NOT EXISTS idx_debt_payment_customer ON debt_payment(customer_id);
CREATE INDEX IF NOT EXISTS idx_debt_payment_date ON debt_payment(date_time);
CREATE INDEX IF NOT EXISTS idx_debt_payment_account ON debt_payment(account_id, date_time);
CREATE INDEX IF NOT EXISTS idx_purchase_supplier ON purchase_invoice(supplier_id);
CREATE INDEX IF NOT EXISTS idx_purchase_date ON purchase_invoice(date_time);
CREATE INDEX IF NOT EXISTS idx_purchase_line_invoice ON purchase_line(purchase_invoice_id);
CREATE INDEX IF NOT EXISTS idx_purchase_line_product ON purchase_line(product_id);
CREATE INDEX IF NOT EXISTS idx_purchase_payment_invoice ON purchase_payment(purchase_invoice_id);
CREATE INDEX IF NOT EXISTS idx_purchase_payment_account ON purchase_payment(account_id, date_time);
CREATE INDEX IF NOT EXISTS idx_refund_account ON refund(account_id, date_time);
CREATE INDEX IF NOT EXISTS idx_refund_customer ON refund(customer_id);
CREATE INDEX IF NOT EXISTS idx_expense_date ON expense(date_time);
CREATE INDEX IF NOT EXISTS idx_expense_category ON expense(category);
CREATE INDEX IF NOT EXISTS idx_invoice_cost_invoice ON invoice_cost(invoice_id);
