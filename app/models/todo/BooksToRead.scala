package models.todo

import java.net.URL
import models._
import models.lists.Books
import scala.util._
import util._

case class BooksToRead(override val introductions: Localized[Introduction], content: HtmlContent)
    extends Cacheable

object BooksToRead extends Fetchable {
  type C = BooksToRead

  override val name = "Books to read"
  override val sourceUrl = Configuration.baseUrlWithFile("markdown/books-to-read.md").get

  /** The language the page is written in. It is shown as it is in both languages: a list of titles
    * and names. Only its frame (introduction, section headings) follows the language of the page.
    */
  val language: Language = Language.English

  override def fetch(): Try[BooksToRead] = apply(sourceUrlWithNoCacheParameter)

  def apply(url: URL): Try[BooksToRead] =
    for {
      markdownContent <- MarkdownContent(url)
      (introduction, content) <- markdownContent.toIntroductionAndMainContent(Some(language))
    } yield BooksToRead(introduction, content)
}
