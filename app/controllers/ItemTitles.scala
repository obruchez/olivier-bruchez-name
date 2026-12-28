package controllers

import models.{Language, ListItem, Vocabulary}
import util.Date._

// On the home page ("Right now", "Upcoming", "Lately") and in the index of the lists, every entry is
// a title and its date, written the same way for all lists
object ItemTitles {

  /** An entry in one line, in two parts.
    *
    * @param main
    *   what the entry is: the title of a work, who was on stage, where a hike went
    * @param detail
    *   what places it: who made the work, where the event took place
    */
  case class Parts(main: String, detail: Option[String])

  def title(item: ListItem)(implicit language: Language): Parts = {
    import models.lists._

    def place(value: String): String = Vocabulary.words(Vocabulary.Place, value)
    def some(value: String): Option[String] = Some(value.trim).filter(_.nonEmpty)

    item match {
      case book: Book       => Parts(book.title, some(book.author))
      case movie: Movie     => Parts(movie.title, some(movie.director))
      case podcast: Podcast => Parts(podcast.episodeName, some(podcast.name))
      case comic: Comic     =>
        Parts(
          some(comic.volume).orElse(comic.series).getOrElse(""),
          some(Comics.authorSummary(comic.writer, comic.artist))
        )
      case play: Play             => Parts(play.name, some(place(play.location)))
      case opera: Opera           => Parts(opera.name, some(place(opera.location)))
      case exhibition: Exhibition => Parts(exhibition.name, some(place(exhibition.museum)))
      case concert: Concert       =>
        Parts(
          Musician.musiciansSummary(concert.band, concert.musicians, concert.event),
          some(place(concert.location))
        )
      case show: ComedyShow =>
        Parts(show.group.getOrElse(show.comedians.mkString(", ")), some(place(show.location)))
      case ballet: Ballet =>
        Parts(Ballet.summary(ballet.company, ballet.pieces), some(place(ballet.location)))
      case trip: Trip => Parts(place(trip.place), None)
      case _          => Parts(org.jsoup.Jsoup.parse(item.representation.htmlString).text(), None)
    }
  }

  // A trip: "Nov 4-12, 2026" or "Oct 28 - Nov 3, 2026", in French "4-12 nov. 2026" or
  // "28 oct. - 3 nov. 2026"
  def date(item: ListItem)(implicit language: Language): Option[String] =
    item match {
      case _ if item.noDate                                                                  => None
      case trip: models.lists.Trip if trip.to.isoString.length == 10 && trip.to != trip.from =>
        val (from, to) = (trip.from, trip.to)
        val sameYear = from.isoString.take(4) == to.isoString.take(4)
        val sameMonth = sameYear && from.isoString.take(7) == to.isoString.take(7)
        Some(
          if (sameMonth)
            language match {
              case Language.English =>
                s"${from.shortString(withYear = false)}-${to.isoString.drop(8).toInt}, ${to.isoString.take(4)}"
              case Language.French =>
                s"${util.DateTimeFields.frenchDay(Some(from.isoString.drop(8).toInt))}-${to.shortString(withYear = true)}"
            }
          else
            s"${from.shortString(withYear = !sameYear)} - ${to.shortString(withYear = true)}"
        )
      case _ => Some(item.date.shortString(withYear = true))
    }
}
