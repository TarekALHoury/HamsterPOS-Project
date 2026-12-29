package edu.csc320.pos;

import javafx.scene.Parent;
import javafx.scene.chart.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.time.LocalDate;

public final class ProductSalesReportPage {
    private final AppState app;
    public ProductSalesReportPage(AppState app){this.app=app;}
    public Parent view(){
        CategoryAxis x=new CategoryAxis();NumberAxis y=new NumberAxis();
        y.setLabel(app.currencySettings().usdEnabled()?"USD":"LBP");
        BarChart<String,Number> chart=new BarChart<>(x,y);chart.setLegendVisible(false);chart.setAnimated(false);
        Label range=new Label();range.getStyleClass().add("dashboard-muted");
        java.util.function.Consumer<ReportDateFilter.Period> refresh=period->{
            range.setText(period.label());chart.getData().clear();
            XYChart.Series<String,Number> values=new XYChart.Series<>();
            String sql="SELECT i.product_name,SUM((i.quantity*i.unit_price-i.discount)*CASE WHEN o.subtotal-COALESCE((SELECT SUM(discount) FROM order_items WHERE order_id=o.id),0)>0 THEN o.total/(o.subtotal-COALESCE((SELECT SUM(discount) FROM order_items WHERE order_id=o.id),0)) ELSE 0 END) FROM order_items i JOIN orders o ON o.id=i.order_id WHERE o.status='COMPLETED' AND "+period.sql("o.completed_at")+" GROUP BY i.product_name ORDER BY 2 DESC";
            try(var s=app.db().connection().createStatement();var r=s.executeQuery(sql)){
                while(r.next()){double amount=r.getDouble(2);values.getData().add(new XYChart.Data<>(r.getString(1),app.currencySettings().usdEnabled()?amount:amount*app.currencySettings().usdToLbp()));}
                chart.getData().add(values);chart.setTitle(values.getData().isEmpty()?"No completed sales in this period":"Sales by Product · after discounts");
            }catch(Exception ex){ScreenUtil.error("Could not load sales",ex.getMessage());}
        };
        var today=ReportDateFilter.preset("Today",LocalDate.now());
        var filter=new ReportDateFilter("Today",today,f->refresh.accept(f.period()));
        filter.getStyleClass().add("dashboard-date");
        HBox top=new HBox(12,filter,range);top.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        VBox body=new VBox(12,top,chart);
        body.setPadding(new javafx.geometry.Insets(10,18,18,18));VBox.setVgrow(chart,Priority.ALWAYS);refresh.accept(today);return body;
    }
}
