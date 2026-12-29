package models

import java.io.FileNotFoundException
import java.net.URL
import models.lists.Movies
import org.joda.time.LocalDate
import scala.util.{Success, Try}
import scala.xml.{Node, XML}
import util.Configuration

/** A movie of the IMDb top 250.
  *
  * @param id
  *   "tt0111161", as in the address of the movie at IMDb
  */
case class RankedMovie(rank: Int, id: String, title: String)

/** A part of the list, from one rank to another, and how many of its movies were seen. */
case class RankBand(from: Int, to: Int, seen: Int) {
  def size: Int = to - from + 1
}

/** The IMDb top 250 as it is now: its last monthly capture at the Wayback Machine, written to
  * data/top250.xml. The ranks shown next to the movies of the list are another thing: they are the
  * ranks of the day each movie was seen.
  *
  * @param date
  *   the day of the capture
  * @param url
  *   the capture at the Wayback Machine
  */
case class CurrentTop250(date: Option[LocalDate], url: Option[String], movies: Seq[RankedMovie])
    extends Cacheable {

  /** The movies of the top 250 that are not in the list of movies seen, by rank. Movies are told by
    * their IMDb address: one seen before the list started, or not written down, counts as not seen.
    */
  def notSeen(seenMovies: Movies): Seq[RankedMovie] = {
    val seenIds =
      seenMovies.listItems.filterNot(movie => movie.next || movie.upcoming).flatMap(_.imdbId).toSet

    movies.filterNot(movie => seenIds.contains(movie.id))
  }

  def seen(seenMovies: Movies): Int = movies.size - notSeen(seenMovies).size

  /** The top 10, the rest of the top 50, then by fifty. */
  def bands(seenMovies: Movies): Seq[RankBand] = {
    val missingRanks = notSeen(seenMovies).map(_.rank)

    CurrentTop250.Bands.filter(_._1 <= movies.size).map { case (from, to) =>
      val last = to.min(movies.size)
      RankBand(from, last, (from to last).count(rank => !missingRanks.contains(rank)))
    }
  }
}

object CurrentTop250 extends Fetchable {
  type C = CurrentTop250

  private val Bands = Seq(1 -> 10, 11 -> 50, 51 -> 100, 101 -> 150, 151 -> 200, 201 -> 250)

  override val name = "Current top 250"
  override val sourceUrl = Configuration.baseUrlWithFile("top250.xml").get

  // Without the file, nothing is said about the top 250
  override def fetch(): Try[CurrentTop250] =
    apply(sourceUrlWithNoCacheParameter).recoverWith { case _: FileNotFoundException =>
      Success(CurrentTop250(None, None, Seq()))
    }

  def apply(url: URL): Try[CurrentTop250] =
    for {
      xml <- Try(XML.load(url))
      top250 <- apply(xml)
    } yield top250

  def apply(rootNode: Node): Try[CurrentTop250] = Try {
    val listNode = (rootNode \\ "top250").head

    CurrentTop250(
      date = Option((listNode \@ "date").trim).filter(_.nonEmpty).map(LocalDate.parse),
      url = Option((listNode \@ "url").trim).filter(_.nonEmpty),
      movies = (listNode \ "movie")
        .map(node => RankedMovie((node \@ "rank").toInt, (node \@ "id").trim, node.text.trim))
        .sortBy(_.rank)
    )
  }
}
