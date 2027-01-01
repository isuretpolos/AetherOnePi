package de.isuret.polos.aopi.analysis;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Cell;
import com.badlogic.gdx.scenes.scene2d.ui.Dialog;
import com.badlogic.gdx.scenes.scene2d.ui.HorizontalGroup;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.ui.Value;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.utils.Align;
import de.isuret.polos.aopi.session.CachedHotbits;
import de.isuret.polos.aopi.settings.ApplicationSettings;
import de.isuret.polos.aopi.settings.Setting;

import java.io.InterruptedIOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** UI owns immutable completed results; the worker owns list IO and all random draws. */
public class AnalysisPage extends Table {

    private final Skin skin;
    private final Stage stage;
    private final RateRepository rates;
    private final AnalysisStore store;
    private final ApplicationSettings settings;
    private final Runnable selectionChanged;
    private final RateFilePicker filePicker;
    private final Consumer<AnalysisResult> saveToCase;
    private final Runnable consumed;
    private final Supplier<String> caseId;
    private final AnalysisEngine engine;
    private final List<TextButton> controls = new ArrayList<>();
    private final Label status;
    private final Label selectedLabel;
    private final Label targetVitality;
    private final TextField filter;
    private final Table guidance = new Table();
    private final Label selectionPrompt;
    private final Cell<Label> selectionCell;
    private String selectionMessage = "";
    private boolean showAnalyzeHint;
    private final Table firstImport = new Table();
    private final Table hotbitsHelp = new Table();
    private final Cell<Table> hotbitsHelpCell;
    private final AnalysisResultsTable results;
    private final Table resultFooter = new Table();
    private final Table summary = new Table();
    private final Table commands = new Table();
    private final Table information = new Table();
    private final TextButton stop;
    private final TextButton analyze;
    private final TextButton gvNext;
    private final TextButton gvAll;
    private TextButton recheckGv;
    private boolean recheckAllowed;
    private final TextButton copy;
    private final TextButton save;
    private final TextButton importLists;
    private final TextButton broadcast;
    private Consumer<List<String>> broadcastAction;
    private java.util.function.Function<String, String> queueAction;
    private final List<TextButton> queueButtons = new ArrayList<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "aopi-analysis");
        thread.setDaemon(true);
        return thread;
    });
    private volatile Thread activeThread;
    private volatile boolean cancelled;
    private volatile boolean disposed;
    private volatile String progress = "";
    private volatile String calculationProgress = "";
    private volatile long drawsUsed;
    private final Object completionLock = new Object();
    private boolean committed;
    private boolean busy;
    private String selected;
    private String resultCaseId;
    private AnalysisResult result;
    private AnalysisResultSort sortColumn = AnalysisResultSort.RANK;
    private boolean sortDescending;

    public AnalysisPage(Skin skin, Stage stage, RateRepository rates, AnalysisStore store,
                        CachedHotbits hotbits, ApplicationSettings settings, RateFilePicker filePicker,
                        Consumer<AnalysisResult> saveToCase, Runnable consumed, Supplier<String> caseId,
                        Runnable selectionChanged, Consumer<String> openWebsite) {
        this.skin = skin;
        results = new AnalysisResultsTable(skin);
        this.stage = stage;
        this.rates = rates;
        this.store = store;
        this.settings = settings;
        this.selectionChanged = selectionChanged;
        this.filePicker = filePicker;
        this.saveToCase = saveToCase;
        this.consumed = consumed;
        this.caseId = caseId;
        engine = new AnalysisEngine(bound -> {
            if (cancelled) {
                throw new InterruptedIOException("Analysis cancelled.");
            }
            int value = hotbits.nextInt(bound);
            drawsUsed++;
            progress = calculationProgress + " | Draws used: " + drawsUsed;
            return value;
        }, message -> {
            calculationProgress = message;
            progress = message + " | Draws used: " + drawsUsed;
        });
        top().left();
        defaults().growX().spaceBottom(6);
        commands.top().left();
        commands.setName("analysis-commands");
        commands.defaults().growX();
        information.top().left();
        information.setName("analysis-information");
        targetVitality = new Label("Target GV: --", skin, "accent");
        targetVitality.setName("analysis-target-gv");
        selectedLabel = new Label("No rate list selected.", skin, "muted");
        selectedLabel.setEllipsis(true);
        selectedLabel.setAlignment(Align.right);
        selectedLabel.setName("analysis-selected");
        add(commands).row();
        HorizontalGroup actions = new HorizontalGroup().wrap().left().rowLeft().space(8).wrapSpace(8);
        actions.addActor(button("SELECT DATA", "analysis-select", this::chooseRates));
        importLists = button("IMPORT LISTS", "analysis-import", this::importRates);
        actions.addActor(importLists);
        analyze = button("ANALYZE", "analysis-run", this::analyze);
        actions.addActor(analyze);
        stop = button("STOP", "analysis-stop", this::stop);
        actions.addActor(stop);
        gvNext = button("GV (NEXT)", "analysis-gv-next", () -> checkVitality(false));
        actions.addActor(gvNext);
        gvAll = button("GV TOP 20", "analysis-gv-all", () -> checkVitality(true));
        actions.addActor(gvAll);
        copy = button("COPY RESULTS", "analysis-copy", () -> Gdx.app.getClipboard().setContents(result.asText()));
        actions.addActor(copy);
        broadcast = button("BROADCAST", "analysis-broadcast", () ->
                broadcastAction.accept(result.rows().stream().map(AnalysisResult.Row::name).toList()));
        actions.addActor(broadcast);
        save = button("SAVE TO CURRENT CASE", "analysis-save-case", () -> saveToCase.accept(result));
        actions.addActor(save);
        actions.addActor(button("CLEAR", "analysis-clear", this::clearResult));
        commands.add(actions).row();
        status = paragraph("Ready.");
        status.setName("analysis-status");
        add(information).row();
        filter = new TextField("", skin);
        filter.setName("analysis-filter");
        filter.setMessageText("Filter results by rate, classification, or subfamily...");
        filter.setProgrammaticChangeEvents(true);
        filter.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                rebuildResults();
            }
        });
        information.add(targetVitality).padRight(8);
        information.add(status).width(com.badlogic.gdx.scenes.scene2d.ui.Value.percentWidth(0.14f, information))
                .minWidth(0).padRight(12);
        information.add(filter).growX().minWidth(80).minHeight(42);
        information.add(selectedLabel).width(com.badlogic.gdx.scenes.scene2d.ui.Value.percentWidth(0.28f, information))
                .minWidth(0).padLeft(8);
        add(firstImport).row();
        hotbitsHelp.add(paragraph("You need so called 'hotbits' for a real radionics analysis. "
                + "Go to HOTBITS tab and collect them.")).growX().padBottom(8).row();
        hotbitsHelp.add(button("HOW TO COLLECT HOTBITS VIDEO", "analysis-hotbits-video",
                () -> openWebsite.accept("https://youtu.be/IY3JD9TvtqM?si=Yw_R7TpU18nmw-Gk&t=641"))).left();
        // Keep hidden labels attached so font changes also refresh their glyph caches.
        hotbitsHelpCell = add(hotbitsHelp).growX();
        setHotbitsAvailable(true);
        row();
        add(guidance).row();
        selectionPrompt = paragraph("");
        selectionPrompt.setName("analysis-selection-prompt");
        selectionCell = add(selectionPrompt).growX();
        row();
        results.top().left();
        ScrollPane resultColumns = new ScrollPane(results, skin);
        resultColumns.setName("analysis-result-columns");
        resultColumns.setScrollingDisabled(false, true);
        resultColumns.setFadeScrollBars(false);
        resultColumns.setOverscroll(false, false);
        add(resultColumns).minHeight(com.badlogic.gdx.scenes.scene2d.ui.Value.prefHeight).row();
        summary.setName("analysis-summary");
        summary.top().right();
        add(resultFooter).row();
        String starter = Gdx.files.internal("analysis/ANALYSIS_TIME.txt").readString("UTF-8");
        record InitialLists(String selected, boolean imported) {
        }
        runJob(() -> {
            rates.ensureStarter(starter);
            return new InitialLists(rates.findSelection(settings.getLastRateList()), rates.hasImportedLists(starter));
        }, lists -> {
            if (!lists.imported()) {
                showFirstImport();
            }
            selectList(lists.selected());
            runJob(store::load, restored -> {
                if (restored != null) {
                    showResult(restored, null);
                    status.setText("Analysis restored.");
                } else {
                    status.setText("Ready.");
                }
            });
        });
    }

    private void showFirstImport() {
        firstImport.add(paragraph("You have currently no rate lists imported. Click on IMPORT LISTS to import some "
                + "rate lists or click on the button IMPORT LISTS FROM GITHUB.")).growX().padBottom(8).row();
        firstImport.add(button("IMPORT LISTS FROM GITHUB", "analysis-import-github", () -> {
            importLists(rates::importFromGitHub);
            progress = "Downloading rate lists from GitHub...";
        })).left().row();
    }

    private void analyze() {
        String list = selected;
        String context = caseId.get();
        boolean high = settings.isEnabled(Setting.HIGH_MAX_HIT);
        AnalysisResult previous = context.equals(resultCaseId) ? result : null;
        runJob(() -> {
            AnalysisResult completed = engine.analyze(list, rates.read(list), high, previous);
            persistCompleted(completed);
            return completed;
        }, completed -> {
            showResult(completed, context);
            showGuidance("Now check the General Vitality (GV) of the target and each rate by repeatingly pressing "
                    + "the ENTER or RETURN key on your keyboard or you can just click on the GV TOP 20 "
                    + "for an automatic check of target and all rates.");
            status.setText("Analysis complete.");
        });
    }

    private void clearResult() {
        runJob(() -> {
            store.clear();
            return Boolean.TRUE;
        }, ignored -> {
            resetResults("");
            status.setText("Analysis cleared.");
        });
    }

    private void resetResults(String message) {
        recheckAllowed = false;
        showAnalyzeHint = false;
        result = null;
        resultCaseId = null;
        showGuidance(message);
        filter.setText("");
        rebuildResults();
    }

    private void showGuidance(String message) {
        guidance.clearChildren();
        if (!message.isEmpty()) {
            Label instructions = paragraph(message);
            instructions.setName("analysis-guidance");
            guidance.add(instructions).growX();
        }
    }

    private void allowRecheck() {
        recheckAllowed = true;
        rebuildResults();
        update();
        status.setText("GV unlocked. Press RETURN or choose a GV button.");
    }

    private void checkVitality(boolean all) {
        if (busy || result == null || (all ? gvAll : gvNext).isDisabled()) {
            return;
        }
        guidance.clearChildren();
        // Keep the completed values on screen and on disk until the next check succeeds.
        AnalysisResult snapshot = recheckAllowed
                ? new AnalysisResult(result.id(), result.created(), result.database(), result.hitLimit(),
                result.trials(), null, result.rows())
                : result;
        runJob(() -> {
            AnalysisResult checked = engine.checkVitality(snapshot, all);
            persistCompleted(checked);
            return checked;
        }, checked -> {
            showResult(checked, resultCaseId);
            status.setText(all ? "Top 20 GV checked." : "GV checked.");
        });
    }

    public void showResult(AnalysisResult snapshot) {
        showResult(snapshot, caseId.get());
    }

    private void showResult(AnalysisResult snapshot, String context) {
        if (busy) {
            status.setText("Stop or finish the current analysis before opening history.");
            return;
        }
        // Older history remains intact on disk; the working view uses the current 20-rate limit.
        result = new AnalysisResult(snapshot.id(), snapshot.created(), snapshot.database(), snapshot.hitLimit(),
                snapshot.trials(), snapshot.generalVitality(),
                snapshot.rows().subList(0, Math.min(AnalysisEngine.RESULT_LIMIT, snapshot.rows().size())));
        resultCaseId = context;
        recheckAllowed = false;
        guidance.clearChildren();
        rebuildResults();
        update();
    }

    private void chooseRates() {
        runJob(() -> {
            var lists = rates.list();
            store.clear();
            return lists;
        }, lists -> {
            resetResults("");
            showAnalyzeHint = true;
            status.setText("Choose a rate list.");
            Dialog dialog = new Dialog("Select rate list", skin) {
                private float previousWidth = -1;
                private float previousHeight = -1;

                @Override
                public void act(float delta) {
                    super.act(delta);
                    if (getStage() != null && (previousWidth != stage.getWidth() || previousHeight != stage.getHeight())) {
                        previousWidth = stage.getWidth();
                        previousHeight = stage.getHeight();
                        setSize(Math.min(680, previousWidth - 48), Math.min(600, previousHeight - 64));
                        setPosition((previousWidth - getWidth()) / 2, (previousHeight - getHeight()) / 2);
                        invalidateHierarchy();
                    }
                }
            };
            dialog.setName("analysis-list-dialog");
            Table choices = new Table();
            choices.top().left();
            TextField search = new TextField("", skin);
            search.setName("analysis-list-search");
            search.setMessageText("Search rate lists...");
            search.setProgrammaticChangeEvents(true);
            Runnable rebuild = () -> {
                choices.clearChildren();
                String query = search.getText().strip().toLowerCase(Locale.ROOT);
                for (RateRepository.ListInfo list : lists) {
                    if (!list.name().toLowerCase(Locale.ROOT).contains(query)) {
                        continue;
                    }
                    TextButton choice = new TextButton(list.name(), skin);
                    choice.setName("analysis-list-" + list.id());
                    choice.getLabel().setWrap(true);
                    choice.pad(12);
                    choice.addListener(new ChangeListener() {
                        @Override
                        public void changed(ChangeEvent event, Actor actor) {
                            selectList(list.id());
                            updateSelectionPrompt();
                            status.setText("List selected.");
                            dialog.hide();
                        }
                    });
                    choices.add(choice).growX().padBottom(8).row();
                }
                if (choices.getChildren().isEmpty()) {
                    choices.add(paragraph("No rate lists match. Import a list or clear your search.")).growX();
                }
            };
            search.addListener(new ChangeListener() {
                @Override
                public void changed(ChangeEvent event, Actor actor) {
                    rebuild.run();
                }
            });
            rebuild.run();
            ScrollPane scroll = new ScrollPane(choices, skin);
            scroll.setScrollingDisabled(true, false);
            scroll.setFadeScrollBars(false);
            scroll.setName("analysis-list-results");
            scroll.setOverscroll(false, false);
            dialog.getContentTable().add(search).growX().pad(12).row();
            dialog.getContentTable().add(scroll).grow().minSize(0).pad(12);
            TextButton cancel = new TextButton("CANCEL", skin);
            cancel.pad(8, 12, 8, 12);
            dialog.button(cancel);
            dialog.key(Input.Keys.ESCAPE, null);
            dialog.show(stage);
            stage.setKeyboardFocus(search);
            stage.setScrollFocus(scroll);
        });
    }

    private void importRates() {
        status.setText("Select rate lists (.txt / .tsv); use Ctrl or Shift to select several files.");
        filePicker.choose(paths -> {
            if (disposed) {
                return;
            }
            if (paths.isEmpty()) {
                status.setText("Import cancelled.");
                return;
            }
            importLists(() -> rates.importFiles(paths));
        }, message -> status.setText(message));
    }

    private void importLists(Callable<RateRepository.ImportResult> source) {
        runJob(() -> {
            var imported = source.call();
            if (!imported.imported().isEmpty()) {
                // The files are already installed. Finish updating the UI even if STOP was just pressed.
                synchronized (completionLock) {
                    committed = true;
                }
                store.clear();
            }
            return imported;
        }, imported -> {
            if (!imported.imported().isEmpty()) {
                firstImport.clearChildren();
                selectList(imported.imported().getLast().id());
                var names = imported.imported().stream().map(RateRepository.ListInfo::name).toList();
                resetResults("You have imported the following rate lists:\n"
                        + String.join("\n", names)
                        + "\n\nNow you can select one with the button SELECT DATA");
            }
            String summary = "Imported " + imported.imported().size() + " rate list(s) into the local rates folder.";
            if (!imported.errors().isEmpty()) {
                summary += " Skipped " + imported.errors().size() + ": " + imported.errors().getFirst();
            }
            status.setText(summary);
        });
    }

    private void rebuildResults() {
        queueButtons.clear();
        results.clearChildren();
        resultFooter.clearChildren();
        if (recheckGv != null) {
            controls.remove(recheckGv);
            recheckGv = null;
        }
        summary.clearChildren();
        results.setNextRate(null);
        targetVitality.setText("Target GV: " + (result == null || result.generalVitality() == null
                ? "--" : result.generalVitality()));
        if (result == null) {
            return;
        }
        String query = filter.getText().strip().toLowerCase(Locale.ROOT);
        for (AnalysisResultSort column : AnalysisResultSort.values()) {
            String direction = column == sortColumn ? (sortDescending ? " v" : " ^") : "";
            Label header = addResultCell(column.heading() + direction, "352843", column == AnalysisResultSort.RATE, false);
            header.setName("analysis-sort-" + column.name().toLowerCase(Locale.ROOT));
            header.setColor(Color.valueOf("C9B0F5"));
            header.addListener(new ClickListener() {
                @Override
                public void clicked(InputEvent event, float x, float y) {
                    sortDescending = column == sortColumn && !sortDescending;
                    sortColumn = column;
                    rebuildResults();
                }
            });
        }
        addResultCell("", "352843", false, false);
        results.row();
        AnalysisSummary counts = new AnalysisSummary();
        int shown = 0;
        int nextRate = AnalysisEngine.nextVitalityRate(result);
        if (result.generalVitality() != null && nextRate == -1 && !result.rows().isEmpty()) {
            Label broadcastHint = paragraph("Now you can broadcast single rates by clicking QUEUE or go to the "
                    + "BROADCAST tab and click USE ANALYSIS button to broadcast the entire list in your current analysis.");
            broadcastHint.setName("analysis-broadcast-hint");
            Table instructions = new Table();
            instructions.add(broadcastHint).colspan(2).growX().padBottom(12).row();
            if (!recheckAllowed) {
                recheckGv = button("RE-CHECK GV", "analysis-recheck-gv", this::allowRecheck);
                recheckGv.setDisabled(busy);
                instructions.add(recheckGv).left().padRight(12);
                instructions.add(paragraph("If you want to check again the GV of the target and rates, click on this button."))
                        .growX();
            }
            resultFooter.add(instructions).growX().top().padRight(16);
            resultFooter.add(summary).top();
        } else {
            resultFooter.add(summary).expandX().right();
        }
        for (int index : sortColumn.indices(result, sortDescending)) {
            AnalysisResult.Row row = result.rows().get(index);
            if (!(row.name() + " " + row.classification() + " " + row.subfamily()).toLowerCase(Locale.ROOT).contains(query)) {
                continue;
            }
            counts.add(row.classification(), row.subfamily());
            shown++;
            String background = shown % 2 == 0 ? "211C2D" : "292238";
            addResultCell(Integer.toString(index + 1), background, false, true);
            addResultCell(Integer.toString(row.energeticValue()), background, false, true);
            Label name = addResultCell(row.name(), background, true, false);
            name.setName("analysis-result-" + index);
            if (index == nextRate) {
                results.setNextRate(name);
            }
            if (safeUrl(row.url())) {
                name.setColor(Color.valueOf("89C9F0"));
                name.addListener(new ClickListener() {
                    @Override
                    public void clicked(InputEvent event, float x, float y) {
                        Gdx.net.openURI(row.url());
                    }
                });
            }
            addResultCell(row.potency(), background, false, false);
            addResultCell(Integer.toString(row.level()), background, false, true);
            Label vitality = addResultCell(row.generalVitality() == null ? "--" : row.generalVitality().toString(),
                    background, false, true);
            if (row.generalVitality() != null && result.generalVitality() != null
                    && row.generalVitality() >= result.generalVitality()) {
                vitality.setColor(Color.valueOf("85DFAE"));
            }
            addResultCell(Integer.toString(row.recurring()), background, false, true);
            addResultCell(row.classification(), background, false, false);
            addResultCell(row.subfamily(), background, false, false);
            TextButton queue = new TextButton("QUEUE", skin);
            queue.setName("analysis-queue-" + index);
            queue.pad(3, 7, 3, 7);
            queue.setDisabled(busy || queueAction == null);
            queue.addListener(new ChangeListener() {
                @Override
                public void changed(ChangeEvent event, Actor actor) {
                    if (!queue.isDisabled() && queueAction != null) {
                        status.setText(queueAction.apply(row.name()));
                    }
                }
            });
            queueButtons.add(queue);
            results.add(queue).fill();
            results.row();
        }
        if (shown == 0) {
            results.add(paragraph("No rates match the filter.")).colspan(AnalysisResultSort.values().length + 1).growX();
        } else if (counts.hasData()) {
            summary.add(new Label("Summary of Classification and Subfamily", skin, "accent"))
                    .colspan(2).left().padBottom(4).row();
            summary.add(hitTable("CLASSIFICATION", counts.classifications())).top().padRight(12);
            summary.add(hitTable("SUBFAMILY", counts.subfamilies())).top();
        }
    }

    private Table hitTable(String heading, Map<String, Integer> counts) {
        Table table = new Table();
        addCell(table, heading, "352843", true, false);
        addCell(table, "HITS", "352843", false, true);
        table.row();
        int index = 0;
        for (var entry : counts.entrySet()) {
            String background = index++ % 2 == 0 ? "292238" : "211C2D";
            addCell(table, entry.getKey(), background, true, false);
            addCell(table, entry.getValue().toString(), background, false, true);
            table.row();
        }
        return table;
    }

    private void selectList(String id) {
        selected = id;
        selectionMessage = "Rate list " + id + " is selected. Click on ANALYZE or press the CTRL key on your keyboard.";
        selectedLabel.setText(id == null ? "Import a .txt or .tsv rate list." : id);
        String previous = settings.getLastRateList();
        settings.setLastRateList(id);
        if (!previous.equals(settings.getLastRateList())) {
            selectionChanged.run();
        }
    }

    /** Shared table columns keep every result on one compact line, without card padding. */
    private Label addResultCell(String text, String background, boolean expand, boolean numeric) {
        return addCell(results, text, background, expand, numeric);
    }

    private Label addCell(Table table, String text, String background, boolean expand, boolean numeric) {
        var drawable = skin.newDrawable("white", Color.valueOf(background));
        drawable.setLeftWidth(7);
        drawable.setRightWidth(7);
        drawable.setTopHeight(3);
        drawable.setBottomHeight(3);
        Label.LabelStyle style = new Label.LabelStyle(skin.get(Label.LabelStyle.class));
        style.background = drawable;
        Label label = new Label(text, style);
        label.setAlignment(numeric ? Align.right : Align.left);
        var cell = table.add(label).fill().minWidth(com.badlogic.gdx.scenes.scene2d.ui.Value.prefWidth);
        if (expand) {
            cell.expandX();
        }
        return label;
    }

    private boolean safeUrl(String text) {
        try {
            URI uri = URI.create(text);
            return ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private <T> void runJob(Callable<T> task, Consumer<T> success) {
        if (busy || disposed) {
            return;
        }
        busy = true;
        drawsUsed = 0;
        calculationProgress = "Working...";
        synchronized (completionLock) {
            cancelled = false;
            committed = false;
        }
        progress = "Working...";
        update();
        worker.execute(() -> {
            activeThread = Thread.currentThread();
            try {
                T value = task.call();
                synchronized (completionLock) {
                    if (cancelled && !committed) {
                        throw new InterruptedIOException("Analysis cancelled.");
                    }
                }
                Gdx.app.postRunnable(() -> {
                    if (!disposed) {
                        busy = false;
                        success.accept(value);
                        update();
                        consumed.run();
                    }
                });
            } catch (Exception exception) {
                boolean wasCancelled = cancelled || exception instanceof InterruptedIOException;
                Gdx.app.postRunnable(() -> {
                    if (!disposed) {
                        busy = false;
                        status.setText(wasCancelled ? "Cancelled. Previous completed results are kept."
                                : "Analysis operation failed after " + drawsUsed + " draws: " + exception.getMessage());
                        update();
                        consumed.run();
                    }
                });
            } finally {
                activeThread = null;
                Thread.interrupted();
            }
        });
    }

    private void stop() {
        synchronized (completionLock) {
            if (committed) {
                return;
            }
            cancelled = true;
            Thread thread = activeThread;
            if (thread != null) {
                thread.interrupt();
            }
        }
    }

    private void persistCompleted(AnalysisResult completed) throws java.io.IOException {
        // Cancellation and committing are mutually exclusive: a cancelled result cannot replace recovery data.
        synchronized (completionLock) {
            if (cancelled || Thread.currentThread().isInterrupted()) {
                throw new InterruptedIOException("Analysis cancelled.");
            }
            store.save(completed);
            committed = true;
        }
    }

    public void setHotbitsAvailable(boolean available) {
        if (hotbitsHelp.isVisible() == available) {
            hotbitsHelp.setVisible(!available);
            hotbitsHelpCell.height(available ? Value.zero : Value.prefHeight);
            invalidateHierarchy();
        }
    }

    private void updateSelectionPrompt() {
        boolean visible = !busy && result == null && selected != null
                && (!hotbitsHelp.isVisible() || showAnalyzeHint);
        if (visible) {
            selectionPrompt.setText(hotbitsHelp.isVisible()
                    ? "Click now on ANALYZE button or hit the CTRL key for an analysis."
                    : selectionMessage);
        }
        if (selectionPrompt.isVisible() != visible) {
            selectionPrompt.setVisible(visible);
            selectionCell.height(visible ? Value.prefHeight : Value.zero);
            invalidateHierarchy();
        }
    }

    public void update() {
        updateSelectionPrompt();
        queueButtons.forEach(button -> button.setDisabled(busy || queueAction == null));
        controls.forEach(control -> control.setDisabled(busy));
        stop.setDisabled(!busy);
        analyze.setDisabled(busy || selected == null);
        importLists.setDisabled(busy || filePicker == null);
        boolean gvDisabled = busy || result == null || recheckGv != null;
        gvNext.setDisabled(gvDisabled);
        gvAll.setDisabled(gvDisabled);
        copy.setDisabled(busy || result == null);
        broadcast.setDisabled(busy || result == null || broadcastAction == null);
        save.setDisabled(busy || result == null);
        if (busy) {
            status.setText(progress);
        }
    }

    public void triggerAnalysis() {
        if (!analyze.isDisabled()) {
            analyze();
        }
    }

    public AnalysisResult currentResult() {
        return result;
    }

    public void setBroadcastAction(Consumer<List<String>> action) {
        broadcastAction = action;
    }

    public void setQueueAction(java.util.function.Function<String, String> action) {
        queueAction = action;
        update();
    }

    public void triggerVitality() {
        if (!gvNext.isDisabled()) {
            checkVitality(false);
        }
    }

    public boolean allowsShortcuts() {
        if (stage.getKeyboardFocus() instanceof TextField && stage.getKeyboardFocus() != filter) {
            return false;
        }
        for (Actor actor : stage.getActors()) {
            if (actor instanceof Dialog && actor.isVisible()) {
                return false;
            }
        }
        return true;
    }

    public void dispose() {
        disposed = true;
        stop();
        worker.shutdown();
        try {
            worker.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private TextButton button(String text, String id, Runnable action) {
        TextButton button = new TextButton(text, skin);
        button.setName(id);
        button.pad(10, 12, 10, 12);
        button.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                action.run();
            }
        });
        controls.add(button);
        return button;
    }

    private Label paragraph(String text) {
        Label label = new Label(text, skin);
        label.setWrap(true);
        return label;
    }
}
