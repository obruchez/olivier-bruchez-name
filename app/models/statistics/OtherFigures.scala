package models.statistics

import models.{Activity, Language, Ui, YearNumbers}
import org.joda.time.LocalDate

import java.util.Locale

/** One line of a yearly review for a number that no list holds.
  *
  * @param key
  *   names the figure, and its pictogram: "albums", "sleep"
  * @param value
  *   as shown: "6,192" ("6 192" in French), "7 h 42"
  * @param change
  *   difference with the year before, as shown: "+1,223", "−2 min"
  */
case class OtherFigure(
    key: String,
    name: String,
    value: String,
    unit: Option[String] = None,
    change: Option[String] = None,
    notes: Seq[String] = Seq(),
    url: Option[String] = None
)

object OtherFigures {
  // A year of sleep says something when at least half of its nights were measured
  private val MinimumNights = 183

  // "6,192" in English; in French the thousands are set apart by a narrow space that does not break
  private def number(value: Long)(implicit language: Language): String = {
    val english = "%,d".formatLocal(Locale.ENGLISH, value)
    if (language == Language.French) english.replace(",", "\u202f") else english
  }

  /** "+44", "+0", "−4" (with a real minus sign) */
  def signed(value: Int)(implicit language: Language): String =
    if (value < 0) s"\u2212${number(-value.toLong)}" else s"+${number(value.toLong)}"

  // "25 hours", "45 minutes"
  private def duration(minutes: Double)(implicit language: Language): String =
    if (minutes < 60) {
      val rounded = math.round(minutes).toInt
      Ui.count("review.minutes", rounded)
    } else {
      val hours = math.round(minutes / 60)
      Ui.count("review.hours", hours.toInt, number(hours))
    }

  private def daysInYear(year: Int): Int = new LocalDate(year, 1, 1).dayOfYear.getMaximumValue

  /** @param numbers
    *   the numbers of every year
    */
  def apply(numbers: Map[Int, YearNumbers], year: Int)(implicit
      language: Language
  ): Seq[OtherFigure] = {
    val over = year < YearlyReview.currentYear

    // Not given for the year in progress, which is not over, nor without the year before
    def change(value: YearNumbers => Option[Int]): Option[Int] =
      if (over)
        for {
          now <- numbers.get(year).flatMap(value)
          before <- numbers.get(year - 1).flatMap(value)
        } yield now - before
      else
        None

    // The name of a figure is the interface text "review.<key>"
    def count(
        key: String,
        value: YearNumbers => Option[Int],
        notes: Int => Seq[String] = _ => Seq(),
        url: Option[String] = None
    ): Option[OtherFigure] =
      numbers.get(year).flatMap(value).map { count =>
        OtherFigure(
          key,
          Ui(s"review.$key"),
          number(count.toLong),
          change = change(value).map(signed),
          notes = notes(count),
          url = url
        )
      }

    // unit: "run" or "session", an interface text under "review.unit"
    def activity(
        key: String,
        value: YearNumbers => Option[Activity],
        unit: String
    ): Option[OtherFigure] =
      numbers.get(year).flatMap(value).map { activity =>
        OtherFigure(
          key,
          Ui(s"review.$key"),
          number(activity.sessions.toLong),
          unit = Some(Ui.count(s"review.unit.$unit", activity.sessions).trim),
          change = change(value(_).map(_.sessions)).map(signed),
          notes = Seq(
            activity.km.fold(duration(activity.minutes)) { km =>
              Ui("review.distance", number(math.round(km)), duration(activity.minutes))
            }
          )
        )
      }

    def measuredSleep(numbers: YearNumbers): Option[Int] =
      numbers.sleep
        .filter(_.nights >= MinimumNights || numbers.year == YearlyReview.currentYear)
        .map(_.minutesByNight)

    val sleep =
      for {
        ofYear <- numbers.get(year)
        minutes <- measuredSleep(ofYear)
        sleep <- ofYear.sleep
      } yield {
        // The average of the measured nights, carried over the whole year
        val hours = math.round(sleep.minutes / sleep.nights * daysInYear(year) / 60)

        OtherFigure(
          "sleep",
          Ui("review.sleep"),
          s"${minutes / 60} h ${"%02d".format(minutes % 60)}",
          unit = Some(Ui("review.unit.night")),
          change = change(measuredSleep).map(signed(_) + " min"),
          notes = if (over) Seq(Ui("review.sleep.all", number(hours))) else Seq()
        )
      }

    Seq(
      count("albums", _.albums),
      count(
        "tracks",
        _.tracks,
        url = Some(s"https://www.last.fm/user/obruchez/library?from=$year-01-01&to=$year-12-31")
      ),
      count(
        "photos",
        _.photos,
        url = Some("https://www.flickr.com/photos/bruchez/")
      ),
      activity("running", _.running, "run"),
      activity("swimming", _.swimming, "session"),
      activity("crosstrainer", _.crosstrainer, "session"),
      count(
        "steps",
        _.steps,
        notes = steps =>
          if (over) Seq(Ui("review.steps.day", number(steps.toLong / daysInYear(year))))
          else Seq()
      ),
      sleep,
      activity("meditation", _.meditation, "session"),
      count("colds", _.colds)
    ).flatten
  }
}
