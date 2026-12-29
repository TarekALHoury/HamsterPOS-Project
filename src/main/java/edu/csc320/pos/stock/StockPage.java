package edu.csc320.pos.stock;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.ScreenUtil;

import javafx.geometry.*;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.*;

/**
 * Entry to the Stock section (opens Categories) and the Suppliers / Stock Locations popups used by
 * Inventory.
 */
public class StockPage {
    private final AppState app;

    /** Keeps the app state. */
    public StockPage(AppState app) {
        this.app = app;
    }

    /** Stock opens on the Categories screen. */
    public Parent view() {
        return new CategoriesPage(app).view();
    }

    /** The Suppliers and Stock Locations buttons. */
    public HBox managementButtons() {
        Button suppliers = new Button("Suppliers"), locations = new Button("Stock Locations");
        suppliers.setOnAction(e -> manage(false));
        locations.setOnAction(e -> manage(true));
        return new HBox(10, suppliers, locations);
    }

    /** Popup to add or rename suppliers or locations. */
    private void manage(boolean locations) {
        InventoryStore store = new InventoryStore(app.db());
        ListView<InventoryStore.Named> list = new ListView<>();
        list.getItems().setAll(store.names(locations));
        TextField name = new TextField();
        name.setPromptText(locations ? "Location name" : "Supplier name");
        list.getSelectionModel()
                .selectedItemProperty()
                .addListener(
                        (o, a, b) -> {
                            if (b != null) name.setText(b.name());
                        });
        Button add = ScreenUtil.primary("Add"),
                rename = new Button("Rename selected"),
                close = new Button("Close");
        Runnable reload =
                () -> {
                    list.getItems().setAll(store.names(locations));
                    name.clear();
                };
        add.setOnAction(
                e -> {
                    try {
                        store.saveName(locations, null, name.getText());
                        reload.run();
                    } catch (Exception ex) {
                        ScreenUtil.error("Could not save name", ex.getMessage());
                    }
                });
        rename.setOnAction(
                e -> {
                    if (list.getSelectionModel().getSelectedItem() == null) return;
                    try {
                        store.saveName(
                                locations,
                                list.getSelectionModel().getSelectedItem().id(),
                                name.getText());
                        reload.run();
                    } catch (Exception ex) {
                        ScreenUtil.error("Could not save name", ex.getMessage());
                    }
                });
        StackPane host =
                (StackPane)
                        javafx.stage.Window.getWindows().stream()
                                .filter(
                                        w ->
                                                w.isShowing()
                                                        && w.getScene() != null
                                                        && w.getScene().getRoot()
                                                                instanceof StackPane)
                                .findFirst()
                                .orElseThrow()
                                .getScene()
                                .getRoot();
        StackPane overlay = new StackPane();
        overlay.getStyleClass().add("modal-overlay");
        VBox card =
                ScreenUtil.card(
                        ScreenUtil.heading(locations ? "Stock Locations" : "Suppliers"),
                        list,
                        name,
                        new HBox(10, add, rename, close));
        card.setMaxSize(540, 500);
        close.setOnAction(e -> host.getChildren().remove(overlay));
        overlay.getChildren().add(card);
        host.getChildren().add(overlay);
    }

    /** A card with a title, description and open button. */
    private VBox tile(String title, String description, Runnable action) {
        Label name = ScreenUtil.heading(title);
        Label text = new Label(description);
        text.setWrapText(true);
        Button open = ScreenUtil.primary("Open");
        open.setOnAction(e -> action.run());
        VBox box = ScreenUtil.card(name, text, open);
        box.setPrefSize(340, 170);
        return box;
    }
}
