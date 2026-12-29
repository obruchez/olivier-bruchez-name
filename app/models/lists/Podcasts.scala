package models.lists

import java.net.URL
import models._
import models.ListItems._
import org.joda.time.Partial
import scala.util.Try
import scala.xml.{Node, XML}
import util._

case class Podcast(
    override val date: Partial,
    name: String,
    url: Option[URL],
    episodeName: String,
    episodeUrl: Option[URL],
    episodeNumber: Option[Int],
    comments: Text,
    // What the podcast says about the episode, as opposed to what I think of it
    description: Text = Localized.empty,
    override val itemSlug: Option[String] = None,
    override val itemUrl: Option[String] = None,
    override val next: Boolean = false,
    override val image: Option[String] = None,
    override val images: Seq[ItemImage] = Seq()
) extends ListItem(
      date,
      HtmlContent.fromNonHtmlString(s"$name - $episodeName"),
      itemSlug,
      itemUrl
    ) {
  type T = Podcast

  override def withNext(next: Boolean): Podcast = copy(next = next)
  override def withSlug(slug: Option[String]): Podcast = copy(itemSlug = slug)
  override def withUrl(url: Option[String]): Podcast = copy(itemUrl = url)
}

object Podcast {
  def apply(rootNode: Node): Try[Podcast] = Try {
    val nameNode = rootNode \\ "name"
    val episodeNode = rootNode \\ "episode"

    Podcast(
      date = Parsing.dateFromString((rootNode \\ "date").text).get,
      name = nameNode.text.trim,
      url = Option((nameNode \@ "url").trim).filter(_.nonEmpty).map(Url.parse),
      episodeName = episodeNode.text.trim,
      episodeUrl = Option((episodeNode \@ "url").trim).filter(_.nonEmpty).map(Url.parse),
      episodeNumber = Option((episodeNode \@ "number").trim).filter(_.nonEmpty).map(_.toInt),
      comments = Parsing.textFromNodes(rootNode \\ "comments"),
      description = Parsing.textFromNodes(rootNode \\ "description")
    )
  }
}

case class Podcasts(
    override val introductions: Localized[Introduction],
    override val listItems: Seq[Podcast]
) extends Cacheable

object Podcasts extends Fetchable {
  type C = Podcasts

  override val name = "Podcasts"
  override val sourceUrl = Configuration.baseUrlWithFile("podcasts.xml").get

  override def fetch(): Try[Podcasts] = apply(sourceUrlWithNoCacheParameter)

  def apply(url: URL): Try[Podcasts] =
    for {
      xml <- Try(XML.load(url))
      podcasts <- apply(xml)
    } yield podcasts

  def apply(rootNode: Node): Try[Podcasts] = Try {
    val podcastsNode = (rootNode \\ "podcasts").head
    val introduction = Parsing.introductionsFromNode(podcastsNode).get
    val podcastsSeq = (podcastsNode \\ "podcast").map(node =>
      Podcast(node).get.copy(
        image = Parsing.imageFromNode(node, "podcasts"),
        images = Parsing.imagesFromNode(node, "podcasts")
      )
    )

    Podcasts(introduction, podcastsSeq.withSlugs.withNextFlags)
  }
}
