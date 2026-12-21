package com.otryno.magjrn.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.otryno.magjrn.core.MagJrnCodec;
import com.otryno.magjrn.core.MagJrnEngine;
import com.otryno.magjrn.core.MagJrnResponse;
import com.otryno.magjrn.core.MovementRecord;
import com.otryno.magjrn.ui.console.ConsolePalette;
import com.otryno.magjrn.ui.console.ConsolePanelView;
import com.otryno.magjrn.ui.console.ConsoleSwitchRow;
import com.otryno.magjrn.ui.console.LampIndicatorView;
import com.otryno.magjrn.ui.console.PhysicalKeyButton;
import com.otryno.magjrn.ui.console.RegisterStripView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * MAGJRN Android Alpha 0.2 — «Computer 1959» (IBM 7090-inspired console UI).
 *
 * Pure UI presentation layer: ZERO warehouse business logic lives here.
 * Every state readout, stock balance, checksum, lock, and recovery command
 * comes directly from the unmodified GnuCOBOL MAGJRN engine via MagJrnEngine.
 */
public class MainActivity extends Activity {
    private static final String[] MAT_DESCRIPTIONS = {
            "SOLVENTE NITRO",
            "CARBOLINE PROTETTIVO",
            "KIT ZINCATURA"
    };
    private static final String MAT_UNIT = "UN";
    private static final char[] MOVE_TYPES = { 'I', 'C', 'U', 'R' };
    private static final String[] MOVE_LABELS = { "[I] INIT", "[C] CAR.", "[U] SCA.", "[R] RETT." };

    private MagJrnEngine engine;
    private final ExecutorService uiWorker = Executors.newSingleThreadExecutor();

    // Persistent console frame
    private LinearLayout rootLayout;
    private LinearLayout headerFrame;
    private LinearLayout navDeck;
    private RegisterStripView registerStrip;
    private LampIndicatorView lampMotor;
    private LampIndicatorView lampIntegrity;
    private LampIndicatorView lampLock;
    private LampIndicatorView lampActivity;
    private LampIndicatorView lampFault;
    private TextView diagBar;
    private ScrollView contentScroll;
    private LinearLayout contentContainer;
    private final Button[] navButtons = new Button[6];
    private int activeScreen = 0;

    // Live cached telemetry (strictly populated from real COBOL responses)
    private MagJrnResponse lastResponse = null;
    private MagJrnResponse lastVerifyResponse = null;
    private MagJrnResponse lastStockResponse = null;
    private MagJrnResponse lastQueryResponse = null;
    private String lastOpTag = "INIT";
    private boolean lastCallFailed = false;
    private boolean motorReady = false;
    private boolean lockActive = false;

    // Movement form state
    private int selectedTypeIdx = 1; // default Carico [C]
    private int selectedMatIdx = 0;  // default NITRO
    private ConsoleSwitchRow typeSwitch;
    private ConsoleSwitchRow matSwitch;
    private EditText qtyInput;
    private EditText refSeqInput;
    private EditText reasonInput;
    private EditText opidInput;
    private String lastOpid = "";
    private TextView recentMovesView;

    // History state
    private long historyFromSeq = 1;
    private EditText historyFromInput;
    private LinearLayout historyListContainer;
    private TextView historyMetaView;

    // Integrity & recovery state
    private EditText queryOpidInput;
    private TextView integrityStateView;
    private TextView queryResultView;
    private LampIndicatorView lampVerifyOk;
    private LampIndicatorView lampVerifyUnk;
    private LampIndicatorView lampVerifyFail;
    private LampIndicatorView lampQueryResult;

    // Diagnostics state
    private TextView diagDetailView;
    private TextView logView;
    private final StringBuilder logBuffer = new StringBuilder();
    private String engineInfo = "";
    private String journalDir = "";
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm:ss", Locale.ROOT);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        File dir = new File(getFilesDir(), "magjrn");
        journalDir = dir.getAbsolutePath();
        String tmpDir = getCacheDir().getAbsolutePath();

        setupEdgeToEdge();
        buildRootConsole();

        try {
            engine = new MagJrnEngine(journalDir, tmpDir);
            engineInfo = engine.getEngineInfo();
            motorReady = true;
            appendLog("ENGINE INIT OK: " + engineInfo);
            appendLog("ARCHIVE DIR: " + journalDir + " (" + journalDir.length() + "/200 B)");
            updateStatusBank(false);
            showScreen(0);
            runVerify();
        } catch (Throwable t) {
            motorReady = false;
            lastCallFailed = true;
            updateStatusBank(false);
            setDiagBar(DiagState.ERROR, "INIT", "ERRORE AVVIO MOTORE",
                    t.getClass().getSimpleName() + ": " + t.getMessage());
            appendLog("ENGINE INIT ERROR: " + t);
            showScreen(0);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        uiWorker.shutdownNow();
        if (engine != null) {
            engine.close();
        }
    }

    private void setupEdgeToEdge() {
        Window w = getWindow();
        if (w == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
        } else {
            w.setStatusBarColor(ConsolePalette.CHASSIS_BG);
            w.setNavigationBarColor(ConsolePalette.CHASSIS_BG);
        }
    }

    private void buildRootConsole() {
        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setBackgroundColor(ConsolePalette.CHASSIS_BG);

        // --- Persistent top frame ---
        headerFrame = new LinearLayout(this);
        headerFrame.setOrientation(LinearLayout.VERTICAL);
        headerFrame.setBackgroundColor(ConsolePalette.PANEL_BG);
        headerFrame.setPadding(dp(10), dp(8), dp(10), dp(6));

        // Top engraved nameplate row
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("MAGJRN // CONSOLE 1959");
        title.setTextColor(ConsolePalette.TEXT_PRIMARY);
        title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        title.setTextSize(15);
        title.setLetterSpacing(0.08f);
        titleRow.addView(title, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView verBadge = new TextView(this);
        verBadge.setText("ALPHA 0.2");
        verBadge.setTextColor(ConsolePalette.TEXT_PHOSPHOR);
        verBadge.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        verBadge.setTextSize(10);
        verBadge.setPadding(dp(6), dp(2), dp(6), dp(2));
        verBadge.setBackground(ConsolePalette.makeBeveledBox(
                this, ConsolePalette.GREEN_TINT_BG, ConsolePalette.GREEN_DIM, 2f, 1f));
        titleRow.addView(verBadge);
        headerFrame.addView(titleRow);

        // Contract provenance amber notice
        TextView contractTag = new TextView(this);
        contractTag.setText("MODE: CONTRACT_REF · NON ORIGINALI APPROVATI · ARCHIVIO LOCALE");
        contractTag.setTextColor(ConsolePalette.AMBER);
        contractTag.setTypeface(Typeface.MONOSPACE);
        contractTag.setTextSize(8.5f);
        contractTag.setLetterSpacing(0.05f);
        contractTag.setPadding(0, dp(2), 0, dp(4));
        headerFrame.addView(contractTag);

        // IBM 7090 binary register bank
        registerStrip = new RegisterStripView(this);
        headerFrame.addView(registerStrip, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 5-lamp main console status bank
        LinearLayout lampRow = new LinearLayout(this);
        lampRow.setOrientation(LinearLayout.HORIZONTAL);
        lampRow.setGravity(Gravity.CENTER);
        lampRow.setPadding(0, dp(3), 0, dp(2));

        lampMotor = new LampIndicatorView(this, "MOTORE");
        lampIntegrity = new LampIndicatorView(this, "INTEGRITA");
        lampLock = new LampIndicatorView(this, "BLOCCO K");
        lampActivity = new LampIndicatorView(this, "ATTIVITA");
        lampFault = new LampIndicatorView(this, "ANOMALIA");

        for (LampIndicatorView lv : new LampIndicatorView[]{
                lampMotor, lampIntegrity, lampLock, lampActivity, lampFault }) {
            lampRow.addView(lv, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        headerFrame.addView(lampRow);
        rootLayout.addView(headerFrame);

        // Top frame hairline
        rootLayout.addView(makeHairline(ConsolePalette.BEVEL_LIGHT));

        // Persistent compact diagnostic readout bar
        diagBar = new TextView(this);
        diagBar.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        diagBar.setTextSize(10.5f);
        diagBar.setPadding(dp(12), dp(6), dp(12), dp(6));
        diagBar.setTextColor(ConsolePalette.AMBER);
        diagBar.setBackgroundColor(ConsolePalette.AMBER_TINT_BG);
        diagBar.setText("[INIT] IN ATTESA DI VERIFICA ARCHIVIO...");
        rootLayout.addView(diagBar);

        rootLayout.addView(makeHairline(ConsolePalette.RULE_LINE));

        // --- Scrollable active module bay ---
        contentScroll = new ScrollView(this);
        contentScroll.setBackgroundColor(ConsolePalette.CHASSIS_BG);
        contentScroll.setFillViewport(false);
        contentContainer = new LinearLayout(this);
        contentContainer.setOrientation(LinearLayout.VERTICAL);
        contentContainer.setPadding(dp(10), dp(8), dp(10), dp(12));
        contentScroll.addView(contentContainer);
        rootLayout.addView(contentScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // --- Persistent bottom 2x3 module switchboard ---
        rootLayout.addView(makeHairline(ConsolePalette.BEVEL_LIGHT));

        navDeck = new LinearLayout(this);
        navDeck.setOrientation(LinearLayout.VERTICAL);
        navDeck.setBackgroundColor(ConsolePalette.PANEL_BG);
        navDeck.setPadding(dp(6), dp(5), dp(6), dp(6));

        String[] navLabels = {
                "01 QUADRO", "02 GIACENZE", "03 MOVIMENTI",
                "04 STORICO", "05 INTEGRITA", "06 DIAGNOST."
        };
        LinearLayout r1 = new LinearLayout(this);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout r2 = new LinearLayout(this);
        r2.setOrientation(LinearLayout.HORIZONTAL);

        for (int i = 0; i < navLabels.length; i++) {
            final int idx = i;
            Button b = PhysicalKeyButton.create(this, navLabels[i], PhysicalKeyButton.Accent.GREEN,
                    v -> showScreen(idx));
            b.setTextSize(10f);
            b.setMinHeight(dp(44));
            b.setMinimumHeight(dp(44));
            b.setPadding(dp(3), dp(6), dp(3), dp(6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(2), dp(2), dp(2), dp(2));
            if (i < 3) {
                r1.addView(b, lp);
            } else {
                r2.addView(b, lp);
            }
            navButtons[i] = b;
        }
        navDeck.addView(r1);
        navDeck.addView(r2);
        rootLayout.addView(navDeck);

        // Edge-to-edge system bar, display cutout & IME insets
        rootLayout.setOnApplyWindowInsetsListener((v, insets) -> {
            int top, bottom, left, right;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars()
                                | WindowInsets.Type.displayCutout()
                                | WindowInsets.Type.ime());
                top = bars.top;
                bottom = bars.bottom;
                left = bars.left;
                right = bars.right;
            } else {
                top = insets.getSystemWindowInsetTop();
                bottom = insets.getSystemWindowInsetBottom();
                left = insets.getSystemWindowInsetLeft();
                right = insets.getSystemWindowInsetRight();
            }
            headerFrame.setPadding(dp(10) + left, dp(8) + top, dp(10) + right, dp(6));
            contentContainer.setPadding(dp(10) + left, dp(8), dp(10) + right, dp(12));
            navDeck.setPadding(dp(6) + left, dp(5), dp(6) + right, dp(6) + bottom);
            return insets;
        });

        setContentView(rootLayout);
    }

    private void showScreen(int idx) {
        activeScreen = idx;
        for (int i = 0; i < navButtons.length; i++) {
            PhysicalKeyButton.applyActiveState(this, navButtons[i], i == idx, PhysicalKeyButton.Accent.GREEN);
        }
        contentContainer.removeAllViews();
        contentScroll.scrollTo(0, 0);

        switch (idx) {
            case 0:
                buildDashboardScreen();
                break;
            case 1:
                buildStockScreen();
                if (engine != null) {
                    runStatus();
                }
                break;
            case 2:
                buildMovementScreen();
                if (engine != null) {
                    loadRecentMovements();
                }
                break;
            case 3:
                buildHistoryScreen();
                if (engine != null) {
                    runHistory(historyFromSeq);
                }
                break;
            case 4:
                buildIntegrityScreen();
                refreshIntegrityPanel();
                break;
            case 5:
                buildDiagnosticsScreen();
                refreshDiagnosticsPanel();
                break;
        }
    }

    // =========================================================================
    // MOD. 01 · QUADRO PRINCIPALE
    // =========================================================================
    private void buildDashboardScreen() {
        ConsolePanelView sysPanel = new ConsolePanelView(this, "MOD. 01 · QUADRO DI SISTEMA", "UNIT-01");
        MagJrnResponse ref = lastStockResponse != null ? lastStockResponse : lastResponse;

        String sysState;
        int sysColor;
        if (!motorReady) {
            sysState = "MOTORE NON INIZIALIZZATO";
            sysColor = ConsolePalette.RED;
        } else if (lastVerifyResponse == null) {
            sysState = "NON VERIFICATO";
            sysColor = ConsolePalette.AMBER;
        } else if (lastVerifyResponse.isOk()) {
            sysState = "OPERATIVO · INTEGRO";
            sysColor = ConsolePalette.GREEN;
        } else {
            sysState = "ANOMALIA RC=" + String.format(Locale.ROOT, "%02d", lastVerifyResponse.rc);
            sysColor = ConsolePalette.RED;
        }

        sysPanel.addBodyView(makeReadoutLine("STATO GENERALE", sysState, sysColor));
        sysPanel.addBodyView(makeDividerMargin());

        int initCount = 0;
        long totalStock = 0;
        if (ref != null) {
            for (int i = 0; i < 3; i++) {
                if (ref.initialized[i]) {
                    initCount++;
                }
                totalStock += ref.stock[i];
            }
        }

        LinearLayout grid1 = new LinearLayout(this);
        grid1.setOrientation(LinearLayout.HORIZONTAL);
        grid1.addView(makeMetricTile("ARTICOLI", String.valueOf(MagJrnCodec.MATERIALS.length),
                "INIT " + initCount + "/3", ConsolePalette.TEXT_PHOSPHOR), weightLp(1));
        grid1.addView(makeMetricTile("GIACENZA TOT.", ref != null ? String.valueOf(totalStock) : "---",
                MAT_UNIT + " TOTALI", ConsolePalette.TEXT_PHOSPHOR), weightLp(1));
        sysPanel.addBodyView(grid1);

        LinearLayout grid2 = new LinearLayout(this);
        grid2.setOrientation(LinearLayout.HORIZONTAL);
        grid2.addView(makeMetricTile("RECORD JOURNAL", ref != null ? String.valueOf(ref.count) : "---",
                ref != null ? ("SEQ " + ref.seq) : "SEQ ---", ConsolePalette.TEXT_PRIMARY), weightLp(1));
        grid2.addView(makeMetricTile("BLOCCO K", lockActive ? "ATTIVO" : "LIBERO",
                (ref != null && ref.tailLen > 0) ? ("CODA " + ref.tailLen + " B") : "CODA 0 B",
                lockActive ? ConsolePalette.AMBER : ConsolePalette.TEXT_PRIMARY), weightLp(1));
        sysPanel.addBodyView(grid2);

        if (ref != null && !ref.lastChk.isEmpty()) {
            sysPanel.addBodyView(makeMicroLabel("LAST_CHK: " + ref.lastChk + "  |  LAST_TS: " + ref.lastTs));
        }
        contentContainer.addView(sysPanel);

        // Quick stock overview
        ConsolePanelView ovPanel = new ConsolePanelView(this, "SINTESI GIACENZE", "SORGENTE: movimenti.dat");
        for (int i = 0; i < MagJrnCodec.MATERIALS.length; i++) {
            final int matIdx = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(8), dp(8), dp(8), dp(8));
            row.setBackground(ConsolePalette.makeBeveledBox(
                    this, ConsolePalette.PANEL_INNER, ConsolePalette.RULE_LINE, 2f, 1f));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.setMargins(0, dp(2), 0, dp(2));

            LampIndicatorView mini = new LampIndicatorView(this, "");
            if (ref == null) {
                mini.setState(LampIndicatorView.State.OFF, false);
            } else if (!ref.initialized[i]) {
                mini.setState(LampIndicatorView.State.AMBER, false);
            } else if (ref.stock[i] < 0) {
                mini.setState(LampIndicatorView.State.RED, true);
            } else {
                mini.setState(LampIndicatorView.State.GREEN, false);
            }
            row.addView(mini, new LinearLayout.LayoutParams(dp(30), dp(26)));

            LinearLayout txtCol = new LinearLayout(this);
            txtCol.setOrientation(LinearLayout.VERTICAL);
            TextView code = new TextView(this);
            code.setText(MagJrnCodec.MATERIALS[i]);
            code.setTextColor(ConsolePalette.TEXT_PRIMARY);
            code.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            code.setTextSize(12);
            txtCol.addView(code);

            TextView desc = new TextView(this);
            desc.setText(MAT_DESCRIPTIONS[i]);
            desc.setTextColor(ConsolePalette.TEXT_MUTED);
            desc.setTypeface(Typeface.MONOSPACE);
            desc.setTextSize(9.5f);
            txtCol.addView(desc);
            row.addView(txtCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView qty = new TextView(this);
            qty.setText(ref != null ? (ref.stock[i] + " " + MAT_UNIT) : "---");
            qty.setTextColor(ref == null ? ConsolePalette.TEXT_MUTED
                    : (ref.initialized[i] ? ConsolePalette.TEXT_PHOSPHOR : ConsolePalette.AMBER));
            qty.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            qty.setTextSize(13.5f);
            qty.setGravity(Gravity.END);
            row.addView(qty);

            row.setOnClickListener(v -> {
                selectedMatIdx = matIdx;
                showScreen(1);
            });
            ovPanel.addBodyView(row, rlp);
        }
        contentContainer.addView(ovPanel);

        // Quick physical command deck
        ConsolePanelView cmdPanel = new ConsolePanelView(this, "COMANDI RAPIDI", "TASTIERA CONSOLE");
        LinearLayout qr1 = new LinearLayout(this);
        qr1.setOrientation(LinearLayout.HORIZONTAL);
        qr1.addView(PhysicalKeyButton.create(this, "[C] CARICO", PhysicalKeyButton.Accent.GREEN, v -> {
            selectedTypeIdx = 1;
            showScreen(2);
        }), weightLp(1));
        qr1.addView(PhysicalKeyButton.create(this, "[U] SCARICO", PhysicalKeyButton.Accent.AMBER, v -> {
            selectedTypeIdx = 2;
            showScreen(2);
        }), weightLp(1));
        cmdPanel.addBodyView(qr1);

        LinearLayout qr2 = new LinearLayout(this);
        qr2.setOrientation(LinearLayout.HORIZONTAL);
        qr2.addView(PhysicalKeyButton.create(this, "[V] VERIFICA", PhysicalKeyButton.Accent.GREEN,
                v -> runVerify()), weightLp(1));
        qr2.addView(PhysicalKeyButton.create(this, "[H] STORICO", PhysicalKeyButton.Accent.NEUTRAL,
                v -> showScreen(3)), weightLp(1));
        qr2.addView(PhysicalKeyButton.create(this, "[R] RECUPERO", PhysicalKeyButton.Accent.RED,
                v -> confirmAndRecover()), weightLp(1));
        cmdPanel.addBodyView(qr2);
        contentContainer.addView(cmdPanel);
    }

    // =========================================================================
    // MOD. 02 · REGISTRO GIACENZE
    // =========================================================================
    private void buildStockScreen() {
        ConsolePanelView panel = new ConsolePanelView(this, "MOD. 02 · REGISTRO GIACENZE", "SORGENTE UNICA");
        MagJrnResponse ref = lastStockResponse;

        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setPadding(dp(8), dp(4), dp(8), dp(6));
        hdr.addView(makeTableHeader("CODICE / DESCRIZIONE", 1.8f));
        hdr.addView(makeTableHeader("QTÀ", 0.9f, Gravity.END));
        hdr.addView(makeTableHeader("UN", 0.45f, Gravity.CENTER));
        hdr.addView(makeTableHeader("STATO", 0.95f, Gravity.END));
        panel.addBodyView(hdr);
        panel.addBodyView(makeHairline(ConsolePalette.BEVEL_LIGHT));

        for (int i = 0; i < MagJrnCodec.MATERIALS.length; i++) {
            final int matIdx = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(8), dp(10), dp(8), dp(10));
            row.setBackgroundColor((i % 2 == 0) ? ConsolePalette.PANEL_INNER : ConsolePalette.PANEL_BG);

            LinearLayout col1 = new LinearLayout(this);
            col1.setOrientation(LinearLayout.VERTICAL);
            TextView code = new TextView(this);
            code.setText(MagJrnCodec.MATERIALS[i]);
            code.setTextColor(ConsolePalette.TEXT_PRIMARY);
            code.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            code.setTextSize(12.5f);
            col1.addView(code);
            TextView desc = new TextView(this);
            desc.setText(MAT_DESCRIPTIONS[i]);
            desc.setTextColor(ConsolePalette.TEXT_MUTED);
            desc.setTypeface(Typeface.MONOSPACE);
            desc.setTextSize(9f);
            col1.addView(desc);
            row.addView(col1, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.8f));

            TextView qty = new TextView(this);
            String stateText;
            int stateColor;
            if (ref == null) {
                qty.setText("---");
                qty.setTextColor(ConsolePalette.TEXT_MUTED);
                stateText = "ATTESA";
                stateColor = ConsolePalette.TEXT_MUTED;
            } else {
                qty.setText(String.valueOf(ref.stock[i]));
                if (ref.stock[i] < 0) {
                    qty.setTextColor(ConsolePalette.RED);
                    stateText = "ANOMALIA";
                    stateColor = ConsolePalette.RED;
                } else if (!ref.initialized[i]) {
                    qty.setTextColor(ConsolePalette.AMBER);
                    stateText = "NO INIT";
                    stateColor = ConsolePalette.AMBER;
                } else if (ref.stock[i] == 0) {
                    qty.setTextColor(ConsolePalette.AMBER);
                    stateText = "ZERO";
                    stateColor = ConsolePalette.AMBER;
                } else {
                    qty.setTextColor(ConsolePalette.TEXT_PHOSPHOR);
                    stateText = "ATTIVO";
                    stateColor = ConsolePalette.GREEN;
                }
            }
            qty.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            qty.setTextSize(14);
            qty.setGravity(Gravity.END);
            row.addView(qty, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f));

            TextView unit = new TextView(this);
            unit.setText(MAT_UNIT);
            unit.setTextColor(ConsolePalette.TEXT_MUTED);
            unit.setTypeface(Typeface.MONOSPACE);
            unit.setTextSize(10.5f);
            unit.setGravity(Gravity.CENTER);
            row.addView(unit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.45f));

            TextView st = new TextView(this);
            st.setText(stateText);
            st.setTextColor(stateColor);
            st.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            st.setTextSize(10);
            st.setGravity(Gravity.END);
            row.addView(st, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.95f));

            row.setOnClickListener(v -> {
                selectedMatIdx = matIdx;
                showScreen(2);
            });
            panel.addBodyView(row);
            panel.addBodyView(makeHairline(ConsolePalette.RULE_LINE));
        }

        if (ref != null) {
            panel.addBodyView(makeMicroLabel(String.format(Locale.ROOT,
                    "SEQ=%d  |  RECORD=%d  |  CODA_PARZ=%d B\nLAST_CHK=%s  |  LAST_TS=%s",
                    ref.seq, ref.count, ref.tailLen, ref.lastChk, ref.lastTs)));
        }
        panel.addBodyView(makeMicroLabel("Suggerimento: tocca una riga per aprire la registrazione su quel materiale."));

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.addView(PhysicalKeyButton.create(this, "[S] AGGIORNA", PhysicalKeyButton.Accent.NEUTRAL,
                v -> runStatus()), weightLp(1));
        btns.addView(PhysicalKeyButton.create(this, "[V] VERIFICA", PhysicalKeyButton.Accent.GREEN,
                v -> runVerify()), weightLp(1));
        panel.addBodyView(btns);

        contentContainer.addView(panel);
    }

    // =========================================================================
    // MOD. 03 · REGISTRAZIONE MOVIMENTI
    // =========================================================================
    private void buildMovementScreen() {
        ConsolePanelView formPanel = new ConsolePanelView(this, "MOD. 03 · REGISTRAZIONE MOVIMENTI", "OP. [A]");

        formPanel.addBodyView(makeFieldLabel("TIPO OPERAZIONE"));
        typeSwitch = new ConsoleSwitchRow(this, MOVE_LABELS, PhysicalKeyButton.Accent.GREEN,
                selectedTypeIdx, idx -> selectedTypeIdx = idx);
        formPanel.addBodyView(typeSwitch);

        formPanel.addBodyView(makeFieldLabel("ARTICOLO / MATERIALE"));
        matSwitch = new ConsoleSwitchRow(this, MagJrnCodec.MATERIALS, PhysicalKeyButton.Accent.AMBER,
                selectedMatIdx, idx -> selectedMatIdx = idx);
        formPanel.addBodyView(matSwitch);

        formPanel.addBodyView(makeFieldLabel("QUANTITÀ (segno +/- ammesso per Rettifica [R])"));
        qtyInput = makeRecessedInput("es. 10", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
        qtyInput.setText("10");
        formPanel.addBodyView(qtyInput);

        formPanel.addBodyView(makeFieldLabel("SEQ RIFERIMENTO (solo per Rettifica [R], altrimenti 0)"));
        refSeqInput = makeRecessedInput("0", InputType.TYPE_CLASS_NUMBER);
        refSeqInput.setText("0");
        formPanel.addBodyView(refSeqInput);

        formPanel.addBodyView(makeFieldLabel("CAUSALE (max 60 ASCII stampabili)"));
        reasonInput = makeRecessedInput("es. CARICO_MAGAZZINO", InputType.TYPE_CLASS_TEXT);
        formPanel.addBodyView(reasonInput);

        formPanel.addBodyView(makeFieldLabel("IDENTIFICATIVO OPID (UUID · idempotenza)"));
        opidInput = makeRecessedInput("UUID", InputType.TYPE_CLASS_TEXT);
        opidInput.setTextSize(10.5f);
        opidInput.setText(UUID.randomUUID().toString());
        formPanel.addBodyView(opidInput);

        LinearLayout opidRow = new LinearLayout(this);
        opidRow.setOrientation(LinearLayout.HORIZONTAL);
        opidRow.addView(PhysicalKeyButton.create(this, "NUOVO UUID", PhysicalKeyButton.Accent.NEUTRAL,
                v -> opidInput.setText(UUID.randomUUID().toString())), weightLp(1));
        opidRow.addView(PhysicalKeyButton.create(this, "RIUSA ULTIMO", PhysicalKeyButton.Accent.AMBER, v -> {
            if (!lastOpid.isEmpty()) {
                opidInput.setText(lastOpid);
            }
        }), weightLp(1));
        formPanel.addBodyView(opidRow);

        formPanel.addBodyView(PhysicalKeyButton.create(this, "[A] ESEGUI REGISTRAZIONE SU MAGJRN",
                PhysicalKeyButton.Accent.GREEN, v -> confirmAndSubmitMovement()));
        contentContainer.addView(formPanel);

        // Live consultation panel (last 5 movements from COBOL H)
        ConsolePanelView recentPanel = new ConsolePanelView(this, "ULTIME REGISTRAZIONI", "DA movimenti.dat");
        recentMovesView = new TextView(this);
        recentMovesView.setTypeface(Typeface.MONOSPACE);
        recentMovesView.setTextSize(10);
        recentMovesView.setTextColor(ConsolePalette.TEXT_LABEL);
        recentMovesView.setBackground(ConsolePalette.makeBeveledBox(
                this, ConsolePalette.PANEL_INNER, ConsolePalette.RULE_LINE, 2f, 1f));
        recentMovesView.setPadding(dp(8), dp(8), dp(8), dp(8));
        recentMovesView.setText("Caricamento ultimi movimenti...");
        recentPanel.addBodyView(recentMovesView);
        contentContainer.addView(recentPanel);
    }

    private void confirmAndSubmitMovement() {
        if (engine == null || qtyInput == null || refSeqInput == null || reasonInput == null || opidInput == null) {
            return;
        }
        final char type = MOVE_TYPES[selectedTypeIdx];
        final String mat = MagJrnCodec.MATERIALS[selectedMatIdx];
        final int qty = (int) parseLongSafe(qtyInput.getText().toString(), 0);
        final long refSeq = parseLongSafe(refSeqInput.getText().toString(), 0);
        final String reason = reasonInput.getText().toString().trim();
        final String opid = opidInput.getText().toString().trim();

        String typeName;
        switch (type) {
            case 'I': typeName = "INIZIALIZZA (I)"; break;
            case 'C': typeName = "CARICO (C)"; break;
            case 'U': typeName = "SCARICO (U)"; break;
            case 'R': typeName = "RETTIFICA (R)"; break;
            default:  typeName = String.valueOf(type);
        }

        String summary = "Operazione irreversibile sul journal movimenti.dat:\n\n"
                + "TIPO:   " + typeName + "\n"
                + "CODICE: " + mat + "\n"
                + "QTÀ:    " + qty + " " + MAT_UNIT + "\n"
                + "REF:    #" + refSeq + "\n"
                + "CAUSALE:" + (reason.isEmpty() ? " (vuota)" : " " + reason) + "\n"
                + "OPID:   " + opid;

        new AlertDialog.Builder(this)
                .setTitle("CONFERMA REGISTRAZIONE [A]")
                .setMessage(summary)
                .setNegativeButton("ANNULLA", null)
                .setPositiveButton("CONFERMA ED ESEGUI", (d, which) -> {
                    lastOpid = opid;
                    runAsync(() -> engine.append(opid, MagJrnCodec.nowIso(), type, mat, qty, refSeq, reason),
                            "A(" + type + ")", r -> {
                                if (r.isOk() && opidInput != null) {
                                    opidInput.setText(UUID.randomUUID().toString());
                                }
                                loadRecentMovements();
                            });
                })
                .show();
    }

    private void loadRecentMovements() {
        if (engine == null || recentMovesView == null) {
            return;
        }
        runBackgroundQuiet(() -> {
            MagJrnResponse s = engine.status();
            long start = Math.max(1, s.count - 4);
            MagJrnResponse h = engine.history(start, 5);
            return h;
        }, h -> {
            if (recentMovesView == null) {
                return;
            }
            if (!h.isOk()) {
                recentMovesView.setText("Errore lettura: RC=" + h.rc + " " + h.rcLabel);
                return;
            }
            if (h.page.isEmpty()) {
                recentMovesView.setText("Nessuna registrazione presente nel journal.");
                return;
            }
            StringBuilder sb = new StringBuilder();
            for (int i = h.page.size() - 1; i >= 0; i--) {
                MovementRecord m = h.page.get(i);
                sb.append(String.format(Locale.ROOT, "#%05d [%c] %-9s %+d  (%s)\n",
                        m.seq, m.type, m.material, m.delta, m.formattedUtc()));
            }
            recentMovesView.setText(sb.toString().trim());
        });
    }

    // =========================================================================
    // MOD. 04 · STORICO MOVIMENTI
    // =========================================================================
    private void buildHistoryScreen() {
        ConsolePanelView navPanel = new ConsolePanelView(this, "MOD. 04 · REGISTRO STORICO", "OP. [H] · 20/PAG");

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        historyFromInput = makeRecessedInput("SEQ", InputType.TYPE_CLASS_NUMBER);
        historyFromInput.setText(String.valueOf(historyFromSeq));
        LinearLayout.LayoutParams inLp = new LinearLayout.LayoutParams(dp(82), ViewGroup.LayoutParams.WRAP_CONTENT);
        inLp.setMargins(0, dp(2), dp(4), dp(2));
        row.addView(historyFromInput, inLp);

        row.addView(PhysicalKeyButton.create(this, "CARICA", PhysicalKeyButton.Accent.GREEN, v -> {
            historyFromSeq = Math.max(1, parseLongSafe(historyFromInput.getText().toString(), 1));
            runHistory(historyFromSeq);
        }), weightLp(1));
        row.addView(PhysicalKeyButton.create(this, "<< -20", PhysicalKeyButton.Accent.NEUTRAL, v -> {
            historyFromSeq = Math.max(1, historyFromSeq - 20);
            historyFromInput.setText(String.valueOf(historyFromSeq));
            runHistory(historyFromSeq);
        }), weightLp(0.85f));
        row.addView(PhysicalKeyButton.create(this, "+20 >>", PhysicalKeyButton.Accent.NEUTRAL, v -> {
            historyFromSeq += 20;
            historyFromInput.setText(String.valueOf(historyFromSeq));
            runHistory(historyFromSeq);
        }), weightLp(0.85f));
        navPanel.addBodyView(row);

        navPanel.addBodyView(PhysicalKeyButton.create(this, "VAI AGLI ULTIMI 20 RECORD",
                PhysicalKeyButton.Accent.AMBER, v -> {
                    long total = lastResponse != null ? lastResponse.count : 0;
                    historyFromSeq = Math.max(1, total - 19);
                    historyFromInput.setText(String.valueOf(historyFromSeq));
                    runHistory(historyFromSeq);
                }));

        historyMetaView = makeMicroLabel("In attesa di lettura dal journal...");
        navPanel.addBodyView(historyMetaView);
        contentContainer.addView(navPanel);

        historyListContainer = new LinearLayout(this);
        historyListContainer.setOrientation(LinearLayout.VERTICAL);
        contentContainer.addView(historyListContainer);
    }

    private void runHistory(long fromSeq) {
        if (engine == null) {
            return;
        }
        runAsync(() -> engine.history(fromSeq, 20), "H(" + fromSeq + ")", r -> {
            if (historyListContainer == null || historyMetaView == null) {
                return;
            }
            historyListContainer.removeAllViews();
            if (!r.isOk()) {
                historyMetaView.setText("ERRORE LETTURA STORICO: RC=" + r.rc + " " + r.rcLabel + " · " + r.diag);
                historyMetaView.setTextColor(ConsolePalette.RED);
                return;
            }
            historyMetaView.setTextColor(ConsolePalette.TEXT_LABEL);
            historyMetaView.setText(String.format(Locale.ROOT,
                    "PAGINA DA SEQ #%d  |  MOSTRATI: %d  |  TOTALE JOURNAL: %d",
                    fromSeq, r.page.size(), r.count));

            if (r.page.isEmpty()) {
                ConsolePanelView empty = new ConsolePanelView(this, "NESSUN RECORD", "H");
                empty.addBodyView(makeMicroLabel("Nessun movimento trovato a partire da SEQ #" + fromSeq + "."));
                historyListContainer.addView(empty);
                return;
            }

            for (MovementRecord m : r.page) {
                historyListContainer.addView(makeHistoryEntryCard(m));
            }
        });
    }

    private View makeHistoryEntryCard(MovementRecord m) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ConsolePalette.makeBeveledBox(
                this, ConsolePalette.PANEL_BG, ConsolePalette.RULE_LINE, 2f, 1f));
        card.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(2), 0, dp(4));
        card.setLayoutParams(lp);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView seqTv = new TextView(this);
        seqTv.setText(String.format(Locale.ROOT, "#%05d  [%c]  %s", m.seq, m.type, m.material));
        seqTv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        seqTv.setTextColor(ConsolePalette.TEXT_PRIMARY);
        seqTv.setTextSize(11.5f);
        top.addView(seqTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView deltaTv = new TextView(this);
        deltaTv.setText(String.format(Locale.ROOT, "%+d %s", m.delta, MAT_UNIT));
        deltaTv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        deltaTv.setTextSize(12);
        deltaTv.setTextColor(m.delta >= 0 ? ConsolePalette.TEXT_PHOSPHOR : ConsolePalette.AMBER);
        top.addView(deltaTv);
        card.addView(top);

        TextView meta = new TextView(this);
        meta.setText(String.format(Locale.ROOT, "UTC %s  |  qty=%d  ref=#%d  end=%c\n%s\nOPID %s\nCHK  %s",
                m.formattedUtc(), m.qty, m.refSeq, m.endSentinel,
                m.reason.isEmpty() ? "(nessuna causale)" : m.reason,
                m.opid, m.checksum));
        meta.setTypeface(Typeface.MONOSPACE);
        meta.setTextColor(ConsolePalette.TEXT_LABEL);
        meta.setTextSize(9.2f);
        meta.setPadding(0, dp(3), 0, 0);
        card.addView(meta);
        return card;
    }

    // =========================================================================
    // MOD. 05 · INTEGRITA E RECUPERO
    // =========================================================================
    private void buildIntegrityScreen() {
        ConsolePanelView statusPanel = new ConsolePanelView(this, "MOD. 05 · INTEGRITA E RECUPERO", "TELEMETRIA");

        // 3 unambiguous outcome lamps
        LinearLayout threeLamps = new LinearLayout(this);
        threeLamps.setOrientation(LinearLayout.HORIZONTAL);
        threeLamps.setGravity(Gravity.CENTER);
        lampVerifyOk = new LampIndicatorView(this, "OK VERIF.");
        lampVerifyUnk = new LampIndicatorView(this, "NON VER.");
        lampVerifyFail = new LampIndicatorView(this, "FALLITA");
        threeLamps.addView(lampVerifyOk, weightLp(1));
        threeLamps.addView(lampVerifyUnk, weightLp(1));
        threeLamps.addView(lampVerifyFail, weightLp(1));
        statusPanel.addBodyView(threeLamps);

        integrityStateView = new TextView(this);
        integrityStateView.setTypeface(Typeface.MONOSPACE);
        integrityStateView.setTextSize(10.5f);
        integrityStateView.setTextColor(ConsolePalette.TEXT_PRIMARY);
        integrityStateView.setBackground(ConsolePalette.makeBeveledBox(
                this, ConsolePalette.PANEL_INNER, ConsolePalette.RULE_LINE, 2f, 1f));
        integrityStateView.setPadding(dp(10), dp(8), dp(10), dp(8));
        statusPanel.addBodyView(integrityStateView);

        LinearLayout vrRow = new LinearLayout(this);
        vrRow.setOrientation(LinearLayout.HORIZONTAL);
        vrRow.addView(PhysicalKeyButton.create(this, "[V] VERIFICA", PhysicalKeyButton.Accent.GREEN,
                v -> runVerify()), weightLp(1));
        vrRow.addView(PhysicalKeyButton.create(this, "[R] RECUPERO", PhysicalKeyButton.Accent.RED,
                v -> confirmAndRecover()), weightLp(1));
        statusPanel.addBodyView(vrRow);

        LinearLayout kuRow = new LinearLayout(this);
        kuRow.setOrientation(LinearLayout.HORIZONTAL);
        kuRow.addView(PhysicalKeyButton.create(this, "[K] ACQUIS. LOCK", PhysicalKeyButton.Accent.AMBER,
                v -> runSimple('K', "K")), weightLp(1));
        kuRow.addView(PhysicalKeyButton.create(this, "[U] RILASC. LOCK", PhysicalKeyButton.Accent.NEUTRAL,
                v -> runSimple('U', "U")), weightLp(1));
        statusPanel.addBodyView(kuRow);
        contentContainer.addView(statusPanel);

        ConsolePanelView qPanel = new ConsolePanelView(this, "INTERROGAZIONE OPID", "OP. [Q]");
        queryOpidInput = makeRecessedInput("UUID da interrogare", InputType.TYPE_CLASS_TEXT);
        queryOpidInput.setTextSize(10.5f);
        queryOpidInput.setText(lastOpid);
        qPanel.addBodyView(queryOpidInput);

        LinearLayout qRow = new LinearLayout(this);
        qRow.setOrientation(LinearLayout.HORIZONTAL);
        qRow.setGravity(Gravity.CENTER_VERTICAL);
        qRow.addView(PhysicalKeyButton.create(this, "[Q] INTERROGA OPID", PhysicalKeyButton.Accent.GREEN,
                v -> runQueryOpid()), weightLp(2));
        lampQueryResult = new LampIndicatorView(this, "ESITO Q");
        qRow.addView(lampQueryResult, weightLp(1));
        qPanel.addBodyView(qRow);

        queryResultView = makeMicroLabel("Nessuna interrogazione [Q] eseguita in questa sessione.");
        qPanel.addBodyView(queryResultView);
        contentContainer.addView(qPanel);
    }

    private void refreshIntegrityPanel() {
        if (integrityStateView == null || lampVerifyOk == null) {
            return;
        }
        if (lastVerifyResponse == null) {
            lampVerifyOk.setState(LampIndicatorView.State.OFF, false);
            lampVerifyUnk.setState(LampIndicatorView.State.AMBER, false);
            lampVerifyFail.setState(LampIndicatorView.State.OFF, false);
        } else if (lastVerifyResponse.isOk()) {
            lampVerifyOk.setState(LampIndicatorView.State.GREEN, false);
            lampVerifyUnk.setState(LampIndicatorView.State.OFF, false);
            lampVerifyFail.setState(LampIndicatorView.State.OFF, false);
        } else {
            lampVerifyOk.setState(LampIndicatorView.State.OFF, false);
            lampVerifyUnk.setState(LampIndicatorView.State.OFF, false);
            lampVerifyFail.setState(LampIndicatorView.State.RED, true);
        }

        String jState;
        if (lastVerifyResponse == null) {
            jState = "NON VERIFICATA";
        } else if (lastVerifyResponse.rc == 0) {
            jState = "INTEGRO (RC=00)";
        } else if (lastVerifyResponse.rc == 11) {
            jState = "CODA PARZIALE RILEVATA (RC=11)";
        } else if (lastVerifyResponse.rc == 10) {
            jState = "CORRUZIONE / INTEGRITA (RC=10)";
        } else {
            jState = "ERRORE RC=" + String.format(Locale.ROOT, "%02d (%s)",
                    lastVerifyResponse.rc, lastVerifyResponse.rcLabel);
        }

        MagJrnResponse ref = lastVerifyResponse != null ? lastVerifyResponse : lastResponse;
        integrityStateView.setText(String.format(Locale.ROOT,
                "JOURNAL:  %s\nLOCK [K]: %s\nRECORD:   %s\nSEQ:      %s\nCODA:     %s\nLAST_CHK: %s\nDIAG:     %s",
                jState,
                lockActive ? "ATTIVO (detenuto dal motore)" : "LIBERO",
                ref != null ? String.valueOf(ref.count) : "---",
                ref != null ? String.valueOf(ref.seq) : "---",
                ref != null ? (ref.tailLen + " B") : "---",
                ref != null ? ref.lastChk : "---",
                ref != null && !ref.diag.isEmpty() ? ref.diag : "-"));

        if (lampQueryResult != null && queryResultView != null) {
            if (lastQueryResponse == null) {
                lampQueryResult.setState(LampIndicatorView.State.OFF, false);
            } else if (!lastQueryResponse.isOk()) {
                lampQueryResult.setState(LampIndicatorView.State.RED, true);
                queryResultView.setText("ERRORE [Q]: RC=" + lastQueryResponse.rc + " " + lastQueryResponse.diag);
            } else if (lastQueryResponse.found) {
                lampQueryResult.setState(LampIndicatorView.State.GREEN, false);
                queryResultView.setText("TROVATO nel journal (SEQ=" + lastQueryResponse.seq + ")");
            } else {
                lampQueryResult.setState(LampIndicatorView.State.AMBER, false);
                queryResultView.setText("ASSENTE nel journal (nessuna occorrenza)");
            }
        }
    }

    private void confirmAndRecover() {
        if (engine == null) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("CONFERMA RECUPERO [R]")
                .setMessage("Avviare la procedura transazionale di recupero MAGJRN [R] su movimenti.dat?\n\n"
                        + "Eventuali code parziali o manifest pendenti verranno elaborati preservando backup e archivi orfani.")
                .setNegativeButton("ANNULLA", null)
                .setPositiveButton("ESEGUI RECUPERO", (d, which) -> runSimple('R', "R"))
                .show();
    }

    // =========================================================================
    // MOD. 06 · DIAGNOSTICA SISTEMA
    // =========================================================================
    private void buildDiagnosticsScreen() {
        ConsolePanelView infoPanel = new ConsolePanelView(this, "MOD. 06 · DIAGNOSTICA MOTORE", "SISTEMA");
        diagDetailView = new TextView(this);
        diagDetailView.setTypeface(Typeface.MONOSPACE);
        diagDetailView.setTextSize(10f);
        diagDetailView.setTextColor(ConsolePalette.TEXT_PRIMARY);
        diagDetailView.setBackground(ConsolePalette.makeBeveledBox(
                this, ConsolePalette.PANEL_INNER, ConsolePalette.RULE_LINE, 2f, 1f));
        diagDetailView.setPadding(dp(10), dp(8), dp(10), dp(8));
        infoPanel.addBodyView(diagDetailView);
        infoPanel.addBodyView(PhysicalKeyButton.create(this, "[V] RIESEGUI VERIFICA MOTORE",
                PhysicalKeyButton.Accent.GREEN, v -> runVerify()));
        contentContainer.addView(infoPanel);

        ConsolePanelView logPanel = new ConsolePanelView(this, "REGISTRO EVENTI CONSOLE", "SESSIONE");
        logView = new TextView(this);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setTextSize(9.5f);
        logView.setTextColor(ConsolePalette.TEXT_PHOSPHOR);
        logView.setBackground(ConsolePalette.makeBeveledBox(
                this, ConsolePalette.CHASSIS_BG, ConsolePalette.RULE_LINE, 2f, 1f));
        logView.setPadding(dp(8), dp(8), dp(8), dp(8));
        logView.setText(logBuffer.length() > 0 ? logBuffer.toString() : "(nessun evento registrato)");
        logPanel.addBodyView(logView);

        logPanel.addBodyView(PhysicalKeyButton.create(this, "PULISCI VISTA LOG (SOLO SCHERMO)",
                PhysicalKeyButton.Accent.NEUTRAL, v -> {
                    logBuffer.setLength(0);
                    if (logView != null) {
                        logView.setText("(log schermo azzerato · archivio intatto)");
                    }
                }));
        contentContainer.addView(logPanel);
    }

    private void refreshDiagnosticsPanel() {
        if (diagDetailView == null) {
            return;
        }
        String lastTxt;
        if (lastResponse == null) {
            lastTxt = "Nessuna operazione completata.";
        } else {
            lastTxt = String.format(Locale.ROOT,
                    "OP=%s  RC=%02d (%s)\nRESULT=%s\nDIAG=%s\nSEQ=%d  COUNT=%d  TAIL=%d B",
                    lastOpTag, lastResponse.rc, lastResponse.rcLabel,
                    lastResponse.result, lastResponse.diag.isEmpty() ? "-" : lastResponse.diag,
                    lastResponse.seq, lastResponse.count, lastResponse.tailLen);
        }
        diagDetailView.setText(String.format(Locale.ROOT,
                "VERSIONE APP: Alpha 0.2 («Computer 1959»)\n"
                        + "STATO MOTORE: %s\n"
                        + "DIRECTORY:    %s (%d/200 B)\n\n"
                        + "ENGINE INFO (JNI):\n%s\n\n"
                        + "ULTIMA OPERAZIONE:\n%s\n\n"
                        + "AVVISO: CONTRACT_REF non sostituisce i 4 sorgenti originali approvati.",
                motorReady ? "INIZIALIZZATO" : "ERRORE",
                journalDir, journalDir.length(),
                engineInfo.isEmpty() ? "(non disponibile)" : engineInfo,
                lastTxt));
    }

    // =========================================================================
    // Engine dispatch (strictly real COBOL calls)
    // =========================================================================
    private void runVerify() {
        if (engine == null) {
            return;
        }
        runAsync(() -> engine.verify(), "V", r -> {
            lastVerifyResponse = r;
            if (r.isOk() || r.rc == 11) {
                lastStockResponse = r;
            }
            if (activeScreen == 0) {
                showScreen(0);
            } else if (activeScreen == 1) {
                showScreen(1);
            } else if (activeScreen == 4) {
                refreshIntegrityPanel();
            } else if (activeScreen == 5) {
                refreshDiagnosticsPanel();
            }
        });
    }

    private void runStatus() {
        if (engine == null) {
            return;
        }
        runAsync(() -> engine.status(), "S", r -> {
            lastStockResponse = r;
            if (activeScreen == 1) {
                showScreen(1);
            } else if (activeScreen == 0) {
                showScreen(0);
            }
        });
    }

    private void runSimple(char func, String tag) {
        if (engine == null) {
            return;
        }
        runAsync(() -> {
            switch (func) {
                case 'V': return engine.verify();
                case 'R': return engine.recover();
                case 'K': return engine.lock();
                case 'U': return engine.unlock();
                default:  throw new IllegalArgumentException("Unknown op " + func);
            }
        }, tag, r -> {
            if (func == 'K' && r.isOk()) {
                lockActive = true;
            } else if (func == 'U' && r.isOk()) {
                lockActive = false;
            } else if (func == 'V' || func == 'R') {
                lastVerifyResponse = r;
                if (r.isOk() || r.rc == 11) {
                    lastStockResponse = r;
                }
            }
            updateStatusBank(false);
            if (activeScreen == 4) {
                refreshIntegrityPanel();
            } else if (activeScreen == 0) {
                showScreen(0);
            } else if (activeScreen == 5) {
                refreshDiagnosticsPanel();
            }
        });
    }

    private void runQueryOpid() {
        if (engine == null || queryOpidInput == null) {
            return;
        }
        final String opid = queryOpidInput.getText().toString().trim();
        runAsync(() -> engine.queryOpid(opid), "Q", r -> {
            lastQueryResponse = r;
            refreshIntegrityPanel();
        });
    }

    private interface EngineCall { MagJrnResponse call(); }
    private interface ResultCallback { void onResult(MagJrnResponse r); }

    private void runAsync(EngineCall call, String tag, ResultCallback cb) {
        updateStatusBank(true);
        uiWorker.submit(() -> {
            try {
                MagJrnResponse r = call.call();
                runOnUiThread(() -> {
                    lastOpTag = tag;
                    lastResponse = r;
                    lastCallFailed = !r.isOk();
                    registerStrip.update(r.seq, r.rc, true);
                    updateStatusBank(false);
                    setDiagBar(r.isOk() ? DiagState.OK : DiagState.ERROR,
                            tag,
                            String.format(Locale.ROOT, "RC=%02d (%s) %s", r.rc, r.rcLabel, r.result),
                            r.diag);
                    appendLog(String.format(Locale.ROOT, "%s -> RC=%02d %s %s seq=%d cnt=%d tail=%d",
                            tag, r.rc, r.rcLabel, r.result, r.seq, r.count, r.tailLen));
                    if (cb != null) {
                        cb.onResult(r);
                    }
                    if (activeScreen == 5) {
                        refreshDiagnosticsPanel();
                    }
                });
            } catch (Throwable t) {
                runOnUiThread(() -> {
                    lastOpTag = tag;
                    lastCallFailed = true;
                    updateStatusBank(false);
                    setDiagBar(DiagState.ERROR, tag, "ECCEZIONE RUNTIME",
                            t.getClass().getSimpleName() + ": " + t.getMessage());
                    appendLog(tag + " -> EXCEPTION: " + t);
                    if (activeScreen == 5) {
                        refreshDiagnosticsPanel();
                    }
                });
            }
        });
    }

    private void runBackgroundQuiet(EngineCall call, ResultCallback cb) {
        uiWorker.submit(() -> {
            try {
                MagJrnResponse r = call.call();
                runOnUiThread(() -> {
                    if (cb != null) {
                        cb.onResult(r);
                    }
                });
            } catch (Throwable t) {
                runOnUiThread(() -> appendLog("QUIET CALL ERR: " + t.getMessage()));
            }
        });
    }

    private enum DiagState { OK, WARN, ERROR }

    private void setDiagBar(DiagState st, String tag, String headline, String detail) {
        int bg, fg;
        switch (st) {
            case OK:
                bg = ConsolePalette.GREEN_TINT_BG;
                fg = ConsolePalette.TEXT_PHOSPHOR;
                break;
            case WARN:
                bg = ConsolePalette.AMBER_TINT_BG;
                fg = ConsolePalette.AMBER;
                break;
            default:
                bg = ConsolePalette.RED_TINT_BG;
                fg = ConsolePalette.RED;
                break;
        }
        diagBar.setBackgroundColor(bg);
        diagBar.setTextColor(fg);
        String msg = "[" + tag + "] " + headline;
        if (detail != null && !detail.isEmpty()) {
            msg += "  ·  " + detail;
        }
        diagBar.setText(msg);
    }

    private void updateStatusBank(boolean busy) {
        lampMotor.setState(motorReady ? LampIndicatorView.State.GREEN : LampIndicatorView.State.RED, !motorReady);
        if (lastVerifyResponse == null) {
            lampIntegrity.setState(LampIndicatorView.State.AMBER, false);
        } else if (lastVerifyResponse.isOk()) {
            lampIntegrity.setState(LampIndicatorView.State.GREEN, false);
        } else {
            lampIntegrity.setState(LampIndicatorView.State.RED, true);
        }
        lampLock.setState(lockActive ? LampIndicatorView.State.AMBER : LampIndicatorView.State.OFF, false);
        lampActivity.setState(busy ? LampIndicatorView.State.GREEN : LampIndicatorView.State.OFF, busy);
        lampFault.setState(lastCallFailed ? LampIndicatorView.State.RED : LampIndicatorView.State.OFF, lastCallFailed);
    }

    private void appendLog(String msg) {
        if (logBuffer.length() > 8000) {
            logBuffer.delete(0, 4000);
        }
        logBuffer.append('[').append(timeFmt.format(new Date())).append("] ").append(msg).append('\n');
        if (logView != null) {
            logView.setText(logBuffer.toString());
        }
    }

    // =========================================================================
    // UI widget helpers
    // =========================================================================
    private int dp(float v) {
        return ConsolePalette.dp(this, v);
    }

    private View makeHairline(int color) {
        View v = new View(this);
        v.setBackgroundColor(color);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        return v;
    }

    private View makeDividerMargin() {
        View v = new View(this);
        v.setBackgroundColor(ConsolePalette.RULE_LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        lp.setMargins(0, dp(6), 0, dp(6));
        v.setLayoutParams(lp);
        return v;
    }

    private LinearLayout makeReadoutLine(String label, String value, int valueColor) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView l = new TextView(this);
        l.setText(label);
        l.setTypeface(Typeface.MONOSPACE);
        l.setTextColor(ConsolePalette.TEXT_LABEL);
        l.setTextSize(10.5f);
        row.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView v = new TextView(this);
        v.setText(value);
        v.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        v.setTextColor(valueColor);
        v.setTextSize(11.5f);
        row.addView(v);
        return row;
    }

    private View makeMetricTile(String label, String value, String sub, int valueColor) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setBackground(ConsolePalette.makeBeveledBox(
                this, ConsolePalette.PANEL_INNER, ConsolePalette.RULE_LINE, 2f, 1f));
        tile.setPadding(dp(10), dp(8), dp(10), dp(8));

        TextView l = new TextView(this);
        l.setText(label);
        l.setTypeface(Typeface.MONOSPACE);
        l.setTextColor(ConsolePalette.TEXT_MUTED);
        l.setTextSize(9f);
        l.setLetterSpacing(0.06f);
        tile.addView(l);

        TextView v = new TextView(this);
        v.setText(value);
        v.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        v.setTextColor(valueColor);
        v.setTextSize(18);
        tile.addView(v);

        TextView s = new TextView(this);
        s.setText(sub);
        s.setTypeface(Typeface.MONOSPACE);
        s.setTextColor(ConsolePalette.TEXT_LABEL);
        s.setTextSize(9f);
        tile.addView(s);
        return tile;
    }

    private TextView makeFieldLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tv.setTextSize(9.5f);
        tv.setLetterSpacing(0.05f);
        tv.setTextColor(ConsolePalette.TEXT_LABEL);
        tv.setPadding(0, dp(8), 0, dp(3));
        return tv;
    }

    private TextView makeMicroLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextSize(9.5f);
        tv.setTextColor(ConsolePalette.TEXT_LABEL);
        tv.setPadding(0, dp(6), 0, dp(2));
        return tv;
    }

    private TextView makeTableHeader(String text, float weight) {
        return makeTableHeader(text, weight, Gravity.START);
    }

    private TextView makeTableHeader(String text, float weight, int gravity) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tv.setTextSize(9f);
        tv.setLetterSpacing(0.05f);
        tv.setTextColor(ConsolePalette.TEXT_MUTED);
        tv.setGravity(gravity);
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight));
        return tv;
    }

    private EditText makeRecessedInput(String hint, int inputType) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setHintTextColor(ConsolePalette.TEXT_MUTED);
        et.setTextColor(ConsolePalette.TEXT_PHOSPHOR);
        et.setTypeface(Typeface.MONOSPACE);
        et.setTextSize(12.5f);
        et.setInputType(inputType);
        et.setSingleLine(true);
        et.setMinHeight(dp(48));
        et.setBackground(ConsolePalette.makeRecessedField(this));
        et.setPadding(dp(10), dp(8), dp(10), dp(8));
        return et;
    }

    private LinearLayout.LayoutParams weightLp(float weight) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
        lp.setMargins(dp(2), dp(2), dp(2), dp(2));
        return lp;
    }

    private static long parseLongSafe(String s, long fallback) {
        if (s == null) {
            return fallback;
        }
        String t = s.trim();
        if (t.isEmpty()) {
            return fallback;
        }
        try {
            return Long.parseLong(t);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
