package com.tompi.helioscontrol

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tompi.helioscontrol.helios.Booster
import com.tompi.helioscontrol.helios.Bypass
import com.tompi.helioscontrol.helios.DeviceErrors
import com.tompi.helioscontrol.helios.DeviceStatus
import com.tompi.helioscontrol.helios.Filter
import com.tompi.helioscontrol.helios.HeliosBusyException
import com.tompi.helioscontrol.helios.HeliosClient
import com.tompi.helioscontrol.helios.HeliosException
import com.tompi.helioscontrol.helios.HeliosUnreachableException
import com.tompi.helioscontrol.helios.LevelState
import com.tompi.helioscontrol.helios.Temperatures
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Egy kártya adata. Hiba után a [value] null, hogy régi érték ne látszódjon. */
data class CardState<T>(
    val value: T? = null,
    /** Akkor is igaz, ha az olvasás még csak sorban áll. */
    val loading: Boolean = false,
)

/** A nyelv csak a megjelenítéskor dől el, ezért itt a szövegnek csak az azonosítója van. */
data class UiMessage(@param:StringRes val text: Int, val argument: String? = null)

data class UiState(
    val address: Address,
    val level: CardState<LevelState> = CardState(),
    val booster: CardState<Booster> = CardState(),
    val temperatures: CardState<Temperatures> = CardState(),
    val filter: CardState<Filter> = CardState(),
    val bypass: CardState<Bypass> = CardState(),
    val errors: CardState<DeviceErrors> = CardState(),
    val status: CardState<DeviceStatus> = CardState(),
    val message: UiMessage? = null,
    /** A felhasználó elrejtette az SD-kártya figyelmeztetését. */
    val sdCardWarningHidden: Boolean = false,
) {
    val isEmpty: Boolean
        get() = listOf(level, booster, temperatures, filter, bypass, errors, status).all { it.value == null && !it.loading }
}

/** Egy kártya helye az [UiState]-ben. */
private class Card<T>(
    val get: (UiState) -> CardState<T>,
    val set: UiState.(CardState<T>) -> UiState,
)

private val levelCard = Card({ it.level }, { copy(level = it) })
private val boosterCard = Card({ it.booster }, { copy(booster = it) })
private val temperaturesCard = Card({ it.temperatures }, { copy(temperatures = it) })
private val filterCard = Card({ it.filter }, { copy(filter = it) })
private val bypassCard = Card({ it.bypass }, { copy(bypass = it) })
private val errorsCard = Card({ it.errors }, { copy(errors = it) })
private val statusCard = Card({ it.status }, { copy(status = it) })

/**
 * Minden kártya külön kapcsolaton olvas. A készülékben egyetlen közös puffer van, ezért a
 * műveletek sorban, egyesével futnak. A sort csak a fő szál kezeli.
 */
class HeliosViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = application.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val queue = ArrayDeque<suspend () -> Unit>()
    private var worker: Job? = null

    /** Címváltáskor nő; a régi címről még úton lévő válasz így felismerhető. */
    private var generation = 0

    var ui by mutableStateOf(
        UiState(
            address = preferences.getString(KEY_ADDRESS, null)?.let(Address::parse) ?: Address.DEFAULT,
            sdCardWarningHidden = preferences.getBoolean(KEY_SD_CARD_HIDDEN, false),
        )
    )
        private set

    fun saveAddress(address: Address) {
        // Másik címen másik készülék lehet: annak a figyelmeztetése újra látszódjon.
        val hidden = ui.sdCardWarningHidden && address == ui.address
        preferences.edit {
            putString(KEY_ADDRESS, address.toString())
            putBoolean(KEY_SD_CARD_HIDDEN, hidden)
        }
        generation++
        queue.clear()
        ui = UiState(address, sdCardWarningHidden = hidden)
        refresh()
    }

    /** Minden kártya, a képernyő sorrendjében. */
    fun refresh() {
        ui = ui.copy(message = null)
        enqueue(levelCard) { readLevel() }
        enqueue(boosterCard) { readBooster() }
        enqueue(temperaturesCard) { readTemperatures() }
        enqueue(filterCard) { readFilter() }
        enqueue(bypassCard) { readBypass() }
        enqueue(errorsCard) { readErrors() }
        loadStatus()
    }

    /** A fokozat és a booster egy kártyán van; a sürgős művelet a sor elejére kerül, így a fokozat lesz az első. */
    fun refreshLevel() = refreshCard {
        enqueue(boosterCard, urgent = true) { readBooster() }
        reloadLevel()
    }

    fun refreshTemperatures() = refreshCard { enqueue(temperaturesCard, urgent = true) { readTemperatures() } }

    fun refreshFilter() = refreshCard { enqueue(filterCard, urgent = true) { readFilter() } }

    fun refreshBypass() = refreshCard { enqueue(bypassCard, urgent = true) { readBypass() } }

    fun refreshErrors() = refreshCard { enqueue(errorsCard, urgent = true) { readErrors() } }

    fun refreshStatus() = refreshCard { loadStatus(urgent = true) }

    /** Ha a készülék már nem kéri a cserét, az elrejtés is törlődik, hogy egy újabb hiba látszódjon. */
    private fun loadStatus(urgent: Boolean = false) = enqueue(
        statusCard,
        urgent = urgent,
        onSuccess = { if (!it.sdCardWorn && ui.sdCardWarningHidden) setSdCardWarningHidden(false) },
    ) { readStatus() }

    fun hideSdCardWarning() = setSdCardWarningHidden(true)

    private fun setSdCardWarningHidden(hidden: Boolean) {
        preferences.edit { putBoolean(KEY_SD_CARD_HIDDEN, hidden) }
        ui = ui.copy(sdCardWarningHidden = hidden)
    }

    private fun refreshCard(read: () -> Unit) {
        if (ui.isEmpty) {
            // Kapcsolathiba után minden kártya üres: ha a készülék újra elérhető, mind töltődjön be.
            refresh()
        } else {
            ui = ui.copy(message = null)
            read()
        }
    }

    fun setLevel(level: Int) = change(levelCard, { it.manual && it.level == level }) { setLevel(level) }

    fun startBooster(level: Int, minutes: Int) =
        change(boosterCard, { it.running && it.level == level && it.minutes == minutes }, ::reloadLevel) {
            startBooster(level, minutes)
        }

    fun stopBooster() = change(boosterCard, { !it.running }, ::reloadLevel) { stopBooster() }

    fun restartFilterTimer() = change(filterCard, { it.justRestarted }) { restartFilterTimer() }

    fun clearErrors() =
        change(errorsCard, { it.errorCode == 0L }, rejected = R.string.error_still_present) { clearErrors() }

    /** A booster frissítése a háttérben, töltésjelzés nélkül. */
    fun pollBooster() = enqueue(
        boosterCard,
        silent = true,
        onSuccess = { if (!it.running) reloadLevel() },
    ) { readBooster() }

    /** A booster indulása és leállása a fokozatot is megváltoztathatja. */
    private fun reloadLevel() = enqueue(levelCard, urgent = true) { readLevel() }

    /** Beállítás; az [accepted] azt nézi, hogy a készülék tényleg átvette-e. */
    private fun <T> change(
        card: Card<T>,
        accepted: (T) -> Boolean,
        then: () -> Unit = {},
        @StringRes rejected: Int = R.string.error_not_accepted,
        action: HeliosClient.() -> T,
    ) {
        ui = ui.copy(message = null)
        enqueue(
            card,
            urgent = true,
            onSuccess = {
                if (!accepted(it)) ui = ui.copy(message = UiMessage(rejected))
                then()
            },
            action = action,
        )
    }

    /**
     * Sorba teszi a kártya műveletét, ha arra a kártyára még nem vár másik.
     * Az [urgent] a sor elejére kerül: a felhasználó kérése ne várja ki a többi kártyát.
     */
    private fun <T> enqueue(
        card: Card<T>,
        urgent: Boolean = false,
        silent: Boolean = false,
        onSuccess: (T) -> Unit = {},
        action: HeliosClient.() -> T,
    ) {
        if (card.get(ui).loading) return
        if (!silent) ui = card.set(ui, card.get(ui).copy(loading = true))

        val task: suspend () -> Unit = {
            val startedIn = generation
            val address = ui.address
            val result = withContext(Dispatchers.IO) {
                try {
                    Result.success(HeliosClient(address.host, address.port).action())
                } catch (e: HeliosException) {
                    Result.failure(e)
                }
            }
            if (generation == startedIn) {
                // Csendes olvasás alatt új művelet is sorba állhatott: annak a töltésjelzése maradjon.
                val loading = silent && card.get(ui).loading
                result.fold(
                    onSuccess = {
                        ui = card.set(ui, CardState(it, loading))
                        onSuccess(it)
                    },
                    onFailure = {
                        Log.w("Helios", "Sikertelen művelet", it)
                        if (it is HeliosUnreachableException) {
                            // A többi kártya is csak időtúllépésre várna.
                            queue.clear()
                            ui = UiState(
                                address,
                                message = if (hasLocalNetwork()) UiMessage(R.string.error_unreachable, address.host)
                                else UiMessage(R.string.error_no_wifi),
                                sdCardWarningHidden = ui.sdCardWarningHidden,
                            )
                        } else {
                            ui = card.set(ui, CardState(null, loading)).copy(
                                message = UiMessage(
                                    if (it is HeliosBusyException) R.string.error_busy else R.string.error_response
                                )
                            )
                        }
                    },
                )
            }
        }
        if (urgent) queue.addFirst(task) else queue.addLast(task)
        if (worker?.isActive != true) {
            // Nem azonnal indul, hogy az egyszerre sorba tett műveletek sorrendje érvényesüljön.
            worker = viewModelScope.launch(Dispatchers.Main) {
                while (true) (queue.removeFirstOrNull() ?: break)()
            }
        }
    }

    /** Van-e olyan hálózat (wifi, kábel vagy VPN), amelyen az otthoni készülék elérhető lehet. */
    @Suppress("DEPRECATION") // csak egy pillanatnyi állapot kell, nem folyamatos figyelés
    private fun hasLocalNetwork(): Boolean {
        val connectivity = getApplication<Application>().getSystemService(ConnectivityManager::class.java)
        return connectivity.allNetworks.mapNotNull(connectivity::getNetworkCapabilities).any {
            it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                it.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                it.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }
    }

    private companion object {
        const val KEY_ADDRESS = "address"
        const val KEY_SD_CARD_HIDDEN = "sd_card_warning_hidden"
    }
}
