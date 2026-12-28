package models

import util._

import java.net.URL
import scala.util._

case class SeenOnTv(override val introductions: Localized[Introduction], content: HtmlContent)
    extends Cacheable

object SeenOnTv extends Fetchable {
  type C = SeenOnTv

  override val name = "Seen on TV"
  override val sourceUrl = Configuration.baseUrlWithFile("markdown/seen-on-tv.md").get

  /** The language the page is written in. It is shown as it is in both languages: a list of titles
    * and names. Only its frame (introduction, section headings) follows the language of the page.
    */
  val language: Language = Language.French

  override def fetch(): Try[SeenOnTv] = apply(sourceUrlWithNoCacheParameter)

  def apply(url: URL): Try[SeenOnTv] =
    for {
      markdownContent <- MarkdownContent(url)
      (introduction, content) <- markdownContent.toIntroductionAndMainContent(Some(language))
    } yield SeenOnTv(introduction, content)
}
