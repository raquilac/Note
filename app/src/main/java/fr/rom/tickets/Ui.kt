package fr.rom.tickets

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val dayFmt = SimpleDateFormat("EEE d MMM · HH:mm", Locale.FRANCE)
private val monthFmt = SimpleDateFormat("MMMM yyyy", Locale.FRANCE)
private val hourFmt = SimpleDateFormat("HH:mm", Locale.FRANCE)

private fun String.cap() = replaceFirstChar { it.titlecase(Locale.FRANCE) }

@Composable
fun TicketsApp(settings: AppSettings, onScan: () -> Unit, onImport: () -> Unit) {
    var screen by rememberSaveable {
        mutableStateOf(if (settings.isConfigured) "home" else "settings")
    }
    when (screen) {
        "settings" -> {
            BackHandler(enabled = settings.isConfigured) { screen = "home" }
            SettingsScreen(
                settings = settings,
                canGoBack = settings.isConfigured,
                onDone = { screen = "home" },
            )
        }
        else -> HomeScreen(onScan = onScan, onImport = onImport, onSettings = { screen = "settings" })
    }
}

// ---------------------------------------------------------------- Accueil

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(onScan: () -> Unit, onImport: () -> Unit, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val items by ReceiptStore.items.collectAsState()
    var selectedId by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Noté") },
                actions = {
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "Réglages")
                    }
                },
            )
        },
        floatingActionButton = {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ExtendedFloatingActionButton(
                    onClick = onImport,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                ) { Text("Importer un PDF") }
                ExtendedFloatingActionButton(
                    onClick = onScan,
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("Scanner un ticket") },
                )
            }
        },
    ) { pad ->
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(pad).padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Aucun ticket pour l'instant.\nAppuie sur « Scanner un ticket », ou partage " +
                        "un PDF vers Noté depuis n'importe quelle appli.",
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(
                    top = pad.calculateTopPadding() + 8.dp,
                    bottom = pad.calculateBottomPadding() + 160.dp,
                ),
            ) {
                item(key = "summary") {
                    Summary(items, onRetryAll = {
                        items.filter { it.status != Status.SENT }.forEach { r ->
                            ReceiptStore.update(r.id) { it.copy(status = Status.PENDING, error = null) }
                            SendWorker.enqueue(ctx, r.id)
                        }
                    })
                }
                items.groupBy { monthFmt.format(Date(it.createdAt)).cap() }
                    .forEach { (month, list) ->
                        item(key = "m-$month") {
                            Text(
                                "$month · ${list.size}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                            )
                        }
                        items(list, key = { it.id }) { r ->
                            ReceiptRow(r) { selectedId = r.id }
                        }
                    }
            }
        }
    }

    val selected = selectedId?.let { id -> items.find { it.id == id } }
    if (selected != null) {
        ReceiptDialog(
            r = selected,
            onDismiss = { selectedId = null },
            onResend = {
                ReceiptStore.update(selected.id) { it.copy(status = Status.PENDING, error = null) }
                SendWorker.enqueue(ctx, selected.id)
                selectedId = null
            },
            onDelete = {
                ReceiptStore.delete(selected.id)
                selectedId = null
            },
        )
    }
}

@Composable
private fun Summary(items: List<Receipt>, onRetryAll: () -> Unit) {
    val sent = items.count { it.status == Status.SENT }
    val pending = items.count { it.status == Status.PENDING }
    val failed = items.count { it.status == Status.FAILED }
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Counter(sent, "envoyés", Ok)
                Counter(pending, "en attente", Waiting)
                Counter(failed, "en échec", Ko)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Historique conservé 2 mois. Les tickets non envoyés ne sont jamais effacés.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (failed > 0 || pending > 0) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onRetryAll) { Text("Tout renvoyer maintenant") }
            }
        }
    }
}

@Composable
private fun Counter(n: Int, label: String, color: Color) {
    Column {
        Text("$n", style = MaterialTheme.typography.headlineSmall, color = color)
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun ReceiptRow(r: Receipt, onClick: () -> Unit) {
    val (label, color) = when (r.status) {
        Status.SENT -> "Envoyé à ${hourFmt.format(Date(r.sentAt ?: r.createdAt))}" to Ok
        Status.PENDING -> (if (r.error == null) "Envoi en cours…" else "En attente de réseau…") to Waiting
        Status.FAILED -> "Échec : ${r.error ?: "inconnu"}" to Ko
    }
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = {
            AsyncImage(
                model = ReceiptStore.thumb(r),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)),
            )
        },
        headlineContent = { Text(dayFmt.format(Date(r.createdAt)).cap()) },
        supportingContent = {
            Text(
                (when {
                    r.attachment.endsWith(".pdf") && r.pages > 1 -> "PDF ${r.pages} p. · "
                    r.attachment.endsWith(".pdf") -> "PDF · "
                    else -> ""
                }) + label,
                color = if (r.status == Status.SENT) MaterialTheme.colorScheme.onSurfaceVariant else color,
                maxLines = 2,
            )
        },
        trailingContent = {
            Box(Modifier.size(12.dp).clip(CircleShape).background(color))
        },
    )
    HorizontalDivider(Modifier.padding(start = 84.dp))
}

@Composable
private fun ReceiptDialog(
    r: Receipt,
    onDismiss: () -> Unit,
    onResend: () -> Unit,
    onDelete: () -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dayFmt.format(Date(r.createdAt)).cap()) },
        text = {
            Column(
                Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                r.error?.let {
                    Text(it, color = Ko, style = MaterialTheme.typography.bodySmall)
                }
                for (n in 1..r.pages) {
                    AsyncImage(
                        model = ReceiptStore.page(r, n),
                        contentDescription = "Page $n",
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } },
        dismissButton = {
            Row {
                TextButton(onClick = onResend) { Text("Renvoyer") }
                TextButton(onClick = { if (confirmDelete) onDelete() else confirmDelete = true }) {
                    Text(if (confirmDelete) "Confirmer ?" else "Supprimer", color = Ko)
                }
            }
        },
    )
}

// ---------------------------------------------------------------- Réglages

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(settings: AppSettings, canGoBack: Boolean, onDone: () -> Unit) {
    val initial = remember { settings.mail }
    var from by rememberSaveable { mutableStateOf(initial.fromEmail) }
    var password by rememberSaveable { mutableStateOf(initial.password) }
    var host by rememberSaveable { mutableStateOf(initial.smtpHost) }
    var port by rememberSaveable { mutableStateOf(initial.smtpPort.toString()) }
    var user by rememberSaveable { mutableStateOf(initial.smtpUser) }
    var to by rememberSaveable { mutableStateOf(initial.toEmail) }
    var autoScan by rememberSaveable { mutableStateOf(settings.autoScan) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun current() = MailConfig(
        fromEmail = from.trim(),
        password = password.replace(" ", ""),
        smtpHost = host.trim(),
        smtpPort = port.toIntOrNull() ?: 0,
        smtpUser = user.trim(),
        toEmail = to.trim(),
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Réglages") },
                navigationIcon = {
                    if (canGoBack) {
                        IconButton(onClick = onDone) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                        }
                    }
                },
            )
        },
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "L'adresse d'envoi doit être vérifiée dans Concur " +
                    "(Profil › Adresses e-mail). Infomaniak : mot de passe de l'ADRESSE mail " +
                    "(idéalement un mot de passe dédié à cette app), pas celui du compte " +
                    "client Infomaniak. Gmail : serveur smtp.gmail.com + mot de passe d'application.",
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedTextField(
                value = from, onValueChange = { from = it },
                label = { Text("Adresse d'envoi (vérifiée dans Concur)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = password, onValueChange = { password = it },
                label = { Text("Mot de passe de l'adresse mail") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = to, onValueChange = { to = it },
                label = { Text("Destinataire") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth(),
            )

            Text("Serveur (laisser tel quel pour Infomaniak)", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = host, onValueChange = { host = it },
                    label = { Text("Serveur SMTP") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = port, onValueChange = { port = it.filter(Char::isDigit) },
                    label = { Text("Port") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(0.45f),
                )
            }
            OutlinedTextField(
                value = user, onValueChange = { user = it },
                label = { Text("Identifiant SMTP (vide = adresse d'envoi)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ouvrir le scanner dès le lancement", Modifier.weight(1f))
                Switch(checked = autoScan, onCheckedChange = { autoScan = it })
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = !testing && current().isComplete,
                    onClick = {
                        testing = true
                        testResult = "Envoi du test…"
                        val cfg = current()
                        scope.launch {
                            testResult = withContext(Dispatchers.IO) {
                                try {
                                    // Le test part vers TOI, pas vers ExpenseIt
                                    Mailer.send(
                                        cfg, cfg.fromEmail, "Test Noté",
                                        "Si tu lis ceci, l'envoi fonctionne.",
                                    )
                                    "✓ Test envoyé à ${cfg.fromEmail}"
                                } catch (e: Exception) {
                                    "✗ ${e.message ?: e.javaClass.simpleName}"
                                }
                            }
                            testing = false
                        }
                    },
                ) { Text("Tester l'envoi") }

                Button(
                    enabled = current().isComplete,
                    onClick = {
                        settings.mail = current()
                        settings.autoScan = autoScan
                        onDone()
                    },
                ) { Text("Enregistrer") }
            }
            testResult?.let {
                Text(it, color = if (it.startsWith("✗")) Ko else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}
