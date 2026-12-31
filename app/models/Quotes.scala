package models

import actors.Cache
import models.lists.{Book, BookNotes, Books}

import java.time.{LocalDate, ZoneId}
import scala.concurrent.{ExecutionContext, Future}

/** A passage of a book, chosen among its highlights to be shown as the quote of the day.
  *
  * @param automatic
  *   chosen by a machine and not reread yet, like a translation marked "auto"
  * @param language
  *   the language of the notes of the book, when it can be told
  */
case class Quote(
    text: String,
    automatic: Boolean,
    book: Book,
    notes: BookNotes,
    language: Option[Language]
) {
  def html: HtmlContent = HtmlContent.fromNonHtmlString(text)
}

/** The quotes of the day are marked in the highlights of the books (data/books): a line that starts
  * with "* [quote]" was chosen by hand, one that starts with "* [quote auto]" by a machine.
  */
object Quotes {
  private val Marked = """^\*\s+\[quote( auto)?\]\s+(.*\S)\s*$""".r
  // "(p. 12)", "(loc. 180-181)" at the end of a highlight
  private val Reference = """\s*\((?:p|pp|loc)\.[^()]*\)$""".r

  /** The notes as they are shown on their own page: the marks are for the site, not for the reader.
    */
  def withoutMarks(content: MarkdownContent): MarkdownContent =
    MarkdownContent(content.lines.map {
      case Marked(_, text) => "* " + text
      case line            => line
    })

  def in(book: Book, notes: BookNotes, content: MarkdownContent): Seq[Quote] = {
    lazy val language = Language.guess(content.lines.mkString(" "))

    content.lines.collect { case Marked(auto, text) =>
      Quote(Reference.replaceFirstIn(text, ""), automatic = auto != null, book, notes, language)
    }
  }

  // The quotes of the books as they were last read from the cache, kept until the list of books
  // is fetched again
  @volatile private var latest: Option[(Books, Seq[Quote])] = None

  /** Every quote, from the notes that the cache holds. A file that is not there yet is skipped, and
    * the result is then not kept, so that the next call looks again.
    */
  def all(books: Books)(implicit ec: ExecutionContext): Future[Seq[Quote]] =
    latest match {
      case Some((sameBooks, quotes)) if sameBooks eq books => Future.successful(quotes)
      case _                                               =>
        val withNotes = books.listItems.flatMap(book => book.notes.map(book -> _))

        Future
          .sequence(withNotes.map { case (book, notes) =>
            Cache.peek(notes.fileSource).map(book -> notes -> _)
          })
          .map { files =>
            val quotes = files.collect { case ((book, notes), Some(content: MarkdownContent)) =>
              in(book, notes, content)
            }.flatten
            // A PDF of handwritten notes is a file too, but it holds no quote
            val missing = files.exists(_._2.isEmpty)

            if (!missing) latest = Some(books -> quotes)
            quotes
          }
    }

  def today: LocalDate = LocalDate.now(ZoneId.of("Europe/Zurich"))

  /** One quote for each day, the same from midnight to midnight (Swiss time): the quotes are put in
    * an order that looks random but never changes, and the days go through them one after the
    * other, then start again. Two quotes of the same book rarely follow each other.
    */
  def ofTheDay(quotes: Seq[Quote], day: LocalDate = today): Option[Quote] =
    if (quotes.isEmpty) None
    else {
      val shuffled = quotes.sortBy(quote => scala.util.hashing.MurmurHash3.stringHash(quote.text))

      Some(shuffled((day.toEpochDay % shuffled.size).toInt))
    }
}
