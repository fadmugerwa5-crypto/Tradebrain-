package com.tradebrain.autonomous

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** Encrypted storage for API keys. */
object Secrets {
    private fun prefs(ctx: Context) = EncryptedSharedPreferences.create(
        ctx,
        "tradebrain_secrets",
        MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun get(ctx: Context, key: String): String =
        try { prefs(ctx).getString(key, "") ?: "" } catch (e: Exception) { "" }

    fun put(ctx: Context, key: String, value: String): Boolean =
        try { prefs(ctx).edit().putString(key, value).apply(); true } catch (e: Exception) { false }
}

/** Plain settings (nothing secret in here). */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("tradebrain_settings", Context.MODE_PRIVATE)

    fun num(key: String, def: Double): Double = sp.getString(key, null)?.toDoubleOrNull() ?: def
    fun put(key: String, value: String) { sp.edit().putString(key, value).apply() }
    fun long(key: String, def: Long): Long = sp.getLong(key, def)
    fun putLong(key: String, value: Long) { sp.edit().putLong(key, value).apply() }
}
