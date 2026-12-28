package util

import jakarta.mail.internet.{InternetAddress, MimeBodyPart, MimeMessage, MimeMultipart}
import jakarta.mail.{Authenticator, Message, PasswordAuthentication, Session, Transport}

import java.util.Properties
import scala.util.Try

/** Sends the e-mails of the site (the blog by e-mail) through an SMTP server: Gmail in production.
  *
  * Set in the production configuration only (nothing is sent without it): mail.smtp.host,
  * mail.smtp.port (587 by default), mail.smtp.user, mail.smtp.password and mail.from ("Olivier
  * Bruchez <address>"). mail.smtp.starttls = false is for a test server on the same machine.
  */
object Mailer {

  /** @param headers
    *   more headers of the message (List-Unsubscribe...)
    */
  case class Mail(
      to: String,
      subject: String,
      text: String,
      html: String,
      headers: Seq[(String, String)] = Seq()
  )

  private case class Settings(
      host: String,
      port: Int,
      user: Option[String],
      password: Option[String],
      from: InternetAddress,
      startTls: Boolean
  )

  private def string(path: String): Option[String] =
    Configuration.string(path).map(_.trim).filter(_.nonEmpty)

  private def settings: Option[Settings] =
    for {
      host <- string("mail.smtp.host")
      from <- string("mail.from").flatMap(from => Try(new InternetAddress(from, true)).toOption)
    } yield Settings(
      host = host,
      port = string("mail.smtp.port").flatMap(_.toIntOption).getOrElse(587),
      user = string("mail.smtp.user"),
      password = string("mail.smtp.password"),
      from = from,
      startTls = !string("mail.smtp.starttls").contains("false")
    )

  def configured: Boolean = settings.nonEmpty

  /** Sends one message, and waits until the server has taken it. */
  def send(mail: Mail): Try[Unit] = Try {
    val settings = this.settings.getOrElse(sys.error("The sending of e-mails is not configured"))

    val properties = new Properties()
    properties.put("mail.smtp.host", settings.host)
    properties.put("mail.smtp.port", settings.port.toString)
    properties.put("mail.smtp.auth", settings.user.nonEmpty.toString)
    properties.put("mail.smtp.starttls.enable", settings.startTls.toString)
    properties.put("mail.smtp.starttls.required", settings.startTls.toString)
    properties.put("mail.smtp.ssl.checkserveridentity", "true")
    properties.put("mail.smtp.connectiontimeout", "20000")
    properties.put("mail.smtp.timeout", "20000")
    properties.put("mail.smtp.writetimeout", "20000")

    val authenticator = settings.user.map { user =>
      new Authenticator {
        override def getPasswordAuthentication: PasswordAuthentication =
          new PasswordAuthentication(user, settings.password.getOrElse(""))
      }
    }

    // The mail library looks for its parts with the class loader of the thread, which is not always
    // the one of the application (while developing)
    val thread = Thread.currentThread
    val loader = thread.getContextClassLoader
    thread.setContextClassLoader(classOf[Session].getClassLoader)

    try {
      val message = new MimeMessage(Session.getInstance(properties, authenticator.orNull))
      val from = settings.from
      Option(from.getPersonal).foreach(from.setPersonal(_, "UTF-8"))

      message.setFrom(from)
      // Strict: an address that would carry anything else (a second recipient, a header) is refused
      message.setRecipient(Message.RecipientType.TO, new InternetAddress(mail.to, true))
      message.setSubject(mail.subject, "UTF-8")
      message.setSentDate(new java.util.Date)
      mail.headers.foreach { case (name, value) => message.setHeader(name, value) }

      // The same text twice: plain, and as a page for the mail programs that show one
      val text = new MimeBodyPart()
      text.setText(mail.text, "UTF-8")
      val html = new MimeBodyPart()
      html.setText(mail.html, "UTF-8", "html")

      val parts = new MimeMultipart("alternative")
      parts.addBodyPart(text)
      parts.addBodyPart(html)
      message.setContent(parts)

      Transport.send(message)
    } finally thread.setContextClassLoader(loader)
  }
}
