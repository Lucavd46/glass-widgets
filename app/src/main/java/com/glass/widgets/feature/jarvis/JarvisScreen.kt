package com.glass.widgets.feature.jarvis

import android.Manifest
import android.app.Application
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.glass.widgets.app.AppContainer
import com.glass.widgets.core.security.SecretStore
import com.glass.widgets.core.ui.components.GlassBackdrop
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassChip
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.components.GlassSegmented
import com.glass.widgets.core.ui.components.SectionHeader
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.feature.campus.W4Field
import com.glass.widgets.feature.campus.W4Notify
import com.glass.widgets.feature.campus.W4Text
import com.glass.widgets.feature.campus.W4TopBar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

class JarvisViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<Application>()
    private val dao = JarvisDatabase.get(app).dao()
    private val settings = JarvisSettings(app)
    private val secrets = AppContainer.get(app).secrets

    val reminders = dao.observeReminders().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val shortcuts = dao.observeShortcuts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val briefing = MutableStateFlow<BriefingText?>(null)
    val agenda = MutableStateFlow<List<AgendaLine>>(emptyList())
    val loading = MutableStateFlow(false)
    val reply = MutableStateFlow<JarvisReply?>(null)
    val message = MutableStateFlow<String?>(null)
    val apps = MutableStateFlow<List<AppTarget>>(emptyList())

    val briefingEnabled = MutableStateFlow(settings.briefingEnabled)
    val briefingTime = MutableStateFlow(settings.briefingHour to settings.briefingMinute)
    val speak = MutableStateFlow(settings.speakReplies)
    val ai = MutableStateFlow(settings.ai)
    val hasAiKey = MutableStateFlow(secrets.has(SecretStore.AI_API_KEY))

    init { refresh() }

    fun refresh() = viewModelScope.launch {
        loading.value = true
        try {
            val input = BriefingCollector.collect(ctx)
            briefing.value = BriefingFormatter.format(input)
            agenda.value = JarvisAgenda.nextItems(input, 8)
        } finally { loading.value = false }
    }

    fun ask(text: String) = viewModelScope.launch {
        if (text.isBlank()) return@launch
        reply.value = JarvisReply("Je réfléchis…")
        val r = runCatching { JarvisAssistant(AndroidJarvisEnvironment(ctx)).handle(CommandParser().parse(text)) }
            .getOrElse { JarvisReply("Erreur : ${it.message}") }
        reply.value = r
        r.openPackage?.let { JarvisApps.launchIntent(ctx, it)?.let { i -> ctx.startActivity(i) } }
        refresh()
    }

    fun addReminder(text: String, due: Long?) = viewModelScope.launch {
        // Texte libre analysé localement (« appeler maman demain à 18h ») si aucune date n'a été choisie
        val parsed = if (due == null) CommandParser().parseReminder(text) else JarvisCommand.AddReminder(text.trim(), due)
        val r = JarvisReminders.add(ctx, parsed.text, parsed.dueMillis)
        message.value = "Rappel ajouté" + (r.dueMillis?.let { " pour ${TimeFormat.shortDay(it)} ${TimeFormat.hm(it)}" } ?: " (sans heure)") +
            (if (r.dueMillis != null && !W4Notify.canNotify(ctx)) " — notifications refusées : il n'apparaîtra que dans l'app et le widget." else ".")
        refresh()
    }

    fun setDone(r: ReminderEntity, done: Boolean) = viewModelScope.launch { JarvisReminders.setDone(ctx, r, done); refresh() }
    fun deleteReminder(id: Long) = viewModelScope.launch { JarvisReminders.delete(ctx, id); refresh() }

    fun loadApps() = viewModelScope.launch { if (apps.value.isEmpty()) apps.value = JarvisApps.launchable(ctx) }
    fun addShortcut(label: String, kind: String, target: String) = viewModelScope.launch {
        JarvisShortcuts.add(ctx, label, kind, target); message.value = "Raccourci « $label » ajouté."
    }
    fun deleteShortcut(id: Long) = viewModelScope.launch { JarvisShortcuts.delete(ctx, id) }

    fun setBriefing(enabled: Boolean, hour: Int, minute: Int) {
        settings.briefingEnabled = enabled; settings.briefingHour = hour; settings.briefingMinute = minute
        briefingEnabled.value = enabled; briefingTime.value = hour to minute
        JarvisAlarms.scheduleBriefing(ctx)
        message.value = if (enabled) "Briefing programmé chaque jour à %02d:%02d.".format(hour, minute) else "Briefing du matin désactivé."
    }

    fun setSpeak(v: Boolean) { settings.speakReplies = v; speak.value = v }

    fun saveAi(cfg: AiConfig, key: String?) {
        settings.ai = cfg
        ai.value = settings.ai
        if (key != null) secrets.put(SecretStore.AI_API_KEY, key.trim().ifEmpty { null })
        hasAiKey.value = secrets.has(SecretStore.AI_API_KEY)
        message.value = when {
            cfg.provider == AiProvider.NONE -> "IA externe désactivée : JARVIS fonctionne entièrement en local."
            !hasAiKey.value -> "Réglages enregistrés. Ajoutez une clé API pour activer l'IA."
            else -> "IA ${cfg.provider.label} configurée (clé chiffrée sur l'appareil)."
        }
    }

    fun deleteAiKey() { secrets.put(SecretStore.AI_API_KEY, null); hasAiKey.value = false; message.value = "Clé API supprimée." }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JarvisScreen(appWidgetId: Int?, onBack: () -> Unit) {
    val context = LocalContext.current
    val vm: JarvisViewModel = viewModel(factory = viewModelFactory { initializer { JarvisViewModel(context.applicationContext as Application) } })
    val briefing by vm.briefing.collectAsState()
    val agenda by vm.agenda.collectAsState()
    val loading by vm.loading.collectAsState()
    val reply by vm.reply.collectAsState()
    val message by vm.message.collectAsState()
    val reminders by vm.reminders.collectAsState()
    val shortcuts by vm.shortcuts.collectAsState()

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.message.value = if (granted) "Notifications autorisées." else "Notifications refusées : briefing et rappels ne seront visibles que dans l'app et le widget."
    }
    fun ensureNotif() {
        if (!W4Notify.canNotify(context) && Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    val calendarPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) vm.message.value = "Accès à l'agenda refusé : les rendez-vous ne figurent pas dans le résumé."
        vm.refresh()
    }

    GlassBackdrop {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                W4TopBar("JARVIS", onBack) {
                    GlassIconButton(Icons.Filled.Refresh, "Actualiser le résumé", { vm.refresh() })
                }
            }
            message?.let { m -> item { GlassCard(strong = true, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) { W4Text(m) } } }

            // ------------------------------------------------------------ parler / écrire
            item { AskCard(vm, reply) { context.startActivity(JarvisVoiceActivity.intent(context)) } }

            // ------------------------------------------------------------ résumé du jour
            item { SectionHeader(briefing?.greeting?.let { "$it — votre journée" } ?: "Votre journée") }
            val b = briefing
            if (b == null) item { W4Text(if (loading) "Préparation du résumé…" else "Résumé indisponible.", secondary = true) }
            else {
                if (b.isEmpty) item { W4Text("Rien de prévu : aucune donnée de cours, tâches, rendez-vous ou météo n'est encore configurée.", secondary = true) }
                items(b.sections) { s ->
                    GlassCard(contentPadding = PaddingValues(14.dp)) {
                        W4Text("${s.emoji} ${s.title}", style = MaterialTheme.typography.titleMedium)
                        s.lines.forEach { W4Text(it, secondary = true) }
                        if (s.title == "Agenda" && !com.glass.widgets.core.util.CalendarReader.hasPermission(context)) {
                            Spacer(Modifier.height(8.dp))
                            GlassButton("Autoriser l'agenda", { calendarPermission.launch(Manifest.permission.READ_CALENDAR) }, primary = false)
                        }
                    }
                }
                if (b.suggestions.isNotEmpty()) {
                    item { SectionHeader("Suggestions") }
                    items(b.suggestions) { s -> GlassCard(contentPadding = PaddingValues(14.dp)) { W4Text("${s.emoji} ${s.text}") } }
                }
            }
            if (agenda.isNotEmpty()) {
                item { SectionHeader("Prochains éléments") }
                item { GlassCard(contentPadding = PaddingValues(14.dp)) { agenda.forEach { W4Text("${it.emoji} ${it.text}") } } }
            }

            // ------------------------------------------------------------ rappels
            item { SectionHeader("Rappels") }
            item { ReminderEditor(context) { text, due -> vm.addReminder(text, due); if (due != null || text.any { it.isDigit() }) ensureNotif() } }
            if (reminders.isEmpty()) item { W4Text("Aucun rappel.", secondary = true) }
            items(reminders, key = { it.id }) { r ->
                GlassCard(contentPadding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            W4Text(r.text, style = MaterialTheme.typography.titleMedium)
                            W4Text(r.dueMillis?.let { "${TimeFormat.shortDay(it)} ${TimeFormat.hm(it)} · ${if (r.done) "fait" else TimeFormat.relative(it)}" }
                                ?: if (r.done) "fait" else "sans heure", secondary = true)
                        }
                        GlassChip(if (r.done) "Fait" else "À faire", r.done, { vm.setDone(r, !r.done) },
                            Modifier.semantics { stateDescription = if (r.done) "terminé" else "à faire" })
                        Spacer(Modifier.padding(4.dp))
                        GlassIconButton(Icons.Filled.Delete, "Supprimer le rappel ${r.text}", { vm.deleteReminder(r.id) })
                    }
                }
            }

            // ------------------------------------------------------------ raccourcis
            item { SectionHeader("Raccourcis personnalisés") }
            items(shortcuts, key = { it.id }) { s ->
                GlassCard(contentPadding = PaddingValues(14.dp), onClick = {
                    JarvisShortcuts.intent(context, s)?.let { runCatching { context.startActivity(it) } } ?: run { vm.message.value = "Cible introuvable (application désinstallée ?)." }
                }, onClickLabel = "Ouvrir ${s.label}") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        W4Text("${JarvisShortcuts.emoji(s)} ${s.label}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        GlassIconButton(Icons.Filled.Delete, "Supprimer le raccourci ${s.label}", { vm.deleteShortcut(s.id) })
                    }
                }
            }
            item { ShortcutEditor(vm) }

            // ------------------------------------------------------------ briefing du matin
            item { SectionHeader("Briefing du matin") }
            item { BriefingSettings(vm, context) { ensureNotif() } }

            // ------------------------------------------------------------ IA facultative
            item { SectionHeader("IA externe (facultative)") }
            item { AiSettings(vm) }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun AskCard(vm: JarvisViewModel, reply: JarvisReply?, onMic: () -> Unit) {
    var text by remember { mutableStateOf("") }
    GlassCard {
        W4Text("Demandez par exemple : « rappelle-moi d'appeler maman demain à 18 h », « mon prochain cours », « prochain tram », « quel temps fait-il », « ouvre Spotify ».", secondary = true)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            W4Field(text, { text = it }, "Écrire à JARVIS", Modifier.weight(1f))
            Spacer(Modifier.padding(4.dp))
            GlassIconButton(Icons.AutoMirrored.Filled.Send, "Envoyer", { vm.ask(text); text = "" })
        }
        Spacer(Modifier.height(10.dp))
        GlassButton("Parler", onMic, icon = Icons.Filled.Mic)
        reply?.let { r ->
            Spacer(Modifier.height(10.dp))
            W4Text(r.text, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            if (r.usedAi) W4Text("Réponse générée par l'IA externe configurée.", secondary = true)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderEditor(context: Context, onAdd: (String, Long?) -> Unit) {
    var text by remember { mutableStateOf("") }
    var due by remember { mutableStateOf<Long?>(null) }
    GlassCard {
        W4Field(text, { text = it }, "Rappel (ex. « sortir le linge dans 20 minutes »)")
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton(due?.let { "${TimeFormat.shortDay(it)} ${TimeFormat.hm(it)}" } ?: "Choisir date et heure", {
                val c = Calendar.getInstance()
                DatePickerDialog(context, { _, y, m, d ->
                    TimePickerDialog(context, { _, h, min ->
                        due = Calendar.getInstance().apply { set(y, m, d, h, min, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
                    }, c.get(Calendar.HOUR_OF_DAY), 0, true).show()
                }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
            }, primary = false)
            if (due != null) GlassButton("Sans heure", { due = null }, primary = false)
            GlassButton("Ajouter", { onAdd(text, due); text = ""; due = null }, enabled = text.isNotBlank())
        }
        W4Text("Sans date choisie, l'heure est déduite du texte (« demain », « à 18 h », « dans 2 heures »…).", secondary = true)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShortcutEditor(vm: JarvisViewModel) {
    var kind by remember { mutableStateOf(JarvisShortcuts.KIND_APP) }
    var label by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("") }
    val apps by vm.apps.collectAsState()
    GlassCard {
        GlassSegmented(listOf(JarvisShortcuts.KIND_APP, JarvisShortcuts.KIND_URL, JarvisShortcuts.KIND_ACTION), kind,
            { when (it) { JarvisShortcuts.KIND_APP -> "Appli"; JarvisShortcuts.KIND_URL -> "Lien"; else -> "Action" } },
            { kind = it; if (it == JarvisShortcuts.KIND_APP) vm.loadApps() }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        when (kind) {
            JarvisShortcuts.KIND_APP -> {
                if (apps.isEmpty()) GlassButton("Afficher les applications", { vm.loadApps() }, primary = false)
                else {
                    W4Field(filter, { filter = it }, "Rechercher une application")
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        apps.filter { filter.isBlank() || it.label.contains(filter.trim(), true) }.take(12).forEach { a ->
                            GlassChip(a.label, false, { vm.addShortcut(a.label, JarvisShortcuts.KIND_APP, a.packageName) })
                        }
                    }
                }
            }
            JarvisShortcuts.KIND_URL -> {
                W4Field(label, { label = it }, "Nom (ex. ENT)")
                W4Field(url, { url = it }, "Adresse web")
                Spacer(Modifier.height(8.dp))
                val normalized = JarvisShortcuts.normalizeUrl(url)
                GlassButton("Ajouter le lien", { vm.addShortcut(label.ifBlank { normalized!! }, JarvisShortcuts.KIND_URL, normalized!!); label = ""; url = "" },
                    enabled = normalized != null)
            }
            else -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                JarvisAction.entries.forEach { a -> GlassChip("${a.emoji} ${a.label}", false, { vm.addShortcut(a.label, JarvisShortcuts.KIND_ACTION, a.name) }) }
            }
        }
        Spacer(Modifier.height(4.dp))
        W4Text("Les raccourcis apparaissent ici et sur le widget JARVIS au format 4×4.", secondary = true)
    }
}

@Composable
private fun BriefingSettings(vm: JarvisViewModel, context: Context, ensureNotif: () -> Unit) {
    val enabled by vm.briefingEnabled.collectAsState()
    val time by vm.briefingTime.collectAsState()
    val speak by vm.speak.collectAsState()
    GlassCard {
        W4Text("Une notification chaque matin avec la météo, vos cours, rendez-vous, tâches et rappels du jour. Replanifiée automatiquement au redémarrage.", secondary = true)
        Spacer(Modifier.height(8.dp))
        GlassSegmented(listOf(false, true), enabled, { if (it) "Activé" else "Désactivé" },
            { vm.setBriefing(it, time.first, time.second); if (it) ensureNotif() }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        GlassButton("Heure : %02d:%02d".format(time.first, time.second), {
            TimePickerDialog(context, { _, h, m -> vm.setBriefing(enabled, h, m) }, time.first, time.second, true).show()
        }, primary = false)
        Spacer(Modifier.height(8.dp))
        GlassSegmented(listOf(true, false), speak, { if (it) "Réponses lues à voix haute" else "Réponses en texte seul" }, { vm.setSpeak(it) }, Modifier.fillMaxWidth())
    }
}

@Composable
private fun AiSettings(vm: JarvisViewModel) {
    val cfg by vm.ai.collectAsState()
    val hasKey by vm.hasAiKey.collectAsState()
    var provider by remember(cfg) { mutableStateOf(cfg.provider) }
    var base by remember(cfg) { mutableStateOf(cfg.baseUrl) }
    var model by remember(cfg) { mutableStateOf(cfg.model) }
    var key by remember { mutableStateOf("") }
    GlassCard {
        W4Text("JARVIS fonctionne sans IA : les commandes (rappels, météo, cours, transports, journée, ouvrir une appli) sont analysées sur le téléphone.", secondary = true)
        Spacer(Modifier.height(6.dp))
        W4Text("Si vous activez une IA, seul le TEXTE d'une question libre non reconnue est envoyé au fournisseur choisi (avec une consigne de style). Aucune donnée d'agenda, de cours, de rappel ni de position n'est transmise.")
        Spacer(Modifier.height(8.dp))
        GlassSegmented(AiProvider.entries.toList(), provider, { it.label }, {
            provider = it
            if (it == AiProvider.ANTHROPIC && model.isBlank()) model = AiConfig.ANTHROPIC_MODEL
        }, Modifier.fillMaxWidth())
        if (provider != AiProvider.NONE) {
            Spacer(Modifier.height(8.dp))
            W4Field(base, { base = it }, if (provider == AiProvider.ANTHROPIC) "URL de base (vide = ${AiConfig.ANTHROPIC_BASE})" else "URL de base (vide = ${AiConfig.OPENAI_BASE})")
            W4Field(model, { model = it }, "Modèle")
            W4Field(key, { key = it }, if (hasKey) "Nouvelle clé API (laisser vide pour garder)" else "Clé API", secret = true)
            W4Text(if (hasKey) "Une clé est enregistrée (chiffrée par l'Android Keystore)." else "Aucune clé enregistrée.", secondary = true)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassButton("Enregistrer", { vm.saveAi(AiConfig(provider, base, model), key.ifBlank { null }); key = "" },
                enabled = provider == AiProvider.NONE || model.isNotBlank())
            if (hasKey) GlassButton("Supprimer la clé", { vm.deleteAiKey() }, primary = false)
        }
    }
}
