package com.otryno.aether;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.otryno.aether.core.AgentGenome;
import com.otryno.aether.core.BenchmarkSuite;
import com.otryno.aether.core.BrainConfig;
import com.otryno.aether.core.HeuristicRule;
import com.otryno.aether.core.HttpLlmBrain;
import com.otryno.aether.core.LocalRuleBrain;
import com.otryno.aether.core.MemoryStore;
import com.otryno.aether.core.SelfImprover;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private static final int C_BG = Color.parseColor("#0E1117");
    private static final int C_CARD = Color.parseColor("#161B22");
    private static final int C_INPUT = Color.parseColor("#1F2630");
    private static final int C_ACCENT = Color.parseColor("#58A6FF");
    private static final int C_GREEN = Color.parseColor("#3FB950");
    private static final int C_AMBER = Color.parseColor("#D29922");
    private static final int C_RED = Color.parseColor("#F85149");
    private static final int C_TEXT = Color.parseColor("#E6EDF3");
    private static final int C_MUTED = Color.parseColor("#8B949E");
    private static final int C_BORDER = Color.parseColor("#30363D");

    private MemoryStore memory;
    private BrainConfig brainConfig;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private FrameLayout contentFrame;
    private TextView headerSubtitle;
    private Button[] navButtons = new Button[4];

    // Chat views
    private LinearLayout chatContainer;
    private ScrollView chatScroll;
    private EditText chatInput;

    // Evolution views
    private TextView evoStatusText;
    private LinearLayout evoLogContainer;

    // Memory views
    private LinearLayout memoryContainer;
    private EditText newFactInput;

    // Brain config views
    private RadioGroup modeGroup;
    private EditText endpointInput;
    private EditText modelInput;
    private EditText apiKeyInput;
    private CheckBox webSearchCheck;
    private CheckBox webAutoLearnCheck;

    private View[] tabViews = new View[4];
    private int currentTab = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        memory = new MemoryStore(this);
        brainConfig = BrainConfig.load(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(C_BG);

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackgroundColor(C_CARD);
        header.setPadding(dp(16), dp(14), dp(16), dp(12));

        TextView title = new TextView(this);
        title.setText("AETHER CORE  v0.2");
        title.setTextColor(C_TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(title);

        headerSubtitle = new TextView(this);
        headerSubtitle.setTextColor(C_ACCENT);
        headerSubtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        header.addView(headerSubtitle);

        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(divider());

        // Main content area
        contentFrame = new FrameLayout(this);
        root.addView(contentFrame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Build all 4 tabs
        tabViews[0] = buildChatTab();
        tabViews[1] = buildEvolutionTab();
        tabViews[2] = buildMemoryTab();
        tabViews[3] = buildBrainTab();

        for (int i = 0; i < 4; i++) {
            tabViews[i].setVisibility(i == 0 ? View.VISIBLE : View.GONE);
            contentFrame.addView(tabViews[i]);
        }

        // Bottom Navigation
        root.addView(divider());
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(C_CARD);
        nav.setPadding(dp(4), dp(6), dp(4), dp(8));

        String[] labels = {"Chat", "Evoluzione", "Memoria", "Cervello"};
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            Button b = new Button(this);
            b.setText(labels[i]);
            b.setAllCaps(false);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            b.setBackgroundColor(Color.TRANSPARENT);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    switchTab(idx);
                }
            });
            navButtons[i] = b;
            nav.addView(b, new LinearLayout.LayoutParams(0, dp(42), 1f));
        }
        root.addView(nav, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);
        updateHeader();
        updateNavColors();
        loadChatHistory();
        refreshEvolutionTab();
        refreshMemoryTab();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }

    private void switchTab(int idx) {
        currentTab = idx;
        for (int i = 0; i < 4; i++) {
            tabViews[i].setVisibility(i == idx ? View.VISIBLE : View.GONE);
        }
        updateNavColors();
        if (idx == 1) refreshEvolutionTab();
        if (idx == 2) refreshMemoryTab();
        updateHeader();
    }

    private void updateNavColors() {
        for (int i = 0; i < 4; i++) {
            navButtons[i].setTextColor(i == currentTab ? C_ACCENT : C_MUTED);
            navButtons[i].setTypeface(i == currentTab ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
    }

    private void updateHeader() {
        AgentGenome g = memory.getActiveGenome();
        String modeLabel = brainConfig.mode;
        if (BrainConfig.MODE_HYBRID.equals(modeLabel) && !brainConfig.hasRemoteEndpoint()) {
            modeLabel = "HYBRID (solo locale)";
        }
        headerSubtitle.setText(String.format(Locale.ITALIAN,
                "Modalità: %s  •  Genoma v%d  •  Score: %.1f%%",
                modeLabel, g.version, g.lastScore));
    }

    // ==================== TAB 0: CHAT ====================
    private View buildChatTab() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);

        chatScroll = new ScrollView(this);
        chatContainer = new LinearLayout(this);
        chatContainer.setOrientation(LinearLayout.VERTICAL);
        chatContainer.setPadding(dp(12), dp(12), dp(12), dp(12));
        chatScroll.addView(chatContainer);

        layout.addView(chatScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Input bar
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(C_CARD);
        bar.setPadding(dp(10), dp(8), dp(10), dp(8));
        bar.setGravity(Gravity.CENTER_VERTICAL);

        chatInput = new EditText(this);
        chatInput.setHint("Scrivi un messaggio o /help...");
        chatInput.setHintTextColor(C_MUTED);
        chatInput.setTextColor(C_TEXT);
        chatInput.setBackground(roundedBox(C_INPUT, C_BORDER, 10));
        chatInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        chatInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        chatInput.setMaxLines(3);

        Button sendBtn = makePrimaryButton("Invia", C_ACCENT);
        sendBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendMessage();
            }
        });

        bar.addView(chatInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(74), dp(42));
        sp.leftMargin = dp(8);
        bar.addView(sendBtn, sp);

        layout.addView(bar);
        return layout;
    }

    private void loadChatHistory() {
        chatContainer.removeAllViews();
        List<MemoryStore.Episode> eps = memory.getRecentEpisodes(40);
        if (eps.isEmpty()) {
            addBubble("agent",
                    "Ciao! Sono Aether, il tuo agente sperimentale su Android.\n\n"
                            + "Funziono già offline con memoria SQLite, calcoli locali e un ciclo verificabile di auto-miglioramento nella scheda 'Evoluzione'.\n"
                            + "Scrivi /help per i comandi rapidi.",
                    "LOCAL");
            return;
        }
        for (MemoryStore.Episode e : eps) {
            addBubble(e.role, e.content, e.source);
        }
        scrollToBottom();
    }

    private void sendMessage() {
        final String msg = chatInput.getText().toString().trim();
        if (msg.isEmpty()) return;
        chatInput.setText("");

        memory.addEpisode("user", msg, "USER");
        addBubble("user", msg, "USER");
        scrollToBottom();

        executor.execute(new Runnable() {
            @Override
            public void run() {
                final AgentGenome genome = memory.getActiveGenome();
                String replyText;
                String source;

                boolean isCommand = msg.startsWith("/");
                boolean canTryRemote = !isCommand
                        && !BrainConfig.MODE_LOCAL.equals(brainConfig.mode)
                        && brainConfig.hasRemoteEndpoint()
                        && (brainConfig.apiKey != null && !brainConfig.apiKey.isEmpty()
                        || brainConfig.endpoint.contains("127.0.0.1")
                        || brainConfig.endpoint.contains("localhost")
                        || brainConfig.endpoint.contains("192.168."));

                if (canTryRemote && BrainConfig.MODE_API.equals(brainConfig.mode)) {
                    try {
                        List<MemoryStore.Fact> ctx = memory.searchFacts(msg, genome.recallThreshold, 4);
                        replyText = HttpLlmBrain.chat(brainConfig, genome.systemPrompt, ctx, msg);
                        source = "API";
                    } catch (Exception ex) {
                        replyText = "Errore endpoint LLM: " + ex.getMessage() + "\nControlla la scheda 'Cervello'.";
                        source = "API_ERR";
                    }
                } else {
                    LocalRuleBrain.Response local = LocalRuleBrain.respond(msg, genome, memory, brainConfig);
                    // In HYBRID mode, forward open-ended CHAT messages to remote/local LLM server if available.
                    if (canTryRemote && "CHAT".equals(local.intent)) {
                        try {
                            List<MemoryStore.Fact> ctx = memory.searchFacts(msg, genome.recallThreshold, 4);
                            replyText = HttpLlmBrain.chat(brainConfig, genome.systemPrompt, ctx, msg);
                            source = "HYBRID_LLM";
                        } catch (Exception ex) {
                            replyText = local.text + "\n\n(Fallback locale: " + ex.getMessage() + ")";
                            source = "LOCAL";
                        }
                    } else {
                        replyText = local.text;
                        source = local.source;
                    }
                }

                memory.addEpisode("agent", replyText, source);
                final String finalReply = replyText;
                final String finalSource = source;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        addBubble("agent", finalReply, finalSource);
                        updateHeader();
                        scrollToBottom();
                    }
                });
            }
        });
    }

    private void addBubble(String role, String text, String source) {
        boolean isUser = "user".equals(role);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setGravity(isUser ? Gravity.END : Gravity.START);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wp.bottomMargin = dp(10);

        TextView meta = new TextView(this);
        meta.setText(isUser ? "Tu" : "Aether [" + source + "]");
        meta.setTextColor(isUser ? C_MUTED : C_ACCENT);
        meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        wrap.addView(meta);

        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(C_TEXT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setPadding(dp(12), dp(10), dp(12), dp(10));
        tv.setBackground(roundedBox(isUser ? Color.parseColor("#1D3557") : C_CARD, C_BORDER, 12));
        tv.setTextIsSelectable(true);

        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = dp(3);
        wrap.addView(tv, bp);

        chatContainer.addView(wrap, wp);
    }

    private void scrollToBottom() {
        chatScroll.post(new Runnable() {
            @Override
            public void run() {
                chatScroll.fullScroll(View.FOCUS_DOWN);
            }
        });
    }

    // ==================== TAB 1: EVOLUZIONE ====================
    private View buildEvolutionTab() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14), dp(14), dp(14), dp(14));

        TextView intro = new TextView(this);
        intro.setText("Ciclo di Auto-Miglioramento Controllato");
        intro.setTextColor(C_TEXT);
        intro.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        intro.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(intro);

        TextView desc = new TextView(this);
        desc.setText("Ogni ciclo testa il genoma attivo sul benchmark locale, propone una mutazione "
                + "(via LLM se collegato, o evoluzione locale offline), e la accetta SOLO se migliora lo score.");
        desc.setTextColor(C_MUTED);
        desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams dp1 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dp1.topMargin = dp(4);
        dp1.bottomMargin = dp(12);
        col.addView(desc, dp1);

        evoStatusText = new TextView(this);
        evoStatusText.setTextColor(C_TEXT);
        evoStatusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        evoStatusText.setBackground(roundedBox(C_CARD, C_BORDER, 10));
        evoStatusText.setPadding(dp(12), dp(12), dp(12), dp(12));
        col.addView(evoStatusText);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = dp(12);

        Button benchBtn = makePrimaryButton("Benchmark", C_INPUT);
        benchBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                runBenchmarkOnly();
            }
        });

        Button evo1Btn = makePrimaryButton("Evolvi 1 gen", C_ACCENT);
        evo1Btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                runEvolutionCycles(1);
            }
        });

        Button evo5Btn = makePrimaryButton("Evolvi 5 gen", C_GREEN);
        evo5Btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                runEvolutionCycles(5);
            }
        });

        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, dp(42), 1f);
        b1.rightMargin = dp(6);
        LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(0, dp(42), 1f);
        b2.rightMargin = dp(6);
        row.addView(benchBtn, b1);
        row.addView(evo1Btn, b2);
        row.addView(evo5Btn, new LinearLayout.LayoutParams(0, dp(42), 1f));
        col.addView(row, rp);

        Button rollbackBtn = makePrimaryButton("Rollback alla versione precedente", C_AMBER);
        LinearLayout.LayoutParams rbp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        rbp.topMargin = dp(8);
        rollbackBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                rollbackGenome();
            }
        });
        col.addView(rollbackBtn, rbp);

        TextView histTitle = new TextView(this);
        histTitle.setText("Cronologia Evoluzioni");
        histTitle.setTextColor(C_TEXT);
        histTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        histTitle.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = dp(16);
        hp.bottomMargin = dp(6);
        col.addView(histTitle, hp);

        evoLogContainer = new LinearLayout(this);
        evoLogContainer.setOrientation(LinearLayout.VERTICAL);
        col.addView(evoLogContainer);

        sv.addView(col);
        return sv;
    }

    private void runBenchmarkOnly() {
        AgentGenome g = memory.getActiveGenome();
        BenchmarkSuite.EvalResult r = BenchmarkSuite.evaluate(g, memory);
        g.lastScore = r.scorePercent;
        memory.saveActiveGenome(g);
        Toast.makeText(this,
                String.format(Locale.ITALIAN, "Benchmark: %.1f%% (%d/%d)", r.scorePercent, r.passed, r.total),
                Toast.LENGTH_SHORT).show();
        refreshEvolutionTab();
        updateHeader();
    }

    private void runEvolutionCycles(final int count) {
        Toast.makeText(this, "Avvio " + count + " ciclo/i di auto-miglioramento...", Toast.LENGTH_SHORT).show();
        executor.execute(new Runnable() {
            @Override
            public void run() {
                int accepted = 0;
                for (int i = 0; i < count; i++) {
                    SelfImprover.CycleOutcome out = SelfImprover.runSingleCycle(memory, brainConfig);
                    if (out.accepted) accepted++;
                }
                final int acc = accepted;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(MainActivity.this,
                                "Completato: " + acc + "/" + count + " mutazioni/espansioni accettate.",
                                Toast.LENGTH_LONG).show();
                        refreshEvolutionTab();
                        updateHeader();
                    }
                });
            }
        });
    }

    private void rollbackGenome() {
        AgentGenome active = memory.getActiveGenome();
        List<Integer> versions = memory.getAvailableGenomeVersions();
        int target = -1;
        for (int v : versions) {
            if (v < active.version) {
                target = v;
                break;
            }
        }
        if (target == -1) {
            Toast.makeText(this, "Nessuna versione precedente disponibile.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (memory.rollbackToVersion(target)) {
            Toast.makeText(this, "Rollback eseguito al genoma v" + target, Toast.LENGTH_SHORT).show();
            refreshEvolutionTab();
            updateHeader();
        }
    }

    private void refreshEvolutionTab() {
        AgentGenome g = memory.getActiveGenome();
        BenchmarkSuite.EvalResult r = BenchmarkSuite.evaluate(g, memory);
        int customCount = memory.getCustomBenchmarks().size();
        evoStatusText.setText(String.format(Locale.ITALIAN,
                "Genoma attivo: v%d (parent v%d)\n"
                        + "Benchmark attuale: %.1f%% (%d/%d casi • %d espansi/custom)\n"
                        + "Regole euristiche attive: %d\n"
                        + "Auto-apprendimento web: %s  •  Soglia memoria: %.2f",
                g.version, g.parentVersion, r.scorePercent, r.passed, r.total, customCount,
                g.rules.size(),
                (brainConfig.webSearchEnabled && brainConfig.webAutoLearn) ? "ON" : "OFF",
                g.recallThreshold));

        evoLogContainer.removeAllViews();
        List<MemoryStore.EvolutionRecord> logs = memory.getEvolutionHistory(25);
        if (logs.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Nessun ciclo eseguito ancora. Premi 'Evolvi 1 gen' o 'Evolvi 5 gen'.");
            empty.setTextColor(C_MUTED);
            evoLogContainer.addView(empty);
            return;
        }
        for (MemoryStore.EvolutionRecord rec : logs) {
            TextView item = new TextView(this);
            item.setText(String.format(Locale.ITALIAN,
                    "Gen #%d [v%d • %s]\n%.1f%% -> %.1f%%  |  %s",
                    rec.generation, rec.genomeVersion, rec.provider,
                    rec.scoreBefore, rec.scoreAfter, rec.summary));
            item.setTextColor(rec.accepted ? C_GREEN : C_MUTED);
            item.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            item.setBackground(roundedBox(C_CARD, rec.accepted ? C_GREEN : C_BORDER, 8));
            item.setPadding(dp(10), dp(8), dp(10), dp(8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(8);
            evoLogContainer.addView(item, lp);
        }
    }

    // ==================== TAB 2: MEMORIA ====================
    private View buildMemoryTab() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14), dp(14), dp(14), dp(14));

        TextView title = new TextView(this);
        title.setText("Memoria Persistente (SQLite)");
        title.setTextColor(C_TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(title);

        LinearLayout addRow = new LinearLayout(this);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams arp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        arp.topMargin = dp(10);

        newFactInput = new EditText(this);
        newFactInput.setHint("Aggiungi un fatto o preferenza...");
        newFactInput.setHintTextColor(C_MUTED);
        newFactInput.setTextColor(C_TEXT);
        newFactInput.setBackground(roundedBox(C_INPUT, C_BORDER, 8));
        newFactInput.setPadding(dp(10), dp(8), dp(10), dp(8));

        Button addBtn = makePrimaryButton("Salva", C_ACCENT);
        addBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String txt = newFactInput.getText().toString().trim();
                if (txt.isEmpty()) return;
                memory.addFact(txt, "manuale");
                newFactInput.setText("");
                refreshMemoryTab();
            }
        });

        addRow.addView(newFactInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams abp = new LinearLayout.LayoutParams(dp(74), dp(42));
        abp.leftMargin = dp(8);
        addRow.addView(addBtn, abp);
        col.addView(addRow, arp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams acp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        acp.topMargin = dp(8);
        acp.bottomMargin = dp(12);

        Button exportBtn = makePrimaryButton("Copia Export JSON", C_INPUT);
        exportBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    String json = memory.exportAsJson();
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("AetherMemory", json));
                    }
                    Toast.makeText(MainActivity.this, "Backup JSON copiato negli appunti!", Toast.LENGTH_SHORT).show();
                } catch (Exception ex) {
                    Toast.makeText(MainActivity.this, "Errore export: " + ex.getMessage(), Toast.LENGTH_SHORT).show();
                }
            }
        });

        Button clearChatBtn = makePrimaryButton("Pulisci Chat", C_RED);
        clearChatBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                memory.clearChat();
                loadChatHistory();
                Toast.makeText(MainActivity.this, "Cronologia chat svuotata.", Toast.LENGTH_SHORT).show();
            }
        });

        LinearLayout.LayoutParams e1 = new LinearLayout.LayoutParams(0, dp(40), 1f);
        e1.rightMargin = dp(6);
        actions.addView(exportBtn, e1);
        actions.addView(clearChatBtn, new LinearLayout.LayoutParams(0, dp(40), 1f));
        col.addView(actions, acp);

        memoryContainer = new LinearLayout(this);
        memoryContainer.setOrientation(LinearLayout.VERTICAL);
        col.addView(memoryContainer);

        sv.addView(col);
        return sv;
    }

    private void refreshMemoryTab() {
        memoryContainer.removeAllViews();
        List<MemoryStore.Fact> facts = memory.getAllFacts();
        TextView fHeader = new TextView(this);
        fHeader.setText("Fatti appresi (" + facts.size() + ")");
        fHeader.setTextColor(C_ACCENT);
        fHeader.setTypeface(Typeface.DEFAULT_BOLD);
        memoryContainer.addView(fHeader);

        if (facts.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Nessun fatto salvato. Prova in chat: \"ricorda che ...\"");
            empty.setTextColor(C_MUTED);
            memoryContainer.addView(empty);
        } else {
            for (MemoryStore.Fact f : facts) {
                final long fid = f.id;
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setBackground(roundedBox(C_CARD, C_BORDER, 8));
                row.setPadding(dp(10), dp(8), dp(10), dp(8));
                row.setGravity(Gravity.CENTER_VERTICAL);

                TextView tv = new TextView(this);
                tv.setText("• " + f.text);
                tv.setTextColor(C_TEXT);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                Button del = new Button(this);
                del.setText("X");
                del.setTextColor(C_RED);
                del.setBackgroundColor(Color.TRANSPARENT);
                del.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        memory.deleteFact(fid);
                        refreshMemoryTab();
                    }
                });
                row.addView(del, new LinearLayout.LayoutParams(dp(42), dp(36)));

                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = dp(6);
                memoryContainer.addView(row, lp);
            }
        }

        AgentGenome g = memory.getActiveGenome();
        TextView rHeader = new TextView(this);
        rHeader.setText("\nRegole euristiche attive (" + g.rules.size() + ")");
        rHeader.setTextColor(C_ACCENT);
        rHeader.setTypeface(Typeface.DEFAULT_BOLD);
        memoryContainer.addView(rHeader);

        for (HeuristicRule rule : g.rules) {
            TextView tv = new TextView(this);
            tv.setText(String.format(Locale.ITALIAN, "[%s] \"%s\"  (conf %.2f)",
                    rule.intent, rule.pattern, rule.confidence));
            tv.setTextColor(C_MUTED);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            memoryContainer.addView(tv);
        }
    }

    // ==================== TAB 3: CERVELLO ====================
    private View buildBrainTab() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14), dp(14), dp(14), dp(14));

        TextView title = new TextView(this);
        title.setText("Configurazione Cervello Ibrido");
        title.setTextColor(C_TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(title);

        TextView hint = new TextView(this);
        hint.setText("Scegli se usare solo il motore locale offline, una modalità ibrida, "
                + "oppure un endpoint OpenAI-compatibile (OpenRouter, Groq, OpenAI, Gemini compat, Ollama o llama.cpp su Termux). "
                + "La chiave API resta salvata solo sul telefono.");
        hint.setTextColor(C_MUTED);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = dp(4);
        hp.bottomMargin = dp(12);
        col.addView(hint, hp);

        modeGroup = new RadioGroup(this);
        RadioButton rbLocal = new RadioButton(this);
        rbLocal.setText("Solo Locale (100% offline)");
        rbLocal.setTextColor(C_TEXT);
        rbLocal.setTag(BrainConfig.MODE_LOCAL);

        RadioButton rbHybrid = new RadioButton(this);
        rbHybrid.setText("Ibrido (tool/memoria locali + LLM per chat ed evoluzione)");
        rbHybrid.setTextColor(C_TEXT);
        rbHybrid.setTag(BrainConfig.MODE_HYBRID);

        RadioButton rbApi = new RadioButton(this);
        rbApi.setText("Solo Endpoint LLM (API o server locale)");
        rbApi.setTextColor(C_TEXT);
        rbApi.setTag(BrainConfig.MODE_API);

        modeGroup.addView(rbLocal);
        modeGroup.addView(rbHybrid);
        modeGroup.addView(rbApi);
        col.addView(modeGroup);

        if (BrainConfig.MODE_LOCAL.equals(brainConfig.mode)) rbLocal.setChecked(true);
        else if (BrainConfig.MODE_API.equals(brainConfig.mode)) rbApi.setChecked(true);
        else rbHybrid.setChecked(true);

        endpointInput = addLabeledField(col, "Endpoint URL (OpenAI-compatible)", brainConfig.endpoint, false);
        modelInput = addLabeledField(col, "Nome Modello", brainConfig.model, false);
        apiKeyInput = addLabeledField(col, "API Key (opzionale per server locale Termux)", brainConfig.apiKey, true);

        webSearchCheck = new CheckBox(this);
        webSearchCheck.setText("Consenti ricerche online (Wikipedia / DuckDuckGo, senza API key)");
        webSearchCheck.setTextColor(C_TEXT);
        webSearchCheck.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        webSearchCheck.setChecked(brainConfig.webSearchEnabled);
        LinearLayout.LayoutParams wp1 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wp1.topMargin = dp(12);
        col.addView(webSearchCheck, wp1);

        webAutoLearnCheck = new CheckBox(this);
        webAutoLearnCheck.setText("Auto-apprendimento web durante l'evoluzione (al 100%)");
        webAutoLearnCheck.setTextColor(C_TEXT);
        webAutoLearnCheck.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        webAutoLearnCheck.setChecked(brainConfig.webAutoLearn);
        col.addView(webAutoLearnCheck);

        Button saveBtn = makePrimaryButton("Salva Configurazione", C_GREEN);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        sp.topMargin = dp(14);
        saveBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int checkedId = modeGroup.getCheckedRadioButtonId();
                View rb = modeGroup.findViewById(checkedId);
                String mode = (rb != null && rb.getTag() != null)
                        ? rb.getTag().toString() : BrainConfig.MODE_HYBRID;
                brainConfig = new BrainConfig(
                        mode,
                        endpointInput.getText().toString().trim(),
                        modelInput.getText().toString().trim(),
                        apiKeyInput.getText().toString().trim(),
                        webSearchCheck.isChecked(),
                        webAutoLearnCheck.isChecked()
                );
                brainConfig.save(MainActivity.this);
                updateHeader();
                Toast.makeText(MainActivity.this, "Configurazione salvata sul dispositivo.", Toast.LENGTH_SHORT).show();
            }
        });
        col.addView(saveBtn, sp);

        Button localPresetBtn = makePrimaryButton("Preset Server Locale (Termux 127.0.0.1:8080)", C_INPUT);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        pp.topMargin = dp(8);
        localPresetBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                endpointInput.setText("http://127.0.0.1:8080/v1/chat/completions");
                modelInput.setText("local-model");
                apiKeyInput.setText("");
                Toast.makeText(MainActivity.this, "Preset Termux/llama.cpp impostato. Premi Salva.", Toast.LENGTH_SHORT).show();
            }
        });
        col.addView(localPresetBtn, pp);

        sv.addView(col);
        return sv;
    }

    private EditText addLabeledField(LinearLayout parent, String label, String value, boolean secret) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(C_MUTED);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        lp.bottomMargin = dp(4);
        parent.addView(tv, lp);

        EditText et = new EditText(this);
        et.setText(value == null ? "" : value);
        et.setTextColor(C_TEXT);
        et.setBackground(roundedBox(C_INPUT, C_BORDER, 8));
        et.setPadding(dp(10), dp(10), dp(10), dp(10));
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        if (secret) {
            et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        }
        parent.addView(et, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return et;
    }

    // ==================== HELPERS ====================
    private Button makePrimaryButton(String text, int bgColor) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(bgColor == C_INPUT ? C_TEXT : Color.parseColor("#0B0E14"));
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        b.setBackground(roundedBox(bgColor, C_BORDER, 8));
        return b;
    }

    private GradientDrawable roundedBox(int fillColor, int strokeColor, int radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fillColor);
        gd.setCornerRadius(dp(radiusDp));
        gd.setStroke(dp(1), strokeColor);
        return gd;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(C_BORDER);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        return v;
    }

    private int dp(int val) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, val, getResources().getDisplayMetrics()));
    }
}
