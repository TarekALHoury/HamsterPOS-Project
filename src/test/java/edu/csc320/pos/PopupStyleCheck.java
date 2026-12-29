package edu.csc320.pos;

import edu.csc320.pos.common.ScreenUtil;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

public class PopupStyleCheck {
    public static void main(String[] args) {
        Platform.startup(
                () ->
                        Platform.runLater(
                                () -> {
                                    try {
                                        StackPane root = new StackPane();
                                        Stage stage = new Stage();
                                        Scene scene = new Scene(root, 800, 600);
                                        scene.getStylesheets()
                                                .add(
                                                        ScreenUtil.class
                                                                .getResource("/style.css")
                                                                .toExternalForm());
                                        stage.setScene(scene);
                                        stage.show();
                                        for (boolean danger : new boolean[] {false, true}) {
                                            boolean[] called = {false};
                                            ScreenUtil.confirmInApp(
                                                    danger ? "Clear cart?" : "Close register?",
                                                    "Existing message",
                                                    danger ? "Clear cart" : "Close Cash",
                                                    () -> called[0] = true);
                                            root.applyCss();
                                            root.layout();
                                            String selector =
                                                    danger ? ".popup-danger" : ".popup-primary";
                                            Button action = (Button) root.lookup(selector);
                                            if (action == null
                                                    || root.lookup(".popup-brand") == null)
                                                throw new AssertionError(selector);
                                            action.fire();
                                            if (!called[0] || root.lookup(".modal-overlay") != null)
                                                throw new AssertionError("Confirmation behavior");
                                        }
                                        ScreenUtil.error("Payment failed", "Existing message");
                                        ScreenUtil.error("Payment failed", "Existing message");
                                        root.applyCss();
                                        root.layout();
                                        if (root.lookupAll(".message-popup").size() != 1
                                                || root.lookup(".popup-brand") == null)
                                            throw new AssertionError("Error popup");
                                        root.snapshot(null, null);
                                        ((Button) root.lookup(".popup-primary")).fire();
                                        if (root.lookup(".modal-overlay") != null)
                                            throw new AssertionError("Error dismiss");
                                        stage.close();
                                        Platform.exit();
                                        System.out.println(
                                                "PASS: normal purple and destructive red shared"
                                                        + " confirmations");
                                    } catch (Throwable ex) {
                                        ex.printStackTrace();
                                        System.exit(1);
                                    }
                                }));
    }
}
