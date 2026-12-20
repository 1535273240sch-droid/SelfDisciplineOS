package com.mistpulse

import com.mistpulse.data.local.entity.DailyRecordEntity
import com.mistpulse.data.local.entity.DailyTaskEntity
import com.mistpulse.data.local.entity.MonthlyGoalEntity
import com.mistpulse.domain.DaySnapshot
import com.mistpulse.domain.goalAccents
import java.time.LocalDate

internal fun sampleDay(date: LocalDate, done: Int) = DaySnapshot(
    date,
    goals = listOf(
        MonthlyGoalEntity(1, "2026-12", "阅读与笔记", 20, 14, goalAccents[0], 0),
        MonthlyGoalEntity(2, "2026-12", "坚持运动", 12, 6, goalAccents[1], 1),
        MonthlyGoalEntity(3, "2026-12", "英语听力", 25, 18, goalAccents[2], 2),
    ),
    tasks = listOf("阅读 30 分钟", "沿河慢跑 3 公里", "精听一段英文播客").mapIndexed { i, title ->
        DailyTaskEntity(i + 1L, date.toString(), i, title, i + 1L, isCompleted = i < done)
    },
    records = (1..6).map { i ->
        val full = i != 2 && i != 5
        DailyRecordEntity(date.minusDays(i.toLong()).toString(), if (full) 3 else 1, full)
    },
)
