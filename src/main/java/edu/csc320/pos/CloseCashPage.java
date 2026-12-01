package edu.csc320.pos;

import javafx.geometry.Insets;import javafx.scene.Parent;import javafx.scene.control.*;import javafx.scene.layout.*;import java.time.LocalDateTime;import java.time.format.DateTimeFormatter;

public class CloseCashPage {
    private final AppState app;private final TextField opening=new TextField();private final Label expected=new Label();
    public CloseCashPage(AppState app){this.app=app;}
    public Parent view(){double sales=app.db().completedSalesToday(),refunds=app.db().refundsToday();opening.setText(app.db().setting("opening_cash"));opening.textProperty().addListener((o,a,b)->refresh());Button close=ScreenUtil.primary("Close register session");close.setOnAction(e->{try{double start=ScreenUtil.number(opening.getText(),"Opening cash");if(!ScreenUtil.confirm("Close today's register session?"))return;if(app.db().closeCash(app.user(),start))ScreenUtil.info("Cash session closed at "+LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))+".");else ScreenUtil.error("This register session has already been closed today.");}catch(Exception ex){ScreenUtil.error(ex.getMessage());}});
        VBox summary=ScreenUtil.card(ScreenUtil.heading("End-of-day summary"),new Label("Completed cash sales: "+money(sales)),new Label("Refunds: −"+money(refunds)),new Label("Opening cash"),opening,expected,new Label("Close date: "+java.time.LocalDate.now()),close);summary.setMaxWidth(520);VBox body=new VBox(summary);body.setPadding(new Insets(26));refresh();return ScreenUtil.shell(app,"Close Cash",body);}
    private void refresh(){try{expected.setText("Expected cash total: "+money(Double.parseDouble(opening.getText())+app.db().completedSalesToday()-app.db().refundsToday()));}catch(Exception e){expected.setText("Expected cash total: —");}expected.getStyleClass().add("checkout-total");}
    private String money(double n){return app.db().setting("currency")+" "+String.format("%.2f",n);}
}
