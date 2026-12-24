package edu.csc320.pos;

import javafx.geometry.Insets;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.sql.*;
import java.util.*;
import static edu.csc320.pos.Models.*;

/** Read-only register history grouped by the user who recorded each transaction. */
public class UserWiseDetailsPage {
    private final AppState app;
    private final RegisterStore store;
    private final VBox users=new VBox(8),stats=new VBox(8);
    private final TilePane tickets=new TilePane(12,12);
    private final TextField number=new TextField();
    private final Label error=new Label();
    private final EditSalesPage history;
    private StackPane host;
    private int register,userId;

    public UserWiseDetailsPage(AppState app){this.app=app;store=app.db().registers();history=new EditSalesPage(app);}
    public Parent view(int selected){
        register=selected;number.setText(Integer.toString(selected));number.setPromptText("Register number");number.setPrefWidth(110);
        Button search=ScreenUtil.primary("Search");search.setOnAction(e->search());
        Button back=new Button("Back to Close Cash");back.setOnAction(e->app.show(new CloseCashPage(app).view(register),"Close Cash"));
        HBox lookup=new HBox(8,number,search);
        VBox left=ScreenUtil.card(back,lookup,error,new Label("Users"),users);left.setMinWidth(240);left.setPrefWidth(260);
        tickets.setPrefTileWidth(280);tickets.setPrefTileHeight(252);tickets.setMaxWidth(Double.MAX_VALUE);
        VBox right=ScreenUtil.card(stats,ScreenUtil.heading("Tickets"),tickets);HBox.setHgrow(right,Priority.ALWAYS);
        HBox content=new HBox(16,left,right);content.setPadding(new Insets(18));
        ScrollPane scroll=new ScrollPane(content);scroll.setFitToWidth(true);scroll.getStyleClass().add("register-scroll");
        host=new StackPane(ScreenUtil.shell(app,"User Wise Details",scroll));
        refreshUsers();return host;
    }
    private void search(){try{int value=Integer.parseInt(number.getText().trim());store.session(value);register=value;error.setText("");showUser();}catch(NumberFormatException ex){error.setText("Enter a valid register number.");}catch(IllegalArgumentException ex){error.setText(ex.getMessage());}}
    private void refreshUsers(){users.getChildren().clear();addUser(0,"All Users");try(Statement s=app.db().connection().createStatement();ResultSet r=s.executeQuery("SELECT id,name FROM users ORDER BY name")){while(r.next())addUser(r.getInt(1),r.getString(2));}catch(SQLException ex){error.setText("Could not load users: "+ex.getMessage());}showUser();}
    private void addUser(int id,String name){Button button=new Button(name);button.setUserData(id);button.setMaxWidth(Double.MAX_VALUE);button.setOnAction(e->{userId=id;showUser();});users.getChildren().add(button);}
    private void showUser(){
        for(var node:users.getChildren()){node.getStyleClass().remove("register-user-selected");if(Objects.equals(node.getUserData(),userId))node.getStyleClass().add("register-user-selected");}
        stats.getChildren().clear();tickets.getChildren().clear();RegisterStore.Session session=store.session(register);
        double salesTotal=0,cash=0,card=0,change=0,refunds=0,cashRefunds=0;int salesCount=0;
        Map<Integer,SaleSummary> summaries=new HashMap<>();for(SaleSummary sale:app.db().sales(""))summaries.put(sale.id(),sale);
        String salesSql="SELECT o.id,o.total,COALESCE(o.change_amount,0),o.payment_method,COALESCE(o.payment_amount,o.total) FROM orders o WHERE o.register_id=? AND (?=0 OR o.user_id=?) ORDER BY o.completed_at DESC,o.id DESC";
        try(PreparedStatement p=app.db().connection().prepareStatement(salesSql)){
            p.setInt(1,register);p.setInt(2,userId);p.setInt(3,userId);
            try(ResultSet r=p.executeQuery()){while(r.next()){
                int orderId=r.getInt(1);salesCount++;salesTotal+=r.getDouble(2);
                List<Database.SalePayment> payments=app.db().salePayments(orderId);
                if(payments.isEmpty()){if("CARD".equals(r.getString(4)))card+=r.getDouble(5);else cash+=r.getDouble(5);}else for(var payment:payments){if("CARD".equals(payment.method()))card+=payment.baseAmount().doubleValue();else cash+=payment.baseAmount().doubleValue();}
                change+=r.getDouble(3);
                SaleSummary sale=summaries.get(orderId);if(sale!=null)tickets.getChildren().add(history.registerCard(sale,host));
            }}
            try(PreparedStatement refundQuery=app.db().connection().prepareStatement("SELECT r.amount,r.order_id FROM refunds r WHERE r.register_id=? AND (?=0 OR r.user_id=?)")){
                refundQuery.setInt(1,register);refundQuery.setInt(2,userId);refundQuery.setInt(3,userId);
                try(ResultSet r=refundQuery.executeQuery()){while(r.next()){double amount=r.getDouble(1);refunds+=amount;List<Database.SalePayment> original=app.db().salePayments(r.getInt(2));if(original.isEmpty()){Database.ReceiptTotals totals=app.db().receiptTotals(r.getInt(2));if(!"CARD".equals(totals.method()))cashRefunds+=amount;}else{double paid=original.stream().mapToDouble(x->x.baseAmount().doubleValue()).sum();double cashPaid=original.stream().filter(x->"CASH".equals(x.method())).mapToDouble(x->x.baseAmount().doubleValue()).sum();if(paid>0)cashRefunds+=amount*cashPaid/paid;}}}
            }
        }catch(Exception ex){error.setText("Could not load register details: "+ex.getMessage());}
        String name=userId==0?"All Users":users.getChildren().stream().filter(n->Objects.equals(n.getUserData(),userId)).map(n->((Button)n).getText()).findFirst().orElse("User");
        stats.getChildren().addAll(ScreenUtil.heading(name+" · Register "+register),new Label("Opened: "+session.openedAt().replace('T',' ')),new Label("Sales: "+salesCount),new Label("Total sales: "+app.primaryMoney(salesTotal)),new Label("Cash payments: "+app.primaryMoney(cash-change)),new Label("Card payments: "+app.primaryMoney(card)),new Label("Refunds: "+app.primaryMoney(refunds)),new Label("Net cash contribution: "+app.primaryMoney(cash-change-cashRefunds)));
    }
}
