package com.supermarket.service;

import com.supermarket.model.InvoiceLine;
import com.supermarket.model.Product;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/** The invoice being typed in. Nothing here is saved. Lines are identified by product id. */
public class SaleDraft {

    // A barcode scanned into the wrong box must not become a quantity or a price.
    private static final BigDecimal MAX_QUANTITY = new BigDecimal("100000");
    private static final BigDecimal MAX_PRICE = new BigDecimal("1000000");

    private final List<InvoiceLine> lines = new ArrayList<>();

    /** A product already on the invoice gets one more. Its price stays as first added or edited. */
    public InvoiceLine add(Product product) {
        for (InvoiceLine line : lines) {
            if (line.productId() == product.id()) {
                return setQuantity(product.id(), line.quantity().add(BigDecimal.ONE));
            }
        }
        InvoiceLine line = line(product.id(), product.name(), BigDecimal.ONE, product.unit(), product.salePrice());
        lines.add(line);
        return line;
    }

    public InvoiceLine setQuantity(long productId, BigDecimal quantity) {
        if (quantity.signum() <= 0 || quantity.compareTo(MAX_QUANTITY) > 0) {
            throw new BusinessException("الكمية غير صحيحة.");
        }
        if (quantity.stripTrailingZeros().scale() > 3) {
            throw new BusinessException("الكمية تقبل ثلاث خانات عشرية فقط.");
        }
        int index = indexOf(productId);
        InvoiceLine old = lines.get(index);
        InvoiceLine changed = line(productId, old.productName(), quantity, old.unit(), old.unitPrice());
        lines.set(index, changed);
        return changed;
    }

    public InvoiceLine setPrice(long productId, BigDecimal price) {
        if (price.signum() < 0 || price.compareTo(MAX_PRICE) > 0) {
            throw new BusinessException("السعر غير صحيح.");
        }
        if (price.stripTrailingZeros().scale() > 2) {
            throw new BusinessException("السعر يقبل خانتين عشريتين فقط.");
        }
        int index = indexOf(productId);
        InvoiceLine old = lines.get(index);
        InvoiceLine changed = line(productId, old.productName(), old.quantity(), old.unit(), price);
        lines.set(index, changed);
        return changed;
    }

    /** Starts from a saved invoice, keeping the prices it was sold at. */
    public void load(List<InvoiceLine> saved) {
        lines.clear();
        lines.addAll(saved);
    }

    public void remove(long productId) {
        lines.remove(indexOf(productId));
    }

    public void clear() {
        lines.clear();
    }

    public List<InvoiceLine> lines() {
        return List.copyOf(lines);
    }

    public BigDecimal total() {
        return lines.stream().map(InvoiceLine::lineTotal).reduce(new BigDecimal("0.00"), BigDecimal::add);
    }

    private int indexOf(long productId) {
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).productId() == productId) {
                return i;
            }
        }
        throw new IllegalStateException("No line for product " + productId);
    }

    // Proposed rule: each line total is rounded to the nearest agora.
    private static InvoiceLine line(long productId, String name, BigDecimal quantity, String unit, BigDecimal price) {
        return new InvoiceLine(0, 0, productId, name, quantity, unit, price,
                price.multiply(quantity).setScale(2, RoundingMode.HALF_UP));
    }
}
