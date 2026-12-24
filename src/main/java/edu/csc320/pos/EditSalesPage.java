package edu.csc320.pos;

import javafx.beans.binding.Bindings;
import javafx.beans.property.SimpleStringProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.*;
import javafx.scene.shape.SVGPath;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import static edu.csc320.pos.Models.*;

/** Order history shares one filtered list between cards and the optional table view. */
public class EditSalesPage {
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("MMM dd, yyyy · HH:mm",Locale.ENGLISH);
    private static final String RECEIPT="M5 3 H19 V21 L16 19 L13 21 L10 19 L7 21 L5 19 Z M8 7 H16 M8 11 H16 M8 15 H14";
    private final AppState app;
    private final TextField search=new TextField();
    private final ComboBox<String> dateFilter=new ComboBox<>();
    private final DatePicker from=new DatePicker(LocalDate.now().minusDays(6)),to=new DatePicker(LocalDate.now());
    private final Label count=new Label(),dateError=new Label();
    private final TilePane cards=new TilePane(16,16);
    private final TableView<SaleSummary> table=new TableView<>();
    private final StackPane results=new StackPane();
    private final List<SaleSummary> orders=new ArrayList<>();
    private ScrollPane gridScroll;
    private boolean tableMode;
    private boolean openRowsOnSingleClick;
    private StackPane externalReceiptHost;

    public EditSalesPage(AppState app){this.app=app;}

    public Parent view(){
        search.setId("history-search");search.setPromptText("Search order number, customer or table…");search.setMaxWidth(Double.MAX_VALUE);search.setMinWidth(0);
        dateFilter.setId("history-date-filter");dateFilter.getItems().setAll("All Time","Today","Yesterday","Last 7 Days","Last 30 Days","Custom Date Range");dateFilter.setValue("All Time");dateFilter.setMinWidth(160);dateFilter.setMaxWidth(210);
        ToggleButton grid=toggle("Grid view","M3 3 H10 V10 H3 Z M14 3 H21 V10 H14 Z M3 14 H10 V21 H3 Z M14 14 H21 V21 H14 Z");
        ToggleButton list=toggle("Table view","M3 4 H21 V20 H3 Z M3 9 H21 M3 14 H21 M9 4 V20");
        ToggleGroup modes=new ToggleGroup();grid.setToggleGroup(modes);list.setToggleGroup(modes);grid.setSelected(true);
        grid.setOnAction(e->{grid.setSelected(true);tableMode=false;showResults();});list.setOnAction(e->{list.setSelected(true);tableMode=true;showResults();});
        HBox views=new HBox(6,grid,list);views.setAlignment(Pos.CENTER_RIGHT);
        HBox toolbar=new HBox(12,search,dateFilter,views);HBox.setHgrow(search,Priority.ALWAYS);toolbar.setAlignment(Pos.CENTER_LEFT);
        dateFilter.prefWidthProperty().bind(toolbar.widthProperty().multiply(.2));
        from.setId("history-from");to.setId("history-to");
        HBox custom=new HBox(10,new Label("From"),from,new Label("To"),to);custom.setAlignment(Pos.CENTER_LEFT);custom.visibleProperty().bind(dateFilter.valueProperty().isEqualTo("Custom Date Range"));custom.managedProperty().bind(custom.visibleProperty());
        dateError.getStyleClass().add("error-label");dateError.managedProperty().bind(dateError.textProperty().isNotEmpty());dateError.visibleProperty().bind(dateError.managedProperty());
        cards.setId("history-cards");cards.setPadding(new Insets(8));cards.setAlignment(Pos.TOP_LEFT);cards.setTileAlignment(Pos.TOP_LEFT);cards.setPrefTileHeight(220);
        gridScroll=new ScrollPane(cards);gridScroll.setFitToWidth(true);gridScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);gridScroll.getStyleClass().add("history-scroll");
        cards.prefTileWidthProperty().bind(Bindings.createDoubleBinding(()->{
            // Leave a few pixels for layout rounding so the last column never wraps.
            double usable=Math.max(1,gridScroll.getViewportBounds().getWidth()-24);
            int columns=Math.max(1,(int)((usable+16)/(270+16)));
            return Math.max(1,Math.floor((usable-(columns-1)*16)/columns));
        },gridScroll.viewportBoundsProperty()));
        buildTable();count.getStyleClass().add("history-muted");
        VBox body=new VBox(12,toolbar,custom,dateError,count,results);body.setPadding(new Insets(18));body.getStyleClass().add("history-page");VBox.setVgrow(results,Priority.ALWAYS);
        search.textProperty().addListener((o,a,b)->filter());dateFilter.setOnAction(e->filter());from.valueProperty().addListener((o,a,b)->filter());to.valueProperty().addListener((o,a,b)->filter());
        load();return ScreenUtil.shell(app,"Order History",body);
    }

    private ToggleButton toggle(String title,String path){ToggleButton button=new ToggleButton("",icon(path));button.getStyleClass().add("history-view-toggle");button.setAccessibleText(title);button.setTooltip(new Tooltip(title));return button;}
    private Node icon(String path){SVGPath svg=new SVGPath();svg.setContent(path);svg.getStyleClass().add("history-icon");StackPane frame=new StackPane(svg);frame.setMinSize(22,22);frame.setPrefSize(22,22);frame.setMaxSize(22,22);frame.setMouseTransparent(true);return frame;}
    private void load(){try{orders.clear();orders.addAll(app.db().sales(""));orders.sort(Comparator.comparing(SaleSummary::time).reversed().thenComparing(Comparator.comparingInt(SaleSummary::id).reversed()));filter();}catch(Exception ex){ScreenUtil.error("Could not load order history: "+ex.getMessage());}}
    private void filter(){
        if(gridScroll==null)return;
        LocalDate today=LocalDate.now(),start=null,end=null;dateError.setText("");
        switch(dateFilter.getValue()){
            case "Today"->{start=today;end=today;}
            case "Yesterday"->{start=today.minusDays(1);end=start;}
            case "Last 7 Days"->{start=today.minusDays(6);end=today;}
            case "Last 30 Days"->{start=today.minusDays(29);end=today;}
            case "Custom Date Range"->{start=from.getValue();end=to.getValue();if(start==null||end==null)dateError.setText("Choose both a start and end date.");else if(start.isAfter(end))dateError.setText("The start date must be on or before the end date.");}
            default->{}
        }
        String query=search.getText().trim().toLowerCase(Locale.ROOT);boolean numberOnly=query.startsWith("#");if(numberOnly)query=query.substring(1);
        List<SaleSummary> filtered=new ArrayList<>();
        if(dateError.getText().isEmpty())for(SaleSummary sale:orders){LocalDate day=sale.time().toLocalDate();boolean matches=numberOnly?Integer.toString(sale.id()).equals(query):Integer.toString(sale.id()).contains(query)||sale.customer().toLowerCase(Locale.ROOT).contains(query)||location(sale).toLowerCase(Locale.ROOT).contains(query);
            if(matches&&(start==null||!day.isBefore(start))&&(end==null||!day.isAfter(end)))filtered.add(sale);
        }
        table.getItems().setAll(filtered);cards.getChildren().clear();filtered.forEach(s->cards.getChildren().add(orderCard(s)));
        count.setText(filtered.size()+" order"+(filtered.size()==1?"":"s"));showResults();
    }
    private void showResults(){if(tableMode)results.getChildren().setAll(table);else if(cards.getChildren().isEmpty()){Label empty=new Label(dateError.getText().isEmpty()?"No orders match these filters.":"Update the date range to show orders.");empty.getStyleClass().add("history-empty");results.getChildren().setAll(empty);}else results.getChildren().setAll(gridScroll);}
    private String location(SaleSummary sale){return sale.floor().isBlank()?sale.tableName():sale.floor()+" · "+sale.tableName();}
    private String status(SaleSummary sale){return switch(sale.status()){case "COMPLETED"->"Paid";case "REFUNDED"->"Refunded";case "VOIDED"->"Voided";default->sale.status();};}
    private Label badge(SaleSummary sale){Label badge=new Label(status(sale));badge.getStyleClass().addAll("history-status","history-status-"+sale.status().toLowerCase(Locale.ROOT));return badge;}
    private VBox orderCard(SaleSummary sale){
        Label number=new Label("Order #"+sale.id());number.getStyleClass().add("history-order-number");
        HBox heading=new HBox(8,number,spacer(),badge(sale));heading.setAlignment(Pos.CENTER_LEFT);
        VBox metadata=new VBox(7,new Label("Cashier: "+sale.cashier()));metadata.getStyleClass().add("history-metadata");
        if(!sale.customer().isBlank())metadata.getChildren().add(wrapped("Customer: "+sale.customer()));
        metadata.getChildren().addAll(wrapped(location(sale)),wrapped(DATE.format(sale.time())));
        Label total=new Label(app.primaryMoney(sale.total()));total.getStyleClass().add("history-order-total");
        Button preview=new Button("",icon(RECEIPT));preview.getStyleClass().add("history-receipt-button");preview.setAccessibleText("Preview receipt for order "+sale.id());preview.setTooltip(new Tooltip("Receipt preview"));preview.setOnAction(e->openReceipt(sale,true));preview.setOnMouseClicked(e->e.consume());
        HBox footer=new HBox(total,spacer(),preview);footer.setAlignment(Pos.CENTER_LEFT);Region vertical=new Region();VBox.setVgrow(vertical,Priority.ALWAYS);
        VBox card=new VBox(8,heading,metadata,vertical,new Separator(),footer);card.getStyleClass().add("history-order-card");card.setId("order-card-"+sale.id());card.prefWidthProperty().bind(cards.prefTileWidthProperty());card.setMinWidth(0);card.setMaxWidth(Double.MAX_VALUE);card.setMinHeight(220);card.setPrefHeight(220);card.setMaxHeight(220);card.setFocusTraversable(true);card.setAccessibleText("Order "+sale.id()+", "+status(sale)+", "+app.primaryMoney(sale.total()));
        ScreenUtil.addSubtleHover(card);card.setOnMouseClicked(e->{if(e.getButton()==MouseButton.PRIMARY)openReceipt(sale,false);});card.setOnKeyPressed(e->{if(e.getTarget()==card&&(e.getCode()==KeyCode.ENTER||e.getCode()==KeyCode.SPACE)){openReceipt(sale,false);e.consume();}});return card;
    }
    private Label wrapped(String text){Label label=new Label(text);label.setWrapText(true);label.setMaxWidth(Double.MAX_VALUE);return label;}
    private Region spacer(){Region space=new Region();HBox.setHgrow(space,Priority.ALWAYS);return space;}
    private void buildTable(){
        table.setId("history-table");table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);table.setPlaceholder(new Label("No orders match these filters."));
        column("Order",s->"#"+s.id(),90);column("Date / time",s->DATE.format(s.time()),190);column("Cashier",SaleSummary::cashier,130);column("Floor / Table",this::location,170);column("Customer",SaleSummary::customer,140);column("Total",s->app.primaryMoney(s.total()),110);column("Status",this::status,100);
        table.setRowFactory(t->{TableRow<SaleSummary> row=new TableRow<>();row.setOnMouseClicked(e->{if(!row.isEmpty()&&e.getButton()==MouseButton.PRIMARY&&(openRowsOnSingleClick||e.getClickCount()==2))openReceipt(row.getItem(),false);});return row;});
        table.setOnKeyPressed(e->{if(e.getCode()==KeyCode.ENTER&&table.getSelectionModel().getSelectedItem()!=null){openReceipt(table.getSelectionModel().getSelectedItem(),false);e.consume();}});
        TableColumn<SaleSummary,SaleSummary> preview=new TableColumn<>("");preview.setSortable(false);preview.setMinWidth(52);preview.setMaxWidth(60);preview.setCellValueFactory(v->new javafx.beans.property.ReadOnlyObjectWrapper<>(v.getValue()));preview.setCellFactory(c->new TableCell<>(){
            final Button button=new Button("",icon(RECEIPT));{button.getStyleClass().add("history-receipt-button");button.setAccessibleText("Receipt preview");button.setOnAction(e->{if(getItem()!=null)openReceipt(getItem(),true);});button.setOnMouseClicked(e->e.consume());}
            @Override protected void updateItem(SaleSummary s,boolean empty){super.updateItem(s,empty);setGraphic(empty?null:button);}
        });table.getColumns().add(preview);
    }
    private void column(String title,Function<SaleSummary,String> value,double width){TableColumn<SaleSummary,String> c=new TableColumn<>(title);c.setCellValueFactory(v->new SimpleStringProperty(value.apply(v.getValue())));c.setPrefWidth(width);c.getStyleClass().add(title.equals("Total")?"column-number":"column-text");table.getColumns().add(c);}

    private void openReceipt(SaleSummary sale,boolean preview){
        StackPane host=externalReceiptHost!=null?externalReceiptHost:(StackPane)results.getScene().getRoot();if(host.lookup("#history-receipt-overlay")!=null)return;
        try{
            List<SaleLine> lines=app.db().saleLines(sale.id());Database.ReceiptTotals totals=app.db().receiptTotals(sale.id());List<Database.SalePayment> payments=app.db().salePayments(sale.id());
            StackPane overlay=new StackPane();overlay.setId("history-receipt-overlay");overlay.getStyleClass().add("modal-overlay");
            Label title=ScreenUtil.heading((preview?"Receipt #":"Order #")+sale.id());Button close=new Button("Close");close.setOnAction(e->host.getChildren().remove(overlay));
            HBox header=new HBox(12,title,spacer(),badge(sale));header.setAlignment(Pos.CENTER_LEFT);
            VBox receipt=new VBox(12);receipt.getStyleClass().add("history-receipt-content");
            receipt.getChildren().addAll(wrapped(DATE.format(sale.time())+"\nCashier: "+sale.cashier()+"\n"+location(sale)));
            if(!sale.customer().isBlank())receipt.getChildren().add(wrapped("Customer: "+sale.customer()));
            receipt.getChildren().add(new Separator());
            for(SaleLine line:lines){
                Label name=wrapped(line.quantity()+" × "+line.product());name.getStyleClass().add("history-line-name");HBox top=amountRow(name,app.primaryMoney(line.total()));
                VBox item=new VBox(5,top,muted("Unit price: "+app.primaryMoney(line.unitPrice())));
                if(line.options()!=null&&!line.options().isBlank())item.getChildren().add(muted("Add-ons: "+line.options()));
                if(line.discount()>0)item.getChildren().add(muted("Item discount: −"+app.primaryMoney(line.discount())));
                item.getStyleClass().add("history-receipt-line");receipt.getChildren().add(item);
            }
            receipt.getChildren().addAll(new Separator(),amountRow(new Label("Subtotal"),app.primaryMoney(totals.subtotal())));
            double itemDiscounts=lines.stream().mapToDouble(SaleLine::discount).sum();
            if(itemDiscounts>0)receipt.getChildren().add(amountRow(new Label("Item discounts"),"−"+app.primaryMoney(itemDiscounts)));
            if(totals.discount()>0)receipt.getChildren().add(amountRow(new Label("Order discount"),"−"+app.primaryMoney(totals.discount())));
            HBox total=amountRow(new Label("Total"),app.primaryMoney(sale.total()));total.getStyleClass().add("history-receipt-total");receipt.getChildren().add(total);
            receipt.getChildren().addAll(new Separator(),ScreenUtil.heading(sale.status().equals("COMPLETED")?"Payment details":"Original payment details"));
            if(payments.isEmpty()){
                receipt.getChildren().add(wrapped(totals.method()==null?"Payment method was not recorded for this older order.":"Method: "+totals.method()));
                if(totals.paymentAmount()!=null)receipt.getChildren().add(amountRow(new Label("Payment amount (USD base)"),app.usd(totals.paymentAmount())));
                if(totals.received()!=null)receipt.getChildren().add(amountRow(new Label("Cash received (USD base)"),app.usd(totals.received())));
            }else for(Database.SalePayment payment:payments){
                String amount=payment.currency().equals("USD")?app.usd(payment.amount().doubleValue()):String.format(Locale.US,"%,.0f LBP",payment.amount());
                receipt.getChildren().add(amountRow(new Label(payment.method().equals("CASH")?"Cash received":"Card payment"),amount));
                if(payment.currency().equals("LBP"))receipt.getChildren().add(muted("Recorded rate: 1 USD = "+String.format(Locale.US,"%,.2f",payment.exchangeRate())+" LBP · USD base: "+app.usd(payment.baseAmount().doubleValue())));
            }
            if(totals.change()!=null)receipt.getChildren().add(amountRow(new Label("Change (USD base)"),app.usd(totals.change())));
            ScrollPane scroll=new ScrollPane(receipt);scroll.setFitToWidth(true);scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);scroll.getStyleClass().add("history-scroll");VBox.setVgrow(scroll,Priority.ALWAYS);
            HBox footer=new HBox(10);footer.setAlignment(Pos.CENTER_LEFT);
            if(preview){Button details=ScreenUtil.primary("Order details");details.setOnAction(e->{host.getChildren().remove(overlay);openReceipt(sale,false);});footer.getChildren().add(details);}
            else {Button refund=new Button("Refund sale"),voidButton=new Button("Void sale");refund.getStyleClass().add("danger-button");voidButton.getStyleClass().add("danger-button");boolean completed=sale.status().equals("COMPLETED");refund.setDisable(!completed);voidButton.setDisable(!completed);
                refund.setOnAction(e->confirmAction(sale,true,host,overlay,refund,voidButton));voidButton.setOnAction(e->confirmAction(sale,false,host,overlay,refund,voidButton));footer.getChildren().addAll(refund,voidButton);}
            footer.getChildren().addAll(spacer(),close);
            VBox modal=ScreenUtil.card(header,scroll,footer);modal.getStyleClass().addAll("history-page","history-receipt-modal");modal.setMaxWidth(760);modal.setPrefHeight(690);modal.maxHeightProperty().bind(host.heightProperty().subtract(48));modal.setMinHeight(0);
            overlay.getChildren().add(modal);overlay.setOnKeyPressed(e->{if(e.getCode()==KeyCode.ESCAPE){host.getChildren().remove(overlay);e.consume();}});host.getChildren().add(overlay);close.requestFocus();
        }catch(Exception ex){ScreenUtil.error("Could not open receipt: "+ex.getMessage());}
    }
    public void showReceipt(int orderId){orders.stream().filter(s->s.id()==orderId).findFirst().ifPresent(s->openReceipt(s,false));}
    public void showReceiptOn(SaleSummary sale,StackPane host){externalReceiptHost=host;openReceipt(sale,false);}
    /** Shared Order History table for register and cashier ticket lists. */
    public TableView<SaleSummary> registerTable(StackPane host){externalReceiptHost=host;openRowsOnSingleClick=true;buildTable();return table;}
    public VBox registerCard(SaleSummary sale,StackPane host){VBox card=orderCard(sale);card.prefWidthProperty().unbind();card.setPrefWidth(280);card.setOnMouseClicked(e->{if(e.getButton()==MouseButton.PRIMARY)showReceiptOn(sale,host);});HBox footer=(HBox)card.getChildren().get(4);Button preview=(Button)footer.getChildren().get(2);preview.setOnAction(e->{externalReceiptHost=host;openReceipt(sale,true);});return card;}
    private Label muted(String text){Label label=wrapped(text);label.getStyleClass().add("history-muted");return label;}
    private HBox amountRow(Label title,String value){Label amount=new Label(value);amount.setMinWidth(Region.USE_PREF_SIZE);title.setMinWidth(0);title.setWrapText(true);HBox row=new HBox(12,title,spacer(),amount);row.setAlignment(Pos.TOP_LEFT);return row;}
    private void confirmAction(SaleSummary sale,boolean refund,StackPane host,StackPane overlay,Button refundButton,Button voidButton){
        ScreenUtil.confirmInApp(refund?"Refund order?":"Void order?",(refund?"Refund order #":"Void order #")+sale.id()+(refund?" in full?":"? The audit record will be preserved."),refund?"Refund":"Void",()->{
            refundButton.setDisable(true);voidButton.setDisable(true);
            try{if(refund)app.db().refund(sale.id(),"Customer refund",app.user());else app.db().voidSale(sale.id());host.getChildren().remove(overlay);load();orders.stream().filter(s->s.id()==sale.id()).findFirst().ifPresent(s->openReceipt(s,false));}
            catch(Exception ex){refundButton.setDisable(false);voidButton.setDisable(false);ScreenUtil.error(ex.getMessage());}
        });
    }
}
