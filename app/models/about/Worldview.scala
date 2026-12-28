package models.about

import java.net.URL
import models._
import org.joda.time.Partial
import scala.util.Try
import scala.xml.{Node, XML}
import util.Date._
import util._

case class WorldviewPosition(
    summary: Text,
    details: Text,
    dateAdded: Partial,
    override val itemSlug: Option[String] = None,
    override val itemUrl: Option[String] = None,
    override val next: Boolean = false
) extends ListItem(
      dateAdded,
      summary.original.map(_.value).getOrElse(HtmlContent.fromNonHtmlString("")),
      itemSlug,
      itemUrl
    ) {
  type T = WorldviewPosition

  override def representation(implicit language: Language): HtmlContent =
    summary.in(language).map(_.value).getOrElse(shortRepresentation)

  override def withNext(next: Boolean): WorldviewPosition = copy(next = next)
  override def withSlug(slug: Option[String]): WorldviewPosition = copy(itemSlug = slug)
  override def withUrl(url: Option[String]): WorldviewPosition = copy(itemUrl = url)
}

object WorldviewPosition {
  def apply(rootNode: Node): Try[WorldviewPosition] = Try {
    WorldviewPosition(
      summary = Parsing.markdownTextFromNodes(rootNode \ "summary"),
      details = Parsing.markdownTextFromNodes(rootNode \ "details"),
      dateAdded = Parsing.dateFromString((rootNode \@ "added").trim).get,
      itemSlug = Some((rootNode \@ "slug").trim)
    )
  }
}

case class WorldviewCategory(
    description: Text,
    worldviewPositions: Seq[WorldviewPosition],
    slug: String
)

object WorldviewCategory {
  def apply(rootNode: Node): Try[WorldviewCategory] = Try {
    val worldviewPositionsSeq = (rootNode \\ "position").map(WorldviewPosition(_).get)

    WorldviewCategory(
      description = Parsing.markdownTextFromNodes(rootNode \ "description"),
      worldviewPositions = worldviewPositionsSeq,
      slug = (rootNode \@ "slug").trim
    )
  }
}

case class Worldview(
    override val introductions: Localized[Introduction],
    worldviewCategories: Seq[WorldviewCategory],
    references: Seq[HtmlContent]
) extends Cacheable {
  def automaticIn(language: Language): Boolean =
    worldviewCategories.exists { category =>
      category.description.automaticIn(language) ||
      category.worldviewPositions.exists(p =>
        p.summary.automaticIn(language) || p.details.automaticIn(language)
      )
    }

  override val listItems =
    worldviewCategories.flatMap(_.worldviewPositions).sortBy(_.dateAdded.yyyymmddString).reverse
}

object Worldview extends Fetchable {
  type C = Worldview

  override val name = "Worldview"
  override val sourceUrl = Configuration.baseUrlWithFile("worldview.xml").get

  override def fetch(): Try[Worldview] = apply(sourceUrlWithNoCacheParameter)

  def apply(url: URL): Try[Worldview] =
    for {
      xml <- Try(XML.load(url))
      profile <- apply(xml)
    } yield profile

  def apply(rootNode: Node): Try[Worldview] = Try {
    val worldviewNode = (rootNode \\ "worldview").head
    val introduction = Parsing.introductionsFromNode(worldviewNode).get

    val worldviewCategories = (worldviewNode \\ "category").map(WorldviewCategory(_).get)

    val references = for {
      references <- worldviewNode \\ "references"
      reference <- references \\ "reference"
      referenceAsMarkdown = reference.text
    } yield MarkdownContent(referenceAsMarkdown).toHtmlContent.get

    Worldview(introduction, worldviewCategories, references)
  }
}
