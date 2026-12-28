package models.todo

import java.net.URL
import models._
import models.lists.Trips
import scala.util._
import util._

case class TripsToTake(override val introductions: Localized[Introduction], content: HtmlContent)
    extends Cacheable

object TripsToTake extends Fetchable {
  type C = TripsToTake

  override val name = "Trips to take"
  override val sourceUrl = Configuration.baseUrlWithFile("markdown/trips-to-take.md").get

  /** The language the page is written in. It is shown as it is in both languages: a list of titles
    * and names. Only its frame (introduction, section headings) follows the language of the page.
    */
  val language: Language = Language.English

  override def fetch(): Try[TripsToTake] = apply(sourceUrlWithNoCacheParameter)

  def apply(url: URL): Try[TripsToTake] =
    for {
      markdownContent <- MarkdownContent(url)
      (introduction, content) <- markdownContent.toIntroductionAndMainContent(Some(language))
    } yield TripsToTake(introduction, content)
}
