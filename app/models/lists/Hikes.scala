package models.lists

import java.net.URL
import models._
import models.ListItems._
import org.joda.time.Partial
import scala.util.Try
import scala.xml.{Node, XML}
import util._

case class Hike(
    override val date: Partial,
    place: String,
    pictures: Seq[Pictures],
    override val itemSlug: Option[String] = None,
    override val itemUrl: Option[String] = None,
    override val next: Boolean = false,
    override val image: Option[String] = None,
    override val images: Seq[ItemImage] = Seq(),
    override val imageUrl: Option[String] = None
) extends ListItem(date, HtmlContent.fromNonHtmlString(s"$place"), itemSlug, itemUrl) {
  type T = Hike

  override def representation(implicit language: Language): HtmlContent =
    HtmlContent.fromNonHtmlString(Vocabulary.words(Vocabulary.Place, place))

  override def withNext(next: Boolean): Hike = copy(next = next)
  override def withSlug(slug: Option[String]): Hike = copy(itemSlug = slug)
  override def withUrl(url: Option[String]): Hike = copy(itemUrl = url)
}

object Hike {
  def apply(rootNode: Node): Try[Hike] = Try {
    Hike(
      date = Parsing.dateFromString((rootNode \\ "date").text).get,
      place = (rootNode \\ "place").text.trim,
      pictures = Parsing.picturesFromNode(rootNode)
    )
  }
}

case class Hikes(
    override val introductions: Localized[Introduction],
    override val listItems: Seq[Hike]
) extends Cacheable

object Hikes extends Fetchable {
  type C = Hikes

  override val name = "Hikes"
  override val sourceUrl = Configuration.baseUrlWithFile("hikes.xml").get

  override def fetch(): Try[Hikes] = apply(sourceUrlWithNoCacheParameter)

  def apply(url: URL): Try[Hikes] =
    for {
      xml <- Try(XML.load(url))
      hikes <- apply(xml)
    } yield hikes

  def apply(rootNode: Node): Try[Hikes] = Try {
    val hikesNode = (rootNode \\ "hikes").head
    val introduction = Parsing.introductionsFromNode(hikesNode).get
    val hikesSeq = (hikesNode \\ "hike").map(node =>
      Hike(node).get.copy(
        image = Parsing.imageFromNode(node, "hikes"),
        images = Parsing.imagesFromNode(node, "hikes"),
        imageUrl = Parsing.imageUrlFromNode(node)
      )
    )

    Hikes(introduction, hikesSeq.withSlugs.withNextFlags)
  }
}
