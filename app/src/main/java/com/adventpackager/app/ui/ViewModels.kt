package com.adventpackager.app.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.adventpackager.app.data.AdventRepository
import com.adventpackager.app.data.StagedImport
import com.adventpackager.app.domain.*
import java.io.File
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

fun AppError.message(): String = when (this) {
    is AppError.ArchiveCorrupt -> "This file looks damaged: $detail"
    is AppError.ZipSecurityViolation -> "This file was blocked for safety: $detail"
    is AppError.UnsupportedSchemaVersion -> "This calendar needs a newer version of the app."
    AppError.StorageFull -> "Not enough storage space."
}

// ---------- Library ----------
data class LibraryUiState(val calendars: List<AdventCalendar> = emptyList(), val pending: StagedImport? = null, val error: String? = null)
sealed interface LibraryEvent {
    data class Import(val uri: Uri) : LibraryEvent
    data object ConfirmImport : LibraryEvent
    data object CancelImport : LibraryEvent
    data class Delete(val id: String) : LibraryEvent
    data object DismissError : LibraryEvent
}

class LibraryViewModel(private val repo: AdventRepository) : ViewModel() {
    private val extra = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = combine(repo.calendars(), extra) { c, e ->
        e.copy(calendars = c.filter { it.mode == CalendarMode.RECEIVED })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LibraryUiState())

    fun onEvent(e: LibraryEvent) {
        viewModelScope.launch {
            when (e) {
                is LibraryEvent.Import -> when (val r = repo.stageImport(e.uri)) {
                    is DomainResult.Ok -> extra.update { it.copy(pending = r.value, error = null) }
                    is DomainResult.Err -> extra.update { it.copy(error = r.error.message()) }
                }
                LibraryEvent.ConfirmImport -> extra.value.pending?.let { repo.commitImport(it); extra.update { s -> s.copy(pending = null) } }
                LibraryEvent.CancelImport -> extra.value.pending?.let { repo.discard(it); extra.update { s -> s.copy(pending = null) } }
                is LibraryEvent.Delete -> repo.deleteCalendar(e.id)
                LibraryEvent.DismissError -> extra.update { it.copy(error = null) }
            }
        }
    }
}

// ---------- Calendar grid ----------
data class Slot(val day: Int, val status: TileSlotStatus, val hint: String?)
data class GridUiState(val calendar: AdventCalendar? = null, val slots: List<Slot> = emptyList(), val previewDate: LocalDate? = null)

class CalendarGridViewModel(repo: AdventRepository, id: String, private val clock: ClockProvider) : ViewModel() {
    private val preview = MutableStateFlow<LocalDate?>(null)
    val state: StateFlow<GridUiState> = combine(repo.calendar(id), repo.tiles(id), repo.states(id), preview) { c, t, s, p ->
        if (c == null) GridUiState() else {
            val today = p ?: clock.today()
            val slots = (1..c.daysCount).map { d ->
                val tile = t.firstOrNull { it.day == d }
                Slot(d, UnlockEvaluator.status(c.year, d, tile, s.firstOrNull { it.day == d }, today), tile?.teaserHint)
            }
            GridUiState(c, slots, p)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), GridUiState())

    fun setPreviewDate(d: LocalDate?) { preview.value = d }
}

// ---------- Tile viewer ----------
data class ViewerUiState(
    val calendar: AdventCalendar? = null, val tile: CalendarTile? = null, val userState: TileUserState? = null,
    val wrongAnswer: Boolean = false, val mediaRoot: File? = null,
)

class TileViewerViewModel(private val repo: AdventRepository, private val id: String, private val day: Int) : ViewModel() {
    private val wrong = MutableStateFlow(false)
    val state: StateFlow<ViewerUiState> = combine(repo.calendar(id), repo.tiles(id), repo.states(id), wrong) { c, t, s, w ->
        ViewerUiState(c, t.firstOrNull { it.day == day }, s.firstOrNull { it.day == day }, w, repo.mediaRoot(id))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ViewerUiState())

    fun open() { viewModelScope.launch { repo.openTile(id, day) } }
    fun submit(answer: String) { viewModelScope.launch { wrong.value = !repo.submitRiddle(id, day, answer) } }
    fun redeem() { viewModelScope.launch { repo.redeem(id, day) } }
}

// ---------- Creator studio ----------
data class StudioUiState(val drafts: List<AdventCalendar> = emptyList())

class CreatorStudioViewModel(private val repo: AdventRepository, private val creatorId: suspend () -> String) : ViewModel() {
    val state = repo.calendars().map { l -> StudioUiState(l.filter { it.mode == CalendarMode.DRAFT }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StudioUiState())
    private val _exports = MutableSharedFlow<File>(extraBufferCapacity = 1)
    val exports: SharedFlow<File> = _exports

    fun create(title: String, author: String, year: Int, days: Int) {
        viewModelScope.launch { repo.createDraft(title.ifBlank { "My Advent" }, author, year, days, creatorId()) }
    }
    fun export(id: String, type: PackageType) { viewModelScope.launch { _exports.emit(repo.export(id, type)) } }
    fun delete(id: String) { viewModelScope.launch { repo.deleteCalendar(id) } }
    fun tiles(id: String) = repo.tiles(id)
    fun calendar(id: String) = repo.calendar(id)
}

// ---------- Tile editor ----------
data class EditorUiState(
    val kind: String = "text_letter", val title: String = "", val body: String = "", val terms: String = "",
    val prompt: String = "", val answer: String = "", val photoPath: String? = null, val hint: String = "", val saved: Boolean = false,
)

class TileEditorViewModel(private val repo: AdventRepository, private val id: String, private val day: Int) : ViewModel() {
    private val _state = MutableStateFlow(EditorUiState())
    val state: StateFlow<EditorUiState> = _state

    init {
        viewModelScope.launch {
            val t = repo.tiles(id).first().firstOrNull { it.day == day } ?: return@launch
            _state.value = when (val p = t.payload) {
                is TilePayload.TextLetter -> EditorUiState("text_letter", p.title, p.body, hint = t.teaserHint.orEmpty())
                is TilePayload.PhotoNote -> EditorUiState("photo_note", p.title, p.body, photoPath = p.mediaPath, hint = t.teaserHint.orEmpty())
                is TilePayload.Voucher -> EditorUiState("voucher", p.title, p.body, p.terms, hint = t.teaserHint.orEmpty())
                is TilePayload.RiddleGate -> EditorUiState("riddle_gate", p.title, p.revealBody, prompt = p.prompt, hint = t.teaserHint.orEmpty())
                is TilePayload.UnsupportedTile -> EditorUiState()
            }
        }
    }

    fun update(f: (EditorUiState) -> EditorUiState) { _state.update(f) }
    fun pickPhoto(uri: Uri) { viewModelScope.launch { repo.importPhoto(id, day, uri)?.let { p -> _state.update { it.copy(photoPath = p) } } } }

    fun save() {
        val s = _state.value
        val payload: TilePayload = when (s.kind) {
            "photo_note" -> TilePayload.PhotoNote(s.title, s.body, s.photoPath)
            "voucher" -> TilePayload.Voucher(s.title, s.body, s.terms)
            "riddle_gate" -> {
                val salt = UUID.randomUUID().toString()
                TilePayload.RiddleGate(s.title, s.prompt, salt, AnswerHasher.hash(salt, s.answer), s.body)
            }
            else -> TilePayload.TextLetter(s.title, s.body)
        }
        viewModelScope.launch { repo.saveTile(id, day, payload, s.hint.ifBlank { null }); _state.update { it.copy(saved = true) } }
    }
}
