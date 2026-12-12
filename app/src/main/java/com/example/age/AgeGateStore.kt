package com.example.age

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Calendar

private val Context.ageGateDataStore: DataStore<Preferences> by preferencesDataStore(name = "walker_age_gate")

enum class AgeGateStatus {
    LOADING,
    UNVERIFIED,
    RESTRICTED_UNDERAGE,
    VERIFIED_ADULT,
}

sealed interface AgeValidationResult {
    data class Valid(val ageYears: Int, val isAdult: Boolean) : AgeValidationResult
    data class InvalidInput(val message: String) : AgeValidationResult
}

class AgeGateStore(private val context: Context) {

    val statusFlow: Flow<AgeGateStatus> = context.ageGateDataStore.data.map { prefs ->
        when {
            prefs[KEY_VERIFIED_ADULT] == true -> AgeGateStatus.VERIFIED_ADULT
            prefs[KEY_RESTRICTED_UNDERAGE] == true -> AgeGateStatus.RESTRICTED_UNDERAGE
            else -> AgeGateStatus.UNVERIFIED
        }
    }

    suspend fun verifyBirthDate(month: Int, day: Int, year: Int): AgeValidationResult {
        val result = evaluateBirthDate(month = month, day = day, year = year)
        if (result is AgeValidationResult.Valid) {
            context.ageGateDataStore.edit { prefs ->
                prefs[KEY_VERIFIED_ADULT] = result.isAdult
                prefs[KEY_RESTRICTED_UNDERAGE] = !result.isAdult
                prefs[KEY_MINIMUM_AGE] = MINIMUM_AGE_YEARS
            }
        }
        return result
    }

    suspend fun resetVerification() {
        context.ageGateDataStore.edit { prefs ->
            prefs.remove(KEY_VERIFIED_ADULT)
            prefs.remove(KEY_RESTRICTED_UNDERAGE)
        }
    }

    companion object {
        const val MINIMUM_AGE_YEARS = 18

        private val KEY_VERIFIED_ADULT = booleanPreferencesKey("verified_adult_18_plus")
        private val KEY_RESTRICTED_UNDERAGE = booleanPreferencesKey("restricted_underage")
        private val KEY_MINIMUM_AGE = intPreferencesKey("minimum_age_years")

        fun evaluateBirthDate(
            month: Int,
            day: Int,
            year: Int,
            now: Calendar = Calendar.getInstance(),
        ): AgeValidationResult {
            val currentYear = now.get(Calendar.YEAR)
            if (year !in 1900..currentYear) {
                return AgeValidationResult.InvalidInput("Enter a valid 4-digit birth year (1900–$currentYear).")
            }
            if (month !in 1..12) {
                return AgeValidationResult.InvalidInput("Enter a valid birth month (1–12).")
            }

            val probe = Calendar.getInstance().apply {
                isLenient = false
                clear()
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, month - 1)
                set(Calendar.DAY_OF_MONTH, 1)
            }
            val maxDays = probe.getActualMaximum(Calendar.DAY_OF_MONTH)
            if (day !in 1..maxDays) {
                return AgeValidationResult.InvalidInput("Enter a valid day (1–$maxDays) for month $month.")
            }

            val birthDate = Calendar.getInstance().apply {
                clear()
                set(year, month - 1, day)
            }
            if (birthDate.after(now)) {
                return AgeValidationResult.InvalidInput("Birth date cannot be in the future.")
            }

            val todayMonth = now.get(Calendar.MONTH) + 1
            val todayDay = now.get(Calendar.DAY_OF_MONTH)
            var age = currentYear - year
            if (todayMonth < month || (todayMonth == month && todayDay < day)) {
                age--
            }
            return AgeValidationResult.Valid(
                ageYears = age,
                isAdult = age >= MINIMUM_AGE_YEARS,
            )
        }
    }
}
