package edu.csc320.pos;

import javafx.geometry.*;import java.time.LocalDateTime;import java.time.format.DateTimeFormatter;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import static edu.csc320.pos.Models.*;

public class LoginPage {
    private final AppState app; private final PasswordField pin=new PasswordField();private final Label message=new Label();
    public LoginPage(AppState app){this.app=app;}
    public Parent view(){
        Label logo=new Label("HAMSTER POS");logo.getStyleClass().add("login-brand");Label clock=new Label(LocalDateTime.now().format(DateTimeFormatter.ofPattern("MMM dd, HH:mm")));clock.getStyleClass().add("login-clock");Region headerGap=new Region();HBox.setHgrow(headerGap,Priority.ALWAYS);HBox header=new HBox(logo,headerGap,clock);header.setAlignment(Pos.CENTER);header.getStyleClass().add("login-header");
        Label title=new Label("Enter PIN");title.getStyleClass().add("login-title");Label subtitle=new Label("Enter your PIN, then press confirm");subtitle.getStyleClass().add("login-subtitle");
        pin.setEditable(false);pin.setPromptText("••••");pin.setMaxWidth(260);pin.getStyleClass().add("pin-display");
        GridPane keypad=new GridPane();keypad.setHgap(10);keypad.setVgap(10);keypad.setAlignment(Pos.CENTER);
        int n=1;for(int row=0;row<3;row++)for(int col=0;col<3;col++)keypad.add(digit(String.valueOf(n++)),col,row);
        Button del=new Button("⌫");del.setOnAction(e->{String s=pin.getText();if(!s.isEmpty())pin.setText(s.substring(0,s.length()-1));});
        keypad.add(del,0,3);keypad.add(digit("0"),1,3);Button enter=new Button("✓");enter.getStyleClass().add("confirm-key");enter.setOnAction(e->login());keypad.add(enter,2,3);
        for(var node:keypad.getChildren()){if(node instanceof Button b){b.getStyleClass().add("key-circle");}}
        message.getStyleClass().add("error-label");Label hint=new Label("Demo PIN: 1234");hint.getStyleClass().add("hint");
        VBox center=new VBox(14,title,subtitle,pin,keypad,message,hint);center.setAlignment(Pos.CENTER);center.setPadding(new Insets(35));
        BorderPane root=new BorderPane();root.setTop(header);root.setCenter(center);root.getStyleClass().add("login-background");return root;
    }
    private Button digit(String value){Button b=new Button(value);b.setOnAction(e->{if(pin.getText().length()<8)pin.setText(pin.getText()+value);});return b;}
    private void login(){if(pin.getText().length()<4){message.setText("Enter at least four digits.");return;}User user=app.db().authenticate(pin.getText());if(user==null){message.setText("Incorrect PIN. Please try again.");pin.clear();}else{app.setUser(user);app.showTables();}}
}
