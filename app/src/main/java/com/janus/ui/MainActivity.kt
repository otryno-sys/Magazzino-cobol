package com.janus.ui

import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import com.janus.JanusApp
import com.janus.R
import com.janus.core.CognitiveCore
import com.janus.model.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors

/**
 * JANUS 0.1.1 Control Center — 8 required screens:
 * 0 Dashboard | 1 Interazione | 2 Genome | 3 Modelli | 4 Memoria | 5 Ricerca | 6 Laboratorio | 7 Governance
 */
class MainActivity : Activity() {

    private lateinit var core: CognitiveCore
    private val executor = Executors.newSingleThreadExecutor()

    private lateinit var statusLine: TextView
    private lateinit var bodyFrame: FrameLayout
    private val navButtons = mutableListOf<Button>()
    private var currentScreen = 0

    private val screenNames = listOf(
        "Dashboard", "Interazione", "Genome", "Modelli",
        "Memoria", "Ricerca", "Laboratorio", "Governance"
    )

    // Interactive chat state
    private var chatContainer: LinearLayout? = null
    private var chatScroll: ScrollView? = null
    private var chatInput: EditText? = null

    // Filters
    private var genomeFilter: CapabilityCategory? = null
    private var memoryFilter: MemoryType? = null
    private var memoryQuery: String = ""

    private val df = SimpleDateFormat("dd/MM HH:mm:ss", Locale.ITALIAN)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        core = (application as JanusApp).core

        if (savedInstanceState != null) {
            currentScreen = savedInstanceState.getInt("currentScreen", 0)
            memoryQuery = savedInstanceState.getString("memoryQuery", "")
            savedInstanceState.getString("genomeFilter")?.let { name ->
                genomeFilter = runCatching { CapabilityCategory.valueOf(name) }.getOrNull()
            }
            savedInstanceState.getString("memoryFilter")?.let { name ->
                memoryFilter = runCatching { MemoryType.valueOf(name) }.getOrNull()
            }
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(UiKit.BG)
        }

        // Apply WindowInsets so Android 15 (API 35) edge-to-edge never overlaps system bars or keyboard.
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()
                )
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            } else {
                @Suppress("DEPRECATION")
                v.setPadding(
                    insets.systemWindowInsetLeft,
                    insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight,
                    insets.systemWindowInsetBottom
                )
            }
            insets
        }

        // Precision header with original geometric logo
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(UiKit.SURFACE)
            setPadding(UiKit.dp(this@MainActivity, 14), UiKit.dp(this@MainActivity, 10), UiKit.dp(this@MainActivity, 14), UiKit.dp(this@MainActivity, 10))
        }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.ic_janus_logo)
        }
        header.addView(logo, LinearLayout.LayoutParams(UiKit.dp(this, 36), UiKit.dp(this, 36)))

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(this@MainActivity, 10), 0, 0, 0)
        }
        titleCol.addView(UiKit.label(this, "JANUS  0.1.1", 16f, UiKit.TEXT, true).apply { letterSpacing = 0.08f })
        statusLine = UiKit.label(this, "Joint Adaptive Neural Unified System", 11f, UiKit.TEAL)
        titleCol.addView(statusLine)
        header.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        root.addView(header)
        root.addView(UiKit.divider(this))

        // Scrollable horizontal navigation bar for all 8 modules/screens
        val navScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(UiKit.SURFACE)
        }
        val navBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(UiKit.dp(this@MainActivity, 6), UiKit.dp(this@MainActivity, 6), UiKit.dp(this@MainActivity, 6), UiKit.dp(this@MainActivity, 6))
        }
        screenNames.forEachIndexed { idx, name ->
            val btn = Button(this).apply {
                text = name
                isAllCaps = false
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(UiKit.dp(this@MainActivity, 12), UiKit.dp(this@MainActivity, 6), UiKit.dp(this@MainActivity, 12), UiKit.dp(this@MainActivity, 6))
                setOnClickListener { openScreen(idx) }
            }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiKit.dp(this, 34)).apply {
                rightMargin = UiKit.dp(this@MainActivity, 6)
            }
            navButtons.add(btn)
            navBar.addView(btn, lp)
        }
        navScroll.addView(navBar)
        root.addView(navScroll)
        root.addView(UiKit.divider(this))

        // Dynamic body container
        bodyFrame = FrameLayout(this)
        root.addView(bodyFrame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
        root.requestApplyInsets()
        openScreen(currentScreen)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("currentScreen", currentScreen)
        outState.putString("memoryQuery", memoryQuery)
        genomeFilter?.let { outState.putString("genomeFilter", it.name) }
        memoryFilter?.let { outState.putString("memoryFilter", it.name) }
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdownNow()
    }

    private fun openScreen(index: Int) {
        currentScreen = index
        val snap = core.snapshot()
        statusLine.text = "${snap.operationalStatus}  •  ID v${snap.identityVersion}"
        navButtons.forEachIndexed { idx, b ->
            val active = idx == index
            b.setTextColor(if (active) UiKit.BG else UiKit.MUTED)
            b.typeface = if (active) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            b.background = UiKit.box(this, if (active) UiKit.TEAL else UiKit.SURFACE_ALT, if (active) UiKit.TEAL else UiKit.BORDER, 7, 1)
        }

        bodyFrame.removeAllViews()
        val view = when (index) {
            0 -> buildDashboard()
            1 -> buildInteraction()
            2 -> buildGenome()
            3 -> buildModels()
            4 -> buildMemory()
            5 -> buildResearch()
            6 -> buildLab()
            else -> buildGovernance()
        }
        bodyFrame.addView(view)
    }

    private fun scrollableContainer(): Pair<ScrollView, LinearLayout> {
        val sv = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(this@MainActivity, 14), UiKit.dp(this@MainActivity, 12), UiKit.dp(this@MainActivity, 14), UiKit.dp(this@MainActivity, 20))
        }
        sv.addView(col)
        return sv to col
    }

    // ==================== A. DASHBOARD ====================
    private fun buildDashboard(): View {
        val (sv, col) = scrollableContainer()
        val snap = core.snapshot()
        val idn = core.identity.current()

        val idCard = UiKit.card(this, UiKit.TEAL)
        idCard.addView(UiKit.label(this, "${idn.name} — ${idn.fullName}", 15f, UiKit.TEXT, true))
        idCard.addView(UiKit.label(this, "Versione software: ${snap.version}   •   Identità: v${snap.identityVersion}", 12f, UiKit.MUTED))
        idCard.addView(LinearLayout(this).apply {
            setPadding(0, UiKit.dp(this@MainActivity, 8), 0, 0)
            addView(UiKit.badge(this@MainActivity, snap.operationalStatus, if (snap.connectedModels > 0) UiKit.OK else UiKit.WARN))
        })
        col.addView(idCard)

        // Metrics grid (2x2)
        col.addView(UiKit.sectionTitle(this, "Stato Sottosistemi"))
        col.addView(metricRow("Modelli collegati", "${snap.connectedModels} / ${snap.totalModels}", UiKit.CYAN, "Capacità integrate", "${snap.capabilitiesIntegrated} / ${snap.capabilitiesTotal}", UiKit.TEAL))
        col.addView(metricRow("Ricerche attive", "${snap.activeResearch}", UiKit.CYAN, "Memorie persistenti", "${snap.memoryCount}", UiKit.TEXT))
        col.addView(metricRow("Approvazioni J-GOV", "${snap.pendingApprovals}", if (snap.pendingApprovals > 0) UiKit.WARN else UiKit.OK, "Nodi J-NET", "${core.network.listNodes().size} online", UiKit.OK))

        // Quick actions
        col.addView(UiKit.sectionTitle(this, "Accesso Rapido"))
        val qa = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        qa.addView(UiKit.button(this, "Apri Interazione", UiKit.TEAL, UiKit.BG).apply {
            setOnClickListener { openScreen(1) }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = UiKit.dp(this@MainActivity, 6) })
        qa.addView(UiKit.button(this, "Collega Modello", UiKit.CYAN, UiKit.BG).apply {
            setOnClickListener { openScreen(3) }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        col.addView(qa)

        // Recent events
        col.addView(UiKit.sectionTitle(this, "Attività Recenti (J-OBS)", 14))
        core.observability.recent(8).forEach { ev ->
            val card = UiKit.card(this)
            val color = when (ev.level) {
                EventLevel.ERROR -> UiKit.DANGER
                EventLevel.WARN -> UiKit.WARN
                EventLevel.AUDIT -> UiKit.TEAL
                EventLevel.INFO -> UiKit.CYAN
            }
            card.addView(UiKit.label(this, "[${ev.module} • ${ev.level}]  ${df.format(Date(ev.createdAt))}", 11f, color, true))
            card.addView(UiKit.label(this, ev.message, 12.5f, UiKit.TEXT))
            col.addView(card)
        }
        return sv
    }

    private fun metricRow(t1: String, v1: String, c1: Int, t2: String, v2: String, c2: Int): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(metricBox(t1, v1, c1), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = UiKit.dp(this@MainActivity, 8)
                bottomMargin = UiKit.dp(this@MainActivity, 8)
            })
            addView(metricBox(t2, v2, c2), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                bottomMargin = UiKit.dp(this@MainActivity, 8)
            })
        }
    }

    private fun metricBox(title: String, value: String, color: Int): LinearLayout {
        return UiKit.card(this).apply {
            addView(UiKit.label(this@MainActivity, title, 11f, UiKit.MUTED))
            addView(UiKit.label(this@MainActivity, value, 19f, color, true))
        }
    }

    // ==================== B. INTERAZIONE ====================
    private fun buildInteraction(): View {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val activeModel = core.gateway.defaultModel()

        val banner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(UiKit.SURFACE_ALT)
            setPadding(UiKit.dp(this@MainActivity, 12), UiKit.dp(this@MainActivity, 8), UiKit.dp(this@MainActivity, 12), UiKit.dp(this@MainActivity, 8))
        }
        banner.addView(UiKit.label(this, "Motore J-MOD: ${activeModel.name} (${activeModel.connectionStatus})", 11.5f, if (activeModel.type == AdapterType.LOCAL_STUB) UiKit.WARN else UiKit.TEAL), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        banner.addView(UiKit.button(this, "Svuota", UiKit.SURFACE, UiKit.DANGER).apply {
            setOnClickListener {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Svuota conversazione")
                    .setMessage("Eliminare tutti i messaggi della conversazione corrente?")
                    .setPositiveButton("Svuota") { _, _ ->
                        core.clearChat()
                        reloadChat()
                        Toast.makeText(this@MainActivity, "Conversazione svuotata.", Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton("Annulla", null)
                    .show()
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = UiKit.dp(this@MainActivity, 6) })
        banner.addView(UiKit.button(this, "Configura", UiKit.SURFACE, UiKit.CYAN).apply {
            setOnClickListener { openScreen(3) }
        })
        root.addView(banner)
        root.addView(UiKit.divider(this))

        chatScroll = ScrollView(this)
        chatContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(this@MainActivity, 12), UiKit.dp(this@MainActivity, 12), UiKit.dp(this@MainActivity, 12), UiKit.dp(this@MainActivity, 12))
        }
        chatScroll!!.addView(chatContainer)
        root.addView(chatScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        reloadChat()

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(UiKit.SURFACE)
            setPadding(UiKit.dp(this@MainActivity, 10), UiKit.dp(this@MainActivity, 8), UiKit.dp(this@MainActivity, 10), UiKit.dp(this@MainActivity, 8))
            gravity = Gravity.CENTER_VERTICAL
        }
        chatInput = UiKit.input(this, "Scrivi a JANUS...")
        val sendBtn = UiKit.button(this, "Invia", UiKit.TEAL, UiKit.BG).apply {
            setOnClickListener { sendChat() }
        }
        bar.addView(chatInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(sendBtn, LinearLayout.LayoutParams(UiKit.dp(this, 72), UiKit.dp(this, 42)).apply { leftMargin = UiKit.dp(this@MainActivity, 8) })
        root.addView(bar)
        return root
    }

    private fun reloadChat() {
        val cont = chatContainer ?: return
        cont.removeAllViews()
        val msgs = core.chatHistory()
        if (msgs.isEmpty()) {
            addBubble(cont, "JANUS", "Centro di interazione JANUS 0.1.0 attivo.\n\nCollega un modello esterno (Ollama o API OpenAI-compatibile) nella scheda 'Modelli' per attivare la generazione AI reale. In assenza di provider, lo stato viene dichiarato esplicitamente senza simulazioni.", "J-COR:READY")
            return
        }
        msgs.forEach { addBubble(cont, it.role, it.content, it.providerInfo) }
        chatScroll?.post { chatScroll?.fullScroll(View.FOCUS_DOWN) }
    }

    private fun addBubble(cont: LinearLayout, role: String, text: String, meta: String) {
        val isUser = role == "USER"
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (isUser) Gravity.END else Gravity.START
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiKit.dp(this@MainActivity, 10)
            }
        }
        wrap.addView(UiKit.label(this, if (isUser) "Tu" else "JANUS [$meta]", 10.5f, if (isUser) UiKit.MUTED else UiKit.TEAL, true))
        val tv = UiKit.label(this, text, 13.5f, UiKit.TEXT).apply {
            setTextIsSelectable(true)
            background = UiKit.box(this@MainActivity, if (isUser) Color.parseColor("#16324A") else UiKit.SURFACE, UiKit.BORDER, 10, 1)
            setPadding(UiKit.dp(this@MainActivity, 12), UiKit.dp(this@MainActivity, 9), UiKit.dp(this@MainActivity, 12), UiKit.dp(this@MainActivity, 9))
        }
        wrap.addView(tv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = UiKit.dp(this@MainActivity, 3) })
        cont.addView(wrap)
    }

    private fun sendChat() {
        val input = chatInput ?: return
        val msg = input.text.toString().trim()
        if (msg.isEmpty()) return
        input.setText("")
        chatContainer?.let { addBubble(it, "USER", msg, "USER") }
        chatScroll?.post { chatScroll?.fullScroll(View.FOCUS_DOWN) }

        executor.execute {
            val resp = core.interact(msg)
            runOnUiThread {
                chatContainer?.let { addBubble(it, "JANUS", resp.text, resp.providerLabel) }
                chatScroll?.post { chatScroll?.fullScroll(View.FOCUS_DOWN) }
                statusLine.text = "${core.snapshot().operationalStatus}  •  ID v${core.identity.current().version}"
            }
        }
    }

    // ==================== C. COGNITIVE GENOME ====================
    private fun buildGenome(): View {
        val (sv, col) = scrollableContainer()
        col.addView(UiKit.label(this, "Cognitive Genome & Fusion (J-CGF)", 16f, UiKit.TEXT, true))
        col.addView(UiKit.label(this, "10 categorie di capacità. Nessuna capacità fittizia è assegnata come integrata senza verifica.", 12f, UiKit.MUTED))

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiKit.dp(this@MainActivity, 10), 0, UiKit.dp(this@MainActivity, 6))
        }
        actions.addView(UiKit.button(this, "+ Registra Capacità", UiKit.TEAL, UiKit.BG).apply {
            setOnClickListener { showCapabilityDialog(null) }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        col.addView(actions)

        // Category filter chips
        val chipScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val chipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        chipRow.addView(filterChip("Tutte", genomeFilter == null) { genomeFilter = null; openScreen(2) })
        CapabilityCategory.values().forEach { cat ->
            chipRow.addView(filterChip(cat.label, genomeFilter == cat) { genomeFilter = cat; openScreen(2) })
        }
        chipScroll.addView(chipRow)
        col.addView(chipScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = UiKit.dp(this@MainActivity, 10) })

        val caps = core.genome.list(genomeFilter)
        caps.forEach { c ->
            val card = UiKit.card(this)
            val statusColor = when (c.status) {
                CapabilityStatus.INTEGRATED -> UiKit.OK
                CapabilityStatus.ACQUIRING, CapabilityStatus.EVALUATING -> UiKit.CYAN
                CapabilityStatus.RESEARCHING, CapabilityStatus.NEEDS_IMPROVEMENT -> UiKit.WARN
                CapabilityStatus.NOT_ACQUIRED -> UiKit.MUTED
            }
            val top = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            top.addView(UiKit.label(this, "${c.category.label}", 11f, UiKit.TEAL, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            top.addView(UiKit.badge(this, c.status.label, statusColor))
            card.addView(top)

            card.addView(UiKit.label(this, c.name, 14f, UiKit.TEXT, true))
            card.addView(UiKit.label(this, c.description, 12f, UiKit.MUTED))
            card.addView(UiKit.label(this, "ID: ${c.id}  •  v${c.version}\nSorgente: ${c.sourceModel}\nBenchmark: ${c.benchmark}  •  Dataset: ${c.dataset}\nDistillazione: ${c.distillationStatus}  •  Licenza: ${c.license}\nIntegrazione: ${c.integrationState}  •  Acquisita: ${c.acquiredAt}", 11f, UiKit.TEXT))
            card.addView(UiKit.button(this, "Modifica / Aggiorna Stato", UiKit.SURFACE_ALT, UiKit.CYAN).apply {
                setOnClickListener { showCapabilityDialog(c) }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = UiKit.dp(this@MainActivity, 8) })
            col.addView(card)
        }
        return sv
    }

    private fun showCapabilityDialog(existing: CapabilityEntry?) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(this@MainActivity, 16), UiKit.dp(this@MainActivity, 10), UiKit.dp(this@MainActivity, 16), UiKit.dp(this@MainActivity, 4))
        }
        val catSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, CapabilityCategory.values().map { it.label })
            if (existing != null) setSelection(existing.category.ordinal)
        }
        val statusSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, CapabilityStatus.values().map { it.label })
            if (existing != null) setSelection(existing.status.ordinal)
        }
        val nameEt = UiKit.input(this, "Nome capacità", existing?.name ?: "")
        val descEt = UiKit.input(this, "Descrizione", existing?.description ?: "")
        val srcEt = UiKit.input(this, "Modello sorgente", existing?.sourceModel ?: "Nessuno")
        val benchEt = UiKit.input(this, "Benchmark / metrica", existing?.benchmark ?: "Non definito")
        val datasetEt = UiKit.input(this, "Dataset", existing?.dataset ?: "Non assegnato")
        val distillEt = UiKit.input(this, "Stato distillazione", existing?.distillationStatus ?: "NON AVVIATA")
        val verEt = UiKit.input(this, "Versione (es. 0.1.1)", existing?.version ?: "0.1.1")
        val licEt = UiKit.input(this, "Licenza", existing?.license ?: "Da verificare")

        box.addView(UiKit.label(this, "Categoria:", 11f, UiKit.MUTED)); box.addView(catSpinner)
        box.addView(UiKit.label(this, "Stato:", 11f, UiKit.MUTED)); box.addView(statusSpinner)
        box.addView(nameEt); box.addView(descEt); box.addView(srcEt); box.addView(benchEt)
        box.addView(datasetEt); box.addView(distillEt); box.addView(verEt); box.addView(licEt)

        AlertDialog.Builder(this)
            .setTitle(if (existing == null) "Nuova Capacità" else "Aggiorna ${existing.id}")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Salva") { _, _ ->
                val cat = CapabilityCategory.values()[catSpinner.selectedItemPosition]
                val st = CapabilityStatus.values()[statusSpinner.selectedItemPosition]
                val entry = CapabilityEntry(
                    id = existing?.id ?: "cap_${cat.name.lowercase()}_${UUID.randomUUID().toString().take(6)}",
                    category = cat,
                    name = nameEt.text.toString().ifBlank { "${cat.label} — Capacità" },
                    description = descEt.text.toString().ifBlank { "—" },
                    status = st,
                    sourceModel = srcEt.text.toString().ifBlank { "Nessuno" },
                    benchmark = benchEt.text.toString().ifBlank { "Non definito" },
                    dataset = datasetEt.text.toString().ifBlank { "Non assegnato" },
                    distillationStatus = distillEt.text.toString().ifBlank {
                        if (st == CapabilityStatus.INTEGRATED) "VERIFICATA" else "NON AVVIATA"
                    },
                    license = licEt.text.toString().ifBlank { "Da verificare" },
                    version = verEt.text.toString().ifBlank { "0.1.1" },
                    acquiredAt = if (st == CapabilityStatus.INTEGRATED) SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) else (existing?.acquiredAt ?: "—"),
                    integrationState = if (st == CapabilityStatus.INTEGRATED) "Integrata" else "Non integrata",
                    updatedAt = System.currentTimeMillis()
                )
                core.genome.save(entry)
                openScreen(2)
            }
            .setNegativeButton("Annulla", null)
            .show()
    }

    // ==================== D. MODELLI ====================
    private fun buildModels(): View {
        val (sv, col) = scrollableContainer()
        col.addView(UiKit.label(this, "Model Gateway (J-MOD)", 16f, UiKit.TEXT, true))
        col.addView(UiKit.label(this, "Adattatori indipendenti dal fornitore. Le chiavi API sono cifrate con AndroidKeyStore (AES-256-GCM).", 12f, UiKit.MUTED))

        col.addView(UiKit.button(this, "+ Aggiungi Modello / Provider", UiKit.TEAL, UiKit.BG).apply {
            setOnClickListener { showAddModelDialog() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = UiKit.dp(this@MainActivity, 10)
            bottomMargin = UiKit.dp(this@MainActivity, 10)
        })

        core.gateway.listModels().forEach { m ->
            val card = UiKit.card(this, if (m.isDefault) UiKit.TEAL else UiKit.BORDER)
            val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            top.addView(UiKit.label(this, m.name + (if (m.isDefault) "  [ATTIVO]" else ""), 14f, UiKit.TEXT, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            top.addView(UiKit.badge(this, if (m.isLocal) "LOCALE" else "REMOTO", if (m.isLocal) UiKit.TEAL else UiKit.CYAN))
            card.addView(top)

            val hasKey = if (core.gateway.hasApiKey(m.id)) "Salvata nel Vault" else "Assente"
            card.addView(UiKit.label(this, "Produttore: ${m.vendor}  •  Tipo: ${m.type.label}\nModel ID: ${m.modelId}\nEndpoint: ${m.endpoint}\nStato: ${m.connectionStatus}\nAPI Key: $hasKey  •  Licenza: ${m.license}\nCapacità: ${m.knownCapabilities}\nHardware: ${m.hardwareInfo}", 11.5f, UiKit.MUTED))

            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, UiKit.dp(this@MainActivity, 8), 0, 0) }
            row.addView(UiKit.button(this, "Test", UiKit.SURFACE_ALT, UiKit.CYAN).apply {
                setOnClickListener {
                    Toast.makeText(this@MainActivity, "Test connessione in corso...", Toast.LENGTH_SHORT).show()
                    executor.execute {
                        val res = core.gateway.testModel(m)
                        runOnUiThread {
                            Toast.makeText(this@MainActivity, "${m.name}: ${res.statusText}", Toast.LENGTH_LONG).show()
                            openScreen(3)
                        }
                    }
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = UiKit.dp(this@MainActivity, 6) })

            row.addView(UiKit.button(this, if (m.isDefault) "Attivo" else "Usa", if (m.isDefault) UiKit.OK else UiKit.SURFACE_ALT, if (m.isDefault) UiKit.BG else UiKit.TEXT).apply {
                isEnabled = !m.isDefault
                setOnClickListener {
                    core.gateway.saveModel(m.copy(isDefault = true), null)
                    openScreen(3)
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = UiKit.dp(this@MainActivity, 6) })

            if (m.id != "mod_local_stub") {
                row.addView(UiKit.button(this, "Rimuovi", UiKit.SURFACE_ALT, UiKit.DANGER).apply {
                    setOnClickListener {
                        AlertDialog.Builder(this@MainActivity)
                            .setTitle("Conferma rimozione modello")
                            .setMessage("Rimuovere '${m.name}' e le credenziali associate dal Vault?")
                            .setPositiveButton("Rimuovi") { _, _ ->
                                core.gateway.deleteModel(m.id)
                                openScreen(3)
                            }
                            .setNegativeButton("Annulla", null)
                            .show()
                    }
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            card.addView(row)
            col.addView(card)
        }
        return sv
    }

    private fun showAddModelDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(this@MainActivity, 16), UiKit.dp(this@MainActivity, 10), UiKit.dp(this@MainActivity, 16), UiKit.dp(this@MainActivity, 4))
        }
        val typeSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf(AdapterType.OPENAI_COMPAT.label, AdapterType.OLLAMA.label))
        }
        val nameEt = UiKit.input(this, "Nome visualizzato (es. OpenRouter Gemini)")
        val vendorEt = UiKit.input(this, "Produttore (es. OpenRouter / Ollama)")
        val endpointEt = UiKit.input(this, "Endpoint URL (HTTPS, o HTTP solo localhost)", "https://openrouter.ai/api/v1")
        val modelIdEt = UiKit.input(this, "Model ID", "google/gemini-2.0-flash-001")
        val keyEt = UiKit.input(this, "API Key (cifrata nel Vault, opzionale per Ollama)").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val licenseEt = UiKit.input(this, "Licenza", "Proprietaria / API")
        val localCb = CheckBox(this).apply { text = "Modello / host locale"; setTextColor(UiKit.TEXT) }

        box.addView(UiKit.label(this, "Tipo adattatore:", 11f, UiKit.MUTED)); box.addView(typeSpinner)
        box.addView(nameEt); box.addView(vendorEt); box.addView(endpointEt); box.addView(modelIdEt)
        box.addView(keyEt); box.addView(licenseEt); box.addView(localCb)

        AlertDialog.Builder(this)
            .setTitle("Collega Modello / Provider")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Salva") { _, _ ->
                val isOllama = typeSpinner.selectedItemPosition == 1
                val entry = ModelEntry(
                    id = "mod_${UUID.randomUUID().toString().take(8)}",
                    name = nameEt.text.toString().ifBlank { if (isOllama) "Ollama Node" else "OpenAI-Compat API" },
                    vendor = vendorEt.text.toString().ifBlank { if (isOllama) "Ollama" else "Esterno" },
                    type = if (isOllama) AdapterType.OLLAMA else AdapterType.OPENAI_COMPAT,
                    isLocal = localCb.isChecked || isOllama,
                    endpoint = endpointEt.text.toString().trim(),
                    modelId = modelIdEt.text.toString().trim(),
                    connectionStatus = "CONFIGURATO (DA TESTARE)",
                    license = licenseEt.text.toString().ifBlank { "Da verificare" },
                    knownCapabilities = "Linguaggio, ragionamento (modello insegnante)",
                    hardwareInfo = if (localCb.isChecked || isOllama) "Host locale / LAN" else "Cloud API remota",
                    isDefault = false
                )
                val err = core.gateway.saveModel(entry, keyEt.text.toString())
                if (err != null) {
                    Toast.makeText(this@MainActivity, "Errore: $err", Toast.LENGTH_LONG).show()
                }
                openScreen(3)
            }
            .setNegativeButton("Annulla", null)
            .show()
    }

    // ==================== E. MEMORIA ====================
    private fun buildMemory(): View {
        val (sv, col) = scrollableContainer()
        col.addView(UiKit.label(this, "Memory Engine (J-MEM)", 16f, UiKit.TEXT, true))
        col.addView(UiKit.label(this, "Le memorie Identità Core sono bloccate e distinte da quelle operative.", 12f, UiKit.MUTED))

        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiKit.dp(this@MainActivity, 8), 0, UiKit.dp(this@MainActivity, 8))
        }
        val searchEt = UiKit.input(this, "Cerca memoria o provenienza...", memoryQuery)
        searchRow.addView(searchEt, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        searchRow.addView(UiKit.button(this, "Cerca", UiKit.SURFACE_ALT, UiKit.CYAN).apply {
            setOnClickListener { memoryQuery = searchEt.text.toString(); openScreen(4) }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = UiKit.dp(this@MainActivity, 6) })
        col.addView(searchRow)

        val actRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actRow.addView(UiKit.button(this, "+ Nuova Memoria", UiKit.TEAL, UiKit.BG).apply {
            setOnClickListener { showAddMemoryDialog() }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = UiKit.dp(this@MainActivity, 6) })
        actRow.addView(UiKit.button(this, "Esporta JSON", UiKit.SURFACE_ALT, UiKit.CYAN).apply {
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("JANUS_BACKUP", core.memory.exportBackupJson()))
                Toast.makeText(this@MainActivity, "Backup completo (11 tabelle) copiato negli appunti.", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = UiKit.dp(this@MainActivity, 6) })
        actRow.addView(UiKit.button(this, "Ripristina JSON", UiKit.SURFACE_ALT, UiKit.WARN).apply {
            setOnClickListener { showRestoreBackupDialog() }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        col.addView(actRow)

        val chipScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; setPadding(0, UiKit.dp(this@MainActivity, 8), 0, UiKit.dp(this@MainActivity, 8)) }
        val chipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        chipRow.addView(filterChip("Tutte", memoryFilter == null) { memoryFilter = null; openScreen(4) })
        MemoryType.values().forEach { t ->
            chipRow.addView(filterChip(t.label, memoryFilter == t) { memoryFilter = t; openScreen(4) })
        }
        chipScroll.addView(chipRow)
        col.addView(chipScroll)

        core.memory.list(memoryFilter, memoryQuery).forEach { m ->
            val card = UiKit.card(this, if (m.locked) UiKit.TEAL else UiKit.BORDER)
            val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            top.addView(UiKit.badge(this, m.type.label, if (m.locked) UiKit.TEAL else UiKit.CYAN))
            top.addView(UiKit.label(this, if (m.locked) "  BLOCCATA (CORE)" else "  ${m.provenance}", 11f, UiKit.MUTED), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (!m.locked) {
                top.addView(UiKit.button(this, "Elimina", UiKit.SURFACE_ALT, UiKit.DANGER).apply {
                    setOnClickListener {
                        AlertDialog.Builder(this@MainActivity)
                            .setTitle("Conferma eliminazione")
                            .setMessage("Eliminare questa memoria operativa?")
                            .setPositiveButton("Elimina") { _, _ -> core.memory.delete(m.id); openScreen(4) }
                            .setNegativeButton("Annulla", null)
                            .show()
                    }
                })
            }
            card.addView(top)
            card.addView(UiKit.label(this, m.content, 13f, UiKit.TEXT))
            col.addView(card)
        }
        return sv
    }

    private fun showAddMemoryDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(this@MainActivity, 16), UiKit.dp(this@MainActivity, 10), UiKit.dp(this@MainActivity, 16), UiKit.dp(this@MainActivity, 4))
        }
        val types = MemoryType.values().filter { it != MemoryType.IDENTITY }
        val sp = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, types.map { it.label })
        }
        val contentEt = UiKit.input(this, "Contenuto memoria")
        val provEt = UiKit.input(this, "Provenienza", "USER:manual")
        box.addView(sp); box.addView(contentEt); box.addView(provEt)

        AlertDialog.Builder(this)
            .setTitle("Nuova Memoria Operativa")
            .setView(box)
            .setPositiveButton("Salva") { _, _ ->
                if (contentEt.text.isNotBlank()) {
                    core.memory.store(types[sp.selectedItemPosition], contentEt.text.toString(), provEt.text.toString().ifBlank { "USER:manual" })
                    openScreen(4)
                }
            }
            .setNegativeButton("Annulla", null)
            .show()
    }

    private fun showRestoreBackupDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(this@MainActivity, 16), UiKit.dp(this@MainActivity, 10), UiKit.dp(this@MainActivity, 16), UiKit.dp(this@MainActivity, 4))
        }
        val info = UiKit.label(this, "Incolla il backup JSON (11 tabelle). Le regole immutabili J-GOV e le memorie Identità bloccate non verranno mai rimosse. Se il JSON è invalido, nessun dato viene modificato.", 11.5f, UiKit.WARN)
        val jsonEt = UiKit.input(this, "Incolla qui il JSON di backup...").apply {
            minLines = 5
            maxLines = 10
        }
        val confirmCb = CheckBox(this).apply {
            text = "Confermo esplicitamente il ripristino dei dati operativi"
            setTextColor(UiKit.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        }
        box.addView(info); box.addView(jsonEt); box.addView(confirmCb)

        AlertDialog.Builder(this)
            .setTitle("Ripristina Backup JSON")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Ripristina") { _, _ ->
                val report = core.memory.importBackupJson(jsonEt.text.toString(), confirmCb.isChecked)
                Toast.makeText(this@MainActivity, report.message, Toast.LENGTH_LONG).show()
                if (report.ok) openScreen(4)
            }
            .setNegativeButton("Annulla", null)
            .show()
    }

    // ==================== F. RICERCA ====================
    private fun buildResearch(): View {
        val (sv, col) = scrollableContainer()
        col.addView(UiKit.label(this, "Research Engine (J-RSH)", 16f, UiKit.TEXT, true))
        col.addView(UiKit.label(this, "Ipotesi, obiettivi, esperimenti e proposte di nuove ricerche.", 12f, UiKit.MUTED))

        col.addView(UiKit.button(this, "+ Nuova Ricerca / Esperimento", UiKit.TEAL, UiKit.BG).apply {
            setOnClickListener { showAddResearchDialog() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = UiKit.dp(this@MainActivity, 10)
            bottomMargin = UiKit.dp(this@MainActivity, 10)
        })

        core.research.list().forEach { r ->
            val card = UiKit.card(this)
            val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            top.addView(UiKit.label(this, r.title, 14f, UiKit.TEXT, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            top.addView(UiKit.badge(this, r.status, if (r.status == "COMPLETATA") UiKit.OK else UiKit.CYAN))
            card.addView(top)
            card.addView(UiKit.label(this, "Ipotesi: ${r.hypothesis}\nObiettivo: ${r.objective}\nEsperimento: ${r.experimentNotes}\nRisultato: ${r.result}\nOrigine: ${r.origin}", 11.5f, UiKit.MUTED))
            card.addView(UiKit.button(this, "Aggiorna Esito", UiKit.SURFACE_ALT, UiKit.CYAN).apply {
                setOnClickListener { showUpdateResearchDialog(r) }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = UiKit.dp(this@MainActivity, 8) })
            col.addView(card)
        }
        return sv
    }

    private fun showUpdateResearchDialog(entry: ResearchEntry) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(this@MainActivity, 16), UiKit.dp(this@MainActivity, 10), UiKit.dp(this@MainActivity, 16), UiKit.dp(this@MainActivity, 4))
        }
        val statuses = listOf("PROPOSTA", "IN CORSO", "COMPLETATA", "SOSPESA")
        val sp = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, statuses)
            val idx = statuses.indexOf(entry.status)
            if (idx >= 0) setSelection(idx)
        }
        val notesEt = UiKit.input(this, "Note esperimento", entry.experimentNotes)
        val resEt = UiKit.input(this, "Risultato osservato", entry.result)
        box.addView(UiKit.label(this, "Stato:", 11f, UiKit.MUTED)); box.addView(sp)
        box.addView(notesEt); box.addView(resEt)

        AlertDialog.Builder(this)
            .setTitle("Aggiorna Ricerca")
            .setView(box)
            .setPositiveButton("Salva") { _, _ ->
                core.research.updateResult(entry, statuses[sp.selectedItemPosition], notesEt.text.toString(), resEt.text.toString())
                openScreen(5)
            }
            .setNegativeButton("Annulla", null)
            .show()
    }

    private fun showAddResearchDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(this@MainActivity, 16), UiKit.dp(this@MainActivity, 10), UiKit.dp(this@MainActivity, 16), UiKit.dp(this@MainActivity, 4))
        }
        val titleEt = UiKit.input(this, "Titolo ricerca")
        val hypEt = UiKit.input(this, "Ipotesi")
        val objEt = UiKit.input(this, "Obiettivo misurabile")
        box.addView(titleEt); box.addView(hypEt); box.addView(objEt)

        AlertDialog.Builder(this)
            .setTitle("Nuova Ricerca J-RSH")
            .setView(box)
            .setPositiveButton("Registra") { _, _ ->
                if (titleEt.text.isNotBlank()) {
                    core.research.add(titleEt.text.toString(), hypEt.text.toString(), objEt.text.toString())
                    openScreen(5)
                }
            }
            .setNegativeButton("Annulla", null)
            .show()
    }

    // ==================== G. LABORATORIO ====================
    private fun buildLab(): View {
        val (sv, col) = scrollableContainer()
        col.addView(UiKit.label(this, "Laboratorio JANUS (Hardware & Nodi)", 16f, UiKit.TEXT, true))

        // Real Android hardware telemetry
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val totalRamMb = mi.totalMem / (1024 * 1024)
        val availRamMb = mi.availMem / (1024 * 1024)
        val stat = StatFs(Environment.getDataDirectory().path)
        val freeStorageGb = (stat.availableBlocksLong * stat.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)
        val totalStorageGb = (stat.blockCountLong * stat.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)

        col.addView(UiKit.sectionTitle(this, "Hardware Dispositivo Reale"))
        col.addView(UiKit.card(this).apply {
            addView(UiKit.label(this@MainActivity,
                "Modello: ${Build.MANUFACTURER} ${Build.MODEL}\n" +
                    "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
                    "CPU Core: ${Runtime.getRuntime().availableProcessors()}  •  ABI: ${Build.SUPPORTED_ABIS.joinToString(", ")}\n" +
                    "RAM disponibile: $availRamMb MB / $totalRamMb MB\n" +
                    String.format(Locale.ITALIAN, "Storage interno libero: %.2f GB / %.2f GB", freeStorageGb, totalStorageGb),
                12.5f, UiKit.TEXT))
        })

        col.addView(UiKit.sectionTitle(this, "Nodi Distribuiti (J-NET)"))
        col.addView(UiKit.label(this, core.network.distributedStatus(), 11.5f, UiKit.WARN))
        core.network.listNodes().forEach { n ->
            col.addView(UiKit.card(this).apply {
                addView(UiKit.label(this@MainActivity, "${n.name} [${n.status}]", 13f, UiKit.OK, true))
                addView(UiKit.label(this@MainActivity, "Ruolo: ${n.role}  •  Endpoint: ${n.endpoint}", 11.5f, UiKit.MUTED))
            })
        }

        col.addView(UiKit.sectionTitle(this, "Proposte Evoluzione (J-EVO)"))
        col.addView(UiKit.button(this, "+ Proponi Modifica (Operativa / Strutturale)", UiKit.CYAN, UiKit.BG).apply {
            setOnClickListener { showEvoDialog() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = UiKit.dp(this@MainActivity, 8) })

        val evos = core.evolution.listProposals()
        if (evos.isEmpty()) {
            col.addView(UiKit.label(this, "Nessuna proposta evolutiva registrata.", 12f, UiKit.MUTED))
        } else {
            evos.forEach { e ->
                col.addView(UiKit.card(this).apply {
                    val decidedInfo = if (e.decidedBy.isNotBlank()) " • decisa da ${e.decidedBy}" else ""
                    addView(UiKit.label(this@MainActivity, "${e.title} [${e.scope} • ${e.status}$decidedInfo]", 13f, UiKit.TEXT, true))
                    addView(UiKit.label(this@MainActivity, e.rationale, 11.5f, UiKit.MUTED))
                })
            }
        }
        return sv
    }

    private fun showEvoDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(this@MainActivity, 16), UiKit.dp(this@MainActivity, 10), UiKit.dp(this@MainActivity, 16), UiKit.dp(this@MainActivity, 4))
        }
        val titleEt = UiKit.input(this, "Titolo proposta")
        val ratEt = UiKit.input(this, "Motivazione / impatto")
        val structCb = CheckBox(this).apply { text = "Modifica strutturale (richiede approvazione J-GOV)"; setTextColor(UiKit.TEXT) }
        box.addView(titleEt); box.addView(ratEt); box.addView(structCb)

        AlertDialog.Builder(this)
            .setTitle("Proposta Evoluzione J-EVO")
            .setView(box)
            .setPositiveButton("Invia") { _, _ ->
                if (titleEt.text.isNotBlank()) {
                    val res = core.evolution.propose(titleEt.text.toString(), ratEt.text.toString(), structCb.isChecked)
                    if (res == null) {
                        Toast.makeText(this@MainActivity, "Proposta operativa bloccata da J-GOV.", Toast.LENGTH_LONG).show()
                    }
                    openScreen(if (structCb.isChecked) 7 else 6)
                }
            }
            .setNegativeButton("Annulla", null)
            .show()
    }

    // ==================== H. GOVERNANCE & LOG ====================
    private fun buildGovernance(): View {
        val (sv, col) = scrollableContainer()
        col.addView(UiKit.label(this, "Governance Indipendente (J-GOV)", 16f, UiKit.TEXT, true))
        col.addView(UiKit.label(this, "Le regole immutabili non possono essere disattivate né modificate da J-EVO o altri moduli.", 12f, UiKit.MUTED))

        col.addView(UiKit.sectionTitle(this, "Identità Corrente (J-IDN)"))
        val idn = core.identity.current()
        col.addView(UiKit.card(this, UiKit.TEAL).apply {
            addView(UiKit.label(this@MainActivity, "Versione v${idn.version} — Approvata da: ${idn.approvedBy}", 12f, UiKit.TEAL, true))
            addView(UiKit.label(this@MainActivity, idn.principles, 11.5f, UiKit.TEXT))
            addView(UiKit.button(this@MainActivity, "Richiedi Modifica Identità", UiKit.SURFACE_ALT, UiKit.WARN).apply {
                setOnClickListener { showIdentityRequestDialog(idn) }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = UiKit.dp(this@MainActivity, 8) })
        })

        col.addView(UiKit.sectionTitle(this, "Coda Approvazioni Umane"))
        val approvals = core.governance.listApprovals()
        if (approvals.isEmpty()) {
            col.addView(UiKit.label(this, "Nessuna richiesta di approvazione in attesa.", 12f, UiKit.MUTED))
        } else {
            approvals.forEach { a ->
                val card = UiKit.card(this, if (a.status == "PENDING") UiKit.WARN else UiKit.BORDER)
                val decMeta = if (a.decidedBy.isNotBlank()) " • ${a.decidedBy}" else ""
                card.addView(UiKit.label(this, "[${a.module} • ${a.status}$decMeta] ${a.title}", 13f, UiKit.TEXT, true))
                card.addView(UiKit.label(this, a.description, 11.5f, UiKit.MUTED))
                if (a.status == "PENDING") {
                    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, UiKit.dp(this@MainActivity, 6), 0, 0) }
                    row.addView(UiKit.button(this, "Approva", UiKit.OK, UiKit.BG).apply {
                        setOnClickListener { core.governance.decideByHuman(a.id, true, "Utente"); openScreen(7) }
                    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = UiKit.dp(this@MainActivity, 6) })
                    row.addView(UiKit.button(this, "Rifiuta", UiKit.DANGER, UiKit.BG).apply {
                        setOnClickListener { core.governance.decideByHuman(a.id, false, "Utente"); openScreen(7) }
                    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    card.addView(row)
                } else if (a.status == "APPROVED" && a.changeType == "STRUCTURAL_IDENTITY") {
                    card.addView(UiKit.button(this, "Applica Nuova Versione Identità", UiKit.TEAL, UiKit.BG).apply {
                        setOnClickListener {
                            val newVer = core.identity.applyApprovedIdentityUpdate(a.id, a.decidedBy.ifBlank { "Utente" })
                            if (newVer > 0) {
                                Toast.makeText(this@MainActivity, "Identità aggiornata alla versione v$newVer.", Toast.LENGTH_LONG).show()
                            } else {
                                Toast.makeText(this@MainActivity, "Impossibile applicare: payload o approvazione non validi.", Toast.LENGTH_LONG).show()
                            }
                            openScreen(7)
                        }
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = UiKit.dp(this@MainActivity, 6) })
                }
                col.addView(card)
            }
        }

        col.addView(UiKit.sectionTitle(this, "Permessi e Regole"))
        core.governance.listPermissions().forEach { p ->
            val card = UiKit.card(this)
            val cb = CheckBox(this).apply {
                text = p.title + (if (p.immutable) " [IMMUTABILE]" else "")
                setTextColor(if (p.immutable) UiKit.TEAL else UiKit.TEXT)
                isChecked = p.enabled
                isEnabled = !p.immutable
                setOnCheckedChangeListener { _, checked ->
                    core.governance.setPermissionByHuman(p.key, checked)
                }
            }
            card.addView(cb)
            card.addView(UiKit.label(this, p.description, 11.5f, UiKit.MUTED))
            col.addView(card)
        }

        col.addView(UiKit.sectionTitle(this, "Log Audit ed Eventi (J-OBS)"))
        core.observability.recent(25).forEach { ev ->
            val c = when (ev.level) {
                EventLevel.ERROR -> UiKit.DANGER
                EventLevel.WARN -> UiKit.WARN
                EventLevel.AUDIT -> UiKit.TEAL
                EventLevel.INFO -> UiKit.MUTED
            }
            col.addView(UiKit.label(this, "${df.format(Date(ev.createdAt))} [${ev.module}:${ev.level}] ${ev.message}", 11f, c))
        }
        return sv
    }

    private fun showIdentityRequestDialog(current: IdentityRecord) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(this@MainActivity, 16), UiKit.dp(this@MainActivity, 10), UiKit.dp(this@MainActivity, 16), UiKit.dp(this@MainActivity, 4))
        }
        val info = UiKit.label(this, "La modifica non verrà applicata subito: creerà una richiesta in J-GOV che richiede approvazione umana esplicita.", 11.5f, UiKit.WARN)
        val prinEt = UiKit.input(this, "Nuovi principi fondamentali", current.principles).apply { minLines = 4 }
        val polEt = UiKit.input(this, "Policy autonomia", current.autonomyPolicy)
        box.addView(info); box.addView(prinEt); box.addView(polEt)

        AlertDialog.Builder(this)
            .setTitle("Richiesta Modifica Identità")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Invia a J-GOV") { _, _ ->
                if (prinEt.text.isNotBlank()) {
                    core.identity.requestIdentityChange(prinEt.text.toString(), polEt.text.toString())
                    Toast.makeText(this@MainActivity, "Richiesta inviata alla coda J-GOV.", Toast.LENGTH_SHORT).show()
                    openScreen(7)
                }
            }
            .setNegativeButton("Annulla", null)
            .show()
    }

    private fun filterChip(text: String, active: Boolean, onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(if (active) UiKit.BG else UiKit.MUTED)
            background = UiKit.box(this@MainActivity, if (active) UiKit.CYAN else UiKit.SURFACE_ALT, if (active) UiKit.CYAN else UiKit.BORDER, 6, 1)
            setPadding(UiKit.dp(this@MainActivity, 10), UiKit.dp(this@MainActivity, 4), UiKit.dp(this@MainActivity, 10), UiKit.dp(this@MainActivity, 4))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiKit.dp(this@MainActivity, 30)).apply {
                rightMargin = UiKit.dp(this@MainActivity, 6)
            }
            setOnClickListener { onClick() }
        }
}
