package edu.csc320.pos.sales;

import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;

/** A tappable card for one option, with its name and extra price. */
public final class CustomizationOptionCard extends ToggleButton {
    /** Builds the card. */
    public CustomizationOptionCard(String name, String price) {
        Label title = new Label(name);
        title.setWrapText(true);
        title.setAlignment(Pos.CENTER);
        title.getStyleClass().add("custom-option-name");
        Label amount = new Label(price);
        amount.getStyleClass().add("custom-option-price");
        StackPane face = new StackPane(title, amount);
        StackPane.setAlignment(amount, Pos.BOTTOM_RIGHT);
        face.setPrefSize(250, 128);
        face.setMinSize(190, 110);
        setGraphic(face);
        setPrefSize(280, 154);
        setMinSize(220, 140);
        face.prefWidthProperty().bind(widthProperty().subtract(26));
        face.setMinWidth(0);
        getStyleClass().add("custom-option");
        setAccessibleText(name + " " + price);
    }
}
