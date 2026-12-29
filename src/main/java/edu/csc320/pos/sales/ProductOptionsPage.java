package edu.csc320.pos.sales;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.ScreenUtil;
import edu.csc320.pos.stock.CustomizationStore;

import javafx.geometry.Insets;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import java.util.*;
import java.util.function.BooleanSupplier;

/** Choosing options (size, extras...) before a product is added to the order. */
public class ProductOptionsPage {
    private final AppState app;
    private final Product product;
    private final List<AddOn> options;
    private final Map<AddOn, BooleanSupplier> choices = new LinkedHashMap<>();
    private final Set<String> required = new HashSet<>();
    private final Button add = ScreenUtil.primary("Add to cart");

    /** Used on its own screen. */
    public ProductOptionsPage(AppState app, Product product, List<AddOn> options) {
        this.app = app;
        this.product = product;
        this.options = options;
        dismiss = () -> app.showSales();
        added = () -> app.showSales();
    }

    private Runnable dismiss, added;

    /** Used inside the sales screen: says what to do on cancel and after adding. */
    public Parent view(Runnable onCancel, Runnable onAdded) {
        dismiss = onCancel;
        added = onAdded;
        return view();
    }

    /** Builds the option cards, group by group. */
    public Parent view() {
        VBox groups = new VBox(24);
        ScrollPane scroll = new ScrollPane(groups);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("history-scroll");
        groups.setPadding(new Insets(20));
        CustomizationStore store = new CustomizationStore(app.db());
        for (String name : options.stream().map(AddOn::groupName).distinct().toList()) {
            var meta = store.group(name);
            if (meta.required()) required.add(name);
            Label badge = new Label(meta.required() ? "Required" : "Optional");
            badge.getStyleClass().add(meta.required() ? "custom-required" : "custom-optional");
            Region gap = new Region();
            HBox.setHgrow(gap, Priority.ALWAYS);
            HBox groupTitle = new HBox(12, ScreenUtil.heading(name), gap, badge);
            groupTitle.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
            VBox group = new VBox(12, groupTitle);
            TilePane tiles = new TilePane(12, 12);
            tiles.setPrefColumns(1);
            tiles.setPrefTileHeight(154);
            tiles.setAlignment(javafx.geometry.Pos.TOP_LEFT);
            group.getChildren().add(tiles);
            if (!meta.description().isBlank())
                group.getChildren().add(new Label(meta.description()));
            ToggleGroup radioGroup = new ToggleGroup();
            List<CustomizationOptionCard> cards = new ArrayList<>();
            for (AddOn option : options.stream().filter(o -> o.groupName().equals(name)).toList()) {
                CustomizationOptionCard tile =
                        new CustomizationOptionCard(
                                option.name(),
                                option.price() == 0
                                        ? ""
                                        : (option.price() > 0 ? "+" : "−")
                                                + app.primaryMoney(Math.abs(option.price())));
                if (meta.single()) tile.setToggleGroup(radioGroup);
                tile.selectedProperty().addListener((o, a, b) -> refresh());
                choices.put(option, tile::isSelected);
                cards.add(tile);
                tiles.getChildren().add(tile);
            }
            tiles.setMinWidth(0);
            tiles.widthProperty()
                    .addListener(
                            (o, a, b) -> {
                                int columns =
                                        Math.max(
                                                1,
                                                Math.min(
                                                        Math.min(5, cards.size()),
                                                        (int) ((b.doubleValue() + 12) / 232)));
                                double width =
                                        Math.floor(
                                                Math.max(
                                                        1,
                                                        (b.doubleValue() - (columns - 1) * 12)
                                                                / columns));
                                tiles.setPrefColumns(columns);
                                tiles.setPrefTileWidth(width);
                                for (var card : cards) {
                                    card.setMinWidth(0);
                                    card.setPrefWidth(width);
                                    card.setMaxWidth(width);
                                }
                            });
            if (meta.single() && !meta.required()) {
                Button skip = new Button("Clear selection");
                skip.setOnAction(e -> radioGroup.selectToggle(null));
                group.getChildren().add(skip);
            }
            groups.getChildren().add(group);
        }
        Button cancel = new Button("Cancel");
        cancel.setOnAction(e -> dismiss.run());
        add.setOnAction(
                e -> {
                    if (add.isDisabled()) return;
                    CartItem item = new CartItem(product, 1, selected());
                    app.cart().add(item);
                    try {
                        app.db().productData().validateStock(app.cart());
                        app.persistCurrentTableOrder();
                        added.run();
                    } catch (Exception ex) {
                        app.cart().remove(item);
                        ScreenUtil.error("Could not add item", ex.getMessage());
                    }
                });
        HBox actions = new HBox(12, cancel, add);
        actions.setPadding(new Insets(16));
        actions.getStyleClass().add("custom-footer");
        for (Button button : List.of(cancel, add)) {
            button.setMinHeight(54);
            button.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(button, Priority.ALWAYS);
        }
        Button close = new Button("×");
        close.setAccessibleText("Close customization");
        close.setOnAction(e -> dismiss.run());
        Region headerGap = new Region();
        HBox.setHgrow(headerGap, Priority.ALWAYS);
        HBox header =
                new HBox(
                        16,
                        new VBox(
                                4,
                                ScreenUtil.heading(product.name()),
                                new Label("Unit price: " + app.primaryMoney(product.price()))),
                        headerGap,
                        close);
        header.setPadding(new Insets(18));
        header.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        BorderPane panel = new BorderPane(scroll);
        panel.setTop(header);
        panel.setBottom(actions);
        panel.getStyleClass().add("custom-panel");
        panel.setMinSize(0, 0);
        refresh();
        return panel;
    }

    /** The options that are ticked. */
    private List<AddOn> selected() {
        return choices.entrySet().stream()
                .filter(e -> e.getValue().getAsBoolean())
                .map(Map.Entry::getKey)
                .toList();
    }

    /** Enables Add only when every required group has a choice, and updates the price. */
    private void refresh() {
        List<AddOn> selected = selected();
        add.setDisable(
                required.stream()
                        .anyMatch(g -> selected.stream().noneMatch(a -> a.groupName().equals(g))));
        add.setText(
                "Add to cart · "
                        + app.primaryMoney(
                                product.price()
                                        + selected.stream().mapToDouble(AddOn::price).sum()));
    }
}
