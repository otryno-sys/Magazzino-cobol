package com.otryno.magjrn.ui;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import com.otryno.magjrn.core.MagJrnCodec;
import com.otryno.magjrn.core.MagJrnEngine;
import com.otryno.magjrn.core.MagJrnResponse;
import com.otryno.magjrn.core.MovementRecord;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Minimal operational UI for MAGJRN Android Alpha 0.1.
 *
 * ZERO warehouse business logic lives here: every action dispatches directly
 * through MagJrnEngine -> JNI -> native GnuCOBOL MAGJRN().
 */
public class MainActivity extends Activity {
    private MagJrnEngine engine;
    private final ExecutorService uiWorker = Executors.newSingleThreadExecutor();

    private TextView diagBar;
    private TextView logView;
    private LinearLayout contentContainer;
    private final Button[] tabButtons = new Button[4];
    private int activeTab = 0;

    // Giacenze state
    private TextView stockSummaryView;
    private TextView stockTableView;

    // Movimento state
    private char selectedType = 'C';
    private Button[] typeButtons = new Button[4];
    private Spinner matSpinner;
    private EditText qtyInput;
    private EditText refSeqInput;
    private EditText reasonInput;
    private EditText opidInput;
    private String lastOpid = "";

    // Storico state
    private long historyFromSeq = 1;
    private TextView historyView;
    private EditText historyFromInput;

    // Strumenti state
    private EditText queryOpidInput;
    private TextView toolsOutputView;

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

        buildRootLayout();

        try {
            engine = new MagJrnEngine(journalDir, tmpDir);
            engineInfo = engine.getEngineInfo();
            appendLog("ENGINE INIT OK: " + engineInfo);
            appendLog("DIR: " + journalDir + " (" + journalDir.length() + "/200 B)");
            showTab(0);
            runVerifyAndStatus();
        } catch (Throwable t) {
            setDiag(false, "INIT", "ERRORE", t.getClass().getSimpleName() + ": " + t.getMessage());
            appendLog("ENGINE INIT ERROR: " + t);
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

    private int dp(int v) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private void buildRootLayout() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#F4F6F9"));

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackgroundColor(Color.parseColor("#1B365D"));
        header.setPadding(dp(14), dp(12), dp(14), dp(10));

        TextView title = new TextView(this);
        title.setText("MAGJRN Android Alpha 0.1");
        title.setTextColor(Color.WHITE);
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Motore reale GnuCOBOL + POSIX | CONTRACT_REF (non originali approvati)");
        subtitle.setTextColor(Color.parseColor("#FFE082"));
        subtitle.setTextSize(11);
        header.addView(subtitle);
        root.addView(header);

        // Diagnostic bar
        diagBar = new TextView(this);
        diagBar.setText("Inizializzazione motore COBOL...");
        diagBar.setTextColor(Color.WHITE);
        diagBar.setBackgroundColor(Color.parseColor("#455A64"));
        diagBar.setPadding(dp(12), dp(8), dp(12), dp(8));
        diagBar.setTypeface(Typeface.MONOSPACE);
        diagBar.setTextSize(12);
        root.addView(diagBar);

        // Tabs
        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setBackgroundColor(Color.parseColor("#DDE3EA"));
        String[] labels = { "Giacenze", "Movimento", "Storico", "Integrità" };
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            Button b = new Button(this);
            b.setText(labels[i]);
            b.setAllCaps(false);
            b.setTextSize(12);
            b.setOnClickListener(v -> showTab(idx));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(2), dp(2), dp(2), dp(2));
            tabRow.addView(b, lp);
            tabButtons[i] = b;
        }
        root.addView(tabRow);

        // Scrollable tab content
        ScrollView scroll = new ScrollView(this);
        contentContainer = new LinearLayout(this);
        contentContainer.setOrientation(LinearLayout.VERTICAL);
        contentContainer.setPadding(dp(12), dp(10), dp(12), dp(10));
        scroll.addView(contentContainer);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Technical log panel (bottom)
        TextView logTitle = new TextView(this);
        logTitle.setText("Log tecnico");
        logTitle.setBackgroundColor(Color.parseColor("#263238"));
        logTitle.setTextColor(Color.parseColor("#B0BEC5"));
        logTitle.setPadding(dp(10), dp(4), dp(10), dp(4));
        logTitle.setTextSize(11);
        root.addView(logTitle);

        ScrollView logScroll = new ScrollView(this);
        logScroll.setBackgroundColor(Color.parseColor("#182026"));
        logView = new TextView(this);
        logView.setTextColor(Color.parseColor("#CFD8DC"));
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setTextSize(10);
        logView.setPadding(dp(8), dp(6), dp(8), dp(6));
        logScroll.addView(logView);
        root.addView(logScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(120)));

        setContentView(root);
    }

    private void showTab(int idx) {
        activeTab = idx;
        for (int i = 0; i < tabButtons.length; i++) {
            tabButtons[i].setBackgroundColor(i == idx ? Color.parseColor("#1B6CA8") : Color.parseColor("#ECEFF1"));
            tabButtons[i].setTextColor(i == idx ? Color.WHITE : Color.parseColor("#263238"));
        }
        contentContainer.removeAllViews();
        switch (idx) {
            case 0:
                buildStockTab();
                if (engine != null) {
                    runStatusOnly();
                }
                break;
            case 1:
                buildMovementTab();
                break;
            case 2:
                buildHistoryTab();
                if (engine != null) {
                    runHistory(historyFromSeq);
                }
                break;
            case 3:
                buildToolsTab();
                break;
        }
    }

    private void buildStockTab() {
        stockSummaryView = makeMonoCard("Caricamento stato journal...");
        contentContainer.addView(stockSummaryView);

        stockTableView = makeMonoCard("Giacenze non ancora caricate.");
        stockTableView.setTextSize(13);
        contentContainer.addView(stockTableView);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button refreshBtn = makeActionButton("Aggiorna (S)", "#1B6CA8", v -> runStatusOnly());
        Button verifyBtn = makeActionButton("Verifica (V)", "#2E7D32", v -> runVerifyAndStatus());
        row.addView(refreshBtn, weightLp());
        row.addView(verifyBtn, weightLp());
        contentContainer.addView(row);
    }

    private void buildMovementTab() {
        TextView label = makeLabel("Tipo movimento:");
        contentContainer.addView(label);

        LinearLayout typeRow = new LinearLayout(this);
        typeRow.setOrientation(LinearLayout.HORIZONTAL);
        char[] types = { 'I', 'C', 'U', 'R' };
        String[] names = { "Init (I)", "Carico (C)", "Scarico (U)", "Rett. (R)" };
        for (int i = 0; i < 4; i++) {
            final char t = types[i];
            Button b = new Button(this);
            b.setText(names[i]);
            b.setAllCaps(false);
            b.setTextSize(11);
            b.setOnClickListener(v -> {
                selectedType = t;
                updateTypeButtons();
            });
            typeRow.addView(b, weightLp());
            typeButtons[i] = b;
        }
        contentContainer.addView(typeRow);
        updateTypeButtons();

        contentContainer.addView(makeLabel("Materiale:"));
        matSpinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_dropdown_item, MagJrnCodec.MATERIALS);
        matSpinner.setAdapter(adapter);
        contentContainer.addView(matSpinner);

        contentContainer.addView(makeLabel("Quantita' (per Rettifica R ammesso segno +/-):"));
        qtyInput = new EditText(this);
        qtyInput.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
        qtyInput.setText("10");
        contentContainer.addView(qtyInput);

        contentContainer.addView(makeLabel("SEQ riferimento (solo per Rettifica R, altrimenti 0):"));
        refSeqInput = new EditText(this);
        refSeqInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        refSeqInput.setText("0");
        contentContainer.addView(refSeqInput);

        contentContainer.addView(makeLabel("Causale (max 60 char ASCII stampabili):"));
        reasonInput = new EditText(this);
        reasonInput.setHint("es. CARICO_ANDROID_ALPHA");
        contentContainer.addView(reasonInput);

        contentContainer.addView(makeLabel("OPID UUID (idempotenza):"));
        opidInput = new EditText(this);
        opidInput.setTypeface(Typeface.MONOSPACE);
        opidInput.setTextSize(11);
        opidInput.setText(UUID.randomUUID().toString());
        contentContainer.addView(opidInput);

        LinearLayout opidRow = new LinearLayout(this);
        opidRow.setOrientation(LinearLayout.HORIZONTAL);
        opidRow.addView(makeActionButton("Nuovo UUID", "#546E7A",
                v -> opidInput.setText(UUID.randomUUID().toString())), weightLp());
        opidRow.addView(makeActionButton("Riusa ultimo", "#6D4C41", v -> {
            if (!lastOpid.isEmpty()) {
                opidInput.setText(lastOpid);
            }
        }), weightLp());
        contentContainer.addView(opidRow);

        Button submit = makeActionButton("Esegui movimento su MAGJRN (A)", "#2E7D32", v -> submitMovement());
        contentContainer.addView(submit);
    }

    private void updateTypeButtons() {
        char[] types = { 'I', 'C', 'U', 'R' };
        for (int i = 0; i < 4; i++) {
            boolean active = (types[i] == selectedType);
            typeButtons[i].setBackgroundColor(active ? Color.parseColor("#1B365D") : Color.parseColor("#CFD8DC"));
            typeButtons[i].setTextColor(active ? Color.WHITE : Color.parseColor("#263238"));
        }
    }

    private void buildHistoryTab() {
        LinearLayout ctrl = new LinearLayout(this);
        ctrl.setOrientation(LinearLayout.HORIZONTAL);
        ctrl.setGravity(Gravity.CENTER_VERTICAL);

        historyFromInput = new EditText(this);
        historyFromInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        historyFromInput.setText(String.valueOf(historyFromSeq));
        historyFromInput.setHint("Da SEQ");
        ctrl.addView(historyFromInput, new LinearLayout.LayoutParams(dp(90), ViewGroup.LayoutParams.WRAP_CONTENT));
        ctrl.addView(makeActionButton("Carica (H)", "#1B6CA8", v -> {
            historyFromSeq = parseLongSafe(historyFromInput.getText().toString(), 1);
            runHistory(historyFromSeq);
        }), weightLp());
        ctrl.addView(makeActionButton("<<", "#546E7A", v -> {
            historyFromSeq = Math.max(1, historyFromSeq - 20);
            historyFromInput.setText(String.valueOf(historyFromSeq));
            runHistory(historyFromSeq);
        }), weightLp());
        ctrl.addView(makeActionButton(">>", "#546E7A", v -> {
            historyFromSeq += 20;
            historyFromInput.setText(String.valueOf(historyFromSeq));
            runHistory(historyFromSeq);
        }), weightLp());
        contentContainer.addView(ctrl);

        historyView = makeMonoCard("Premi Carica per leggere lo storico da movimenti.dat.");
        historyView.setTextSize(11);
        contentContainer.addView(historyView);
    }

    private void buildToolsTab() {
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.addView(makeActionButton("Verifica (V)", "#2E7D32", v -> runSimple('V', "VERIFY")), weightLp());
        row1.addView(makeActionButton("Recupero (R)", "#E65100", v -> runSimple('R', "RECOVER")), weightLp());
        contentContainer.addView(row1);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.addView(makeActionButton("Acquisisci Lock (K)", "#455A64", v -> runSimple('K', "LOCK")), weightLp());
        row2.addView(makeActionButton("Rilascia Lock (U)", "#37474F", v -> runSimple('U', "UNLOCK")), weightLp());
        contentContainer.addView(row2);

        contentContainer.addView(makeLabel("Interroga OPID (Q):"));
        queryOpidInput = new EditText(this);
        queryOpidInput.setTypeface(Typeface.MONOSPACE);
        queryOpidInput.setTextSize(11);
        queryOpidInput.setText(lastOpid);
        contentContainer.addView(queryOpidInput);
        contentContainer.addView(makeActionButton("Cerca OPID (Q)", "#1B6CA8", v -> runQueryOpid()));

        toolsOutputView = makeMonoCard("Directory dati privata:\n" + journalDir
                + "\n\nInfo motore:\n" + engineInfo
                + "\n\nNota: CONTRACT_REF non e' uno dei 4 sorgenti originali approvati.");
        contentContainer.addView(toolsOutputView);
    }

    private void submitMovement() {
        if (engine == null) {
            return;
        }
        final char type = selectedType;
        final String mat = String.valueOf(matSpinner.getSelectedItem());
        final int qty = (int) parseLongSafe(qtyInput.getText().toString(), 0);
        final long refSeq = parseLongSafe(refSeqInput.getText().toString(), 0);
        final String reason = reasonInput.getText().toString().trim();
        final String opid = opidInput.getText().toString().trim();
        lastOpid = opid;

        runAsync(() -> engine.append(opid, MagJrnCodec.nowIso(), type, mat, qty, refSeq, reason), "A(" + type + ")", r -> {
            if (r.isOk()) {
                opidInput.setText(UUID.randomUUID().toString());
            }
        });
    }

    private void runVerifyAndStatus() {
        if (engine == null) {
            return;
        }
        runAsync(() -> {
            MagJrnResponse v = engine.verify();
            return v;
        }, "V", v -> {
            if (activeTab == 0) {
                renderStock(v);
            }
        });
    }

    private void runStatusOnly() {
        if (engine == null) {
            return;
        }
        runAsync(() -> engine.status(), "S", r -> {
            if (activeTab == 0) {
                renderStock(r);
            }
        });
    }

    private void runHistory(long fromSeq) {
        if (engine == null) {
            return;
        }
        runAsync(() -> engine.history(fromSeq, 20), "H(" + fromSeq + ")", r -> {
            if (historyView == null) {
                return;
            }
            if (!r.isOk()) {
                historyView.setText("Errore lettura storico: RC=" + r.rc + " " + r.rcLabel + "\n" + r.diag);
                return;
            }
            if (r.page.isEmpty()) {
                historyView.setText("Nessun movimento a partire da SEQ " + fromSeq
                        + " (totale record: " + r.count + ").");
                return;
            }
            StringBuilder sb = new StringBuilder();
            sb.append("Record ").append(fromSeq).append(".. (mostrati ").append(r.page.size())
                    .append(" / totale ").append(r.count).append(")\n\n");
            for (MovementRecord m : r.page) {
                sb.append(String.format(Locale.ROOT,
                        "#%05d [%c] %-9s qty=%d delta=%+d ref=%d\n  %s | %s\n  opid=%s chk=%s\n\n",
                        m.seq, m.type, m.material, m.qty, m.delta, m.refSeq,
                        m.formattedUtc(), m.reason, m.opid, m.checksum));
            }
            historyView.setText(sb.toString());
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
                default: throw new IllegalArgumentException("Unknown func " + func);
            }
        }, tag, r -> {
            if (toolsOutputView != null) {
                toolsOutputView.setText(formatResponseDetail(tag, r));
            }
        });
    }

    private void runQueryOpid() {
        if (engine == null || queryOpidInput == null) {
            return;
        }
        String opid = queryOpidInput.getText().toString().trim();
        runAsync(() -> engine.queryOpid(opid), "Q", r -> {
            if (toolsOutputView != null) {
                toolsOutputView.setText(formatResponseDetail("Q", r) + "\nfound=" + r.found);
            }
        });
    }

    private interface ResultCallback {
        void onResult(MagJrnResponse r);
    }

    private interface EngineCall {
        MagJrnResponse call();
    }

    private void runAsync(EngineCall call, String tag, ResultCallback cb) {
        uiWorker.submit(() -> {
            try {
                MagJrnResponse r = call.call();
                runOnUiThread(() -> {
                    setDiag(r.isOk(), tag, String.format(Locale.ROOT, "RC=%02d (%s) %s", r.rc, r.rcLabel, r.result), r.diag);
                    appendLog(String.format(Locale.ROOT, "%s -> RC=%02d %s %s seq=%d cnt=%d tail=%d",
                            tag, r.rc, r.rcLabel, r.result, r.seq, r.count, r.tailLen));
                    if (cb != null) {
                        cb.onResult(r);
                    }
                });
            } catch (Throwable t) {
                runOnUiThread(() -> {
                    setDiag(false, tag, "EXCEPTION", t.getClass().getSimpleName() + ": " + t.getMessage());
                    appendLog(tag + " -> EXCEPTION: " + t);
                });
            }
        });
    }

    private void renderStock(MagJrnResponse r) {
        if (stockSummaryView == null || stockTableView == null) {
            return;
        }
        stockSummaryView.setText(String.format(Locale.ROOT,
                "SEQ=%d | RECORD=%d | CODA_PARZ=%d B\nLAST_CHK=%s\nLAST_TS=%s",
                r.seq, r.count, r.tailLen, r.lastChk, r.lastTs));
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.ROOT, "%-11s  %10s  %s\n", "MATERIALE", "GIACENZA", "INIT"));
        sb.append("------------------------------\n");
        for (int i = 0; i < MagJrnCodec.MATERIALS.length; i++) {
            sb.append(String.format(Locale.ROOT, "%-11s  %10d  %s\n",
                    MagJrnCodec.MATERIALS[i], r.stock[i], r.initialized[i] ? "S" : "N"));
        }
        stockTableView.setText(sb.toString());
    }

    private String formatResponseDetail(String tag, MagJrnResponse r) {
        return String.format(Locale.ROOT,
                "[%s] RC=%02d (%s)\nresult=%s\ndiag=%s\nseq=%d count=%d tailLen=%d\nlastChk=%s\nlastTs=%s\n\n%s",
                tag, r.rc, r.rcLabel, r.result, r.diag, r.seq, r.count, r.tailLen,
                r.lastChk, r.lastTs, engineInfo);
    }

    private void setDiag(boolean ok, String tag, String headline, String detail) {
        diagBar.setBackgroundColor(Color.parseColor(ok ? "#2E7D32" : "#C62828"));
        String txt = "[" + tag + "] " + headline;
        if (detail != null && !detail.isEmpty()) {
            txt += "\n" + detail;
        }
        diagBar.setText(txt);
    }

    private void appendLog(String msg) {
        if (logBuffer.length() > 6000) {
            logBuffer.delete(0, 3000);
        }
        logBuffer.append('[').append(timeFmt.format(new Date())).append("] ").append(msg).append('\n');
        logView.setText(logBuffer.toString());
    }

    private TextView makeLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(12);
        tv.setTextColor(Color.parseColor("#263238"));
        tv.setPadding(0, dp(8), 0, dp(2));
        return tv;
    }

    private TextView makeMonoCard(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextSize(12);
        tv.setTextColor(Color.parseColor("#1C2833"));
        tv.setBackgroundColor(Color.WHITE);
        tv.setPadding(dp(10), dp(10), dp(10), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(4), 0, dp(8));
        tv.setLayoutParams(lp);
        return tv;
    }

    private Button makeActionButton(String text, String hexColor, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(Color.parseColor(hexColor));
        b.setTextSize(12);
        b.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(2), dp(6), dp(2), dp(4));
        b.setLayoutParams(lp);
        return b;
    }

    private LinearLayout.LayoutParams weightLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(2), dp(4), dp(2), dp(4));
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
