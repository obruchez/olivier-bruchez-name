package models.lists

import java.net.URL
import java.util.Locale
import models._
import models.ListItems._
import org.joda.time.Partial
import util._
import scala.util.Try
import scala.xml.{Node, XML}

sealed abstract class SpecialLocation(val description: String)
case object Home extends SpecialLocation("Home")

case class Title(title: String, locale: Locale)

/** The rank a movie had in the IMDb top 250 when it was seen.
  *
  * @param url
  *   the capture of the list at the Wayback Machine that the rank was read from
  */
case class Top250(rank: Int, url: Option[String])

case class Movie(
    override val date: Partial,
    theater: Either[String, SpecialLocation],
    director: String,
    title: String,
    otherTitles: Seq[Title],
    version: Option[Locale],
    rating: Option[Double],
    comments: Text,
    url: Option[URL],
    // Who the movie was seen with ("wife", "son"), or "alone": in the data, not shown in the list
    company: Seq[String] = Seq(),
    // The genres of IMDb ("Animation", "Sci-Fi"): in the data, not shown in the list
    genres: Seq[String] = Seq(),
    top250: Option[Top250] = None,
    override val itemSlug: Option[String] = None,
    override val itemUrl: Option[String] = None,
    override val next: Boolean = false,
    override val image: Option[String] = None,
    override val images: Seq[ItemImage] = Seq()
) extends ListItem(
      date,
      HtmlContent.fromNonHtmlString(Seq(director, title).filter(_.nonEmpty).mkString(" - ")),
      itemSlug,
      itemUrl
    ) {
  type T = Movie

  /** Seen during a flight: the place is then written "Flight LX 38, Swiss", "Paris-Miami flight".
    */
  def onPlane: Boolean = theater.left.exists(_.toLowerCase.contains("flight"))

  /** "tt0211915", from the address of the movie at IMDb. */
  def imdbId: Option[String] =
    url.flatMap(url => Movie.ImdbId.findFirstMatchIn(url.toString)).map(_.group(1))

  override def withNext(next: Boolean): Movie = copy(next = next)
  override def withSlug(slug: Option[String]): Movie = copy(itemSlug = slug)
  override def withUrl(url: Option[String]): Movie = copy(itemUrl = url)
}

object Movie {
  private val ImdbId = """imdb\.com/title/(tt\d+)""".r

  def apply(rootNode: Node): Try[Movie] = Try {
    val theaterNode = rootNode \\ "theater"

    val titles = (rootNode \\ "title").map { title =>
      title.text.trim -> Option((title \@ "language").trim).filter(_.nonEmpty)
    }

    val mainTitle = titles.find(_._2.isEmpty).map(_._1).get
    val otherTitles = titles.filter(_._2.nonEmpty) map { case (titleString, languageOption) =>
      Title(titleString, Locale.forLanguageTag(languageOption.get))
    }

    Movie(
      date = Parsing.dateFromString((rootNode \\ "date").text).get,
      theater = if (Parsing.isTrue(theaterNode \@ "home")) Right(Home) else Left(theaterNode.text),
      director = (rootNode \\ "director").text.trim,
      title = mainTitle,
      otherTitles = otherTitles,
      version =
        Option((rootNode \\ "version").text.trim).filter(_.nonEmpty).map(Locale.forLanguageTag(_)),
      rating = Parsing.ratingFromString((rootNode \\ "rating").text),
      comments = Parsing.textFromNodes(rootNode \\ "comments"),
      url = Option((rootNode \\ "url").text.trim).filter(_.nonEmpty).map(Url.parse),
      company = (rootNode \ "with").map(_.text.trim).filter(_.nonEmpty),
      genres = (rootNode \ "genre").map(_.text.trim).filter(_.nonEmpty),
      top250 = (rootNode \ "top250").headOption.flatMap { node =>
        node.text.trim.toIntOption.map(Top250(_, Option((node \@ "url").trim).filter(_.nonEmpty)))
      }
    )
  }
}

case class Movies(
    override val introductions: Localized[Introduction],
    override val listItems: Seq[Movie]
) extends Cacheable

object Movies extends Fetchable {
  type C = Movies

  override val name = "Movies"
  override val sourceUrl = Configuration.baseUrlWithFile("movies.xml").get

  override def fetch(): Try[Movies] = apply(sourceUrlWithNoCacheParameter)

  def apply(url: URL): Try[Movies] =
    for {
      xml <- Try(XML.load(url))
      movies <- apply(xml)
    } yield movies

  def apply(rootNode: Node): Try[Movies] = Try {
    val moviesNode = (rootNode \\ "movies").head
    val introduction = Parsing.introductionsFromNode(moviesNode).get
    val moviesSeq = (moviesNode \\ "movie").map(node =>
      Movie(node).get.copy(
        image = Parsing.imageFromNode(node, "movies"),
        images = Parsing.imagesFromNode(node, "movies")
      )
    )

    Movies(introduction, moviesSeq.withSlugs.withNextFlags)
  }
}
