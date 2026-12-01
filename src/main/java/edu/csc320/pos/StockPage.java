package edu.csc320.pos;

import javafx.geometry.*;import javafx.scene.Parent;import javafx.scene.control.*;import javafx.scene.layout.*;

public class StockPage {
    private final AppState app;public StockPage(AppState app){this.app=app;}
    public Parent view(){TilePane tiles=new TilePane(18,18);tiles.setPrefColumns(2);tiles.getChildren().addAll(tile("Categories","Create, rename, or remove unused categories",()->app.show(new CategoriesPage(app).view(),"Categories")),tile("Products","Add, edit, price, and deactivate products",()->app.show(new ProductsPage(app).view(),"Products")),tile("Add-ons & Options","Create option choices and assign them to products",()->app.show(new AddOnsPage(app).view(),"Add-ons")),tile("Inventory","Adjust quantities and review stock movement",()->app.show(new InventoryPage(app).view(),"Inventory")));VBox body=new VBox(18,ScreenUtil.heading("Stock management"),tiles);body.setPadding(new Insets(26));return ScreenUtil.shell(app,"Stock",body);}
    private VBox tile(String title,String description,Runnable action){Label name=ScreenUtil.heading(title);Label text=new Label(description);text.setWrapText(true);Button open=ScreenUtil.primary("Open");open.setOnAction(e->action.run());VBox box=ScreenUtil.card(name,text,open);box.setPrefSize(340,170);return box;}
}
