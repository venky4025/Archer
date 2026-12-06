package com.archer.mileage.report

import com.archer.mileage.data.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Properties
import javax.activation.DataHandler
import javax.mail.Authenticator
import javax.mail.Message
import javax.mail.PasswordAuthentication
import javax.mail.Session
import javax.mail.Transport
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeBodyPart
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeMultipart
import javax.mail.util.ByteArrayDataSource

/** Sends the report through the user's own mail account over SMTP. */
object EmailSender {
    suspend fun send(settings: AppSettings, report: WeeklyReport) = withContext(Dispatchers.IO) {
        val user = settings.smtpUser
        val password = settings.smtpPassword
        val port = settings.smtpPort
        val props = Properties().apply {
            put("mail.smtp.host", settings.smtpHost)
            put("mail.smtp.port", port.toString())
            put("mail.smtp.auth", "true")
            if (port == 465) {
                put("mail.smtp.ssl.enable", "true")
            } else {
                put("mail.smtp.starttls.enable", "true")
                put("mail.smtp.starttls.required", "true")
            }
            put("mail.smtp.connectiontimeout", "20000")
            put("mail.smtp.timeout", "30000")
            put("mail.smtp.writetimeout", "30000")
        }
        val session = Session.getInstance(props, object : Authenticator() {
            override fun getPasswordAuthentication() = PasswordAuthentication(user, password)
        })

        val body = MimeBodyPart().apply { setContent(report.html, "text/html; charset=utf-8") }
        val attachment = MimeBodyPart().apply {
            dataHandler = DataHandler(ByteArrayDataSource(report.csv.toByteArray(Charsets.UTF_8), "text/csv"))
            fileName = report.fileName
        }
        val message = MimeMessage(session).apply {
            setFrom(InternetAddress(user))
            setRecipients(Message.RecipientType.TO, InternetAddress.parse(settings.reportEmail))
            setSubject(report.subject, "utf-8")
            setContent(MimeMultipart().apply {
                addBodyPart(body)
                addBodyPart(attachment)
            })
        }
        Transport.send(message)
    }
}
