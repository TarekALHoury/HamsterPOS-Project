package edu.csc320.pos;

import javafx.animation.Interpolator;
import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.animation.TranslateTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.*;
import javafx.util.Duration;
import java.util.Optional;

/** Small reusable UI helpers; screen-specific behavior stays in each page. */
public final class ScreenUtil {
    private ScreenUtil() {}
    public static BorderPane shell(AppState app,String title,Node content){
        BorderPane root=new BorderPane();root.getStyleClass().add("app-root");root.setTop(header(app,title));root.setCenter(content);return root;
    }
    public static HBox header(AppState app,String title){
        Label brand=new Label("HAMSTER POS");brand.getStyleClass().add("brand");Label page=new Label(title);page.getStyleClass().add("page-title");
        Region gap=new Region();HBox.setHgrow(gap,Priority.ALWAYS);Label user=new Label(app.user()==null?"":app.user().name());
        Button menu=mainMenu(app,title);
        HBox h=new HBox(18,menu,brand,page,gap,user);h.setAlignment(Pos.CENTER_LEFT);h.getStyleClass().add("header");return h;
    }
    public static Button mainMenu(AppState app){return mainMenu(app,"");}
    public static Button mainMenu(AppState app,String currentPage){Button menu=new Button("•••");menu.getStyleClass().add("menu-button");addSubtleHover(menu);menu.setOnAction(e->showNavigationDrawer(menu,app,currentPage));return menu;}
    private static void showNavigationDrawer(Button owner,AppState app,String currentPage){
        if(owner.getScene()==null||!(owner.getScene().getRoot() instanceof StackPane host))return;
        Node existing=host.lookup(".drawer-overlay");if(existing!=null){host.getChildren().remove(existing);return;}
        StackPane overlay=new StackPane();overlay.getStyleClass().add("drawer-overlay");Region scrim=new Region();scrim.getStyleClass().add("drawer-scrim");
        Label title=new Label("HAMSTER POS");title.getStyleClass().add("drawer-brand");Button close=new Button("×");close.getStyleClass().add("drawer-close");Region gap=new Region();HBox.setHgrow(gap,Priority.ALWAYS);HBox top=new HBox(8,title,gap,close);top.setAlignment(Pos.CENTER_LEFT);
        VBox drawer=new VBox(4);drawer.getStyleClass().add("nav-drawer");drawer.setMinWidth(300);drawer.setMaxWidth(300);StackPane.setAlignment(drawer,Pos.TOP_LEFT);StackPane.setMargin(drawer,new Insets(52,0,0,8));
        Runnable dismiss=()->closeNavigationDrawer(host,overlay,drawer,scrim);close.setOnAction(e->dismiss.run());scrim.setOnMouseClicked(e->dismiss.run());
        drawer.getChildren().addAll(top,section("REGISTER"),drawerItem("▣","Sales",currentPage,dismiss,app::showTables),drawerItem("✎","Edit Sales",currentPage,dismiss,()->app.show(new EditSalesPage(app).view(),"Edit Sales")),drawerItem("▤","Close Cash",currentPage,dismiss,()->app.show(new CloseCashPage(app).view(),"Close Cash")),section("ADMINISTRATION"),drawerItem("▦","Stock",currentPage,dismiss,()->app.show(new StockPage(app).view(),"Stock")),drawerItem("▥","Reports",currentPage,dismiss,()->app.show(new ReportsPage(app).view(),"Reports")),section("SYSTEM"),drawerItem("⚙","Maintenance / Configuration",currentPage,dismiss,()->app.show(new SettingsPage(app).view(),"Settings")),drawerItem("↪","Logout",currentPage,dismiss,()->{app.clearOrder();app.setUser(null);app.showLogin();}));
        overlay.getChildren().addAll(scrim,drawer);host.getChildren().add(overlay);drawer.setTranslateX(-320);scrim.setOpacity(0);TranslateTransition slide=new TranslateTransition(Duration.millis(180),drawer);slide.setToX(0);slide.setInterpolator(Interpolator.EASE_OUT);FadeTransition fade=new FadeTransition(Duration.millis(160),scrim);fade.setToValue(1);new ParallelTransition(slide,fade).play();
    }
    private static void closeNavigationDrawer(StackPane host,StackPane overlay,VBox drawer,Region scrim){TranslateTransition slide=new TranslateTransition(Duration.millis(150),drawer);slide.setToX(-320);slide.setInterpolator(Interpolator.EASE_IN);FadeTransition fade=new FadeTransition(Duration.millis(130),scrim);fade.setToValue(0);ParallelTransition close=new ParallelTransition(slide,fade);close.setOnFinished(e->host.getChildren().remove(overlay));close.play();}
    private static Label section(String text){Label label=new Label(text);label.setMaxWidth(Double.MAX_VALUE);label.getStyleClass().add("drawer-section");return label;}
    private static Button drawerItem(String icon,String text,String current,Runnable dismiss,Runnable run){Button button=new Button(icon+"   "+text);button.setMaxWidth(Double.MAX_VALUE);button.getStyleClass().add("drawer-item");boolean selected=current.equalsIgnoreCase(text)||(text.equals("Sales")&&current.equalsIgnoreCase("Tables"))||(text.equals("Maintenance / Configuration")&&current.equalsIgnoreCase("Settings"))||(text.equals("Stock")&&java.util.Set.of("Products","Categories","Add-ons","Inventory").contains(current));if(selected)button.getStyleClass().add("drawer-current");button.setOnAction(e->{dismiss.run();run.run();});addSubtleHover(button);return button;}
    public static VBox card(Node... nodes){VBox box=new VBox(12,nodes);box.setPadding(new Insets(18));box.getStyleClass().add("card");return box;}
    public static Label heading(String value){Label l=new Label(value);l.getStyleClass().add("section-title");return l;}
    public static Button primary(String text){Button b=new Button(text);b.getStyleClass().add("primary-button");addSubtleHover(b);return b;}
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
    public static Optional<String> prompt(String title,String label,String initial){TextInputDialog d=new TextInputDialog(initial);d.setTitle(title);d.setHeaderText(null);d.setContentText(label);return d.showAndWait();}
    public static double number(String value,String label){try{return Double.parseDouble(value.trim());}catch(Exception e){throw new IllegalArgumentException(label+" must be a valid number.");}}
    public static int whole(String value,String label){try{return Integer.parseInt(value.trim());}catch(Exception e){throw new IllegalArgumentException(label+" must be a whole number.");}}
}
