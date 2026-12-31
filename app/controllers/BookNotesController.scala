package controllers

import actors.Cache
import models._
import models.lists.{BookNotes, Books}
import play.api.Logging
import play.api.mvc._

import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future}
import scala.util._

class BookNotesController @Inject() (implicit
    ec: ExecutionContext,
    val controllerComponents: ControllerComponents
) extends BaseController
    with LanguageSupport
    with Logging {
  def bookNotes(slug: String) = Action.async { implicit request =>
    for {
      books <- Cache.get(Books)
      result <- resultFromSlug(books, slug, request.path)
    } yield result
  }

  private def resultFromSlug(books: Books, slug: String, path: String)(implicit
      language: Language
  ): Future[Result] =
    books.notesFromSlug(slug) match {
      case Some(notes) =>
        val page = books.pageFromNotes(notes)

        Cache.fileContent(notes.fileSource) map {
          case markdownContent: MarkdownContent =>
            Quotes.withoutMarks(markdownContent).withoutHeadingTitle.toHtmlContent match {
              case Success(htmlContent) =>
                // The notes are in the language of the book, whatever the one of the page
                val foreign = Language.guess(htmlContent.htmlString).filter(_ != language)

                Ok(views.html.markdown(page, introduction = None, htmlContent, foreign = foreign))
              case Failure(throwable) =>
                // The details go to the log, not to the visitor
                logger.error(s"Could not render the notes of ${page.path}", throwable)
                InternalServerError(views.html.error(page))
            }

          case binaryContent: BinaryContent =>
            Ok(binaryContent.content).as(binaryContent.fileType.mimeType)
          case _ =>
            NotImplemented
        }
      case None =>
        Future(NotFound(views.html.notFound(path)))
    }

  implicit class BooksOps(books: Books) {
    def pageFromNotes(bookNotes: BookNotes)(implicit language: Language): Page = {
      val book = books.listItems.find(_.notes.contains(bookNotes)).get
      val bookWithSameTitleCount = books.listItems.count(_.title == book.title)
      val pageTitle =
        if (bookWithSameTitleCount > 1)
          s"${book.author} - ${book.title} (${bookNotes.linkText.capitalize})"
        else
          s"${book.title} (${bookNotes.linkText.capitalize})"

      Page(
        label = Label.Fixed(pageTitle),
        path = routes.BookNotesController.bookNotes(bookNotes.slug).url,
        fetchables = Seq(bookNotes.fileSource)
      )
    }
  }
}
