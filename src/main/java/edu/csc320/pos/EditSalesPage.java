package edu.csc320.pos;

import javafx.collections.*;import javafx.geometry.Insets;import javafx.scene.Parent;import javafx.scene.control.*;import javafx.scene.layout.*;import static edu.csc320.pos.Models.*;

public class EditSalesPage {
    private final AppState app;private final TableView<SaleSummary> table=new TableView<>();private final TextField search=new TextField();private final TextArea detail=new TextArea();
    public EditSalesPage(AppState app){this.app=app;}
    public Parent view(){search.setPromptText("Search receipt number or table");search.textProperty().addListener((o,a,b)->load());
        column("Receipt",s->"#"+s.id(),80);column("Date / time",s->s.time().toString().replace('T',' '),170);column("Cashier",SaleSummary::cashier,150);column("Table",SaleSummary::tableName,110);column("Total",s->String.format("%.2f",s.total()),90);column("Status",SaleSummary::status,110);table.getSelectionModel().selectedItemProperty().addListener((o,a,b)->showDetails(b));
        detail.setEditable(false);detail.setPrefRowCount(7);Button refund=new Button("Refund sale");refund.getStyleClass().add("danger-button");refund.setOnAction(e->refund());Button voidButton=new Button("Void sale");voidButton.setOnAction(e->voidSale());HBox buttons=new HBox(10,refund,voidButton);VBox body=new VBox(14,search,table,ScreenUtil.heading("Transaction details"),detail,buttons);body.setPadding(new Insets(22));VBox.setVgrow(table,Priority.ALWAYS);load();return ScreenUtil.shell(app,"Edit Sales",body);}
    private void column(String title,java.util.function.Function<SaleSummary,String> value,double width){TableColumn<SaleSummary,String> c=new TableColumn<>(title);c.setCellValueFactory(v->new javafx.beans.property.SimpleStringProperty(value.apply(v.getValue())));c.setPrefWidth(width);table.getColumns().add(c);}
    private void load(){table.setItems(FXCollections.observableArrayList(app.db().sales(search.getText()==null?"":search.getText())));}
    private void showDetails(SaleSummary sale){if(sale==null){detail.clear();return;}StringBuilder b=new StringBuilder("Receipt #").append(sale.id()).append(" — ").append(sale.status()).append("\n");for(SaleLine l:app.db().saleLines(sale.id()))b.append(l.quantity()).append(" × ").append(l.product()).append("  ").append(String.format("%.2f",l.total())).append(l.options().isBlank()?"":"  ["+l.options()+"]").append("\n");b.append("Total: ").append(String.format("%.2f",sale.total()));detail.setText(b.toString());}
    private void refund(){SaleSummary s=table.getSelectionModel().getSelectedItem();if(s==null){ScreenUtil.error("Select a transaction first.");return;}if(ScreenUtil.confirm("Refund receipt #"+s.id()+" in full?")){try{app.db().refund(s.id(),"Customer refund");load();ScreenUtil.info("The sale was refunded and remains in transaction history.");}catch(Exception e){ScreenUtil.error(e.getMessage());}}}
    private void voidSale(){SaleSummary s=table.getSelectionModel().getSelectedItem();if(s==null){ScreenUtil.error("Select a transaction first.");return;}if(ScreenUtil.confirm("Void receipt #"+s.id()+"? This keeps the audit record.")){app.db().voidSale(s.id());load();}}
}
