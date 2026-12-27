package com.muzrc.sempoamy.engine

import com.muzrc.sempoamy.data.SempoaPrefs
import com.muzrc.sempoamy.model.AbacusQuestion
import com.muzrc.sempoamy.model.AbacusType
import com.muzrc.sempoamy.model.DifficultyLevel
import com.muzrc.sempoamy.model.QuestionSource
import java.util.UUID
import kotlin.random.Random

class OfflineQuestionGenerator {

    private val namesBm = arrayOf("Ali", "Aisyah", "Adam", "Hana", "Rayyan", "Sara", "Danish", "Mia")
    private val namesEn = arrayOf("Ali", "Maya", "Adam", "Hana", "Noah", "Sara", "Leo", "Mia")

    private val itemsBm = arrayOf(
        "biji guli", "biji epal", "keping stiker", "batang pensel",
        "ekor ikan", "buah buku", "keping biskut", "biji oren"
    )
    private val itemsEn = arrayOf(
        "marbles", "apples", "stickers", "pencils",
        "toy fish", "storybooks", "cookies", "oranges"
    )

    fun generate(
        level: DifficultyLevel,
        abacusType: AbacusType,
        language: String,
        rodCount: Int
    ): AbacusQuestion {
        val isEn = language == SempoaPrefs.LANG_EN
        val maxRodVal = if (rodCount >= 5) 9999L else 999L

        return when (level) {
            DifficultyLevel.LEVEL_1 -> generateLevel1(abacusType, isEn, language)
            DifficultyLevel.LEVEL_2 -> generateLevel2(abacusType, isEn, language)
            DifficultyLevel.LEVEL_3 -> generateLevel3(abacusType, isEn, language, maxRodVal)
        }
    }

    private fun generateLevel1(
        abacusType: AbacusType,
        isEn: Boolean,
        language: String
    ): AbacusQuestion {
        val pattern = Random.nextInt(3)
        val prompt: String
        val expr: String
        val target: Long

        when (pattern) {
            0 -> {
                target = Random.nextInt(1, 30).toLong()
                expr = target.toString()
                prompt = if (isEn) {
                    "Build the number $target on the abacus!"
                } else {
                    "Susun nombor $target pada sempoa!"
                }
            }
            1 -> {
                val a = Random.nextInt(1, 13)
                val b = Random.nextInt(1, (20 - a).coerceAtLeast(2))
                target = (a + b).toLong()
                expr = "$a + $b"
                if (Random.nextBoolean()) {
                    val name = pickName(isEn)
                    val item = pickItem(isEn)
                    prompt = if (isEn) {
                        "$name has $a $item and gets $b more. How many in total?"
                    } else {
                        "$name ada $a $item, kemudian dapat $b lagi. Berapa jumlahnya?"
                    }
                } else {
                    prompt = if (isEn) {
                        "Calculate $a + $b and set the answer on the abacus."
                    } else {
                        "Kira $a + $b dan susun jawapannya pada sempoa."
                    }
                }
            }
            else -> {
                val a = Random.nextInt(5, 20)
                val b = Random.nextInt(1, a)
                target = (a - b).toLong()
                expr = "$a - $b"
                if (Random.nextBoolean()) {
                    val name = pickName(isEn)
                    val item = pickItem(isEn)
                    prompt = if (isEn) {
                        "$name has $a $item and shares $b with a friend. How many are left?"
                    } else {
                        "$name ada $a $item dan beri $b kepada kawan. Berapa yang tinggal?"
                    }
                } else {
                    prompt = if (isEn) {
                        "Solve $a - $b on the abacus."
                    } else {
                        "Selesaikan $a - $b pada sempoa."
                    }
                }
            }
        }

        return AbacusQuestion(
            id = "off_${UUID.randomUUID().toString().take(8)}",
            prompt = prompt,
            expression = expr,
            targetNumber = target,
            hint = AbacusHintBuilder.buildHint(target, abacusType, isEn),
            level = DifficultyLevel.LEVEL_1.level,
            language = language,
            source = QuestionSource.OFFLINE_LOCAL
        )
    }

    private fun generateLevel2(
        abacusType: AbacusType,
        isEn: Boolean,
        language: String
    ): AbacusQuestion {
        val isAddition = Random.nextBoolean()
        val prompt: String
        val expr: String
        val target: Long
        val name = pickName(isEn)
        val item = pickItem(isEn)

        if (isAddition) {
            val a = Random.nextInt(10, 65)
            val b = Random.nextInt(5, (99 - a).coerceAtLeast(6))
            target = (a + b).toLong()
            expr = "$a + $b"
            prompt = if (Random.nextInt(3) != 0) {
                if (isEn) {
                    "$name collected $a $item yesterday and $b more today. Find the total!"
                } else {
                    "$name kumpul $a $item semalam dan $b lagi hari ini. Berapa jumlah semuanya?"
                }
            } else {
                if (isEn) {
                    "What is $a + $b? Show the answer on the abacus."
                } else {
                    "Berapakah $a + $b? Tunjukkan jawapannya pada sempoa."
                }
            }
        } else {
            val a = Random.nextInt(25, 99)
            val b = Random.nextInt(6, a - 4)
            target = (a - b).toLong()
            expr = "$a - $b"
            prompt = if (Random.nextInt(3) != 0) {
                if (isEn) {
                    "There were $a $item in a box. $name took $b. How many remain?"
                } else {
                    "Ada $a $item dalam kotak. $name ambil $b. Berapa baki yang tinggal?"
                }
            } else {
                if (isEn) {
                    "Calculate $a - $b on the abacus."
                } else {
                    "Kira $a - $b pada sempoa."
                }
            }
        }

        return AbacusQuestion(
            id = "off_${UUID.randomUUID().toString().take(8)}",
            prompt = prompt,
            expression = expr,
            targetNumber = target,
            hint = AbacusHintBuilder.buildHint(target, abacusType, isEn),
            level = DifficultyLevel.LEVEL_2.level,
            language = language,
            source = QuestionSource.OFFLINE_LOCAL
        )
    }

    private fun generateLevel3(
        abacusType: AbacusType,
        isEn: Boolean,
        language: String,
        maxRodVal: Long
    ): AbacusQuestion {
        val cap = maxRodVal.coerceAtMost(999L).toInt()
        val pattern = Random.nextInt(3)
        val prompt: String
        val expr: String
        val target: Long
        val name = pickName(isEn)
        val item = pickItem(isEn)

        when (pattern) {
            0 -> {
                val a = Random.nextInt(100, (cap - 120).coerceAtLeast(150))
                val b = Random.nextInt(25, (cap - a).coerceAtLeast(26))
                target = (a + b).toLong()
                expr = "$a + $b"
                prompt = if (isEn) {
                    "A school box has $a $item and adds $b more. Set the total!"
                } else {
                    "Sebuah kotak sekolah ada $a $item dan ditambah $b lagi. Susun jumlahnya!"
                }
            }
            1 -> {
                val a = Random.nextInt(180, cap)
                val b = Random.nextInt(35, a - 20)
                target = (a - b).toLong()
                expr = "$a - $b"
                prompt = if (isEn) {
                    "$name had $a $item and gave away $b. How many are left?"
                } else {
                    "$name ada $a $item dan berikan $b kepada kawan. Berapa baki tinggal?"
                }
            }
            else -> {
                val a = Random.nextInt(45, 280)
                val b = Random.nextInt(25, 220)
                val sum = a + b
                val c = Random.nextInt(15, (sum - 20).coerceAtLeast(16))
                target = (sum - c).toLong()
                expr = "$a + $b - $c"
                prompt = if (isEn) {
                    "Challenge! $name starts with $a $item, gets $b more, then uses $c. What is left?"
                } else {
                    "Cabaran! $name mula dengan $a $item, dapat $b lagi, lalu guna $c. Berapa tinggal?"
                }
            }
        }

        return AbacusQuestion(
            id = "off_${UUID.randomUUID().toString().take(8)}",
            prompt = prompt,
            expression = expr,
            targetNumber = target,
            hint = AbacusHintBuilder.buildHint(target, abacusType, isEn),
            level = DifficultyLevel.LEVEL_3.level,
            language = language,
            source = QuestionSource.OFFLINE_LOCAL
        )
    }

    private fun pickName(isEn: Boolean): String {
        val list = if (isEn) namesEn else namesBm
        return list[Random.nextInt(list.size)]
    }

    private fun pickItem(isEn: Boolean): String {
        val list = if (isEn) itemsEn else itemsBm
        return list[Random.nextInt(list.size)]
    }
}
