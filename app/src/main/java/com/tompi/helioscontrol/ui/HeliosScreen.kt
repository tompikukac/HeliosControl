package com.tompi.helioscontrol.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tompi.helioscontrol.Address
import com.tompi.helioscontrol.R
import com.tompi.helioscontrol.UiState
import com.tompi.helioscontrol.helios.HeliosClient
import com.tompi.helioscontrol.helios.HeliosStatus
import com.tompi.helioscontrol.helios.Temperatures
import com.tompi.helioscontrol.ui.theme.HeliosControlTheme
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HeliosScreen(
    ui: UiState,
    onRefresh: () -> Unit,
    onRefreshTemperatures: () -> Unit,
    onLevel: (Int) -> Unit,
    onManual: (Boolean) -> Unit,
    onParty: (Boolean) -> Unit,
    onAddress: (Address) -> Unit,
) {
    var showSettings by rememberSaveable { mutableStateOf(false) }
    if (showSettings) {
        BackHandler { showSettings = false }
        SettingsScreen(
            address = ui.address,
            onBack = { showSettings = false },
            onSave = {
                showSettings = false
                onAddress(it)
            },
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Szellőztető") },
                actions = {
                    IconButton(onClick = { showSettings = true }) {
                        Icon(painterResource(R.drawable.ic_settings), contentDescription = "Beállítások")
                    }
                },
            )
        },
    ) { padding ->
        // A töltést az értékek helyén látszó csíkok jelzik, ezért a lehúzás jelzője elengedés után eltűnik.
        var pulled by remember { mutableStateOf(false) }
        LaunchedEffect(pulled) { pulled = false }
        PullToRefreshBox(
            isRefreshing = pulled,
            onRefresh = {
                pulled = true
                onRefresh()
            },
            modifier = Modifier.padding(padding).fillMaxSize(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ui.message?.let { WarningCard(it) }
                val errorCode = ui.status?.errorCode ?: 0
                if (errorCode != 0L) WarningCard("A készülék hibát jelez, hibakód: $errorCode")
                val status = ui.status.takeUnless { ui.statusLoading }
                ControlSections(status, ui.statusLoading, onLevel, onManual, onParty)
                TemperatureSection(
                    ui.temperatures.takeUnless { ui.temperaturesLoading },
                    ui.temperaturesLoading,
                    onRefreshTemperatures,
                )
                StatusSection(status, ui.statusLoading)
            }
        }
    }
}

/** A váz mindig látszik; [state] null, amíg nincs érvényes adat (töltéskor vagy hiba után). */
@Composable
private fun ControlSections(
    state: HeliosStatus?,
    loading: Boolean,
    onLevel: (Int) -> Unit,
    onManual: (Boolean) -> Unit,
    onParty: (Boolean) -> Unit,
) {
    val enabled = state != null

    Section("Üzemmód") {
        Choice(listOf(false to "Automata", true to "Kézi"), state?.manual, enabled, onManual)
        Value(
            state?.let { if (it.manual) "A heti program most nem érvényesül." else "A heti program szerint működik." },
            loading,
            MaterialTheme.typography.bodyMedium,
        )
    }

    Section("Fokozat") {
        Choice(HeliosClient.LEVELS.map { it to "$it" }, state?.level, enabled, onLevel) { "$it. fokozat" }
        Value(
            state?.let {
                when {
                    it.party -> "A party mód felülírhatja a fokozatot."
                    it.quiet -> "A csendes mód felülírhatja a fokozatot."
                    !it.manual -> "Fokozat választásakor kézi módra vált."
                    else -> ""
                }
            },
            loading,
            MaterialTheme.typography.bodyMedium,
        )
    }

    Section("Party mód") {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Value(
                state?.let { if (it.party) "Még ${it.partyRemainingMinutes} perc" else "Kikapcsolva" },
                loading,
                MaterialTheme.typography.bodyLarge,
            )
            Switch(
                checked = state?.party == true,
                onCheckedChange = onParty,
                enabled = enabled,
                modifier = Modifier.semantics { contentDescription = "Party mód" },
            )
        }
    }
}

@Composable
private fun TemperatureSection(state: Temperatures?, loading: Boolean, onRefresh: () -> Unit) {
    Section(
        title = "Hőmérsékletek",
        action = {
            // A gomb nagyobb a címsornál, de nem növeli meg a kártyát; az ikon a jobb szélhez igazodik.
            IconButton(
                onClick = onRefresh,
                modifier = Modifier.height(24.dp).offset(x = 12.dp).requiredSize(48.dp),
                enabled = !loading,
            ) {
                Icon(painterResource(R.drawable.ic_refresh), contentDescription = "Hőmérsékletek frissítése")
            }
        },
    ) {
        ValueRow("Külső levegő", state?.let { temperature(it.outdoor) }, loading)
        ValueRow("Befújt levegő", state?.let { temperature(it.supply) }, loading)
        ValueRow("Elszívott levegő", state?.let { temperature(it.extract) }, loading)
        ValueRow("Kidobott levegő", state?.let { temperature(it.exhaust) }, loading)
    }
}

@Composable
private fun StatusSection(state: HeliosStatus?, loading: Boolean) {
    Section("Állapot") {
        ValueRow(
            "Bypass",
            state?.let {
                when (it.bypassOpen) {
                    true -> "Nyitva"
                    false -> "Zárva"
                    null -> "Nincs adat"
                }
            },
            loading,
        )
        ValueRow("Hibakód", state?.let { if (it.errorCode == 0L) "Nincs hiba" else "${it.errorCode}" }, loading)
    }
}

@Composable
private fun Section(
    title: String,
    action: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                action()
            }
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Choice(
    options: List<Pair<T, String>>,
    selected: T?,
    enabled: Boolean,
    onSelect: (T) -> Unit,
    description: (T) -> String? = { null },
) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = value == selected,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                enabled = enabled,
                icon = {},
                modifier = Modifier.semantics { description(value)?.let { contentDescription = it } },
            ) { Text(label) }
        }
    }
}

@Composable
private fun ValueRow(label: String, value: String?, loading: Boolean) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(label)
        Value(value, loading, MaterialTheme.typography.titleMedium)
    }
}

/** Egy érték, töltéskor a helyén csíkkal. A magassága nem változik, így a képernyő nem ugrál. */
@Composable
private fun Value(text: String?, loading: Boolean, style: TextStyle) {
    Box(contentAlignment = Alignment.CenterStart) {
        Text(if (loading) "" else text ?: "–", style = style)
        if (loading) LinearProgressIndicator(Modifier.width(56.dp))
    }
}

@Composable
private fun WarningCard(text: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) { Text(text, Modifier.padding(16.dp)) }
}

private fun temperature(value: Double?): String =
    if (value == null) "Nincs érzékelő" else String.format(Locale.forLanguageTag("hu"), "%.1f °C", value)

@Preview(showBackground = true)
@Composable
private fun HeliosScreenPreview() {
    HeliosControlTheme {
        HeliosScreen(
            ui = UiState(
                address = Address.DEFAULT,
                status = HeliosStatus(
                    manual = false, level = 2, party = false, partyRemainingMinutes = 0,
                    quiet = false, errorCode = 0, bypassOpen = false,
                ),
                temperatures = Temperatures(outdoor = 5.3, supply = 18.9, extract = 21.4, exhaust = 8.0),
            ),
            onRefresh = {}, onRefreshTemperatures = {}, onLevel = {}, onManual = {}, onParty = {}, onAddress = {},
        )
    }
}
