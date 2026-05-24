package com.acessolivre.launcher

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "acesso_livre_prefs")

class DataStoreManager(private val context: Context) {

    companion object {
        val THEME_NAME = stringPreferencesKey("theme_name")
        
        fun contactNameKey(index: Int) = stringPreferencesKey("m_c_n_$index")
        fun contactPhoneKey(index: Int) = stringPreferencesKey("m_c_p_$index")
        
        fun appPkgKey(index: Int) = stringPreferencesKey("h_p_$index")
        fun appNameKey(index: Int) = stringPreferencesKey("h_n_$index")
    }

    // --- THEME ---
    val themeNameFlow: Flow<String?> = context.dataStore.data.map { it[THEME_NAME] }
    suspend fun saveThemeName(name: String) {
        context.dataStore.edit { it[THEME_NAME] = name }
    }

    // --- BULK LOADING ---
    val allManualContactsFlow: Flow<Map<Int, ManualContact?>> = context.dataStore.data.map { prefs ->
        (0 until 6).associateWith { i ->
            val name = prefs[contactNameKey(i)]
            val phone = prefs[contactPhoneKey(i)]
            if (name != null && phone != null) ManualContact(name, phone) else null
        }
    }

    val allHomeAppsFlow: Flow<Map<Int, Pair<String, String>?>> = context.dataStore.data.map { prefs ->
        (0 until 6).associateWith { i ->
            val pkg = prefs[appPkgKey(i)]
            val name = prefs[appNameKey(i)]
            if (pkg != null && name != null) Pair(pkg, name) else null
        }
    }

    suspend fun saveContact(index: Int, name: String, phone: String) {
        context.dataStore.edit {
            it[contactNameKey(index)] = name
            it[contactPhoneKey(index)] = phone
        }
    }

    suspend fun removeContact(index: Int) {
        context.dataStore.edit {
            it.remove(contactNameKey(index))
            it.remove(contactPhoneKey(index))
        }
    }

    suspend fun saveApp(index: Int, pkg: String, name: String) {
        context.dataStore.edit {
            it[appPkgKey(index)] = pkg
            it[appNameKey(index)] = name
        }
    }

    suspend fun removeApp(index: Int) {
        context.dataStore.edit {
            it.remove(appPkgKey(index))
            it.remove(appNameKey(index))
        }
    }

    suspend fun swapContacts(fromIdx: Int, toIdx: Int) {
        context.dataStore.edit { prefs ->
            val fromName = prefs[contactNameKey(fromIdx)]
            val fromPhone = prefs[contactPhoneKey(fromIdx)]
            val toName = prefs[contactNameKey(toIdx)]
            val toPhone = prefs[contactPhoneKey(toIdx)]

            if (toName != null && toPhone != null) {
                prefs[contactNameKey(fromIdx)] = toName
                prefs[contactPhoneKey(fromIdx)] = toPhone
            } else {
                prefs.remove(contactNameKey(fromIdx))
                prefs.remove(contactPhoneKey(fromIdx))
            }

            if (fromName != null && fromPhone != null) {
                prefs[contactNameKey(toIdx)] = fromName
                prefs[contactPhoneKey(toIdx)] = fromPhone
            } else {
                prefs.remove(contactNameKey(toIdx))
                prefs.remove(contactPhoneKey(toIdx))
            }
        }
    }

    suspend fun swapApps(fromIdx: Int, toIdx: Int) {
        context.dataStore.edit { prefs ->
            val fromPkg = prefs[appPkgKey(fromIdx)]
            val fromName = prefs[appNameKey(fromIdx)]
            val toPkg = prefs[appPkgKey(toIdx)]
            val toName = prefs[appNameKey(toIdx)]

            if (toPkg != null && toName != null) {
                prefs[appPkgKey(fromIdx)] = toPkg
                prefs[appNameKey(fromIdx)] = toName
            } else {
                prefs.remove(appPkgKey(fromIdx))
                prefs.remove(appNameKey(fromIdx))
            }

            if (fromPkg != null && fromName != null) {
                prefs[appPkgKey(toIdx)] = fromPkg
                prefs[appNameKey(toIdx)] = fromName
            } else {
                prefs.remove(appPkgKey(toIdx))
                prefs.remove(appNameKey(toIdx))
            }
        }
    }
}
