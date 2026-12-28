package edu.csc320.pos;

import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.chart.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.geometry.*;
import javafx.scene.shape.*;
import java.sql.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Today's dashboard. All amounts use stored USD base values before display conversion. */
public class DashboardPage {
    private final AppState app;
    private final String day=LocalDate.now().toString();
    private final String paid="status='COMPLETED' AND substr(completed_at,1,10)='"+day+"'";
    public DashboardPage(AppState app){this.app=app;}
    private double scalar(String sql)throws SQLException{try(Statement s=app.db().connection().createStatement();ResultSet r=s.executeQuery(sql)){return r.next()?r.getDouble(1):0;}}
    private Map<String,Double> rows(String sql)throws SQLException{Map<String,Double> result=new LinkedHashMap<>();try(Statement s=app.db().connection().createStatement();ResultSet r=s.executeQuery(sql)){while(r.next())result.put(r.getString(1),r.getDouble(2));}return result;}
    public Parent view(){
        VBox body=new VBox(16);body.setPadding(new Insets(18));body.getStyleClass().add("dashboard");
        ScrollPane scroll=new ScrollPane(body);scroll.setFitToWidth(true);scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);scroll.getStyleClass().add("history-scroll");
        try{
            double sales=scalar("SELECT COALESCE(SUM(total),0) FROM orders WHERE "+paid);
            String today="substr(COALESCE(completed_at,created_at),1,10)='"+day+"'";
            int orders=(int)scalar("SELECT COUNT(*) FROM orders WHERE "+today);
            int customers=(int)scalar("SELECT COUNT(DISTINCT customer_id) FROM orders WHERE "+paid);
            int returning=(int)scalar("SELECT COUNT(DISTINCT o.customer_id) FROM orders o WHERE "+paid+" AND EXISTS(SELECT 1 FROM orders old WHERE old.customer_id=o.customer_id AND old.completed_at<'"+day+"' AND old.status IN ('COMPLETED','REFUNDED'))");
            body.getChildren().addAll(ScreenUtil.heading("Dashboard"),muted("Today · "+LocalDate.now().format(DateTimeFormatter.ofPattern("MMM dd, yyyy"))),responsive(scroll,3,
                metric("Total Sales",app.primaryMoney(sales),"Completed sales today"),metric("Total Orders",Integer.toString(orders),"All recorded orders today"),metric("Total Customers",Integer.toString(customers),(customers-returning)+" new · "+returning+" returning · assigned customers")));
            VBox top=panel("Top Selling Products","Ranked by quantity sold today");
            Map<String,Double> products=rows("SELECT i.product_name,SUM(i.quantity) quantity FROM order_items i JOIN orders o ON o.id=i.order_id WHERE "+paid+" GROUP BY i.product_id,i.product_name ORDER BY quantity DESC LIMIT 5");
            double maximum=products.values().stream().mapToDouble(v->v).max().orElse(1);
            if(products.isEmpty())top.getChildren().add(muted("No completed sales today."));
            products.forEach((name,quantity)->{Label label=new Label(name+"  ·  "+quantity.intValue());label.setWrapText(true);ProgressBar bar=new ProgressBar(quantity/maximum);bar.setMaxWidth(Double.MAX_VALUE);top.getChildren().add(new VBox(5,label,bar));});
            VBox hourly=panel("Sales by Hour","Completed sales using transaction time");
            Map<String,Double> hours=rows("SELECT substr(completed_at,12,2),SUM(total) FROM orders WHERE "+paid+" GROUP BY 1 ORDER BY 1");
            CategoryAxis x=new CategoryAxis();NumberAxis y=new NumberAxis();y.setLabel(app.currencySettings().usdEnabled()?"USD":"LBP");LineChart<String,Number> chart=new LineChart<>(x,y);chart.setAnimated(false);chart.setLegendVisible(false);chart.setCreateSymbols(false);chart.setMinHeight(200);chart.setPrefHeight(230);XYChart.Series<String,Number> series=new XYChart.Series<>();
            for(int h=0;h<24;h++){double amount=hours.getOrDefault(String.format("%02d",h),0d);series.getData().add(new XYChart.Data<>(String.format("%02d",h),app.currencySettings().usdEnabled()?amount:amount*app.currencySettings().usdToLbp()));}chart.getData().add(series);hourly.getChildren().add(chart);
            String busiest=hours.entrySet().stream().max(Map.Entry.comparingByValue()).map(e->e.getKey()+":00 · "+app.primaryMoney(e.getValue())).orElse("No sales yet");hourly.getChildren().add(muted("Busiest hour by sales: "+busiest));body.getChildren().add(responsive(scroll,2,top,hourly));
            Map<String,Double> statuses=rows("SELECT CASE WHEN status='COMPLETED' THEN 'Completed' WHEN status='REFUNDED' THEN 'Refunded' WHEN status='VOIDED' THEN 'Voided' WHEN status='OPEN' AND table_id IS NOT NULL THEN 'Table Opened' WHEN status='OPEN' THEN 'Held' ELSE status END,COUNT(*) FROM orders WHERE "+today+" GROUP BY 1");
            for(String status:List.of("Completed","Held","Table Opened","Voided","Refunded"))statuses.putIfAbsent(status,0d);
            // Allocate change against cash tenders, including mixed USD/LBP payments, once per order.
            Map<String,Double> payments=rows("SELECT method,SUM(net) FROM (SELECT p.method,CAST(p.base_amount AS REAL)-CASE WHEN p.method='CASH' THEN COALESCE(o.change_amount,0)*CAST(p.base_amount AS REAL)/NULLIF((SELECT SUM(CAST(c.base_amount AS REAL)) FROM sale_payments c WHERE c.order_id=o.id AND c.method='CASH'),0) ELSE 0 END net FROM sale_payments p JOIN orders o ON o.id=p.order_id WHERE "+paid+" UNION ALL SELECT COALESCE(payment_method,'CASH'),COALESCE(payment_amount,total) FROM orders o WHERE "+paid+" AND NOT EXISTS(SELECT 1 FROM sale_payments p WHERE p.order_id=o.id)) GROUP BY method HAVING SUM(net)>0");
            Map<String,Double> services=rows("SELECT CASE WHEN table_id IS NULL THEN 'Fast Sales' ELSE 'On Premise (Table)' END,SUM(total) FROM orders WHERE "+paid+" GROUP BY 1");
            Map<String,Double> counts=rows("SELECT CASE WHEN table_id IS NULL THEN 'Fast Sales' ELSE 'On Premise (Table)' END,COUNT(*) FROM orders WHERE "+paid+" GROUP BY 1");
            VBox service=donut("Sales by Service",services,true);counts.forEach((name,value)->service.getChildren().add(muted(name+": "+value.intValue()+" orders")));
            body.getChildren().add(responsive(scroll,3,donut("Order Status",statuses,false),donut("Order Breakdown",payments,true),service));
            VBox transactions=panel("Transactions","Today's recent tickets · refunds and stock payments excluded from sales totals");Button all=new Button("View All");all.setOnAction(e->app.show(new EditSalesPage(app).view(),"Order History"));transactions.getChildren().add(all);
            var recent=app.db().sales("").stream().filter(s->s.time().toLocalDate().equals(LocalDate.now())).sorted(Comparator.comparing(Models.SaleSummary::time).reversed()).limit(8).toList();
            if(recent.isEmpty())transactions.getChildren().add(muted("No transactions today."));
            for(var sale:recent){Button row=new Button(sale.time().format(DateTimeFormatter.ofPattern("HH:mm"))+"   Ticket #"+sale.id()+"   "+(sale.customer().isBlank()?"Walk-in":sale.customer())+"   ·   "+app.primaryMoney(sale.total())+"   ·   "+sale.status());row.setWrapText(true);row.setAlignment(Pos.CENTER_LEFT);row.setMaxWidth(Double.MAX_VALUE);row.setOnAction(e->new EditSalesPage(app).showReceiptOn(sale,(StackPane)body.getScene().getRoot()));transactions.getChildren().add(row);}body.getChildren().add(transactions);
        }catch(Exception ex){body.getChildren().add(new Label("Could not load Dashboard: "+ex.getMessage()));}
        return scroll;
    }
    private Label muted(String text){Label label=new Label(text);label.setWrapText(true);label.getStyleClass().add("dashboard-muted");return label;}
    private VBox panel(String title,String subtitle){VBox box=ScreenUtil.card(ScreenUtil.heading(title),muted(subtitle));box.getStyleClass().add("dashboard-card");box.setMinWidth(0);return box;}
    private VBox metric(String title,String value,String detail){VBox box=panel(title,detail);Label amount=new Label(value);amount.getStyleClass().add("report-number");amount.setWrapText(true);box.getChildren().add(1,amount);return box;}
    private TilePane responsive(ScrollPane scroll,int maximum,Node... nodes){TilePane grid=new TilePane(16,16);grid.setAlignment(Pos.TOP_LEFT);grid.getChildren().addAll(nodes);scroll.viewportBoundsProperty().addListener((o,a,b)->{double width=Math.max(1,b.getWidth()-36);int columns=Math.max(1,Math.min(maximum,(int)((width+16)/330)));double tile=(width-(columns-1)*16)/columns;grid.setPrefColumns(columns);grid.setPrefTileWidth(tile);for(Node n:nodes){Region r=(Region)n;r.setPrefWidth(tile);r.setMaxWidth(tile);}});return grid;}
    private VBox donut(String title,Map<String,Double> values,boolean money){VBox card=panel(title,money?"Completed sales today":"Recorded orders today");double total=values.values().stream().mapToDouble(v->v).sum();StackPane plot=new StackPane();plot.setMinSize(150,150);plot.setPrefSize(150,150);plot.setMaxSize(150,150);Circle track=new Circle(58);track.getStyleClass().add("dashboard-ring");track.setFill(null);track.setStrokeWidth(18);plot.getChildren().add(track);double start=90;int i=0;for(var entry:values.entrySet()){if(entry.getValue()>0&&total>0){Arc arc=new Arc(75,75,58,58,start,-360*entry.getValue()/total);arc.setManaged(false);arc.setType(ArcType.OPEN);arc.setFill(null);arc.setStrokeWidth(18);arc.getStyleClass().add("dashboard-color-"+(i%5));plot.getChildren().add(arc);start-=360*entry.getValue()/total;}Label legend=new Label(entry.getKey()+"   "+(money?app.primaryMoney(entry.getValue()):Integer.toString(entry.getValue().intValue()))+"   "+String.format(Locale.US,"%.1f%%",total==0?0:entry.getValue()/total*100));legend.setWrapText(true);card.getChildren().add(legend);i++;}Label center=new Label(total==0?"No activity":money?"Sales":Integer.toString((int)total));plot.getChildren().add(center);card.getChildren().add(2,plot);return card;}
}
