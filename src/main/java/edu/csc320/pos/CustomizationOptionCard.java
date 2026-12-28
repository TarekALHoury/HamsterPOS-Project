package edu.csc320.pos;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;

/** Touch-friendly selection tile shared by single and multiple choice groups. */
public final class CustomizationOptionCard extends ToggleButton {
    public CustomizationOptionCard(String name,String price){
        Label title=new Label(name);title.setWrapText(true);title.setAlignment(Pos.CENTER);
        title.getStyleClass().add("custom-option-name");
        Label amount=new Label(price);amount.getStyleClass().add("custom-option-price");
        StackPane face=new StackPane(title,amount);StackPane.setAlignment(amount,Pos.BOTTOM_RIGHT);
        face.setPrefSize(190,104);face.setMinSize(130,88);
        setGraphic(face);setPrefSize(220,130);setMinSize(160,120);
        getStyleClass().add("custom-option");setAccessibleText(name+" "+price);
    }
}
