package models.subscriptions

import controllers.routes
import models.blog.Post
import models.{HtmlContent, Language, Ui}
import org.apache.commons.text.StringEscapeUtils.escapeHtml4
import play.api.Logging
import play.api.libs.json.{Json, OFormat}
import util.Date._
import util.Mailer.Mail
import util.{Configuration, Mailer}

import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path, Paths, StandardCopyOption}
import java.security.SecureRandom
import java.time.temporal.ChronoUnit
import java.time.{Instant, LocalDate}
import scala.collection.mutable
import scala.util.{Failure, Success}

/** Someone who asked for the new posts by e-mail.
  *
  * @param language
  *   the language of the page the address was given on: the one of the messages sent to it
  * @param token
  *   what the links of the messages carry, to confirm the subscription and to end it
  * @param confirmed
  *   when the link of the first message was followed; nothing else is sent before that
  */
case class Subscriber(
    email: String,
    language: String,
    token: String,
    created: Instant,
    confirmed: Option[Instant]
)

/** A new post that has not been sent to everyone yet.
  *
  * @param seen
  *   when the site first saw the post; it is sent some time later (see Subscriptions.delay)
  */
case class PendingPost(path: String, seen: Instant, sentTo: Seq[String], attempts: Int)

/** Everything that is kept from one run of the site to the next.
  *
  * @param requests
  *   when the latest messages asking for a confirmation were sent
  * @param knownPosts
  *   the posts that are not to be sent (any more): those that were there when the blog by e-mail
  *   started, and those that have been sent
  * @param started
  *   true once the posts that were there at the start have been taken as known
  */
case class State(
    subscribers: Seq[Subscriber],
    requests: Seq[Instant],
    knownPosts: Seq[String],
    pendingPosts: Seq[PendingPost],
    started: Boolean
)

/** The blog by e-mail: who subscribed, and the sending of each new post.
  *
  * It exists only where it is configured: a directory to keep the subscribers in
  * (subscriptions.directory) and the sending of e-mails (see util.Mailer). The addresses are kept
  * in that directory, on the server, and nowhere else.
  */
object Subscriptions extends Logging {
  given OFormat[Subscriber] = Json.format[Subscriber]
  given OFormat[PendingPost] = Json.format[PendingPost]
  given OFormat[State] = Json.format[State]

  private def directory: Option[Path] =
    Configuration.string("subscriptions.directory").map(_.trim).filter(_.nonEmpty).map(Paths.get(_))

  def enabled: Boolean = directory.nonEmpty && Mailer.configured

  /** How long after the site first saw a post it is sent: time to fix a typo. */
  private def delayMinutes: Long =
    Configuration.string("subscriptions.delay").flatMap(_.trim.toLongOption).getOrElse(60L)

  // A post dated longer ago than this is not news (an old text added late): it is never sent
  private val MaxPostAgeDays = 7
  // A message that could not be sent is tried again at the next rounds, this many times in all
  private val MaxAttempts = 5
  // An address that was never confirmed is forgotten after this long
  private val UnconfirmedDays = 7
  // Limits on the messages that ask for a confirmation, so that the form cannot be used to flood
  // someone: for one address, for the whole site, for one visitor
  private val HoursBetweenRequests = 24
  private val MaxRequestsPerDay = 20
  private val MaxRequestsPerVisitorPerHour = 5

  private val Email =
    """[^\s@<>(),;:"\[\]\\]+@[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?(?:\.[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?)+""".r

  def validEmail(email: String): Boolean = email.length <= 254 && Email.matches(email)

  // ---------- What is kept ----------

  private val random = new SecureRandom()
  private val visitors = mutable.Map[String, Seq[Instant]]()

  private def file: Path =
    directory.getOrElse(sys.error("The blog by e-mail is not configured")).resolve("state.json")

  /** None before the first run. A file that cannot be read is an error, never an empty state: the
    * subscribers must not be lost, nor every post sent again.
    */
  private def load(): Option[State] =
    if (Files.exists(file)) Some(Json.parse(Files.readAllBytes(file)).as[State]) else None

  private def save(state: State): Unit = {
    Files.createDirectories(file.getParent)
    val temporary = file.resolveSibling(file.getFileName.toString + ".tmp")
    Files.write(temporary, Json.prettyPrint(Json.toJson(state)).getBytes(UTF_8))
    Files.move(
      temporary,
      file,
      StandardCopyOption.REPLACE_EXISTING,
      StandardCopyOption.ATOMIC_MOVE
    )
  }

  private val Empty = State(Seq(), Seq(), Seq(), Seq(), started = false)

  /** Changes what is kept, one change at a time. */
  private def update[A](change: State => (State, A)): A = synchronized {
    val state = load().getOrElse(Empty)
    val (changed, result) = change(state)
    if (changed != state) save(changed)
    result
  }

  private def newToken(): String = {
    val bytes = new Array[Byte](32)
    random.nextBytes(bytes)
    bytes.map("%02x".format(_)).mkString
  }

  // ---------- Subscribing ----------

  /** Someone gave an address in the form. A message is sent to it, with a link to confirm. Nothing
    * tells the visitor whether the address was already known, or whether a limit was reached.
    *
    * @param visitor
    *   the address (IP) the request came from
    */
  def request(email: String, language: Language, visitor: String): Unit = {
    val now = Instant.now
    val address = email.trim.toLowerCase

    val allowedVisitor = synchronized {
      val recent =
        visitors.getOrElse(visitor, Seq()).filter(_.isAfter(now.minus(1, ChronoUnit.HOURS)))
      visitors.filterInPlace((_, times) => times.exists(_.isAfter(now.minus(1, ChronoUnit.HOURS))))
      visitors(visitor) = recent :+ now
      recent.size < MaxRequestsPerVisitorPerHour
    }

    val toConfirm =
      if (!allowedVisitor || !validEmail(address)) None
      else
        update { state =>
          val lastDay = state.requests.filter(_.isAfter(now.minus(1, ChronoUnit.DAYS)))
          // Addresses that were never confirmed are forgotten
          val kept = state.subscribers.filter { subscriber =>
            subscriber.confirmed.nonEmpty ||
            subscriber.created.isAfter(now.minus(UnconfirmedDays.toLong, ChronoUnit.DAYS))
          }
          val cleaned = state.copy(subscribers = kept, requests = lastDay)

          kept.find(_.email == address) match {
            case Some(subscriber) if subscriber.confirmed.nonEmpty =>
              cleaned -> None
            case Some(subscriber)
                if subscriber.created.isAfter(
                  now.minus(HoursBetweenRequests.toLong, ChronoUnit.HOURS)
                ) =>
              cleaned -> None
            case _ if lastDay.size >= MaxRequestsPerDay =>
              logger.warn("Blog by e-mail: too many requests today, one was left unanswered")
              cleaned -> None
            case _ =>
              val subscriber = Subscriber(address, language.code, newToken(), now, None)
              cleaned.copy(
                subscribers = kept.filterNot(_.email == address) :+ subscriber,
                requests = lastDay :+ now
              ) -> Some(subscriber)
          }
        }

    toConfirm.foreach { subscriber =>
      Mailer.send(confirmationMail(subscriber)) match {
        case Success(_)         => logger.info("Blog by e-mail: a confirmation was asked for")
        case Failure(throwable) =>
          logger.error("Blog by e-mail: could not send a request for confirmation", throwable)
      }
    }
  }

  /** The link of the first message was followed. */
  def confirm(token: String): Boolean =
    update { state =>
      state.subscribers.find(_.token == token) match {
        case Some(subscriber) =>
          val confirmed =
            subscriber.copy(confirmed = subscriber.confirmed.orElse(Some(Instant.now)))
          state.copy(subscribers =
            state.subscribers.map(s => if (s == subscriber) confirmed else s)
          ) ->
            true
        case None => state -> false
      }
    }

  def subscriber(token: String): Option[Subscriber] =
    synchronized(load()).flatMap(_.subscribers.find(_.token == token))

  def unsubscribe(token: String): Boolean =
    update { state =>
      val kept = state.subscribers.filterNot(_.token == token)
      state.copy(subscribers = kept) -> (kept.size < state.subscribers.size)
    }

  // ---------- New posts ----------

  /** Takes note of the posts that are new, and gives those that are due: seen long enough ago, and
    * still there. The first time, every post is taken as known: nothing is sent.
    */
  def due(posts: Seq[Post]): Seq[Post] =
    if (posts.isEmpty) Seq()
    else
      update { state =>
        val now = Instant.now
        val paths = posts.map(_.path)

        if (!state.started) {
          logger.info(s"Blog by e-mail: first run, ${paths.size} posts taken as known")
          state.copy(knownPosts = paths, started = true) -> Seq()
        } else {
          val oldest = LocalDate.now.minusDays(MaxPostAgeDays.toLong).toString
          val unknown = posts.filterNot { post =>
            state.knownPosts.contains(post.path) || state.pendingPosts.exists(_.path == post.path)
          }
          val (recent, old) = unknown.partition { post =>
            post.date.isoString.length == 10 && post.date.isoString >= oldest
          }

          recent.foreach(post => logger.info(s"Blog by e-mail: new post ${post.path}"))

          val pending =
            state.pendingPosts ++ recent.map(post => PendingPost(post.path, now, Seq(), 0))
          val changed =
            state.copy(knownPosts = state.knownPosts ++ old.map(_.path), pendingPosts = pending)

          changed -> posts.filter { post =>
            pending.exists { waiting =>
              waiting.path == post.path &&
              !waiting.seen.isAfter(now.minus(delayMinutes, ChronoUnit.MINUTES))
            }
          }
        }
      }

  /** Sends a post that is due to the subscribers who have not got it yet. A message that fails is
    * tried again at the next round.
    *
    * @param excerpt
    *   the beginning of the post, as plain text
    */
  def send(post: Post, excerpt: String): Unit = {
    val (recipients, attempts) = update { state =>
      state.pendingPosts.find(_.path == post.path) match {
        case Some(pending) =>
          val recipients =
            state.subscribers.filter(s => s.confirmed.nonEmpty && !pending.sentTo.contains(s.email))
          val counted = pending.copy(attempts = pending.attempts + 1)
          state.copy(pendingPosts =
            state.pendingPosts.map(p => if (p == pending) counted else p)
          ) ->
            (recipients, counted.attempts)
        case None => state -> (Seq(), 0)
      }
    }

    val failures = recipients.count { subscriber =>
      Mailer.send(postMail(post, excerpt, subscriber)) match {
        case Success(_) =>
          update { state =>
            state.copy(pendingPosts = state.pendingPosts.map { pending =>
              if (pending.path == post.path)
                pending.copy(sentTo = pending.sentTo :+ subscriber.email)
              else pending
            }) -> ()
          }
          false
        case Failure(throwable) =>
          logger.error(s"Blog by e-mail: could not send ${post.path} to a subscriber", throwable)
          true
      }
    }

    if (failures == 0 || attempts >= MaxAttempts) {
      if (failures > 0) logger.error(s"Blog by e-mail: gave up on ${post.path}, $failures not sent")
      else logger.info(s"Blog by e-mail: ${post.path} sent to ${recipients.size} subscribers")

      update { state =>
        state.copy(
          knownPosts = state.knownPosts :+ post.path,
          pendingPosts = state.pendingPosts.filterNot(_.path == post.path)
        ) -> ()
      }
    }
  }

  // ---------- The messages ----------

  private def languageOf(subscriber: Subscriber): Language =
    Language.fromCode(subscriber.language).getOrElse(Language.Default)

  private def absolute(path: String)(implicit language: Language): String =
    Configuration.siteUrl + language.url(path)

  private def page(paragraphs: Seq[String], footer: Seq[String] = Seq()): String = {
    val body = paragraphs.map(paragraph => s"""<p style="margin:0 0 1em">$paragraph</p>""").mkString
    val foot =
      if (footer.isEmpty) ""
      else
        footer
          .map(line => s"""<p style="margin:0 0 0.3em;font-size:13px;color:#777">$line</p>""")
          .mkString("""<hr style="margin:2em 0 1em;border:0;border-top:1px solid #ddd">""", "", "")

    s"""<div style="max-width:36em;font-family:Georgia,serif;font-size:16px;line-height:1.5;color:#222">$body$foot</div>"""
  }

  private def link(url: String, text: String): String =
    s"""<a href="${escapeHtml4(url)}">${escapeHtml4(text)}</a>"""

  private def confirmationMail(subscriber: Subscriber): Mail = {
    given language: Language = languageOf(subscriber)
    val url = absolute(routes.SubscriptionsController.confirm(subscriber.token).url)

    Mail(
      to = subscriber.email,
      subject = Ui("mail.confirm.subject"),
      text = Seq(
        Ui("mail.confirm.text"),
        s"${Ui("mail.confirm.action")}\n$url",
        Ui("mail.confirm.ignore")
      ).mkString("\n\n") + "\n",
      html = page(
        Seq(
          escapeHtml4(Ui("mail.confirm.text")),
          link(url, Ui("mail.confirm.action")),
          escapeHtml4(Ui("mail.confirm.ignore"))
        )
      )
    )
  }

  private def postMail(post: Post, excerpt: String, subscriber: Subscriber): Mail = {
    given language: Language = languageOf(subscriber)
    val url = absolute(post.url)
    val unsubscribeUrl = absolute(
      routes.SubscriptionsController.unsubscribeForm(subscriber.token).url
    )
    val date = post.date.shortString(withYear = true)
    // As on the site: the curly apostrophe, the ellipsis, the quotation marks of the language of
    // the post (the title and the excerpt are given as they were written)
    val written = post.writtenIn.getOrElse(language)
    val title = HtmlContent.typographic(post.title)(using written)
    val text = HtmlContent.typographic(excerpt)(using written)

    Mail(
      to = subscriber.email,
      subject = title,
      text = Seq(
        s"${title}\n$date",
        text,
        s"${Ui("mail.post.more")}\n$url",
        s"-- \n${Ui("mail.post.footer")}\n${Ui("mail.post.unsubscribe")}\n$unsubscribeUrl"
      ).mkString("\n\n") + "\n",
      html = page(
        Seq(
          s"""<strong style="font-size:20px">${link(
              url,
              title
            )}</strong><br><span style="font-size:13px;color:#777">${escapeHtml4(date)}</span>""",
          escapeHtml4(text),
          link(url, Ui("mail.post.more"))
        ),
        footer = Seq(
          escapeHtml4(Ui("mail.post.footer")),
          link(unsubscribeUrl, Ui("mail.post.unsubscribe"))
        )
      ),
      // Mail programs show their own button to unsubscribe, which works without opening a page
      headers = Seq(
        "List-Unsubscribe" -> s"<$unsubscribeUrl>",
        "List-Unsubscribe-Post" -> "List-Unsubscribe=One-Click"
      )
    )
  }
}
