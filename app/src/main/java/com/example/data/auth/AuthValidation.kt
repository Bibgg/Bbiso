package com.example.data.auth

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Pure validation rules shared by the sign-in, onboarding and edit-profile screens.
 * Kept free of Android/Firebase types so it can be unit tested on the JVM.
 */
object AuthValidation {
    const val MIN_PASSWORD_LENGTH = 8
    const val MIN_HANDLE_LENGTH = 3
    const val MAX_HANDLE_LENGTH = 30
    const val MAX_NAME_LENGTH = 50
    const val MAX_BIO_LENGTH = 150
    const val MIN_AGE_YEARS = 13

    private val EMAIL_REGEX = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    private val HANDLE_REGEX = Regex("^[a-z0-9_.]{3,30}$")

    enum class PasswordStrength(val label: String, val score: Int) {
        EMPTY("", 0),
        WEAK("Weak", 1),
        FAIR("Fair", 2),
        GOOD("Good", 3),
        STRONG("Strong", 4)
    }

    fun isValidEmail(email: String): Boolean = EMAIL_REGEX.matches(email.trim())

    fun emailError(email: String): String? = when {
        email.isBlank() -> "Enter your email address"
        !isValidEmail(email) -> "This email address doesn't look right"
        else -> null
    }

    fun passwordStrength(password: String): PasswordStrength {
        if (password.isEmpty()) return PasswordStrength.EMPTY
        var score = 0
        if (password.length >= MIN_PASSWORD_LENGTH) score++
        if (password.length >= 12) score++
        if (password.any { it.isLowerCase() } && password.any { it.isUpperCase() }) score++
        if (password.any { it.isDigit() }) score++
        if (password.any { !it.isLetterOrDigit() }) score++
        return when {
            password.length < MIN_PASSWORD_LENGTH || score <= 1 -> PasswordStrength.WEAK
            score == 2 -> PasswordStrength.FAIR
            score == 3 -> PasswordStrength.GOOD
            else -> PasswordStrength.STRONG
        }
    }

    /** Rules for creating a new password. Sign-in only checks that the field is not empty. */
    fun newPasswordError(password: String): String? = when {
        password.isEmpty() -> "Create a password"
        password.length < MIN_PASSWORD_LENGTH -> "Use at least $MIN_PASSWORD_LENGTH characters"
        password.none { it.isLetter() } || password.none { it.isDigit() } -> "Mix letters and numbers"
        else -> null
    }

    fun confirmPasswordError(password: String, confirm: String): String? = when {
        confirm.isEmpty() -> "Re-enter your password"
        password != confirm -> "Passwords don't match"
        else -> null
    }

    fun nameError(name: String): String? {
        val clean = name.trim()
        return when {
            clean.isEmpty() -> "Enter your name"
            clean.length < 2 -> "Name is too short"
            clean.length > MAX_NAME_LENGTH -> "Keep it under $MAX_NAME_LENGTH characters"
            else -> null
        }
    }

    fun normalizeHandle(raw: String): String = raw.trim().removePrefix("@").lowercase(Locale.ROOT)

    fun handleError(raw: String): String? {
        val handle = normalizeHandle(raw)
        return when {
            handle.isEmpty() -> "Choose a username"
            handle.length < MIN_HANDLE_LENGTH -> "Use at least $MIN_HANDLE_LENGTH characters"
            handle.length > MAX_HANDLE_LENGTH -> "Keep it under $MAX_HANDLE_LENGTH characters"
            !HANDLE_REGEX.matches(handle) -> "Only letters, numbers, _ and . are allowed"
            handle.startsWith(".") || handle.endsWith(".") -> "Username can't start or end with a dot"
            handle.contains("..") -> "Username can't have two dots in a row"
            else -> null
        }
    }

    /** Turns a name or email into a valid username candidate. */
    fun handleFromText(text: String): String {
        val base = text.substringBefore("@")
            .lowercase(Locale.ROOT)
            .replace(Regex("[\\s-]+"), "_")
            .filter { it.isLetterOrDigit() && it.code < 128 || it == '_' || it == '.' }
            .replace(Regex("\\.{2,}"), ".")
            .trim('.')
            .take(MAX_HANDLE_LENGTH - 4)
        return if (base.length >= MIN_HANDLE_LENGTH) base else (base + "user").take(MAX_HANDLE_LENGTH)
    }

    /** Alternatives offered when the wanted username is already taken. */
    fun handleSuggestions(base: String, seed: Int = 0): List<String> {
        val clean = handleFromText(base)
        val n = (seed.mod(900)) + 100
        return listOf("${clean}_", "${clean}$n", "${clean}.official", "the.$clean")
            .map { it.take(MAX_HANDLE_LENGTH) }
            .filter { handleError(it) == null }
            .distinct()
    }

    fun bioError(bio: String): String? =
        if (bio.length > MAX_BIO_LENGTH) "Bio can be up to $MAX_BIO_LENGTH characters" else null

    /** Formats a date-picker value (UTC millis) as yyyy-MM-dd. */
    fun formatDob(utcMillis: Long): String {
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(utcMillis)
    }

    /** Age in full years for a yyyy-MM-dd birthday, or null if the text is not a valid date. */
    fun ageInYears(dob: String, today: Calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"))): Int? {
        val parts = dob.split("-")
        if (parts.size != 3) return null
        val year = parts[0].toIntOrNull() ?: return null
        val month = parts[1].toIntOrNull() ?: return null
        val day = parts[2].toIntOrNull() ?: return null
        if (month !in 1..12 || day !in 1..31) return null
        var age = today.get(Calendar.YEAR) - year
        val currentMonth = today.get(Calendar.MONTH) + 1
        val currentDay = today.get(Calendar.DAY_OF_MONTH)
        if (currentMonth < month || (currentMonth == month && currentDay < day)) age--
        return age
    }

    fun dobError(dob: String, today: Calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"))): String? {
        if (dob.isBlank()) return "Add your birthday"
        val age = ageInYears(dob, today) ?: return "Pick a valid date"
        return when {
            age < 0 || age > 120 -> "Pick a valid date"
            age < MIN_AGE_YEARS -> "You must be at least $MIN_AGE_YEARS to use Bbiso"
            else -> null
        }
    }
}
