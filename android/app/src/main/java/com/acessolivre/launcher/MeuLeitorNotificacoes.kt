package com.acessolivre.launcher

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NotificacaoSimples(val app: String, val texto: String)

class MeuLeitorNotificacoes : NotificationListenerService() {

    companion object {
        private val _notificacaoRecebida = MutableStateFlow<NotificacaoSimples?>(null)
        val notificacaoRecebida: StateFlow<NotificacaoSimples?> = _notificacaoRecebida.asStateFlow()

        fun limpar() {
            _notificacaoRecebida.value = null
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        // Ignora notificações do próprio app ou persistentes
        if (sbn.packageName == packageName || sbn.isOngoing) return

        val extras = sbn.notification.extras
        val titulo = extras.getString("android.title") ?: ""
        val corpo = extras.getCharSequence("android.text")?.toString() ?: ""
        
        if (corpo.isEmpty()) return

        val pm = packageManager
        val nomeApp = try {
            pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (e: Exception) {
            sbn.packageName
        }

        // Envia para a MainActivity processar com IA
        _notificacaoRecebida.value = NotificacaoSimples(nomeApp, "$titulo: $corpo")
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        // Opcional: limpar se a notificação for removida do sistema
    }
}
