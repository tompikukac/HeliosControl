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
import com.tompi.helioscontrol.helios.HeliosState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class UiState(
    val address: Address,
    /** Az utolsó sikeres olvasás; hiba után null, hogy régi érték ne látszódjon. */
    val helios: HeliosState? = null,
    val busy: Boolean = false,
    val message: String? = null,
)

class HeliosViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = application.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var ui by mutableStateOf(
        UiState(preferences.getString(KEY_ADDRESS, null)?.let(Address::parse) ?: Address.DEFAULT)
    )
        private set

    fun saveAddress(address: Address) {
        preferences.edit { putString(KEY_ADDRESS, address.toString()) }
        ui = UiState(address = address, busy = ui.busy)
        refresh()
    }

    fun refresh() = run({ true }) { readState() }

    fun setLevel(level: Int) = run({ it.manual && it.level == level }) { setLevel(level) }

    fun setManual(manual: Boolean) = run({ it.manual == manual }) { setManual(manual) }

    fun setParty(on: Boolean) = run({ it.party == on }) { setParty(on) }

    /** Egyszerre egy művelet fut. Az [accepted] azt nézi, hogy a készülék átvette-e a beállítást. */
    private fun run(accepted: (HeliosState) -> Boolean, action: HeliosClient.() -> HeliosState) {
        if (ui.busy) return
        val address = ui.address
        ui = ui.copy(busy = true, message = null)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    Result.success(HeliosClient(address.host, address.port).action())
                } catch (e: HeliosException) {
                    Result.failure(e)
                }
            }
            if (ui.address != address) {
                // Közben új címet mentettek: a régi válasza már nem érdekes.
                ui = ui.copy(busy = false)
                refresh()
                return@launch
            }
            val state = result.getOrNull()
            ui = ui.copy(
                helios = state,
                busy = false,
                message = when {
                    state == null -> result.exceptionOrNull()?.message
                    !accepted(state) -> "A készülék nem vette át a beállítást"
                    else -> null
                },
            )
        }
    }

    private companion object {
        const val KEY_ADDRESS = "address"
    }
}
