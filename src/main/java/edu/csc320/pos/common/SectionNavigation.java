package edu.csc320.pos.common;

import edu.csc320.pos.stock.AddOnsPage;
import edu.csc320.pos.stock.CategoriesPage;
import edu.csc320.pos.stock.InventoryPage;
import edu.csc320.pos.stock.ProductsPage;

import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.layout.*;
import javafx.scene.shape.SVGPath;

import java.util.List;

/** The tab bar shown at the top of the Stock screens. */
public final class SectionNavigation {
    /** One tab: name, icon and what it opens. */
    public record Section(String name, String icon, Runnable open) {}

    /** Puts the tab bar above a screen. */
    public static Parent wrap(AppState app, String title, Node content, List<Section> sections) {
        HBox bar = new HBox(8);
        bar.getStyleClass().add("section-navigation");
        for (Section section : sections) {
            Button b = new Button(section.name());
            SVGPath icon = new SVGPath();
            icon.setContent(section.icon());
            icon.getStyleClass().add("section-icon");
            b.setGraphic(icon);
            b.getStyleClass().add("section-tab");
            if (section.name().equals(title)) b.getStyleClass().add("section-active");
            b.setOnAction(e -> section.open().run());
            ScreenUtil.addSubtleHover(b);
            bar.getChildren().add(b);
        }
        VBox body = new VBox(bar, content);
        VBox.setVgrow(content, Priority.ALWAYS);
        return ScreenUtil.shell(app, title, body);
    }

    /** The Categories, Products, Inventory and Add-ons tabs. */
    public static Parent stock(AppState app, String title, Node content) {
        return wrap(
                app,
                title,
                content,
                List.of(
                        new Section(
                                "Categories",
                                "M3 3 H9 V9 H3 Z M13 3 H19 V9 H13 Z M3 13 H9 V19 H3 Z M13 13 H19"
                                        + " V19 H13 Z",
                                () -> app.show(new CategoriesPage(app).view(), "Categories")),
                        new Section(
                                "Products",
                                "M3 6 L11 2 L19 6 V16 L11 20 L3 16 Z M3 6 L11 10 L19 6 M11 10 V20",
                                () -> app.show(new ProductsPage(app).view(), "Products")),
                        new Section(
                                "Add-ons & Options",
                                "M2 5 H20 M2 11 H20 M2 17 H20 M6 2 V8 M15 8 V14 M8 14 V20",
                                () -> app.show(new AddOnsPage(app).view(), "Add-ons")),
                        new Section(
                                "Inventory",
                                "M3 8 L11 2 L19 8 V20 H3 Z M7 20 V11 H15 V20",
                                () -> app.show(new InventoryPage(app).view(), "Inventory"))));
    }
}
