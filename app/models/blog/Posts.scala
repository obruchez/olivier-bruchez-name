package models.blog

import controllers.routes
import models._
import org.joda.time.Partial
import util._
import util.Date._

import java.net.URL
import scala.util.Try
import scala.xml.{Node, XML}

/** A blog post: its metadata comes from the index (blog.xml), its text from a Markdown file.
  *
  * A post is written in one language. Its translation, when there is one, is a second title in the
  * index (<title lang="en">) and a second file next to the first, named after its language
  * (name.en.md).
  *
  * @param translation
  *   the title of the post in the other language, when the post is translated
  * @param path
  *   year/month/name, as in the post's URL and in the name of its Markdown file
  * @param cover
  *   image that goes with the post, as a path under blog/images
  * @param originalUrl
  *   where the post was first published (Blogger)
  * @param feedId
  *   identifier of the post in the feed, when it is not its address: the one it had in Blogger's
  *   feed
  * @param aiInfluenceLevel
  *   how much an AI had to do with the post, from 0 (not at all) to 6
  */
case class Post(
    override val date: Partial,
    title: String,
    path: String,
    language: String,
    translation: Option[Version[String]],
    labels: Seq[String],
    cover: Option[String],
    originalUrl: Option[String],
    feedId: Option[String],
    aiInfluenceLevel: Int = AiInfluenceLevel.Default,
    override val itemSlug: Option[String] = None,
    override val itemUrl: Option[String] = None,
    override val next: Boolean = false
) extends ListItem(date, HtmlContent.fromNonHtmlString(title), itemSlug, itemUrl) {
  type T = Post

  override def withNext(next: Boolean): Post = copy(next = next)
  override def withSlug(slug: Option[String]): Post = copy(itemSlug = slug)
  override def withUrl(url: Option[String]): Post = copy(itemUrl = url)

  /** Its address in English; see Language.url for the other one. */
  def url: String = routes.BlogPostsController.blogPost(path).url

  /** The language the post was written in. */
  def writtenIn: Option[Language] = Language.fromCode(language)

  private def translationIn(language: Language): Option[Version[String]] =
    translation.filter(_.language.contains(language))

  /** True when the post is shown in `language` as a translation. */
  def translatedIn(language: Language): Boolean = translationIn(language).nonEmpty

  /** True when that translation is a machine translation Olivier has not made his own. */
  def automaticIn(language: Language): Boolean = translationIn(language).exists(_.automatic)

  /** The language the post is shown in on a page in `language`, when it is not that one: a post
    * that has no translation.
    */
  def foreignTo(language: Language): Option[Language] =
    writtenIn.filter(_ != language && !translatedIn(language))

  def titleIn(language: Language): String = translationIn(language).fold(title)(_.value)

  override def representation(implicit language: Language): HtmlContent =
    HtmlContent.fromNonHtmlString(titleIn(language))

  def page(implicit language: Language): Page = Page(Label.Fixed(titleIn(language)), url)

  def fileSource: FileSource =
    FileSource(name = title, sourceUrl = Configuration.baseUrlWithFile(s"blog/$path.md").get)

  /** The file of the translation: the name of the original, with the code of the language. */
  def translationSource: Option[FileSource] =
    translation.flatMap(_.language).map { language =>
      FileSource(
        name = s"$title (${language.code})",
        sourceUrl = Configuration.baseUrlWithFile(s"blog/$path.${language.code}.md").get
      )
    }
}

object Post {
  def apply(node: Node): Try[Post] = Try {
    val path = (node \ "path").text.trim
    // The title as it was written has no language of its own (the post has one); a translation has
    val (translations, titles) = (node \ "title").partition(_.attribute("lang").nonEmpty)

    Post(
      date = Parsing.dateFromString((node \ "date").text).get,
      title = HtmlContent.textWithNonBreakingSpaces(titles.text.trim),
      path = path,
      language = Option((node \ "language").text.trim).filter(_.nonEmpty).getOrElse("fr"),
      translation = translations.headOption.flatMap { title =>
        Language.fromCode((title \ "@lang").text).map { language =>
          Version(
            HtmlContent.textWithNonBreakingSpaces(title.text.trim),
            Some(language),
            automatic = (title \ "@translation").text == "auto"
          )
        }
      },
      labels = (node \ "label").map(_.text.trim).filter(_.nonEmpty),
      cover = Option((node \ "image").text.trim).filter(_.nonEmpty),
      originalUrl = Option((node \ "original").text.trim).filter(_.nonEmpty),
      feedId = Option((node \ "id").text.trim).filter(_.nonEmpty),
      aiInfluenceLevel = (node \ "ail").text.trim.toIntOption
        .filter(AiInfluenceLevel.isValid)
        .getOrElse(AiInfluenceLevel.Default),
      itemUrl = Some(routes.BlogPostsController.blogPost(path).url)
    )
  }
}

case class Posts(override val listItems: Seq[Post]) extends Cacheable {
  override val listItemUrlsFromListItemSlugs = false

  def postFromPath(path: String): Option[Post] = listItems.find(_.path == path)

  // The texts of the posts are fetched and cached along with the index
  override def subFetchables: Seq[FileSource] =
    listItems.flatMap(post => post.fileSource +: post.translationSource.toSeq)
}

object Posts extends Fetchable {
  type C = Posts

  override val name = "Posts"
  override val sourceUrl: URL = Configuration.baseUrlWithFile("blog.xml").get

  override def fetch(): Try[Posts] = apply(sourceUrlWithNoCacheParameter)

  def apply(url: URL): Try[Posts] =
    for {
      xml <- Try(XML.load(url))
      posts <- apply(xml)
    } yield posts

  // Most recent first, whatever the order in the file
  def apply(rootNode: Node): Try[Posts] = Try {
    Posts((rootNode \\ "post").map(Post(_).get).sortBy(_.date.yyyymmddString).reverse)
  }
}
