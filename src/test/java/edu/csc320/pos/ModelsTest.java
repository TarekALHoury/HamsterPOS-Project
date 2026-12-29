package edu.csc320.pos;

import static edu.csc320.pos.common.Models.*;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import java.util.List;

class ModelsTest {
    @Test
    void cartCalculatesOptionsAndQuantity() {
        Product p = new Product(1, 1, "Burger", 8, 10, 2, true);
        CartItem item = new CartItem(p, 2, List.of(new AddOn(1, "Extras", "Cheese", 1.5, false)));
        assertEquals(9.5, item.unitPrice(), 0.001);
        assertEquals(19, item.total(), 0.001);
    }

    @Test
    void quantityCannotDropBelowOne() {
        Product p = new Product(1, 1, "Tea", 2, 10, 2, true);
        CartItem item = new CartItem(p, 1, List.of());
        item.setQuantity(-3);
        assertEquals(1, item.quantity());
    }

    @Test
    void percentageAndFixedDiscountsNeverMakeItemNegative() {
        Product p = new Product(1, 1, "Burger", 10, 10, 2, true);
        CartItem item = new CartItem(p, 2, List.of());
        item.applyPercentageDiscount(25);
        assertEquals(5, item.discount(), 0.001);
        assertEquals(15, item.total(), 0.001);
        item.applyFixedDiscount(99);
        assertEquals(20, item.discount(), 0.001);
        assertEquals(0, item.total(), 0.001);
        assertThrows(IllegalArgumentException.class, () -> item.applyPercentageDiscount(101));
        assertThrows(IllegalArgumentException.class, () -> item.applyFixedDiscount(-1));
    }
}
