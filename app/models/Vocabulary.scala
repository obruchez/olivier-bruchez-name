package models

import util.Configuration

import java.net.URL
import scala.util.Try
import scala.xml.XML

/** Words of the data that are not the same in French as in English: countries and cities,
  * instruments, labels of the blog, items of the profile. The data is written with the English word
  * ("Switzerland", "drums"); a page in French shows the French one, found in vocabulary.xml.
  *
  * @param groups
  *   for each group of words (place, instrument...), the French word of each English word
  */
case class Vocabulary(groups: Map[String, Map[String, String]]) extends Cacheable {

  /** The English word of each French word. */
  lazy val reversed: Map[String, Map[String, String]] =
    groups.map { case (group, terms) => group -> terms.map(_.swap) }
}

object Vocabulary extends Fetchable {
  type C = Vocabulary

  val Place = "place"
  val Instrument = "instrument"
  val Label = "label"
  val Profile = "profile"
  val Heading = "heading"

  override val name = "Vocabulary"
  override val sourceUrl: URL = Configuration.baseUrlWithFile("vocabulary.xml").get

  // The words are needed by every page, in the middle of its text: the latest version that was
  // fetched is kept here, at hand. Before the first one, the words are shown as they are written.
  @volatile private var current = Vocabulary(Map())

  override def fetch(): Try[Vocabulary] = Try {
    val vocabulary = Vocabulary(
      (XML.load(sourceUrlWithNoCacheParameter) \ "group").map { group =>
        (group \@ "name") -> (group \ "term").map(term => (term \@ "en") -> (term \@ "fr")).toMap
      }.toMap
    )

    current = vocabulary
    vocabulary
  }

  /** A word of the data in the language of the page. A word that is not in the vocabulary is the
    * same in both languages (a name, "piano").
    */
  def word(group: String, value: String)(implicit language: Language): String =
    if (language == Language.French)
      current.groups.get(group).flatMap(_.get(value.trim)).getOrElse(value)
    else value

  /** The same for a value made of several words: "Lausanne, Switzerland", "vocals, guitar", "Basel
    * / Berlin", "sax and flute". The value as a whole comes first, then each of its parts.
    */
  def words(group: String, value: String)(implicit language: Language): String =
    if (language != Language.French) value
    else
      current.groups.get(group).fold(value) { terms =>
        terms.getOrElse(
          value.trim,
          Part.replaceAllIn(
            value,
            part => {
              val text = part.group(2)
              val translated = terms.getOrElse(
                text,
                text.split(" and ").map(word => terms.getOrElse(word.trim, word)).mkString(" et ")
              )

              java.util.regex.Matcher.quoteReplacement(part.group(1) + translated + part.group(3))
            }
          )
        )
      }

  /** A page that is shown as it is written in both languages (a list of titles and names): only its
    * section headings are put in the language of the page. A heading that is not in the vocabulary
    * stays as it is written (the name of a director, a new section).
    *
    * @param written
    *   the language the page is written in
    */
  def headings(content: HtmlContent, written: Language)(implicit language: Language): HtmlContent =
    if (language == written) content
    else {
      val terms =
        (if (written == Language.English) current.groups else current.reversed)
          .getOrElse(Heading, Map())

      val html = HeadingElement.replaceAllIn(
        content.htmlString,
        heading => {
          var found = false

          // The text of the heading, between its tags (a heading can be or hold a link)
          val inner = HeadingText.replaceAllIn(
            heading.group(2),
            text => {
              // "Atheism / religion" has a non-breaking space before its slash by now
              val written = text.group(2).trim
              val space = Seq("&nbsp;", "\u00a0").find(written.contains)

              val translated = terms.get(space.fold(written)(written.replace(_, " "))).map { term =>
                found = true
                text
                  .group(2)
                  .replace(
                    written,
                    space.fold(term)(space => term.replace(" /", space + "/"))
                  )
              }

              java.util.regex.Matcher
                .quoteReplacement(text.group(1) + translated.getOrElse(text.group(2)))
            }
          )

          val attributes = heading.group(1) + (if (found) s""" lang="${language.code}"""" else "")

          java.util.regex.Matcher.quoteReplacement(s"<h2$attributes>$inner</h2>")
        }
      )

      content.copy(htmlString = html)
    }

  private val HeadingElement = """<h2([^>]*)>(.*?)</h2>""".r
  private val HeadingText = """(^|>)([^<]+)""".r

  // What stands between commas, slashes, ampersands and parentheses, without the spaces around it
  private val Part = """(\s*)([^,/&()]*[^,/&()\s])(\s*)""".r
}
