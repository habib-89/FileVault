package com.filevault.client;

import com.filevault.client.NetworkManager.RemoteException;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.Slider;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.Dragboard;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.MouseButton;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.media.MediaView;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Main screen: library navigation, file list, details panel and video player.
 *
 * <p>Every network call goes through {@link NetworkManager#async}, so the window
 * stays responsive during listings and transfers.
 */
public class DashboardController {

    private enum View { FILES, SHARED, BIN }
    private enum Tone { OK, BUSY, ERROR }

    private static final Comparator<FileItem> BY_NAME =
            Comparator.comparing(FileItem::getName, String.CASE_INSENSITIVE_ORDER);
    private static final long MAX_PREVIEW_BYTES = 8L * 1024 * 1024;
    private static final String[][] AVATAR_COLORS = {
            {"#5b7cfa", "#8b5cf6"}, {"#10b981", "#06b6d4"}, {"#f59e0b", "#ef4444"},
            {"#ec4899", "#8b5cf6"}, {"#06b6d4", "#3b82f6"}, {"#84cc16", "#10b981"}};

    // ---- sidebar ----
    @FXML private Button navFiles;
    @FXML private Button navShared;
    @FXML private Button navBin;
    @FXML private VBox adminSection;
    @FXML private Button themeButton;
    @FXML private ProgressBar storageBar;
    @FXML private Label storagePercent;
    @FXML private Label storageText;
    @FXML private StackPane avatar;
    @FXML private Label avatarLabel;
    @FXML private Label userName;
    @FXML private Label userRole;

    // ---- header / toolbar ----
    @FXML private HBox header;
    @FXML private HBox breadcrumb;
    @FXML private TextField searchField;
    @FXML private HBox toolbar;
    @FXML private Button uploadBtn;
    @FXML private Button newFolderBtn;
    @FXML private javafx.scene.control.Separator sepA;
    @FXML private Button downloadBtn;
    @FXML private Button shareBtn;
    @FXML private Button renameBtn;
    @FXML private Button moveBtn;
    @FXML private Button deleteBtn;
    @FXML private Button restoreBtn;
    @FXML private Button purgeBtn;
    @FXML private Button emptyBinBtn;
    @FXML private Button upBtn;

    // ---- transfer strip ----
    @FXML private HBox transferBar;
    @FXML private Region transferIcon;
    @FXML private Label transferTitle;
    @FXML private ProgressBar transferProgress;
    @FXML private Label transferPercent;

    // ---- file list ----
    @FXML private HBox fileView;
    @FXML private StackPane tableHost;
    @FXML private TableView<FileItem> fileTable;
    @FXML private TableColumn<FileItem, FileItem> nameColumn;
    @FXML private TableColumn<FileItem, FileItem> modifiedColumn;
    @FXML private TableColumn<FileItem, FileItem> sizeColumn;
    @FXML private VBox dropHint;

    // ---- details ----
    @FXML private ImageView imagePreview;
    @FXML private Region previewIcon;
    @FXML private ProgressIndicator previewSpinner;
    @FXML private Label detailName;
    @FXML private Label detailType;
    @FXML private VBox detailRows;

    // ---- video ----
    @FXML private VBox videoView;
    @FXML private StackPane videoStage;
    @FXML private MediaView mediaView;
    @FXML private Label videoTitle;
    @FXML private Slider seekSlider;
    @FXML private Slider volumeSlider;
    @FXML private Label timeLabel;
    @FXML private Button playBtn;
    @FXML private Button muteBtn;

    // ---- status bar / toasts ----
    @FXML private Region statusDot;
    @FXML private Label statusLabel;
    @FXML private Label countLabel;
    @FXML private Label connectionLabel;
    @FXML private VBox toastHost;

    private final ObservableList<FileItem> items = FXCollections.observableArrayList();
    private final FilteredList<FileItem> filtered = new FilteredList<>(items, i -> true);
    private final Map<String, Image> previewCache = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Image> eldest) {
            return size() > 24;
        }
    };

    private NetworkManager network;
    private String username;
    private View view = View.FILES;
    private String currentPath = "";
    private int loadToken;
    private int previewToken;
    private VideoPlayer video;
    private ContextMenu activeMenu;
    private VBox emptyTitleBox;
    private Label emptyTitle;
    private Label emptyText;
    private Region emptyIcon;

    // ======================================================== initialisation

    @FXML
    private void initialize() {
        setupTable();
        setupSearch();
        setupDragAndDrop();
        setupEmptyState();
        updateThemeButton();

        video = new VideoPlayer(videoStage, mediaView, seekSlider, volumeSlider, timeLabel, playBtn, muteBtn,
                err -> {
                    closeVideo();
                    toast(Toasts.Type.ERROR, "Cannot play this video (" + err + "). Opening it with your system player may work.");
                });

        fileTable.sceneProperty().addListener((o, old, scene) -> {
            if (scene == null) return;
            scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F, KeyCombination.SHORTCUT_DOWN),
                    () -> { searchField.requestFocus(); searchField.selectAll(); });
            scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F5), this::handleRefresh);
        });
    }

    /** Called by {@link Navigator} once the view is on screen. */
    void start(NetworkManager network, String username) {
        this.network = network;
        this.username = username;

        boolean admin = "admin".equals(username);
        userName.setText(username);
        userRole.setText(admin ? "Administrator" : "Member");
        avatarLabel.setText(Formats.initial(username));
        String[] c = AVATAR_COLORS[Math.floorMod(username.hashCode(), AVATAR_COLORS.length)];
        avatar.setStyle("-fx-background-color: linear-gradient(from 0% 0% to 100% 100%, " + c[0] + ", " + c[1] + ");");
        adminSection.setVisible(admin);
        adminSection.setManaged(admin);
        connectionLabel.setText("● " + network.getHost() + ":" + network.getPort());

        updateToolbar();
        reload();
        refreshUsage();
    }

    private void setupTable() {
        fileTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        fileTable.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);

        for (TableColumn<FileItem, FileItem> col : List.of(nameColumn, modifiedColumn, sizeColumn)) {
            col.setCellValueFactory(d -> new ReadOnlyObjectWrapper<>(d.getValue()));
        }
        nameColumn.setCellFactory(c -> new Cells.NameCell());
        modifiedColumn.setCellFactory(c -> Cells.text(i -> Formats.date(i.getModified())));
        sizeColumn.setCellFactory(c -> Cells.text(i -> i.isFolder() ? "—" : Formats.size(i.getSize())));
        nameColumn.setComparator(BY_NAME);
        modifiedColumn.setComparator(Comparator.comparingLong(FileItem::getModified));
        sizeColumn.setComparator(Comparator.comparingLong(FileItem::getSize));

        // folders always stay on top, whatever column is sorted
        SortedList<FileItem> sorted = new SortedList<>(filtered);
        sorted.comparatorProperty().bind(Bindings.createObjectBinding(() -> {
            Comparator<FileItem> folders = Comparator.comparing(i -> !i.isFolder());
            Comparator<FileItem> chosen = fileTable.getComparator();
            return chosen == null ? folders.thenComparing(BY_NAME) : folders.thenComparing(chosen);
        }, fileTable.comparatorProperty()));
        fileTable.setSortPolicy(t -> true);   // sorting is done by the SortedList above
        fileTable.setItems(sorted);
        fileTable.getSortOrder().add(nameColumn);

        fileTable.setRowFactory(t -> {
            TableRow<FileItem> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2 && !row.isEmpty()) {
                    open(row.getItem());
                }
            });
            row.setOnContextMenuRequested(e -> {
                if (row.isEmpty()) return;
                if (!row.isSelected()) {
                    fileTable.getSelectionModel().clearSelection();
                    fileTable.getSelectionModel().select(row.getIndex());
                }
                showContextMenu(row, e.getScreenX(), e.getScreenY());
                e.consume();
            });
            return row;
        });

        fileTable.getSelectionModel().getSelectedItems().addListener(
                (javafx.collections.ListChangeListener<FileItem>) ch -> onSelectionChanged());

        fileTable.setOnKeyPressed(e -> {
            FileItem one = single();
            switch (e.getCode()) {
                case ENTER -> { if (one != null) open(one); }
                case DELETE -> { if (view == View.FILES) handleDelete(); else if (view == View.BIN) handlePurge(); }
                case F2 -> handleRename();
                case BACK_SPACE -> handleGoUp();
                default -> { return; }
            }
            e.consume();
        });
    }

    private void setupSearch() {
        searchField.textProperty().addListener((o, a, text) -> {
            String q = text.strip().toLowerCase();
            filtered.setPredicate(i -> q.isEmpty() || i.getName().toLowerCase().contains(q));
            updateCounts();
            refreshEmptyState();
        });
        searchField.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ESCAPE) {
                searchField.clear();
                fileTable.requestFocus();
            }
        });
    }

    private void setupDragAndDrop() {
        tableHost.setOnDragOver(e -> {
            if (view == View.FILES && e.getDragboard().hasFiles()) {
                e.acceptTransferModes(TransferMode.COPY);
                if (!fileTable.getStyleClass().contains("drag-over")) fileTable.getStyleClass().add("drag-over");
                dropHint.setVisible(true);
            }
            e.consume();
        });
        tableHost.setOnDragExited(e -> endDragFeedback());
        tableHost.setOnDragDropped(e -> {
            Dragboard db = e.getDragboard();
            boolean ok = view == View.FILES && db.hasFiles();
            if (ok) uploadFiles(db.getFiles());
            e.setDropCompleted(ok);
            endDragFeedback();
            e.consume();
        });
    }

    private void endDragFeedback() {
        fileTable.getStyleClass().remove("drag-over");
        dropHint.setVisible(false);
    }

    private void setupEmptyState() {
        emptyIcon = Icons.of("folder");
        emptyIcon.getStyleClass().add("icon-xl");
        StackPane box = new StackPane(emptyIcon);
        box.getStyleClass().add("empty-icon-box");
        emptyTitle = new Label();
        emptyTitle.getStyleClass().add("empty-title");
        emptyText = new Label();
        emptyText.getStyleClass().add("empty-text");
        emptyText.setWrapText(true);
        emptyText.setMaxWidth(320);
        emptyTitleBox = new VBox(10, box, emptyTitle, emptyText);
        emptyTitleBox.getStyleClass().add("empty-state");
        emptyTitleBox.setAlignment(Pos.CENTER);
        fileTable.setPlaceholder(emptyTitleBox);
    }

    private void refreshEmptyState() {
        boolean searching = !searchField.getText().isBlank();
        String icon;
        String title;
        String text;
        if (searching) {
            icon = "search";
            title = "No matches";
            text = "Nothing here matches “" + searchField.getText().strip() + "”.";
        } else {
            switch (view) {
                case SHARED -> { icon = "people"; title = "Nothing shared with you yet"; text = "Files other people share with you will appear here."; }
                case BIN -> { icon = "delete"; title = "Recycle bin is empty"; text = "Deleted files and folders wait here until you remove them for good."; }
                default -> { icon = "folder"; title = "This folder is empty"; text = "Drag files here or use Upload to add some."; }
            }
        }
        searchField.setPromptText(switch (view) {
            case FILES -> "Search in this folder";
            case SHARED -> "Search shared files";
            case BIN -> "Search recycle bin";
        });
        emptyIcon.getStyleClass().removeIf(c -> c.startsWith("ic-"));
        emptyIcon.getStyleClass().add("ic-" + icon);
        emptyTitle.setText(title);
        emptyText.setText(text);
    }

    // ============================================================== loading

    private void reload() {
        final int token = ++loadToken;
        setStatus("Loading…", Tone.BUSY);
        rebuildBreadcrumb();
        refreshEmptyState();

        switch (view) {
            case FILES -> {
                final String path = currentPath;
                network.async(() -> network.listDir(path), list -> {
                    if (token != loadToken) return;
                    List<FileItem> mapped = new ArrayList<>();
                    for (var e : list) mapped.add(FileItem.own(path, e.name(), e.folder(), e.size(), e.modified()));
                    populate(mapped);
                }, this::fail);
            }
            case SHARED -> network.async(network::listShared, list -> {
                if (token != loadToken) return;
                List<FileItem> mapped = new ArrayList<>();
                for (var e : list) mapped.add(FileItem.shared(e.owner(), e.path(), e.name(), e.size(), e.modified()));
                populate(mapped);
            }, this::fail);
            case BIN -> network.async(network::listBin, list -> {
                if (token != loadToken) return;
                List<FileItem> mapped = new ArrayList<>();
                for (var e : list) mapped.add(FileItem.bin(e.id(), e.originalPath(), e.folder(), e.size(), e.modified()));
                populate(mapped);
            }, this::fail);
        }
    }

    private void populate(List<FileItem> list) {
        items.setAll(list);
        connectionOk();
        updateCounts();
        updateToolbar();
        setStatus("Ready", Tone.OK);
    }

    private void updateCounts() {
        long folders = filtered.stream().filter(FileItem::isFolder).count();
        long files = filtered.size() - folders;
        if (filtered.isEmpty()) {
            countLabel.setText("");
        } else if (view == View.FILES) {
            countLabel.setText(folders + (folders == 1 ? " folder" : " folders") + "  ·  " + files + (files == 1 ? " file" : " files"));
        } else {
            countLabel.setText(files + (files == 1 ? " item" : " items"));
        }
    }

    private void refreshUsage() {
        network.async(network::usage, u -> {
            double fraction = u.quota() <= 0 ? 0 : (double) u.used() / u.quota();
            storageBar.setProgress(Math.min(1, fraction));
            storagePercent.setText(fraction < 0.01 && u.used() > 0 ? "<1%" : Math.round(fraction * 100) + "%");
            storageText.setText(Formats.size(u.used()) + " of " + Formats.size(u.quota()) + " used");
        }, t -> { });
    }

    // ============================================================ navigation

    @FXML private void handleNavFiles() { switchView(View.FILES); }
    @FXML private void handleNavShared() { switchView(View.SHARED); }
    @FXML private void handleNavBin() { switchView(View.BIN); }

    private void switchView(View target) {
        view = target;
        currentPath = "";
        searchField.clear();
        navFiles.getStyleClass().remove("nav-item-active");
        navShared.getStyleClass().remove("nav-item-active");
        navBin.getStyleClass().remove("nav-item-active");
        (switch (target) { case FILES -> navFiles; case SHARED -> navShared; case BIN -> navBin; })
                .getStyleClass().add("nav-item-active");
        items.clear();
        updateToolbar();
        reload();
    }

    private void navigate(String path) {
        currentPath = path;
        searchField.clear();
        reload();
    }

    @FXML
    private void handleGoUp() {
        if (view == View.FILES && !currentPath.isEmpty()) navigate(Formats.parentOf(currentPath));
    }

    @FXML
    private void handleRefresh() {
        reload();
        refreshUsage();
    }

    private void rebuildBreadcrumb() {
        breadcrumb.getChildren().clear();
        if (view != View.FILES) {
            String title = view == View.SHARED ? "Shared with me" : "Recycle bin";
            breadcrumb.getChildren().add(crumb(title, null, true));
            return;
        }
        String[] parts = currentPath.isEmpty() ? new String[0] : currentPath.split("/");
        breadcrumb.getChildren().add(crumb("My files", "", parts.length == 0));
        String acc = "";
        for (int i = 0; i < parts.length; i++) {
            Region sep = Icons.of("chevron", "icon-sm", "crumb-sep");
            breadcrumb.getChildren().add(sep);
            acc = acc.isEmpty() ? parts[i] : acc + "/" + parts[i];
            breadcrumb.getChildren().add(crumb(parts[i], acc, i == parts.length - 1));
        }
    }

    private Button crumb(String label, String path, boolean current) {
        Button b = new Button(label);
        b.getStyleClass().add("crumb");
        if (current) {
            b.getStyleClass().add("crumb-current");
            b.setFocusTraversable(false);
            b.setMouseTransparent(true);
        } else {
            b.setOnAction(e -> navigate(path));
        }
        return b;
    }

    // ============================================================ selection

    private FileItem single() {
        List<FileItem> sel = fileTable.getSelectionModel().getSelectedItems();
        return sel.size() == 1 ? sel.get(0) : null;
    }

    private List<FileItem> selected() {
        return new ArrayList<>(fileTable.getSelectionModel().getSelectedItems());
    }

    private void onSelectionChanged() {
        updateToolbar();
        updateDetails();
    }

    private static void visible(Node n, boolean v) {
        n.setVisible(v);
        n.setManaged(v);
    }

    /** Shows the buttons that make sense in the current view and enables them by selection. */
    private void updateToolbar() {
        List<FileItem> sel = fileTable.getSelectionModel().getSelectedItems();
        boolean files = view == View.FILES;
        boolean bin = view == View.BIN;
        boolean allFiles = !sel.isEmpty() && sel.stream().noneMatch(FileItem::isFolder);

        visible(uploadBtn, files);
        visible(newFolderBtn, files);
        visible(sepA, !bin);
        visible(downloadBtn, !bin);
        visible(shareBtn, files);
        visible(renameBtn, files);
        visible(moveBtn, files);
        visible(deleteBtn, files);
        visible(restoreBtn, bin);
        visible(purgeBtn, bin);
        visible(emptyBinBtn, bin);
        visible(upBtn, files);

        downloadBtn.setDisable(!allFiles);
        shareBtn.setDisable(sel.size() != 1 || sel.get(0).isFolder());
        renameBtn.setDisable(sel.size() != 1);
        moveBtn.setDisable(sel.isEmpty());
        deleteBtn.setDisable(sel.isEmpty());
        restoreBtn.setDisable(sel.isEmpty());
        purgeBtn.setDisable(sel.isEmpty());
        emptyBinBtn.setDisable(items.isEmpty());
        upBtn.setDisable(currentPath.isEmpty());
    }

    // ============================================================== details

    private void updateDetails() {
        List<FileItem> sel = fileTable.getSelectionModel().getSelectedItems();
        detailRows.getChildren().clear();
        previewToken++;
        showIcon("file", "tone-other");

        if (sel.isEmpty()) {
            detailName.setText("Nothing selected");
            detailType.setText("Select a file or folder to see its details.");
            return;
        }
        if (sel.size() > 1) {
            long bytes = sel.stream().filter(i -> !i.isFolder()).mapToLong(FileItem::getSize).sum();
            detailName.setText(sel.size() + " items selected");
            detailType.setText("Multiple selection");
            row("Total size", Formats.size(bytes));
            return;
        }

        FileItem item = sel.get(0);
        FileTypes.Kind kind = item.kind();
        detailName.setText(item.getName());
        detailType.setText(kind.label());
        showIcon(kind.icon(), kind.tone());

        row("Size", item.isFolder() ? "—" : Formats.size(item.getSize()));
        row("Modified", Formats.fullDate(item.getModified()));
        switch (item.getSource()) {
            case OWN -> row("Location", currentPath.isEmpty() ? "My files" : "My files / " + currentPath.replace("/", " / "));
            case SHARED -> row("Shared by", item.getOwner());
            case BIN -> row("Deleted from", Formats.parentOf(item.getOriginalPath()).isEmpty()
                    ? "My files" : "My files / " + Formats.parentOf(item.getOriginalPath()).replace("/", " / "));
        }

        if (!item.isFolder() && item.getSource() != FileItem.Source.BIN
                && FileTypes.IMAGES.contains(FileTypes.extension(item.getName()))
                && item.getSize() <= MAX_PREVIEW_BYTES) {
            loadPreview(item);
        }
    }

    private void showIcon(String icon, String tone) {
        imagePreview.setImage(null);
        imagePreview.setVisible(false);
        previewSpinner.setVisible(false);
        previewIcon.setVisible(true);
        previewIcon.getStyleClass().removeIf(c -> c.startsWith("ic-") || c.startsWith("tone-"));
        previewIcon.getStyleClass().addAll("ic-" + icon, tone);
    }

    private void row(String key, String value) {
        Label k = new Label(key);
        k.getStyleClass().add("detail-key");
        Label v = new Label(value);
        v.getStyleClass().add("detail-val");
        v.setWrapText(true);
        v.setAlignment(Pos.CENTER_RIGHT);
        v.setMaxWidth(170);
        Pane spacer = new Pane();
        HBox.setHgrow(spacer, javafx.scene.layout.Priority.ALWAYS);
        HBox r = new HBox(8, k, spacer, v);
        r.getStyleClass().add("detail-row");
        r.setAlignment(Pos.CENTER_LEFT);
        detailRows.getChildren().add(r);
    }

    private void loadPreview(FileItem item) {
        String key = item.getSource() + "|" + item.getOwner() + "|" + item.getPath() + "|" + item.getModified();
        Image cached = previewCache.get(key);
        if (cached != null) {
            showImage(cached);
            return;
        }
        final int token = previewToken;
        previewSpinner.setVisible(true);
        network.async(() -> {
            Path tmp = Files.createTempFile("fv-preview-", "." + FileTypes.extension(item.getName()));
            try {
                fetch(item, tmp, null);
                return new Image(tmp.toUri().toString(), 504, 340, true, true);
            } finally {
                Files.deleteIfExists(tmp);
            }
        }, image -> {
            if (token != previewToken) return;
            previewCache.put(key, image);
            showImage(image);
        }, t -> {
            if (token == previewToken) previewSpinner.setVisible(false);
        });
    }

    private void showImage(Image image) {
        previewSpinner.setVisible(false);
        if (image.isError()) return;
        imagePreview.setImage(image);
        imagePreview.setVisible(true);
        previewIcon.setVisible(false);
    }

    // ========================================================== opening files

    private void open(FileItem item) {
        if (item == null) return;
        if (item.isFolder()) {
            if (item.getSource() == FileItem.Source.OWN) navigate(item.getPath());
            return;
        }
        if (item.getSource() == FileItem.Source.BIN) {
            toast(Toasts.Type.INFO, "Restore this item to open it.");
            return;
        }
        boolean isVideo = FileTypes.VIDEOS.contains(FileTypes.extension(item.getName()));
        Path target = cacheDir().resolve(item.getName());
        beginTransfer((isVideo ? "Loading " : "Opening ") + item.getName(), "download");
        network.async(() -> {
            Files.createDirectories(target.getParent());
            fetch(item, target, this::transferProgress);
            return target;
        }, file -> {
            endTransfer();
            if (isVideo) playVideo(file, item.getName());
            else openExternally(file);
        }, this::fail);
    }

    private void openExternally(Path file) {
        try {
            Desktop.getDesktop().open(file.toFile());
            setStatus("Opened " + file.getFileName(), Tone.OK);
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            toast(Toasts.Type.ERROR, "No application is available to open " + file.getFileName());
        }
    }

    private void playVideo(Path file, String title) {
        videoTitle.setText(title);
        setVideoMode(true);
        video.open(file);
        setStatus("Playing " + title, Tone.OK);
    }

    @FXML
    private void handleCloseVideo() {
        closeVideo();
    }

    private void closeVideo() {
        video.dispose();
        setVideoMode(false);
        setStatus("Ready", Tone.OK);
    }

    private void setVideoMode(boolean on) {
        visible(videoView, on);
        visible(fileView, !on);
        visible(header, !on);
        visible(toolbar, !on);
    }

    @FXML private void handlePlayPause() { video.togglePlay(); }
    @FXML private void handleRewind() { video.skip(-10); }
    @FXML private void handleForward() { video.skip(10); }
    @FXML private void handleMute() { video.toggleMute(); }

    // ========================================================== file actions

    @FXML
    private void handleNewFolder() {
        Dialogs.prompt(window(), "folder-plus", "New folder", "Choose a name for the new folder.",
                        "", "Folder name", "Create")
                .ifPresent(name -> {
                    if (!validName(name)) return;
                    run(() -> { network.makeDir(join(currentPath, name)); return null; },
                            v -> { toast(Toasts.Type.SUCCESS, "Folder “" + name + "” created"); reload(); });
                });
    }

    @FXML
    private void handleRename() {
        FileItem item = single();
        if (view != View.FILES || item == null) return;
        Dialogs.prompt(window(), "edit", "Rename", "Enter a new name for “" + item.getName() + "”.",
                        item.getName(), "New name", "Rename")
                .ifPresent(name -> {
                    if (name.equals(item.getName()) || !validName(name)) return;
                    run(() -> { network.rename(item.getPath(), join(Formats.parentOf(item.getPath()), name)); return null; },
                            v -> { toast(Toasts.Type.SUCCESS, "Renamed to “" + name + "”"); reload(); });
                });
    }

    @FXML
    private void handleMove() {
        List<FileItem> sel = selected();
        if (view != View.FILES || sel.isEmpty()) return;
        network.async(network::listFolders, folders -> {
            folders.removeIf(f -> f.equals(currentPath) || sel.stream().anyMatch(s ->
                    s.isFolder() && (f.equals(s.getPath()) || f.startsWith(s.getPath() + "/"))));
            if (!currentPath.isEmpty()) folders.add(0, "");   // allow moving up to Home
            folders.removeIf(f -> f.equals(currentPath));
            if (folders.isEmpty()) {
                toast(Toasts.Type.INFO, "There is no other folder to move to. Create one first.");
                return;
            }
            String what = sel.size() == 1 ? "“" + sel.get(0).getName() + "”" : sel.size() + " items";
            Dialogs.chooseFolder(window(), "Move", "Choose where to move " + what + ".", folders, "Move here")
                    .ifPresent(dest -> bulk(sel, item -> network.move(item.getPath(), dest),
                            "Moved", "move"));
        }, this::fail);
    }

    @FXML
    private void handleDelete() {
        List<FileItem> sel = selected();
        if (view != View.FILES || sel.isEmpty()) return;
        String what = sel.size() == 1 ? "“" + sel.get(0).getName() + "”" : sel.size() + " items";
        if (Dialogs.confirm(window(), "Move to recycle bin?",
                what + " will be moved to the recycle bin. You can restore it later.", "Move to bin", true)) {
            bulk(sel, item -> network.delete(item.getPath()), "Moved to recycle bin:", "delete");
        }
    }

    @FXML
    private void handleShare() {
        FileItem item = single();
        if (view != View.FILES || item == null || item.isFolder()) return;
        Dialogs.prompt(window(), "share", "Share file", "Enter the username of the person to share “" + item.getName() + "” with.",
                        "", "Username", "Share")
                .ifPresent(user -> run(() -> { network.share(user, item.getPath()); return null; },
                        v -> toast(Toasts.Type.SUCCESS, "Shared with " + user)));
    }

    @FXML
    private void handleRestore() {
        bulk(selected(), item -> network.restore(item.getPath()), "Restored", "restore");
    }

    @FXML
    private void handlePurge() {
        List<FileItem> sel = selected();
        if (view != View.BIN || sel.isEmpty()) return;
        String what = sel.size() == 1 ? "“" + sel.get(0).getName() + "”" : sel.size() + " items";
        if (Dialogs.confirm(window(), "Delete forever?", what + " will be permanently deleted. This cannot be undone.",
                "Delete forever", true)) {
            bulk(sel, item -> network.purge(item.getPath()), "Permanently deleted", "delete");
        }
    }

    @FXML
    private void handleEmptyBin() {
        if (items.isEmpty()) return;
        if (Dialogs.confirm(window(), "Empty recycle bin?", "Everything in the recycle bin will be permanently deleted.",
                "Empty bin", true)) {
            run(() -> { network.emptyBin(); return null; },
                    v -> { toast(Toasts.Type.SUCCESS, "Recycle bin emptied"); reload(); refreshUsage(); });
        }
    }

    // ------------------------------------------------------------- transfers

    @FXML
    private void handleUpload() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Choose files to upload");
        List<File> files = chooser.showOpenMultipleDialog(window());
        if (files != null && !files.isEmpty()) uploadFiles(files);
    }

    private record Upload(File file, String remotePath) { }

    private void uploadFiles(List<File> picked) {
        final String base = currentPath;
        final View origin = view;
        beginTransfer("Preparing upload…", "upload");
        network.async(() -> {
            List<Upload> queue = new ArrayList<>();
            for (File f : picked) {
                if (f.isDirectory()) {
                    Path root = f.toPath();
                    try (Stream<Path> walk = Files.walk(root)) {
                        walk.filter(Files::isRegularFile).forEach(p -> queue.add(new Upload(p.toFile(),
                                join(base, f.getName() + "/" + root.relativize(p).toString().replace('\\', '/')))));
                    }
                } else {
                    queue.add(new Upload(f, join(base, f.getName())));
                }
            }
            int done = 0;
            List<String> failed = new ArrayList<>();
            for (int i = 0; i < queue.size(); i++) {
                Upload u = queue.get(i);
                final String title = "Uploading " + u.file().getName() + (queue.size() > 1 ? "  (" + (i + 1) + " of " + queue.size() + ")" : "");
                Platform.runLater(() -> transferTitle.setText(title));
                try {
                    network.upload(u.file(), u.remotePath(), this::transferProgress);
                    done++;
                } catch (RemoteException e) {
                    failed.add(u.file().getName() + ": " + e.getMessage());
                }
            }
            return new Object[]{done, failed};
        }, result -> {
            endTransfer();
            @SuppressWarnings("unchecked") List<String> failed = (List<String>) result[1];
            int done = (Integer) result[0];
            if (done > 0) toast(Toasts.Type.SUCCESS, done == 1 ? "Upload complete" : done + " files uploaded");
            for (String f : failed) toast(Toasts.Type.ERROR, "Upload failed — " + f);
            if (view == origin && currentPath.equals(base)) reload();
            refreshUsage();
        }, this::fail);
    }

    @FXML
    private void handleDownload() {
        List<FileItem> files = selected().stream().filter(i -> !i.isFolder()).toList();
        if (files.isEmpty() || view == View.BIN) return;

        if (files.size() == 1) {
            FileItem item = files.get(0);
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Save file");
            chooser.setInitialFileName(item.getName());
            File target = chooser.showSaveDialog(window());
            if (target != null) downloadAll(List.of(item), target.getParentFile().toPath(), target.getName());
        } else {
            DirectoryChooser chooser = new DirectoryChooser();
            chooser.setTitle("Choose a folder to save " + files.size() + " files");
            File dir = chooser.showDialog(window());
            if (dir != null) downloadAll(files, dir.toPath(), null);
        }
    }

    private void downloadAll(List<FileItem> files, Path dir, String singleName) {
        beginTransfer("Downloading…", "download");
        network.async(() -> {
            int ok = 0;
            for (int i = 0; i < files.size(); i++) {
                FileItem item = files.get(i);
                final String title = "Downloading " + item.getName() + (files.size() > 1 ? "  (" + (i + 1) + " of " + files.size() + ")" : "");
                Platform.runLater(() -> transferTitle.setText(title));
                fetch(item, dir.resolve(singleName != null ? singleName : item.getName()), this::transferProgress);
                ok++;
            }
            return ok;
        }, count -> {
            endTransfer();
            toast(Toasts.Type.SUCCESS, count == 1 ? "Download complete" : count + " files downloaded");
        }, this::fail);
    }

    /** Downloads {@code item} to {@code target}, from the user's own files or from a share. */
    private void fetch(FileItem item, Path target, java.util.function.DoubleConsumer progress) throws IOException {
        if (item.getSource() == FileItem.Source.SHARED) {
            network.downloadShared(item.getOwner(), item.getPath(), target, progress);
        } else {
            network.download(item.getPath(), target, progress);
        }
    }

    private void beginTransfer(String title, String icon) {
        transferTitle.setText(title);
        transferProgress.setProgress(-1);
        transferPercent.setText("");
        transferIcon.getStyleClass().removeIf(c -> c.startsWith("ic-"));
        transferIcon.getStyleClass().add("ic-" + icon);
        visible(transferBar, true);
        setStatus(title, Tone.BUSY);
    }

    private void transferProgress(double p) {
        Platform.runLater(() -> {
            transferProgress.setProgress(p);
            transferPercent.setText(Math.round(p * 100) + "%");
        });
    }

    private void endTransfer() {
        visible(transferBar, false);
        setStatus("Ready", Tone.OK);
    }

    // ---------------------------------------------------------------- bulk ops

    @FunctionalInterface
    private interface ItemAction {
        void apply(FileItem item) throws IOException;
    }

    /** Applies {@code action} to every item, then reports one summary toast. */
    private void bulk(List<FileItem> targets, ItemAction action, String doneText, String verb) {
        setStatus("Working…", Tone.BUSY);
        network.async(() -> {
            int ok = 0;
            List<String> failures = new ArrayList<>();
            for (FileItem item : targets) {
                try {
                    action.apply(item);
                    ok++;
                } catch (RemoteException e) {
                    failures.add(item.getName() + ": " + e.getMessage());
                }
            }
            return new Object[]{ok, failures};
        }, result -> {
            int ok = (Integer) result[0];
            @SuppressWarnings("unchecked") List<String> failures = (List<String>) result[1];
            if (ok > 0) {
                toast(Toasts.Type.SUCCESS, targets.size() == 1 ? doneText + " “" + targets.get(0).getName() + "”"
                        : doneText + " " + ok + " items");
            }
            for (String f : failures) toast(Toasts.Type.ERROR, "Could not " + verb + " — " + f);
            reload();
            refreshUsage();
        }, this::fail);
    }

    /** Runs one background job and reloads/reports through {@code onSuccess}. */
    private <T> void run(java.util.concurrent.Callable<T> job, java.util.function.Consumer<T> onSuccess) {
        network.async(job, onSuccess, this::fail);
    }

    // ---------------------------------------------------------- context menu

    private void showContextMenu(TableRow<FileItem> row, double x, double y) {
        if (activeMenu != null) activeMenu.hide();
        List<FileItem> sel = selected();
        boolean one = sel.size() == 1;
        ContextMenu menu = new ContextMenu();

        switch (view) {
            case FILES -> {
                if (one) menu.getItems().add(item("Open", "folder", this::openSelected, false));
                if (sel.stream().noneMatch(FileItem::isFolder)) menu.getItems().add(item("Download", "download", this::handleDownload, false));
                if (one && !sel.get(0).isFolder()) menu.getItems().add(item("Share…", "share", this::handleShare, false));
                menu.getItems().add(new SeparatorMenuItem());
                if (one) menu.getItems().add(item("Rename", "edit", this::handleRename, false));
                menu.getItems().add(item("Move…", "folder-move", this::handleMove, false));
                menu.getItems().add(new SeparatorMenuItem());
                menu.getItems().add(item("Move to recycle bin", "delete", this::handleDelete, true));
            }
            case SHARED -> {
                menu.getItems().add(item("Open", "folder", this::openSelected, false));
                menu.getItems().add(item("Download", "download", this::handleDownload, false));
            }
            case BIN -> {
                menu.getItems().add(item("Restore", "restore", this::handleRestore, false));
                menu.getItems().add(item("Delete forever", "delete", this::handlePurge, true));
            }
        }
        activeMenu = menu;
        menu.show(row, x, y);
    }

    private void openSelected() {
        open(single());
    }

    private static MenuItem item(String text, String icon, Runnable action, boolean danger) {
        MenuItem mi = new MenuItem(text, Icons.of(icon));
        mi.setOnAction(e -> action.run());
        if (danger) mi.getStyleClass().add("menu-item-danger");
        return mi;
    }

    // ============================================================ sidebar bits

    @FXML
    private void handleToggleTheme() {
        Theme.setDark(!Theme.isDark());
        updateThemeButton();
    }

    private void updateThemeButton() {
        boolean dark = Theme.isDark();
        themeButton.setText(dark ? "Light mode" : "Dark mode");
        themeButton.setGraphic(Icons.of(dark ? "sun" : "moon"));
    }

    @FXML
    private void handleOpenAdmin() {
        AdminController admin = Navigator.openWindow("Admin.fxml", "FileVault — Administration", 1000, 640, window());
        admin.start(network);
    }

    @FXML
    private void handleLogout() {
        video.dispose();
        network.close();
        clearCache();
        Navigator.showLogin();
    }

    // ================================================================ helpers

    private Stage window() {
        return (Stage) fileTable.getScene().getWindow();
    }

    private Path cacheDir() {
        return Path.of(System.getProperty("java.io.tmpdir"), "filevault-" + username);
    }

    private void clearCache() {
        Path dir = cacheDir();
        if (!Files.isDirectory(dir)) return;
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (IOException ignored) {
            // temp files; the OS will clean up eventually
        }
    }

    private static String join(String parent, String name) {
        return parent.isEmpty() ? name : parent + "/" + name;
    }

    private boolean validName(String name) {
        if (name.contains("/") || name.contains("\\") || name.equals(".") || name.equals("..")) {
            toast(Toasts.Type.ERROR, "Names cannot contain slashes.");
            return false;
        }
        return true;
    }

    private void toast(Toasts.Type type, String message) {
        Toasts.show(toastHost, type, message);
    }

    private void setStatus(String text, Tone tone) {
        statusLabel.setText(text);
        statusDot.getStyleClass().removeAll("status-ok", "status-busy", "status-err");
        statusDot.getStyleClass().add(switch (tone) {
            case OK -> "status-ok";
            case BUSY -> "status-busy";
            case ERROR -> "status-err";
        });
    }

    private void connectionOk() {
        connectionLabel.setText("● " + network.getHost() + ":" + network.getPort());
        connectionLabel.setStyle("");
    }

    /** Common error path for every async call. */
    private void fail(Throwable error) {
        endTransferQuietly();
        String message = error.getMessage() == null ? "Something went wrong" : error.getMessage();
        if (error instanceof RemoteException) {
            toast(Toasts.Type.ERROR, message);
            setStatus(message, Tone.ERROR);
        } else {       // I/O failure: the connection is probably gone
            toast(Toasts.Type.ERROR, "Connection problem: " + message);
            setStatus("Connection lost", Tone.ERROR);
            connectionLabel.setText("● Disconnected");
            connectionLabel.setStyle("-fx-text-fill: -fv-danger;");
        }
    }

    private void endTransferQuietly() {
        visible(transferBar, false);
    }
}
