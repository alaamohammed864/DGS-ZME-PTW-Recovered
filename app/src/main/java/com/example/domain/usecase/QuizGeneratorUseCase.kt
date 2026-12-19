package com.example.domain.usecase

import com.example.data.ZoneInfo
import com.example.viewmodel.QuizState
import javax.inject.Inject

class QuizGeneratorUseCase @Inject constructor() {
    operator fun invoke(zones: List<ZoneInfo>, count: Int = 10): QuizState {
        val picked = zones.shuffled().take(count)
        val options = picked.map { q ->
            (listOf(q) + zones.filter { it.id != q.id }.shuffled().take(3)).shuffled()
        }
        return QuizState(questions = picked, optionsByQuestion = options)
    }
}
