package controllers

import actors.Cache
import models._
import models.blog.{Post, Posts}
import play.api.Logging
import play.api.mvc._
import util.Date._

import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future}
import scala.util.{Failure, Success}

class BlogPostsController @Inject() (implicit
    ec: ExecutionContext,
    val controllerComponents: ControllerComponents
) extends BaseController
    with LanguageSupport
    with Logging {
  import BlogPostsController._

  def blogPost(path: String) = Action.async { implicit request =>
    // Blogger's addresses end with ".html": same path here, without it
    if (path.endsWith(".html"))
      Future.successful(
        MovedPermanently(
          Language
            .of(request)
            .url(routes.BlogPostsController.blogPost(path.stripSuffix(".html")))
        )
      )
    else
      Cache.get(Posts).flatMap { posts =>
        posts.postFromPath(path) match {
          case Some(post) =>
            content(post, Language.of(request)).map {
              case Some((html, automatic)) =>
                val index = posts.listItems.indexOf(post)
                // The list is most recent first
                val newer = posts.listItems.lift(index - 1)
                val older = posts.listItems.lift(index + 1)
                // Disqus knows a post that came from Blogger by the address it had there, and any
                // other post by its address in English: one thread of comments for both languages
                val commentsUrl =
                  post.originalUrl.getOrElse(s"https://${request.host}${post.url}")
                Ok(
                  views.html.blogPost(post.page, post, html, automatic, newer, older, commentsUrl)
                )
              case None =>
                InternalServerError(views.html.error(post.page))
            }
          case None =>
            Future.successful(NotFound(views.html.notFound(request.path)))
        }
      }
  }

  // Atom feed of the latest posts, with their full text
  def feed = Action.async { (request: Request[AnyContent]) =>
    def absolute(path: String): String = s"https://${request.host}$path"
    def atomDate(post: Post): String = post.date.isoString.take(10) + "T12:00:00Z"

    for {
      posts <- Cache.get(Posts)
      latest = posts.listItems.take(FeedSize)
      contents <- Future.sequence(latest.map(original))
    } yield {
      val xml =
        <feed xmlns="http://www.w3.org/2005/Atom">
          <title>Olivier Bruchez: blog</title>
          <id>{absolute(routes.Application.blogPosts.url)}</id>
          <link href={absolute(routes.Application.blogPosts.url)}/>
          <link rel="self" href={absolute(routes.BlogPostsController.feed.url)}/>
          <author><name>Olivier Bruchez</name></author>
          <updated>{latest.headOption.fold("1970-01-01T00:00:00Z")(atomDate)}</updated>
          {
          latest.zip(contents).map { case (post, html) =>
            <entry>
              <title>{HtmlContent.typographic(post.title)(using written(post))}</title>
              <id>{post.feedId.getOrElse(absolute(post.url))}</id>
              <link href={absolute(written(post).url(post.url))}/>
              <updated>{atomDate(post)}</updated>
              {
              html.toSeq.map(html =>
                <content type="html">{
                  absoluteLinks(
                    HtmlContent.withTypography(html.html)(using written(post)).body,
                    absolute
                  )
                }</content>
              )
            }
            </entry>
          }
        }
        </feed>

      Ok("""<?xml version="1.0" encoding="UTF-8"?>""" + "\n" + xml.toString)
        .as("application/atom+xml; charset=utf-8")
    }
  }

  /** The text of a post for a page in `language`, and whether it is a machine translation: its
    * translation when there is one that can be read, else the text as it was written.
    */
  private def content(post: Post, language: Language): Future[Option[(HtmlContent, Boolean)]] =
    post.translationSource.filter(_ => post.translatedIn(language)) match {
      case Some(source) =>
        html(post, source).flatMap {
          case Some(translation) => Future.successful(Some(translation))
          case None              => original(post).map(_.map(_ -> false))
        }
      case None =>
        original(post).map(_.map(_ -> false))
    }

  private def original(post: Post): Future[Option[HtmlContent]] =
    html(post, post.fileSource).map(_.map(_._1))

  /** A file made by the translation tool starts with a line that remembers the original it was made
    * from: <!-- translation="auto" of="..." -->. Olivier removes it to make the translation his
    * own.
    */
  private def isMark(line: String): Boolean =
    line.trim.startsWith("<!--") && line.contains("translation=\"auto\"")

  private def html(post: Post, source: FileSource): Future[Option[(HtmlContent, Boolean)]] =
    Cache
      .fileContent(source)
      .map {
        case markdown: MarkdownContent =>
          MarkdownContent(markdown.lines.filterNot(isMark)).toHtmlBlocks match {
            case Success(html) =>
              Some(html -> markdown.lines.exists(isMark))
            case Failure(throwable) =>
              logger.error(s"Could not render the post ${post.path}", throwable)
              None
          }
        case _ =>
          None
      }
      .recover { case throwable =>
        logger.error(s"Could not read the post ${post.path}", throwable)
        None
      }
}

object BlogPostsController {
  private val FeedSize = 10

  // The feed gives each post as it was written: its typography is the one of its language, and its
  // link goes to the page in that language. Its id stays the address in English, so that feed
  // readers do not take the posts they know as new ones.
  private def written(post: Post): Language = post.writtenIn.getOrElse(Language.Default)

  // Feed readers show the posts away from the site: links and images within the site need its address
  private def absoluteLinks(html: String, absolute: String => String): String =
    html.replaceAll("""(href|src)="(/[^"/][^"]*)"""", "$1=\"" + absolute("") + "$2\"")
}
