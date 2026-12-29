package edu.csc320.pos.stock;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.ScreenUtil;
import edu.csc320.pos.common.SectionNavigation;

import javafx.collections.*;
import javafx.geometry.*;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.image.*;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;

import java.io.File;
import java.nio.file.*;
import java.util.*;

/**
 * Stock > Products: list and search products, and add, edit or delete one with its picture, price,
 * cost, stock and option groups.
 */
public class ProductsPage {
    private final AppState app;
    private final ListView<ProductDetails> productList = new ListView<>();
    private final TextField search = new TextField(),
            name = new TextField(),
            barcode = new TextField(),
            sellingPrice = new TextField(),
            costPrice = new TextField(),
            stockQuantity = new TextField();
    private final TextArea description = new TextArea();
    private final ComboBox<Category> category = new ComboBox<>();
    private final CheckBox trackStock = new CheckBox("Track stock quantity"),
            active = new CheckBox("Product is active");
    private final ImageView imagePreview = new ImageView();
    private final Label imagePlaceholder = new Label("No image selected");
    private final FlowPane optionGroups = new FlowPane(10, 8);
    private final Map<String, CheckBox> groupChecks = new LinkedHashMap<>();
    private ProductDetails selectedProduct;
    private File pendingImage;
    private String imagePath = "";

    /** Keeps the app state. */
    public ProductsPage(AppState app) {
        this.app = app;
    }

    /** Builds the list on the left and the form on the right. */
    public Parent view() {
        category.setItems(
                FXCollections.observableArrayList(app.db().categoryData().categories(true)));
        search.setPromptText("Search products or barcode...");
        search.getStyleClass().add("management-search");
        search.textProperty().addListener((o, a, b) -> loadProducts(null));
        productList.getStyleClass().add("management-list");
        productList.setCellFactory(v -> new ProductCell());
        productList
                .getSelectionModel()
                .selectedItemProperty()
                .addListener(
                        (o, a, p) -> {
                            if (p != null) fillForm(p);
                        });
        Button newProduct = ScreenUtil.primary("＋  New Product");
        newProduct.setOnAction(e -> newProduct());
        Label listTitle = ScreenUtil.heading("Products");
        Region leftGap = new Region();
        HBox.setHgrow(leftGap, Priority.ALWAYS);
        HBox listHeader = new HBox(10, listTitle, leftGap, newProduct);
        listHeader.setAlignment(Pos.CENTER_LEFT);
        VBox left = new VBox(14, listHeader, search, productList);
        left.getStyleClass().add("management-left");
        left.setPrefWidth(410);
        left.setMinWidth(340);
        VBox.setVgrow(productList, Priority.ALWAYS);

        imagePreview.setFitWidth(175);
        imagePreview.setFitHeight(135);
        imagePreview.setPreserveRatio(true);
        imagePreview.setSmooth(true);
        imagePlaceholder.getStyleClass().add("product-image-placeholder");
        StackPane imageFrame = new StackPane(imagePreview, imagePlaceholder);
        imageFrame.getStyleClass().add("product-image-preview");
        imageFrame.setPrefWidth(248);
        Button chooseImage = new Button("Choose Image");
        chooseImage.getStyleClass().add("product-image-choose");
        chooseImage.setOnAction(e -> chooseImage());
        Button removeImage = new Button("Remove Image");
        removeImage.getStyleClass().add("product-image-remove");
        removeImage.setOnAction(
                e -> {
                    pendingImage = null;
                    imagePath = "";
                    showPreview(null);
                });
        for (Button button : new Button[] {chooseImage, removeImage}) {
            button.setMinWidth(120);
            button.setPrefWidth(120);
            button.setMinHeight(40);
            button.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(button, Priority.ALWAYS);
            ScreenUtil.addSubtleHover(button);
        }
        HBox imageButtons = new HBox(8, chooseImage, removeImage);
        imageButtons.setAlignment(Pos.CENTER);
        VBox imageArea = new VBox(8, imageFrame, imageButtons);
        imageArea.setMinWidth(248);
        imageArea.setPrefWidth(248);
        imageArea.setAlignment(Pos.TOP_CENTER);

        description.setPromptText("Product description");
        description.setWrapText(true);
        description.setPrefRowCount(3);
        description.setPrefHeight(72);
        description.setMinHeight(72);
        description.setMaxHeight(72);
        description.getStyleClass().add("product-description");
        name.setPromptText("Product name");
        barcode.setPromptText("Optional barcode");
        sellingPrice.setPromptText("0.00");
        costPrice.setPromptText("0.00");
        stockQuantity.setPromptText("0");
        trackStock.selectedProperty().addListener((o, a, b) -> stockQuantity.setDisable(!b));
        buildOptionGroups();
        GridPane grid = new GridPane();
        grid.setHgap(16);
        grid.setVgap(12);
        ColumnConstraints labelColumn = new ColumnConstraints(140);
        ColumnConstraints fieldColumn = new ColumnConstraints();
        fieldColumn.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().addAll(labelColumn, fieldColumn);
        int row = 0;
        addField(grid, row++, "Product Name *", name);
        addField(grid, row++, "Description", description);
        addField(grid, row++, "Category *", category);
        addField(grid, row++, "Barcode", barcode);
        addField(grid, row++, "Sell Price *", sellingPrice);
        addField(grid, row++, "Buy Price", costPrice);
        addField(grid, row++, "Stock", new VBox(7, trackStock, stockQuantity));
        addField(grid, row++, "Status", active);
        addField(grid, row++, "Option Groups", optionGroups);
        Button cancel = new Button("Cancel");
        cancel.setOnAction(e -> cancel());
        ScreenUtil.addSubtleHover(cancel);
        Button save = ScreenUtil.primary("Save Product");
        save.setOnAction(e -> save());
        Button delete = new Button();
        javafx.scene.shape.SVGPath bin = new javafx.scene.shape.SVGPath();
        bin.setContent("M3 5 H19 M7 5 V2 H15 V5 M5 5 L6 20 H16 L17 5 M9 8 V17 M13 8 V17");
        bin.getStyleClass().add("trash-icon");
        delete.setGraphic(bin);
        delete.getStyleClass().add("product-delete");
        delete.setAccessibleText("Delete product");
        delete.setTooltip(new Tooltip("Delete product"));
        ScreenUtil.addSubtleHover(delete);
        delete.disableProperty()
                .bind(productList.getSelectionModel().selectedItemProperty().isNull());
        delete.setOnAction(
                e -> {
                    ProductDetails target = selectedProduct;
                    if (target == null) return;
                    ScreenUtil.confirmInApp(
                            "Delete product?",
                            "Permanently delete "
                                    + target.name()
                                    + "? Products used in sales or stock history cannot be"
                                    + " deleted.",
                            "Delete Product",
                            () -> {
                                try {
                                    app.db().productData().deleteProduct(target.id());
                                    loadProducts(null);
                                    newProduct();
                                    ScreenUtil.info("Deleted", "Product deleted.");
                                } catch (Exception ex) {
                                    ScreenUtil.error("Could not delete product", ex.getMessage());
                                }
                            });
                });
        Region actionsGap = new Region();
        HBox.setHgrow(actionsGap, Priority.ALWAYS);
        HBox actions = new HBox(10, actionsGap, cancel, save);
        actions.setAlignment(Pos.CENTER_RIGHT);
        Region titleGap = new Region();
        HBox.setHgrow(titleGap, Priority.ALWAYS);
        HBox formTitle = new HBox(10, ScreenUtil.heading("Product Details"), titleGap, delete);
        formTitle.setAlignment(Pos.CENTER_LEFT);
        HBox detailsArea = new HBox(24, grid, imageArea);
        HBox.setHgrow(grid, Priority.ALWAYS);
        detailsArea.setAlignment(Pos.TOP_LEFT);
        VBox form = new VBox(18, formTitle, new Separator(), detailsArea, actions);
        form.getStyleClass().add("management-form");
        form.setMaxWidth(900);
        ScrollPane formScroll = new ScrollPane(form);
        formScroll.setFitToWidth(true);
        formScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        formScroll.getStyleClass().add("management-form-scroll");
        SplitPane split = new SplitPane(left, formScroll);
        split.setDividerPositions(.32);
        split.getStyleClass().add("management-split");
        VBox body = new VBox(10, split);
        body.setPadding(new Insets(16));
        VBox.setVgrow(split, Priority.ALWAYS);
        loadProducts(null);
        newProduct();
        return SectionNavigation.stock(app, "Products", body);
    }

    /** Puts a label and input on one row of the form. */
    private void addField(GridPane grid, int row, String label, javafx.scene.Node field) {
        Label l = new Label(label);
        l.getStyleClass().add("form-label");
        grid.add(l, 0, row);
        grid.add(field, 1, row);
        GridPane.setHgrow(field, Priority.ALWAYS);
        if (field instanceof Region r) r.setMaxWidth(Double.MAX_VALUE);
    }

    /** One tick box per option group. */
    private void buildOptionGroups() {
        for (String group : app.db().addOnData().addOnGroups()) {
            CheckBox check = new CheckBox(group);
            check.getStyleClass().add("option-group-check");
            groupChecks.put(group, check);
            optionGroups.getChildren().add(check);
        }
    }

    /** Fills the list and optionally selects a product. */
    private void loadProducts(Integer selectId) {
        productList.setItems(
                FXCollections.observableArrayList(
                        app.db().productData().productDetailsList(search.getText())));
        if (selectId != null)
            productList.getItems().stream()
                    .filter(p -> p.id() == selectId)
                    .findFirst()
                    .ifPresent(p -> productList.getSelectionModel().select(p));
    }

    /** Empties the form for a new product. */
    private void newProduct() {
        productList.getSelectionModel().clearSelection();
        selectedProduct = null;
        pendingImage = null;
        imagePath = "";
        name.clear();
        description.clear();
        barcode.clear();
        sellingPrice.clear();
        costPrice.clear();
        stockQuantity.setText("0");
        trackStock.setSelected(true);
        active.setSelected(true);
        category.getSelectionModel().clearSelection();
        groupChecks.values().forEach(c -> c.setSelected(false));
        showPreview(null);
        name.requestFocus();
    }

    /** Shows the selected product in the form. */
    private void fillForm(ProductDetails p) {
        selectedProduct = p;
        pendingImage = null;
        imagePath = p.imagePath() == null ? "" : p.imagePath();
        name.setText(p.name());
        description.setText(p.description());
        barcode.setText(p.barcode());
        sellingPrice.setText(String.format("%.2f", p.price()));
        costPrice.setText(String.format("%.2f", p.costPrice()));
        stockQuantity.setText(String.valueOf(p.stock()));
        trackStock.setSelected(p.trackStock());
        active.setSelected(p.active());
        category.getItems().stream()
                .filter(c -> c.id() == p.categoryId())
                .findFirst()
                .ifPresent(category::setValue);
        Set<String> assigned = app.db().addOnData().assignedAddOnGroups(p.id());
        groupChecks.forEach((g, c) -> c.setSelected(assigned.contains(g)));
        showPreview(imageFile(p.imagePath()));
    }

    /** Undoes changes in the form. */
    private void cancel() {
        if (selectedProduct == null) newProduct();
        else fillForm(app.db().productData().productDetails(selectedProduct.id()));
    }

    /** Opens a file window to pick a picture. */
    private void chooseImage() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Choose product image");
        chooser.getExtensionFilters()
                .add(
                        new FileChooser.ExtensionFilter(
                                "Image files", "*.png", "*.jpg", "*.jpeg", "*.gif"));
        File file = chooser.showOpenDialog(name.getScene().getWindow());
        if (file != null) {
            pendingImage = file;
            showPreview(file);
        }
    }

    /** Shows the picture next to the form. */
    private void showPreview(File file) {
        Image image = null;
        try {
            if (file != null && file.isFile())
                image = new Image(file.toURI().toString(), 260, 180, true, true);
        } catch (Exception ignored) {
        }
        imagePreview.setImage(image);
        imagePlaceholder.setVisible(image == null);
    }

    /** The picture file, or null if it is missing. */
    private File imageFile(String path) {
        if (path == null || path.isBlank()) return null;
        File file = new File(path);
        return file.isFile() ? file : null;
    }

    /** Default picture for the category. */
    private String categoryImage(Category c) {
        String value = c == null ? "burger" : c.name().toLowerCase();
        String file =
                value.contains("pizza")
                        ? "pizza"
                        : value.contains("salad")
                                ? "salad"
                                : value.contains("drink")
                                        ? "drink"
                                        : value.contains("dessert") ? "dessert" : "burger";
        return "/images/products/" + file + ".png";
    }

    /** Saves a newly chosen picture when the product is saved. */
    private String persistPendingImage() throws Exception {
        return pendingImage == null ? imagePath : copyProductImage(pendingImage);
    }

    /** Copies the picture into data/product-images. */
    public static String copyProductImage(File source) throws Exception {
        Path folder = Path.of("data", "product-images");
        Files.createDirectories(folder);
        String original = source.getName();
        String extension =
                original.lastIndexOf('.') >= 0
                        ? original.substring(original.lastIndexOf('.')).toLowerCase()
                        : ".png";
        Path target = folder.resolve(UUID.randomUUID() + extension);
        Files.copy(source.toPath(), target);
        return target.toString();
    }

    /** Checks the form and saves the product. */
    private void save() {
        try {
            validateForm();
            int stock =
                    trackStock.isSelected()
                            ? ScreenUtil.whole(stockQuantity.getText(), "Stock quantity")
                            : (selectedProduct == null ? 0 : selectedProduct.stock());
            if (stock < 0 && (selectedProduct == null || stock != selectedProduct.stock()))
                throw new IllegalArgumentException("Stock quantity cannot be negative.");
            String savedImage = persistPendingImage();
            int id = selectedProduct == null ? 0 : selectedProduct.id();
            ProductDetails details =
                    new ProductDetails(
                            id,
                            category.getValue().id(),
                            name.getText().trim(),
                            description.getText(),
                            barcode.getText(),
                            ScreenUtil.number(sellingPrice.getText(), "Sell Price"),
                            costPrice.getText().isBlank()
                                    ? 0
                                    : ScreenUtil.number(costPrice.getText(), "Buy Price"),
                            trackStock.isSelected(),
                            stock,
                            active.isSelected(),
                            savedImage);
            int savedId = app.db().productData().saveProduct(details);
            Set<String> selectedGroups = new LinkedHashSet<>();
            groupChecks.forEach(
                    (g, c) -> {
                        if (c.isSelected()) selectedGroups.add(g);
                    });
            app.db().addOnData().setProductAddOnGroups(savedId, selectedGroups);
            loadProducts(savedId);
            ScreenUtil.info("Saved", "Product saved.");
        } catch (Exception e) {
            ScreenUtil.error("Could not save product", e.getMessage());
        }
    }

    /** Rejects missing name or category and invalid numbers. */
    private void validateForm() {
        if (name.getText().isBlank())
            throw new IllegalArgumentException("Product name is required.");
        if (category.getValue() == null) throw new IllegalArgumentException("Choose a category.");
        if (sellingPrice.getText().isBlank()
                || ScreenUtil.number(sellingPrice.getText(), "Sell Price") < 0)
            throw new IllegalArgumentException("Sell Price must be nonnegative.");
        if (!costPrice.getText().isBlank()
                && ScreenUtil.number(costPrice.getText(), "Buy Price") < 0)
            throw new IllegalArgumentException("Buy Price cannot be negative.");
    }

    /** How one product looks in the list. */
    private class ProductCell extends ListCell<ProductDetails> {
        /** Draws the picture, name and price of a row. */
        @Override
        protected void updateItem(ProductDetails p, boolean empty) {
            super.updateItem(p, empty);
            if (empty || p == null) {
                setGraphic(null);
                return;
            }
            ImageView thumb = new ImageView();
            thumb.setFitWidth(58);
            thumb.setFitHeight(48);
            thumb.setPreserveRatio(true);
            File local = imageFile(p.imagePath());
            Image image = null;
            try {
                if (local != null) image = new Image(local.toURI().toString(), 100, 80, true, true);
            } catch (Exception ignored) {
            }
            if (image == null) {
                Category c =
                        category.getItems().stream()
                                .filter(x -> x.id() == p.categoryId())
                                .findFirst()
                                .orElse(null);
                var url = ProductsPage.class.getResource(categoryImage(c));
                if (url != null) image = new Image(url.toExternalForm(), 100, 80, true, true);
            }
            thumb.setImage(image);
            Label productName = new Label(p.name());
            productName.getStyleClass().add("management-row-title");
            String meta =
                    p.barcode() == null || p.barcode().isBlank()
                            ? money(p.price())
                            : p.barcode() + "  ·  " + money(p.price());
            Label detail = new Label(meta + (p.active() ? "" : "  ·  INACTIVE"));
            detail.getStyleClass().add("management-row-meta");
            VBox text = new VBox(4, productName, detail);
            Region gap = new Region();
            HBox.setHgrow(gap, Priority.ALWAYS);
            HBox row = new HBox(12, thumb, text, gap);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("management-row");
            setGraphic(row);
        }
    }

    /** Formats a price. */
    private String money(double value) {
        return app.primaryMoney(value);
    }
}
