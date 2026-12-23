package com.minx.aurax.security

import com.minx.aurax.data.AuraPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.SecureRandom
import java.util.Properties
import javax.mail.Authenticator
import javax.mail.Message
import javax.mail.PasswordAuthentication
import javax.mail.Session
import javax.mail.Transport
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage

data class OtpSendResult(
    val success: Boolean,
    val message: String
)

object GmailOtpSender {

    private val random = SecureRandom()

    fun generateSixDigitOtp(): String {
        val code = 100000 + random.nextInt(900000)
        return code.toString()
    }

    suspend fun sendOtpEmail(
        prefs: AuraPreferences,
        recipientEmail: String = prefs.recoveryGmail
    ): OtpSendResult = withContext(Dispatchers.IO) {
        val toEmail = recipientEmail.trim()
        val fromEmail = prefs.senderGmail.trim()
        val appPassword = prefs.senderAppPassword.replace(" ", "").trim()

        if (toEmail.isEmpty() || !toEmail.contains("@")) {
            return@withContext OtpSendResult(false, "Sahi Recovery Gmail address daalein.")
        }
        if (fromEmail.isEmpty() || !fromEmail.contains("@")) {
            return@withContext OtpSendResult(false, "Settings mein Sender Gmail add karein.")
        }
        if (appPassword.length < 16) {
            return@withContext OtpSendResult(
                false,
                "Valid 16-digit Gmail App Password add karein."
            )
        }

        val otp = generateSixDigitOtp()
        prefs.saveOtp(otp, validMinutes = 10)

        try {
            val props = Properties().apply {
                put("mail.smtp.auth", "true")
                put("mail.smtp.starttls.enable", "true")
                put("mail.smtp.host", "smtp.gmail.com")
                put("mail.smtp.port", "587")
                put("mail.smtp.ssl.trust", "smtp.gmail.com")
                put("mail.smtp.connectiontimeout", "15000")
                put("mail.smtp.timeout", "15000")
            }

            val session = Session.getInstance(props, object : Authenticator() {
                override fun getPasswordAuthentication(): PasswordAuthentication {
                    return PasswordAuthentication(fromEmail, appPassword)
                }
            })

            val emailMessage = MimeMessage(session).apply {
                setFrom(InternetAddress(fromEmail, "AuraX Security"))
                setRecipients(Message.RecipientType.TO, InternetAddress.parse(toEmail))
                subject = "AuraX Security OTP Code: $otp"
                setContent(
                    buildHtmlBody(prefs.ownerName, otp),
                    "text/html; charset=UTF-8"
                )
            }

            Transport.send(emailMessage)
            OtpSendResult(true, "OTP aapke Gmail ($toEmail) par bhej diya gaya hai!")
        } catch (e: Exception) {
            OtpSendResult(
                false,
                "OTP bhejne mein error: ${e.localizedMessage ?: "Internet ya App Password check karein."}"
            )
        }
    }

    private fun buildHtmlBody(ownerName: String, otp: String): String {
        return """
            <div style="font-family: Arial, sans-serif; background:#070B14; color:#FFFFFF; padding:24px; border-radius:12px; border:1px solid #00E5FF;">
                <h2 style="color:#00E5FF; margin-top:0;">AuraX Security Verification</h2>
                <p style="color:#CBD5E1;">Namaste <b>$ownerName</b>,</p>
                <p style="color:#CBD5E1;">Aapke AuraX PIN reset / verification ke liye yeh aapka 6-digit OTP code hai:</p>
                <div style="background:#0F172A; padding:16px; border-radius:8px; text-align:center; margin:20px 0; border:1px solid #7C4DFF;">
                    <span style="font-size:32px; font-weight:bold; letter-spacing:8px; color:#00E5FF;">$otp</span>
                </div>
                <p style="color:#94A3B8; font-size:13px;">Yeh code <b>10 minute</b> ke liye valid hai. Agar yeh request aapne nahi ki hai, to is email ko ignore karein.</p>
            </div>
        """.trimIndent()
    }
}
