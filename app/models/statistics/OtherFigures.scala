package models.statistics

import models.{Activity, YearNumbers}
import org.joda.time.LocalDate

import java.util.Locale

/** One line of a yearly review for a number that no list holds.
  *
  * @param key
  *   names the figure, and its pictogram: "albums", "sleep"
  * @param value
  *   as shown: "6,192", "7 h 42"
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

  private def number(value: Long): String = "%,d".formatLocal(Locale.ENGLISH, value)

  /** "+44", "+0", "−4" (with a real minus sign) */
  def signed(value: Int): String =
    if (value < 0) s"\u2212${number(-value.toLong)}" else s"+${number(value.toLong)}"

  private def plural(count: Long, one: String, several: String): String =
    if (count == 1) one else several

  // "25 hours", "45 minutes"
  private def duration(minutes: Double): String =
    if (minutes < 60) {
      val rounded = math.round(minutes)
      s"$rounded ${plural(rounded, "minute", "minutes")}"
    } else {
      val hours = math.round(minutes / 60)
      s"${number(hours)} ${plural(hours, "hour", "hours")}"
    }

  private def daysInYear(year: Int): Int = new LocalDate(year, 1, 1).dayOfYear.getMaximumValue

  /** @param numbers
    *   the numbers of every year
    */
  def apply(numbers: Map[Int, YearNumbers], year: Int): Seq[OtherFigure] = {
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

    def count(
        key: String,
        name: String,
        value: YearNumbers => Option[Int],
        notes: Int => Seq[String] = _ => Seq(),
        url: Option[String] = None
    ): Option[OtherFigure] =
      numbers.get(year).flatMap(value).map { count =>
        OtherFigure(
          key,
          name,
          number(count.toLong),
          change = change(value).map(signed),
          notes = notes(count),
          url = url
        )
      }

    def activity(
        key: String,
        name: String,
        value: YearNumbers => Option[Activity],
        one: String,
        several: String
    ): Option[OtherFigure] =
      numbers.get(year).flatMap(value).map { activity =>
        OtherFigure(
          key,
          name,
          number(activity.sessions.toLong),
          unit = Some(plural(activity.sessions.toLong, one, several)),
          change = change(value(_).map(_.sessions)).map(signed),
          notes = Seq(
            activity.km.fold(duration(activity.minutes)) { km =>
              s"${number(math.round(km))} km in ${duration(activity.minutes)}"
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
          "Sleep",
          s"${minutes / 60} h ${"%02d".format(minutes % 60)}",
          unit = Some("a night"),
          change = change(measuredSleep).map(signed(_) + " min"),
          notes = if (over) Seq(s"${number(hours)} hours in all") else Seq()
        )
      }

    Seq(
      count("albums", "Albums bought", _.albums),
      count(
        "tracks",
        "Tracks listened to",
        _.tracks,
        url = Some(s"https://www.last.fm/user/obruchez/library?from=$year-01-01&to=$year-12-31")
      ),
      count(
        "photos",
        "Photos taken",
        _.photos,
        url = Some("https://www.flickr.com/photos/bruchez/")
      ),
      activity("running", "Running", _.running, "run", "runs"),
      activity("swimming", "Swimming", _.swimming, "session", "sessions"),
      activity("crosstrainer", "Crosstrainer", _.crosstrainer, "session", "sessions"),
      count(
        "steps",
        "Steps",
        _.steps,
        notes =
          steps => if (over) Seq(s"${number(steps.toLong / daysInYear(year))} a day") else Seq()
      ),
      sleep,
      activity("meditation", "Meditation", _.meditation, "session", "sessions"),
      count("colds", "Colds", _.colds)
    ).flatten
  }
}
