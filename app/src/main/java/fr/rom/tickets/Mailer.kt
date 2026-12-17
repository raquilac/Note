package fr.rom.tickets

import java.io.File
import java.util.Date
import java.util.Properties
import javax.mail.Authenticator
import javax.mail.Message
import javax.mail.PasswordAuthentication
import javax.mail.Session
import javax.mail.Transport
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeBodyPart
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeMultipart

/** Pièce jointe : fichier local + nom affiché dans l'e-mail. */
data class Attachment(val file: File, val name: String, val mimeType: String)

object Mailer {

    /** Envoie un e-mail. Lève une exception en cas d'échec (à appeler hors du thread UI). */
    fun send(
        cfg: MailConfig,
        to: String,
        subject: String,
        body: String,
        attachments: List<Attachment> = emptyList(),
    ) {
        val props = Properties().apply {
            put("mail.smtp.host", cfg.smtpHost)
            put("mail.smtp.port", cfg.smtpPort.toString())
            put("mail.smtp.auth", "true")
            if (cfg.smtpPort == 465) {
                put("mail.smtp.ssl.enable", "true")
            } else {
                put("mail.smtp.starttls.enable", "true")
                put("mail.smtp.starttls.required", "true")
            }
            put("mail.smtp.connectiontimeout", "20000")
            put("mail.smtp.timeout", "60000")
            put("mail.smtp.writetimeout", "60000")
        }
        val session = Session.getInstance(props, object : Authenticator() {
            override fun getPasswordAuthentication() =
                PasswordAuthentication(cfg.login, cfg.password)
        })

        val message = MimeMessage(session).apply {
            setFrom(InternetAddress(cfg.fromEmail))
            setRecipients(Message.RecipientType.TO, InternetAddress.parse(to))
            setSubject(subject, "UTF-8")
            sentDate = Date()

            val multipart = MimeMultipart()
            multipart.addBodyPart(MimeBodyPart().apply { setText(body, "UTF-8") })
            for (a in attachments) {
                multipart.addBodyPart(MimeBodyPart().apply {
                    attachFile(a.file, a.mimeType, "base64")
                    fileName = a.name
                })
            }
            setContent(multipart)
        }
        Transport.send(message)
    }
}
