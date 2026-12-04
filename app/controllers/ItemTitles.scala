package controllers

import models.{HtmlContent, Language, ListItem}
import util.Date._

// On the home page ("Upcoming", "Lately") and in the index of the lists, every entry is a title
// and its date, written the same way for all lists
object ItemTitles {
  def title(item: ListItem)(implicit language: Language): HtmlContent =
    item match {
      case trip: models.lists.Trip => HtmlContent.fromNonHtmlString(trip.place)
      case _                       => item.representation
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
