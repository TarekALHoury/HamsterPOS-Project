package edu.csc320.pos;

import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.geometry.*;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.function.Function;
import static edu.csc320.pos.TransactionsStore.*;

public final class TransactionsPage {
    private final AppState app;
    private final TransactionsStore store;
    private final TableView<Row> table=new TableView<>();
    private final FlowPane cards=new FlowPane(12,12);
    private final Label notice=new Label(),dates=new Label();
    private final TextField search=new TextField();
    private final ComboBox<Choice> customers=new ComboBox<>(),staff=new ComboBox<>();
    private final ComboBox<String> status=choices("All statuses","COMPLETED","OPEN","VOIDED","REFUNDED");
    private final ComboBox<String> payment=choices("All payments","CASH","CARD","MIXED");
    private final ComboBox<String> service=choices("All services","Table","Fast Sales");
    private ReportDateFilter.Period period=ReportDateFilter.preset("Today",LocalDate.now());
    public TransactionsPage(AppState app){this.app=app;store=new TransactionsStore(app.db().connection());}
    public Parent view(){
        Label description=muted("All orders, including walk-ins. Figures include completed orders only. Net and gross are after discounts. Tax is not recorded by this POS; net, gross and total charged are equal.");
        search.setPromptText("Name, phone or ticket #");search.setPrefWidth(250);
        ReportDateFilter date=new ReportDateFilter("Today",period,f->{period=f.period();refresh();});
        customers.getItems().addAll(new Choice(-1,"All customers"),new Choice(0,"Walk-in"));
        staff.getItems().add(new Choice(-1,"All staff"));
        try{customers.getItems().addAll(store.customers());staff.getItems().addAll(store.staff());}
        catch(Exception ex){ScreenUtil.error("Could not load report filters: "+ex.getMessage());}
        customers.getSelectionModel().selectFirst();staff.getSelectionModel().selectFirst();
        MenuButton more=new MenuButton("More filters");
        VBox options=new VBox(10,new Label("Status"),status,new Label("Payment method"),payment,new Label("Service type"),service,new Label("Staff"),staff);
        options.setPadding(new Insets(12));CustomMenuItem item=new CustomMenuItem(options,false);more.getItems().add(item);
        buildTable();
        MenuButton columns=new MenuButton("Columns");
        for(var column:table.getColumns()){
            if(column.getText().isEmpty())continue;
            CheckMenuItem choice=new CheckMenuItem(column.getText());choice.setSelected(true);
            column.visibleProperty().bind(choice.selectedProperty());columns.getItems().add(choice);
        }
        FlowPane filters=new FlowPane(10,10,search,date,customers,more,columns);
        dates.getStyleClass().add("dashboard-muted");notice.getStyleClass().add("dashboard-muted");
        VBox body=new VBox(16,ScreenUtil.heading("Transactions"),description,filters,dates,notice,cards,table);
        body.setPadding(new Insets(18));body.setMinWidth(0);
        table.setMinWidth(0);table.setMinHeight(340);table.setPrefHeight(550);
        cards.prefWrapLengthProperty().bind(body.widthProperty().subtract(36));
        ScrollPane scroll=new ScrollPane(body);scroll.setFitToWidth(true);scroll.getStyleClass().add("history-scroll");
        search.textProperty().addListener((o,a,b)->refresh());
        for(ComboBox<?> box:new ComboBox<?>[]{customers,staff,status,payment,service})box.setOnAction(e->refresh());
        refresh();return scroll;
    }
    private static ComboBox<String> choices(String... values){
        ComboBox<String> box=new ComboBox<>(FXCollections.observableArrayList(values));box.getSelectionModel().selectFirst();return box;
    }
    private String selected(ComboBox<String> box){return box.getSelectionModel().getSelectedIndex()==0?null:box.getValue();}
    private Integer selectedPerson(ComboBox<Choice> box){return box.getValue()==null||box.getValue().id()==-1?null:box.getValue().id();}
    private void refresh(){
        dates.setText(period.label());
        try{
            var rows=store.rows(new Filter(period,search.getText().trim(),selectedPerson(customers),selected(status),selected(payment),selected(service),selectedPerson(staff)));
            table.setItems(FXCollections.observableArrayList(rows));table.sort();
            Summary summary=TransactionsStore.summarize(rows);
            notice.setText(summary.active()>0?summary.active()+" active orders listed below are excluded from these figures.":"Completed orders only; refunded and voided orders are excluded from these figures.");
            cards.getChildren().setAll(card("Transactions",Long.toString(summary.count()),"Completed orders"),
                card("Net sales",money(summary.sales()),"After discounts, excluding tax"),
                card("Gross sales",money(summary.sales()),"After discounts, including tax"),
                card("Tax",money(0),"No tax recorded"),
                card("Average order value",money(summary.average()),"Net sales ÷ completed orders"),
                card("Discounts",money(summary.discounts()),"Completed order discounts"),
                card("Total charged",money(summary.sales()),"Completed orders after discounts"));
        }catch(Exception ex){table.getItems().clear();cards.getChildren().clear();notice.setText("Could not load transactions: "+ex.getMessage());}
    }
    private VBox card(String title,String value,String detail){
        Label amount=new Label(value);amount.getStyleClass().add("report-number");amount.setWrapText(true);
        VBox card=ScreenUtil.card(new Label(title),amount,muted(detail));card.getStyleClass().add("dashboard-card");
        card.setPrefWidth(230);card.setMinWidth(0);return card;
    }
    private void buildTable(){
        table.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        table.setPlaceholder(new Label("No transactions match these filters."));
        TableColumn<Row,Row> arrow=new TableColumn<>("");arrow.setPrefWidth(48);arrow.setSortable(false);
        arrow.setCellValueFactory(v->new ReadOnlyObjectWrapper<>(v.getValue()));
        arrow.setCellFactory(c->new TableCell<>(){
            private final Button button=new Button("›");
            {button.setOnAction(e->{Row row=getItem();if(row!=null)new EditSalesPage(app).showReceiptOn(row.sale(),(StackPane)table.getScene().getRoot());});button.setAccessibleText("Open receipt details");}
            @Override protected void updateItem(Row row,boolean empty){super.updateItem(row,empty);setGraphic(empty?null:button);}
        });table.getColumns().add(arrow);
        TableColumn<Row,String> date=column("Date",r->r.sale().time().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")),180,false);
        column("Transaction",r->"Order",110,true);
        column("Type",r->r.sale().tableName().equals("Fast Sale")?"Fast Sales":"On Premise (Table)",160,true);
        column("Status",r->display(r.sale().status()),120,true);
        column("Number",r->"Ticket #"+r.sale().id(),110,false);
        column("Customer",r->(r.sale().customer().isBlank()?"Walk-in":r.sale().customer())+(r.phone().isBlank()?"":"\n"+r.phone()),180,false);
        column("Station",r->"—",100,false);
        column("Staff",r->r.sale().cashier(),150,false);
        column("Payment",r->display(r.payment()),110,true);
        TableColumn<Row,Integer> items=new TableColumn<>("Items");items.setCellValueFactory(v->new ReadOnlyObjectWrapper<>(v.getValue().items()));items.setPrefWidth(75);table.getColumns().add(items);
        TableColumn<Row,Double> net=new TableColumn<>("Net");net.setCellValueFactory(v->new ReadOnlyObjectWrapper<>(v.getValue().sale().total()));net.setPrefWidth(120);
        net.setCellFactory(c->new TableCell<>(){@Override protected void updateItem(Double value,boolean empty){super.updateItem(value,empty);setText(empty?null:money(value));}});table.getColumns().add(net);
        date.setSortType(TableColumn.SortType.DESCENDING);table.getSortOrder().add(date);
    }
    private TableColumn<Row,String> column(String name,Function<Row,String> value,int width,boolean badge){
        TableColumn<Row,String> column=new TableColumn<>(name);column.setPrefWidth(width);
        column.setCellValueFactory(v->new ReadOnlyObjectWrapper<>(value.apply(v.getValue())));
        column.setCellFactory(c->new TableCell<>(){
            @Override protected void updateItem(String text,boolean empty){
                super.updateItem(text,empty);setText(null);setGraphic(null);
                if(!empty){Label label=new Label(text);if(badge)label.getStyleClass().add("transactions-badge");setGraphic(label);}
            }
        });table.getColumns().add(column);return column;
    }
    private static String display(String value){return value.equals("MIXED")?"Cash + Card":value.substring(0,1)+value.substring(1).toLowerCase(java.util.Locale.ROOT);}
    private Label muted(String text){Label label=new Label(text);label.setWrapText(true);label.getStyleClass().add("dashboard-muted");return label;}
    private String money(double amount){return app.primaryMoney(amount);}
}
