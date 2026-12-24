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
    public Parent view(){VBox groups=new VBox(18,ScreenUtil.heading(product.name()),new Label("Unit price: "+app.primaryMoney(product.price())));groups.setPadding(new Insets(20));CustomizationStore store=new CustomizationStore(app.db());
        for(String name:options.stream().map(AddOn::groupName).distinct().toList()){
            var meta=store.group(name);if(meta.required())required.add(name);VBox group=ScreenUtil.card(ScreenUtil.heading(name),new Label((meta.single()?"Single Choice":"Multiple Choice")+" · "+(meta.required()?"Required":"Optional")));if(!meta.description().isBlank())group.getChildren().add(new Label(meta.description()));ToggleGroup radioGroup=new ToggleGroup();
            for(AddOn option:options.stream().filter(o->o.groupName().equals(name)).toList()){
                String text=option.name()+"  +"+app.primaryMoney(option.price());
                if(meta.single()){RadioButton radio=new RadioButton(text);radio.setToggleGroup(radioGroup);radio.selectedProperty().addListener((o,a,b)->refresh());choices.put(option,radio::isSelected);group.getChildren().add(radio);}
                else {CheckBox box=new CheckBox(text);box.selectedProperty().addListener((o,a,b)->refresh());choices.put(option,box::isSelected);group.getChildren().add(box);}
            }
            if(meta.single()&&!meta.required()){Button skip=new Button("Clear selection");skip.setOnAction(e->radioGroup.selectToggle(null));group.getChildren().add(skip);}groups.getChildren().add(group);
        }
        Button cancel=new Button("Cancel");cancel.setOnAction(e->app.showSales());add.setOnAction(e->{if(add.isDisabled())return;app.cart().add(new CartItem(product,1,selected()));app.persistCurrentTableOrder();app.showSales();});groups.getChildren().add(new HBox(12,cancel,add));refresh();ScrollPane scroll=new ScrollPane(groups);scroll.setFitToWidth(true);BorderPane content=new BorderPane(scroll);VBox receipt=ScreenUtil.card(ScreenUtil.heading(app.table()==null?"Fast Sale":app.table().name()));receipt.setPrefWidth(330);receipt.getStyleClass().add("sales-cart");for(CartItem line:app.cart())receipt.getChildren().add(new Label(line.quantity()+" × "+line.product().name()));Region space=new Region();VBox.setVgrow(space,Priority.ALWAYS);receipt.getChildren().addAll(space,new Label("Total "+app.primaryMoney(app.total())));content.setLeft(receipt);return ScreenUtil.shell(app,"Customize",content);
    }
    private List<AddOn> selected(){return choices.entrySet().stream().filter(e->e.getValue().getAsBoolean()).map(Map.Entry::getKey).toList();}
    private void refresh(){List<AddOn> selected=selected();add.setDisable(required.stream().anyMatch(g->selected.stream().noneMatch(a->a.groupName().equals(g))));add.setText("Add to cart · "+app.primaryMoney(product.price()+selected.stream().mapToDouble(AddOn::price).sum()));}
}
