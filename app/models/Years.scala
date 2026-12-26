package models

import java.io.FileNotFoundException
import java.net.URL
import scala.util.{Success, Try}
import scala.xml.{Node, XML}
import util.Configuration

/** Something done a number of times over a year: runs, swims, meditation sessions. */
case class Activity(sessions: Int, minutes: Double, km: Option[Double])

/** @param nights
  *   the nights with a measure
  * @param minutes
  *   the sleep over those nights
  */
case class Sleep(nights: Int, minutes: Double) {
  def minutesByNight: Int = math.round(minutes / nights).toInt
}

/** The numbers of a year that no list holds. They are kept in private spreadsheets and other
  * places: only the totals of each year are published.
  */
case class YearNumbers(
    year: Int,
    albums: Option[Int] = None,
    tracks: Option[Int] = None,
    photos: Option[Int] = None,
    running: Option[Activity] = None,
    swimming: Option[Activity] = None,
    crosstrainer: Option[Activity] = None,
    steps: Option[Int] = None,
    sleep: Option[Sleep] = None,
    meditation: Option[Activity] = None,
    colds: Option[Int] = None
)

object YearNumbers {
  def apply(rootNode: Node): Try[YearNumbers] = Try {
    def int(name: String): Option[Int] =
      (rootNode \ name).headOption.map(_.text.trim).filter(_.nonEmpty).map(_.toInt)

    def activity(name: String): Option[Activity] =
      (rootNode \ name).headOption.map { node =>
        Activity(
          sessions = (node \ "@sessions").text.toInt,
          minutes = (node \ "@minutes").text.toDouble,
          km = Option((node \ "@km").text).filter(_.nonEmpty).map(_.toDouble)
        )
      }

    YearNumbers(
      year = (rootNode \ "value").text.trim.toInt,
      albums = int("albums"),
      tracks = int("tracks"),
      photos = int("photos"),
      running = activity("running"),
      swimming = activity("swimming"),
      crosstrainer = activity("crosstrainer"),
      steps = int("steps"),
      sleep = (rootNode \ "sleep").headOption.map { node =>
        Sleep(nights = (node \ "@nights").text.toInt, minutes = (node \ "@minutes").text.toDouble)
      },
      meditation = activity("meditation"),
      colds = int("colds")
    )
  }
}

case class Years(numbers: Map[Int, YearNumbers]) extends Cacheable

object Years extends Fetchable {
  type C = Years

  override val name = "Years"
  override val sourceUrl = Configuration.baseUrlWithFile("years.xml").get

  // Without the file, the reviews simply show the lists
  override def fetch(): Try[Years] =
    apply(sourceUrlWithNoCacheParameter).recoverWith { case _: FileNotFoundException =>
      Success(Years(Map()))
    }

  def apply(url: URL): Try[Years] =
    for {
      xml <- Try(XML.load(url))
      years <- apply(xml)
    } yield years

  def apply(rootNode: Node): Try[Years] = Try {
    val numbers = (rootNode \\ "year").map(YearNumbers(_).get)

    Years(numbers.map(number => number.year -> number).toMap)
  }
}
