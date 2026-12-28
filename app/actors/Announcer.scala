package actors

import models.MarkdownContent
import models.blog.{Post, Posts}
import models.subscriptions.Subscriptions
import play.api.Logging

import java.util.concurrent.atomic.AtomicBoolean
import scala.concurrent.duration._
import scala.concurrent.{ExecutionContext, Future, blocking}
import scala.jdk.CollectionConverters._
import scala.util.Success

/** Sends the new posts of the blog to those who subscribed by e-mail (see Subscriptions): looks at
  * the posts every few minutes, and sends those that have been there long enough.
  */
object Announcer extends Logging {
  private val Period = 5.minutes

  // What a message shows of a post: its first paragraphs, up to about this many characters
  private val ExcerptLength = 500

  private val running = new AtomicBoolean(false)

  def start(): Unit =
    if (Subscriptions.enabled) {
      given ExecutionContext = Master.system.dispatcher

      logger.info("Blog by e-mail: on")
      Master.system.scheduler.scheduleWithFixedDelay(2.minutes, Period)(() => check())
    }

  private def check()(using ExecutionContext): Unit =
    // One round at a time: a slow mail server must not make two rounds send the same post
    if (running.compareAndSet(false, true))
      Cache
        .get(Posts)
        .flatMap { posts =>
          val due = blocking(Subscriptions.due(posts.listItems))
          due.foldLeft(Future.successful(())) { (done, post) => done.flatMap(_ => send(post)) }
        }
        .recover { case throwable => logger.error("Blog by e-mail: round failed", throwable) }
        .onComplete(_ => running.set(false))

  private def send(post: Post)(using ExecutionContext): Future[Unit] =
    Cache.fileContent(post.fileSource).map {
      case markdown: MarkdownContent =>
        markdown.toHtmlBlocks match {
          case Success(html) => blocking(Subscriptions.send(post, excerpt(html.htmlString)))
          case _             => logger.error(s"Blog by e-mail: could not render ${post.path}")
        }
      case _ =>
        logger.error(s"Blog by e-mail: could not read ${post.path}")
    }

  /** The first paragraphs of a post, as plain text. */
  def excerpt(html: String): String = {
    val paragraphs =
      org.jsoup.Jsoup.parse(html).select("p").asScala.toSeq.map(_.text.trim).filter(_.nonEmpty)

    // Whole paragraphs as long as they fit; a first paragraph that is too long is cut at a word
    val kept = paragraphs
      .scanLeft(Seq[String]())(_ :+ _)
      .drop(1)
      .takeWhile(_.map(_.length).sum <= ExcerptLength)
      .lastOption

    kept match {
      case Some(whole)                => whole.mkString("\n\n")
      case None if paragraphs.isEmpty => ""
      case None                       =>
        val cut = paragraphs.head.take(ExcerptLength)
        cut.take(cut.lastIndexOf(' ').max(ExcerptLength / 2)).stripSuffix(",") + "…"
    }
  }
}
