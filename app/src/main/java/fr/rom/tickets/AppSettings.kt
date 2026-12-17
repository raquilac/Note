package fr.rom.tickets

import android.content.Context

/** Paramètres d'envoi des e-mails. */
data class MailConfig(
    val fromEmail: String,
    val password: String,
    val smtpHost: String,
    val smtpPort: Int,
    val smtpUser: String,
    val toEmail: String,
) {
    val isComplete: Boolean
        get() = fromEmail.contains("@") && password.isNotBlank() &&
            smtpHost.isNotBlank() && smtpPort > 0 && toEmail.contains("@")

    val login: String get() = smtpUser.ifBlank { fromEmail }
}

class AppSettings(context: Context) {
    private val p = context.applicationContext
        .getSharedPreferences("settings", Context.MODE_PRIVATE)

    var mail: MailConfig
        get() = MailConfig(
            fromEmail = p.getString("from", "")!!,
            password = p.getString("password", "")!!,
            smtpHost = p.getString("host", DEFAULT_HOST)!!,
            smtpPort = p.getInt("port", DEFAULT_PORT),
            smtpUser = p.getString("user", "")!!,
            toEmail = p.getString("to", DEFAULT_TO)!!,
        )
        set(c) {
            p.edit()
                .putString("from", c.fromEmail.trim())
                .putString("password", c.password.replace(" ", ""))
                .putString("host", c.smtpHost.trim())
                .putInt("port", c.smtpPort)
                .putString("user", c.smtpUser.trim())
                .putString("to", c.toEmail.trim())
                .apply()
        }

    var autoScan: Boolean
        get() = p.getBoolean("autoScan", true)
        set(v) = p.edit().putBoolean("autoScan", v).apply()

    val isConfigured: Boolean get() = mail.isComplete

    companion object {
        const val DEFAULT_HOST = "mail.infomaniak.com"
        const val DEFAULT_PORT = 587
        const val DEFAULT_TO = "receipts@expenseit.com"
    }
}
