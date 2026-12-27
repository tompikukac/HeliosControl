package com.tompi.helioscontrol

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tompi.helioscontrol.helios.HeliosClient
import com.tompi.helioscontrol.helios.HeliosException
import com.tompi.helioscontrol.helios.HeliosReading
import com.tompi.helioscontrol.helios.HeliosStatus
import com.tompi.helioscontrol.helios.Temperatures
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class UiState(
    val address: Address,
    /** Az utolsó sikeres olvasás; hiba után mindkettő null, hogy régi érték ne látszódjon. */
    val status: HeliosStatus? = null,
    val temperatures: Temperatures? = null,
    val statusLoading: Boolean = false,
    val temperaturesLoading: Boolean = false,
    val message: String? = null,
)

class HeliosViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = application.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** A készülékben egyetlen közös puffer van, ezért egyszerre csak egy művelet beszélhet vele. */
    private val device = Mutex()

    var ui by mutableStateOf(
        UiState(preferences.getString(KEY_ADDRESS, null)?.let(Address::parse) ?: Address.DEFAULT)
    )
        private set

    fun saveAddress(address: Address) {
        preferences.edit { putString(KEY_ADDRESS, address.toString()) }
        // A régi címről még úton lévő válaszok már nem érdekesek.
        viewModelScope.coroutineContext.cancelChildren()
        ui = UiState(address)
        refresh()
    }

    fun refresh() = run(status = true, temperatures = true) { readAll() }

    fun refreshTemperatures() {
        if (ui.status == null) {
            // Hiba után az állapot is hiányzik: ha a készülék újra elérhető, az is töltődjön be.
            refresh()
        } else {
            run(temperatures = true) { HeliosReading(temperatures = readTemperatures()) }
        }
    }

    fun setLevel(level: Int) = change({ it.manual && it.level == level }) { setLevel(level) }

    fun startBooster(level: Int, minutes: Int) =
        change({ it.booster.running && it.booster.level == level && it.booster.minutes == minutes }) {
            startBooster(level, minutes)
        }

    fun stopBooster() = change({ !it.booster.running }) { stopBooster() }

    /** Frissítés a háttérben, töltésjelzés nélkül. */
    fun pollStatus() {
        if (!ui.statusLoading) run { HeliosReading(status = readStatus()) }
    }

    /** Beállítás; az [accepted] azt nézi, hogy a készülék tényleg átvette-e. */
    private fun change(accepted: (HeliosStatus) -> Boolean, action: HeliosClient.() -> HeliosStatus) =
        run(status = true, accepted = accepted) { HeliosReading(status = action()) }

    /** A [status] és a [temperatures] azt jelzi, melyik adat helyén látszódjon töltés az [action] alatt. */
    private fun run(
        status: Boolean = false,
        temperatures: Boolean = false,
        accepted: (HeliosStatus) -> Boolean = { true },
        action: HeliosClient.() -> HeliosReading,
    ) {
        if (status && ui.statusLoading || temperatures && ui.temperaturesLoading) return
        val address = ui.address
        ui = ui.copy(
            statusLoading = ui.statusLoading || status,
            temperaturesLoading = ui.temperaturesLoading || temperatures,
            message = null,
        )
        viewModelScope.launch {
            val result = device.withLock {
                withContext(Dispatchers.IO) {
                    try {
                        Result.success(HeliosClient(address.host, address.port).action())
                    } catch (e: HeliosException) {
                        Result.failure(e)
                    }
                }
            }
            val done = ui.copy(
                statusLoading = ui.statusLoading && !status,
                temperaturesLoading = ui.temperaturesLoading && !temperatures,
            )
            ui = result.fold(
                onSuccess = { reading ->
                    done.copy(
                        status = reading.status ?: done.status,
                        temperatures = reading.temperatures ?: done.temperatures,
                        message = if (reading.status?.let(accepted) == false) {
                            "A készülék nem vette át a beállítást"
                        } else {
                            done.message
                        },
                    )
                },
                onFailure = { done.copy(status = null, temperatures = null, message = it.message) },
            )
        }
    }

    private companion object {
        const val KEY_ADDRESS = "address"
    }
}
