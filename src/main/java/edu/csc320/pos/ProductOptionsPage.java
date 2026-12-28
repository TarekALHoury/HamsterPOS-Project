package edu.csc320.pos;

import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.geometry.Insets;
import java.util.*;
import java.util.function.BooleanSupplier;
import static edu.csc320.pos.Models.*;

public class ProductOptionsPage {
    private final AppState app;private final Product product;private final List<AddOn> options;
    private final Map<AddOn,BooleanSupplier> choices=new LinkedHashMap<>();
    private final Set<String> required=new HashSet<>();private final Button add=ScreenUtil.primary("Add to cart");
    public ProductOptionsPage(AppState app,Product product,List<AddOn> options){this.app=app;this.product=product;this.options=options;}
    public Parent view(){VBox groups=new VBox(24);VBox rail=new VBox(10);rail.getStyleClass().add("custom-rail");ToggleGroup navigation=new ToggleGroup();ScrollPane scroll=new ScrollPane(groups);scroll.setFitToWidth(true);scroll.getStyleClass().add("history-scroll");groups.setPadding(new Insets(20));CustomizationStore store=new CustomizationStore(app.db());
        for(String name:options.stream().map(AddOn::groupName).distinct().toList()){
            var meta=store.group(name);if(meta.required())required.add(name);Label badge=new Label(meta.required()?"Required":"Optional");badge.getStyleClass().add(meta.required()?"custom-required":"custom-optional");Region gap=new Region();HBox.setHgrow(gap,Priority.ALWAYS);HBox groupTitle=new HBox(12,ScreenUtil.heading(name),gap,badge);groupTitle.setAlignment(javafx.geometry.Pos.CENTER_LEFT);VBox group=new VBox(12,groupTitle);FlowPane tiles=new FlowPane(12,12);group.getChildren().add(tiles);if(!meta.description().isBlank())group.getChildren().add(new Label(meta.description()));ToggleGroup radioGroup=new ToggleGroup();
            for(AddOn option:options.stream().filter(o->o.groupName().equals(name)).toList()){
                CustomizationOptionCard tile=new CustomizationOptionCard(option.name(),option.price()==0?"":(option.price()>0?"+":"−")+app.primaryMoney(Math.abs(option.price())));
                if(meta.single())tile.setToggleGroup(radioGroup);
                tile.selectedProperty().addListener((o,a,b)->refresh());choices.put(option,tile::isSelected);tiles.getChildren().add(tile);
            }
            if(meta.single()&&!meta.required()){Button skip=new Button("Clear selection");skip.setOnAction(e->radioGroup.selectToggle(null));group.getChildren().add(skip);}groups.getChildren().add(group);ToggleButton nav=new ToggleButton(Integer.toString(groups.getChildren().size()));nav.setToggleGroup(navigation);nav.getStyleClass().add("custom-nav");nav.setAccessibleText(name);nav.setOnAction(e->{nav.setSelected(true);double height=groups.getHeight()-scroll.getViewportBounds().getHeight();scroll.setVvalue(height<=0?0:Math.min(1,group.getBoundsInParent().getMinY()/height));});rail.getChildren().add(nav);if(groups.getChildren().size()==1)nav.setSelected(true);
        }
        Button cancel=new Button("Cancel");cancel.setOnAction(e->app.showSales());add.setOnAction(e->{if(add.isDisabled())return;CartItem item=new CartItem(product,1,selected());app.cart().add(item);try{app.db().validateStock(app.cart());app.persistCurrentTableOrder();app.showSales();}catch(Exception ex){app.cart().remove(item);ScreenUtil.error(ex.getMessage());}});HBox actions=new HBox(12,cancel,add);actions.setPadding(new Insets(16));actions.getStyleClass().add("custom-footer");for(Button button:List.of(cancel,add)){button.setMinHeight(54);button.setMaxWidth(Double.MAX_VALUE);HBox.setHgrow(button,Priority.ALWAYS);}
        Button close=new Button("×");close.setAccessibleText("Close customization");close.setOnAction(e->app.showSales());
        Region headerGap=new Region();HBox.setHgrow(headerGap,Priority.ALWAYS);
        HBox header=new HBox(16,new VBox(4,ScreenUtil.heading(product.name()),new Label("Unit price: "+app.primaryMoney(product.price()))),headerGap,close);header.setPadding(new Insets(18));header.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        BorderPane panel=new BorderPane(scroll);panel.setTop(header);panel.setBottom(actions);panel.getStyleClass().add("custom-panel");
        ScrollPane railScroll=new ScrollPane(rail);railScroll.setFitToWidth(true);railScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);railScroll.setPrefWidth(80);railScroll.setMinWidth(80);panel.setLeft(railScroll);
        refresh();BorderPane content=new BorderPane(panel);VBox receipt=ScreenUtil.card(ScreenUtil.heading(app.table()==null?"Fast Sale":app.table().name()));receipt.setPrefWidth(330);receipt.getStyleClass().add("sales-cart");for(CartItem line:app.cart())receipt.getChildren().add(new Label(line.quantity()+" × "+line.product().name()));Region space=new Region();VBox.setVgrow(space,Priority.ALWAYS);receipt.getChildren().addAll(space,new Label("Total "+app.primaryMoney(app.total())));content.setLeft(receipt);return ScreenUtil.shell(app,"Customize",content);
    }
    private List<AddOn> selected(){return choices.entrySet().stream().filter(e->e.getValue().getAsBoolean()).map(Map.Entry::getKey).toList();}
    private void refresh(){List<AddOn> selected=selected();add.setDisable(required.stream().anyMatch(g->selected.stream().noneMatch(a->a.groupName().equals(g))));add.setText("Add to cart · "+app.primaryMoney(product.price()+selected.stream().mapToDouble(AddOn::price).sum()));}
}
