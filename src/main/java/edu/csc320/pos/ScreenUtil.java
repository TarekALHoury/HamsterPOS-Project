package edu.csc320.pos;

import javafx.animation.Interpolator;
import javafx.animation.ScaleTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.*;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;
import java.util.Optional;

/** Small reusable UI helpers; screen-specific behavior stays in each page. */
public final class ScreenUtil {
    private ScreenUtil() {}
    public static BorderPane shell(AppState app,String title,Node content){
        BorderPane root=new BorderPane();root.getStyleClass().add("app-root");HBox header=header(app,title);root.setTop(header);root.setCenter(content);return root;
    }
    public static HBox header(AppState app,String title){
        return header(app,title,null);
    }
    public static HBox header(AppState app,String title,Node center){
        Label brand=new Label("HAMSTER");brand.getStyleClass().add("brand");
        Label clock=new Label();clock.textProperty().bind(app.currentDateTimeProperty());clock.getStyleClass().add("header-clock");
        Label page=new Label(title);page.getStyleClass().add("page-title");
        VBox context=new VBox(1,clock,page);context.setAlignment(Pos.CENTER_LEFT);
        Region leftGap=new Region(),rightGap=new Region();HBox.setHgrow(leftGap,Priority.ALWAYS);HBox.setHgrow(rightGap,Priority.ALWAYS);
        HBox h=new HBox(18,brand,context,leftGap);h.setAlignment(Pos.CENTER_LEFT);h.getStyleClass().add("header");
        if(center!=null)h.getChildren().addAll(center,rightGap);
        Label user=new Label(app.user()==null?"":app.user().name());user.getStyleClass().add("cashier-name");
        if(app.user()!=null){h.getChildren().add(0,mainMenu(app,title));h.getChildren().add(user);}
        return h;
    }
    public static Button mainMenu(AppState app){return mainMenu(app,"");}
    public static Button mainMenu(AppState app,String currentPage){
        VBox bars=new VBox(4);bars.setAlignment(Pos.CENTER);
        for(int i=0;i<3;i++){javafx.scene.shape.Rectangle bar=new javafx.scene.shape.Rectangle(22,2,javafx.scene.paint.Color.WHITE);bar.setArcWidth(2);bar.setArcHeight(2);bars.getChildren().add(bar);}
        bars.setMouseTransparent(true);Button menu=new Button();menu.setGraphic(bars);menu.setAccessibleText("Navigation menu");menu.getStyleClass().add("menu-button");addSubtleHover(menu);menu.setOnAction(e->AppSidebar.open(menu,app,currentPage));return menu;
    }
    public static VBox card(Node... nodes){VBox box=new VBox(12,nodes);box.setPadding(new Insets(18));box.getStyleClass().add("card");return box;}
    public static Label heading(String value){Label l=new Label(value);l.getStyleClass().add("section-title");return l;}
    public static Button primary(String text){Button b=new Button(text);b.getStyleClass().add("primary-button");addSubtleHover(b);return b;}
    /** JavaFX does not clip TableView's VirtualFlow to CSS background radii. */
    public static void clipTables(Parent root){
        for(Node node:root.lookupAll(".table-view"))if(node instanceof TableView<?> table&&table.getProperties().putIfAbsent("rounded-table-clip",Boolean.TRUE)==null){
            Rectangle clip=new Rectangle();clip.setArcWidth(24);clip.setArcHeight(24);
            clip.widthProperty().bind(table.widthProperty());clip.heightProperty().bind(table.heightProperty());
            table.setClip(clip);
        }
    }
    /** Small, reusable feedback for ordinary controls. Strong table feedback stays in TablesPage. */
    public static void addSubtleHover(Node node){
        if(node.getProperties().putIfAbsent("subtle-hover-installed",Boolean.TRUE)!=null)return;
        node.setCursor(Cursor.HAND);
        ScaleTransition enter=new ScaleTransition(Duration.millis(140),node);enter.setToX(1.018);enter.setToY(1.018);enter.setInterpolator(Interpolator.EASE_BOTH);
        ScaleTransition exit=new ScaleTransition(Duration.millis(140),node);exit.setToX(1);exit.setToY(1);exit.setInterpolator(Interpolator.EASE_BOTH);
        ScaleTransition press=new ScaleTransition(Duration.millis(70),node);press.setToX(.985);press.setToY(.985);press.setInterpolator(Interpolator.EASE_BOTH);
        ScaleTransition release=new ScaleTransition(Duration.millis(70),node);release.setInterpolator(Interpolator.EASE_BOTH);
        node.addEventHandler(MouseEvent.MOUSE_ENTERED,e->{if(node.isDisabled())return;exit.stop();press.stop();enter.playFromStart();});
        node.addEventHandler(MouseEvent.MOUSE_EXITED,e->{enter.stop();press.stop();exit.playFromStart();});
        node.addEventHandler(MouseEvent.MOUSE_PRESSED,e->{if(node.isDisabled())return;enter.stop();exit.stop();press.playFromStart();});
        node.addEventHandler(MouseEvent.MOUSE_RELEASED,e->{if(node.isDisabled())return;press.stop();release.setToX(node.isHover()?1.018:1);release.setToY(node.isHover()?1.018:1);release.playFromStart();});
    }
    public static void error(String text){new Alert(Alert.AlertType.ERROR,text,ButtonType.OK).showAndWait();}
    public static void info(String text){new Alert(Alert.AlertType.INFORMATION,text,ButtonType.OK).showAndWait();}
    public static boolean confirm(String text){return new Alert(Alert.AlertType.CONFIRMATION,text,ButtonType.CANCEL,ButtonType.OK).showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK;}
    public static void confirmInApp(String text,Runnable confirmed){
        confirmInApp("Clear cart?", "This removes every item from the cart. This can't be undone.", "Clear cart", confirmed);
    }
    public static void confirmInApp(String heading,String text,String action,Runnable confirmed){
        StackPane host=null;for(javafx.stage.Window w:javafx.stage.Window.getWindows())if(w.isShowing()&&w.getScene()!=null&&w.getScene().getRoot() instanceof StackPane s){host=s;break;}if(host==null)return;
        StackPane overlay=new StackPane();overlay.getStyleClass().add("modal-overlay");
        Label brand=new Label("HAMSTER"),title=new Label(heading);
        brand.setStyle("-fx-text-fill:#9229ef;-fx-font-family:'Arial';-fx-font-size:28px;-fx-font-weight:bold;");
        title.setStyle("-fx-text-fill:#18191b;-fx-font-size:27px;-fx-font-weight:800;");
        Label message=new Label(text);
        message.setWrapText(true);message.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);message.setAlignment(Pos.CENTER);message.setMaxWidth(Double.MAX_VALUE);
        message.setStyle("-fx-text-fill:#606470;-fx-font-size:18px;-fx-font-weight:600;");
        Button cancel=new Button("Cancel"),ok=new Button(action);
        String common="-fx-font-size:26px;-fx-font-weight:800;-fx-background-radius:9;-fx-border-radius:9;-fx-border-width:1;";
        cancel.setStyle(common+"-fx-background-color:white;-fx-text-fill:#18191b;-fx-border-color:#b4b4b4;-fx-effect:dropshadow(gaussian,rgba(0,0,0,.4),5,0,0,5);");
        ok.setStyle(common+"-fx-background-color:linear-gradient(to bottom,#d0473f,#ae2922);-fx-text-fill:white;-fx-border-color:#702019;-fx-effect:dropshadow(gaussian,rgba(50,10,5,.7),4,0,0,5);");
        for(Button button:new Button[]{cancel,ok}){button.setPrefSize(240,68);button.setMaxWidth(Double.MAX_VALUE);HBox.setHgrow(button,Priority.ALWAYS);addSubtleHover(button);}
        StackPane finalHost=host;boolean[] dismissed={false};
        cancel.setOnAction(e->{if(dismissed[0])return;dismissed[0]=true;finalHost.getChildren().remove(overlay);});
        ok.setOnAction(e->{if(dismissed[0])return;dismissed[0]=true;ok.setDisable(true);finalHost.getChildren().remove(overlay);confirmed.run();});
        HBox actions=new HBox(16,cancel,ok);actions.setAlignment(Pos.CENTER);VBox.setMargin(actions,new Insets(20,0,4,0));
        VBox card=new VBox(20,brand,title,message,actions);card.setAlignment(Pos.CENTER);card.setPadding(new Insets(30,40,30,40));card.setMaxSize(600,Region.USE_PREF_SIZE);card.setStyle("-fx-background-color:white;-fx-background-radius:24;");
        overlay.getChildren().add(card);host.getChildren().add(overlay);
    }
    public static void styleDialog(Dialog<?> dialog){dialog.getDialogPane().getStylesheets().add(ScreenUtil.class.getResource("/style.css").toExternalForm());}
    public static <T> Dialog<T> styledDialog(){Dialog<T> dialog=new Dialog<>();styleDialog(dialog);return dialog;}
    public static Optional<String> prompt(String title,String label,String initial){TextInputDialog d=new TextInputDialog(initial);styleDialog(d);d.setTitle(title);d.setHeaderText(null);d.setContentText(label);return d.showAndWait();}
    public static double number(String value,String label){try{return Double.parseDouble(value.trim());}catch(Exception e){throw new IllegalArgumentException(label+" must be a valid number.");}}
    public static int whole(String value,String label){try{return Integer.parseInt(value.trim());}catch(Exception e){throw new IllegalArgumentException(label+" must be a whole number.");}}
}
