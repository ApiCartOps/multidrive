package app.multidrive.auth

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Remembers which accounts were added. Only email addresses are stored, never tokens. */
class AccountStore(context: Context) {
    private val prefs = context.getSharedPreferences("accounts", Context.MODE_PRIVATE)
    private val _accounts = MutableStateFlow(load())
    val accounts: StateFlow<List<String>> = _accounts

    fun add(email: String) = save(_accounts.value + email)

    fun remove(email: String) = save(_accounts.value - email)

    private fun load() = prefs.getStringSet(KEY, emptySet()).orEmpty().sorted()

    private fun save(emails: List<String>) {
        val unique = emails.distinct().sorted()
        prefs.edit().putStringSet(KEY, unique.toSet()).apply()
        _accounts.value = unique
    }

    private companion object {
        const val KEY = "emails"
    }
}
