package edu.csc320.pos;

import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import static edu.csc320.pos.Models.*;

/** Small in-app customer picker used by the receipt panel. */
public final class CustomerDialog {
    private CustomerDialog() {}
    public static void show(AppState app,Runnable changed){
        StackPane host=currentHost();if(host==null)return;StackPane overlay=new StackPane();overlay.getStyleClass().add("modal-overlay");
        VBox card=new VBox(12);card.getStyleClass().addAll("discount-dialog","customer-dialog");card.setMaxSize(620,610);card.setPadding(new Insets(26));
        Label title=ScreenUtil.heading("Assign Customer");TextField search=new TextField();search.setPromptText("Search name or phone...");ListView<Customer> list=new ListView<>();
        Runnable load=()->list.setItems(FXCollections.observableArrayList(app.db().customers(search.getText())));search.textProperty().addListener((o,a,b)->load.run());load.run();if(app.customer()!=null)list.getSelectionModel().select(app.customer());
        TextField name=new TextField(),phone=new TextField();name.setPromptText("Customer name (required)");phone.setPromptText("Phone number (optional)");Button create=new Button("Create customer");create.setOnAction(e->{try{Customer customer=app.db().addCustomer(name.getText(),phone.getText());load.run();list.getSelectionModel().select(customer);name.clear();phone.clear();}catch(Exception ex){ScreenUtil.error("Could not create customer",ex.getMessage());}});
        Button remove=new Button("Remove"),cancel=new Button("Cancel"),assign=ScreenUtil.primary("Assign");remove.setOnAction(e->{app.setCustomer(null);persist(app);host.getChildren().remove(overlay);changed.run();});cancel.setOnAction(e->host.getChildren().remove(overlay));assign.setOnAction(e->{Customer customer=list.getSelectionModel().getSelectedItem();if(customer==null){ScreenUtil.error("No customer selected","Select a customer first.");return;}app.setCustomer(customer);persist(app);host.getChildren().remove(overlay);changed.run();});
        HBox createRow=new HBox(8,name,phone,create);HBox.setHgrow(name,Priority.ALWAYS);HBox.setHgrow(phone,Priority.ALWAYS);HBox actions=new HBox(10,remove,cancel,assign);actions.getChildren().forEach(n->{HBox.setHgrow(n,Priority.ALWAYS);((Button)n).setMaxWidth(Double.MAX_VALUE);});
        card.getChildren().addAll(title,search,list,new Label("New customer"),createRow,actions);VBox.setVgrow(list,Priority.ALWAYS);overlay.getChildren().add(card);host.getChildren().add(overlay);
    }
    private static void persist(AppState app){if(!app.cart().isEmpty())app.persistCurrentTableOrder();}
    private static StackPane currentHost(){for(javafx.stage.Window w:javafx.stage.Window.getWindows())if(w.isShowing()&&w.getScene()!=null&&w.getScene().getRoot() instanceof StackPane s)return s;return null;}
}
