package models.lists

import java.net.URL
import models._
import models.ListItems._
import org.joda.time.Partial
import scala.util.Try
import scala.xml.{Node, XML}
import util._

case class Play(
    override val date: Partial,
    location: String,
    authors: Seq[String],
    name: String,
    directors: Seq[String],
    adaptations: Seq[String],
    translations: Seq[String],
    actors: Seq[String],
    rating: Option[Double],
    comments: Text,
    // A musical, and not a play in the narrow sense
    musical: Boolean = false,
    override val itemSlug: Option[String] = None,
    override val itemUrl: Option[String] = None,
    override val next: Boolean = false,
    override val image: Option[String] = None,
    override val images: Seq[ItemImage] = Seq()
) extends ListItem(date, HtmlContent.fromNonHtmlString(s"$name - $location"), itemSlug, itemUrl) {
  type T = Play

  override def representation(implicit language: Language): HtmlContent =
    HtmlContent.fromNonHtmlString(s"$name - ${Vocabulary.words(Vocabulary.Place, location)}")

  override def withNext(next: Boolean): Play = copy(next = next)
  override def withSlug(slug: Option[String]): Play = copy(itemSlug = slug)
  override def withUrl(url: Option[String]): Play = copy(itemUrl = url)
}

object Play {
  def apply(rootNode: Node): Try[Play] = Try {
    Play(
      date = Parsing.dateFromString((rootNode \\ "date").text).get,
      location = (rootNode \\ "location").text.trim,
      authors = Parsing.nonEmptyTexts(rootNode \\ "author"),
      name = (rootNode \\ "name").text.trim,
      directors = Parsing.nonEmptyTexts(rootNode \\ "director"),
      adaptations = Parsing.nonEmptyTexts(rootNode \\ "adaptation"),
      translations = Parsing.nonEmptyTexts(rootNode \\ "translation"),
      actors = (rootNode \\ "actor").map(_.text.trim),
      rating = Parsing.ratingFromString((rootNode \\ "rating").text),
      comments = Parsing.textFromNodes(rootNode \\ "comments"),
      musical = (rootNode \ "type").exists(_.text.trim == "musical")
    )
  }
}

case class Plays(
    override val introductions: Localized[Introduction],
    override val listItems: Seq[Play]
) extends Cacheable

object Plays extends Fetchable {
  type C = Plays

  override val name = "Plays"
  override val sourceUrl = Configuration.baseUrlWithFile("plays.xml").get

  override def fetch(): Try[Plays] = apply(sourceUrlWithNoCacheParameter)

  def apply(url: URL): Try[Plays] =
    for {
      xml <- Try(XML.load(url))
      plays <- apply(xml)
    } yield plays

  def apply(rootNode: Node): Try[Plays] = Try {
    val playsNode = (rootNode \\ "plays").head
    val introduction = Parsing.introductionsFromNode(playsNode).get
    val playsSeq = (playsNode \\ "play").map(node =>
      Play(node).get.copy(
        image = Parsing.imageFromNode(node, "plays"),
        images = Parsing.imagesFromNode(node, "plays")
      )
    )

    Plays(introduction, playsSeq.withSlugs.withNextFlags)
  }
}
