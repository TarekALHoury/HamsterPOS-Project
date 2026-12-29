package edu.csc320.pos;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.database.Database;
import edu.csc320.pos.stock.ProductsPage;

import java.nio.file.*;
import java.util.LinkedHashSet;

/** Isolated persistence verification; run from a temporary working directory. */
public final class ManagementPersistenceCheck {
    public static void main(String[] args) throws Exception {
        Database db = new Database();
        db.initialize();
        db.categoryData().saveCategory(null, "Persistence Category", 6);
        Category category =
                db.categoryData().categories(false).stream()
                        .filter(c -> c.name().equals("Persistence Category"))
                        .findFirst()
                        .orElseThrow();
        db.categoryData().saveCategory(category.id(), "Persistence Category Edited", 7);
        Path uploadSource = Path.of("upload-source.png");
        try (var in =
                ManagementPersistenceCheck.class.getResourceAsStream(
                        "/images/products/burger.png")) {
            Files.copy(in, uploadSource, StandardCopyOption.REPLACE_EXISTING);
        }
        String storedImage = ProductsPage.copyProductImage(uploadSource.toFile());
        ProductDetails created =
                new ProductDetails(
                        0,
                        category.id(),
                        "No Barcode Product",
                        "Persistence test description",
                        "",
                        12.50,
                        4.25,
                        true,
                        9,
                        true,
                        storedImage);
        int productId = db.productData().saveProduct(created);
        db.addOnData()
                .setProductAddOnGroups(
                        productId, new LinkedHashSet<>(db.addOnData().addOnGroups()));
        db.close();

        db = new Database();
        db.initialize();
        Category restoredCategory =
                db.categoryData().categories(false).stream()
                        .filter(c -> c.id() == category.id())
                        .findFirst()
                        .orElseThrow();
        ProductDetails restored = db.productData().productDetails(productId);
        require(
                restoredCategory.name().equals("Persistence Category Edited")
                        && restoredCategory.displayOrder() == 7,
                "Category edit/order did not persist");
        require(
                restored != null
                        && restored.id() == productId
                        && restored.barcode().isBlank()
                        && restored.description().equals("Persistence test description"),
                "Product fields did not persist");
        require(
                Files.isRegularFile(Path.of(restored.imagePath())),
                "Product image did not persist");
        require(
                !db.addOnData().assignedAddOnGroups(productId).isEmpty(),
                "Option group assignment did not persist");
        db.productData()
                .saveProduct(
                        new ProductDetails(
                                productId,
                                restored.categoryId(),
                                "No Barcode Product Edited",
                                restored.description(),
                                restored.barcode(),
                                13.00,
                                restored.costPrice(),
                                restored.trackStock(),
                                restored.stock(),
                                restored.active(),
                                restored.imagePath()));
        db.close();

        db = new Database();
        db.initialize();
        ProductDetails edited = db.productData().productDetails(productId);
        require(
                edited.id() == productId
                        && edited.name().equals("No Barcode Product Edited")
                        && edited.price() == 13.00,
                "Product edit or stable ID failed");
        db.close();
        System.out.println(
                "Category create/edit/order, optional barcode, image, option groups, stable product"
                        + " ID, and restart persistence passed");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
