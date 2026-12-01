package edu.csc320.pos;

import javafx.application.Application;
import javafx.animation.PauseTransition;
import javafx.scene.Parent;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.VBox;
import javafx.scene.layout.StackPane;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.stage.Stage;
import javafx.util.Duration;
import static edu.csc320.pos.Models.*;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

/** Manual visual-QA utility. Writes two real JavaFX renders into target/. */
public class UiSnapshot {
  public static class SnapshotApp extends Application {
    private Database database;

    @Override public void start(Stage stage) throws Exception {
        database = new Database(); database.initialize();
        AppState app = new AppState(stage, database);
        app.setUser(database.authenticate("1234")); app.startOrder(null);
        render(stage, app, 1440, 900, "target/sales-1440x900.png");
        render(stage, app, 1280, 800, "target/sales-1280x800.png");
        renderPage(stage,new ProductsPage(app).view(),1280,800,"target/products-1280x800.png");
        renderPage(stage,new CategoriesPage(app).view(),1280,800,"target/categories-1280x800.png");
        render(stage,app,1280,800,"target/sales-1280x800.png");
        captureMenu(stage, "target/sales-menu-contrast.png");
        verifyDrawerNavigation(stage,app);
        app.setUser(database.authenticate("1234"));app.startOrder(null);app.showSales();
        verifyInteractions(stage, app);
        verifyTableAnimations(stage,app,()->{database.close();stage.close();});
    }

    private void render(Stage stage, AppState app, int width, int height, String path) throws Exception {
        renderPage(stage,new SalesPage(app).view(),width,height,path);
    }

    private void renderPage(Stage stage,Parent root,int width,int height,String path)throws Exception{
        StackPane frame=new StackPane(root);frame.getStyleClass().add("app-frame");Scene scene = new Scene(frame, width, height);
        scene.getStylesheets().add(Main.class.getResource("/style.css").toExternalForm());
        stage.setScene(scene); stage.sizeToScene(); stage.show(); root.applyCss(); root.layout();
        write(root.snapshot(null, null), path);
    }

    private void captureMenu(Stage stage, String path) throws Exception {
        Parent root=stage.getScene().getRoot();Button menu=(Button)root.lookup(".menu-button");menu.fire();root.applyCss();Parent drawer=(Parent)root.lookup(".nav-drawer");drawer.setTranslateX(0);Node scrim=root.lookup(".drawer-scrim");scrim.setOpacity(1);drawer.applyCss();drawer.layout();write(drawer.snapshot(null,null),path);write(root.snapshot(null,null),"target/sales-menu-in-app.png");((StackPane)root).getChildren().remove(root.lookup(".drawer-overlay"));
    }

    private void verifyDrawerNavigation(Stage stage,AppState app){
        String[][] destinations={{"Sales","Tables"},{"Edit Sales","Edit Sales"},{"Close Cash","Close Cash"},{"Stock","Stock"},{"Reports","Reports"},{"Maintenance / Configuration","Settings"},{"Logout","Login"}};
        for(String[] destination:destinations){Button menu=(Button)stage.getScene().getRoot().lookup(".menu-button");if(menu==null)throw new IllegalStateException("Drawer button missing before "+destination[0]);menu.fire();Button item=stage.getScene().getRoot().lookupAll(".drawer-item").stream().filter(n->n instanceof Button b&&b.getText().contains(destination[0])).map(n->(Button)n).findFirst().orElseThrow();item.fire();if(!stage.getTitle().endsWith(destination[1]))throw new IllegalStateException(destination[0]+" navigation failed: "+stage.getTitle());}
        System.out.println("All seven drawer destinations passed");
    }

    private void verifyInteractions(Stage stage, AppState app) {
        Parent root=stage.getScene().getRoot();Button burgers=root.lookupAll(".catalog-category").stream().filter(n->n instanceof Button b&&b.getText().equals("BURGERS")).map(n->(Button)n).findFirst().orElseThrow();burgers.fire();
        if(root.lookupAll(".product-card").isEmpty())throw new IllegalStateException("Category switching did not load products");
        Button all=root.lookupAll(".catalog-category").stream().filter(n->n instanceof Button b&&b.getText().equals("ALL ITEMS")).map(n->(Button)n).findFirst().orElseThrow();all.fire();
        Node fattoush=root.lookupAll(".product-card").stream().filter(n->containsLabel(n,"Fattoush")).findFirst().orElseThrow();fattoush.fireEvent(new MouseEvent(MouseEvent.MOUSE_CLICKED,0,0,0,0,MouseButton.PRIMARY,1,false,false,false,false,true,false,false,true,false,false,null));
        if(app.cart().size()!=1)throw new IllegalStateException("Product selection did not update the cart");
        Button plus=root.lookupAll(".button").stream().filter(n->n instanceof Button b&&b.getText().equals("+")).map(n->(Button)n).findFirst().orElseThrow();plus.fire();
        if(app.cart().get(0).quantity()!=2)throw new IllegalStateException("Quantity adjustment failed");
        Button floor=root.lookupAll(".button").stream().filter(n->n instanceof Button b&&b.getText().contains("FLOOR")).map(n->(Button)n).findFirst().orElseThrow();floor.fire();
        if(stage.getScene().getRoot().lookup(".table-card")==null)throw new IllegalStateException("Floor navigation failed");
        System.out.println("UI interactions passed");
    }

    private void verifyTableAnimations(Stage stage,AppState app,Runnable done){
        Parent root=stage.getScene().getRoot();Node available=root.lookup(".table-card");if(available==null)throw new IllegalStateException("No table card rendered");
        VBox occupied=new VBox();occupied.getStyleClass().addAll("table-card","table-card-occupied");occupied.setUserData(available.getUserData());new TablesPage(app).addTableHoverAnimation(occupied);
        available.fireEvent(mouse(MouseEvent.MOUSE_ENTERED,MouseButton.NONE,false));occupied.fireEvent(mouse(MouseEvent.MOUSE_ENTERED,MouseButton.NONE,false));
        PauseTransition hoverWait=new PauseTransition(Duration.millis(220));hoverWait.setOnFinished(e->{
            if(Math.abs(available.getScaleX()-1.04)>.01||Math.abs(occupied.getScaleX()-1.04)>.01||!occupied.getStyleClass().contains("table-card-occupied"))throw new IllegalStateException("Available/occupied hover animation failed");
            available.fireEvent(mouse(MouseEvent.MOUSE_EXITED,MouseButton.NONE,false));occupied.fireEvent(mouse(MouseEvent.MOUSE_EXITED,MouseButton.NONE,false));
            PauseTransition exitWait=new PauseTransition(Duration.millis(220));exitWait.setOnFinished(exit->{
                if(Math.abs(available.getScaleX()-1)>.01||Math.abs(occupied.getScaleX()-1)>.01)throw new IllegalStateException("Table card did not return to normal scale");
                var floors=root.lookupAll(".floor-button").stream().filter(n->n instanceof ToggleButton).map(n->(ToggleButton)n).toList();if(floors.size()>1){floors.get(1).fire();if(!floors.get(1).isSelected())throw new IllegalStateException("Floor switching failed");}
                Node card=root.lookup(".table-card");DiningTable expected=(DiningTable)card.getUserData();card.fireEvent(mouse(MouseEvent.MOUSE_PRESSED,MouseButton.PRIMARY,true));card.fireEvent(mouse(MouseEvent.MOUSE_PRESSED,MouseButton.PRIMARY,true));card.fireEvent(mouse(MouseEvent.MOUSE_RELEASED,MouseButton.PRIMARY,false));card.fireEvent(mouse(MouseEvent.MOUSE_RELEASED,MouseButton.PRIMARY,false));
                PauseTransition clickWait=new PauseTransition(Duration.millis(130));clickWait.setOnFinished(click->{if(app.table()==null||app.table().id()!=expected.id()||stage.getScene().getRoot().lookup(".product-card")==null)throw new IllegalStateException("Guarded table click navigation failed");System.out.println("Table hover, exit, occupied styling, floor switch, and guarded click passed");done.run();});clickWait.play();
            });exitWait.play();
        });hoverWait.play();
    }

    private MouseEvent mouse(javafx.event.EventType<MouseEvent> type,MouseButton button,boolean primaryDown){return new MouseEvent(type,0,0,0,0,button,1,false,false,false,false,primaryDown,false,false,true,false,false,null);}

    private boolean containsLabel(Node node,String text){if(node instanceof Label l&&l.getText().equals(text))return true;if(node instanceof Parent p)for(Node child:p.getChildrenUnmodifiable())if(containsLabel(child,text))return true;return false;}

    private void write(WritableImage image,String path) throws Exception {
        int w=(int)image.getWidth(), h=(int)image.getHeight();int[] pixels=new int[w*h];
        image.getPixelReader().getPixels(0,0,w,h, PixelFormat.getIntArgbInstance(),pixels,0,w);
        BufferedImage buffered=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);buffered.setRGB(0,0,w,h,pixels,0,w);
        ImageIO.write(buffered,"png",new File(path));
    }

  }
  public static void main(String[] args) { Application.launch(SnapshotApp.class, args); }
}
