package com.example.myapplication.data

import kotlin.random.Random

object PasswordGenerator {

    private const val LOWERCASE = "abcdefghijklmnopqrstuvwxyz"
    private const val UPPERCASE = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private const val NUMBERS = "0123456789"
    private const val SYMBOLS = "!@#$%^&*()_+-=[]{}|;:,.<>?"

    data class Options(
        val length: Int = 16,
        val includeLowercase: Boolean = true,
        val includeUppercase: Boolean = true,
        val includeNumbers: Boolean = true,
        val includeSymbols: Boolean = true
    )

    fun generate(options: Options = Options()): String {
        val charset = buildString {
            if (options.includeLowercase) append(LOWERCASE)
            if (options.includeUppercase) append(UPPERCASE)
            if (options.includeNumbers) append(NUMBERS)
            if (options.includeSymbols) append(SYMBOLS)
        }

        if (charset.isEmpty()) return ""

        return (1..options.length)
            .map { charset[Random.nextInt(charset.length)] }
            .joinToString("")
    }

    fun calculateStrength(password: String): PasswordStrength {
        var score = 0
        if (password.length >= 8) score++
        if (password.length >= 12) score++
        if (password.any { it.isLowerCase() }) score++
        if (password.any { it.isUpperCase() }) score++
        if (password.any { it.isDigit() }) score++
        if (password.any { !it.isLetterOrDigit() }) score++

        return when (score) {
            0, 1, 2 -> PasswordStrength.WEAK
            3, 4 -> PasswordStrength.MEDIUM
            5, 6 -> PasswordStrength.STRONG
            else -> PasswordStrength.WEAK
        }
    }

    enum class PasswordStrength {
        WEAK, MEDIUM, STRONG
    }
}
