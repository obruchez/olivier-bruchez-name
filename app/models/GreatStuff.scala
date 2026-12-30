package models

import scala.util._
import util._

/** The things I recommend, written in French (markdown/great-stuff.md), with a translation next to
  * it (markdown/great-stuff.en.md) when there is one.
  */
case class GreatStuff(override val introductions: Localized[Introduction], contents: Text)
    extends Cacheable

object GreatStuff extends Fetchable {
  type C = GreatStuff

  override val name = "Great stuff"
  override val sourceUrl = Configuration.baseUrlWithFile("markdown/great-stuff.md").get

  private val translationUrl = Configuration.baseUrlWithFile("markdown/great-stuff.en.md").get

  override def fetch(): Try[GreatStuff] =
    TranslatedMarkdown
      .versions(
        sourceUrlWithNoCacheParameter,
        translationUrl,
        original = Language.French,
        translated = Language.English
      )
      .map { case (introductions, contents) => GreatStuff(introductions, contents) }
}
