package edu.csc320.pos.stock;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.ScreenUtil;
import edu.csc320.pos.common.SectionNavigation;

import javafx.collections.*;
import javafx.geometry.*;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.*;

/** Stock > Categories: add, rename, reorder and delete categories. */
public class CategoriesPage {
    private final AppState app;
    private final ListView<Category> list = new ListView<>();
    private final TextField search = new TextField(),
            name = new TextField(),
            displayOrder = new TextField();
    private Category selected;

    /** Keeps the app state. */
    public CategoriesPage(AppState app) {
        this.app = app;
    }

    /** Builds the list and form. */
    public Parent view() {
        search.setPromptText("Search categories...");
        search.getStyleClass().add("management-search");
        search.textProperty().addListener((o, a, b) -> load(null));
        list.getStyleClass().add("management-list");
        list.setCellFactory(
                v ->
                        new ListCell<>() {
                            @Override
                            protected void updateItem(Category c, boolean empty) {
                                super.updateItem(c, empty);
                                if (empty || c == null) {
                                    setGraphic(null);
                                    return;
                                }
                                Label title = new Label(c.name());
                                title.getStyleClass().add("management-row-title");
                                Label order = new Label("Display order  " + c.displayOrder());
                                order.getStyleClass().add("management-row-meta");
                                VBox text = new VBox(4, title, order);
                                HBox row = new HBox(text);
                                row.getStyleClass().add("management-row");
                                setGraphic(row);
                            }
                        });
        list.getSelectionModel()
                .selectedItemProperty()
                .addListener(
                        (o, a, c) -> {
                            if (c != null) fill(c);
                        });
        Button create = ScreenUtil.primary("＋  New Category");
        create.setOnAction(e -> newCategory());
        Label title = ScreenUtil.heading("Categories");
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox leftHeader = new HBox(10, title, gap, create);
        leftHeader.setAlignment(Pos.CENTER_LEFT);
        VBox left = new VBox(14, leftHeader, search, list);
        left.getStyleClass().add("management-left");
        left.setPrefWidth(410);
        left.setMinWidth(340);
        VBox.setVgrow(list, Priority.ALWAYS);
        name.setPromptText("Category name");
        displayOrder.setPromptText("Positive integer");
        GridPane grid = new GridPane();
        grid.setHgap(16);
        grid.setVgap(14);
        ColumnConstraints labels = new ColumnConstraints(130);
        ColumnConstraints fields = new ColumnConstraints();
        fields.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().addAll(labels, fields);
        addField(grid, 0, "Category Name *", name);
        addField(grid, 1, "Display Order *", displayOrder);
        Button delete = new Button();
        javafx.scene.shape.SVGPath bin = new javafx.scene.shape.SVGPath();
        bin.setContent("M3 5 H19 M7 5 V2 H15 V5 M5 5 L6 20 H16 L17 5 M9 8 V17 M13 8 V17");
        bin.getStyleClass().add("trash-icon");
        delete.setGraphic(bin);
        delete.getStyleClass().add("product-delete");
        delete.setAccessibleText("Delete category");
        delete.setTooltip(new Tooltip("Delete category"));
        delete.disableProperty().bind(list.getSelectionModel().selectedItemProperty().isNull());
        delete.setOnAction(e -> delete());
        ScreenUtil.addSubtleHover(delete);
        Button cancel = new Button("Cancel");
        cancel.setOnAction(e -> cancel());
        ScreenUtil.addSubtleHover(cancel);
        Button save = ScreenUtil.primary("Save Category");
        save.setOnAction(e -> save());
        Region actionGap = new Region();
        HBox.setHgrow(actionGap, Priority.ALWAYS);
        HBox actions = new HBox(10, actionGap, cancel, save);
        actions.setAlignment(Pos.CENTER_RIGHT);
        Region titleGap = new Region();
        HBox.setHgrow(titleGap, Priority.ALWAYS);
        HBox formTitle = new HBox(10, ScreenUtil.heading("Category Details"), titleGap, delete);
        formTitle.setAlignment(Pos.CENTER_LEFT);
        VBox form = new VBox(20, formTitle, new Separator(), grid, actions);
        form.getStyleClass().add("management-form");
        form.setMaxWidth(720);
        StackPane right = new StackPane(form);
        right.setPadding(new Insets(20));
        right.setAlignment(Pos.TOP_CENTER);
        SplitPane split = new SplitPane(left, right);
        split.setDividerPositions(.32);
        split.getStyleClass().add("management-split");
        VBox body = new VBox(10, split);
        body.setPadding(new Insets(16));
        VBox.setVgrow(split, Priority.ALWAYS);
        load(null);
        newCategory();
        return SectionNavigation.stock(app, "Categories", body);
    }

    /** Puts a label and input on one row of the form. */
    private void addField(GridPane grid, int row, String text, Control control) {
        Label label = new Label(text);
        label.getStyleClass().add("form-label");
        control.setMaxWidth(Double.MAX_VALUE);
        grid.add(label, 0, row);
        grid.add(control, 1, row);
    }

    /** Fills the list and optionally selects a category. */
    private void load(Integer id) {
        String q = search.getText() == null ? "" : search.getText().toLowerCase();
        list.setItems(
                FXCollections.observableArrayList(
                        app.db().categoryData().categories(false).stream()
                                .filter(c -> c.name().toLowerCase().contains(q))
                                .toList()));
        if (id != null)
            list.getItems().stream()
                    .filter(c -> c.id() == id)
                    .findFirst()
                    .ifPresent(c -> list.getSelectionModel().select(c));
    }

    /** Empties the form for a new category. */
    private void newCategory() {
        list.getSelectionModel().clearSelection();
        selected = null;
        name.clear();
        displayOrder.setText(String.valueOf(app.db().categoryData().nextCategoryOrder()));
        name.requestFocus();
    }

    /** Shows the selected category. */
    private void fill(Category c) {
        selected = c;
        name.setText(c.name());
        displayOrder.setText(String.valueOf(c.displayOrder()));
    }

    /** Undoes changes in the form. */
    private void cancel() {
        if (selected == null) newCategory();
        else
            fill(
                    app.db().categoryData().categories(false).stream()
                            .filter(c -> c.id() == selected.id())
                            .findFirst()
                            .orElse(selected));
    }

    /** Checks and saves the category. */
    private void save() {
        try {
            if (name.getText().isBlank())
                throw new IllegalArgumentException("Category name is required.");
            int order = ScreenUtil.whole(displayOrder.getText(), "Display order");
            if (order < 1) throw new IllegalArgumentException("Display order must be positive.");
            Integer id = selected == null ? null : selected.id();
            app.db().categoryData().saveCategory(id, name.getText(), order);
            Integer savedId = id;
            if (savedId == null)
                savedId =
                        app.db().categoryData().categories(false).stream()
                                .filter(c -> c.name().equalsIgnoreCase(name.getText().trim()))
                                .map(Category::id)
                                .findFirst()
                                .orElse(null);
            load(savedId);
            ScreenUtil.info("Saved", "Category saved.");
        } catch (Exception e) {
            ScreenUtil.error("Could not save category", e.getMessage());
        }
    }

    /** Deletes after confirmation (only if no product uses it). */
    private void delete() {
        if (selected == null) {
            ScreenUtil.error("No category selected", "Select a category first.");
            return;
        }
        Category target = selected;
        ScreenUtil.confirmInApp(
                "Delete category?",
                "Delete " + target.name() + "? Categories containing products cannot be deleted.",
                "Delete",
                () -> {
                    try {
                        app.db().categoryData().deleteCategory(target.id());
                        load(null);
                        newCategory();
                    } catch (Exception e) {
                        ScreenUtil.error("Could not delete category", e.getMessage());
                    }
                });
    }
}
