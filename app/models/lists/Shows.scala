package models.lists

import java.net.URL
import models._
import models.ListItems._
import org.joda.time.Partial
import scala.util.Try
import scala.xml.{Node, XML}
import util._

case class Show(
    override val date: Partial,
    name: String,
    url: URL,
    series: Option[String],
    seriesUrl: Option[URL],
    seriesType: Option[SeriesType],
    episodes: Option[Int],
    minutes: Option[Int],
    comments: Text,
    override val itemSlug: Option[String] = None,
    override val itemUrl: Option[String] = None,
    override val next: Boolean = false,
    override val image: Option[String] = None,
    override val images: Seq[ItemImage] = Seq()
) extends ListItem(
      date,
      HtmlContent.fromNonHtmlString(
        name + SeriesType.fullTitleSuffix(series, seriesType)(using Language.English)
      ),
      itemSlug,
      itemUrl
    ) {
  type T = Show

  override def withNext(next: Boolean): Show = copy(next = next)
  override def withSlug(slug: Option[String]): Show = copy(itemSlug = slug)
  override def withUrl(url: Option[String]): Show = copy(itemUrl = url)

  override def representation(implicit language: Language): HtmlContent =
    HtmlContent.fromNonHtmlString(name + SeriesType.fullTitleSuffix(series, seriesType))

  def standAloneSeriesString(implicit language: Language): String =
    (for {
      series <- this.series
      seriesType = this.seriesType.getOrElse(CustomSeries)
    } yield seriesType.standAloneString(series)).getOrElse("-")
}

object Show {
  def apply(rootNode: Node): Try[Show] = Try {
    val nameNode = rootNode \\ "name"
    val seriesNode = rootNode \\ "series"

    Show(
      date = Parsing.dateFromString((rootNode \\ "date").text).get,
      name = nameNode.text.trim,
      url = Url.parse((nameNode \@ "url").trim),
      series = Option(seriesNode.text.trim).filter(_.nonEmpty),
      seriesUrl = Option((seriesNode \@ "url").trim).filter(_.nonEmpty).map(Url.parse),
      seriesType = SeriesType.fromString((seriesNode \@ "type").trim),
      // Of the season: how many episodes, and how long they last together (about)
      episodes = (rootNode \ "episodes").text.trim.toIntOption,
      minutes = (rootNode \ "minutes").text.trim.toIntOption,
      comments = Parsing.textFromNodes(rootNode \\ "comments")
    )
  }
}

case class Shows(
    override val introductions: Localized[Introduction],
    override val listItems: Seq[Show]
) extends Cacheable

object Shows extends Fetchable {
  type C = Shows

  override val name = "TV shows"
  override val sourceUrl = Configuration.baseUrlWithFile("shows.xml").get

  override def fetch(): Try[Shows] = apply(sourceUrlWithNoCacheParameter)

  def apply(url: URL): Try[Shows] =
    for {
      xml <- Try(XML.load(url))
      shows <- apply(xml)
    } yield shows

  def apply(rootNode: Node): Try[Shows] = Try {
    val showsNode = (rootNode \\ "shows").head
    val introduction = Parsing.introductionsFromNode(showsNode).get
    val showsSeq = (showsNode \\ "show").map(node =>
      Show(node).get.copy(
        image = Parsing.imageFromNode(node, "shows"),
        images = Parsing.imagesFromNode(node, "shows")
      )
    )

    Shows(introduction, showsSeq.withSlugs.withNextFlags)
  }
}

sealed abstract class SeriesType(val id: String) {
  def fullTitleSuffix(seriesValue: String)(implicit language: Language): String
  def standAloneString(seriesValue: String)(implicit language: Language): String
}

case object CustomSeries extends SeriesType("custom") {
  override def fullTitleSuffix(seriesValue: String)(implicit language: Language): String =
    s" ($seriesValue)"
  override def standAloneString(seriesValue: String)(implicit language: Language): String =
    seriesValue
}
case object Season extends SeriesType("season") {
  override def fullTitleSuffix(seriesValue: String)(implicit language: Language): String =
    s" (${Ui("shows.season", seriesValue)})"
  override def standAloneString(seriesValue: String)(implicit language: Language): String =
    Ui("shows.season", seriesValue).capitalize
}
case object Series extends SeriesType("series") {
  override def fullTitleSuffix(seriesValue: String)(implicit language: Language): String =
    s" (${Ui("shows.series", seriesValue)})"
  override def standAloneString(seriesValue: String)(implicit language: Language): String =
    Ui("shows.series", seriesValue).capitalize
}

object SeriesType {
  private val seriesTypes = Seq(CustomSeries, Season, Series)

  def fromString(string: String): Option[SeriesType] = {
    val stringLC = string.toLowerCase
    seriesTypes.find(_.id.toLowerCase == stringLC)
  }

  def fullTitleSuffix(seriesOption: Option[String], seriesTypeOption: Option[SeriesType])(implicit
      language: Language
  ): String =
    (for {
      series <- seriesOption
      seriesType = seriesTypeOption.getOrElse(CustomSeries)
    } yield seriesType.fullTitleSuffix(series)).getOrElse("")
}
