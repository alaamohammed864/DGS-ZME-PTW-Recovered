package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.PlantRepository
import com.example.data.local.PtwLocalStore
import com.example.domain.usecase.QuizGeneratorUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SafetyQuizState(
    val checkedItems: Set<String> = emptySet(),
    val quizState: QuizState = QuizState()
)

@HiltViewModel
class SafetyQuizViewModel @Inject constructor(
    private val repo: PlantRepository,
    private val localStore: PtwLocalStore,
    private val quizGenerator: QuizGeneratorUseCase
) : ViewModel() {

    private val _state = MutableStateFlow(SafetyQuizState())
    val state: StateFlow<SafetyQuizState> = _state.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val checked = localStore.loadCheckedItems()
            val quiz = quizGenerator(repo.dataset.zones)
            _state.update { it.copy(checkedItems = checked, quizState = quiz) }
        }
    }

    fun toggleChecklistItem(key: String) {
        val next = _state.value.checkedItems.toMutableSet()
        if (!next.add(key)) next.remove(key)
        _state.update { it.copy(checkedItems = next) }
        viewModelScope.launch(Dispatchers.IO) { localStore.saveCheckedItems(next) }
    }

    fun startNewQuiz() {
        _state.update { it.copy(quizState = quizGenerator(repo.dataset.zones)) }
    }

    fun answerQuiz(zoneId: Int) {
        val cur = _state.value.quizState
        if (cur.finished || cur.selectedOptionZoneId != null) return
        val q = cur.questions.getOrNull(cur.currentIndex) ?: return
        val isCorrect = q.id == zoneId
        _state.update {
            it.copy(
                quizState = cur.copy(
                    selectedOptionZoneId = zoneId,
                    score = if (isCorrect) cur.score + 1 else cur.score
                )
            )
        }
    }

    fun nextQuizQuestion() {
        val cur = _state.value.quizState
        val nextIdx = cur.currentIndex + 1
        if (nextIdx >= cur.questions.size) {
            _state.update { it.copy(quizState = cur.copy(finished = true, selectedOptionZoneId = null)) }
        } else {
            _state.update { it.copy(quizState = cur.copy(currentIndex = nextIdx, selectedOptionZoneId = null)) }
        }
    }
}
