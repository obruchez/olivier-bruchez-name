package models

import java.net.URL
import scala.util._
import util._

case class GreatStuff(override val introductions: Localized[Introduction], content: HtmlContent)
    extends Cacheable

object GreatStuff extends Fetchable {
  type C = GreatStuff

  override val name = "Great stuff"
  override val sourceUrl = Configuration.baseUrlWithFile("markdown/great-stuff.md").get

  /** The language the page is written in. It is shown as it is in both languages: a list of titles
    * and names. Only its frame (introduction, section headings) follows the language of the page.
    */
  val language: Language = Language.English

  override def fetch(): Try[GreatStuff] = apply(sourceUrlWithNoCacheParameter)

  def apply(url: URL): Try[GreatStuff] =
    for {
      markdownContent <- MarkdownContent(url)
      (introduction, content) <- markdownContent.toIntroductionAndMainContent(Some(language))
    } yield GreatStuff(introduction, content)
}
