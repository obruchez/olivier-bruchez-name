package models.lists

import java.net.URL
import models._
import models.ListItems._
import org.joda.time.Partial
import scala.util.Try
import scala.xml.{Node, XML}
import util._

case class Trip(
    from: Partial,
    to: Partial,
    place: String,
    pictures: Seq[Pictures],
    comments: Text,
    override val itemSlug: Option[String] = None,
    override val itemUrl: Option[String] = None,
    override val next: Boolean = false,
    override val image: Option[String] = None,
    override val images: Seq[ItemImage] = Seq(),
    override val imageUrl: Option[String] = None
) extends ListItem(
      date = from,
      HtmlContent.fromNonHtmlString(
        s"${Date.intervalString(from, to)(using Language.English)}: $place"
      ),
      itemSlug,
      itemUrl
    ) {
  type T = Trip

  override def representation(implicit language: Language): HtmlContent =
    language match {
      case Language.English => shortRepresentation
      case Language.French  =>
        HtmlContent.fromNonHtmlString(
          s"${Date.intervalString(from, to)}\u00a0: ${Vocabulary.words(Vocabulary.Place, place)}"
        )
    }

  override def withNext(next: Boolean): Trip = copy(next = next)
  override def withSlug(slug: Option[String]): Trip = copy(itemSlug = slug)
  override def withUrl(url: Option[String]): Trip = copy(itemUrl = url)
}

object Trip {
  def apply(rootNode: Node): Try[Trip] = Try {
    Trip(
      from = Parsing.dateFromString((rootNode \\ "from").text).get,
      to = Parsing.dateFromString((rootNode \\ "to").text).get,
      place = (rootNode \\ "place").text,
      pictures = Parsing.picturesFromNode(rootNode),
      comments = Parsing.textFromNodes(rootNode \\ "comments")
    )
  }
}

case class Trips(
    override val introductions: Localized[Introduction],
    override val listItems: Seq[Trip]
) extends Cacheable

object Trips extends Fetchable {
  type C = Trips

  override val name = "Trips"
  override val sourceUrl = Configuration.baseUrlWithFile("trips.xml").get

  override def fetch(): Try[Trips] = apply(sourceUrlWithNoCacheParameter)

  def apply(url: URL): Try[Trips] =
    for {
      xml <- Try(XML.load(url))
      trips <- apply(xml)
    } yield trips

  def apply(rootNode: Node): Try[Trips] = Try {
    val tripsNode = (rootNode \\ "trips").head
    val introduction = Parsing.introductionsFromNode(tripsNode).get
    val tripsSeq = (tripsNode \\ "trip").map(node =>
      Trip(node).get.copy(
        image = Parsing.imageFromNode(node, "trips"),
        images = Parsing.imagesFromNode(node, "trips"),
        imageUrl = Parsing.imageUrlFromNode(node)
      )
    )

    Trips(introduction, tripsSeq.withSlugs.withNextFlags)
  }
}
