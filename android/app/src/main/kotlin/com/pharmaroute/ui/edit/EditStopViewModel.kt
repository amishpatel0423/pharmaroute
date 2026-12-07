package com.pharmaroute.ui.edit

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pharmaroute.AppContainer
import com.pharmaroute.data.Stop
import com.pharmaroute.platform.AddressGeocoder
import com.pharmaroute.route.LatLng
import com.pharmaroute.route.Pin
import com.pharmaroute.route.PinRules
import com.pharmaroute.route.Priority
import com.pharmaroute.ui.common.Format
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EditState(
    val isNew: Boolean = true,
    val address: String = "",
    val confirmed: AddressGeocoder.Candidate? = null,
    val candidates: List<AddressGeocoder.Candidate> = emptyList(),
    val searching: Boolean = false,
    val addressError: String? = null,
    val label: String = "",
    val phone: String = "",
    val notes: String = "",
    val pin: Pin = Pin.NONE,
    val emergency: Boolean = false,
    val signature: Boolean = false,
    val fridge: Boolean = false,
    val cod: String = "",
    val codError: Boolean = false,
    val error: String? = null,
    val saving: Boolean = false,
    val saved: Boolean = false,
    val geocoderAvailable: Boolean = true,
) {
    /** Save is enabled once the address is confirmed on the map (or the phone has no geocoder). */
    val canSave: Boolean get() = address.isNotBlank() && (confirmed != null || !geocoderAvailable)
}

class EditStopViewModel(
    private val container: AppContainer,
    private val stopId: String?,
    /** A confirmed address to start from (long-press on the map). */
    prefill: AddressGeocoder.Candidate? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(
        EditState(geocoderAvailable = container.geocoder.available, address = prefill?.address.orEmpty(), confirmed = prefill),
    )
    val state: StateFlow<EditState> = _state.asStateFlow()
    private var original: Stop? = null

    init {
        if (stopId != null) viewModelScope.launch {
            val stop = container.repo.stop(stopId) ?: return@launch
            original = stop
            _state.value = EditState(
                isNew = false,
                address = stop.address,
                confirmed = if (stop.hasLocation) AddressGeocoder.Candidate(stop.address, LatLng(stop.lat!!, stop.lng!!)) else null,
                label = stop.label.orEmpty(),
                phone = stop.phone.orEmpty(),
                notes = stop.notes.orEmpty(),
                pin = stop.pin,
                emergency = stop.priority == Priority.EMERGENCY,
                signature = stop.requiresSignature,
                fridge = stop.refrigerated,
                geocoderAvailable = container.geocoder.available,
                cod = stop.codAmountCents?.let { "%d.%02d".format(it / 100, it % 100) }.orEmpty(),
            )
        }
    }

    fun setAddress(v: String) = _state.update { it.copy(address = v, confirmed = null, candidates = emptyList(), addressError = null) }
    fun setLabel(v: String) = _state.update { it.copy(label = v.take(40)) }
    fun setPhone(v: String) = _state.update { it.copy(phone = v) }
    fun setNotes(v: String) = _state.update { it.copy(notes = v) }
    fun setPin(p: Pin) = _state.update { it.copy(pin = p, error = null) }
    fun setSignature(v: Boolean) = _state.update { it.copy(signature = v) }
    fun setFridge(v: Boolean) = _state.update { it.copy(fridge = v) }
    fun setCod(v: String) = _state.update { it.copy(cod = v, codError = false) }

    fun setEmergency(v: Boolean) = _state.update {
        if (v && it.pin == Pin.LAST) it.copy(error = PinRules.EMERGENCY_LAST_MESSAGE) else it.copy(emergency = v, error = null)
    }

    fun confirm(c: AddressGeocoder.Candidate) = _state.update { it.copy(confirmed = c, candidates = emptyList(), addressError = null) }

    fun lookup() {
        val query = _state.value.address.trim()
        if (query.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(searching = true, addressError = null) }
            val results = container.geocoder.lookup(query, container.settings.current.pharmacy)
            _state.update {
                when {
                    !container.geocoder.available -> it.copy(searching = false, addressError = "This phone has no geocoder. The stop will be saved without a map location.")
                    results.isEmpty() -> it.copy(searching = false, addressError = "Address not found. Check the spelling, add the city, or check your connection.")
                    results.size == 1 -> it.copy(searching = false, confirmed = results[0])
                    else -> it.copy(searching = false, candidates = results)
                }
            }
        }
    }

    fun save() {
        val s = _state.value
        if (s.address.isBlank()) return _state.update { it.copy(addressError = "Enter an address") }
        val cod = if (s.cod.isBlank()) null else Format.parseMoney(s.cod) ?: return _state.update { it.copy(codError = true) }
        // An address must be confirmed on the map, unless the device has no geocoder at all.
        if (s.confirmed == null && container.geocoder.available) {
            return _state.update { it.copy(addressError = "Check the address on the map first (tap the search icon).") }
        }
        viewModelScope.launch {
            _state.update { it.copy(saving = true, error = null) }
            val base = original ?: Stop(address = s.address.trim())
            val stop = base.copy(
                address = s.confirmed?.address ?: s.address.trim(),
                lat = s.confirmed?.location?.lat,
                lng = s.confirmed?.location?.lng,
                label = s.label.trim().ifBlank { null },
                phone = s.phone.trim().ifBlank { null },
                notes = s.notes.trim().ifBlank { null },
                pin = s.pin,
                priority = if (s.emergency) Priority.EMERGENCY else Priority.NORMAL,
                requiresSignature = s.signature,
                refrigerated = s.fridge,
                codAmountCents = cod,
            )
            val result = container.repo.save(stop)
            _state.update { it.copy(saving = false, error = result.error, saved = result.error == null) }
        }
    }
}
