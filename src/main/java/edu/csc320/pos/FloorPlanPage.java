package edu.csc320.pos;

import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.shape.SVGPath;
import java.util.*;
import static edu.csc320.pos.FloorLayout.CELL;

/** Floors and tables on a grid: drag tables into place, then save the layout. */
public final class FloorPlanPage {
    private final AppState app;
    private final MaintenanceStore store;
    private final MaintenancePage owner;
    private final Map<Integer,FloorLayout.Spot> moved=new HashMap<>();
    private final FlowPane floorBar=new FlowPane(8,8);
    private final Pane canvas=new Pane();
    private final Button save=ScreenUtil.primary("Save layout"),cancel=new Button("Cancel"),edit=new Button("Edit table"),
        rename=new Button("Rename floor"),remove=new Button("Delete floor"),addOne=new Button("+ Add table"),addMany=new Button("+ Add multiple");
    private List<MaintenanceStore.Table> tables=List.of();
    private Map<Integer,FloorLayout.Spot> spots=Map.of();
    private String floor;
    private MaintenanceStore.Table selected;

    public FloorPlanPage(AppState app,MaintenancePage owner){this.app=app;this.owner=owner;store=new MaintenanceStore(app.db());}

    public boolean dirty(){return !moved.isEmpty();}

    public Parent view(){
        save.setId("layout-save");cancel.setId("layout-cancel");addOne.setId("maintenance-add");
        save.setOnAction(e->{try{moved.forEach((id,spot)->store.setPosition(id,spot.x(),spot.y()));moved.clear();load();}catch(Exception ex){ScreenUtil.error("Could not save layout",ex.getMessage());}});
        cancel.setOnAction(e->{moved.clear();load();});
        edit.setOnAction(e->{if(selected!=null)tableForm(selected);});
        rename.setOnAction(e->floorForm(floor));
        remove.setOnAction(e->{String name=floor;owner.confirmDelete("Delete floor?","Delete "+name+"?",()->store.deleteFloor(name),()->{floor=null;load();});});
        addOne.setOnAction(e->tableForm(null));addMany.setOnAction(e->multipleForm());
        Region gap=new Region();HBox.setHgrow(gap,Priority.ALWAYS);
        HBox tools=new HBox(8,rename,remove,gap,edit,addMany,addOne,cancel,save);tools.setAlignment(Pos.CENTER_LEFT);
        canvas.getStyleClass().add("floor-canvas");canvas.setId("floor-canvas");
        canvas.setOnMousePressed(e->{if(e.getTarget()==canvas&&selected!=null){selected=null;render();}});
        StackPane holder=new StackPane(canvas);holder.setAlignment(Pos.TOP_CENTER);
        ScrollPane scroll=new ScrollPane(holder);scroll.setFitToWidth(true);scroll.getStyleClass().add("history-scroll");
        VBox body=new VBox(10,floorBar,tools,scroll);VBox.setVgrow(scroll,Priority.ALWAYS);
        load();return body;
    }

    private void load(){
        List<String> floors=app.db().floors();
        if(floor==null||!floors.contains(floor))floor=floors.isEmpty()?null:floors.getFirst();
        ToggleGroup group=new ToggleGroup();floorBar.getChildren().clear();
        for(String name:floors){
            ToggleButton tab=new ToggleButton(name);tab.setToggleGroup(group);tab.getStyleClass().add("floor-button");tab.setSelected(name.equals(floor));
            tab.setOnAction(e->{floor=name;selected=null;load();});floorBar.getChildren().add(tab);
        }
        Button addFloor=new Button("+ Add floor");addFloor.setId("floor-add");addFloor.getStyleClass().add("floor-button");addFloor.setOnAction(e->floorForm(null));
        floorBar.getChildren().add(addFloor);
        tables=store.tables().stream().filter(t->t.floor().equals(floor)).toList();
        spots=FloorLayout.arrange(tables,moved);
        // Give new tables a lasting position so they do not shift when others are moved.
        for(var table:tables)if(table.x()==null&&!moved.containsKey(table.id()))store.setPosition(table.id(),spots.get(table.id()).x(),spots.get(table.id()).y());
        tables=store.tables().stream().filter(t->t.floor().equals(floor)).toList();
        selected=selected==null?null:tables.stream().filter(t->t.id()==selected.id()).findFirst().orElse(null);
        render();
    }

    private void render(){
        spots=FloorLayout.arrange(tables,moved);
        int rows=18;for(var table:tables)rows=Math.max(rows,spots.get(table.id()).y()+FloorLayout.height(table.shape())+4);
        double width=FloorLayout.COLUMNS*CELL,height=rows*CELL;canvas.setMinSize(width,height);canvas.setPrefSize(width,height);canvas.setMaxSize(width,height);
        canvas.getChildren().clear();
        VBox chosen=null;
        for(var table:tables){
            VBox card=card(table);canvas.getChildren().add(card);
            if(selected!=null&&selected.id()==table.id()){card.getStyleClass().add("floor-table-selected");chosen=card;}
        }
        if(tables.isEmpty()){Label empty=new Label(floor==null?"Add a floor to start.":"No tables on this floor yet.");empty.getStyleClass().add("history-empty");empty.relocate(CELL,CELL);canvas.getChildren().add(empty);}
        if(chosen!=null)canvas.getChildren().add(trash(selected,chosen));
        edit.setDisable(selected==null);save.setDisable(!dirty());cancel.setDisable(!dirty());
        rename.setDisable(floor==null);remove.setDisable(floor==null);addOne.setDisable(floor==null);addMany.setDisable(floor==null);
    }

    private VBox card(MaintenanceStore.Table table){
        Label name=new Label(table.name()),seats=new Label(table.seats()+" seats");name.getStyleClass().add("table-name");seats.getStyleClass().add("dashboard-muted");
        VBox card=new VBox(4,name,seats);card.setAlignment(Pos.CENTER);card.getStyleClass().add("floor-table");card.setUserData(table);card.setId("floor-table-"+table.id());
        if("ROUND".equals(table.shape()))card.getStyleClass().add("table-round");
        double w=FloorLayout.width(table.shape())*CELL,h=FloorLayout.height(table.shape())*CELL;
        card.setMinSize(w,h);card.setPrefSize(w,h);card.setMaxSize(w,h);card.resize(w,h);
        var spot=spots.get(table.id());card.relocate(spot.x()*CELL,spot.y()*CELL);
        double[] grab=new double[2];boolean[] dragging={false};
        card.setOnMousePressed(e->{
            grab[0]=e.getSceneX()-card.getLayoutX();grab[1]=e.getSceneY()-card.getLayoutY();dragging[0]=false;
            selected=table;canvas.getChildren().removeIf(n->n.getStyleClass().contains("floor-trash"));
            canvas.getChildren().forEach(n->n.getStyleClass().remove("floor-table-selected"));card.getStyleClass().add("floor-table-selected");card.toFront();edit.setDisable(false);
            e.consume();
        });
        card.setOnMouseDragged(e->{
            dragging[0]=true;
            card.setLayoutX(Math.max(0,Math.min(canvas.getWidth()-w,e.getSceneX()-grab[0])));
            card.setLayoutY(Math.max(0,Math.min(canvas.getHeight()-h,e.getSceneY()-grab[1])));
            e.consume();
        });
        card.setOnMouseReleased(e->{
            if(dragging[0])move(table,(int)Math.round(card.getLayoutX()/CELL),(int)Math.round(card.getLayoutY()/CELL));
            render();
            if(e.getClickCount()==2&&!dragging[0])tableForm(table);
            e.consume();
        });
        return card;
    }

    /** Snaps a table to a grid cell; a drop on top of another table is refused. */
    void move(MaintenanceStore.Table table,int x,int y){
        var target=new FloorLayout.Spot(Math.max(0,Math.min(FloorLayout.COLUMNS-FloorLayout.width(table.shape()),x)),Math.max(0,y));
        for(var other:tables)if(other.id()!=table.id()&&FloorLayout.overlaps(target,table.shape(),spots.get(other.id()),other.shape(),0))return;
        if(table.x()!=null&&target.x()==table.x()&&target.y()==table.y())moved.remove(table.id());else moved.put(table.id(),target);
    }

    private Button trash(MaintenanceStore.Table table,VBox card){
        SVGPath bin=new SVGPath();bin.setContent("M3 5 H19 M7 5 V2 H15 V5 M5 5 L6 20 H16 L17 5 M9 8 V17 M13 8 V17");bin.getStyleClass().add("floor-trash-icon");
        Button button=new Button(null,bin);button.getStyleClass().add("floor-trash");button.setAccessibleText("Delete "+table.name());
        button.relocate(Math.min(card.getLayoutX()+card.getPrefWidth()-20,FloorLayout.COLUMNS*CELL-34),Math.max(0,card.getLayoutY()-12));
        button.setOnAction(e->owner.confirmDelete("Delete table?","Delete "+table.name()+" from "+table.floor()+"?",()->store.deleteTable(table.id()),()->{moved.remove(table.id());selected=null;load();}));
        return button;
    }

    private void floorForm(String existing){
        TextField name=new TextField(existing==null?"":existing);
        owner.form(existing==null?"Add floor":"Rename floor",()->{
            if(existing==null)store.addFloor(name.getText());else store.renameFloor(existing,name.getText());
            floor=name.getText().trim();selected=null;load();
        },new Label("Floor name"),name);
    }
    private ComboBox<String> shapes(String value){
        ComboBox<String> shape=new ComboBox<>();shape.getItems().setAll("Square","Rectangle","Round");
        shape.setValue(shape.getItems().get(Math.max(0,FloorLayout.SHAPES.indexOf(value))));return shape;
    }
    private int nextNumber(){
        return store.tables().stream().map(t->t.name().replaceAll("\\D","")).filter(d->!d.isEmpty()&&d.length()<7).mapToInt(Integer::parseInt).max().orElse(0)+1;
    }
    private void tableForm(MaintenanceStore.Table table){
        TextField name=new TextField(table==null?"Table "+nextNumber():table.name()),seats=new TextField(table==null?"4":String.valueOf(table.seats()));
        ComboBox<String> shape=shapes(table==null?"SQUARE":table.shape()),where=new ComboBox<>();where.getItems().setAll(app.db().floors());where.setValue(table==null?floor:table.floor());
        owner.form(table==null?"Add table":"Edit table",()->{
            String chosen=shape.getValue().toUpperCase(Locale.ROOT);
            store.saveTable(table==null?0:table.id(),where.getValue(),name.getText(),ScreenUtil.whole(seats.getText(),"Seats"),chosen);
            if(table!=null&&!table.floor().equals(where.getValue()))moved.remove(table.id());
            // A bigger shape may no longer fit where it was, so find it a new space.
            else if(table!=null&&!table.shape().equals(chosen)){
                var spot=spots.get(table.id());
                if(tables.stream().anyMatch(o->o.id()!=table.id()&&FloorLayout.overlaps(spot,chosen,spots.get(o.id()),o.shape(),0))
                        ||spot.x()+FloorLayout.width(chosen)>FloorLayout.COLUMNS){moved.remove(table.id());store.setPosition(table.id(),null,null);}
            }
            load();
        },new Label("Table name"),name,new Label("Seats"),seats,new Label("Shape"),shape,new Label("Floor"),where);
    }
    private void multipleForm(){
        TextField count=new TextField("4"),seats=new TextField("4");ComboBox<String> shape=shapes("SQUARE");
        owner.form("Add multiple tables",()->{
            store.addTables(floor,ScreenUtil.whole(count.getText(),"Number of tables"),ScreenUtil.whole(seats.getText(),"Seats"),shape.getValue().toUpperCase(Locale.ROOT),nextNumber());
            load();
        },new Label("Number of tables"),count,new Label("Seats at each"),seats,new Label("Shape"),shape);
    }
}
