package edu.csc320.pos.stock;

import static edu.csc320.pos.stock.CustomizationStore.*;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.ScreenUtil;
import edu.csc320.pos.common.SectionNavigation;

import javafx.geometry.Insets;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import java.util.*;

/**
 * Stock > Add-ons & Options: groups such as Size or Extras, their options and prices, and which
 * products offer them.
 */
public class AddOnsPage {
    private final AppState app;
    private final CustomizationStore store;
    private final VBox rows = new VBox(10);
    private final TextField search = new TextField();

    /** Keeps the app state and option data. */
    public AddOnsPage(AppState app) {
        this.app = app;
        store = new CustomizationStore(app.db());
    }

    /** Builds the screen. */
    public Parent view() {
        search.setPromptText("Search customization groups…");
        search.textProperty().addListener((o, a, b) -> load());
        Button create = ScreenUtil.primary("Create Group");
        create.setOnAction(e -> edit(null));
        HBox toolbar = new HBox(12, search, create);
        HBox.setHgrow(search, Priority.ALWAYS);
        ScrollPane scroll = new ScrollPane(rows);
        scroll.setFitToWidth(true);
        VBox body = new VBox(16, ScreenUtil.heading("Customization groups"), toolbar, scroll);
        body.setPadding(new Insets(18));
        VBox.setVgrow(scroll, Priority.ALWAYS);
        load();
        return SectionNavigation.stock(app, "Add-ons & Options", body);
    }

    /** Lists the groups that match the search. */
    private void load() {
        rows.getChildren().clear();
        for (Group group : store.groups()) {
            if (!group.name().toLowerCase().contains(search.getText().toLowerCase())) continue;
            Label name = ScreenUtil.heading(group.name());
            Label detail =
                    new Label(
                            (group.single() ? "Single Choice" : "Multiple Choice")
                                    + " · "
                                    + (group.required() ? "Required" : "Optional")
                                    + " · "
                                    + store.options(group.name()).size()
                                    + " options");
            Button edit = new Button("Edit"), delete = new Button("Delete");
            edit.setOnAction(e -> edit(group));
            delete.setOnAction(
                    e ->
                            ScreenUtil.confirmInApp(
                                    "Delete group?",
                                    "Products will no longer use this group. Saved receipt names"
                                            + " and prices are preserved.",
                                    "Delete",
                                    () -> {
                                        store.delete(group.name());
                                        load();
                                    }));
            Region gap = new Region();
            HBox.setHgrow(gap, Priority.ALWAYS);
            HBox line = new HBox(12, new VBox(5, name, detail), gap, edit, delete);
            line.getStyleClass().add("card");
            line.setPadding(new Insets(16));
            rows.getChildren().add(line);
        }
    }

    /** Popup to create or edit a group and its options. */
    private void edit(Group original) {
        StackPane host = (StackPane) rows.getScene().getRoot(), overlay = new StackPane();
        overlay.getStyleClass().add("modal-overlay");
        TextField name = new TextField(original == null ? "" : original.name());
        name.setPromptText("e.g. Size, Extras, Sauces");
        boolean startSingle = original == null || original.single();
        ToggleButton single = choice("Single choice", "Pick only one, like a size"),
                multiple = choice("Multiple choice", "Pick several, like extra toppings");
        ToggleGroup type = new ToggleGroup();
        single.setToggleGroup(type);
        multiple.setToggleGroup(type);
        type.selectToggle(startSingle ? single : multiple);
        type.selectedToggleProperty()
                .addListener(
                        (o, a, b) -> {
                            if (b == null) type.selectToggle(a);
                        });
        HBox types = new HBox(12, single, multiple);
        HBox.setHgrow(single, Priority.ALWAYS);
        HBox.setHgrow(multiple, Priority.ALWAYS);
        TextArea description = new TextArea(original == null ? "" : original.description());
        description.setPrefRowCount(2);
        description.setWrapText(true);
        description.setPromptText("Optional. Shown to the cashier under the group name.");
        description.setMinHeight(64);
        CheckBox required = new CheckBox();
        required.setSelected(original != null && original.required());
        required.setAccessibleText("Required selection");
        Label requiredTitle = new Label("Required"),
                requiredHint = new Label("The item can't be added until a choice is made");
        requiredTitle.getStyleClass().add("choice-title");
        requiredHint.getStyleClass().add("choice-hint");
        Region requiredGap = new Region();
        HBox.setHgrow(requiredGap, Priority.ALWAYS);
        HBox requiredRow =
                new HBox(12, new VBox(2, requiredTitle, requiredHint), requiredGap, required);
        requiredRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        requiredRow.getStyleClass().add("setting-row");
        requiredRow.setOnMouseClicked(e -> required.fire());
        required.setOnMouseClicked(javafx.event.Event::consume);
        VBox details =
                new VBox(
                        8,
                        field("Group name *"),
                        name,
                        field("How many can be chosen? *"),
                        types,
                        field("Description"),
                        description,
                        requiredRow);
        VBox optionRows = new VBox(10);
        List<OptionEditor> editors = new ArrayList<>();
        Runnable add = () -> addOption(optionRows, editors, null);
        if (original != null)
            for (Option o : store.options(original.name())) addOption(optionRows, editors, o);
        else add.run();
        Button addOption = new Button("+ Add Option");
        addOption.getStyleClass().add("add-option-button");
        addOption.setMaxWidth(Double.MAX_VALUE);
        addOption.setOnAction(e -> add.run());
        Set<Integer> assigned =
                original == null ? new HashSet<>() : store.assigned(original.name());
        VBox options = new VBox(14, optionRows, addOption);
        options.setPadding(new Insets(2, 8, 2, 2));
        Label one = new Label("1"), two = new Label("2");
        one.getStyleClass().addAll("wizard-step", "active");
        two.getStyleClass().add("wizard-step");
        Separator connection = new Separator();
        connection.setPrefWidth(50);
        HBox steps =
                new HBox(
                        10, one, new Label("Group Details"), connection, two, new Label("Options"));
        steps.setAlignment(javafx.geometry.Pos.CENTER);
        ScrollPane scroll = new ScrollPane(options);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("options-scroll");
        ScrollPane detailsScroll = new ScrollPane(details);
        detailsScroll.setFitToWidth(true);
        detailsScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        detailsScroll.getStyleClass().add("options-scroll");
        StackPane content = new StackPane(detailsScroll);
        Button cancel = new Button("Cancel"),
                back = new Button("Back"),
                next = ScreenUtil.primary("Next"),
                save = ScreenUtil.primary("Save Group");
        back.setVisible(false);
        back.setManaged(false);
        save.setVisible(false);
        save.setManaged(false);
        Runnable first =
                () -> {
                    content.getChildren().setAll(detailsScroll);
                    one.setText("1");
                    one.getStyleClass().setAll("wizard-step", "active");
                    two.getStyleClass().setAll("wizard-step");
                    next.setVisible(true);
                    next.setManaged(true);
                    save.setVisible(false);
                    save.setManaged(false);
                    back.setVisible(false);
                    back.setManaged(false);
                };
        next.setOnAction(
                e -> {
                    if (name.getText().isBlank()) {
                        ScreenUtil.error("Missing details", "Enter a group name.");
                        return;
                    }
                    content.getChildren().setAll(scroll);
                    one.setText("✓");
                    one.getStyleClass().setAll("wizard-step", "complete");
                    two.getStyleClass().setAll("wizard-step", "active");
                    next.setVisible(false);
                    next.setManaged(false);
                    save.setVisible(true);
                    save.setManaged(true);
                    back.setVisible(true);
                    back.setManaged(true);
                    javafx.animation.FadeTransition fade =
                            new javafx.animation.FadeTransition(
                                    javafx.util.Duration.millis(180), options);
                    fade.setFromValue(.4);
                    fade.setToValue(1);
                    fade.play();
                });
        back.setOnAction(e -> first.run());
        cancel.setOnAction(e -> host.getChildren().remove(overlay));
        save.setOnAction(
                e -> {
                    try {
                        List<Option> values = new ArrayList<>();
                        for (OptionEditor editor : editors)
                            values.add(
                                    new Option(
                                            editor.name.getText().trim(),
                                            editor.price.getText().isBlank()
                                                    ? 0
                                                    : Double.parseDouble(editor.price.getText()),
                                            editor.description.getText().trim()));
                        store.save(
                                original == null ? null : original.name(),
                                new Group(
                                        name.getText().trim(),
                                        single.isSelected(),
                                        description.getText().trim(),
                                        required.isSelected()),
                                values,
                                assigned);
                        host.getChildren().remove(overlay);
                        load();
                    } catch (Exception ex) {
                        ScreenUtil.error("Could not save group", ex.getMessage());
                    }
                });
        Region footerGap = new Region();
        HBox.setHgrow(footerGap, Priority.ALWAYS);
        HBox footer = new HBox(10, cancel, back, footerGap, next, save);
        Label subtitle =
                new Label("A set of choices you can attach to products on the Products page.");
        subtitle.getStyleClass().add("choice-hint");
        Button close = new Button("\u00d7");
        close.getStyleClass().add("dialog-close");
        close.setAccessibleText("Close");
        close.setOnAction(e -> host.getChildren().remove(overlay));
        Region headerGap = new Region();
        HBox.setHgrow(headerGap, Priority.ALWAYS);
        HBox header =
                new HBox(
                        12,
                        new VBox(
                                3,
                                ScreenUtil.heading(
                                        original == null
                                                ? "Create customization group"
                                                : "Edit customization group"),
                                subtitle),
                        headerGap,
                        close);
        for (Button button : new Button[] {cancel, back, next, save}) {
            button.setMinWidth(130);
            button.setMinHeight(44);
        }
        VBox card = ScreenUtil.card(header, steps, content, footer);
        card.getStyleClass().add("customization-dialog");
        card.setMaxSize(720, 640);
        card.setPrefSize(720, 640);
        VBox.setVgrow(content, Priority.ALWAYS);
        StackPane.setMargin(card, new Insets(24));
        overlay.getChildren().add(card);
        host.getChildren().add(overlay);
    }

    /** A small form label. */
    private Label field(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("form-label");
        VBox.setMargin(label, new Insets(6, 0, 0, 0));
        return label;
    }

    /** A large selectable card, such as "Pick one" or "Pick many". */
    private ToggleButton choice(String title, String hint) {
        Label name = new Label(title), detail = new Label(hint);
        name.getStyleClass().add("choice-title");
        detail.getStyleClass().add("choice-hint");
        ToggleButton button = new ToggleButton();
        button.setGraphic(new VBox(3, name, detail));
        button.setAccessibleText(title);
        button.getStyleClass().add("choice-card");
        button.setMaxWidth(Double.MAX_VALUE);
        button.setPrefWidth(300);
        button.setMinHeight(72);
        button.setPrefHeight(72);
        button.setMaxHeight(72);
        return button;
    }

    /** The inputs of one option row. */
    private record OptionEditor(TextField name, TextField price, TextField description) {}

    /** Adds an option row to the popup. */
    private void addOption(VBox rows, List<OptionEditor> editors, Option value) {
        TextField name = new TextField(value == null ? "" : value.name());
        TextField price =
                new TextField(value == null ? "" : String.format(Locale.US, "%.2f", value.price()));
        TextField description = new TextField(value == null ? "" : value.description());
        price.setPromptText("0.00");
        name.setPromptText("e.g. Extra cheese");
        description.setPromptText("Optional description");
        price.setTextFormatter(
                new TextFormatter<String>(
                        change ->
                                change.getControlNewText().matches("[0-9]{0,9}([.][0-9]{0,2})?")
                                        ? change
                                        : null));
        price.focusedProperty()
                .addListener(
                        (o, a, focused) -> {
                            if (focused)
                                javafx.application.Platform.runLater(
                                        () -> {
                                            if (price.isFocused()) price.selectAll();
                                        });
                        });
        Label number = new Label();
        number.getStyleClass().add("option-card-heading");
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        Button remove = new Button();
        remove.getStyleClass().add("option-delete");
        javafx.scene.shape.SVGPath bin = new javafx.scene.shape.SVGPath();
        bin.setContent("M3 5 H19 M7 5 V2 H15 V5 M5 5 L6 20 H16 L17 5 M9 8 V17 M13 8 V17");
        bin.getStyleClass().add("section-icon");
        remove.setGraphic(bin);
        remove.setAccessibleText("Delete option");
        HBox header = new HBox(number, gap, remove);
        header.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        GridPane fields = new GridPane();
        fields.setHgap(12);
        ColumnConstraints nameColumn = new ColumnConstraints();
        nameColumn.setPercentWidth(70);
        ColumnConstraints priceColumn = new ColumnConstraints();
        priceColumn.setPercentWidth(30);
        fields.getColumnConstraints().addAll(nameColumn, priceColumn);
        fields.add(new VBox(6, new Label("Name *"), name), 0, 0);
        fields.add(new VBox(6, new Label("Price Modifier (USD)"), price), 1, 0);
        VBox row = new VBox(12, header, fields, new VBox(6, new Label("Description"), description));
        row.getStyleClass().add("option-editor-card");
        OptionEditor editor = new OptionEditor(name, price, description);
        editors.add(editor);
        remove.setOnAction(
                e -> {
                    editors.remove(editor);
                    rows.getChildren().remove(row);
                    renumber(rows);
                });
        rows.getChildren().add(row);
        renumber(rows);
    }

    /** Updates "Option 1, 2, 3" after a row is removed. */
    private void renumber(VBox rows) {
        for (int i = 0; i < rows.getChildren().size(); i++) {
            VBox row = (VBox) rows.getChildren().get(i);
            HBox header = (HBox) row.getChildren().get(0);
            ((Label) header.getChildren().get(0)).setText("Option " + (i + 1));
        }
    }
}
