package com.tompi.helioscontrol.ui

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.tompi.helioscontrol.Address
import com.tompi.helioscontrol.CardState
import com.tompi.helioscontrol.R
import com.tompi.helioscontrol.UiState
import com.tompi.helioscontrol.helios.Booster
import com.tompi.helioscontrol.helios.Bypass
import com.tompi.helioscontrol.helios.DeviceErrors
import com.tompi.helioscontrol.helios.DeviceStatus
import com.tompi.helioscontrol.helios.Filter
import com.tompi.helioscontrol.helios.HeliosClient
import com.tompi.helioscontrol.helios.LevelState
import com.tompi.helioscontrol.helios.MonthDay
import com.tompi.helioscontrol.helios.Temperatures
import com.tompi.helioscontrol.ui.theme.HeliosControlTheme
import com.tompi.helioscontrol.ui.theme.headerColors
import java.time.Month
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HeliosScreen(
    ui: UiState,
    onRefresh: () -> Unit,
    onRefreshLevel: () -> Unit,
    onRefreshTemperatures: () -> Unit,
    onRefreshFilter: () -> Unit,
    onRefreshBypass: () -> Unit,
    onRestartFilterTimer: () -> Unit,
    onRefreshErrors: () -> Unit,
    onClearErrors: () -> Unit,
    onRefreshStatus: () -> Unit,
    onHideSdCardWarning: () -> Unit,
    onLevel: (Int) -> Unit,
    onStartBooster: (level: Int, minutes: Int) -> Unit,
    onStopBooster: () -> Unit,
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
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ic_house_fan), contentDescription = null, Modifier.size(28.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.app_name))
                    }
                },
                colors = headerColors(),
                actions = {
                    IconButton(onClick = { showSettings = true }) {
                        Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.settings))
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
                ui.message?.let { WarningCard(if (it.argument == null) stringResource(it.text) else stringResource(it.text, it.argument)) }
                DeviceWarnings(ui.errors.value, ui.status.value, ui.filter.value, ui.sdCardWarningHidden, onHideSdCardWarning)
                LevelSection(ui.level, ui.booster, onLevel, onStartBooster, onStopBooster, onRefreshLevel)
                TemperatureSection(ui.temperatures, onRefreshTemperatures)
                FilterSection(ui.filter, onRestartFilterTimer, onRefreshFilter)
                BypassSection(ui.bypass, onRefreshBypass)
                ErrorSection(ui.errors, onClearErrors, onRefreshErrors)
                StatusSection(ui.status, onRefreshStatus)
            }
        }
    }
}

/** A kártyák váza mindig látszik; ez null, amíg nincs friss adat (töltéskor vagy hiba után). */
private fun <T> CardState<T>.fresh(): T? = value.takeUnless { loading }

/** A fokozat választója; amíg a booster fut, a helyén a booster állapota látszik. */
@Composable
private fun LevelSection(
    levelCard: CardState<LevelState>,
    boosterCard: CardState<Booster>,
    onLevel: (Int) -> Unit,
    onStartBooster: (level: Int, minutes: Int) -> Unit,
    onStopBooster: () -> Unit,
    onRefresh: () -> Unit,
) {
    val loading = levelCard.loading || boosterCard.loading
    val level = levelCard.fresh()
    // Töltés közben is megmarad, hogy a kártya ne váltson alakot.
    val booster = boosterCard.value
    val running = booster?.running == true
    val levels = HeliosClient.LEVELS.map { it to "$it" }

    Section(
        title = stringResource(R.string.level),
        action = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (running) {
                    SpinningFan()
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.booster), color = MaterialTheme.colorScheme.tertiary)
                } else if (loading) {
                    LinearProgressIndicator(Modifier.width(56.dp))
                }
                RefreshButton(stringResource(R.string.level_refresh), loading, onRefresh)
            }
        },
    ) {
        if (running) {
            RunningBooster(booster, boosterCard.loading, levels, onStopBooster)
        } else {
            // Amíg nem tudni, hogy fut-e a booster, a fokozat már látszik, de még nem állítható.
            Choice(levels, level?.level, level != null && !boosterCard.loading, onLevel) {
                stringResource(R.string.level_value, it)
            }
            if (level?.quiet == true) {
                Text(stringResource(R.string.level_quiet_note), style = MaterialTheme.typography.bodyMedium)
            }
            var choosing by rememberSaveable { mutableStateOf(false) }
            OutlinedButton(
                onClick = { choosing = true },
                modifier = Modifier.fillMaxWidth(),
                enabled = boosterCard.fresh() != null,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.tertiary),
            ) { Text(stringResource(R.string.booster)) }
            if (choosing && booster != null) {
                BoosterDialog(
                    booster = booster,
                    onStart = { boosterLevel, minutes ->
                        choosing = false
                        onStartBooster(boosterLevel, minutes)
                    },
                    onDismiss = { choosing = false },
                )
            }
        }
    }
}

@Composable
private fun RunningBooster(booster: Booster, loading: Boolean, levels: List<Pair<Int, String>>, onStop: () -> Unit) {
    Choice(levels, booster.level, enabled = false, onSelect = {}, muted = true) {
        stringResource(R.string.booster_level_value, it)
    }
    ValueRow(stringResource(R.string.booster_remaining), stringResource(R.string.minutes, booster.remainingMinutes), loading)
    LinearProgressIndicator(
        progress = { if (booster.minutes > 0) booster.remainingMinutes.toFloat() / booster.minutes else 0f },
        modifier = Modifier.fillMaxWidth(),
    )
    Button(onClick = onStop, modifier = Modifier.fillMaxWidth(), enabled = !loading) {
        Text(stringResource(R.string.booster_stop))
    }
}

/** A készülékben tárolt értékekről indul; amit itt átállítanak, csak indításkor megy el. */
@Composable
private fun BoosterDialog(booster: Booster, onStart: (level: Int, minutes: Int) -> Unit, onDismiss: () -> Unit) {
    var level by rememberSaveable { mutableStateOf(booster.level.takeIf { it in HeliosClient.BOOSTER_LEVELS }) }
    var minutes by rememberSaveable { mutableIntStateOf(boosterStep(booster.minutes.toFloat())) }
    val range = HeliosClient.BOOSTER_MINUTES
    val duration = stringResource(R.string.minutes, minutes)
    val durationDescription = stringResource(R.string.booster_duration_description)

    Dialog(onDismissRequest = onDismiss) {
        Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.booster), style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.booster_level), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Choice(HeliosClient.BOOSTER_LEVELS.map { it to "$it" }, level, enabled = true, onSelect = { level = it }) {
                    stringResource(R.string.booster_level_value, it)
                }
                ValueRow(stringResource(R.string.booster_duration), duration, loading = false)
                Slider(
                    value = minutes.toFloat(),
                    onValueChange = { minutes = boosterStep(it) },
                    modifier = Modifier.semantics {
                        contentDescription = durationDescription
                        stateDescription = duration
                    },
                    valueRange = range.first.toFloat()..range.last.toFloat(),
                )
                Button(
                    onClick = { level?.let { onStart(it, minutes) } },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = level != null,
                ) { Text(stringResource(R.string.booster_start)) }
            }
        }
    }
}

@Composable
private fun SpinningFan() {
    val angle = rememberInfiniteTransition().animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 3_000, easing = LinearEasing)),
    )
    Icon(
        painterResource(R.drawable.ic_fan),
        contentDescription = null,
        // A szöget csak rajzoláskor olvassa, így forgás közben nem épül újra a kártya.
        modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = angle.value },
        tint = MaterialTheme.colorScheme.tertiary,
    )
}

/** 5 perces lépésekre kerekít, a megengedett tartományon belül. */
private fun boosterStep(minutes: Float): Int =
    ((minutes / 5).roundToInt() * 5).coerceIn(HeliosClient.BOOSTER_MINUTES)

@Composable
private fun TemperatureSection(card: CardState<Temperatures>, onRefresh: () -> Unit) {
    val loading = card.loading
    val state = card.fresh()
    Section(stringResource(R.string.temperatures), action = { RefreshButton(stringResource(R.string.temperatures_refresh), loading, onRefresh) }) {
        ValueRow(stringResource(R.string.temperature_outdoor), state?.let { temperature(it.outdoor) }, loading)
        ValueRow(stringResource(R.string.temperature_supply), state?.let { temperature(it.supply) }, loading)
        ValueRow(stringResource(R.string.temperature_extract), state?.let { temperature(it.extract) }, loading)
        ValueRow(stringResource(R.string.temperature_exhaust), state?.let { temperature(it.exhaust) }, loading)
        ValueRow(
            stringResource(R.string.heat_recovery),
            state?.let { temperatures ->
                temperatures.recoveryPercent?.let { stringResource(R.string.percent, it) }
                    ?: stringResource(R.string.heat_recovery_unknown)
            },
            loading,
        )
    }
}

@Composable
private fun FilterSection(card: CardState<Filter>, onRestartTimer: () -> Unit, onRefresh: () -> Unit) {
    Section(
        title = stringResource(R.string.filter),
        action = { RefreshButton(stringResource(R.string.filter_refresh), card.loading, onRefresh) },
    ) {
        ValueRow(stringResource(R.string.filter_change), card.fresh()?.let { filter(it.minutesLeft) }, card.loading)
        ConfirmedButton(
            text = stringResource(R.string.filter_changed),
            question = stringResource(R.string.filter_changed_question),
            explanation = stringResource(R.string.filter_changed_explanation),
            enabled = card.fresh() != null,
            onConfirm = onRestartTimer,
        )
    }
}

@Composable
private fun BypassSection(card: CardState<Bypass>, onRefresh: () -> Unit) {
    val loading = card.loading
    val state = card.fresh()
    Section(
        title = stringResource(R.string.bypass),
        action = { RefreshButton(stringResource(R.string.bypass_refresh), loading, onRefresh) },
    ) {
        ValueRow(
            stringResource(R.string.bypass_state),
            state?.let {
                when (it.open) {
                    true -> stringResource(R.string.bypass_open)
                    false -> stringResource(R.string.bypass_closed)
                    null -> stringResource(R.string.bypass_unknown)
                }
            },
            loading,
        )
        ValueRow(
            stringResource(R.string.bypass_period),
            state?.let { stringResource(R.string.bypass_period_value, date(it.from), date(it.to)) },
            loading,
        )
        ValueRow(
            stringResource(R.string.bypass_limits),
            state?.let { stringResource(R.string.bypass_limits_value, it.roomTemperature, it.outdoorTemperature) },
            loading,
        )
    }
}

@Composable
private fun ErrorSection(card: CardState<DeviceErrors>, onClear: () -> Unit, onRefresh: () -> Unit) {
    Section(
        title = stringResource(R.string.errors),
        action = { RefreshButton(stringResource(R.string.errors_refresh), card.loading, onRefresh) },
    ) {
        ValueRow(
            stringResource(R.string.error_code),
            card.fresh()?.let { it.errors.joinToString().ifEmpty { stringResource(R.string.error_code_none) } },
            card.loading,
        )
        // Töltés közben is megmarad, hogy a kártya ne váltson alakot.
        if (card.value?.errors.orEmpty().isNotEmpty()) {
            ConfirmedButton(
                text = stringResource(R.string.errors_clear),
                question = stringResource(R.string.errors_clear_question),
                explanation = stringResource(R.string.errors_clear_explanation),
                enabled = !card.loading,
                onConfirm = onClear,
            )
        }
    }
}

/** Gomb, amely csak megerősítés után hajtja végre a műveletet. */
@Composable
private fun ConfirmedButton(
    text: String,
    question: String,
    explanation: String,
    enabled: Boolean,
    onConfirm: () -> Unit,
) {
    var asking by rememberSaveable { mutableStateOf(false) }
    val color = MaterialTheme.colorScheme.tertiary
    OutlinedButton(
        onClick = { asking = true },
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
    ) { Text(text) }
    if (asking) {
        val buttonColors = ButtonDefaults.textButtonColors(contentColor = color)
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(question) },
            text = { Text(explanation) },
            confirmButton = {
                TextButton(
                    onClick = {
                        asking = false
                        onConfirm()
                    },
                    colors = buttonColors,
                ) { Text(stringResource(R.string.yes)) }
            },
            dismissButton = {
                TextButton(onClick = { asking = false }, colors = buttonColors) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun StatusSection(card: CardState<DeviceStatus>, onRefresh: () -> Unit) {
    val loading = card.loading
    val state = card.fresh()
    Section(
        title = stringResource(R.string.status),
        action = { RefreshButton(stringResource(R.string.status_refresh), loading, onRefresh) },
    ) {
        ValueRow(
            stringResource(R.string.fan_rpm),
            state?.let { stringResource(R.string.fan_rpm_value, it.supplyRpm, it.extractRpm) },
            loading,
        )
        if ((card.value?.preheaterPercent ?: 0) > 0) {
            ValueRow(
                stringResource(R.string.preheater),
                state?.let { stringResource(R.string.percent, it.preheaterPercent) },
                loading,
            )
        }
        ValueRow(stringResource(R.string.operating_time), state?.let { hours(it.fanMinutes) }, loading)
        // Ugyanaz években és hónapokban, az órák alatt.
        ValueRow("", state?.let { yearsAndMonths(it.fanMinutes) }, loading)
        ValueRow(stringResource(R.string.preheater_operating_time), state?.let { hours(it.preheaterMinutes) }, loading)
        ValueRow(stringResource(R.string.firmware), state?.firmware, loading)
    }
}

/** A gomb nagyobb a címsornál, de nem növeli meg a kártyát; az ikon a jobb szélhez igazodik. */
@Composable
private fun RefreshButton(description: String, loading: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.height(24.dp).offset(x = 12.dp).requiredSize(48.dp),
        enabled = !loading,
        colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
    ) {
        Icon(painterResource(R.drawable.ic_refresh), contentDescription = description)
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
    /** A kiválasztott elem is szürke, hogy ne tűnjön kapcsolhatónak. */
    muted: Boolean = false,
    description: @Composable (T) -> String,
) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (value, label) ->
            val text = description(value)
            SegmentedButton(
                selected = value == selected,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                enabled = enabled,
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = MaterialTheme.colorScheme.primary,
                    activeContentColor = MaterialTheme.colorScheme.onPrimary,
                    inactiveContainerColor = Color.Transparent,
                    disabledInactiveContainerColor = Color.Transparent,
                    disabledActiveContainerColor =
                        if (muted) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primary,
                    disabledActiveContentColor =
                        if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onPrimary,
                ),
                icon = {},
                modifier = Modifier.semantics { contentDescription = text },
            ) { Text(label) }
        }
    }
}

@Composable
private fun ValueRow(label: String, value: String?, loading: Boolean) {
    TwoSided {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Value(value, loading, MaterialTheme.typography.titleMedium)
    }
}

/**
 * Két elem a sor két szélén. Ha nagy betűméretnél nem férnek el egymás mellett,
 * a második az első alá kerül, jobbra igazítva.
 */
@Composable
private fun TwoSided(content: @Composable () -> Unit) {
    Layout(content, Modifier.fillMaxWidth()) { measurables, constraints ->
        val (start, end) = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val width = constraints.maxWidth
        val gap = if (start.width > 0) 16.dp.roundToPx() else 0
        if (start.width + gap + end.width <= width) {
            val height = maxOf(start.height, end.height)
            layout(width, height) {
                start.placeRelative(0, (height - start.height) / 2)
                end.placeRelative(width - end.width, (height - end.height) / 2)
            }
        } else {
            val top = if (start.width > 0) start.height else 0
            layout(width, top + end.height) {
                start.placeRelative(0, 0)
                end.placeRelative(width - end.width, top)
            }
        }
    }
}

/** Egy érték, töltéskor a helyén csíkkal. A magassága nem változik, így a képernyő nem ugrál. */
@Composable
private fun Value(text: String?, loading: Boolean, style: TextStyle) {
    Box(contentAlignment = Alignment.CenterStart) {
        Text(if (loading) "" else text ?: stringResource(R.string.no_value), style = style)
        if (loading) LinearProgressIndicator(Modifier.width(56.dp))
    }
}

/** A készülék hibái és teendői. Frissítés közben is látszanak, hogy a képernyő ne ugráljon. */
@Composable
private fun DeviceWarnings(
    errors: DeviceErrors?,
    status: DeviceStatus?,
    filter: Filter?,
    sdCardHidden: Boolean,
    onHideSdCard: () -> Unit,
) {
    if (errors != null) {
        val texts = stringArrayResource(R.array.device_errors)
        errors.errors.forEach { WarningCard(stringResource(R.string.device_error, it, texts[it - 1])) }
        errors.warnings.forEach {
            WarningCard(
                if (it == HUMIDITY_SENSOR_WARNING) stringResource(R.string.warning_humidity_sensor)
                else stringResource(R.string.warning_unknown, it)
            )
        }
    }
    if (status?.sdCardWorn == true && !sdCardHidden) {
        WarningCard(stringResource(R.string.warning_sd_card), onHideSdCard)
    }
    if (filter?.due == true) WarningCard(stringResource(R.string.warning_filter))
}

private const val HUMIDITY_SENSOR_WARNING = 1

@Composable
private fun WarningCard(text: String, onHide: (() -> Unit)? = null) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        if (onHide == null) {
            Text(text, Modifier.padding(16.dp))
        } else {
            Text(text, Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp))
            TextButton(
                onClick = onHide,
                modifier = Modifier.align(Alignment.End).padding(horizontal = 4.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer),
            ) { Text(stringResource(R.string.hide)) }
        }
    }
}

@Composable
private fun filter(minutes: Long): String {
    val days = ((minutes + MINUTES_PER_DAY - 1) / MINUTES_PER_DAY).toInt()
    return if (days <= 0) stringResource(R.string.filter_due) else pluralStringResource(R.plurals.filter_days, days, days)
}

private const val MINUTES_PER_DAY = 24 * 60

@Composable
private fun hours(minutes: Long): String = stringResource(R.string.hours, minutes / 60)

@Composable
private fun yearsAndMonths(minutes: Long): String {
    val total = (minutes / MINUTES_PER_MONTH).toInt()
    val years = total / 12
    val months = total % 12
    return listOfNotNull(
        if (years > 0) pluralStringResource(R.plurals.years, years, years) else null,
        if (months > 0 || years == 0) pluralStringResource(R.plurals.months, months, months) else null,
    ).joinToString(" ")
}

/** Átlagos hónap: 365,25 nap tizenketted része. */
private const val MINUTES_PER_MONTH = 43_830

/** Hónap és nap a telefon nyelvén; a készülék akár nem létező napot (például június 31.) is adhat. */
@Composable
private fun date(value: MonthDay): String {
    val locale = LocalConfiguration.current.locales[0]
    val month = Month.of(value.month)
    val pattern = DateFormat.getBestDateTimePattern(locale, "MMMd")
    return java.time.MonthDay.of(month, value.day.coerceAtMost(month.maxLength()))
        .format(DateTimeFormatter.ofPattern(pattern, locale))
}

@Composable
private fun temperature(value: Double?): String =
    if (value == null) stringResource(R.string.temperature_no_sensor) else stringResource(R.string.celsius, value)

@Preview(showBackground = true)
@Composable
private fun HeliosScreenPreview() {
    HeliosControlTheme {
        HeliosScreen(
            ui = UiState(
                address = Address.DEFAULT,
                level = CardState(LevelState(level = 2, manual = true, quiet = false)),
                booster = CardState(Booster(running = false, remainingMinutes = 0, level = 4, minutes = 100)),
                temperatures = CardState(Temperatures(outdoor = 5.3, supply = 18.9, extract = 21.4, exhaust = 8.0)),
                status = CardState(loading = true),
            ),
            onRefresh = {}, onRefreshLevel = {}, onRefreshTemperatures = {}, onRefreshFilter = {},
            onRestartFilterTimer = {}, onRefreshErrors = {}, onClearErrors = {}, onRefreshBypass = {}, onRefreshStatus = {}, onHideSdCardWarning = {},
            onLevel = {}, onStartBooster = { _, _ -> }, onStopBooster = {}, onAddress = {},
        )
    }
}
