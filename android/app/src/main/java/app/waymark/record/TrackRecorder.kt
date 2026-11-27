package app.waymark.record

import app.waymark.geo.LatLon
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Live recording state shared between [RecordingService] (which writes it) and the UI (which watches it). */
object TrackRecorder {
    enum class Status { IDLE, RECORDING, PAUSED }

    data class State(
        val status: Status = Status.IDLE,
        val trackId: Long = 0,
        val startedAt: Long = 0,
        /** Time spent recording before the current run, excluding pauses. */
        val activeMs: Long = 0,
        /** Wall-clock time the current run began; 0 when paused. */
        val resumedAt: Long = 0,
        val distanceM: Double = 0.0,
        val ascentM: Double = 0.0,
        val descentM: Double = 0.0,
        val speedMs: Double = 0.0,
        val accuracyM: Float? = null,
        val last: LatLon? = null,
        val line: List<LatLon> = emptyList(),
    ) {
        fun elapsedMs(now: Long) = activeMs + if (status == Status.RECORDING && resumedAt > 0) now - resumedAt else 0L
    }

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    fun update(f: (State) -> State) { _state.value = f(_state.value) }
    fun reset() { _state.value = State() }
}
