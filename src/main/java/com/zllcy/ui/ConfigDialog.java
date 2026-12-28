package com.zllcy.ui;

import com.zllcy.config.AppPaths;
import com.zllcy.config.ConfigStore;
import com.zllcy.config.ManagedFiles;
import com.zllcy.config.ManagedSpec;
import com.zllcy.config.SettingField;
import com.zllcy.config.SettingKind;
import com.zllcy.config.SettingSection;
import com.zllcy.config.SettingsSchema;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.event.EventTarget;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.input.DragEvent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

/**
 * 配置对话框。保存时把全部配置项写入用户目录下的系统配置文件，不动代码里声明的内置默认值。
 * <p>
 * 表单按 {@link ConfigStore#schema()} 自动生成：内置通用项和各工具声明的配置项都从同一份定义来，
 * 加新工具时这里不用改。
 * <p>
 * 显示内置默认值而不是解析后的值：默认下载目录由 {@link ConfigStore#base()} 补成当前用户的完整路径，
 * 显示的就是这份默认值；不改动直接保存也会把这份完整配置写入用户目录的 JSON。
 *
 * @author zllcy
 */
public final class ConfigDialog extends Stage {

    private static final String[] CHARSET_CHOICES = {"UTF-8", "GBK", "GB18030"};

    private final ConfigStore store;
    final Map<String, TextField> textFields = new HashMap<>();
    final Map<String, ComboBox<String>> charsetBoxes = new HashMap<>();
    final Map<String, UploadBox> uploadBoxes = new HashMap<>();
    private final Properties base;

    private boolean saved;

    public ConfigDialog(Window owner, ConfigStore store) {
        this.store = store;
        this.base = store.base();

        if (owner != null) {
            initOwner(owner);
        }
        initModality(Modality.APPLICATION_MODAL);
        setTitle("配置");

        Properties effective = store.effective();

        BorderPane root = new BorderPane();
        root.getStyleClass().add("config-root");
        root.setTop(buildHeader());
        root.setCenter(buildForm(effective));
        root.setBottom(buildButtons());

        Scene scene = new Scene(root, 900, 680);
        URL css = ConfigDialog.class.getResource("/app.css");
        if (css != null) {
            scene.getStylesheets().add(css.toExternalForm());
        }
        setScene(scene);
        setMinWidth(760);
        setMinHeight(520);
        root.setFocusTraversable(true);
        // 打开时不要默认聚焦并全选第一项（代理地址）里的文字
        setOnShown(event -> Platform.runLater(() -> {
            textFields.values().forEach(TextField::deselect);
            root.requestFocus();
        }));
        // 不指望从 owner 继承图标：owner 为 null 时（自检里就是）照样是默认图标
        AppIcon.applyTo(this);
    }

    /** 关掉对话框之后调用，判断该不该重新加载配置 */
    public boolean saved() {
        return saved;
    }

    private VBox buildHeader() {
        Label title = new Label("配置");
        UiIcon.SETTINGS.apply(title);
        title.getStyleClass().add("config-title");
        Label path = new Label("保存到：" + store.localPath());
        path.getStyleClass().add("config-path");
        Label hint = new Label("保存后配置立即生效，正在运行的任务不受影响。");
        hint.setWrapText(true);
        hint.getStyleClass().add("config-hint");
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        path.setTooltip(new Tooltip(store.localPath().toString()));
        HBox heading = new HBox(14, title, gap, path);
        heading.setAlignment(Pos.CENTER_LEFT);
        title.setMinWidth(Region.USE_PREF_SIZE);
        VBox header = new VBox(5, heading, hint);
        header.getStyleClass().add("config-header");
        header.setPadding(new Insets(16, 20, 14, 20));
        return header;
    }

    private ScrollPane buildForm(Properties effective) {
        VBox form = new VBox(14);
        form.getStyleClass().add("config-form");
        form.setPadding(new Insets(16, 20, 16, 20));

        for (SettingSection section : store.schema().sections()) {
            VBox group = new VBox(10);
            group.getStyleClass().add("config-section");
            group.setPadding(new Insets(14, 16, 16, 16));
            Label title = new Label(section.title());
            title.getStyleClass().add("config-section-title");
            GridPane rows = new GridPane();
            rows.setHgap(14);
            rows.setVgap(12);
            ColumnConstraints labelCol = new ColumnConstraints();
            labelCol.setMinWidth(260);
            labelCol.setPrefWidth(280);
            ColumnConstraints controlCol = new ColumnConstraints();
            controlCol.setHgrow(Priority.ALWAYS);
            controlCol.setFillWidth(true);
            ColumnConstraints extraCol = new ColumnConstraints();
            rows.getColumnConstraints().addAll(labelCol, controlCol, extraCol);

            int row = 0;
            for (SettingField field : section.fields()) {
                addRow(rows, row++, field, effective);
            }
            group.getChildren().addAll(title, rows);
            form.getChildren().add(group);
        }

        ScrollPane scroll = new ScrollPane(form);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setPannable(true);
        scroll.getStyleClass().add("config-scroll");
        return scroll;
    }

    /** 一行最多三列：0 标签、1 输入控件（吃掉多余宽度）、2「浏览…」；受管行 1-2 整块是上传框 */
    private void addRow(GridPane group, int row, SettingField field, Properties effective) {
        String idKey = idKey(field.key());
        Node rowLabel = label(field, idKey);
        group.add(rowLabel, 0, row);

        String value = effective.getProperty(field.key(), "");
        if (field.isManaged()) {
            UploadBox uploadBox = new UploadBox(field, field.managed(), value);
            uploadBox.setId("ctl-" + idKey);
            uploadBoxes.put(field.key(), uploadBox);
            group.add(uploadBox, 1, row, 2, 1);
            installDrop(rowLabel, field);
            installDropDeep(uploadBox, field);
            return;
        }

        if (field.kind() == SettingKind.CHARSET) {
            ComboBox<String> box = charsetBox(value);
            box.setId("ctl-" + idKey);
            box.setMaxWidth(Double.MAX_VALUE);
            charsetBoxes.put(field.key(), box);
            group.add(box, 1, row, 2, 1);
            return;
        }

        TextField textField = new TextField(value);
        textField.setId("ctl-" + idKey);
        textField.setMaxWidth(Double.MAX_VALUE);
        textFields.put(field.key(), textField);
        boolean browsable = field.kind() == SettingKind.FILE || field.kind() == SettingKind.DIR;
        group.add(textField, 1, row, browsable ? 1 : 2, 1);
        if (browsable) {
            Button browse = new Button("浏览…");
            UiIcon.FOLDER.apply(browse);
            browse.setId("browse-" + idKey);
            browse.getStyleClass().add("secondary-button");
            browse.setOnAction(event -> browse(field));
            group.add(browse, 2, row);
            installDrop(rowLabel, field);
            installDrop(textField, field);
            installDrop(browse, field);
        }
    }

    private static Node label(SettingField field, String idKey) {
        Label name = new Label(field.label());
        name.getStyleClass().add("field-name");
        Label key = new Label(field.key());
        key.getStyleClass().add("field-key");
        Label hint = new Label(field.hint());
        hint.getStyleClass().add("field-hint");
        hint.setWrapText(true);
        HBox heading = new HBox(8, name, key);
        heading.setAlignment(Pos.BASELINE_LEFT);
        name.setMinWidth(Region.USE_PREF_SIZE);
        key.setTooltip(new Tooltip(field.key()));
        VBox box = new VBox(4, heading, hint);
        box.setId("label-" + idKey);
        return box;
    }

    /**
     * 可编辑：列表只是常见值、不是白名单。
     * <p>
     * 空值<b>不</b>设选中项：否则框里显示成列表第一项 UTF-8，一保存就把「留空跟随默认」的项钉死。
     */
    private ComboBox<String> charsetBox(String value) {
        ComboBox<String> box = new ComboBox<>(FXCollections.observableArrayList(CHARSET_CHOICES));
        box.setEditable(true);
        if (!value.isEmpty()) {
            box.setValue(value);
            box.getEditor().setText(value);
        }
        return box;
    }

    static String idKey(String key) {
        return key.replaceAll("[^A-Za-z0-9]", "-");
    }

    private void browse(SettingField field) {
        if (field.kind() == SettingKind.DIR) {
            DirectoryChooser chooser = new DirectoryChooser();
            chooser.setTitle(field.label());
            applyInitialDirectory(chooser, currentValue(field));
            File chosen = chooser.showDialog(this);
            if (chosen != null) {
                setPath(field, chosen);
            }
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle(field.label());
        applyInitialFile(chooser, currentValue(field));
        File chosen = chooser.showOpenDialog(this);
        if (chosen != null) {
            setPath(field, chosen);
        }
    }

    private static void applyInitialDirectory(DirectoryChooser chooser, String current) {
        if (current == null || current.isBlank()) {
            return;
        }
        try {
            Path path = Paths.get(current.trim());
            if (java.nio.file.Files.isDirectory(path)) {
                chooser.setInitialDirectory(path.toFile());
            } else if (path.getParent() != null && java.nio.file.Files.isDirectory(path.getParent())) {
                chooser.setInitialDirectory(path.getParent().toFile());
            }
        } catch (InvalidPathException ignored) {
            // 路径非法就当没填初始位置
        }
    }

    private static void applyInitialFile(FileChooser chooser, String current) {
        if (current == null || current.isBlank()) {
            return;
        }
        try {
            Path path = Paths.get(current.trim());
            if (java.nio.file.Files.isRegularFile(path) && path.getParent() != null) {
                chooser.setInitialDirectory(path.getParent().toFile());
                chooser.setInitialFileName(path.getFileName().toString());
            } else if (java.nio.file.Files.isDirectory(path)) {
                chooser.setInitialDirectory(path.toFile());
            } else if (path.getParent() != null && java.nio.file.Files.isDirectory(path.getParent())) {
                chooser.setInitialDirectory(path.getParent().toFile());
                if (path.getFileName() != null) {
                    chooser.setInitialFileName(path.getFileName().toString());
                }
            }
        } catch (InvalidPathException ignored) {
            // 路径非法就当没填初始位置
        }
    }

    /** 把路径填进这一行的输入框；统一正斜杠：Windows 两种都认，配置文件既定写法是正斜杠 */
    private void setPath(SettingField field, File file) {
        textFields.get(field.key()).setText(file.getAbsolutePath().replace('\\', '/'));
    }

    /** 把值写回界面：受管行是上传框，字符集是下拉框，其余行是输入框 */
    void setValue(SettingField field, String value) {
        UploadBox upload = uploadBoxes.get(field.key());
        if (upload != null) {
            upload.setValue(value);
            return;
        }
        ComboBox<String> box = charsetBoxes.get(field.key());
        if (box != null) {
            if (value == null || value.isEmpty()) {
                box.setValue(null);
                box.getEditor().setText("");
            } else {
                box.setValue(value);
                box.getEditor().setText(value);
            }
            return;
        }
        TextField textField = textFields.get(field.key());
        if (textField != null) {
            textField.setText(value == null ? "" : value);
        }
    }

    /** 点上传框时开文件选择框；选完是复制不是「指路径」，见 {@link #installUpload} */
    private void upload(SettingField field) {
        ManagedSpec spec = field.managed();
        if (spec.directory()) {
            Alert choice = new Alert(Alert.AlertType.CONFIRMATION);
            choice.initOwner(this);
            choice.setTitle("上传 " + field.label());
            choice.setHeaderText(null);
            choice.setContentText("要上传整个文件夹，还是只选里面的"
                    + String.join("、", spec.contents()) + "？");
            ButtonType folder = new ButtonType("选择文件夹…", ButtonBar.ButtonData.OK_DONE);
            ButtonType file = new ButtonType("选择文件…", ButtonBar.ButtonData.OTHER);
            ButtonType cancel = new ButtonType("取消", ButtonBar.ButtonData.CANCEL_CLOSE);
            choice.getButtonTypes().setAll(folder, file, cancel);
            Optional<ButtonType> picked = choice.showAndWait();
            if (picked.isEmpty() || picked.get() == cancel) {
                return;
            }
            if (picked.get() == folder) {
                DirectoryChooser chooser = new DirectoryChooser();
                chooser.setTitle("上传 " + field.label());
                applyInitialDirectory(chooser, currentValue(field));
                File chosen = chooser.showDialog(this);
                if (chosen != null) {
                    installUpload(field, spec, chosen);
                }
            } else {
                FileChooser chooser = new FileChooser();
                chooser.setTitle("上传 " + field.label());
                applyInitialFile(chooser, currentValue(field));
                File chosen = chooser.showOpenDialog(this);
                if (chosen != null) {
                    installUpload(field, spec, chosen);
                }
            }
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("上传 " + field.label());
        applyInitialFile(chooser, currentValue(field));
        File chosen = chooser.showOpenDialog(this);
        if (chosen != null) {
            installUpload(field, spec, chosen);
        }
    }

    /** 拖放先问一句：误拖一下就换了手上这份文件。「重新选择」那条路不弹——文件框本身就得挑一下 */
    private boolean confirmUpload(SettingField field, ManagedSpec spec, File source) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.initOwner(this);
        alert.setTitle("上传 " + field.label());
        alert.setHeaderText(null);
        alert.setContentText(uploadAction(spec) + "，替换用户目录里现在这份？\n\n来源：" + source);
        ButtonType replace = new ButtonType("替换", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = new ButtonType("取消", ButtonBar.ButtonData.CANCEL_CLOSE);
        alert.getButtonTypes().setAll(replace, cancel);
        // 默认落在「取消」上：这个框就是给误拖兜底的，回车不该直接把手上的文件换掉
        Node cancelButton = alert.getDialogPane().lookupButton(cancel);
        if (cancelButton instanceof Button button) {
            button.setDefaultButton(true);
        }
        Node replaceButton = alert.getDialogPane().lookupButton(replace);
        if (replaceButton instanceof Button button) {
            button.setDefaultButton(false);
        }
        Optional<ButtonType> choice = alert.showAndWait();
        return choice.isPresent() && choice.get() == replace;
    }

    /** 确认框正文里「要干什么」的那半句：目录型是搬一套文件，单文件是复制成那个路径 */
    private static String uploadAction(ManagedSpec spec) {
        return spec.directory()
                ? "把里面的 " + String.join("、", spec.contents()) + " 复制到 " + spec.path() + "/"
                : "把文件复制成 " + spec.path();
    }

    /**
     * 把选中的文件复制到用户目录下的受管路径（如 ~/.zllcy-cli-hub/cookies/），再把路径填进上传框；
     * 点框选择和拖文件进来共用这一条。
     * <p>
     * 文件是当场替换的：点「保存」落盘的只是配置里那个路径，点「取消」也不会把文件换回来。
     *
     * @return 成没成（失败已经弹过错误框）
     */
    private boolean installUpload(SettingField field, ManagedSpec spec, File source) {
        Path target = AppPaths.resolveHome(spec.path());
        try {
            // 受管路径与配置里的相对路径都以用户目录 ~/.zllcy-cli-hub 为基准（Config.path 同样按它解析）。
            // 分派在 install(spec, …)：目录型的项要按清单装一套，不能走单文件那条
            ManagedFiles.install(spec, source.toPath(), target);
        } catch (IOException e) {
            // 目标要写绝对路径：界面上只看得到相对路径，出错时得告诉他那是哪个目录
            showError("上传失败", "复制失败：" + e.getMessage()
                    + "\n\n来源：" + source
                    + "\n目标：" + target.toAbsolutePath().normalize()
                    + "\n（目录不可写、文件正被别的程序占用、磁盘空间不足都会走到这里）");
            return false;
        }
        setValue(field, spec.path());
        return true;
    }

    /** 自检用：跳过确认框直接执行受管上传，不弹任何窗口 */
    boolean installUpload(String key, Path source) {
        SettingField field = store.schema().field(key);
        if (field == null || !field.isManaged()) {
            return false;
        }
        return installUpload(field, field.managed(), source.toFile());
    }

    /** 把这一行要的拖拽接收器装到节点上；受管上传框连里面的文字和按钮都装 */
    private void installDropDeep(Node node, SettingField field) {
        installDrop(node, field);
        if (node instanceof javafx.scene.Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                installDropDeep(child, field);
            }
        }
    }

    private void installDrop(Node node, SettingField field) {
        node.setOnDragOver(event -> {
            if (event.getDragboard().hasFiles()) {
                event.acceptTransferModes(TransferMode.COPY);
            }
            event.consume();
        });
        node.setOnDragDropped(event -> {
            Dragboard board = event.getDragboard();
            boolean success = false;
            if (board.hasFiles()) {
                List<File> files = board.getFiles();
                if (files != null && !files.isEmpty()) {
                    success = handleFiles(field, files, true);
                }
            }
            event.setDropCompleted(success);
            event.consume();
        });
    }

    /** 拒绝时弹一句（只认真拖拽，粘贴/程序调用不弹） */
    private void refuseDrop(boolean isDrop, String why) {
        if (isDrop) {
            showWarning("拖拽", why);
        }
    }

    /**
     * 接住送进来的文件：受管行＝上传框那套（复制到受管路径），其余文件/目录行只填路径。
     * 数量或类型不对就提示一句，什么都不改。
     */
    boolean handleFiles(SettingField field, List<File> files, boolean isDrop) {
        if (files == null || files.isEmpty()) {
            return false;
        }
        if (field.kind() != SettingKind.FILE && field.kind() != SettingKind.DIR) {
            // 文本、字符集行本来就没装拖拽接收器，这里再兜一层
            return false;
        }
        ManagedSpec spec = field.managed();
        // 目录型要的是「一套文件」，多个一起拖是自然手势——拿第一个当入口，凑不齐在解析时报错；
        // 单文件行只认一个
        if ((spec == null || !spec.directory()) && files.size() != 1) {
            refuseDrop(isDrop, "一次只能拖一个文件（收到 " + files.size() + " 个）");
            return false;
        }
        File file = files.get(0);
        // 目录型两个形状都收（丢文件夹或里面的一个 exe），以 spec 为准而不是 field.kind
        boolean wantsDirectory = field.kind() == SettingKind.DIR;
        if (spec == null && wantsDirectory != file.isDirectory()) {
            refuseDrop(isDrop, "这一行要的是" + (wantsDirectory ? "目录" : "文件")
                    + "，拖进来的是" + (wantsDirectory ? "文件" : "目录") + "：\n" + file);
            return false;
        }
        if (spec != null) {
            // 上传是写盘：只认真拖拽，别让非拖拽入口误把已上传的那份换了
            return isDrop && confirmUpload(field, spec, file) && installUpload(field, spec, file);
        }
        // 这条只改界面，粘进来的文件也照填
        setPath(field, file);
        return true;
    }

    /** 自检用：按配置键接文件 */
    boolean handleFiles(String key, List<File> files, boolean isDrop) {
        SettingField field = store.schema().field(key);
        return field != null && handleFiles(field, files, isDrop);
    }

    private HBox buildButtons() {
        Button restore = new Button("恢复内置默认");
        UiIcon.RETRY.apply(restore);
        restore.setId("restoreBtn");
        restore.getStyleClass().add("secondary-button");
        restore.setOnAction(event -> restoreDefaults());

        Button save = new Button("保存");
        UiIcon.SAVE.apply(save);
        save.setId("saveBtn");
        save.getStyleClass().add("primary-button");
        save.setDefaultButton(true);
        save.setOnAction(event -> save());

        Button cancel = new Button("取消");
        cancel.setId("cancelBtn");
        cancel.getStyleClass().add("secondary-button");
        cancel.setCancelButton(true);
        cancel.setOnAction(event -> close());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox buttons = new HBox(8, restore, spacer, save, cancel);
        buttons.getStyleClass().add("config-buttons");
        buttons.setAlignment(Pos.CENTER_LEFT);
        buttons.setPadding(new Insets(12, 20, 14, 20));
        return buttons;
    }

    /** 把各控件填回内置默认值；保存后即按默认值写入全部配置项 */
    private void restoreDefaults() {
        for (SettingField field : store.schema().fields()) {
            setValue(field, base.getProperty(field.key(), ""));
        }
    }

    /** 从控件读回一份配置；空串有意义（表示「关掉这一项」），不要过滤 */
    Properties collect() {
        Properties edited = new Properties();
        for (SettingField field : store.schema().fields()) {
            edited.setProperty(field.key(), currentValue(field).trim());
        }
        return edited;
    }

    private String currentValue(SettingField field) {
        ComboBox<String> box = charsetBoxes.get(field.key());
        if (box != null) {
            // 可编辑下拉框的当前文本走 editor：只看 getValue() 拿不到手打的
            String text = box.getEditor().getText();
            return text == null ? "" : text;
        }
        UploadBox upload = uploadBoxes.get(field.key());
        if (upload != null) {
            return upload.value();
        }
        TextField textField = textFields.get(field.key());
        return textField == null ? "" : textField.getText();
    }

    void save() {
        Properties edited = collect();

        List<String> warnings = validate(edited, store.schema());
        if (!warnings.isEmpty()) {
            Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
            alert.initOwner(this);
            alert.setTitle("确认保存");
            alert.setHeaderText("下面几项看起来有问题：");
            alert.setContentText(String.join("\n", warnings) + "\n\n仍要保存吗？");
            ButtonType save = new ButtonType("仍要保存", ButtonBar.ButtonData.OK_DONE);
            ButtonType cancel = new ButtonType("取消", ButtonBar.ButtonData.CANCEL_CLOSE);
            alert.getButtonTypes().setAll(save, cancel);
            Optional<ButtonType> choice = alert.showAndWait();
            if (choice.isEmpty() || choice.get() != save) {
                return;
            }
        }

        try {
            store.save(edited);
        } catch (IOException e) {
            showError("保存失败", "写入失败：" + e.getMessage());
            return;
        } catch (IllegalStateException e) {
            // ConfigStore 读现有覆盖文件（JSON 格式错误）失败会抛这个
            showError("保存失败", "配置无效：" + e.getMessage());
            return;
        }
        saved = true;
        close();
    }

    /**
     * 只挑「多半是写错了」的项出来；空值一律放过（留空是关掉这一项的正常写法）。
     * <p>
     * 路径类的一项都不查：受管行「文件不在就显示成空」，保存时再弹一句只是重复、还挡住保存；
     * 下载目录不存在是正常的，会自动建。
     */
    static List<String> validate(Properties edited, SettingsSchema schema) {
        List<String> warnings = new ArrayList<>();
        for (SettingField field : schema.fields()) {
            if (field.kind() != SettingKind.CHARSET) {
                continue;
            }
            String value = edited.getProperty(field.key(), "").trim();
            if (value.isEmpty()) {
                continue;
            }
            if (!isSupportedCharset(value)) {
                warnings.add("· " + field.key() + " 不是有效的字符集：" + value);
            }
        }
        return warnings;
    }

    private static boolean isSupportedCharset(String name) {
        try {
            return Charset.isSupported(name);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private void showWarning(String title, String message) {
        showAlert(Alert.AlertType.WARNING, title, message);
    }

    private void showError(String title, String message) {
        showAlert(Alert.AlertType.ERROR, title, message);
    }

    private void showAlert(Alert.AlertType type, String title, String message) {
        Alert alert = new Alert(type);
        alert.initOwner(this);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    private static boolean isInside(Node container, EventTarget target) {
        if (!(target instanceof Node node)) {
            return false;
        }
        while (node != null) {
            if (node == container) {
                return true;
            }
            node = node.getParent();
        }
        return false;
    }

    /**
     * 受管行的上传框：点它或把文件拖进来，走的都是「复制到用户目录下的受管路径」
     * （{@link #installUpload}）。
     * <p>
     * 值是值、显示是显示：<b>目标不在就显示成空的提示语</b>（哪怕配置里写着路径），保存仍写原值
     */
    final class UploadBox extends HBox {

        private final SettingField field;
        private final ManagedSpec spec;
        private final Label text = new Label();
        private final HBox actions = new HBox(6);
        private String value;

        UploadBox(SettingField field, ManagedSpec spec, String value) {
            this.field = field;
            this.spec = spec;
            setSpacing(8);
            setAlignment(Pos.CENTER_LEFT);
            getStyleClass().add("upload-box");
            setPadding(new Insets(9, 12, 9, 12));
            setMaxWidth(Double.MAX_VALUE);
            // 「只用得到哪几个文件」放 tooltip 而不是标签里：标签会被撑宽
            Tooltip.install(this, new Tooltip("点此选择 " + spec.what()
                    + "，也可以从资源管理器直接拖进来"
                    + (spec.directory() ? "；会装里面的 " + String.join("、", spec.contents())
                    + "（别的文件用不到）" : "")));

            text.getStyleClass().add("upload-text");
            HBox.setHgrow(text, Priority.ALWAYS);
            // 文字上的点击会冒泡到框本身；按钮区里的点击要排除，免得按「清除」又弹出文件选择框
            setOnMouseClicked(event -> {
                if (isInside(actions, event.getTarget())) {
                    return;
                }
                upload(this.field);
            });

            Button reselect = new Button("重新选择");
            reselect.setId("reselect-" + idKey(field.key()));
            reselect.getStyleClass().add("link-button");
            reselect.setOnAction(event -> upload(this.field));

            // 清空只是把这一项关掉，用户目录里已复制过去的那份文件不动
            Button clear = new Button("清除");
            clear.setId("clear-" + idKey(field.key()));
            clear.getStyleClass().add("link-button");
            clear.setOnAction(event -> setValue(""));

            actions.getChildren().addAll(reselect, clear);
            actions.setAlignment(Pos.CENTER_RIGHT);

            getChildren().addAll(text, actions);
            setValue(value);
        }

        String value() {
            return value == null ? "" : value;
        }

        String displayText() {
            return text.getText();
        }

        boolean showingPlaceholder() {
            return text.getStyleClass().contains("placeholder");
        }

        void setValue(String newValue) {
            this.value = newValue == null ? "" : newValue;
            // 目标不在就当成空来显示，值本身照旧留着（保存写的还是原值）：空框 = 这块还没传东西
            boolean set = ManagedFiles.present(spec, this.value);
            text.setText(set ? this.value : "把 " + spec.what() + " 拖到这里，或点击选择");
            // 提示语才用灰色；有值时用回原色，灰的像是禁用了
            if (set) {
                text.getStyleClass().remove("placeholder");
            } else if (!text.getStyleClass().contains("placeholder")) {
                text.getStyleClass().add("placeholder");
            }
            actions.setVisible(set);
            actions.setManaged(set);
            requestLayout();
        }
    }
}
