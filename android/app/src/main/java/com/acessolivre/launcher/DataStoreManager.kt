package com.acessolivre.launcher

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "acesso_livre_prefs")

class DataStoreManager(private val context: Context) {

    companion object {
        val THEME_NAME = stringPreferencesKey("theme_name")
        val HAS_INITIALIZED_HOME = booleanPreferencesKey("has_initialized_home")
        
        fun contactNameKey(index: Int) = stringPreferencesKey("m_c_n_$index")
        fun contactPhoneKey(index: Int) = stringPreferencesKey("m_c_p_$index")
        fun contactPhotoKey(index: Int) = stringPreferencesKey("m_c_photo_$index")

        fun emergencyNameKey(index: Int) = stringPreferencesKey("e_c_n_$index")
        fun emergencyPhoneKey(index: Int) = stringPreferencesKey("e_c_p_$index")
        
        fun appPkgKey(index: Int) = stringPreferencesKey("h_p_$index")
        fun appNameKey(index: Int) = stringPreferencesKey("h_n_$index")
    }

    // --- EMERGENCY CONTACTS ---
    val allEmergencyContactsFlow: Flow<List<ManualContact>> = context.dataStore.data
        .map { prefs ->
            (0 until 3).mapNotNull { i ->
                val name = prefs[emergencyNameKey(i)]
                val phone = prefs[emergencyPhoneKey(i)]
                if (name != null && phone != null) ManualContact(name, phone) else null
            }
        }
        .distinctUntilChanged()

    suspend fun saveEmergencyContact(index: Int, name: String, phone: String) {
        context.dataStore.edit {
            it[emergencyNameKey(index)] = name
            it[emergencyPhoneKey(index)] = phone
        }
    }

    suspend fun removeEmergencyContact(index: Int) {
        context.dataStore.edit {
            it.remove(emergencyNameKey(index))
            it.remove(emergencyPhoneKey(index))
        }
    }

    // --- THEME ---
    val themeNameFlow: Flow<String?> = context.dataStore.data
        .map { it[THEME_NAME] }
        .distinctUntilChanged()

    suspend fun saveThemeName(name: String) {
        context.dataStore.edit { it[THEME_NAME] = name }
    }

    // --- BULK LOADING ---
    val allManualContactsFlow: Flow<Map<Int, ManualContact?>> = context.dataStore.data
        .map { prefs ->
            (0 until 6).associateWith { i ->
                val name = prefs[contactNameKey(i)]
                val phone = prefs[contactPhoneKey(i)]
                val photo = prefs[contactPhotoKey(i)]
                if (name != null && phone != null) ManualContact(name, phone, photo) else null
            }
        }
        .distinctUntilChanged()

    val allHomeAppsFlow: Flow<Map<Int, Pair<String, String>?>> = context.dataStore.data
        .map { prefs ->
            (0 until 6).associateWith { i ->
                val pkg = prefs[appPkgKey(i)]
                val name = prefs[appNameKey(i)]
                if (pkg != null && name != null) Pair(pkg, name) else null
            }
        }
        .distinctUntilChanged()

    suspend fun saveContact(index: Int, name: String, phone: String, photoUri: String? = null) {
        context.dataStore.edit {
            it[contactNameKey(index)] = name
            it[contactPhoneKey(index)] = phone
            if (photoUri != null) it[contactPhotoKey(index)] = photoUri
            else it.remove(contactPhotoKey(index))
        }
    }

    suspend fun removeContact(index: Int) {
        context.dataStore.edit {
            it.remove(contactNameKey(index))
            it.remove(contactPhoneKey(index))
            it.remove(contactPhotoKey(index))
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

    suspend fun initializeHomeDefaults(defaults: Map<Int, Pair<String, String>>) {
        context.dataStore.edit { prefs ->
            if (prefs[HAS_INITIALIZED_HOME] != true) {
                defaults.forEach { (idx, info) ->
                    prefs[appPkgKey(idx)] = info.first
                    prefs[appNameKey(idx)] = info.second
                }
                prefs[HAS_INITIALIZED_HOME] = true
            }
        }
    }

    suspend fun addSOS(label: String) {
        context.dataStore.edit { prefs ->
            // Procura o primeiro slot vazio (null)
            var targetIdx = -1
            for (i in 0 until 6) {
                if (prefs[appPkgKey(i)] == null) {
                    targetIdx = i
                    break
                }
            }
            
            // Se nenhum slot estiver vazio, usa o slot 4 (padrão SOS)
            if (targetIdx == -1) targetIdx = 4
            
            prefs[appPkgKey(targetIdx)] = SOS_PKG
            prefs[appNameKey(targetIdx)] = label
        }
    }

    suspend fun swapContacts(fromIdx: Int, toIdx: Int, defaultFrom: ManualContact? = null, defaultTo: ManualContact? = null) {
        context.dataStore.edit { prefs ->
            val fromName = prefs[contactNameKey(fromIdx)] ?: defaultFrom?.name
            val fromPhone = prefs[contactPhoneKey(fromIdx)] ?: defaultFrom?.number
            val fromPhoto = prefs[contactPhotoKey(fromIdx)] ?: defaultFrom?.photoUri
            
            val toName = prefs[contactNameKey(toIdx)] ?: defaultTo?.name
            val toPhone = prefs[contactPhoneKey(toIdx)] ?: defaultTo?.number
            val toPhoto = prefs[contactPhotoKey(toIdx)] ?: defaultTo?.photoUri

            if (toName != null && toPhone != null) {
                prefs[contactNameKey(fromIdx)] = toName
                prefs[contactPhoneKey(fromIdx)] = toPhone
                if (toPhoto != null) prefs[contactPhotoKey(fromIdx)] = toPhoto
                else prefs.remove(contactPhotoKey(fromIdx))
            } else {
                prefs.remove(contactNameKey(fromIdx))
                prefs.remove(contactPhoneKey(fromIdx))
                prefs.remove(contactPhotoKey(fromIdx))
            }

            if (fromName != null && fromPhone != null) {
                prefs[contactNameKey(toIdx)] = fromName
                prefs[contactPhoneKey(toIdx)] = fromPhone
                if (fromPhoto != null) prefs[contactPhotoKey(toIdx)] = fromPhoto
                else prefs.remove(contactPhotoKey(toIdx))
            } else {
                prefs.remove(contactNameKey(toIdx))
                prefs.remove(contactPhoneKey(toIdx))
                prefs.remove(contactPhotoKey(toIdx))
            }
        }
    }

    suspend fun swapApps(fromIdx: Int, toIdx: Int, defaultFrom: Pair<String, String>? = null, defaultTo: Pair<String, String>? = null) {
        context.dataStore.edit { prefs ->
            val fromPkg = prefs[appPkgKey(fromIdx)] ?: defaultFrom?.first
            val fromName = prefs[appNameKey(fromIdx)] ?: defaultFrom?.second
            val toPkg = prefs[appPkgKey(toIdx)] ?: defaultTo?.first
            val toName = prefs[appNameKey(toIdx)] ?: defaultTo?.second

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
