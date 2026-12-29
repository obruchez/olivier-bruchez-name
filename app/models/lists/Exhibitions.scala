package models.lists

import java.net.URL
import models._
import models.ListItems._
import org.joda.time.Partial
import scala.util.Try
import scala.xml.{Node, XML}
import util._

case class Exhibition(
    override val date: Partial,
    name: String,
    museum: String,
    rating: Option[Double],
    pictures: Seq[Pictures],
    comments: Text,
    override val itemSlug: Option[String] = None,
    override val itemUrl: Option[String] = None,
    override val next: Boolean = false,
    override val image: Option[String] = None,
    override val images: Seq[ItemImage] = Seq()
) extends ListItem(date, HtmlContent.fromNonHtmlString(s"$name - $museum"), itemSlug, itemUrl) {
  type T = Exhibition

  override def representation(implicit language: Language): HtmlContent =
    HtmlContent.fromNonHtmlString(s"$name - ${Vocabulary.words(Vocabulary.Place, museum)}")

  override def withNext(next: Boolean): Exhibition = copy(next = next)
  override def withSlug(slug: Option[String]): Exhibition = copy(itemSlug = slug)
  override def withUrl(url: Option[String]): Exhibition = copy(itemUrl = url)
}

object Exhibition {
  def apply(rootNode: Node): Try[Exhibition] = Try {
    Exhibition(
      date = Parsing.dateFromString((rootNode \\ "date").text).get,
      name = (rootNode \\ "name").text.trim,
      museum = (rootNode \\ "museum").text.trim,
      rating = Parsing.ratingFromString((rootNode \\ "rating").text),
      pictures = Parsing.picturesFromNode(rootNode),
      comments = Parsing.textFromNodes(rootNode \\ "comments")
    )
  }
}

case class Exhibitions(
    override val introductions: Localized[Introduction],
    override val listItems: Seq[Exhibition]
) extends Cacheable

object Exhibitions extends Fetchable {
  type C = Exhibitions

  override val name = "Exhibitions"
  override val sourceUrl = Configuration.baseUrlWithFile("exhibitions.xml").get

  override def fetch(): Try[Exhibitions] = apply(sourceUrlWithNoCacheParameter)

  def apply(url: URL): Try[Exhibitions] =
    for {
      xml <- Try(XML.load(url))
      exhibitions <- apply(xml)
    } yield exhibitions

  def apply(rootNode: Node): Try[Exhibitions] = Try {
    val exhibitionsNode = (rootNode \\ "exhibitions").head
    val introduction = Parsing.introductionsFromNode(exhibitionsNode).get
    val exhibitionsSeq = (exhibitionsNode \\ "exhibition").map(node =>
      Exhibition(node).get.copy(
        image = Parsing.imageFromNode(node, "exhibitions"),
        images = Parsing.imagesFromNode(node, "exhibitions")
      )
    )

    Exhibitions(introduction, exhibitionsSeq.withSlugs.withNextFlags)
  }
}
