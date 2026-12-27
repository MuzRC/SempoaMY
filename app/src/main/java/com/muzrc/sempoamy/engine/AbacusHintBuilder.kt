package com.muzrc.sempoamy.engine

import com.muzrc.sempoamy.model.AbacusType

object AbacusHintBuilder {

    fun buildHint(
        targetNumber: Long,
        abacusType: AbacusType,
        isEnglish: Boolean
    ): String {
        val safeVal = targetNumber.coerceAtLeast(0L)
        if (safeVal == 0L) {
            return if (isEnglish) {
                "Clear all beads away from the center bar to make 0."
            } else {
                "Tolak semua manik jauh dari palang tengah untuk nilai 0."
            }
        }

        val placeNames = if (isEnglish) {
            arrayOf("Ten Thousands", "Thousands", "Hundreds", "Tens", "Ones")
        } else {
            arrayOf("Puluh Ribu", "Ribu", "Ratus", "Puluh", "Sa")
        }

        val divisors = longArrayOf(10000L, 1000L, 100L, 10L, 1L)
        val steps = mutableListOf<String>()

        for (i in divisors.indices) {
            val digit = ((safeVal / divisors[i]) % 10L).toInt()
            if (digit == 0) continue

            val heaven = (digit / 5).coerceAtMost(abacusType.maxHeaven)
            val earth = (digit - heaven * 5).coerceIn(0, abacusType.maxEarth)
            val place = placeNames[i]

            val detail = if (isEnglish) {
                when {
                    heaven > 0 && earth > 0 ->
                        "$place ($digit): move $heaven top (5) + $earth bottom"
                    heaven > 0 ->
                        "$place ($digit): move $heaven top (5)"
                    else ->
                        "$place ($digit): move $earth bottom"
                }
            } else {
                when {
                    heaven > 0 && earth > 0 ->
                        "$place ($digit): tolak $heaven atas (5) + $earth bawah"
                    heaven > 0 ->
                        "$place ($digit): tolak $heaven atas (5)"
                    else ->
                        "$place ($digit): tolak $earth bawah"
                }
            }
            steps.add(detail)
        }

        val prefix = if (isEnglish) {
            if (abacusType == AbacusType.SUANPAN) "Suanpan tip — " else "Soroban tip — "
        } else {
            if (abacusType == AbacusType.SUANPAN) "Tip Suanpan — " else "Tip Soroban — "
        }

        return prefix + steps.joinToString(" · ")
    }
}
