package com.example.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.safety.PermitSafetyEngine
import com.example.data.PlantRepository
import com.example.data.local.PtwLocalStore
import com.example.domain.usecase.QuizGeneratorUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID
import javax.inject.Inject

data class SafetyQuizState(
    val checkedItems: Set<String> = emptySet(),
    val quizState: QuizState = QuizState(),
    val selectedLevel: String = "ZONES", // ZONES | BASIC | INTERMEDIATE | ADVANCED
    val traineeName: String = "",
    val bankQuestions: List<PermitSafetyEngine.QuizQuestionItem> = emptyList(),
    val currentBankList: List<PermitSafetyEngine.QuizQuestionItem> = emptyList(),
    val bankIndex: Int = 0,
    val bankSelectedOption: Int? = null,
    val bankScore: Int = 0,
    val bankFinished: Boolean = false,
    val attempts: List<PermitSafetyEngine.QuizAttemptRecord> = emptyList(),
    val latestCertificate: PermitSafetyEngine.QuizAttemptRecord? = null
)

@HiltViewModel
class SafetyQuizViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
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
            val bank = loadQuizBank()
            val attempts = localStore.loadQuizAttempts()
            _state.update {
                it.copy(
                    checkedItems = checked,
                    quizState = quiz,
                    bankQuestions = bank,
                    attempts = attempts
                )
            }
        }
    }

    private fun loadQuizBank(): List<PermitSafetyEngine.QuizQuestionItem> = runCatching {
        val raw = context.assets.open("quiz_bank.json").bufferedReader().use { it.readText() }
        val root = JSONObject(raw)
        val arr = root.getJSONArray("questions")
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val optAr = o.getJSONArray("optionsAr")
            val optEn = o.getJSONArray("optionsEn")
            PermitSafetyEngine.QuizQuestionItem(
                id = o.getString("id"),
                level = o.getString("level"),
                questionAr = o.getString("questionAr"),
                questionEn = o.getString("questionEn"),
                optionsAr = List(optAr.length()) { optAr.getString(it) },
                optionsEn = List(optEn.length()) { optEn.getString(it) },
                correctIndex = o.getInt("correctIndex"),
                explanationAr = o.optString("explanationAr"),
                explanationEn = o.optString("explanationEn")
            )
        }
    }.getOrDefault(emptyList())

    fun setTraineeName(name: String) {
        _state.update { it.copy(traineeName = name) }
    }

    fun selectQuizLevel(level: String) {
        if (level == "ZONES") {
            _state.update {
                it.copy(
                    selectedLevel = "ZONES",
                    quizState = quizGenerator(repo.dataset.zones),
                    latestCertificate = null
                )
            }
        } else {
            val filtered = _state.value.bankQuestions.filter { it.level == level }.shuffled()
            _state.update {
                it.copy(
                    selectedLevel = level,
                    currentBankList = filtered,
                    bankIndex = 0,
                    bankSelectedOption = null,
                    bankScore = 0,
                    bankFinished = false,
                    latestCertificate = null
                )
            }
        }
    }

    fun answerBankQuestion(optionIdx: Int) {
        val s = _state.value
        if (s.bankFinished || s.bankSelectedOption != null) return
        val q = s.currentBankList.getOrNull(s.bankIndex) ?: return
        val isCorrect = optionIdx == q.correctIndex
        _state.update {
            it.copy(
                bankSelectedOption = optionIdx,
                bankScore = if (isCorrect) it.bankScore + 1 else it.bankScore
            )
        }
    }

    fun nextBankQuestion() {
        val s = _state.value
        val nextIdx = s.bankIndex + 1
        if (nextIdx >= s.currentBankList.size) {
            val total = s.currentBankList.size
            val (pct, passed) = PermitSafetyEngine.scoreQuizAttempt(s.bankScore, total, 80)
            val now = System.currentTimeMillis()
            val attempt = PermitSafetyEngine.QuizAttemptRecord(
                id = UUID.randomUUID().toString(),
                level = s.selectedLevel,
                traineeName = s.traineeName.trim().ifBlank { "متدرب / Trainee" },
                score = s.bankScore,
                total = total,
                percent = pct,
                passed = passed,
                timestampMs = now,
                certificateId = if (passed) PermitSafetyEngine.nextCertificateId(now, s.selectedLevel) else ""
            )
            _state.update {
                it.copy(
                    bankFinished = true,
                    bankSelectedOption = null,
                    attempts = listOf(attempt) + it.attempts,
                    latestCertificate = if (passed) attempt else null
                )
            }
            viewModelScope.launch(Dispatchers.IO) { localStore.upsertQuizAttempt(attempt) }
        } else {
            _state.update { it.copy(bankIndex = nextIdx, bankSelectedOption = null) }
        }
    }

    fun toggleChecklistItem(key: String) {
        val next = _state.value.checkedItems.toMutableSet()
        if (!next.add(key)) next.remove(key)
        _state.update { it.copy(checkedItems = next) }
        viewModelScope.launch(Dispatchers.IO) { localStore.saveCheckedItems(next) }
    }

    fun startNewQuiz() {
        val cur = _state.value.selectedLevel
        selectQuizLevel(cur)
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
            val total = cur.questions.size
            val (pct, passed) = PermitSafetyEngine.scoreQuizAttempt(cur.score, total, 80)
            val now = System.currentTimeMillis()
            val attempt = PermitSafetyEngine.QuizAttemptRecord(
                id = UUID.randomUUID().toString(),
                level = "ZONES",
                traineeName = _state.value.traineeName.trim().ifBlank { "متدرب / Trainee" },
                score = cur.score,
                total = total,
                percent = pct,
                passed = passed,
                timestampMs = now,
                certificateId = if (passed) PermitSafetyEngine.nextCertificateId(now, "ZONES") else ""
            )
            _state.update {
                it.copy(
                    quizState = cur.copy(finished = true, selectedOptionZoneId = null),
                    attempts = listOf(attempt) + it.attempts,
                    latestCertificate = if (passed) attempt else null
                )
            }
            viewModelScope.launch(Dispatchers.IO) { localStore.upsertQuizAttempt(attempt) }
        } else {
            _state.update { it.copy(quizState = cur.copy(currentIndex = nextIdx, selectedOptionZoneId = null)) }
        }
    }
}
