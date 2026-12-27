package com.muzrc.sempoamy.model

enum class AbacusType(
    val key: String,
    val maxHeaven: Int,
    val maxEarth: Int
) {
    SOROBAN("soroban", maxHeaven = 1, maxEarth = 4),
    SUANPAN("suanpan", maxHeaven = 2, maxEarth = 5);

    companion object {
        fun fromKey(key: String?): AbacusType {
            return entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: SOROBAN
        }
    }
}

data class RodState(
    var activeHeaven: Int = 0,
    var activeEarth: Int = 0
) {
    fun value(): Int = (activeHeaven * 5) + activeEarth
}

class AbacusModel(
    rodCount: Int = 5,
    type: AbacusType = AbacusType.SOROBAN
) {
    var abacusType: AbacusType = type
        private set

    var rodCount: Int = rodCount.coerceIn(4, 5)
        private set

    private var rods: Array<RodState> = Array(this.rodCount) { RodState() }

    fun getRod(index: Int): RodState = rods[index]

    fun getColumnValue(index: Int): Int = rods[index].value()

    fun getTotalValue(): Long {
        var total = 0L
        var multiplier = 1L
        for (i in rodCount - 1 downTo 0) {
            total += rods[i].value() * multiplier
            multiplier *= 10L
        }
        return total
    }

    fun setHeavenActive(col: Int, count: Int): Boolean {
        if (col !in 0 until rodCount) return false
        val clamped = count.coerceIn(0, abacusType.maxHeaven)
        if (rods[col].activeHeaven == clamped) return false
        rods[col].activeHeaven = clamped
        return true
    }

    fun setEarthActive(col: Int, count: Int): Boolean {
        if (col !in 0 until rodCount) return false
        val clamped = count.coerceIn(0, abacusType.maxEarth)
        if (rods[col].activeEarth == clamped) return false
        rods[col].activeEarth = clamped
        return true
    }

    fun toggleHeavenBead(col: Int, beadIndexFromBeam: Int): Boolean {
        if (col !in 0 until rodCount) return false
        if (beadIndexFromBeam !in 0 until abacusType.maxHeaven) return false
        val current = rods[col].activeHeaven
        val next = if (beadIndexFromBeam < current) {
            beadIndexFromBeam
        } else {
            beadIndexFromBeam + 1
        }
        return setHeavenActive(col, next)
    }

    fun toggleEarthBead(col: Int, beadIndexFromBeam: Int): Boolean {
        if (col !in 0 until rodCount) return false
        if (beadIndexFromBeam !in 0 until abacusType.maxEarth) return false
        val current = rods[col].activeEarth
        val next = if (beadIndexFromBeam < current) {
            beadIndexFromBeam
        } else {
            beadIndexFromBeam + 1
        }
        return setEarthActive(col, next)
    }

    fun reset() {
        for (rod in rods) {
            rod.activeHeaven = 0
            rod.activeEarth = 0
        }
    }

    fun setValue(target: Long) {
        reset()
        var remaining = target.coerceAtLeast(0L)
        for (i in rodCount - 1 downTo 0) {
            val digit = (remaining % 10L).toInt()
            remaining /= 10L
            val heaven = (digit / 5).coerceAtMost(abacusType.maxHeaven)
            val earth = (digit - heaven * 5).coerceIn(0, abacusType.maxEarth)
            rods[i].activeHeaven = heaven
            rods[i].activeEarth = earth
        }
    }

    fun switchType(newType: AbacusType) {
        if (abacusType == newType) return
        val currentTotal = getTotalValue()
        abacusType = newType
        setValue(currentTotal)
    }

    fun resizeRods(newRodCount: Int) {
        val clamped = newRodCount.coerceIn(4, 5)
        if (clamped == rodCount) return
        val currentTotal = getTotalValue()
        rodCount = clamped
        rods = Array(rodCount) { RodState() }
        setValue(currentTotal)
    }

    fun getMaxStandardValue(): Long {
        var max = 1L
        repeat(rodCount) { max *= 10L }
        return max - 1L
    }
}
