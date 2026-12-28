package models.todo

import java.net.URL
import models._
import models.lists.Movies
import scala.util._
import util._

case class MoviesToWatch(override val introductions: Localized[Introduction], content: HtmlContent)
    extends Cacheable

object MoviesToWatch extends Fetchable {
  type C = MoviesToWatch

  override val name = "Movies to watch"
  override val sourceUrl = Configuration.baseUrlWithFile("markdown/movies-to-watch.md").get

  /** The language the page is written in. It is shown as it is in both languages: a list of titles
    * and names. Only its frame (introduction, section headings) follows the language of the page.
    */
  val language: Language = Language.English

  override def fetch(): Try[MoviesToWatch] = apply(sourceUrlWithNoCacheParameter)

  def apply(url: URL): Try[MoviesToWatch] =
    for {
      markdownContent <- MarkdownContent(url)
      (introduction, content) <- markdownContent.toIntroductionAndMainContent(Some(language))
    } yield MoviesToWatch(introduction, content)
}
