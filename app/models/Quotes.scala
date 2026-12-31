package models

import actors.Cache
import models.lists.{Book, BookNotes, Books}

import java.time.{LocalDate, ZoneId}
import scala.concurrent.{ExecutionContext, Future}
import scala.util.hashing.MurmurHash3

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

  // Days during which a quote that was shown is not shown again
  private val Rest = 28

  // How much a day likes a quote: a number that depends on both, and on nothing else
  private def score(day: LocalDate, quote: Quote): Int =
    MurmurHash3.stringHash(quote.text, day.toEpochDay.toInt)

  /** The quotes of the first days of a year, as positions in the given quotes. Each day takes the
    * quote it likes most among those that were shown the fewest times since January 1, and that
    * were not shown in the last days. So every quote has its turn before one comes back, each year
    * has its own order, and a quote that is added or removed moves a few days only, not all of
    * them.
    *
    * @param lookAhead
    *   keep away from the last days of the year the quotes of the first days of the next one
    */
  private def draw(quotes: Vector[Quote], year: Int, days: Int, lookAhead: Boolean): Vector[Int] = {
    val firstDay = LocalDate.of(year, 1, 1)
    val startOfNext =
      if (lookAhead) draw(quotes, year + 1, Rest, lookAhead = false).toSet else Set.empty[Int]
    val shown = Array.fill(quotes.size)(0)
    val drawn = scala.collection.mutable.ArrayBuffer[Int]()

    for (index <- 0 until days) {
      val day = firstDay.plusDays(index)
      val allowed =
        if (lookAhead && days - index <= Rest) quotes.indices.filterNot(startOfNext)
        else quotes.indices
      val candidates = if (allowed.nonEmpty) allowed else quotes.indices
      val fewest = candidates.map(shown).min
      val due = candidates.filter(shown(_) == fewest)
      val recent = drawn.takeRight(Rest).toSet
      val rested = due.filterNot(recent)
      val quote =
        (if (rested.nonEmpty) rested else due).maxBy(position => score(day, quotes(position)))

      shown(quote) += 1
      drawn += quote
    }

    drawn.toVector
  }

  // The quotes of a year, kept as long as the quotes themselves do not change
  @volatile private var latestYear: Option[(Seq[Quote], Int, Vector[Quote])] = None

  /** One quote for each day, the same from midnight to midnight (Swiss time). */
  def ofTheDay(quotes: Seq[Quote], day: LocalDate = today): Option[Quote] =
    if (quotes.isEmpty) None
    else {
      val ofTheYear = latestYear match {
        case Some((sameQuotes, year, ofTheYear)) if (sameQuotes eq quotes) && year == day.getYear =>
          ofTheYear
        case _ =>
          val inOrder = quotes.toVector
          val ofTheYear =
            draw(inOrder, day.getYear, day.lengthOfYear, lookAhead = true).map(inOrder)

          latestYear = Some((quotes, day.getYear, ofTheYear))
          ofTheYear
      }

      Some(ofTheYear(day.getDayOfYear - 1))
    }
}
