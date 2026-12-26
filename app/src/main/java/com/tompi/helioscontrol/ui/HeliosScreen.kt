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
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tompi.helioscontrol.Address
import com.tompi.helioscontrol.R
import com.tompi.helioscontrol.UiState
import com.tompi.helioscontrol.helios.HeliosClient
import com.tompi.helioscontrol.helios.HeliosState
import com.tompi.helioscontrol.ui.theme.HeliosControlTheme
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HeliosScreen(
    ui: UiState,
    onRefresh: () -> Unit,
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
                    TextButton(onClick = onRefresh, enabled = !ui.busy) { Text("Frissítés") }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(painterResource(R.drawable.ic_settings), contentDescription = "Beállítások")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.fillMaxWidth().height(4.dp)) {
                if (ui.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            ui.message?.let { WarningCard(it) }
            ui.helios?.let { HeliosContent(it, enabled = !ui.busy, onLevel, onManual, onParty) }
        }
    }
}

@Composable
private fun HeliosContent(
    state: HeliosState,
    enabled: Boolean,
    onLevel: (Int) -> Unit,
    onManual: (Boolean) -> Unit,
    onParty: (Boolean) -> Unit,
) {
    if (state.errorCode != 0L) WarningCard("A készülék hibát jelez, hibakód: ${state.errorCode}")

    Section("Üzemmód") {
        Choice(listOf(false to "Automata", true to "Kézi"), state.manual, enabled, onManual)
        Text(
            if (state.manual) "A heti program most nem érvényesül." else "A heti program szerint működik.",
            style = MaterialTheme.typography.bodyMedium,
        )
    }

    Section("Fokozat") {
        Choice(HeliosClient.LEVELS.map { it to "$it" }, state.level, enabled, onLevel) { "$it. fokozat" }
        val note = when {
            state.party -> "A party mód felülírhatja a fokozatot."
            state.quiet -> "A csendes mód felülírhatja a fokozatot."
            !state.manual -> "Fokozat választásakor kézi módra vált."
            else -> null
        }
        note?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }

    Section("Party mód") {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(if (state.party) "Még ${state.partyRemainingMinutes} perc" else "Kikapcsolva")
            Switch(
                checked = state.party,
                onCheckedChange = onParty,
                enabled = enabled,
                modifier = Modifier.semantics { contentDescription = "Party mód" },
            )
        }
    }

    Section("Hőmérsékletek") {
        ValueRow("Külső levegő", temperature(state.outdoor))
        ValueRow("Befújt levegő", temperature(state.supply))
        ValueRow("Elszívott levegő", temperature(state.extract))
        ValueRow("Kidobott levegő", temperature(state.exhaust))
    }

    Section("Állapot") {
        ValueRow(
            "Bypass",
            when (state.bypassOpen) {
                true -> "Nyitva"
                false -> "Zárva"
                null -> "Nincs adat"
            },
        )
        ValueRow("Hibakód", if (state.errorCode == 0L) "Nincs hiba" else "${state.errorCode}")
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Choice(
    options: List<Pair<T, String>>,
    selected: T,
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
private fun ValueRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Text(label)
        Text(value, style = MaterialTheme.typography.titleMedium)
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
                helios = HeliosState(
                    manual = false, level = 2, outdoor = 5.3, supply = 18.9, extract = 21.4, exhaust = 8.0,
                    party = false, partyRemainingMinutes = 0, quiet = false, errorCode = 0, bypassOpen = false,
                ),
            ),
            onRefresh = {}, onLevel = {}, onManual = {}, onParty = {}, onAddress = {},
        )
    }
}
